import contextlib
import io
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock,patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import calendar_probe as p
from speediance_api import AccountSession,ApiReadError
import test_family_planner as fixtures

class ProbeTests(unittest.TestCase):
    setUp=fixtures.FamilyTests.setUp
    tearDown=fixtures.FamilyTests.tearDown
    def arguments(self):
        return ['calendar_probe.py','--db',str(self.path),'--owner','--serial','synthetic-device','--date','2026-12-02',
                '--use-device-sessions','--output',str(self.root/'calendar.json')]
    def test_selects_explicitly_bound_owner_not_current_active_session_and_keeps_tokens_private(self):
        owner=AccountSession(10,101,'SYNTHETIC_OWNER_TOKEN');other=AccountSession(10,102,'SYNTHETIC_OTHER_TOKEN')
        reader=Mock(requests=3);reader.calendar.return_value={'calendar_written':False,'reservation_verified':False}
        output=io.StringIO()
        with patch.object(sys,'argv',self.arguments()),patch.object(p,'load_device_sessions',return_value=([other,owner],102)),patch.object(p.WebConfig,'download'),patch.object(p,'ProfileApi',return_value=reader) as factory,contextlib.redirect_stdout(output):p.main()
        self.assertIs(factory.call_args.args[1],owner);reader.calendar.assert_called_once_with('2026-12-02')
        result=json.loads(output.getvalue());self.assertFalse(result['calendar_written']);self.assertFalse(result['reservation_verified'])
        self.assertNotIn('SYNTHETIC',output.getvalue());self.assertEqual((self.root/'calendar.json').stat().st_mode&0o777,0o600)
    def test_missing_or_duplicate_selected_session_never_sends_manufacturer_requests(self):
        owner=AccountSession(10,101,'SYNTHETIC_OWNER_TOKEN');other=AccountSession(10,102,'SYNTHETIC_OTHER_TOKEN')
        for sessions in ([other],[owner,owner]):
            with patch.object(sys,'argv',self.arguments()),patch.object(p,'load_device_sessions',return_value=(sessions,102)),patch.object(p.WebConfig,'download') as config,patch.object(p,'ProfileApi') as factory:
                with self.assertRaises(ApiReadError):p.main()
                config.assert_not_called();factory.assert_not_called()
        self.assertFalse((self.root/'calendar.json').exists())

if __name__=='__main__':unittest.main()
