"""Embedded path with synthetic sources and model replies. No network or ADB."""
import copy
import json
import time
import unittest
import uuid
from unittest.mock import patch

import test_family_planner as fixtures
from test_automatic_import import FakeServer
from device_planning import DevicePlanner, seed_data, today
from family_planner import FamilyError


class DeviceSources(FakeServer):
    def context(self,day,include_catalog=False):
        data=fixtures.snapshot(self.uid,muscles=[11],movements=[5])
        for exercise in data['exercise_catalog']:
            exercise['accessories']=[5]
            exercise['accessories_known']=True
        return data

    def get(self,path,params=None):
        if path=='/app/actionLibraryGroup/list':
            return {'data':[copy.deepcopy(self.detail_group)]}
        if path=='/app/report/userActionTrainingHistory':
            return {'data':[]}
        return super().get(path,params)


class DevicePlanningTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown

    def prepare(self):
        self.store.pair_parent_device(self.cap,self.root/'pair',self.root/'code')
        self.active=101
        self.model_calls=0
        self.change_during_inference=False
        self.vendor=DeviceSources(101)
        self.asp=self.root/'android'
        def bridge(operation,body):
            if operation=='parent_device':return self.store._parent_device()
            if operation=='parent_updates':return {}
            if operation=='active_profile':
                return {'profile_id':self.ids[self.active],'server_type':10,'app_user_id':self.active}
            if operation=='chatgpt_status':return True
            if operation=='chatgpt_models':return [{'slug':'gpt-6.2-sol','supported_reasoning_levels':['low']}]
            if operation=='chatgpt_draft':
                self.model_calls+=1
                self.input=body['input']
                if self.change_during_inference:self.active=102
                row=next(x for x in body['input']['catalog'] if x['title']=='Row')
                return {'result':'draft','name':'Lokaler Testentwurf','estimated_minutes':15,
                        'exercises':[{'choice_id':row['choice_id'],'phase':'main','sets':2,'repetitions':6,
                                      'duration_seconds':None,'rest_seconds':30}]}
            raise AssertionError(operation)
        self.engine=DevicePlanner(self.asp,bridge,reader=lambda store,pid:self.vendor)
        self.engine.run('initialize',seed_data(self.store,self.cap))

    def signed(self,purpose,request):
        now=int(time.time())
        return self.store._device_envelope({'purpose':purpose,'device_id':self.store._parent_device()['device_id'],
                'request':request,'issued_at_epoch':now,'expires_at_epoch':now+600})

    def workout(self):
        request={'schema_version':1,'request_id':str(uuid.uuid4()),'profile_id':self.ids[self.active],
            'created_at_epoch':int(time.time()),'options':{'duration_minutes':15,'kind':'pull','warm_up':False,
                'cool_down':False,'low_setup':True,'rest_seconds':30,'notes':''}}
        return {**request,'authorization':self.signed('workout_generation',request)}

    def test_device_draft_to_verified_calendar_and_idempotent_retry(self):
        self.prepare()
        self.engine.run('sync',{})
        request=self.workout()
        self.engine.run('draft',request)
        self.engine.run('draft',request)
        self.assertEqual(self.model_calls,1)
        self.assertEqual([x['title'] for x in self.input['catalog']],['Row'])
        self.assertNotIn('profile_id',json.dumps(self.input))
        status=json.loads((self.asp/'planning-status.json').read_text())
        plan=next(r for r in status['requests'] if r['request_id']==request['request_id'])
        self.assertEqual(plan['status'],'draft_ready')
        self.assertEqual(self.vendor.writes,[])
        review=plan['preview']['import_preview']['import_review']
        self.assertTrue(review['eligible'])
        transfer={'request_id':str(uuid.uuid4()),'review':review,'weights':{'1':'8'},'date':today(),'reviewed':True}
        envelope=self.signed('adult_plan_import',transfer)
        with patch('native_import._send_once',side_effect=self.vendor.send),patch('calendar_delivery._send_once',side_effect=self.vendor.send):
            result=self.engine.run('import',envelope)
            self.engine.run('import',envelope)
        self.assertTrue(result['calendar_verified'])
        self.assertFalse(result['training_started'])
        self.assertEqual(self.vendor.writes,['/app/v2/customTrainingTemplate','/app/templateReservation'])
        row=json.loads((self.asp/'import-status.json').read_text())['requests'][0]
        self.assertTrue(row['result']['reservation_verified'])
        self.assertEqual(row['result']['date'],today())

    def test_profile_change_after_model_response_blocks_draft_and_child_cannot_call_model(self):
        self.prepare()
        self.change_during_inference=True
        with self.assertRaises(FamilyError):
            self.engine.run('draft',self.workout())
        store=self.engine.open_store(self.engine.db)
        try:
            self.assertEqual(store.library(self.ids[101]),[])
        finally:
            store.close()
        self.active=201
        with self.assertRaisesRegex(FamilyError,'child_cloud_generation_disabled'):
            self.engine.run('draft',self.workout())
        self.assertEqual(self.model_calls,1)
        self.assertEqual(self.vendor.writes,[])

    def test_migration_with_unresolved_vendor_write_is_blocked(self):
        self.prepare()
        from adult_imports import tables
        tables(self.store)
        with self.store.db:
            self.store.db.execute('INSERT INTO adult_imports(request_id,status) VALUES (?,?)',('uncertain','needs_reconciliation'))
        with self.assertRaisesRegex(FamilyError,'open_import_requires_reconciliation_before_migration'):
            seed_data(self.store,self.cap)

    def test_interruption_preserves_uncertain_writes_without_resending(self):
        self.prepare()
        store=self.engine.open_store(self.engine.db)
        try:
            request=self.workout()
            store.import_workout_requests([request],self.engine.capability)
            with store.db:
                store.db.execute("UPDATE workout_requests SET status='generating'")
                store.db.execute('INSERT INTO adult_imports(request_id,import_key,status) VALUES (?,?,?)',
                    ('uncertain','uncertain-token','booking'))
                store.db.execute('INSERT INTO adult_imports(request_id,import_key,status) VALUES (?,?,?)',
                    ('unsent','unsent-token','queued'))
            marker=self.asp/'receipts'/'uncertain-token'/'template-attempt.json'
            marker.parent.mkdir(parents=True)
            marker.write_text('{}')
            self.engine.recover(store)
            self.assertEqual(store.db.execute('SELECT status FROM workout_requests').fetchone()[0],'blocked')
            self.assertEqual(dict(store.db.execute('SELECT request_id,status FROM adult_imports').fetchall()),
                {'uncertain':'needs_reconciliation','unsent':'rejected'})
            self.assertEqual(self.vendor.writes,[])
            self.assertEqual(self.model_calls,0)
        finally:
            store.close()
