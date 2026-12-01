import importlib.util
import json
from pathlib import Path
import unittest
from unittest.mock import Mock

spec = importlib.util.spec_from_file_location('profile_cache', Path(__file__).resolve().parents[1] / 'scripts/probe-profile-cache.py')
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)


class ProfileCacheTests(unittest.TestCase):
    def test_identity_projection_never_exports_credentials_or_health_data(self):
        data = {'appUserId': 12, 'serverType': 10, 'username': 'Example', 'email': 'test@example.invalid',
                'token': 'SECRET_TOKEN', 'password': 'SECRET_PASSWORD', 'age': 8, 'weight': 25,
                'userSetting': {'appUserId': 12}, 'medals': [{'id': 42, 'name': 'Unrelated'}]}
        self.assertEqual(probe.project(data), {'appUserId': 12, 'serverType': 10,
                                             'username': 'Example', 'email': 'test@example.invalid'})

    def test_missing_or_invalid_account_id_is_not_promoted_to_profile(self):
        for invalid in [True, '12', 0, -1, None]:
            self.assertIsNone(probe.project({'appUserId': invalid, 'email': 'x@example.invalid'}))
        self.assertIsNone(probe.project({'id': 42, 'name': 'Medal'}))

    def test_schema_has_no_values_and_redacts_credential_fields(self):
        data = {'appUserId': 987654321, 'email': 'PRIVATE_EMAIL', 'nested': [{'token': 'SECRET', 'reps': 12}]}
        result = json.dumps(probe.schema(data))
        for secret in ['987654321', 'PRIVATE_EMAIL', 'SECRET', 'token']:
            self.assertNotIn(secret, result)
        self.assertIn('appUserId', result)

    def test_profile_list_bound(self):
        with self.assertRaises(ValueError):
            probe.project([{'appUserId': 1}] * 257)

    def test_region_namespace_and_current_cache_membership(self):
        data = {'flutter.users': [{'appUserId': 12, 'serverType': 10},
                                  {'appUserId': 12, 'serverType': 20}],
                'flutter.HealthUserInfo': {'appUserId': 12}}
        status = probe.identity_status(data, {'flutter.healthUrlType': {'configuration': 10}})
        self.assertTrue(status['region_and_id_keys_unique'])
        self.assertTrue(status['current_health_cache_matches_one_profile'])
        self.assertFalse(status['live_ui_verified_by_probe'])

    def test_duplicate_or_unknown_region_is_not_a_valid_binding(self):
        for users in [[{'appUserId': 12, 'serverType': 10}] * 2,
                      [{'appUserId': 12}], []]:
            status = probe.identity_status({'flutter.users': users, 'flutter.HealthUserInfo': {'appUserId': 12}},
                                           {'flutter.healthUrlType': {'configuration': 10}})
            self.assertFalse(status['current_health_cache_matches_one_profile'])

    def test_stale_health_profile_is_not_matched(self):
        status = probe.identity_status({'flutter.users': [{'appUserId': 12, 'serverType': 10}],
                                        'flutter.HealthUserInfo': {'appUserId': 99}},
                                       {'flutter.healthUrlType': {'configuration': 10}})
        self.assertFalse(status['current_health_cache_matches_one_profile'])

    def test_direct_credential_keys_are_not_in_scope(self):
        self.assertEqual(probe.PROFILE_KEYS, {'flutter.users', 'flutter.HealthUserInfo'})
        self.assertFalse(any(probe.SECRET.search(k) for k in probe.PROFILE_KEYS | probe.CONFIG_KEYS))

    def test_no_write_execution_suspend_or_heap_scan_commands(self):
        c = object.__new__(probe.ProfileClient)
        c.allowed = probe.base_probe.ALLOWED | probe.base_probe.ROUTING_READS | {(10, 1)}
        c.stream = Mock()
        for command in [(1, 8), (1, 11), (2, 16), (3, 3), (9, 3), (9, 6), (11, 2)]:
            with self.assertRaises(ValueError):
                c.command(*command)
        c.stream.sendall.assert_not_called()


if __name__ == '__main__':
    unittest.main()
