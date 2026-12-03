import copy
import json
from pathlib import Path
import sys
import time
import unittest
import uuid
from unittest.mock import Mock,patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import family_planner as f
import chatgpt_planner as p
import test_family_planner as fixtures

class GenerationTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown
    def request(self,uid=101):
        data={'schema_version':1,'request_id':str(uuid.uuid4()),'profile_id':self.ids[uid],'created_at_epoch':int(time.time()),
              'options':{'duration_minutes':15,'kind':'pull','warm_up':False,'cool_down':False,'low_setup':True,'rest_seconds':30,'notes':''}}
        return data
    def put(self,request):self.store.import_workout_requests([request],self.cap);return request['request_id']
    def reply(self,choice=0):
        return {'result':'draft','name':'Synthetic pull draft','estimated_minutes':15,'exercises':[
            {'choice_id':choice,'phase':'main','sets':2,'repetitions':6,'duration_seconds':None,'rest_seconds':30}]}
    def client(self,reply=None):
        client=Mock();client.models.return_value=[{'slug':'synthetic-model','display_name':'Synthetic'}];client.infer.return_value=reply or self.reply();return client
    def test_response_schema_fixes_rest_per_phase_and_requested_phases(self):
        options=self.request()['options'];options['warm_up']=True
        branches=p.response_schema(options)['properties']['exercises']['items']['anyOf']
        by_phase={x['properties']['phase']['enum'][0]:x for x in branches}
        self.assertEqual(set(by_phase),{'warm_up','main'})
        self.assertEqual(by_phase['main']['properties']['rest_seconds']['enum'],[30])
        self.assertEqual(by_phase['warm_up']['properties']['rest_seconds']['enum'],[0,30])
        self.assertNotIn('enum',p.SCHEMA['properties']['exercises']['items']['properties']['rest_seconds'])

    def test_fast_model_policy_obeys_catalog_and_supported_effort(self):
        catalog=[{'slug':'gpt-6.2-astra'},{'slug':'gpt-6.2-sol','supported_reasoning_levels':['low','medium']}]
        self.assertEqual(p.model_policy(catalog),('gpt-6.2-sol','low'))
        self.assertEqual(p.model_policy([{'slug':'gpt-6-luna'}]),('gpt-6-luna','low'))
        self.assertEqual(p.model_policy([{'slug':'gpt-6.2-sol','supported_reasoning_levels':['medium']}]),('gpt-6.2-sol',None))
        for args in (([],None),([{'slug':'gpt-6.2-astra'}],None),(catalog,'unavailable')):
            with self.assertRaises(f.FamilyError):p.model_policy(*args)
        client=self.client();client.models.return_value=catalog
        p.generate(self.store,self.put(self.request()),client,self.cap,owner_initiated=True)
        self.assertEqual(client.infer.call_args.args[0],'gpt-6.2-sol')
        self.assertEqual(client.infer.call_args.kwargs,{'reasoning_effort':'low'})

    def test_owner_generation_yields_unapproved_draft_and_no_credentials_or_identity_in_input(self):
        r=self.request();client=self.client();result=p.generate(self.store,self.put(r),client,self.cap,owner_initiated=True)
        self.assertEqual(result['status'],'draft');self.assertFalse(result['selectable']);self.assertIsNone(result['approved_at'])
        sent=json.dumps(client.infer.call_args.args[2]);self.assertNotIn(self.cap,sent);self.assertNotIn(self.ids[101],sent);self.assertNotIn('Owner',sent)
        self.assertEqual(result['content']['exercises'][0]['rest_seconds'],30)
        self.assertNotIn('weight_kg',result['content']['exercises'][0])
        preview=p.request_status(self.store)[0]['preview']['import_preview']
        self.assertEqual(preview['exercises'][0]['sets'][0]['repetitions'],6)
        self.assertFalse(preview['parent_approval_required']);self.assertFalse(preview['ready_to_write'])
        again=p.generate(self.store,r['request_id'],client,self.cap,owner_initiated=True)
        self.assertEqual(again['plan_id'],result['plan_id']);self.assertEqual(client.infer.call_count,1)
    def test_bridge_reports_completion_only_after_historical_load_check(self):
        import chatgpt_bridge as bridge
        from speediance_api import ApiReadError
        self.store.pair_parent_device(self.cap,self.root/'pair.json',self.root/'code')
        for unavailable in (False,True):
            signed=self.request();now=int(time.time())
            claim={'purpose':'workout_generation','device_id':self.store._parent_device()['device_id'],'request':copy.deepcopy(signed),'issued_at_epoch':now,'expires_at_epoch':now+600}
            signed['authorization']=self.store._device_envelope(claim);rid=self.put(signed);client=self.client()
            observed=[]
            def weights(*args):
                observed.append(self.store.db.execute('SELECT status FROM workout_requests WHERE request_id=?',(rid,)).fetchone()[0])
                self.assertEqual(observed[-1],'generating')
                if unavailable:raise ApiReadError('Synthetic missing history')
            with patch('active_profile.device',return_value={'profile_id':signed['profile_id']}),patch.object(bridge,'ChatGPT',return_value=client),patch.object(bridge,'sync_device'),patch('history_weights.device_reader',return_value=object()),patch('history_weights.refresh_candidates',side_effect=AssertionError('Candidate scan must not delay interactive generation')),patch('history_weights.refresh',side_effect=weights):
                result=bridge.job(self.path,'synthetic-adb','synthetic-device',self.cap,rid)
            self.assertTrue(result['draft_ready']);self.assertEqual(observed,['generating'])
            self.assertEqual(self.store.db.execute('SELECT status FROM workout_requests WHERE request_id=?',(rid,)).fetchone()[0],'draft_ready')
            self.assertEqual(client.infer.call_count,1)
    def test_automatic_generation_requires_request_specific_owner_authorization(self):
        self.store.pair_parent_device(self.cap,self.root/'pair.json',self.root/'code')
        r=self.request();self.put(r);client=self.client()
        with self.assertRaises(f.FamilyError):p.generate(self.store,r['request_id'],client,self.cap)
        client.infer.assert_not_called()
        signed=self.request();now=int(time.time())
        claim={'purpose':'workout_generation','device_id':self.store._parent_device()['device_id'],'request':copy.deepcopy(signed),'issued_at_epoch':now,'expires_at_epoch':now+600}
        signed['authorization']=self.store._device_envelope(claim)
        result=p.generate(self.store,self.put(signed),client,self.cap)
        self.assertEqual(result['status'],'draft')
        changed=copy.deepcopy(signed);changed['options']['duration_minutes']=30
        with self.assertRaises(f.FamilyError):p.verify_generation_authorization(self.store,changed)
    def test_bad_output_cannot_approve_use_unknown_movements_or_invent_weights(self):
        for change in ['status','unknown','weight','phase','duration','rest']:
            reply=self.reply()
            if change=='status':reply['status']='approved'
            elif change=='unknown':reply['exercises'][0]['choice_id']=999
            elif change=='weight':reply['exercises'][0]['weight_kg']=20
            elif change=='phase':reply['exercises'][0]['phase']='warm_up'
            elif change=='duration':reply['estimated_minutes']=30
            else:reply['exercises'][0]['rest_seconds']=60
            with self.subTest(change=change):
                with self.assertRaises(f.FamilyError):p.generate(self.store,self.put(self.request()),self.client(reply),self.cap,owner_initiated=True)
        self.assertEqual(self.store.library(self.ids[101]),[])
    def test_main_and_auxiliary_exclusions_are_filtered_before_model_access(self):
        self.store.sync(self.ids[101],fixtures.snapshot(101,muscles=[11],movements=[2]))
        r=self.request();r['options']['kind']='full_body';client=self.client()
        plan=p.generate(self.store,self.put(r),client,self.cap,owner_initiated=True)
        titles=[m['title'] for m in client.infer.call_args.args[2]['catalog']]
        self.assertEqual(titles,['Raise']);self.assertEqual(plan['content']['exercises'][0]['movement_id'],5)

    def test_explicit_no_core_is_preserved_in_generated_content_and_request_validation(self):
        request=self.request();request['options']['avoid_core']=True
        plan=p.generate(self.store,self.put(request),self.client(),self.cap,owner_initiated=True)
        self.assertTrue(plan['content']['avoid_core']);self.assertFalse(plan['conflicts']);self.assertEqual(plan['status'],'draft')
        bad=copy.deepcopy(request['options']);bad['avoid_core']='true'
        with self.assertRaises(f.FamilyError):f.clean_workout_options(bad)

    def test_variety_rotates_catalog_without_reintroducing_core_and_is_stable_per_request(self):
        data=fixtures.snapshot(101)
        data['exercise_catalog']=[{'movement_id':i,'title':'Synthetic '+str(i),'main_muscle_ids':[1],'auxiliary_muscle_ids':[],
                                  'metadata_complete':True,'training_part_id':13,'accessories':[],'accessories_known':True} for i in range(100,160)]
        data['exercise_catalog'].append({'movement_id':99,'title':'Dead Bug','main_muscle_ids':[2],'auxiliary_muscle_ids':[], 'metadata_complete':True})
        self.store.sync(self.ids[101],data);ctx=self.store.context(self.ids[101]);options={'kind':'full_body','avoid_core':True}
        first=p.candidate_pool(self.store,ctx,options,limit=10,seed='request-a')
        again=p.candidate_pool(self.store,ctx,options,limit=10,seed='request-a')
        other=p.candidate_pool(self.store,ctx,options,limit=10,seed='request-b')
        self.assertEqual(first,again);self.assertNotEqual(first,other);self.assertNotIn(99,{x['movement_id'] for x in first+other})
        plan=self.store.draft(self.ids[101],{'kind':'full_body','duration_minutes':60,'exercises':[{'movement_id':first[0]['movement_id'],'sets':2,'repetitions':10}]})
        refreshed=p.candidate_pool(self.store,self.store.context(self.ids[101]),options,limit=10,seed='request-a')
        self.assertNotIn(first[0]['movement_id'],{x['movement_id'] for x in refreshed})
        self.assertIn(first[0]['movement_id'],p.recent_suggestion_ids(self.store,self.ids[101]))
        self.assertFalse(p.recent_suggestion_ids(self.store,self.ids[102]))
    def test_constraint_change_during_inference_rejects_output_without_plan(self):
        client=self.client()
        def infer(*args):self.store.sync(self.ids[101],fixtures.snapshot(101,muscles=[1]));return self.reply()
        client.infer.side_effect=infer
        with self.assertRaises(f.FamilyError):p.generate(self.store,self.put(self.request()),client,self.cap,owner_initiated=True)
        self.assertEqual(self.store.library(self.ids[101]),[])
    def test_live_empty_complaint_timestamp_refresh_does_not_discard_valid_draft(self):
        def refresh():
            data=fixtures.snapshot(101)
            data['injury_restrictions']['other_discomfort']['source_updated_at']='2026-12-02T22:00:00+00:00'
            self.store.sync(self.ids[101],data)
        result=p.generate(self.store,self.put(self.request()),self.client(),self.cap,owner_initiated=True,refresh_after_inference=refresh)
        self.assertEqual(result['status'],'draft');self.assertFalse(result['conflicts'])
    def test_children_and_child_information_never_reach_cloud_and_parent_rules_remain(self):
        r=self.request(201)
        # Simulate a future/malformed local caller; the cloud boundary still rejects the child profile.
        self.store.db.execute('INSERT INTO workout_requests VALUES(?,?,?,?,?,?)',(r['request_id'],r['profile_id'],f.digest(r),f.encoded(r),'awaiting_planning',f.now_iso()));self.store.db.commit()
        client=self.client()
        with self.assertRaises(f.FamilyError):p.generate(self.store,r['request_id'],client,self.cap,owner_initiated=True)
        r=self.request();r['options']['notes']='Please include Explorer in this workout'
        with self.assertRaises(f.FamilyError):p.generate(self.store,self.put(r),client,self.cap,owner_initiated=True)
        client.infer.assert_not_called()
        local=self.store.draft(self.ids[201],fixtures.payload())
        self.assertEqual(local['status'],'pending_parent');self.assertFalse(local['selectable'])
    def test_abdominal_profile_adds_effective_core_guard_to_model_and_plan(self):
        self.store.sync(self.ids[101],fixtures.snapshot(101,muscles=[11]));client=self.client();plan=p.generate(self.store,self.put(self.request()),client,self.cap,owner_initiated=True)
        self.assertTrue(client.infer.call_args.args[2]['request']['avoid_core']);self.assertTrue(plan['content']['avoid_core'])
    def test_selected_muscles_filter_primary_targets_and_preserve_exclusions(self):
        ctx=self.store.context(self.ids[101]);opts=self.request()['options'];opts['muscle_ids']=[1]
        clean=f.clean_workout_options(opts);pool=p.candidate_pool(self.store,ctx,clean)
        self.assertTrue(pool);self.assertTrue(all(1 in e['main_muscle_ids'] for e in pool))
        for invalid in ([True],[0],[1,1],'1'):
            with self.assertRaises(f.FamilyError):f.clean_workout_options({**opts,'muscle_ids':invalid})
        request=self.request();request['options']['muscle_ids']=[999999]
        with self.assertRaises(f.FamilyError):p.generate(self.store,self.put(request),self.client(),self.cap,owner_initiated=True)
    def test_unknown_and_unreviewed_complaints_block_generation(self):
        self.store.sync(self.ids[101],fixtures.snapshot(101,text='SYNTHETIC_PROTECTED_COMPLAINT'))
        client=self.client()
        with self.assertRaises(f.FamilyError):p.generate(self.store,self.put(self.request()),client,self.cap,owner_initiated=True)
        client.infer.assert_not_called()

    def test_expired_import_is_idempotent_but_new_expired_authorization_is_rejected(self):
        self.store.pair_parent_device(self.cap,self.root/'pair.json',self.root/'code')
        request=self.request();now=int(time.time())
        claim={'purpose':'workout_generation','device_id':self.store._parent_device()['device_id'],'request':copy.deepcopy(request),'issued_at_epoch':now-20,'expires_at_epoch':now+100}
        request['authorization']=self.store._device_envelope(claim);self.put(request)
        from unittest.mock import patch
        with patch('chatgpt_planner.time.time',return_value=now+200):
            self.assertEqual(self.store.import_workout_requests([request],self.cap)['imported'],0)
        with self.assertRaises(f.FamilyError):self.store.import_parent_receipts([request['authorization']],self.cap)

    def test_warm_up_and_cool_down_flags_are_not_silently_ignored(self):
        options=self.request()['options'];options['warm_up']=True;pool=[{'movement_id':2}]
        with self.assertRaises(f.FamilyError):p.validated_content(self.reply(),pool,options)
        reply=self.reply();warm=copy.deepcopy(reply['exercises'][0]);warm.update(phase='warm_up',rest_seconds=0)
        reply['exercises'].insert(0,warm)
        self.assertEqual(p.validated_content(reply,pool,options)['exercises'][0]['phase'],'warm_up')

    def test_signed_unicode_whitespace_is_normalized_without_changing_request_authority(self):
        self.store.pair_parent_device(self.cap,self.root/'pair.json',self.root/'code')
        request=self.request();request['options']['notes']='\u00a0calmer\u00a0';now=int(time.time())
        claim={'purpose':'workout_generation','device_id':self.store._parent_device()['device_id'],'request':copy.deepcopy(request),'issued_at_epoch':now,'expires_at_epoch':now+600}
        request['authorization']=self.store._device_envelope(claim);self.put(request)
        saved=json.loads(self.store.db.execute('SELECT payload FROM workout_requests WHERE request_id=?',(request['request_id'],)).fetchone()[0])
        self.assertEqual(saved['options']['notes'],'calmer');p.verify_generation_authorization(self.store,saved)

if __name__=='__main__':unittest.main()
