import copy
import unittest
from unittest.mock import Mock,patch
import test_family_planner as fixtures
from family_planner import FamilyError
import calendar_delivery as delivery


class CalendarDeliveryTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown

    def prepared(self,uid=102):
        content=fixtures.payload();content['exercises'][0].update(weight_kg=8,rest_seconds=30,phase='main')
        p=self.store.draft(self.ids[uid],content)
        self.store.approve(p['profile_id'],p['plan_id'],1,p['content_hash'],p['constraints_hash'],self.cap)
        intent=delivery.prepare(self.store,p['profile_id'],p['plan_id'],1,'2026-12-02',self.cap)
        body={'code':'synthetic','id':6,'name':'MC60 synthetic','deviceType':1,'actionLibraryList':[
            {'actionLibraryId':900,'weights':'8,8','setsAndReps':'6,6','leftRight':'0,0','breakTime2':'30,30','selectCompletionMethod':'1,1'}]}
        native=copy.deepcopy(body);native.update(createUserId=uid,durationMinute=20);native['actionLibraryList'][0].update(groupId=2,isUseDevice=1)
        proof={'import_verified':True,'loads_confirmed':True,'target_account':intent['target_account'],'content_hash':intent['content_hash'],'constraints_hash':intent['constraints_hash'],'template':body}
        client=Mock(verified=True);client.session.server_type=10;client.session.app_user_id=uid
        client.context.return_value=fixtures.snapshot(uid)
        entry={'code':'synthetic','templateId':6,'templateReservationId':7,'isReservation':True,'isFinish':0,'trainingPlanType':3,'title':'MC60 synthetic','durationMinute':20}
        empty=[{'date':'2026-12-02','trainingPlanList':[]}];booked=[{'date':'2026-12-02','trainingPlanList':[entry]}]
        client.get.side_effect=[{'data':native},{'data':empty},{'data':booked}]
        return intent,proof,client,native,empty,booked

    def test_calendar_booking_targets_each_adult_and_reads_exact_reservation_back(self):
        for uid in (101,102):
            with self.subTest(account=uid):
                intent,proof,client,*_=self.prepared(uid)
                with patch.object(delivery,'_send_once') as send:
                    result=delivery.book_once(self.store,intent,proof,client,self.root/str(uid),self.cap)
                self.assertTrue(result['reservation_verified']);self.assertFalse(result['training_started'])
                self.assertTrue(delivery.display(self.store,intent['profile_id'],intent['plan_id'],1,'2026-12-02')['reservation_verified'])
                self.assertEqual(send.call_args.args[1:4],('POST','/app/templateReservation',{'status':1,'templateCode':'synthetic','thatDay':'2026-12-02','deviceType':1}))
                client.verify_account.assert_called_once()

    def test_unconfirmed_import_and_wrong_session_cannot_book(self):
        intent,proof,client,*_=self.prepared()
        with patch.object(delivery,'_send_once') as send:
            with self.assertRaises(FamilyError):delivery.book_once(self.store,intent,{},client,self.root/'attempt',self.cap)
            client.session.app_user_id=101
            with self.assertRaises(FamilyError):delivery.book_once(self.store,intent,proof,client,self.root/'attempt',self.cap)
            send.assert_not_called();client.get.assert_not_called()

    def test_missing_weights_changed_profile_and_children_cannot_book(self):
        intent,proof,client,native,empty,booked=self.prepared()
        native['actionLibraryList'][0]['weights']='9,9';client.get.side_effect=[{'data':native}]
        with patch.object(delivery,'_send_once') as send:
            with self.assertRaises(FamilyError):delivery.book_once(self.store,intent,proof,client,self.root/'attempt',self.cap)
            self.store.sync(self.ids[102],fixtures.snapshot(102,muscles=[1]))
            with self.assertRaises(FamilyError):delivery.book_once(self.store,intent,proof,client,self.root/'attempt',self.cap)
            send.assert_not_called()
        child=self.store.draft(self.ids[201],fixtures.payload())
        with self.assertRaises(FamilyError):delivery.prepare(self.store,self.ids[201],child['plan_id'],1,'2026-12-02',self.cap)

    def test_existing_booking_is_not_duplicated_and_unclear_attempt_is_not_replayed(self):
        intent,proof,client,native,empty,booked=self.prepared();client.get.side_effect=[{'data':native},{'data':booked}]
        with patch.object(delivery,'_send_once') as send:
            self.assertTrue(delivery.book_once(self.store,intent,proof,client,self.root/'attempt',self.cap)['reservation_verified'])
            send.assert_not_called()
        receipt=self.root/'unclear';receipt.write_text('{}');client.get.side_effect=[{'data':native},{'data':empty}]
        with patch.object(delivery,'_send_once') as send:
            with self.assertRaises(FileExistsError):delivery.book_once(self.store,intent,proof,client,receipt,self.cap)
            send.assert_not_called()
        self.store.sync(self.ids[102],fixtures.snapshot(102,muscles=[1]))
        self.assertFalse(delivery.display(self.store,intent['profile_id'],intent['plan_id'],1,'2026-12-02')['reservation_verified'])


if __name__=='__main__':unittest.main()
