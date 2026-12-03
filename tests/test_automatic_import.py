import copy
from datetime import datetime
from decimal import Decimal
import json
from pathlib import Path
import time
import unittest
import uuid
from unittest.mock import patch
from zoneinfo import ZoneInfo
import test_family_planner as fixtures
from family_planner import FamilyError,encoded,now_iso
import adult_imports as transfers
import native_import as native


def group(side=0,device=1):
    return {'id':2,'isUseDevice':device,'isLeftRight':side,'isBarbell':0,'countType':1,'plate':'1' if device else '0','accessories':'5','img':None,
            'actionLibraryList':[{'id':500,'groupId':2,'deviceType':1,'status':0,'isDisplay':1}]}


class FakeServer:
    def __init__(self,uid):self.uid=uid;self.templates=[];self.bookings=[];self.writes=[];self.detail_group=group();self.fail_booking=False
    def reader(self):return self
    @property
    def session(self):
        from types import SimpleNamespace
        return SimpleNamespace(server_type=10,app_user_id=self.uid)
    verified=True
    def verify_account(self):pass
    def context(self,day,include_catalog=False):return fixtures.snapshot(self.uid)
    def get(self,path,params=None):
        if path=='/app/actionLibraryGroup/2':return {'data':copy.deepcopy(self.detail_group)}
        if path=='/app/v4/customTrainingTemplate/page':return {'data':copy.deepcopy(self.templates)}
        if path=='/app/v3/customTrainingTemplate/detailByCode':return {'data':copy.deepcopy(next(t for t in self.templates if t['code']==params['code']))}
        if path=='/app/v4/trainingCalendar/month':return {'data':[{'date':self.day,'trainingPlanList':copy.deepcopy(self.bookings)}] if self.bookings else []}
        raise AssertionError('Unexpected endpoint '+path)
    def send(self,client,method,path,body,receipt):
        self.assert_write(method,path);Path(receipt).parent.mkdir(parents=True,exist_ok=True);Path(receipt).write_text('{}');self.writes.append(path)
        if path=='/app/v2/customTrainingTemplate':
            saved=copy.deepcopy(body);saved.update(id=100,code='synthetic-code',createUserId=self.uid,durationMinute=24)
            for row in saved['actionLibraryList']:
                row.update(groupId=2,isUseDevice=self.detail_group['isUseDevice'],accessories=self.detail_group['accessories'])
                row['weights']=','.join(str(Decimal(v)/Decimal('2.2')) for v in row['weights'].split(','))
            self.templates.append(saved)
        else:
            if self.fail_booking:self.fail_booking=False;raise TimeoutError('Synthetic uncertain calendar response')
            self.day=body['thatDay'];template=self.templates[0]
            self.bookings.append({'code':template['code'],'templateId':template['id'],'templateReservationId':10,'isReservation':True,'isFinish':0,'trainingPlanType':3,'title':template['name'],'durationMinute':template['durationMinute']})
        return {'code':0}
    def assert_write(self,method,path):
        if method!='POST' or path not in ('/app/v2/customTrainingTemplate','/app/templateReservation'):raise AssertionError('Unsupported write')


class AutomaticImportTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown
    def request(self,uid=101):
        if not self.store._setting('parent_device'):self.store.pair_parent_device(self.cap,self.root/'pair',self.root/'code')
        content=fixtures.payload();content['exercises'][0].update(phase='main',rest_seconds=30)
        plan=self.store.draft(self.ids[uid],content)
        data={'schema_version':1,'content_hash':plan['content_hash'],'constraints_hash':plan['constraints_hash'],'fetched_at':now_iso(),
              'loads':[{'position':1,'status':'history_reference','weight_kg':8,'source_date':'2026-01-01','requires_confirmation':True,'side_count':1,'configuration':native.configuration(group())}]}
        self.store.db.execute('CREATE TABLE IF NOT EXISTS plan_weight_history(profile_id TEXT,plan_id TEXT,version INTEGER,data TEXT,PRIMARY KEY(profile_id,plan_id,version))')
        self.store.db.execute('INSERT INTO plan_weight_history VALUES(?,?,?,?)',(self.ids[uid],plan['plan_id'],1,encoded(data)));self.store.db.commit()
        return {'request_id':str(uuid.uuid4()),'review':transfers.review(self.store,self.ids[uid],plan['plan_id'],1),
                'weights':{'1':'8'},'date':datetime.now(ZoneInfo('Europe/Berlin')).date().isoformat(),'reviewed':True}
    def envelope(self,req,purpose='adult_plan_import',expired=False):
        now=int(time.time());return self.store._device_envelope({'purpose':purpose,'device_id':self.store._parent_device()['device_id'],'request':req,'issued_at_epoch':now-100 if expired else now,'expires_at_epoch':now-1 if expired else now+600})
    def run_import(self,req,server):
        with patch('history_weights.device_reader',return_value=server),patch('native_import._send_once',side_effect=server.send),patch('calendar_delivery._send_once',side_effect=server.send):
            return transfers.run(self.path,'fake-adb','fake-device',self.cap,req['request_id'],self.root/'transfers')
    def test_complete_pipeline_for_both_adults_and_idempotent_replay(self):
        for uid in (101,102):
            req=self.request(uid);envelope=self.envelope(req);self.assertEqual(transfers.accept(self.store,[envelope],self.cap),1)
            server=FakeServer(uid);result=self.run_import(req,server)
            self.assertTrue(result['calendar_verified']);self.assertFalse(result['training_started'])
            self.assertEqual(server.writes,['/app/v2/customTrainingTemplate','/app/templateReservation'])
            original=self.store.plan(self.ids[uid],req['review']['plan_id'],1);confirmed=self.store.plan(self.ids[uid],req['review']['plan_id'],2)
            self.assertEqual(original['status'],'draft');self.assertNotIn('weight_kg',original['content']['exercises'][0])
            self.assertEqual(confirmed['content']['exercises'][0]['weight_kg'],8);self.assertEqual(confirmed['status'],'approved')
            self.assertEqual(transfers.accept(self.store,[envelope],self.cap),0);self.run_import(req,server)
            self.assertEqual(len(server.writes),2)
    def test_no_model_or_child_claim_can_approve_or_import(self):
        req=self.request();before=len(self.store.library(self.ids[101]))
        with self.assertRaises(FamilyError):transfers.accept(self.store,[self.envelope(req,'workout_generation')],self.cap)
        bad=self.envelope(req);bad['mac']='0'*64
        with self.assertRaises(FamilyError):transfers.accept(self.store,[bad],self.cap)
        child=self.request(201);transfers.accept(self.store,[self.envelope(child)],self.cap)
        self.assertEqual(transfers.status(self.store,self.ids[201],child['review']['plan_id'],1)['status'],'rejected')
        self.assertEqual(self.store.library(self.ids[201])[0]['status'],'pending_parent');self.assertEqual(len(self.store.library(self.ids[101])),before)
    def test_bad_weights_stale_context_and_expiry_reject_without_approval(self):
        for mutate in ('zero','nan','half','missing','expired','changed'):
            req=self.request()
            if mutate=='zero':req['weights']['1']='0'
            if mutate=='nan':req['weights']['1']='NaN'
            if mutate=='half':req['weights']['1']='8.25'
            if mutate=='missing':req['weights']={}
            if mutate=='changed':self.store.set_preferences(self.ids[101],{'excluded_muscle_ids':[4]},self.cap)
            transfers.accept(self.store,[self.envelope(req,expired=mutate=='expired')],self.cap)
            self.assertEqual(transfers.status(self.store,self.ids[101],req['review']['plan_id'],1)['status'],'rejected')
            self.assertEqual(len([p for p in self.store.library(self.ids[101]) if p['status']=='approved']),0)
    def test_changed_configuration_during_dispatch_prevents_every_write(self):
        req=self.request();transfers.accept(self.store,[self.envelope(req)],self.cap);server=FakeServer(101);server.detail_group['isLeftRight']=1
        self.assertFalse(self.run_import(req,server)['import_completed']);self.assertFalse(server.writes)
        self.assertEqual(len(self.store.library(self.ids[101])),1)
    def test_unknown_booking_result_requires_explicit_reconciliation_without_second_template(self):
        req=self.request();transfers.accept(self.store,[self.envelope(req)],self.cap);server=FakeServer(101);server.fail_booking=True
        result=self.run_import(req,server);self.assertFalse(result['import_completed']);self.assertEqual(len(server.templates),1)
        # Simulate the server having accepted the timed-out booking.
        server.writes.pop();server.send(server,'POST','/app/templateReservation',{'thatDay':req['date']},self.root/'accepted')
        before=len(server.writes)
        retry={**copy.deepcopy(req),'request_id':str(uuid.uuid4()),'reconcile_of':req['request_id']}
        transfers.accept(self.store,[self.envelope(retry)],self.cap);self.assertTrue(self.run_import(req,server)['import_completed'])
        self.assertEqual(len(server.writes),before);self.assertEqual(len(self.store.library(self.ids[101])),2)
    def test_same_id_changed_payload_is_rejected(self):
        req=self.request();transfers.accept(self.store,[self.envelope(req)],self.cap);req['weights']['1']='9'
        with self.assertRaises(FamilyError):transfers.accept(self.store,[self.envelope(req)],self.cap)


    def test_native_account_mismatch_rejects_before_manufacturer_reads_or_writes(self):
        req=self.request(101);transfers.accept(self.store,[self.envelope(req)],self.cap)
        with patch('history_weights.device_reader') as reader:
            result=transfers.run(self.path,'fake-adb','fake-device',self.cap,req['request_id'],self.root/'transfers',active_profile_id=self.ids[102]);reader.assert_not_called()
        self.assertEqual(result['error'],'active_speediance_profile_changed')


class NativePayloadTests(unittest.TestCase):
    def test_odd_side_seconds_preserve_requested_total(self):
        content=self.content(True);content['exercises'][0]['duration_seconds']=45
        row=native.build(content,{2:group(side=1)},{'1':'8'},'MC60 synthetic')['actionLibraryList'][0]
        self.assertEqual(row['setsAndReps'],'22,23,22,23')
    def content(self,timed=False):return {'exercises':[{'movement_id':2,'sets':2,'rest_seconds':30,'phase':'main',**({'duration_seconds':60} if timed else {'repetitions':6})}]}
    def test_native_side_modes_and_units_are_explicit(self):
        for timed in (False,True):
            body=native.build(self.content(timed),{2:group(side=1)},{'1':'8.5'},'MC60 synthetic')
            row=body['actionLibraryList'][0]
            self.assertEqual(row['leftRight'],'1,2,1,2');self.assertEqual(row['breakTime2'],'0,30,0,30')
            self.assertEqual(row['setsAndReps'],'30,30,30,30' if timed else '6,6,6,6')
            self.assertEqual(row['selectCompletionMethod'],'0,0,0,0' if timed else '1,1,1,1')
            from template_transfer import editor_wire_body_kg
            self.assertEqual(editor_wire_body_kg(body)['actionLibraryList'][0]['weights'],'18.7,18.7,18.7,18.7')
    def test_unknown_weights_variant_or_metric_cannot_compile(self):
        for g,weights in ((group(),{}),(dict(group(),plate='2'),{'1':'8'}),(dict(group(),actionLibraryList=[]),{'1':'8'})):
            with self.assertRaises(FamilyError):native.build(self.content(),{2:g},weights,'MC60 synthetic')
    def test_bodyweight_exercises_never_acquire_invented_cable_weights(self):
        body=native.build(self.content(True),{2:group(device=0)},{},'MC60 synthetic')
        self.assertEqual(body['actionLibraryList'][0]['weights'],'0,0')
        with self.assertRaises(FamilyError):native.build(self.content(True),{2:group(device=0)},{'1':'8'},'MC60 synthetic')


if __name__=='__main__':unittest.main()
