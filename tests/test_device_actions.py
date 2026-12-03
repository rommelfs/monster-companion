"""Device lease lifecycle without a device; fake transport is a bounded child process."""
from pathlib import Path
import sys
import tempfile
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from device_actions import RemoteUiLease

class LeaseTests(unittest.TestCase):
    def fake(self,code):
        folder=tempfile.TemporaryDirectory();self.addCleanup(folder.cleanup)
        script=Path(folder.name)/'adb';script.write_text('#!'+sys.executable+'\n'+code+'\n');script.chmod(0o700)
        return str(script)
    def test_nested_reads_hold_outer_process_until_final_exit(self):
        adb=self.fake("import sys\nprint('MONSTER_LOCKED',flush=True)\nsys.stdin.buffer.read()")
        outer=RemoteUiLease(adb,'device')
        with outer:
            process=outer.process
            with RemoteUiLease(adb,'device') as inner:
                self.assertIsNone(inner.process);self.assertIsNone(process.poll())
            self.assertIsNone(process.poll())
        self.assertIsNotNone(process.poll());self.assertIsNone(outer.process)
    def test_failed_lock_has_no_active_lease_and_cleans_process(self):
        adb=self.fake("print('BUSY',flush=True)")
        lease=RemoteUiLease(adb,'device')
        with self.assertRaisesRegex(RuntimeError,'busy'):lease.__enter__()
        self.assertIsNone(lease.process)
        # A second failed attempt must not be mistaken for nested ownership.
        with self.assertRaisesRegex(RuntimeError,'busy'):RemoteUiLease(adb,'device').__enter__()
    def test_process_disappears_releases_local_resources(self):
        adb=self.fake("print('MONSTER_LOCKED',flush=True)")
        with RemoteUiLease(adb,'device') as lease:process=lease.process
        self.assertIsNotNone(process.poll());self.assertTrue(process.stdout.closed)

if __name__=='__main__':unittest.main()
