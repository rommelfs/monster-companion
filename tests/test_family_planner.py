import copy
from datetime import datetime, timezone, timedelta
import json
from pathlib import Path
import sys
import tempfile
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import family_planner as f


def snapshot(uid, *, muscles=(), movements=(), text=''):
    def move(key,title,main,aux,complete=True):
        return {'movement_id':key,'title':title,'main_muscle_ids':main,'auxiliary_muscle_ids':aux,'metadata_complete':complete}
    return {'server_type':10,'app_user_id':uid,'account_verified':True,'fetched_at':f.now_iso(),
            'blacklist':{'status':'available','complete_for_returned_catalog':True,'movements':[{'movement_id':x} for x in movements]},
            'injury_restrictions':{'body_exclusions':{'status':'available','complete_for_returned_selection_catalog':True,'excluded_muscles':[{'muscle_config_id':x} for x in muscles]},
                                    'other_discomfort':{'status':'available','text':text,'source_updated_at':'2026-01-01T00:00:00+00:00','raw_show_injury':1,'raw_update_success':True}},
            'muscle_freshness':{'status':'available','source_updated_at':None},
            'exercise_catalog':[move(1,'Press',[2],[7,11]),move(2,'Row',[1],[6]),move(3,'Core',[11],[]),
                                move(4,'Unknown',None,None,False),move(5,'Raise',[4],[])]}


def payload(movement=2):
    return {'kind':'pull','duration_minutes':20,'exercises':[{'movement_id':movement,'sets':2,'repetitions':6}]}


class FamilyTests(unittest.TestCase):
    def test_empty_complaint_response_time_is_not_a_restriction_change(self):
        pid=self.ids[101];before=self.store.context(pid)
        data=snapshot(101);data['injury_restrictions']['other_discomfort']['source_updated_at']='2026-12-02T22:00:00+00:00'
        after=self.store.sync(pid,data)
        self.assertEqual(before['constraints_hash'],after['constraints_hash'])
        self.assertEqual(after['snapshot']['complaint']['source_updated_at'],'2026-12-02T22:00:00+00:00')

    def test_nonempty_complaint_timestamp_and_processing_flags_remain_significant(self):
        pid=self.ids[101];data=snapshot(101,text='Synthetic restriction');before=self.store.sync(pid,data)
        data['injury_restrictions']['other_discomfort']['source_updated_at']='2026-12-02T22:00:00+00:00'
        after=self.store.sync(pid,data);self.assertNotEqual(before['constraints_hash'],after['constraints_hash'])
        before=self.store.sync(pid,snapshot(101));data=snapshot(101)
        data['injury_restrictions']['other_discomfort']['raw_update_success']=False
        after=self.store.sync(pid,data);self.assertNotEqual(before['constraints_hash'],after['constraints_hash'])
        self.assertIn('complaint_processing_state_unknown',after['blocking_reasons'])

    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.root=Path(self.tmp.name)
        self.path=self.root/'family'/'profiles.sqlite';self.keypath=self.root/'family'/'owner.key'
        self.store=f.FamilyStore(self.path)
        self.manifest={'profiles':[{'server_type':10,'app_user_id':101,'display_name':'Owner','role':'adult','owner':True},
                                   {'server_type':10,'app_user_id':102,'display_name':'Adult','role':'adult'},
                                   {'server_type':10,'app_user_id':201,'display_name':'Explorer','role':'child','age':9},
                                   {'server_type':10,'app_user_id':202,'display_name':'Inventor','role':'child','age':12}]}
        profiles=self.store.bootstrap(self.manifest,self.keypath);self.cap=self.keypath.read_text().strip()
        self.ids={p['app_user_id']:p['profile_id'] for p in profiles}
        for uid,pid in self.ids.items():self.store.sync(pid,snapshot(uid))

    def tearDown(self):
        self.store.close();self.tmp.cleanup()

    def draft(self,uid=201,movement=2):return self.store.draft(self.ids[uid],payload(movement))

    def approve(self,plan):
        return self.store.approve(plan['profile_id'],plan['plan_id'],plan['version'],plan['content_hash'],plan['constraints_hash'],self.cap)

    def test_device_refresh_targets_one_bound_account_and_requires_its_session(self):
        from types import SimpleNamespace
        from unittest.mock import patch,Mock
        sessions=[SimpleNamespace(server_type=10,app_user_id=uid) for uid in self.ids]
        with patch('speediance_api.WebConfig.download'),patch('speediance_api.load_device_sessions',return_value=(sessions,None)),patch('speediance_api.ProfileApi') as factory:
            factory.side_effect=lambda cfg,session:Mock(context=Mock(return_value=snapshot(session.app_user_id)))
            reports=f.sync_device(self.store,'adb','synthetic-device','2026-12-02',profile_id=self.ids[101])
            self.assertEqual([x['profile_id'] for x in reports],[self.ids[101]])
            self.assertEqual(factory.call_count,1);self.assertEqual(factory.call_args.args[1].app_user_id,101)
            factory.reset_mock()
            self.assertEqual(len(f.sync_device(self.store,'adb','synthetic-device','2026-12-02')),4)
            self.assertEqual(factory.call_count,4)
        with patch('speediance_api.WebConfig.download'),patch('speediance_api.load_device_sessions',return_value=([x for x in sessions if x.app_user_id!=101],None)),patch('speediance_api.ProfileApi') as factory:
            with self.assertRaises(f.FamilyError):f.sync_device(self.store,'adb','synthetic-device','2026-12-02',profile_id=self.ids[101])
            factory.assert_not_called()

    def test_profile_binding_rejects_cross_account_sync_without_overwriting(self):
        pid=self.ids[201];before=self.store.context(pid)
        with self.assertRaises(f.FamilyError):self.store.sync(pid,snapshot(202,muscles=[11],text='OTHER_PROFILE'))
        self.assertEqual(self.store.context(pid),before)
        self.assertNotEqual(self.ids[201],self.ids[202])

    def test_blocks_main_and_auxiliary_muscles_and_vendor_blacklist(self):
        pid=self.ids[101];self.store.sync(pid,snapshot(101,muscles=[11],movements=[2]))
        self.assertEqual([x['movement_id'] for x in self.store.exercise_options(pid)],[5])
        self.store.set_preferences(pid,{'excluded_movement_ids':[]},self.cap)
        self.assertIn(2,self.store.context(pid)['blocked_movement_ids'])
        self.store.set_preferences(pid,{'excluded_muscle_ids':[4]},self.cap)
        self.assertEqual(self.store.exercise_options(pid),[])

    def test_generic_whole_body_tag_does_not_prove_excluded_muscle_is_avoided(self):
        pid=self.ids[101];data=snapshot(101)
        data['exercise_catalog'].extend([
            {'movement_id':77,'title':'Synthetic generic movement','main_muscle_ids':[16],'auxiliary_muscle_ids':[], 'metadata_complete':True},
            {'movement_id':78,'title':'Synthetic broad region','main_muscle_ids':[2],'auxiliary_muscle_ids':[], 'training_part_id':18,'metadata_complete':True}])
        self.store.sync(pid,data)
        plan=self.store.draft(pid,{'kind':'full_body','duration_minutes':20,'exercises':[{'movement_id':77,'sets':2,'repetitions':6}]})
        self.assertTrue(self.approve(plan)['selectable'])
        data['injury_restrictions']['body_exclusions']['excluded_muscles']=[{'muscle_config_id':11}]
        self.store.sync(pid,data)
        checked=self.store.plan(pid,plan['plan_id'],plan['version'])
        self.assertFalse(checked['selectable']);self.assertIn('restriction_coverage_unknown',[x['code'] for x in checked['conflicts']])
        options={x['movement_id'] for x in self.store.exercise_options(pid)}
        self.assertNotIn(77,options);self.assertNotIn(78,options)
        from chatgpt_planner import candidate_pool
        pool=candidate_pool(self.store,self.store.context(pid),{'kind':'full_body'})
        self.assertFalse({77,78}&{x['movement_id'] for x in pool})
        with self.assertRaises(f.FamilyError):self.approve(checked)

    def test_profile_abdominal_exclusion_always_enforces_strict_core_guard(self):
        data=snapshot(101,muscles=[11]);data['exercise_catalog'].append({'movement_id':99,'title':'Langhantel-Hüftheben','main_muscle_ids':[10],'auxiliary_muscle_ids':[9],'metadata_complete':True})
        pid=self.ids[101];old=self.store.context(pid)['constraints_hash'];self.store.sync(pid,data)
        plan=self.store.draft(pid,payload(99));self.assertTrue(any(x['code']=='core_excluded' for x in plan['conflicts']))
        self.assertNotEqual(old,plan['constraints_hash'])
        from chatgpt_planner import candidate_pool
        self.assertNotIn(99,[x['movement_id'] for x in candidate_pool(self.store,self.store.context(pid),{'kind':'full_body'})])
    def test_explicit_no_core_survives_plan_storage_and_checks_titles_and_accessory_muscles(self):
        pid=self.ids[101];data=snapshot(101)
        data['exercise_catalog'].extend([
            {'movement_id':91,'title':'Dead Bug','main_muscle_ids':[2],'auxiliary_muscle_ids':[], 'metadata_complete':True},
            {'movement_id':92,'title':'Synthetic pull','main_muscle_ids':[1],'auxiliary_muscle_ids':[17], 'metadata_complete':True}])
        self.store.sync(pid,data)
        for key in (3,91,92):
            plan=self.store.draft(pid,{**payload(key),'avoid_core':True})
            self.assertTrue(plan['content']['avoid_core']);self.assertFalse(plan['selectable'])
            self.assertIn('core_excluded',[x['code'] for x in plan['conflicts']])
        normal=self.store.draft(pid,{**payload(2),'avoid_core':True});self.assertFalse(normal['conflicts'])
        from chatgpt_planner import candidate_pool
        self.assertFalse({3,91,92}&{x['movement_id'] for x in candidate_pool(self.store,self.store.context(pid),{'kind':'full_body','avoid_core':True})})
        with self.assertRaises(f.FamilyError):self.store.draft(pid,{**payload(2),'avoid_core':'true'})
        for title in ('Langhantel-Hüftheben','Glute Bridge','Unterarmstütz','Rumpfrotation'):
            self.assertTrue(f.core_or_unclear({'title':title,'main_muscle_ids':[10],'auxiliary_muscle_ids':[],'metadata_complete':True}))

    def test_child_suggestions_never_expose_unapproved_drafts(self):
        for uid in (201,202):
            p=self.draft(uid)
            self.assertEqual(p['status'],'pending_parent');self.assertFalse(p['selectable'])
            suggestions=self.store.suggestions(self.ids[uid])
            self.assertEqual(suggestions['approved_plans'],[]);self.assertEqual(suggestions['exercise_options'],[])
            self.assertTrue(p['content']['name'].startswith('Abenteuer'))
        with self.assertRaises(f.FamilyError):self.store.exercise_options(self.ids[201],prepare_child_draft=True,capability='child')
        self.assertTrue(self.store.exercise_options(self.ids[201],prepare_child_draft=True,capability=self.cap))

    def test_cannot_inject_approval_fields_or_approve_without_owner_capability(self):
        with self.assertRaises(f.FamilyError):self.store.draft(self.ids[201],{**payload(),'status':'approved'})
        p=self.draft()
        for cap in (None,'child','another adult'):
            with self.assertRaises(f.FamilyError):self.store.approve(p['profile_id'],p['plan_id'],p['version'],p['content_hash'],p['constraints_hash'],cap)
        self.assertEqual(self.store.plan(p['profile_id'],p['plan_id'],1)['status'],'pending_parent')

    def test_owner_approval_is_specific_to_content_and_current_constraints(self):
        p=self.draft()
        with self.assertRaises(f.FamilyError):self.store.approve(p['profile_id'],p['plan_id'],1,'wrong',p['constraints_hash'],self.cap)
        self.store.sync(p['profile_id'],snapshot(201,muscles=[4]))
        with self.assertRaises(f.FamilyError):self.approve(p)
        current=self.store.plan(p['profile_id'],p['plan_id'],1)
        self.assertTrue(self.approve(current)['selectable'])

    def test_revisions_require_new_approval_and_keep_old_approved_version(self):
        original=self.approve(self.draft());revised=self.store.draft(original['profile_id'],{**payload(),'duration_minutes':25},original['plan_id'])
        self.assertEqual(revised['version'],2);self.assertEqual(revised['status'],'pending_parent')
        self.assertFalse(revised['selectable'])
        self.assertEqual(self.store.suggestions(original['profile_id'])['approved_plans'][0]['version'],1)
        self.assertEqual(self.store.plan(original['profile_id'],original['plan_id'],1)['content_hash'],original['content_hash'])
        with self.assertRaises(f.FamilyError):self.store.draft(self.ids[202],payload(),original['plan_id'])
        with self.assertRaises(f.FamilyError):self.store.plan(self.ids[202],original['plan_id'],1)

    def test_saved_approvals_and_profiles_survive_reopening(self):
        p=self.approve(self.draft());self.store.close();self.store=f.FamilyStore(self.path)
        self.assertTrue(self.store.plan(p['profile_id'],p['plan_id'],1)['selectable'])
        self.assertEqual(len(self.store.profiles()),4)
        self.assertEqual(self.path.stat().st_mode&0o777,0o600);self.assertEqual(self.keypath.stat().st_mode&0o777,0o600)

    def test_new_restrictions_disable_existing_plan_without_mutating_or_deleting(self):
        p=self.approve(self.draft());self.store.sync(p['profile_id'],snapshot(201,muscles=[1]))
        current=self.store.plan(p['profile_id'],p['plan_id'],1)
        self.assertEqual(current['status'],'approved');self.assertEqual(current['content_hash'],p['content_hash'])
        self.assertFalse(current['selectable']);self.assertEqual(self.store.suggestions(p['profile_id'])['approved_plans'],[])
        self.assertTrue(any(x['code']=='muscle_excluded' for x in current['conflicts']))

    def test_unknown_stale_and_processing_sources_block_proposals(self):
        for changes in ('partial','stale','processing','future'):
            data=snapshot(101)
            if changes=='partial':data['injury_restrictions']['body_exclusions']={'status':'error'}
            elif changes=='stale':data['fetched_at']=(datetime.now(timezone.utc)-timedelta(hours=25)).isoformat()
            elif changes=='future':data['fetched_at']=(datetime.now(timezone.utc)+timedelta(hours=1)).isoformat()
            else:data['injury_restrictions']['other_discomfort']['raw_update_success']=False
            ctx=self.store.sync(self.ids[101],data)
            self.assertTrue(ctx['blocking_reasons']);self.assertEqual(self.store.exercise_options(self.ids[101]),[])

    def test_complaint_requires_explicit_structured_review_and_updates_invalidate_review(self):
        pid=self.ids[101];ctx=self.store.sync(pid,snapshot(101,text='SYNTHETIC_CLINICAL_NOTE'))
        self.assertIn('complaint_review_required',ctx['blocking_reasons']);self.assertEqual(self.store.exercise_options(pid),[])
        with self.assertRaises(f.FamilyError):self.store.review_complaint(pid,ctx['complaint_hash'],self.cap,decision='structured_exclusions',note='checked')
        reviewed=self.store.review_complaint(pid,ctx['complaint_hash'],self.cap,decision='structured_exclusions',note='Explicit local restriction',muscle_ids=[11])
        self.assertFalse(reviewed['blocking_reasons']);self.assertNotIn(1,[x['movement_id'] for x in self.store.exercise_options(pid)])
        changed=self.store.sync(pid,snapshot(101,text='CHANGED_SYNTHETIC_NOTE'))
        self.assertIn('complaint_review_required',changed['blocking_reasons']);self.assertIn(11,changed['excluded_muscle_ids'])
        self.assertNotIn('SYNTHETIC_CLINICAL_NOTE',json.dumps(self.store.context(self.ids[102])))

    def test_manual_complaint_review_does_not_enable_auto_candidates_or_old_approvals(self):
        p=self.approve(self.draft());pid=p['profile_id'];ctx=self.store.sync(pid,snapshot(201,text='SYNTHETIC_MANUAL_REVIEW'))
        self.store.review_complaint(pid,ctx['complaint_hash'],self.cap,decision='manual_plans_only',note='Individual plan inspection required')
        self.assertEqual(self.store.exercise_options(pid,prepare_child_draft=True,capability=self.cap),[])
        self.assertFalse(self.store.plan(pid,p['plan_id'],1)['selectable'])
        revised=self.store.draft(pid,p['content'],p['plan_id']);self.assertTrue(self.approve(revised)['selectable'])

    def test_wishes_are_isolated_and_survive_vendor_sync(self):
        pid=self.ids[201];self.store.set_preferences(pid,{'kind':'legs','duration_minutes':15},self.cap)
        self.store.sync(pid,snapshot(201));self.assertEqual(self.store.context(pid)['preferences']['kind'],'legs')
        self.assertEqual(self.store.context(self.ids[202])['preferences'],{})
        self.store.set_preferences(pid,{'excluded_movement_ids':[2]},self.cap)
        self.assertEqual(self.store.context(pid)['preferences']['duration_minutes'],15)

    def test_missing_metadata_is_never_an_allowed_exercise_and_freshness_is_unknown(self):
        result=self.store.suggestions(self.ids[101]);self.assertNotIn(4,[x['movement_id'] for x in result['exercise_options']])
        self.assertEqual(result['muscle_freshness_status'],'unknown')
        p=self.store.draft(self.ids[101],payload(4))
        with self.assertRaises(f.FamilyError):self.approve(p)

    def test_bootstrap_does_not_promote_child_or_rebind_owner_or_overwrite_key(self):
        bad=copy.deepcopy(self.manifest);bad['profiles'][2]['role']='adult';bad['profiles'][2]['age']=20
        with self.assertRaises(f.FamilyError):self.store.bootstrap(bad,self.keypath)
        self.assertEqual(self.store.profile(self.ids[201])['role'],'child')
        key=self.keypath.read_text();self.store.bootstrap(self.manifest,self.keypath);self.assertEqual(self.keypath.read_text(),key)

    def test_snapshot_projection_discards_credentials_and_unrelated_health_data(self):
        data=snapshot(101);data.update(token='SECRET_CREDENTIAL',unrelatedHealth={'value':'OTHER_HEALTH'})
        ctx=self.store.sync(self.ids[101],data);out=json.dumps(ctx)
        self.assertNotIn('SECRET_CREDENTIAL',out);self.assertNotIn('OTHER_HEALTH',out)

    def test_device_mirror_exports_only_selectable_approvals_and_no_private_context(self):
        child=self.draft();self.draft(202)
        self.store.sync(self.ids[101],snapshot(101,text='PRIVATE_COMPLAINT'))
        before=self.store.device_view()
        for profile in before['profiles']:
            if profile['role']=='child':
                self.assertEqual(profile['approved_plans'],[])
                self.assertEqual(profile['exercise_ideas'],[])
        approved=self.approve(child)
        after=self.store.device_view()
        row=next(p for p in after['profiles'] if p['profile_id']==self.ids[201])
        self.assertEqual(row['approved_plans'][0]['version'],approved['version'])
        self.assertEqual(row['approved_plans'][0]['content']['exercises'][0]['title'],'Row')
        raw=json.dumps(after)
        for forbidden in ('PRIVATE_COMPLAINT',self.cap,'owner_key','app_user_id','complaint','pending_parent'):
            self.assertNotIn(forbidden,raw)
        self.store.sync(self.ids[201],snapshot(201,muscles=[1]))
        row=next(p for p in self.store.device_view()['profiles'] if p['profile_id']==self.ids[201])
        self.assertEqual(row['approved_plans'],[])
        self.assertEqual(len(self.store.library(self.ids[201])),1)

    def test_stale_device_mirror_expires_instead_of_extending_old_snapshot(self):
        from time import time
        data=snapshot(201);data['fetched_at']=(datetime.now(timezone.utc)-timedelta(hours=25)).isoformat()
        self.store.sync(self.ids[201],data)
        exported=self.store.device_view()
        self.assertLess(exported['expires_at_epoch'],time())
        row=next(p for p in exported['profiles'] if p['profile_id']==self.ids[201])
        self.assertFalse(row['context_ready'])

class ParentReceiptTests(unittest.TestCase):
    tearDown=FamilyTests.tearDown
    draft=FamilyTests.draft
    approve=FamilyTests.approve
    # Reuse synthetic profiles only; no real family credentials or approvals.
    def setUp(self):
        FamilyTests.setUp(self)
        self.setup_path=self.root/'setup.json';self.code_path=self.root/'code.txt'
        self.store.pair_parent_device(self.cap,self.setup_path,self.code_path)
        self.pair=json.loads(self.setup_path.read_text())

    def receipt(self,bundle,plan,**changes):
        import time,uuid
        data={'schema_version':1,'device_id':self.pair['device_id'],'bundle_id':bundle['bundle_id'],
              'event_id':str(uuid.uuid4()),'profile_id':plan['profile_id'],'plan_id':plan['plan_id'],
              'version':plan['version'],'content_hash':plan['content_hash'],'constraints_hash':plan['constraints_hash'],
              'approved_at_epoch':int(time.time()),**changes}
        return self.store._device_envelope(data)

    def test_pairing_requires_owner_and_cannot_be_replaced_silently(self):
        with self.assertRaises(f.FamilyError):self.store.pair_parent_device('wrong',self.root/'x',self.root/'y')
        with self.assertRaises(f.FamilyError):self.store.pair_parent_device(self.cap,self.root/'x',self.root/'y')
        self.assertEqual(self.setup_path.stat().st_mode&0o777,0o600)
        self.assertEqual(self.code_path.stat().st_mode&0o777,0o600)
        self.assertEqual(len(self.code_path.read_text().strip()),12)
        self.assertNotIn(self.cap,self.setup_path.read_text())

    def test_authenticated_review_contains_exact_pending_versions_only_for_children(self):
        p=self.draft();self.draft(202);self.draft(101)
        with self.assertRaises(f.FamilyError):self.store.parent_review('wrong')
        envelope=self.store.parent_review(self.cap);bundle=json.loads(envelope['payload'])
        self.assertEqual(len(bundle['profiles']),2)
        row=next(x for x in bundle['profiles'] if x['profile_id']==p['profile_id'])['plans'][0]
        self.assertEqual(row['content_hash'],p['content_hash']);self.assertEqual(row['titles']['2'],'Row')
        self.assertNotIn(self.cap,envelope['payload']);self.assertNotIn(self.pair['secret'],envelope['payload'])
        self.assertNotIn('app_user_id',envelope['payload'])

    def test_device_approval_round_trip_is_exact_and_idempotent(self):
        p=self.draft();bundle=json.loads(self.store.parent_review(self.cap)['payload']);event=self.receipt(bundle,p)
        self.assertEqual(self.store.import_parent_receipts([event],self.cap)['imported'],1)
        self.assertTrue(self.store.plan(p['profile_id'],p['plan_id'],1)['selectable'])
        self.assertEqual(self.store.import_parent_receipts([event],self.cap)['imported'],0)
        self.assertEqual(self.store.suggestions(self.ids[202])['approved_plans'],[])
        revised=self.store.draft(p['profile_id'],{**payload(),'duration_minutes':25},p['plan_id'])
        self.assertFalse(revised['selectable'])
        self.assertEqual(self.store.suggestions(p['profile_id'])['approved_plans'][0]['version'],1)

    def test_receipt_rejects_tampering_wrong_device_profile_version_and_hash(self):
        p=self.draft();bundle=json.loads(self.store.parent_review(self.cap)['payload'])
        event=self.receipt(bundle,p);event['mac']='0'*64
        with self.assertRaises(f.FamilyError):self.store.import_parent_receipts([event],self.cap)
        for field,value in [('device_id','other'),('profile_id',self.ids[202]),('version',2),('content_hash','wrong'),('constraints_hash','wrong'),('bundle_id','unknown')]:
            with self.subTest(field=field):
                event=self.receipt(bundle,p,**{field:value})
                with self.assertRaises(f.FamilyError):self.store.import_parent_receipts([event],self.cap)
        self.assertFalse(self.store.plan(p['profile_id'],p['plan_id'],1)['selectable'])

    def test_changed_constraints_and_expired_approval_window_are_not_bypassed(self):
        p=self.draft();bundle=json.loads(self.store.parent_review(self.cap)['payload'])
        for stamp in (bundle['exported_at_epoch']-1,bundle['expires_at_epoch']):
            with self.assertRaises(f.FamilyError):self.store.import_parent_receipts([self.receipt(bundle,p,approved_at_epoch=stamp)],self.cap)
        event=self.receipt(bundle,p);self.store.sync(p['profile_id'],snapshot(201,muscles=[1]))
        with self.assertRaises(f.FamilyError):self.store.import_parent_receipts([event],self.cap)
        self.assertFalse(self.store.plan(p['profile_id'],p['plan_id'],1)['selectable'])

    def test_review_with_conflicts_cannot_be_approved_by_device_receipt(self):
        p=self.draft(movement=4);bundle=json.loads(self.store.parent_review(self.cap)['payload'])
        with self.assertRaises(f.FamilyError):self.store.import_parent_receipts([self.receipt(bundle,p)],self.cap)
        self.store.sync(self.ids[201],snapshot(201,text='SYNTHETIC_PROTECTED_COMPLAINT'))
        review=self.store.parent_review(self.cap)
        self.assertIn('SYNTHETIC_PROTECTED_COMPLAINT',review['payload'])
        self.assertNotIn('SYNTHETIC_PROTECTED_COMPLAINT',json.dumps(self.store.device_view()))


if __name__=='__main__':unittest.main()
