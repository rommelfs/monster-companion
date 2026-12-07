import importlib.util
from pathlib import Path
import sys
import subprocess
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
spec=importlib.util.spec_from_file_location('command_suite',Path(__file__).resolve().parents[1]/'scripts/run-command-suite.py')
suite=importlib.util.module_from_spec(spec);spec.loader.exec_module(suite)

class CommandSuiteSafetyTests(unittest.TestCase):
    def test_load_activation_and_generic_device_commands_are_not_in_live_allowlist(self):
        for action in ['weight_set','load_on','start_training','resume_training','reboot','shell','unknown']:
            with self.assertRaises(ValueError):suite.permitted(action)
    def test_each_non_load_command_has_an_explicit_test_category(self):
        expected={'open','play','pause','next','previous','up','down','rotate','skip_rest','load_off','none'}
        self.assertEqual(expected,suite.DEVICE_ACTIONS)
        for action in expected:self.assertEqual(action,suite.permitted(action))
    def test_failed_or_unconfirmed_hardware_does_not_make_ci_green(self):
        self.assertEqual(1,suite.result_code([{'name':'rotate','status':'failed'}]))
        self.assertEqual(2,suite.result_code([{'name':'play','status':'unconfirmed'}]))
        self.assertEqual(2,suite.result_code([{'name':'play','status':'not_run'}]))
    def test_legacy_live_runner_cannot_bypass_incident_lock_even_in_resume_mode(self):
        for extra in [[],['--resume-controls','--skip-local']]:
            result=subprocess.run([sys.executable,suite.__file__,'--live','--serial','unreachable-device']+extra,capture_output=True,text=True)
            self.assertEqual(2,result.returncode)
            self.assertIn('Historical live suite disabled',result.stderr)
    def test_explicit_followup_skip_and_load_exclusion_are_reported_without_false_failure(self):
        cases=[{'name':'weight_matrix','status':'not_run'},{'name':'load_on','status':'excluded'}]
        self.assertEqual(2,suite.result_code(cases));self.assertEqual(0,suite.result_code(cases,True))

if __name__=='__main__':unittest.main()
