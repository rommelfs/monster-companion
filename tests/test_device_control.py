import copy
import json
from pathlib import Path
import sys
import threading
import time
import unittest
import uuid
from unittest.mock import Mock,patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import device_control as control
import test_family_planner as fixtures

def state(current):
    values=[]
    for i in range(9):values.append([current+i-4,[36+i*112,1578,148+i*112,1752]])
    return {'package':control.weight.PACKAGE,'unit':'kg','load_off':True,'current_kg':current,'bounds':[36,1578,1044,1752],'values':values}

class DeviceControlTests(unittest.TestCase):
    def setUp(self):
        fixtures.FamilyTests.setUp(self);self.store.pair_parent_device(self.cap,self.root/'pair',self.root/'code');control.tables(self.store);self.device=self.store._parent_device()
        self.req={'request_id':str(uuid.uuid4()),'session_id':str(uuid.uuid4()),'boot_count':1,'action':'weight_set','profile_id':self.ids[101],'expected_kg':14,'target_kg':13}
    def tearDown(self):fixtures.FamilyTests.tearDown(self)
    def signed(self,req=None,purpose='device_control_request'):
        return control.envelope(self.device,purpose,req or self.req,15)
    def bridge(self):
        bridge=control.Bridge(self.path,'fake','fake',self.cap,threading.Event());self.addCleanup(bridge.store.close);bridge.ui=Mock();bridge.boot=Mock(return_value=1);return bridge
    def test_only_exact_weight_and_rotation_contracts_are_accepted(self):
        self.assertEqual(control.request(self.device,self.signed())[0],self.req)
        for action in ['load_on','load_off','start_training','shell','set-weight']:
            req=dict(self.req,action=action)
            with self.assertRaises(control.Rejected):control.request(self.device,self.signed(req))
        for value in [True,float('nan'),111,16.2]:
            with self.assertRaises((ValueError,TypeError)):control.request(self.device,self.signed(dict(self.req,target_kg=value)))
        with self.assertRaises(control.Rejected):control.request(self.device,self.signed(dict(self.req,command='tap')))
    def test_signature_domain_device_and_expiry_are_checked(self):
        bad=self.signed();bad['mac']='bad'
        with self.assertRaises(control.Rejected):control.request(self.device,bad)
        with self.assertRaises(control.Rejected):control.request(self.device,self.signed(purpose='spotify_account_prepare'))
        with self.assertRaises(control.Rejected):control.request(self.device,self.signed(),now=int(time.time())+20)
        other=dict(self.device,device_id=str(uuid.uuid4()))
        with self.assertRaises(control.Rejected):control.request(other,self.signed())
    def test_durable_acceptance_prevents_replay_and_changed_payload(self):
        self.assertTrue(control.accept(self.store,self.req));self.assertFalse(control.accept(self.store,self.req))
        with self.assertRaises(control.Rejected):control.accept(self.store,dict(self.req,target_kg=12))
        bridge=self.bridge();self.assertEqual(bridge.store.db.execute('SELECT status FROM device_controls').fetchone()[0],'blocked');self.assertFalse(control.accept(bridge.store,self.req))
    def test_bad_snapshot_or_target_is_rejected_without_input(self):
        good=state(14);self.assertEqual(control.snapshot_state(good)['current_kg'],14)
        for key,value in [('load_off',False),('package','foreign'),('unit','lb'),('current_kg',18)]:
            bad=copy.deepcopy(good);bad[key]=value
            with self.assertRaises(ValueError):control.snapshot_state(bad)
        with self.assertRaises(ValueError):control.weight.plan(control.snapshot_state(good),40,14)
    def test_legacy_weight_entry_is_suspended_before_boot_lease_or_input(self):
        bridge=self.bridge();bridge.set_weight=Mock()
        with self.assertRaisesRegex(control.Rejected,'weight_control_suspended'):bridge.execute(self.req,time.time()+15)
        bridge.boot.assert_not_called();bridge.set_weight.assert_not_called();bridge.ui.run.assert_not_called()
    def test_expired_boot_changed_or_busy_commands_never_reach_actions(self):
        bridge=self.bridge();bridge.set_weight=Mock();bridge.rotate=Mock()
        with self.assertRaises(control.Rejected):bridge.execute(self.req,time.time()-1)
        with self.assertRaises(control.Rejected):bridge.execute(dict(self.req,boot_count=2),time.time()+15)
        with control.NATIVE_UI_LOCK:
            with self.assertRaises(control.Rejected):bridge.execute(self.req,time.time()+15)
        bridge.set_weight.assert_not_called();bridge.rotate.assert_not_called()
    def test_native_profile_mismatch_stops_before_snapshot_and_input(self):
        bridge=self.bridge();bridge.probe=Mock()
        with patch('active_profile.device',return_value={'profile_id':self.ids[102]}):
            with self.assertRaises(control.Rejected):bridge.set_weight(self.req,time.time()+15)
        bridge.probe.assert_not_called();bridge.ui.run.assert_not_called()
    def test_success_is_based_on_actual_weight_readback_and_has_one_input(self):
        bridge=self.bridge();bridge.probe=Mock(side_effect=lambda *args:control.snapshot_state(state(14 if bridge.probe.call_count==1 else 13)))
        with patch('active_profile.device',return_value={'profile_id':self.ids[101]}),patch.object(control.time,'sleep'):
            self.assertIn('zurückgelesen',bridge.set_weight(self.req,time.time()+15))
        bridge.ui.run.assert_called_once();self.assertIn(control.weight.SHELL_CLASS,bridge.ui.run.call_args.args)
    def test_mismatching_readback_does_not_repeat_input(self):
        bridge=self.bridge();bridge.probe=Mock(side_effect=lambda *args:control.snapshot_state(state(14)))
        with patch('active_profile.device',return_value={'profile_id':self.ids[101]}),patch.object(control.time,'sleep'):
            with self.assertRaisesRegex(control.Rejected,'not_confirmed'):bridge.set_weight(self.req,time.time()+15)
        bridge.ui.run.assert_called_once()
    def test_expiry_after_input_reports_unknown_result_without_retry(self):
        bridge=self.bridge();bridge.probe=Mock(side_effect=[control.snapshot_state(state(14)),control.Rejected('control_expired')])
        with patch('active_profile.device',return_value={'profile_id':self.ids[101]}),patch.object(control.time,'sleep'):
            with self.assertRaisesRegex(control.Rejected,'control_readback_unknown_no_retry'):bridge.set_weight(self.req,time.time()+15)
        bridge.ui.run.assert_called_once()
        self.assertIn('Rückmeldung fehlt',control.friendly(control.Rejected('control_readback_unknown_no_retry')))
    def test_rotation_and_second_request_restore_all_original_settings(self):
        bridge=self.bridge();display={'user':'free','fixed':'default'}
        settings={'accelerometer_rotation':1,'user_rotation':0}
        def setting(name,value=None):
            if value is not None:settings[name]=value
            return settings[name]
        bridge.setting=setting
        def wm(command,*args):
            key='user' if command=='user-rotation' else 'fixed'
            if args:display[key]=' '.join(args)
            return display[key]
        bridge.wm=wm;bridge.rotation=lambda:2 if display['fixed']=='enabled' and display['user']=='lock 2' else 0
        with patch.object(control.time,'sleep'):
            self.assertIn('180',bridge.rotate(time.time()+15));self.assertEqual(display,{'user':'lock 2','fixed':'enabled'})
            self.assertIn('wiederhergestellt',bridge.rotate(time.time()+15));self.assertEqual(display,{'user':'free','fixed':'default'})
        self.assertEqual(bridge.store.db.execute('SELECT COUNT(*) FROM device_rotation').fetchone()[0],0)
        self.assertEqual(settings,{'accelerometer_rotation':1,'user_rotation':0})
    def test_failed_rotation_rolls_back_without_claiming_success(self):
        bridge=self.bridge();display={'user':'free','fixed':'default'}
        bridge.setting=Mock(side_effect=lambda name,value=None:1 if name=='accelerometer_rotation' else 0)
        def wm(command,*args):
            key='user' if command=='user-rotation' else 'fixed'
            if args:display[key]=' '.join(args)
            return display[key]
        bridge.wm=wm;bridge.rotation=lambda:0
        with patch.object(control.time,'sleep'):
            with self.assertRaises(control.Rejected):bridge.rotate(time.time()+15)
        self.assertEqual(display,{'user':'free','fixed':'default'})
    def test_completion_refreshes_readiness_before_the_next_command_can_arrive(self):
        bridge=self.bridge();bridge.boot_count=1;bridge.publish=Mock();bridge.status(self.req,{'status':'completed','message':'checked'})
        self.assertEqual([x.args[0] for x in bridge.publish.call_args_list],['device-control-heartbeat.json','device-control-status.json'])

if __name__=='__main__':unittest.main()
