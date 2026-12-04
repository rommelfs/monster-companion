import sys,unittest
from pathlib import Path
from unittest.mock import patch,Mock
from concurrent.futures import Future
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from chatgpt_bridge import DeviceLink,completed

class BridgeLinkTests(unittest.TestCase):
 def test_connected_device_never_reconnects_or_sends_an_action(self):
  link=DeviceLink('adb','192.0.2.1:5555')
  with patch('chatgpt_bridge.subprocess.run',return_value=Mock(returncode=0,stdout=b'device\n')) as run:
   link.ensure();link.ensure();self.assertEqual(run.call_count,1);self.assertEqual(run.call_args.args[0],['adb','-s','192.0.2.1:5555','get-state'])
 def test_disconnected_peer_is_reconnected_and_confirmed(self):
  link=DeviceLink('adb','192.0.2.1:5555')
  with patch('chatgpt_bridge.subprocess.run',side_effect=[Mock(returncode=1,stdout=b''),Mock(returncode=0),Mock(returncode=0,stdout=b'device')]) as run:
   link.ensure();self.assertTrue(link.ready);self.assertEqual(run.call_args_list[1].args[0],['adb','connect','192.0.2.1:5555'])
 def test_missing_peer_fails_without_replaying_work_and_limits_attempts(self):
  link=DeviceLink('adb','192.0.2.1:5555')
  with patch('chatgpt_bridge.subprocess.run',return_value=Mock(returncode=1,stdout=b'')) as run:
   for _ in range(2):
    with self.assertRaises(OSError):link.ensure()
   self.assertEqual(run.call_count,3)
 def test_usb_serial_is_never_treated_as_a_network_destination(self):
  with patch('chatgpt_bridge.subprocess.run',return_value=Mock(returncode=1,stdout=b'')) as run:
   with self.assertRaises(OSError):DeviceLink('adb','USB-serial').ensure()
   self.assertEqual(run.call_count,1)
 def test_failed_background_job_returns_no_exception_text(self):
  failed=Future();failed.set_exception(RuntimeError('private information'))
  result=completed(failed,'spotify');self.assertTrue(result['background_job_failed']);self.assertNotIn('private',str(result));self.assertEqual(result['exception_type'],'RuntimeError')
 def test_successful_job_keeps_its_result(self):
  good=Future();good.set_result({'verified':True});self.assertEqual(completed(good,'spotify'),{'verified':True})
