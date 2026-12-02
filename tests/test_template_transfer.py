import copy
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import Mock
from test_speediance_api import Response
from speediance_api import WebConfig
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import template_transfer as t
from speediance_api import ApiReadError
import test_family_planner as fixtures

def native_fixture_patch(content,native,owner):
    # Explicit legacy native-editor contract fixtures, not the history workflow.
    return t.timing_patch(content,native,owner,allow_editor_defaults=True)


class TimingMappingTests(unittest.TestCase):
    def data(self):
        content={'exercises':[{'movement_id':7,'phase':'main','sets':2,'duration_seconds':80,'rest_seconds':30}]}
        native={'id':5,'code':'synthetic-code','name':'MC60 synthetic','createUserId':101,'deviceType':1,'actionLibraryList':[
            {'groupId':7,'actionLibraryId':900,'isUseDevice':1,'leftRight':'1,2','weights':'8,9','level':'0,0','sportMode':'1,1',
             'counterweight2':'13,13','percent1rmStr':'65,65','setsAndReps':'12,12','breakTime2':'60,60'}]}
        return content,native
    def test_editor_defaults_do_not_silently_replace_historical_loads(self):
        content,native=self.data()
        with self.assertRaises(ApiReadError):t.timing_patch(content,native,101)

    def test_splits_time_not_budget_and_copies_native_load_per_side(self):
        c,n=self.data();body,mapping=native_fixture_patch(c,n,101);r=body['actionLibraryList'][0]
        self.assertEqual(r['setsAndReps'],'40,40,40,40');self.assertEqual(r['weights'],'8,9,8,9')
        self.assertEqual(r['leftRight'],'1,2,1,2');self.assertEqual(r['breakTime2'],'0,30,0,30')
        self.assertEqual(r['selectCompletionMethod'],'0,0,0,0');self.assertEqual(r['templatePresetId'],-1)
        self.assertEqual(mapping[0]['logical_sets'],2);self.assertEqual(mapping[0]['native_set_rows'],4)
        self.assertEqual(n['actionLibraryList'][0]['setsAndReps'],'12,12')
    def test_ambiguous_side_dosage_or_foreign_owner_is_not_imported(self):
        for change in ('owner','name','group','side','odd','missing_load'):
            c,n=self.data()
            if change=='owner':n['createUserId']=202
            elif change=='name':n['name']='Existing personal template'
            elif change=='group':n['actionLibraryList'][0]['groupId']=8
            elif change=='side':n['actionLibraryList'][0]['leftRight']='0,1'
            elif change=='odd':c['exercises'][0]['duration_seconds']=81
            else:n['actionLibraryList'][0]['weights']=''
            with self.subTest(change=change),self.assertRaises(ApiReadError):native_fixture_patch(c,n,101)
    def test_readback_requires_order_dosage_mode_and_personal_weights(self):
        c,n=self.data();body,_=native_fixture_patch(c,n,101);observed=copy.deepcopy(body)
        self.assertEqual(t.compare_template(body,observed),[])
        for key in ('setsAndReps','breakTime2','weights','leftRight','selectCompletionMethod'):
            changed=copy.deepcopy(observed);changed['actionLibraryList'][0][key]='wrong'
            self.assertTrue(t.compare_template(body,changed))
    def test_native_time_only_actions_can_omit_redundant_goal_mode(self):
        c,n=self.data();n['actionLibraryList'][0].update(isUseDevice=0,leftRight='0',weights='',level=None,sportMode='1',counterweight2='',percent1rmStr=None)
        body,_=native_fixture_patch(c,n,101);observed=copy.deepcopy(body);row=observed['actionLibraryList'][0];row.pop('selectCompletionMethod');row['completionMethod']=0
        self.assertEqual(t.compare_template(body,observed),[])

    def test_editor_serializes_native_pounds_without_changing_reviewed_kilograms(self):
        c,n=self.data();body,_=native_fixture_patch(c,n,101);body['actionLibraryList'][0]['weights']='24,11,6,3.5'
        wire=t.editor_wire_body_kg(body)
        self.assertEqual(wire['actionLibraryList'][0]['weights'],'52.8,24.2,13.2,7.7')
        self.assertEqual(body['actionLibraryList'][0]['weights'],'24,11,6,3.5')
        for value in ('NaN','Infinity','-1','221','wrong'):
            body['actionLibraryList'][0]['weights']=value
            with self.assertRaises(ApiReadError):t.editor_wire_body_kg(body)

    def test_versioned_readback_requires_same_code_and_exact_next_revision(self):
        c,n=self.data();body,_=native_fixture_patch(c,n,101);v=copy.deepcopy(body);v.update(id=6,version=2)
        v['actionLibraryList'][0]['weights']='8.00,9.0,8,9'
        self.assertEqual(t.compare_template(body,v,previous_version=1),[])
        self.assertIn('id',t.compare_template(body,v))
        for key,value in [('code','foreign'),('version',3),('id',True)]:
            changed=copy.deepcopy(v);changed[key]=value
            self.assertTrue(t.compare_template(body,changed,previous_version=1))

    def test_calendar_requires_exact_date_code_revision_and_unfinished_reservation(self):
        template={'id':6,'code':'synthetic','name':'MC60 synthetic','deviceType':1,'durationMinute':68}
        entry={'code':'synthetic','templateId':6,'templateReservationId':7,'isReservation':True,'isFinish':0,
               'trainingPlanType':3,'title':'MC60 synthetic','durationMinute':68}
        month=[{'date':'2026-12-02','trainingPlanList':[entry]}]
        proof=t.verify_month_reservation(template,month,'2026-12-02')
        self.assertTrue(proof['reservation_verified']);self.assertEqual(proof['verification_view'],'v4_month')
        for key,value in [('code','other'),('templateId',5),('templateReservationId',True),('isReservation',1),('isFinish',1),('trainingPlanType',4)]:
            bad=copy.deepcopy(month);bad[0]['trainingPlanList'][0][key]=value
            with self.assertRaises(ApiReadError):t.verify_month_reservation(template,bad,'2026-12-02')
        with self.assertRaises(ApiReadError):t.verify_month_reservation(template,month,'2026-12-03')
        with self.assertRaises(ApiReadError):t.verify_month_reservation(template,month+month,'2026-12-02')

class WriteBoundaryTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown
    def test_children_and_foreign_session_cannot_reach_network_or_create_receipt(self):
        client=Mock(verified=True);client.session.server_type=10;client.session.app_user_id=101
        for pid in (self.ids[201],self.ids[102]):
            with self.assertRaises(ApiReadError):t.write_once(client,'POST',t.BOOK,{},self.root/'receipt',store=self.store,profile_id=pid,capability=self.cap)
        client.get.assert_not_called();client.opener.open.assert_not_called();self.assertFalse((self.root/'receipt').exists())
    def test_start_cancel_and_non_booking_bodies_are_rejected(self):
        client=Mock(verified=True);client.session.server_type=10;client.session.app_user_id=101
        for method,path,body in [('POST','/app/startTraining',{}),('POST',t.BOOK,{'status':0}),('PUT',t.UPDATE,{'name':'Existing personal template'})]:
            with self.assertRaises(ApiReadError):t.write_once(client,method,path,body,self.root/'receipt',store=self.store,profile_id=self.ids[101],capability=self.cap)
        client.opener.open.assert_not_called();self.assertFalse((self.root/'receipt').exists())

    def test_write_signs_transmitted_body_and_receipt_blocks_replay_after_timeout(self):
        content,native=TimingMappingTests().data();content['exercises'][0]['movement_id']=2;native['actionLibraryList'][0]['groupId']=2;body,_=native_fixture_patch(content,native,101)
        client=Mock(verified=True);client.session.server_type=10;client.session.app_user_id=101
        client.session.token='SYNTHETIC_TOKEN';client.config=WebConfig('example','0','SYNTHETIC_KEY')
        client.get.return_value={'data':native};receipt=self.root/'attempt.json'
        def timeout(request,**kwargs):
            self.assertTrue(receipt.exists())
            raw=request.data.decode();self.assertEqual(json.loads(raw)['actionLibraryList'][0]['weights'],'17.6,19.8,17.6,19.8')
            headers={k.lower():v for k,v in request.header_items()}
            self.assertEqual(headers['sign'],client.config.signature(t.UPDATE,{},headers['timestamp'],headers['nonce'],raw))
            self.assertEqual(headers['app_user_id'],'101');self.assertEqual(headers['weightunit'],'1')
            raise TimeoutError()
        client.opener.open.side_effect=timeout
        with self.assertRaises(TimeoutError):t.write_once(client,'POST',t.UPDATE,body,receipt,store=self.store,profile_id=self.ids[101],capability=self.cap)
        with self.assertRaises(FileExistsError):t.write_once(client,'POST',t.UPDATE,body,receipt,store=self.store,profile_id=self.ids[101],capability=self.cap)
        self.assertEqual(client.opener.open.call_count,1)
        marker=receipt.read_text();self.assertNotIn('SYNTHETIC_TOKEN',marker);self.assertNotIn('SYNTHETIC_KEY',marker)

    def test_foreign_or_stale_template_is_blocked_before_post(self):
        c,n=TimingMappingTests().data();body,_=native_fixture_patch(c,n,101)
        client=Mock(verified=True);client.session.server_type=10;client.session.app_user_id=101
        for changed in ({**n,'createUserId':102},{**n,'id':6}):
            client.get.return_value={'data':changed}
            with self.assertRaises(ApiReadError):t.write_once(client,'POST',t.UPDATE,body,self.root/'attempt.json',store=self.store,profile_id=self.ids[101],capability=self.cap)
        client.opener.open.assert_not_called()

    def test_owner_booking_cannot_bypass_current_muscle_exclusions(self):
        content,native=TimingMappingTests().data();native['actionLibraryList'][0]['groupId']=3
        client=Mock(verified=True);client.session.server_type=10;client.session.app_user_id=101
        client.get.return_value={'data':native};self.store.sync(self.ids[101],fixtures.snapshot(101,muscles=[11]))
        booking={'status':1,'templateCode':native['code'],'thatDay':'2026-12-02','deviceType':1}
        with self.assertRaises(ApiReadError):t.write_once(client,'POST',t.BOOK,booking,self.root/'attempt.json',store=self.store,profile_id=self.ids[101],capability=self.cap)
        client.opener.open.assert_not_called();self.assertFalse((self.root/'attempt.json').exists())

    def cancellation_data(self):
        _,native=TimingMappingTests().data();native.update(durationMinute=68)
        entry={'code':native['code'],'templateId':5,'templateReservationId':7,'isReservation':True,'isFinish':0,
               'trainingPlanType':3,'title':native['name'],'durationMinute':68}
        record={'target':{'server_type':10,'app_user_id':101,'template_code':native['code'],
                          'template_id':5,'template_reservation_id':7,'date':'2026-12-02'}}
        client=Mock(verified=True);client.session.server_type=10;client.session.app_user_id=101;client.session.token='SYNTHETIC_TOKEN'
        client.config=WebConfig('synthetic','0','SYNTHETIC_KEY')
        client.get.side_effect=[{'data':native},{'data':[{'date':'2026-12-02','trainingPlanList':[entry]}]}]
        client.opener.open.return_value=Response({'code':0})
        return client,record

    def test_explicit_cancellation_sends_only_status_zero_for_receipt_bound_calendar_entry(self):
        client,record=self.cancellation_data()
        # Current exclusions prevent booking, but must not prevent withdrawing it.
        self.store.sync(self.ids[101],fixtures.snapshot(101,muscles=[11]))
        t.cancel_reservation_once(client,record,self.root/'cancel.json',store=self.store,profile_id=self.ids[101],capability=self.cap)
        request=client.opener.open.call_args.args[0]
        self.assertEqual(request.get_method(),'POST');self.assertTrue(request.full_url.endswith(t.BOOK))
        self.assertEqual(json.loads(request.data),{'status':0,'templateCode':'synthetic-code','thatDay':'2026-12-02','deviceType':1})
        self.assertEqual(client.opener.open.call_count,1)

    def test_cancellation_rejects_foreign_or_changed_receipt_and_children_before_post(self):
        for field,value in [('app_user_id',102),('template_id',6),('template_reservation_id',8),('date','2026-12-03')]:
            client,record=self.cancellation_data();record['target'][field]=value
            with self.assertRaises(ApiReadError):t.cancel_reservation_once(client,record,self.root/'cancel.json',store=self.store,profile_id=self.ids[101],capability=self.cap)
            client.opener.open.assert_not_called()
        client,record=self.cancellation_data()
        with self.assertRaises(ApiReadError):t.cancel_reservation_once(client,record,self.root/'cancel.json',store=self.store,profile_id=self.ids[201],capability=self.cap)
        client.get.assert_not_called();client.opener.open.assert_not_called()

if __name__=='__main__':unittest.main()
