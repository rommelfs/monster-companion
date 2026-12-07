"""Bounded client of the existing localhost ADB server, without per-call executables.

Uses the server's existing device authorization. Never starts a listener, manages
keys, auto-retries a shell action, or connects directly to an arbitrary host.
Protocol: AOSP SERVICES.TXT and shell_protocol.h (shell v2).
"""
import contextlib
import re
import shlex
import socket
import struct
import subprocess
import time


class AdbError(OSError):
    pass


def exact(stream, size, deadline):
    data=bytearray()
    while len(data)<size:
        left=deadline-time.monotonic()
        if left<=0:raise TimeoutError('adb_server_timeout')
        stream.settimeout(left)
        part=stream.recv(size-len(data))
        if not part:raise AdbError('adb_server_unexpected_eof')
        data.extend(part)
    return bytes(data)


def request(stream, service, deadline):
    raw=service.encode('utf-8')
    if len(raw)>65535 or b'\0' in raw:raise ValueError('adb_service_invalid')
    stream.settimeout(max(.001,deadline-time.monotonic()))
    stream.sendall(f'{len(raw):04x}'.encode()+raw)
    status=exact(stream,4,deadline)
    if status==b'FAIL':
        size=int(exact(stream,4,deadline),16)
        exact(stream,size,deadline)  # Server messages may contain private paths; do not log them.
        raise AdbError('adb_service_rejected')
    if status!=b'OKAY':raise AdbError('adb_server_protocol_error')


class AdbServer:
    def __init__(self,serial):
        if not re.fullmatch(r'[A-Za-z0-9._:\-]{1,200}',serial):raise ValueError('adb_serial_invalid')
        self.serial=serial

    def _connect(self,timeout):
        return socket.create_connection(('127.0.0.1',5037),timeout=timeout)

    def start_once(self,adb):
        try:
            with self._connect(2):return
        except ConnectionRefusedError:
            subprocess.run([adb,'start-server'],check=True,capture_output=True,timeout=10)
        # No fallback to launching adb per request if the server is unavailable.

    def host(self,service,timeout=4):
        deadline=time.monotonic()+timeout
        with self._connect(timeout) as stream:
            request(stream,service,deadline)
            size=int(exact(stream,4,deadline),16)
            return exact(stream,size,deadline)

    def state(self):return self.host('host-serial:'+self.serial+':get-state').strip()
    def reconnect(self):
        if not re.fullmatch(r'(?:[0-9]{1,3}\.){3}[0-9]{1,3}:[0-9]{1,5}',self.serial):raise AdbError('adb_network_serial_required')
        return self.host('host:connect:'+self.serial,timeout=6)

    def open(self,service,timeout=10):
        deadline=time.monotonic()+timeout;stream=self._connect(timeout)
        try:
            request(stream,'host:transport:'+self.serial,deadline)
            request(stream,service,deadline)
            return stream
        except BaseException:
            stream.close();raise

    def shell(self,args,*,timeout=15,data=None,limit=4000000):
        command=shlex.join(args) if not isinstance(args,str) else args
        if data is not None and len(data)>4000000:raise ValueError('adb_input_too_large')
        deadline=time.monotonic()+timeout
        with self.open('shell,v2,raw:'+command,timeout) as stream:
            if data is not None:
                for offset in range(0,len(data),65536):
                    block=data[offset:offset+65536]
                    left=deadline-time.monotonic()
                    if left<=0:raise TimeoutError('adb_server_timeout')
                    stream.settimeout(left);stream.sendall(struct.pack('<BI',0,len(block))+block)
            stream.sendall(struct.pack('<BI',4,0))  # Close stdin, not the output channel.
            out=bytearray();err=bytearray()
            while True:
                kind,size=struct.unpack('<BI',exact(stream,5,deadline))
                if size>limit or len(out)+len(err)+size>limit:raise AdbError('adb_output_too_large')
                payload=exact(stream,size,deadline)
                if kind==1:out.extend(payload)
                elif kind==2:err.extend(payload)
                elif kind==3:
                    if size!=1:raise AdbError('adb_exit_frame_invalid')
                    return subprocess.CompletedProcess(args,payload[0],bytes(out),bytes(err))
                else:raise AdbError('adb_shell_frame_invalid')

    def send_file(self,path,data,timeout=20):
        if not re.fullmatch(r'/sdcard/Android/data/de\.monstercompanion\.app/files/[a-z-]+\.json\.incoming',path):raise ValueError('adb_status_path_invalid')
        if len(data)>4000000:raise ValueError('adb_input_too_large')
        deadline=time.monotonic()+timeout
        with self.open('sync:',timeout) as stream:
            # Same ADB sync service as adb push. Shell-created 0600 files cannot
            # be read by the app on this device's external-storage mount.
            destination=(path+','+str(0o100644)).encode()
            stream.sendall(b'SEND'+struct.pack('<I',len(destination))+destination)
            for offset in range(0,len(data),65536):
                left=deadline-time.monotonic()
                if left<=0:raise TimeoutError('adb_server_timeout')
                stream.settimeout(left);block=data[offset:offset+65536]
                stream.sendall(b'DATA'+struct.pack('<I',len(block))+block)
            stream.sendall(b'DONE'+struct.pack('<I',int(time.time())))
            status,size=struct.unpack('<4sI',exact(stream,8,deadline))
            if status==b'FAIL':
                if size<=65535:exact(stream,size,deadline)
                raise AdbError('adb_sync_write_failed')
            if status!=b'OKAY':raise AdbError('adb_sync_protocol_error')

    @contextlib.contextmanager
    def lease(self):
        # Same kernel lock as the local overlay; no UI or motor input.
        command='exec 9>/data/local/tmp/monster-companion-native-ui.lock; flock -n 9 9>&9 || exit 73; echo MONSTER_LOCKED; read -r monster_release'
        with self.open('shell:'+command,timeout=3) as stream:
            if exact(stream,14,time.monotonic()+3)!=b'MONSTER_LOCKED':raise AdbError('native_ui_busy_or_device_lock_unavailable')
            try:yield
            finally:
                try:
                    stream.sendall(b'MONSTER_RELEASE\n');stream.settimeout(2)
                    while stream.recv(128):pass
                except OSError:pass  # Closing transport also releases the kernel-held lock.
