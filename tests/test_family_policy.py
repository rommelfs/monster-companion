import copy
import json
import unittest
import test_family_planner as fixtures
from family_planner import FamilyError
import speediance_import as imp


class FamilyPolicyTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown

    def policy(self,required,revision=1):
        if not self.store._setting('parent_device'):
            self.store.pair_parent_device(self.cap,self.root/'setup.json',self.root/'code.txt')
        device=self.store._parent_device()
        return self.store._device_envelope({'schema_version':1,'purpose':'family_policy','device_id':device['device_id'],
                                           'revision':revision,'child_approval_required':required})

    def apply(self,required,revision=1):
        return self.store.import_family_policy(self.policy(required,revision),self.cap)

    def test_optional_selection_preserves_pending_status_and_never_approves(self):
        pid=self.ids[201];plan=self.store.draft(pid,fixtures.payload())
        self.assertTrue(self.store.child_approval_required());self.assertFalse(plan['selectable'])
        self.assertTrue(self.apply(False))
        current=self.store.plan(pid,plan['plan_id'],1)
        self.assertTrue(current['selectable']);self.assertEqual(current['status'],'pending_parent');self.assertIsNone(current['approved_at'])
        self.assertEqual(self.store.suggestions(pid)['approved_plans'],[])
        self.assertEqual(len(self.store.suggestions(pid)['optional_plans']),1)
        profile=next(p for p in self.store.device_view()['profiles'] if p['profile_id']==pid)
        self.assertEqual(profile['approved_plans'],[]);self.assertEqual(len(profile['optional_plans']),1)
        self.assertFalse(profile['optional_plans'][0]['approved']);self.assertFalse(profile['parent_approval_required'])
        preview=imp.device_preview(self.store,pid,plan['plan_id'],1)
        self.assertFalse(preview['approved']);self.assertTrue(preview['approval_optional']);self.assertEqual(len(preview['exercises']),1)
        bundle=imp.prepare(self.store,pid,plan['plan_id'],1,self.cap)
        self.assertNotIn('parent_approval_required',{b['code'] for b in bundle['blockers']})
        self.assertFalse(bundle['ready_to_write']);self.assertFalse(bundle['execution_supported'])
        self.apply(True,2)
        self.assertFalse(self.store.plan(pid,plan['plan_id'],1)['selectable'])
        self.assertEqual(self.store.suggestions(pid)['optional_plans'],[])
        with self.assertRaises(FamilyError):imp.device_preview(self.store,pid,plan['plan_id'],1)

    def test_restrictions_and_adult_review_remain_required(self):
        self.apply(False)
        pid=self.ids[201];plan=self.store.draft(pid,fixtures.payload())
        self.store.sync(pid,fixtures.snapshot(201,muscles=[1]))
        self.assertFalse(self.store.plan(pid,plan['plan_id'],1)['selectable'])
        self.assertEqual(self.store.suggestions(pid)['optional_plans'],[])
        adult=self.store.draft(self.ids[101],fixtures.payload())
        self.assertFalse(adult['selectable']);self.assertEqual(self.store.suggestions(self.ids[101])['optional_plans'],[])

    def test_existing_approved_version_remains_available_beside_optional_revision(self):
        pid=self.ids[201];first=self.store.draft(pid,fixtures.payload())
        self.store.approve(pid,first['plan_id'],1,first['content_hash'],first['constraints_hash'],self.cap)
        self.store.draft(pid,fixtures.payload(),first['plan_id']);self.apply(False)
        choices=self.store.suggestions(pid)
        self.assertEqual([p['version'] for p in choices['approved_plans']],[1])
        self.assertEqual([p['version'] for p in choices['optional_plans']],[2])
        self.apply(True,2)
        choices=self.store.suggestions(pid)
        self.assertEqual([p['version'] for p in choices['approved_plans']],[1]);self.assertEqual(choices['optional_plans'],[])

    def test_policy_requires_signature_owner_device_and_increasing_revision(self):
        value=self.policy(False)
        with self.assertRaises(FamilyError):self.store.import_family_policy(value,'wrong-key')
        bad=copy.deepcopy(value);bad['mac']='0'*64
        with self.assertRaises(FamilyError):self.store.import_family_policy(bad,self.cap)
        raw=json.loads(value['payload']);raw['device_id']='different-device'
        with self.assertRaises(FamilyError):self.store.import_family_policy(self.store._device_envelope(raw),self.cap)
        self.assertTrue(self.store.import_family_policy(value,self.cap));self.assertFalse(self.store.import_family_policy(value,self.cap))
        with self.assertRaises(FamilyError):self.apply(True,1)
        self.apply(True,2)
        with self.assertRaises(FamilyError):self.store.import_family_policy(value,self.cap)
        self.assertTrue(self.store.child_approval_required())

    def test_policy_rejects_non_boolean_and_preserves_state(self):
        value=self.policy('false')
        with self.assertRaises(FamilyError):self.store.import_family_policy(value,self.cap)
        self.assertTrue(self.store.child_approval_required())

    def test_explicit_complaint_review_is_not_bypassed_by_optional_parent_approval(self):
        self.apply(False);pid=self.ids[201]
        self.store.sync(pid,fixtures.snapshot(201,text='Synthetic restriction'))
        ctx=self.store.context(pid)
        self.store.review_complaint(pid,ctx['complaint_hash'],self.cap,decision='manual_plans_only',note='Synthetic individual review')
        plan=self.store.draft(pid,fixtures.payload())
        self.assertFalse(plan['selectable'])
        self.assertIn('plan_review_for_current_complaint_required',{b['code'] for b in plan['conflicts']})
        self.assertEqual(self.store.suggestions(pid)['optional_plans'],[])


if __name__=='__main__':unittest.main()
