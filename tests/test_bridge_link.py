import sys,unittest
from pathlib import Path
from unittest.mock import patch,Mock
from concurrent.futures import Future
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from chatgpt_bridge import DeviceLink,completed

class BridgeLinkTests(unittest.TestCase):
 def test_connected_device_never_reconnects_or_sends_an_action(self):
  transport=Mock();transport.state.return_value=b'device';link=DeviceLink('adb','192.0.2.1:5555',transport)
  link.ensure();link.ensure();transport.state.assert_called_once();transport.reconnect.assert_not_called();transport.shell.assert_not_called()
 def test_disconnected_peer_is_reconnected_and_confirmed(self):
  transport=Mock();transport.state.side_effect=[b'offline',b'device'];link=DeviceLink('adb','192.0.2.1:5555',transport)
  link.ensure();self.assertTrue(link.ready);transport.reconnect.assert_called_once();transport.shell.assert_not_called()
 def test_missing_peer_fails_without_replaying_work_and_limits_attempts(self):
  transport=Mock();transport.state.side_effect=OSError;link=DeviceLink('adb','192.0.2.1:5555',transport)
  for _ in range(2):
   with self.assertRaises(OSError):link.ensure()
  self.assertEqual(transport.state.call_count,2);transport.reconnect.assert_called_once();transport.shell.assert_not_called()
 def test_usb_serial_is_never_treated_as_a_network_destination(self):
  transport=Mock();transport.state.return_value=b'offline'
  with self.assertRaises(OSError):DeviceLink('adb','USB-serial',transport).ensure()
  transport.reconnect.assert_not_called()
 def test_failed_background_job_returns_no_exception_text(self):
  failed=Future();failed.set_exception(RuntimeError('private information'))
  result=completed(failed,'spotify');self.assertTrue(result['background_job_failed']);self.assertNotIn('private',str(result));self.assertEqual(result['exception_type'],'RuntimeError')
 def test_successful_job_keeps_its_result(self):
  good=Future();good.set_result({'verified':True});self.assertEqual(completed(good,'spotify'),{'verified':True})
