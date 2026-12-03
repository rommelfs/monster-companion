import copy
from datetime import date
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import history_weights as h
from speediance_api import ApiReadError
from family_planner import FamilyError
import test_family_planner as fixtures


def raw(weights=(8,8,11,11)):
    return {'actionGroupHistoryList':[{'actionLibraryGroupId':2,'records':[{'trainingDate':'2026-01-01','startTime':'2026-01-01 10:00:00',
        'isBarbell':0,'countType':1,'plate':'1','setCount':len(weights),'setDetails':[
            {'index':i,'sportMode':1,'isMixLoad':0,'completionMethod':1,'weight':w,'finishCount':12,'targetCount':12} for i,w in enumerate(weights)]}]}]}


def group():return {'id':2,'isUseDevice':1,'isLeftRight':1,'isBarbell':0,'countType':1,'plate':'1'}


class HistoricalLoadTests(unittest.TestCase):
    def history(self,value=None):return h.project(value or raw(),[2],today=date(2026,1,2))[2]
    def test_selects_last_completed_pair_not_maximum_or_editor_default(self):
        value=h.reference({'movement_id':2,'repetitions':12},group(),self.history(raw((14,14,9,9))))
        self.assertEqual(value['weight_kg'],9);self.assertEqual(value['source_sets'],[3,4]);self.assertEqual(value['source_date'],'2026-01-01')
        self.assertTrue(value['requires_confirmation']);self.assertFalse(value['target_dosage_changed'])
    def test_missing_and_incompatible_histories_keep_weight_null(self):
        for change in ('missing','barbell','count','plate','mode','mixed','unfinished','asymmetric'):
            data=raw();r=data['actionGroupHistoryList'][0]['records'][0]
            if change=='missing':data['actionGroupHistoryList'][0]['records']=[]
            elif change=='barbell':r['isBarbell']=1
            elif change=='count':r['countType']=2
            elif change=='plate':r['plate']='2'
            else:
                for s in r['setDetails']:
                    if change=='mode':s['sportMode']=2
                    if change=='mixed':s['isMixLoad']=1
                    if change=='unfinished':s['finishCount']=0
                if change=='asymmetric':r['setDetails'][-1]['weight']=12
            with self.subTest(change=change):
                value=h.reference({'movement_id':2,'repetitions':12},group(),self.history(data))
                self.assertIsNone(value['weight_kg']);self.assertTrue(value['requires_confirmation'])
    def test_unfinished_last_pair_falls_back_to_last_completed_pair_and_marks_dose_change(self):
        data=raw();data['actionGroupHistoryList'][0]['records'][0]['setDetails'][-1]['finishCount']=0
        value=h.reference({'movement_id':2,'duration_seconds':60},group(),self.history(data))
        self.assertEqual(value['weight_kg'],8);self.assertTrue(value['target_dosage_changed'])
    def test_rejects_foreign_duplicate_incomplete_future_or_nonfinite_records(self):
        for change in ('foreign','duplicate','missing','future','nan','count','set_index','bool'):
            data=raw();g=data['actionGroupHistoryList'][0];r=g['records'][0]
            if change=='foreign':g['actionLibraryGroupId']=3
            elif change=='duplicate':data['actionGroupHistoryList'].append(copy.deepcopy(g))
            elif change=='missing':data['actionGroupHistoryList']=[]
            elif change=='future':r.update(trainingDate='2027-01-01',startTime='2027-01-01 10:00:00')
            elif change=='count':r['setCount']=99
            elif change=='set_index':r['setDetails'][-1]['index']=0
            else:r['setDetails'][-1]['weight']=float('nan') if change=='nan' else True
            with self.subTest(change=change),self.assertRaises(ApiReadError):h.project(data,[2],today=date(2026,1,2))
    def test_no_device_load_is_not_faked_as_zero(self):
        value=h.reference({'movement_id':2},{'id':2,'isUseDevice':0},[])
        self.assertEqual(value['status'],'not_required');self.assertIsNone(value['weight_kg']);self.assertFalse(value['requires_confirmation'])

    def test_adjacent_midnight_date_is_preserved_and_unknown_mix_flag_is_not_defaulted(self):
        data=raw();r=data['actionGroupHistoryList'][0]['records'][0];r['startTime']='2026-01-02 00:22:10'
        rows=self.history(data);self.assertEqual(rows[0]['date'],'2026-01-01')
        for item in r['setDetails']:item['isMixLoad']=None
        value=h.reference({'movement_id':2,'repetitions':12},group(),self.history(data))
        self.assertIsNone(value['weight_kg']);self.assertEqual(value['reason'],'no_completed_compatible_set')


class HistoryBindingTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown
    def setup_plan(self):return self.store.draft(self.ids[101],{'kind':'pull','duration_minutes':60,'exercises':[{'movement_id':2,'sets':3,'repetitions':12,'phase':'main','rest_seconds':30}]})
    def reader(self):
        reader=Mock();reader.session.server_type=10;reader.session.app_user_id=101
        reader.get.side_effect=[{'data':[group()]},{'data':raw()},{'data':group()}]
        return reader
    def test_history_bound_to_account_plan_hash_restrictions_and_preview(self):
        plan=self.setup_plan();reader=self.reader();result=h.refresh(self.store,self.ids[101],plan['plan_id'],1,reader)
        reader.verify_account.assert_called_once();self.assertEqual(h.current(self.store,self.ids[101],plan),result)
        from speediance_import import device_preview
        preview=device_preview(self.store,self.ids[101],plan['plan_id'],1)
        self.assertEqual(preview['exercises'][0]['load']['weight_kg'],11)
        self.assertEqual(preview['exercises'][0]['sets'][0]['load']['source_date'],'2026-01-01')
        self.assertFalse(preview['approved']);self.assertFalse(preview['ready_to_write'])
        self.store.set_preferences(self.ids[101],{'excluded_muscle_ids':[4]},self.cap)
        changed=self.store.plan(self.ids[101],plan['plan_id'],1);self.assertIsNone(h.current(self.store,self.ids[101],changed))
        self.assertIsNone(h.current(self.store,self.ids[102],plan))
    def test_foreign_account_and_unapproved_child_are_rejected_before_network(self):
        plan=self.setup_plan();reader=self.reader();reader.session.app_user_id=102
        with self.assertRaises(FamilyError):h.refresh(self.store,self.ids[101],plan['plan_id'],1,reader)
        reader.verify_account.assert_not_called();reader.get.assert_not_called()
        child=self.store.draft(self.ids[201],fixtures.payload())
        with self.assertRaises(FamilyError):h.refresh(self.store,self.ids[201],child['plan_id'],1,self.reader())
    def test_restrictions_changing_during_read_do_not_store_history(self):
        plan=self.setup_plan();reader=self.reader()
        def read(path,params=None):
            if path.endswith('/list'):return {'data':[group()]}
            if path.endswith('/2'):return {'data':group()}
            self.store.set_preferences(self.ids[101],{'excluded_muscle_ids':[1]},self.cap)
            return {'data':raw()}
        reader.get.side_effect=read
        with self.assertRaises(FamilyError):h.refresh(self.store,self.ids[101],plan['plan_id'],1,reader)
        self.assertFalse(h.table_exists(self.store))

    def test_history_preferences_are_profile_scoped_and_do_not_send_loads_to_model(self):
        from chatgpt_planner import model_input
        pid=self.ids[101]
        h.cache_groups(self.store,pid,{2:self.history_data()})
        self.assertIn(2,h.known_groups(self.store,pid));self.assertFalse(h.known_groups(self.store,self.ids[102]))
        ctx=self.store.context(pid);pool=[next(x for x in ctx['snapshot']['catalog'] if x['movement_id']==2)]
        sent=model_input(self.store,ctx,{'notes':''},pool)
        self.assertTrue(sent['catalog'][0]['has_completed_history']);self.assertEqual(sent['catalog'][0]['last_trained_date'],'2026-01-01')
        self.assertNotIn('weight',json.dumps(sent));self.assertNotIn(pid,json.dumps(sent))

    def history_data(self):return h.project(raw(),[2],today=date(2026,1,2))[2]

    def test_multi_group_cache_is_not_trusted_for_presence_or_absence(self):
        from family_planner import encoded,now_iso
        self.store.db.execute('CREATE TABLE group_weight_history(profile_id TEXT,group_id INTEGER,data TEXT,fetched_at TEXT,PRIMARY KEY(profile_id,group_id))')
        self.store.db.execute('INSERT INTO group_weight_history VALUES(?,?,?,?)',(self.ids[101],2,encoded(self.history_data()),now_iso()));self.store.db.commit()
        self.assertFalse(h.known_groups(self.store,self.ids[101]))
        h.cache_groups(self.store,self.ids[101],{2:self.history_data()});self.assertIn(2,h.known_groups(self.store,self.ids[101]))

    def test_selected_exercises_always_use_single_group_history_queries(self):
        plan=self.store.draft(self.ids[101],{'kind':'pull','duration_minutes':60,'exercises':[{'movement_id':2,'sets':2,'repetitions':12},{'movement_id':5,'sets':2,'repetitions':12}]})
        g2=group();g5={**group(),'id':5};r2=raw();r5=raw();r5['actionGroupHistoryList'][0]['actionLibraryGroupId']=5
        reader=self.reader();reader.get.side_effect=[{'data':[g2,g5]},{'data':r2},{'data':r5},{'data':g2},{'data':g5}]
        h.refresh(self.store,self.ids[101],plan['plan_id'],1,reader)
        calls=[c.args[1] for c in reader.get.call_args_list if c.args[0].endswith('userActionTrainingHistory')]
        self.assertEqual(calls,[{'actionLibraryGroupIdList':'2'},{'actionLibraryGroupIdList':'5'}])

    def test_one_unavailable_history_leaves_only_that_load_open(self):
        plan=self.store.draft(self.ids[101],{'kind':'pull','duration_minutes':60,'exercises':[{'movement_id':2,'sets':2,'repetitions':12},{'movement_id':5,'sets':2,'repetitions':12}]})
        other=raw();other['actionGroupHistoryList'][0]['actionLibraryGroupId']=5
        reader=self.reader();reader.get.side_effect=[{'data':[group(),{**group(),'id':5}]},ApiReadError('Unsupported history'),{'data':other},{'data':group()},{'data':{**group(),'id':5}}]
        data=h.refresh(self.store,self.ids[101],plan['plan_id'],1,reader)
        self.assertEqual(data['loads'][0]['reason'],'history_unavailable');self.assertIsNone(data['loads'][0]['weight_kg'])
        self.assertEqual(data['loads'][1]['weight_kg'],11)
