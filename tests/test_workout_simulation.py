import copy
from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from family_planner import FamilyError
from workout_simulation import simulate

class TimingTests(unittest.TestCase):
    def preview(self):
        return {'duration_minutes':60,'exercises':[{'title':'Synthetic','phase':'main','sets':[
            {'duration_seconds':60,'repetitions':None,'rest_seconds':30} for _ in range(3)]}]}
    def test_counts_only_between_set_rests_and_never_claims_calendar_or_readiness(self):
        v=simulate(self.preview());self.assertEqual(v['specified_total_seconds'],240)
        self.assertEqual(v['unallocated_budget_seconds'],3360);self.assertTrue(v['within_budget'])
        for field in ('ready_to_start','calendar_written','context_live_refreshed','actual_duration_verified'):self.assertFalse(v[field])
    def test_repetition_timing_is_unknown_without_invented_cadence(self):
        p=self.preview();p['exercises'][0]['sets'][0].update(duration_seconds=None,repetitions=12)
        v=simulate(p);self.assertIsNone(v['specified_total_seconds']);self.assertIsNone(v['unallocated_budget_seconds']);self.assertIsNone(v['within_budget'])
    def test_over_budget_does_not_get_renamed_as_sixty_minutes(self):
        p=self.preview();p['duration_minutes']=1;v=simulate(p)
        self.assertFalse(v['within_budget']);self.assertEqual(v['unallocated_budget_seconds'],-180)
    def test_missing_or_conflicting_dosage_is_rejected(self):
        for change in ({'duration_seconds':None},{'repetitions':12},{'rest_seconds':None}):
            p=copy.deepcopy(self.preview());p['exercises'][0]['sets'][0].update(change)
            with self.assertRaises(FamilyError):simulate(p)

if __name__=='__main__':unittest.main()
