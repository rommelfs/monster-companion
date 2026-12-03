"""Serialize own native UI operations; never a lock on the motor or a safety stop."""
import threading
import os
import selectors
import subprocess
import time
NATIVE_UI_LOCK=threading.Lock()
_LOCAL=threading.local()

class RemoteUiLease:
    """Kernel-held device lock shared with the overlay; EOF/crash releases it.

    Reentrant on this host thread so Spotify's profile reads use the same lease.
    No UI input and no long wait behind an on-device command.
    """
    def __init__(self,adb,serial):self.key=(adb,serial);self.process=None
    def __enter__(self):
        leases=getattr(_LOCAL,'leases',None)
        if leases is None:leases={};_LOCAL.leases=leases
        if self.key in leases:leases[self.key]+=1;return self
        command="exec 9>/data/local/tmp/monster-companion-native-ui.lock; flock -n 9 9>&9 || exit 73; echo MONSTER_LOCKED; read -r monster_release"
        self.process=subprocess.Popen([self.key[0],'-s',self.key[1],'shell',command],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL)
        try:
            data=b'';deadline=time.monotonic()+3
            with selectors.DefaultSelector() as selector:
                selector.register(self.process.stdout,selectors.EVENT_READ)
                while time.monotonic()<deadline and b'MONSTER_LOCKED' not in data:
                    if not selector.select(max(0,deadline-time.monotonic())):break
                    part=os.read(self.process.stdout.fileno(),128)
                    if not part:break
                    data+=part
                    if len(data)>512:break
            if not data.startswith(b'MONSTER_LOCKED'):raise RuntimeError('native_ui_busy_or_device_lock_unavailable')
            leases[self.key]=1;return self
        except Exception:self._close();raise
    def _close(self):
        if self.process is None:return
        try:
            self.process.stdin.write(b'MONSTER_RELEASE\n');self.process.stdin.flush()
        except BrokenPipeError:pass
        try:self.process.stdin.close()
        except BrokenPipeError:pass
        try:self.process.wait(timeout=2)
        except subprocess.TimeoutExpired:
            self.process.terminate()
            try:self.process.wait(timeout=2)
            except subprocess.TimeoutExpired:self.process.kill();self.process.wait(timeout=2)
        self.process.stdout.close();self.process=None
    def __exit__(self,*args):
        leases=_LOCAL.leases;leases[self.key]-=1
        if not leases[self.key]:del leases[self.key];self._close()
