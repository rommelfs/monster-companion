import copy
from datetime import datetime, timezone, timedelta
import json
from pathlib import Path
import sys
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
import family_planner as f
import speediance_import as imp
import test_family_planner as fixtures


class ImportTests(unittest.TestCase):
    setUp = fixtures.FamilyTests.setUp
    tearDown = fixtures.FamilyTests.tearDown

    def draft(self, uid=101, exercises=None):
        data = fixtures.payload()
        data['name'] = 'Synthetic import review'
        data['exercises'] = exercises or [{'movement_id': 2, 'sets': 2, 'repetitions': 6,
                                           'rest_seconds': 30, 'phase': 'main'}]
        return self.store.draft(self.ids[uid], data)

    def prepare(self, plan, key=None):
        return imp.prepare(self.store, plan['profile_id'], plan['plan_id'], plan['version'],
                           self.cap if key is None else key)

    def approve(self, plan):
        return self.store.approve(plan['profile_id'], plan['plan_id'], plan['version'],
                                  plan['content_hash'], plan['constraints_hash'], self.cap)

    def observed(self, bundle):
        return {'source': 'speediance_saved_template_detail', 'complete': True,
                'speediance_version': imp.VERSION, 'target_account': copy.deepcopy(bundle['target_account']),
                'template_name': bundle['proposed_template_name'], 'exercises': copy.deepcopy(bundle['exercises'])}

    def codes(self, bundle):
        return {x['code'] for x in bundle['blockers']}

    def test_preparation_does_not_mutate_plan_or_approve_or_create_requests(self):
        plan = self.draft(); before = self.store.db.total_changes
        bundle = self.prepare(plan)
        self.assertEqual(self.store.db.total_changes, before)
        self.assertEqual(self.store.plan(plan['profile_id'], plan['plan_id'], 1)['status'], 'draft')
        self.assertIn('plan_review_and_approval_required', self.codes(bundle))
        self.assertFalse(bundle['execution_supported']); self.assertFalse(bundle['ready_to_write'])
        self.assertEqual(bundle, self.prepare(plan))
        self.assertTrue(imp.validate_current(self.store, bundle, self.cap)['matches_current_local_plan'])

    def test_child_requires_exact_parent_approval_before_exporting_exercises(self):
        plan = self.draft(201); pending = self.prepare(plan)
        self.assertEqual(pending['exercises'], [])
        self.assertIn('parent_approval_required', self.codes(pending))
        approved = self.prepare(self.approve(plan))
        self.assertEqual(len(approved['exercises']), 1)
        self.assertNotIn('parent_approval_required', self.codes(approved))
        revised = self.store.draft(plan['profile_id'], fixtures.payload(), plan['plan_id'])
        self.assertEqual(self.prepare(revised)['exercises'], [])
        self.assertNotEqual(approved['import_key'], self.prepare(revised)['import_key'])

    def test_owner_capability_and_profile_binding_cannot_be_bypassed(self):
        plan = self.draft()
        with self.assertRaises(f.FamilyError): self.prepare(plan, 'wrong')
        with self.assertRaises(f.FamilyError): imp.prepare(self.store, self.ids[102], plan['plan_id'], 1, self.cap)
        for version in (True, 0, '1'):
            with self.assertRaises(f.FamilyError): imp.prepare(self.store, plan['profile_id'], plan['plan_id'], version, self.cap)

    def test_dosage_order_repeated_movements_and_phases_are_preserved(self):
        rows = [{'movement_id': 2, 'phase': 'warm_up', 'sets': 1, 'duration_seconds': 60, 'rest_seconds': 0},
                {'movement_id': 2, 'phase': 'main', 'sets': 3, 'repetitions': 8, 'rest_seconds': 30}]
        bundle = self.prepare(self.draft(exercises=rows))
        self.assertEqual([x['movement_id'] for x in bundle['exercises']], ['2', '2'])
        self.assertEqual([x['phase'] for x in bundle['exercises']], ['warm_up', 'main'])
        self.assertEqual(bundle['exercises'][0]['sets'][0]['duration_seconds'], 60)
        self.assertIsNone(bundle['exercises'][0]['sets'][0]['repetitions'])
        self.assertEqual([x['number'] for x in bundle['exercises'][1]['sets']], [1, 2, 3])

    def test_64_bit_ids_and_accessories_are_exact_and_not_matched_by_title(self):
        huge = 7000000000000000123
        snap = fixtures.snapshot(101)
        snap['exercise_catalog'][1].update(movement_id=huge, accessories=[4, 9], accessories_known=True)
        self.store.sync(self.ids[101], snap)
        bundle = self.prepare(self.draft(exercises=[{'movement_id': huge, 'sets': 1, 'repetitions': 5,
                                                    'phase': 'main', 'rest_seconds': 30}]))
        self.assertEqual(bundle['exercises'][0]['movement_id'], str(huge))
        self.assertEqual(bundle['exercises'][0]['accessories'], [4, 9])
        read = self.observed(bundle); read['exercises'][0]['movement_id'] = huge
        self.assertFalse(imp.compare_readback(bundle, read)['known_fields_match'])

    def test_missing_fields_and_ambiguous_time_and_reps_are_not_defaulted(self):
        bundle = self.prepare(self.draft(exercises=[{'movement_id': 2, 'sets': 1, 'repetitions': 5, 'duration_seconds': 60}]))
        missing = {x.get('field') for x in bundle['blockers']}
        self.assertTrue({'phase', 'rest_seconds', 'confirmed_accessories',
                         'exactly_one_of_repetitions_or_duration_seconds'} <= missing)
        self.assertIsNone(bundle['exercises'][0]['sets'][0]['rest_seconds'])
        self.assertIsNone(bundle['exercises'][0]['phase'])

    def test_explicit_legacy_weight_does_not_imply_load_semantics(self):
        bundle = self.prepare(self.draft(exercises=[{'movement_id': 2, 'sets': 1, 'repetitions': 5, 'weight_kg': 10}]))
        self.assertEqual(bundle['exercises'][0]['unmapped_explicit_weight_kg'], 10)
        self.assertIsNone(bundle['exercises'][0]['sets'][0]['load'])
        self.assertIn('load_configuration_unresolved', self.codes(bundle))

    def test_changed_approval_context_invalidates_old_package_and_requires_review(self):
        plan = self.approve(self.draft(201)); old = self.prepare(plan)
        self.store.sync(plan['profile_id'], fixtures.snapshot(201, muscles=[4]))
        with self.assertRaises(f.FamilyError): imp.validate_current(self.store, old, self.cap)
        current = self.prepare(plan)
        self.assertIn('approval_constraints_changed', self.codes(current))
        # Same exact plan must be reconciled, not blindly duplicated after profile updates.
        self.assertEqual(old['import_key'], current['import_key'])

    def test_stale_restrictions_and_excluded_auxiliary_muscles_block_preparation(self):
        plan = self.draft(exercises=[{'movement_id': 1, 'sets': 1, 'repetitions': 5}])
        snap = fixtures.snapshot(101, muscles=[11])
        snap['fetched_at'] = (datetime.now(timezone.utc) - timedelta(days=3)).isoformat()
        self.store.sync(self.ids[101], snap)
        codes = self.codes(self.prepare(plan))
        self.assertIn('sync_required', codes); self.assertIn('muscle_excluded', codes)

    def test_bundle_integrity_and_resealed_forgery_checked_against_database(self):
        bundle = self.prepare(self.draft()); changed = copy.deepcopy(bundle)
        changed['exercises'][0]['sets'][0]['repetitions'] = 999
        with self.assertRaises(f.FamilyError): imp.verify_bundle(changed)
        changed.pop('bundle_hash'); changed = imp.seal(changed)
        with self.assertRaises(f.FamilyError): imp.validate_current(self.store, changed, self.cap)

    def test_readback_requires_account_identity_order_and_every_set(self):
        bundle = self.prepare(self.draft())
        for mutation in ('account', 'count', 'sets', 'rest', 'phase', 'id', 'version', 'source', 'missing', 'boolean'):
            read = self.observed(bundle)
            if mutation == 'account': read['target_account']['app_user_id'] = '102'
            elif mutation == 'count': read['exercises'].append(copy.deepcopy(read['exercises'][0]))
            elif mutation == 'sets': read['exercises'][0]['sets'].pop()
            elif mutation == 'rest': read['exercises'][0]['sets'][0]['rest_seconds'] = 0
            elif mutation == 'phase': read['exercises'][0]['phase'] = 'cool_down'
            elif mutation == 'id': read['exercises'][0]['movement_id'] = '5'
            elif mutation == 'version': read['speediance_version'] = 'other'
            elif mutation == 'source': read['source'] = 'editor_preview'
            elif mutation == 'missing': del read['exercises'][0]['sets'][0]['duration_seconds']
            else: read['exercises'][0]['sets'][0]['number'] = True
            with self.subTest(mutation=mutation):
                self.assertFalse(imp.compare_readback(bundle, read)['known_fields_match'])
        self.assertFalse(imp.compare_readback(bundle, {'source': 'speediance_saved_template_detail', 'name': 'old test'})['known_fields_match'])

    def test_matching_partial_readback_never_claims_verified_import_or_accepts_default_weight(self):
        bundle = self.prepare(self.approve(self.draft()))
        read = self.observed(bundle)
        for row in read['exercises']:
            for item in row['sets']: item['load'] = {'value': 10, 'unit': 'kg', 'scope': 'unknown', 'mode': 'unknown'}
        result = imp.compare_readback(bundle, read)
        self.assertTrue(result['known_fields_match'])
        self.assertFalse(result['import_verified']); self.assertFalse(result['device_contacted'])
        self.assertIn('load_configuration_unresolved', {x['code'] for x in result['unresolved_requirements']})

    def test_no_tokens_names_ages_or_raw_complaints_in_transfer_bundle(self):
        plan = self.draft(); bundle = self.prepare(plan); text = json.dumps(bundle)
        for value in (self.cap, 'Owner', 'Explorer', 'refresh_token', 'complaint', 'age'):
            self.assertNotIn(value, text)
        self.assertNotIn('age', bundle['source'])

    def test_device_preview_adult_draft_has_no_account_or_private_plan_identifiers(self):
        plan = self.draft(); before = self.store.db.total_changes
        view = imp.device_preview(self.store, plan['profile_id'], plan['plan_id'], 1)
        self.assertEqual(self.store.db.total_changes, before)
        self.assertFalse(view['approved']); self.assertFalse(view['ready_to_write'])
        self.assertEqual(len(view['exercises'][0]['sets']), 2)
        self.assertEqual(view['exercises'][0]['sets'][0]['rest_seconds'], 30)
        text = json.dumps(view)
        for value in (self.cap, plan['plan_id'], plan['profile_id'], 'target_account', 'app_user_id', 'complaint_text'):
            self.assertNotIn(value, text)

    def test_pending_child_is_not_exposed_in_public_device_import_preview(self):
        plan = self.draft(201)
        with self.assertRaises(f.FamilyError):
            imp.device_preview(self.store, plan['profile_id'], plan['plan_id'], 1)
        public = self.store.device_view()
        child = next(x for x in public['profiles'] if x['profile_id'] == plan['profile_id'])
        self.assertEqual(child['approved_plans'], [])
        self.assertNotIn('Synthetic import review', json.dumps(child))

    def test_approved_child_preview_keeps_parent_status_and_exact_version(self):
        plan = self.approve(self.draft(201))
        public = self.store.device_view()
        child = next(x for x in public['profiles'] if x['profile_id'] == plan['profile_id'])
        preview = child['approved_plans'][0]['import_preview']
        self.assertTrue(preview['parent_approval_required']); self.assertTrue(preview['approval_current'])
        self.assertEqual(preview['version'], 1); self.assertFalse(preview['ready_to_write'])
        revision = self.store.draft(plan['profile_id'], fixtures.payload(), plan['plan_id'])
        with self.assertRaises(f.FamilyError):
            imp.device_preview(self.store, plan['profile_id'], revision['plan_id'], revision['version'])

    def test_changed_child_exclusion_hides_old_preview(self):
        plan = self.approve(self.draft(201))
        self.store.sync(plan['profile_id'], fixtures.snapshot(201, movements=[2]))
        with self.assertRaises(f.FamilyError):
            imp.device_preview(self.store, plan['profile_id'], plan['plan_id'], 1)
        public = self.store.device_view()
        child = next(x for x in public['profiles'] if x['profile_id'] == plan['profile_id'])
        self.assertEqual(child['approved_plans'], [])


if __name__ == '__main__': unittest.main()
