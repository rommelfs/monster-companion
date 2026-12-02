import hashlib
import io
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, patch
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
import speediance_api as api


class Response(io.BytesIO):
    def __init__(self, value):
        super().__init__(json.dumps(value).encode())


def client(responses=()):
    opener = Mock()
    opener.open.side_effect = [Response(v) for v in responses]
    return api.ProfileApi(api.WebConfig('example-app', '0', 'SYNTHETIC_SIGNING_MATERIAL'),
                          api.AccountSession(10, 123, 'TEST_TOKEN_NOT_REAL'), opener)


class ApiTests(unittest.TestCase):
    def test_calendar_projection_omits_unrelated_fields_without_assuming_unknown_is_empty(self):
        data=[{'date':'2026-12-02','privateExtra':'SYNTHETIC_PRIVATE','trainingPlanList':[
            {'templateId':9223372036854775806,'templateReservationId':'9223372036854775805','isFinish':False,'isReservation':1,'token':'SYNTHETIC_PRIVATE'}]}]
        v=api.project_calendar(data,month=True)
        self.assertEqual(v['status'],'recognized_model_shape');self.assertNotIn('SYNTHETIC_PRIVATE',json.dumps(v))
        self.assertEqual(v['days'][0]['trainingPlanList'][0]['templateId'],9223372036854775806)
        for bad in (None,{},[{'date':'2026-12-02'}],[{'date':'2026-12-02','trainingPlanList':[{}]}]):
            self.assertNotEqual(api.project_calendar(bad,month=True)['status'],'recognized_model_shape')
        self.assertEqual(api.project_calendar([],month=True)['days'],[])

    def test_calendar_reads_verify_exact_account_and_use_only_reconstructed_gets(self):
        c=client([{'code':0,'data':{'appUserId':123}},{'code':0,'data':[]},{'code':0,'data':{'dateStr':'2026-12-02','trainingPlanList':[]}}])
        v=c.calendar('2026-12-02');self.assertTrue(v['account_verified']);self.assertFalse(v['calendar_written']);self.assertFalse(v['reservation_verified'])
        requests=[x.args[0] for x in c.opener.open.call_args_list]
        self.assertEqual(len(requests),3)
        self.assertTrue(all(x.get_method()=='GET' and x.get_header('App_user_id')=='123' for x in requests))
        self.assertTrue(requests[1].full_url.endswith('/app/v4/trainingCalendar/month?date=2026-12'))
        self.assertTrue(requests[2].full_url.endswith('/app/v4/trainingCalendar/dayDataWithTrainingGoal?dateStr=2026-12-02&deviceType=1'))
    def test_calendar_refuses_other_account_and_invalid_dates_before_calendar_request(self):
        c=client([{'code':0,'data':{'appUserId':456}}])
        with self.assertRaises(api.ApiReadError):c.calendar('2026-12-02')
        self.assertEqual(c.opener.open.call_count,1)
        for day in ('2026-02-30','2026-12-2','20261202',None):
            c=client()
            with self.assertRaises(api.ApiReadError):c.calendar(day)
            c.opener.open.assert_not_called()
    def test_calendar_mutation_and_cross_account_query_fields_stay_outside_read_contract(self):
        c=client();c.verified=True
        for path,params in [('/app/templateReservation',{'status':1}),('/app/planTrainingInfo/save',{}),
                            ('/app/v4/trainingCalendar/month',{'date':'2026-12','appUserId':456}),
                            ('/app/v4/trainingCalendar/month',{'date':'2026-13'}),
                            ('/app/v4/trainingCalendar/dayDataWithTrainingGoal',{'dateStr':'2026-12-02','deviceType':True}),
                            ('/app/v4/trainingCalendar/dayDataWithTrainingGoal',{'dateStr':'2026-12-02','deviceType':2})]:
            with self.subTest(path=path,params=params):
                with self.assertRaises(api.ApiReadError):c.get(path,params)
        c.opener.open.assert_not_called()

    def test_planner_catalog_projects_only_required_metadata_and_fails_closed(self):
        rows=[{'id':1,'title':'Example','mainMuscleGroupList':[{'configId':'11'}],
               'auxiliaryMuscleGroupList':[],'weight':20,'token':'PRIVATE'},
              {'id':2,'title':'Missing','mainMuscleGroupList':[{'configId':2}]},
              {'id':3,'mainMuscleGroupList':[{'configId':True}],'auxiliaryMuscleGroupList':[]}]
        result=api.planner_catalog(rows)
        self.assertEqual(result[0],{'movement_id':1,'title':'Example','main_muscle_ids':[11],
                                   'auxiliary_muscle_ids':[],'metadata_complete':True,'training_part_id':None,'accessories':[],'accessories_known':False})
        self.assertFalse(result[1]['metadata_complete']);self.assertFalse(result[2]['metadata_complete'])
        self.assertNotIn('PRIVATE',json.dumps(result));self.assertNotIn('weight',json.dumps(result))

    def test_request_signature_matches_fixed_protocol_vector(self):
        cfg = api.WebConfig('app', '0', 'key')
        expected = hashlib.md5(b'app0/api/app/actionLibraryGroup/page1700000000000noncepageNo=1&pageSize=200key').hexdigest().upper()
        self.assertEqual(cfg.signature('/app/actionLibraryGroup/page', {'pageSize': 200, 'pageNo': 1},
                                       '1700000000000', 'nonce'), expected)

    def test_post_signature_includes_exact_utf8_json_body(self):
        cfg=api.WebConfig('app','0','key');body='{"name":"Übung","weights":"7.7"}'
        expected=hashlib.md5(('app0/api/app/v2/customTrainingTemplate1700000000000nonce'+body+'key').encode()).hexdigest().upper()
        self.assertEqual(cfg.signature('/app/v2/customTrainingTemplate',{},'1700000000000','nonce',body),expected)
        self.assertNotEqual(cfg.signature('/app/v2/customTrainingTemplate',{},'1700000000000','nonce',body+' '),expected)

    def test_template_and_variant_reads_are_bounded_and_do_not_accept_account_overrides(self):
        valid=[('/app/v3/customTrainingTemplate/detailByCode',{'code':'synthetic','weightUnit':1}),
               ('/app/v4/customTrainingTemplate/page',{'pageNo':1,'pageSize':100}),
               ('/app/actionLibraryGroup/7',{}),('/app/actionLibraryGroup/list',{'ids':'7,8'}),
               ('/app/actionLibraryGroup/search',{'pageNo':1,'pageSize':20,'name':'Übung'}),
               ('/app/userActionLibraryAdditionWeight/list',{'actionLibraryIds':'900,901'}),
               ('/app/report/userActionTrainingHistory',{'actionLibraryGroupIdList':'7,8'}),
               ('/app/userOneRepMax/getUserActionVbtGroupByActionLibraryIds',{'actionLibraryIds':'900'})]
        for path,params in valid:
            api.validate_read(path,params)
            with self.assertRaises(api.ApiReadError):api.validate_read(path,{**params,'appUserId':456})
        for path,params in [('/app/v3/customTrainingTemplate/detailByCode',{'code':'synthetic','weightUnit':True}),
                            ('/app/v3/customTrainingTemplate/detailByCode',{'code':'../foreign'}),
                            ('/app/actionLibraryGroup/list',{'ids':'7,7'}),('/app/actionLibraryGroup/list',{'ids':','.join(map(str,range(1,18)))}),
                            ('/app/report/userActionTrainingHistory',{'actionLibraryGroupIdList':'7,7'}),
                            ('/app/v4/customTrainingTemplate/page',{'pageNo':True,'pageSize':100})]:
            with self.assertRaises(api.ApiReadError):api.validate_read(path,params)

    def test_public_config_rejects_changed_asset(self):
        with self.assertRaises(api.ApiReadError):
            api.WebConfig.parse(b'untrusted or changed config')

    def test_credentials_and_signing_material_not_in_repr(self):
        self.assertNotIn('TEST_TOKEN_NOT_REAL', repr(client().session))
        self.assertNotIn('SYNTHETIC_SIGNING_MATERIAL', repr(client().config))

    def test_invalid_identity_and_header_injection(self):
        for uid in [True, 0, '123']:
            with self.assertRaises(api.ApiReadError):
                api.AccountSession(10, uid, 'fake')
        with self.assertRaises(api.ApiReadError):
            api.AccountSession(10, 123, 'fake\r\nInjected: value')
        with self.assertRaises(api.ApiReadError):
            api.AccountSession(4, 123, 'fake')

    def test_rejects_mutation_and_unknown_paths_before_sending(self):
        c = client()
        for path in ['/app/actionPreference/preference', '/app/userinfo/setPwd',
                     '/app/muscleLoad/changeCourse', 'https://other.invalid/app/userinfo/info']:
            with self.assertRaises(api.ApiReadError):
                c.get(path)
        c.opener.open.assert_not_called()

    def test_rejects_unverified_profile(self):
        c = client()
        with self.assertRaises(api.ApiReadError):
            c.get('/app/actionLibraryGroup/page', {'pageNo': 1, 'pageSize': 200})
        c.opener.open.assert_not_called()

    def test_account_mismatch_does_not_authorize_reads(self):
        c = client([{'code': 0, 'data': {'appUserId': 456}}])
        with self.assertRaises(api.ApiReadError):
            c.verify_account()
        self.assertFalse(c.verified)

    def test_boolean_code_is_not_success(self):
        c = client([{'code': False, 'data': {'appUserId': 123}}])
        with self.assertRaises(api.ApiReadError):
            c.verify_account()

    def test_verified_request_is_get_and_bound_to_own_identity(self):
        c = client([{'code': 0, 'data': {'appUserId': 123}}])
        c.verify_account()
        request = c.opener.open.call_args.args[0]
        self.assertEqual(request.get_method(), 'GET')
        self.assertEqual(request.get_header('App_user_id'), '123')
        self.assertEqual(request.host, 'euapi.speediance.com')
        self.assertTrue(c.verified)

    def test_catalog_accepts_server_page_cap_but_requires_total_coverage(self):
        c = client([{'code': 0, 'page': 1, 'total': 2, 'data': [{'id': 1}]},
                    {'code': 0, 'page': 2, 'total': 2, 'data': [{'id': 2}]}])
        c.verified = True
        self.assertEqual(len(c.catalog()), 2)

    def test_catalog_rejects_duplicate_page(self):
        c = client([{'code': 0, 'page': 1, 'total': 2, 'data': [{'id': 1}]},
                    {'code': 0, 'page': 2, 'total': 2, 'data': [{'id': 1}]}])
        c.verified = True
        with self.assertRaises(api.ApiReadError):
            c.catalog()

    def test_catalog_rejects_changed_total_and_early_empty_page(self):
        for response in [{'code': 0, 'page': 2, 'total': 3, 'data': [{'id': 2}]},
                         {'code': 0, 'page': 2, 'total': 2, 'data': []}]:
            c = client([{'code': 0, 'page': 1, 'total': 2, 'data': [{'id': 1}]}, response])
            c.verified = True
            with self.assertRaises(api.ApiReadError):
                c.catalog()

    def test_blacklist_handles_actual_integer_flags_and_fails_on_unknown(self):
        result = api.project_blacklist([{'id': 1, 'isPreferenceBlacklist': 0},
                                        {'id': 2, 'title': 'Example', 'isPreferenceBlacklist': 1}])
        self.assertEqual(result['movements'], [{'movement_id': 2, 'title': 'Example'}])
        for value in [None, '0', 2]:
            with self.assertRaises(api.ApiReadError):
                api.project_blacklist([{'id': 1, 'isPreferenceBlacklist': value}])

    def test_missing_blacklist_is_not_empty(self):
        with self.assertRaises(api.ApiReadError):
            api.project_blacklist([{'id': 1}])

    def test_muscle_projection_has_no_unrelated_health_or_credentials(self):
        detail = [{'trainingPartId2': 1, 'muscleDetailList': [{'muscleGroupConfigId': 3, 'muscleLoadStatus': 1}]}]
        summary = {'muscleLoadResp': {'muscleGroupNum': 1, 'muscleLoadFtNum': 0, 'muscleLoadScore': 90},
                   'nightHrvResp': {'nightHrv': 987654}, 'token': 'SECRET'}
        result = api.project_muscles(detail, summary, {'3': 'Example muscle'})
        self.assertEqual(result['muscles'][0]['raw_status'], 1)
        self.assertNotIn('987654', json.dumps(result))
        self.assertNotIn('SECRET', json.dumps(result))
        self.assertIsNone(result['source_updated_at'])

    def test_incomplete_or_duplicate_muscle_states_are_rejected(self):
        item = {'muscleGroupConfigId': 3, 'muscleLoadStatus': 1}
        for detail, count in [([{'muscleDetailList': [item]}], 2),
                              ([{'muscleDetailList': [item, item]}], 2)]:
            with self.assertRaises(api.ApiReadError):
                api.project_muscles(detail, {'muscleLoadResp': {'muscleGroupNum': count}}, {})

    def test_empty_aggregate_keeps_raw_detail_without_implying_recovery(self):
        detail = [{'muscleDetailList': [{'muscleGroupConfigId': 3, 'muscleLoadStatus': 0}]}]
        result = api.project_muscles(detail, {'muscleLoadResp': {}}, {})
        self.assertEqual(len(result['muscles']), 1)
        self.assertEqual(result['summary_status'], 'unknown')
        self.assertIsNone(result['summary'])
        self.assertEqual(result['muscles'][0]['state'], 'unknown')

    def test_absent_individual_states_are_not_available(self):
        with self.assertRaises(api.ApiReadError):
            api.project_muscles([], {'muscleLoadResp': {}}, {})

    def test_health_date_and_pagination_bounds(self):
        for params in [{'date': '2026-12-01'}, {'dateStr': '2026-02-30'}, {'dateStr': '20261201'}]:
            with self.assertRaises(api.ApiReadError):
                api.validate_read('/mobile/userHealth/recovery/detailByDate', params)
        for params in [{'pageNo': 0, 'pageSize': 200}, {'pageNo': 1, 'pageSize': 201}, {'pageNo': True, 'pageSize': 1}]:
            with self.assertRaises(api.ApiReadError):
                api.validate_read('/app/actionLibraryGroup/page', params)

    def test_failed_response_does_not_echo_server_message_or_token(self):
        c = client([{'code': 401, 'message': 'TEST_TOKEN_NOT_REAL'}])
        with self.assertRaises(api.ApiReadError) as raised:
            c.verify_account()
        self.assertNotIn('TEST_TOKEN_NOT_REAL', str(raised.exception))

    def test_redirect_handler_never_forwards_session_headers(self):
        request = api.urllib.request.Request('https://euapi.speediance.com/api/app/userinfo/info',
                                             headers={'Token': 'TEST_TOKEN_NOT_REAL'})
        self.assertIsNone(api.NoRedirect().redirect_request(request, None, 302, 'Found', {},
                                                           'https://other.invalid/'))

    def test_successful_reads_do_not_enable_planning_with_unknown_restrictions(self):
        c = client([{'code': 0, 'data': {'appUserId': 123}},
                    {'code': 0, 'page': 1, 'total': 1,
                     'data': [{'id': 1, 'isPreferenceBlacklist': 0}]},
                    {'code': 401}, {'code': 401},
                    {'code': 0, 'data': [{'muscleDetailList': [
                        {'muscleGroupConfigId': 3, 'muscleLoadStatus': 0}]}]},
                    {'code': 0, 'data': {'muscleLoadResp': {}}},
                    {'code': 0, 'data': []}])
        result = c.context('2026-12-01')
        self.assertEqual(result['blacklist']['status'], 'available')
        self.assertEqual(result['muscle_freshness']['status'], 'available')
        self.assertEqual(result['injury_restrictions']['status'], 'error')
        self.assertFalse(result['planning_ready'])
        self.assertNotIn('date', result)
        self.assertEqual(result['requested_summary_date'], '2026-12-01')
        self.assertEqual(result['muscle_freshness']['summary_requested_date'], '2026-12-01')

    def test_wire_codes_follow_native_branches_not_enum_ordinals(self):
        detail = [{'muscleDetailList': [{'muscleGroupConfigId': n, 'muscleLoadStatus': n}
                                       for n in range(1, 6)]}]
        rows = api.project_muscles(detail, {'muscleLoadResp': {}}, {})['muscles']
        self.assertEqual([x['state'] for x in rows],
                         ['inactive', 'inactive_warning', 'ready', 'recovering', 'overload'])
        self.assertEqual(rows[3]['manufacturer_symbol'], 'optimal')
        self.assertEqual(rows[3]['label_de'], 'Erholung')

    def test_unknown_codes_never_inherit_native_inactive_fallback(self):
        detail = [{'muscleDetailList': [{'muscleGroupConfigId': 1, 'muscleLoadStatus': 99}]}]
        value = api.project_muscles(detail, {'muscleLoadResp': {}}, {})
        self.assertEqual(value['muscles'][0]['state'], 'unknown')
        self.assertIsNone(value['muscles'][0]['manufacturer_symbol'])

    def test_muscle_snapshot_does_not_accept_a_misleading_historical_date(self):
        api.validate_read('/mobile/muscleLoad/detail', {})
        with self.assertRaises(api.ApiReadError):
            api.validate_read('/mobile/muscleLoad/detail', {'dateStr': '2026-12-01'})

    def test_snapshot_without_measurement_time_is_not_fresh_or_planning_usable(self):
        detail = [{'muscleDetailList': [{'muscleGroupConfigId': 1, 'muscleLoadStatus': 3}]}]
        value = api.project_muscles(detail, {'muscleLoadResp': {}}, {})
        self.assertEqual(value['muscles'][0]['state'], 'ready')
        self.assertEqual(value['freshness_status'], 'unknown')
        self.assertEqual(value['time_basis'], 'undated_server_snapshot')
        self.assertIsNone(value['as_of'])
        self.assertIsNone(value['source_updated_at'])
        self.assertFalse(value['planning_usable'])

    def test_injury_probe_is_get_only_and_excludes_all_mutations(self):
        c = client()
        c.verified = True
        for suffix in ['batchAdd', 'batchRemove', 'markInjuryHistoryUpdatePending']:
            with self.assertRaises(api.ApiReadError):
                c.get('/app/userInjuryMuscleLimit/' + suffix)
        for path in api.INJURY_READS.values():
            api.validate_read(path, {})
            with self.assertRaises(api.ApiReadError):
                api.validate_read(path, {'appUserId': 456})
        c.opener.open.assert_not_called()

    def test_injury_schema_does_not_export_text_credentials_or_dynamic_ids(self):
        value = {'injuryHistory': 'PRIVATE_CLINICAL_TEXT', 'token': 'SECRET_TOKEN',
                 'appUserId': 987654321, '987654321': {'private clinical text': 'SECRET'}}
        output = json.dumps(api.value_free_schema(value))
        for secret in ['PRIVATE_CLINICAL_TEXT', 'SECRET_TOKEN', '987654321', 'private clinical text']:
            self.assertNotIn(secret, output)
        self.assertIn('<dynamic-key>', output)

    def test_injury_owner_check_checks_nested_records_and_unknown_ownership(self):
        self.assertEqual(api.check_response_owners([{'appUserId': 123}, {'userId': '123'}], 123), 'matches')
        self.assertEqual(api.check_response_owners({'injuryHistory': ''}, 123), 'not_supplied')
        for value in [[{'userId': 123}, {'userId': 456}], {'appUserId': True}]:
            with self.assertRaises(api.ApiReadError):
                api.check_response_owners(value, 123)

    def test_injury_probe_checks_identity_first_and_does_not_enable_planning(self):
        c = client([{'code': 0, 'data': {'appUserId': 123}},
                    {'code': 0, 'data': [{'muscleConfigId': 42}]},
                    {'code': 0, 'data': {'injuryHistory': 'PRIVATE_CLINICAL_TEXT'}}])
        result = c.probe_injuries()
        self.assertEqual(c.requests, 3)
        requests = [x.args[0] for x in c.opener.open.call_args_list]
        self.assertEqual([x.get_method() for x in requests], ['GET'] * 3)
        self.assertEqual([api.urllib.parse.urlsplit(x.full_url).path for x in requests],
                         ['/api/app/userinfo/info'] + ['/api' + p for p in api.INJURY_READS.values()])
        self.assertNotIn('PRIVATE_CLINICAL_TEXT', json.dumps(result))
        self.assertEqual(result['contract_status'], 'pending_response_validation')
        self.assertFalse(result['planning_ready'])

    def test_injury_probe_rejects_mismatched_response_and_reports_missing_source(self):
        c = client([{'code': 0, 'data': {'appUserId': 123}},
                    {'code': 0, 'data': [{'userId': 456}]},
                    {'code': 401, 'message': 'SECRET_TOKEN'}])
        result = c.probe_injuries()
        self.assertTrue(result['account_verified'])
        self.assertTrue(all(x['status'] == 'error' for x in result['sources'].values()))
        self.assertNotIn('SECRET_TOKEN', json.dumps(result))

    def test_selected_flags_and_muscle_identity_control_exclusions(self):
        data = [{'muscleConfigId': 6, 'name': 'source biceps', 'selected': True},
                {'muscleConfigId': 7, 'name': 'source triceps', 'selected': False},
                {'muscleConfigId': 11, 'name': 'source abs', 'selected': True}]
        index = {6: {'name': 'Bizeps', 'training_part_id': 16},
                 7: {'name': 'Trizeps', 'training_part_id': 16},
                 11: {'name': 'Abs', 'training_part_id': 17}}
        result = api.project_body_exclusions(data, index)
        self.assertEqual([x['muscle_config_id'] for x in result['excluded_muscles']], [6, 11])
        self.assertEqual(result['catalog_muscles'], 3)
        self.assertFalse(result['body_regions'][0]['all_returned_region_muscles_selected'])
        self.assertTrue(result['body_regions'][1]['all_returned_region_muscles_selected'])
        self.assertEqual(result['body_regions'][1]['name_de'], 'Bauch')
        self.assertIsNone(result['source_updated_at'])

    def test_missing_empty_duplicate_or_non_boolean_injury_catalog_is_not_no_exclusions(self):
        cases = [[], None, [{'muscleConfigId': 1}], [{'muscleConfigId': 1, 'selected': 1}],
                 [{'muscleConfigId': 1, 'selected': False}] * 2]
        for data in cases:
            with self.assertRaises(api.ApiReadError):
                api.project_body_exclusions(data, {})
        value = api.project_body_exclusions([{'muscleConfigId': 1, 'selected': False}], {})
        self.assertEqual(value['excluded_muscles'], [])
        self.assertEqual(value['status'], 'available')

    def test_unmapped_exclusion_is_preserved_instead_of_dropped(self):
        result = api.project_body_exclusions([{'muscleConfigId': 999, 'selected': True}], {})
        self.assertEqual(result['unmapped_selected_muscle_ids'], [999])
        self.assertEqual(result['excluded_muscles'][0]['muscle_config_id'], 999)
        self.assertEqual(result['body_regions'], [])

    def test_complaint_text_timestamp_and_flags_stay_separate(self):
        result = api.project_injury_history({'injuryHistory': 'Synthetic constraint', 'showInjury': 1,
                                             'timestamp': 1700000000, 'updateSuccess': True,
                                             'token': 'SECRET_TOKEN', 'unrelatedHealth': 12345})
        self.assertEqual(result['source_updated_at'], '2023-11-14T22:13:20+00:00')
        self.assertEqual(result['text'], 'Synthetic constraint')
        self.assertTrue(result['requires_review'])
        self.assertNotIn('SECRET_TOKEN', json.dumps(result))
        self.assertNotIn('unrelatedHealth', result)
        pending = api.project_injury_history({'injuryHistory': 'Older text', 'showInjury': 99,
                                              'timestamp': 0, 'updateSuccess': False})
        self.assertEqual(pending['text'], 'Older text')
        self.assertFalse(pending['raw_update_success'])
        self.assertIsNone(pending['source_updated_at'])

    def test_missing_complaint_or_unknown_timestamp_units_are_not_silently_normalized(self):
        base = {'injuryHistory': '', 'showInjury': 1, 'timestamp': 1700000000, 'updateSuccess': True}
        for override in [{'injuryHistory': None}, {'updateSuccess': None},
                         {'showInjury': True}, {'timestamp': 1700000000000}]:
            with self.assertRaises(api.ApiReadError):
                api.project_injury_history({**base, **override})
        result = api.project_injury_history(base)
        self.assertFalse(result['text_present'])
        self.assertEqual(result['status'], 'available')

    def test_catalog_region_identity_conflicts_fail(self):
        row = lambda part: {'mainMuscleGroupList': [{'configId': '6', 'trainingPartId2': part,
                                                    'muscleGroupName': 'Bizeps'}]}
        self.assertEqual(api.catalog_muscles([row(16)])[6]['training_part_id'], 16)
        with self.assertRaises(api.ApiReadError):
            api.catalog_muscles([row(16), row(17)])

    def test_partial_injury_source_failure_preserves_successful_exclusions(self):
        c = client([{'code': 0, 'data': {'appUserId': 123}},
                    {'code': 0, 'data': [{'muscleConfigId': 11, 'selected': True}]}, {'code': 401}])
        c.verify_account()
        result = c.read_injuries()
        self.assertEqual(result['status'], 'partial')
        self.assertEqual(result['body_exclusions']['excluded_muscles'][0]['muscle_config_id'], 11)
        self.assertEqual(result['other_discomfort']['status'], 'error')
        self.assertFalse(result['planning_usable'])

    def test_available_injury_sources_do_not_enable_planning_or_date_body_exclusions(self):
        c = client([{'code': 0, 'data': {'appUserId': 123}},
                    {'code': 0, 'page': 1, 'total': 1,
                     'data': [{'id': 1, 'isPreferenceBlacklist': 0}]},
                    {'code': 0, 'data': [{'muscleConfigId': 11, 'selected': True}]},
                    {'code': 0, 'data': {'injuryHistory': '', 'showInjury': 1,
                                       'timestamp': 1700000000, 'updateSuccess': True}},
                    {'code': 0, 'data': [{'muscleDetailList': [
                        {'muscleGroupConfigId': 11, 'muscleLoadStatus': 3}]}]},
                    {'code': 0, 'data': {'muscleLoadResp': {}}},
                    {'code': 0, 'data': []}])
        result = c.context('2026-12-02')
        injuries = result['injury_restrictions']
        self.assertEqual(injuries['status'], 'available')
        self.assertIsNone(injuries['body_exclusions']['source_updated_at'])
        self.assertIsNotNone(injuries['other_discomfort']['source_updated_at'])
        self.assertFalse(result['planning_ready'])


if __name__ == '__main__':
    unittest.main()
