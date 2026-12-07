#!/usr/bin/env python3
"""Package the publisher's ARM64 CPython and the existing planning code."""
from pathlib import Path, PurePosixPath
import shutil
import subprocess
import tarfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / '.build-cache'
RUNTIME = CACHE / 'device-planner'
VERSION = '3.14.10'
ARCHIVE = f'python-{VERSION}-aarch64-android.tar.gz'
TZDATA = 'tzdata-2026.2.whl'
MODULES = (
    'device_planning', 'chatgpt_planner', 'chatgpt_auth', 'family_planner',
    'speediance_api', 'training_context', 'history_weights', 'adult_imports',
    'native_import', 'calendar_delivery', 'speediance_import', 'template_transfer',
)

def build(ndk, assets):
    stage = RUNTIME / 'build'
    shutil.rmtree(stage, ignore_errors=True)
    stage.mkdir(parents=True)
    native = RUNTIME / 'native'
    native.mkdir(exist_ok=True)
    libraries = {'libpython3.14.so','libssl_python.so','libcrypto_python.so','libsqlite3_python.so'}
    with tarfile.open(CACHE / ARCHIVE) as archive, zipfile.ZipFile(assets / 'device-planner.zip', 'w', zipfile.ZIP_DEFLATED) as payload:
        for member in archive:
            parts = PurePosixPath(member.name).parts
            if not member.isfile() or not parts or parts[0]!='prefix' or '..' in parts:
                continue
            relative = PurePosixPath(*parts[1:])
            if relative.parts[0]=='include' or (relative.parent.as_posix()=='lib' and relative.name in libraries):
                target = stage / relative
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(archive.extractfile(member).read())
            elif relative.parts[:2]==('lib','python3.14') and not set(relative.parts)&{'__pycache__','test','tests','ensurepip','idlelib','tkinter','turtledemo'} and relative.suffix!='.pyc':
                payload.writestr(str(relative),archive.extractfile(member).read())
        with zipfile.ZipFile(CACHE / TZDATA) as tz:
            for name in tz.namelist():
                if name.startswith('tzdata/') and not name.endswith('/'):
                    payload.writestr('planner/'+name,tz.read(name))
                if '/licenses/' in name and not name.endswith('/'):
                    payload.writestr('licenses/'+PurePosixPath(name).name,tz.read(name))
        for module in MODULES:
            payload.write(ROOT / 'scripts' / (module+'.py'), 'planner/'+module+'.py')

    for name in libraries:
        shutil.copyfile(stage / 'lib' / name, native / name)
    candidates = sorted(ndk.glob('toolchains/llvm/prebuilt/*/bin/aarch64-linux-android26-clang'))
    flags = []
    if not candidates:
        candidates = sorted(ndk.glob('toolchains/aarch64-linux-android-4.9/prebuilt/*/bin/aarch64-linux-android-gcc'))
        sysroot = ndk / 'platforms/android-24/arch-arm64'
        flags = ['--sysroot='+str(sysroot)]
    if len(candidates)!=1:
        raise RuntimeError('No supported ARM64 Android compiler')
    subprocess.run([str(candidates[0]),*flags,'-std=gnu11','-shared','-fPIC','-O2','-Wall','-Wextra','-Werror',
        '-I'+str(stage/'include/python3.14'),str(ROOT/'app/src/main/native/device_planner.c'),
        '-L'+str(stage/'lib'),'-lpython3.14','-Wl,--allow-shlib-undefined','-Wl,-z,relro,-z,now',
        '-Wl,-soname,libmonster_planner.so','-o',str(native/'libmonster_planner.so')],check=True)
    return native
