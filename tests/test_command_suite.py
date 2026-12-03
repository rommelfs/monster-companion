import importlib.util
from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
spec=importlib.util.spec_from_file_location('command_suite',Path(__file__).resolve().parents[1]/'scripts/run-command-suite.py')
suite=importlib.util.module_from_spec(spec);spec.loader.exec_module(suite)

class CommandSuiteSafetyTests(unittest.TestCase):
    def test_load_activation_and_generic_device_commands_are_not_in_live_allowlist(self):
        for action in ['load_on','start_training','resume_training','reboot','shell','unknown']:
            with self.assertRaises(ValueError):suite.permitted(action)
    def test_each_non_load_command_has_an_explicit_test_category(self):
        expected={'open','play','pause','next','previous','up','down','rotate','skip_rest','load_off','weight_set','none'}
        self.assertEqual(expected,suite.DEVICE_ACTIONS)
        for action in expected:self.assertEqual(action,suite.permitted(action))
    def test_failed_or_unconfirmed_hardware_does_not_make_ci_green(self):
        self.assertEqual(1,suite.result_code([{'name':'rotate','status':'failed'}]))
        self.assertEqual(2,suite.result_code([{'name':'play','status':'unconfirmed'}]))
        self.assertEqual(2,suite.result_code([{'name':'play','status':'not_run'}]))
    def test_explicit_followup_skip_and_load_exclusion_are_reported_without_false_failure(self):
        cases=[{'name':'weight_matrix','status':'not_run'},{'name':'load_on','status':'excluded'}]
        self.assertEqual(2,suite.result_code(cases));self.assertEqual(0,suite.result_code(cases,True))

if __name__=='__main__':unittest.main()
