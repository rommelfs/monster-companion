import copy
from datetime import datetime,timezone,timedelta
from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import training_context as t
import speediance_api as api
import family_planner as f
import test_family_planner as fixtures

class TrainingContextTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown
    def history(self,titles):
        now=datetime.now(timezone.utc);start=(now-timedelta(days=30)).date().isoformat();end=now.date().isoformat();rows=[]
        for i,title in enumerate(titles):
            b=int((now-timedelta(days=i+1)).timestamp()*1000)
            rows.append({'id':i+1,'startTimestamp':b-900000,'endTimestamp':b,'title':title})
        return t.project_history(rows,start,end,now=now)
    def sync(self,uid=101,titles=('Push','Pull'),**kwargs):
        snapshot=fixtures.snapshot(uid,**kwargs);snapshot['training_history']=self.history(titles)
        self.store.sync(self.ids[uid],snapshot)
    def test_only_latest_three_ended_records_sorted_not_local_drafts(self):
        h=self.history(['Push','Pull','Legs','Core']);self.assertEqual(len(h['records']),3)
        self.assertEqual([x['kind'] for x in h['records']],['push','pull','legs'])
        self.sync();self.store.draft(self.ids[101],fixtures.payload())
        self.assertEqual(len(t.display_context(self.store,self.ids[101])['training_history']['records']),2)
    def test_unknown_ambiguous_names_stay_unknown_and_are_not_assigned_raw_enum(self):
        h=self.history(['Freies Training','Push Pull Mix','Upper Body'])
        self.assertEqual([r['kind'] for r in h['records']],[None,None,'upper_body'])
        self.assertEqual(h['records'][0]['classification_basis'],'unknown')
    def test_response_wrappers_missing_title_and_wrong_timestamp_units_rejected(self):
        now=datetime.now(timezone.utc);day=now.date().isoformat()
        for data in ({'records':[]},[{'id':1,'startTimestamp':1,'endTimestamp':2,'title':'Push'}],
                     [{'id':1,'startTimestamp':int(now.timestamp()*1000)-50000,'endTimestamp':int(now.timestamp()*1000),'title':None}]):
            with self.assertRaises(api.ApiReadError):t.project_history(data,day,day,now=now)
    def test_unfinished_records_not_shown_and_duplicate_records_rejected(self):
        day=datetime.now(timezone.utc).date().isoformat()
        self.assertEqual(t.project_history([{'id':1,'endTimestamp':0}],day,day)['records'],[])
        with self.assertRaises(api.ApiReadError):t.project_history([{'id':1,'endTimestamp':0},{'id':1,'endTimestamp':0}],day,day)
    def test_history_allowlist_bounded_get_contract_and_delete_route_rejected(self):
        api.validate_read('/app/v3/report/userTrainingDataRecord',{'startDate':'2026-11-02','endDate':'2026-12-02','trainTypes':''})
        for path,params in [('/app/report/userTrainingRecord',{}),('/app/v3/report/userTrainingDataRecord',{'startDate':'2020-01-01','endDate':'2026-12-02','trainTypes':''}),('/app/v3/report/userTrainingDataRecord',{'startDate':'2026-12-01','endDate':'2026-12-02','trainTypes':'1'})]:
            with self.assertRaises(api.ApiReadError):api.validate_read(path,params)
    def test_rotation_needs_known_recent_titles_and_eligible_exercises(self):
        self.sync();view=t.display_context(self.store,self.ids[101]);self.assertEqual(view['rotation_suggestion']['kind'],'legs' if self.store.exercise_options(self.ids[101],kind='legs',limit=1) else 'pull')
        self.sync(titles=['Freies Training','Pull']);self.assertIsNone(t.display_context(self.store,self.ids[101])['rotation_suggestion'])
        self.sync(text='Needs review');self.assertIsNone(t.display_context(self.store,self.ids[101])['rotation_suggestion'])
    def test_child_context_not_public_and_wrong_profile_rejected(self):
        self.sync(201);public=self.store.device_view();child=next(p for p in public['profiles'] if p['profile_id']==self.ids[201]);self.assertIsNone(child['training_context'])
        wrong=fixtures.snapshot(102);wrong['training_history']=self.history(['Legs'])
        with self.assertRaises(f.FamilyError):self.store.sync(self.ids[101],wrong)
    def test_muscle_raw_states_preserved_but_never_fresh_or_used_for_planning(self):
        source={'status':'available','muscles':[{'muscle_config_id':1,'raw_status':4,'name':'Lats'},{'muscle_config_id':2,'raw_status':999,'name':'Pecs'}]}
        view=t.normalized_muscles(source);self.assertEqual(view['muscles'][0]['state'],'recovering');self.assertEqual(view['muscles'][1]['state'],'unknown')
        self.assertFalse(view['planning_usable']);self.assertEqual(view['freshness_status'],'unknown');self.assertIsNone(view['source_updated_at'])
        source['muscles'].append(source['muscles'][0]);self.assertEqual(t.normalized_muscles(source)['status'],'unavailable')
    def test_picker_covers_catalog_muscles_with_freshness_and_exclusions(self):
        data=fixtures.snapshot(101,muscles=[1]);data['muscle_freshness']={'status':'available','muscles':[{'muscle_config_id':1,'raw_status':3,'name':'Lats'}]}
        data['muscle_catalog_names']={'2':'Brust'};self.store.sync(self.ids[101],data);out=t.display_context(self.store,self.ids[101]);rows={r['muscle_config_id']:r for r in out['muscle_options']}
        self.assertEqual(rows[1]['label_de'],'Bereit');self.assertTrue(rows[1]['excluded']);self.assertEqual(rows[1]['time_basis'],'undated_server_snapshot')
        self.assertTrue(any(r['state']=='unknown' for r in rows.values()));self.assertEqual(rows[2]['name'],'Brust')
    def test_legacy_snapshots_have_no_invented_history_or_muscle_states(self):
        view=t.display_context(self.store,self.ids[101]);self.assertEqual(view['training_history']['status'],'unavailable');self.assertEqual(view['muscle_display']['status'],'unavailable');self.assertIsNone(view['rotation_suggestion'])
    def test_model_only_gets_type_hints_not_personal_titles_or_muscle_codes(self):
        import chatgpt_planner as planner
        self.sync(titles=['Push · SYNTHETIC_PRIVATE_TITLE','Pull'])
        ctx=self.store.context(self.ids[101]);options={'duration_minutes':15,'kind':'pull','warm_up':False,'cool_down':False,'low_setup':True,'rest_seconds':30,'notes':''}
        data=planner.model_input(self.store,ctx,options,planner.candidate_pool(self.store,ctx,options))
        self.assertEqual(data['recent_training_type_hints'],['push','pull']);self.assertNotIn('SYNTHETIC_PRIVATE_TITLE',str(data));self.assertFalse(data['muscle_freshness_available'])

    def test_old_history_is_not_a_current_rotation_or_model_hint(self):
        self.sync();pid=self.ids[101]
        row=self.store.db.execute('SELECT data FROM snapshots WHERE profile_id=?',(pid,)).fetchone()
        import json
        snapshot=json.loads(row[0])
        for r in snapshot['training_history']['records']:r['ended_at']='2020-01-01T10:00:00+00:00'
        self.store.db.execute('UPDATE snapshots SET data=? WHERE profile_id=?',(json.dumps(snapshot),pid));self.store.db.commit()
        self.assertIsNone(t.display_context(self.store,pid)['rotation_suggestion'])
        self.assertFalse(t.recent_history(snapshot['training_history']))

if __name__=='__main__':unittest.main()
