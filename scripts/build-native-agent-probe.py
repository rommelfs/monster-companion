#!/usr/bin/env python3
"""Build opt-in probes or the bundled guarded weight bridge; no device access."""
import argparse
from pathlib import Path
import subprocess
import importlib.util

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ndk', type=Path, required=True)
    parser.add_argument('--probe', choices=['basic', 'dart', 'weight', 'passive-rx', 'controller-version', 'serial-inventory', 'course-weight-read'], default='basic')
    args = parser.parse_args()
    ndk = args.ndk.resolve()
    candidates = sorted(ndk.glob('toolchains/llvm/prebuilt/*/bin/aarch64-linux-android26-clang'))
    flags = ['-I'+str(ROOT/'app/src/main/native')]
    if not candidates:
        candidates = sorted(ndk.glob('toolchains/aarch64-linux-android-4.9/prebuilt/*/bin/aarch64-linux-android-gcc'))
        sysroot = ndk / 'platforms/android-24/arch-arm64'
        if not sysroot.is_dir():
            parser.error('No supported ARM64 Android compiler/sysroot found')
        flags += ['--sysroot=' + str(sysroot)]
    if len(candidates) != 1:
        parser.error('Expected exactly one supported ARM64 Android compiler')
    if args.probe == 'course-weight-read':
        output = ROOT / '.build-cache/libmonster_course_weight_read.so'
        output.parent.mkdir(exist_ok=True)
        # Android extracts executables from the signed APK's native-library directory.
        subprocess.run([str(candidates[0]), *flags, '-D_GNU_SOURCE', '-std=c99', '-O2',
                        '-Wall', '-Wextra', '-Werror', '-fPIE', '-pie', '-Wl,-z,relro,-z,now',
                        str(ROOT / 'app/src/main/native/course_weight_read.c'), '-o', str(output)],
                       check=True)
        print('Built native artifact:', output)
        return
    source = {'basic':'agent_probe.c','dart':'agent_dart_probe.c','weight':'agent_semantic_weight.c',
              'passive-rx':'agent_passive_rx.c','controller-version':'agent_controller_version.c',
              'serial-inventory':'agent_serial_inventory.c'}[args.probe]
    if args.probe == 'weight':
        spec=importlib.util.spec_from_file_location('app_build',ROOT/'scripts/build.py')
        app=importlib.util.module_from_spec(spec);spec.loader.exec_module(app)
        work=ROOT/'.build-cache/native-weight-bridge';classes=work/'classes';classes.mkdir(parents=True,exist_ok=True)
        unit=work/'tests';unit.mkdir(exist_ok=True)
        app.run(app.JAVA/'bin/javac','-encoding','UTF-8','-d',unit,
                ROOT/'app/src/main/native/NativeWeightChecks.java',ROOT/'app/src/main/native/NativeWeightGeometry.java',ROOT/'tests/native/NativeWeightGeometryTest.java',ROOT/'app/src/main/native/NativeWeightProfiles.java',ROOT/'tests/native/NativeWeightProfilesTest.java')
        app.run(app.JAVA/'bin/java','-cp',unit,'de.monstercompanion.nativebridge.NativeWeightGeometryTest')
        app.run(app.JAVA/'bin/java','-cp',unit,'de.monstercompanion.nativebridge.NativeWeightProfilesTest')
        app.run(app.JAVA/'bin/javac','-encoding','UTF-8','-classpath',app.CACHE/'android.jar',
                '-d',classes,ROOT/'app/src/main/native/NativeWeightChecks.java',ROOT/'app/src/main/native/NativeWeightGeometry.java',ROOT/'app/src/main/native/NativeWeightProfiles.java',ROOT/'app/src/main/native/NativeWeightBridge.java')
        app.run(app.JAVA/'bin/jar','cf',work/'bridge.jar','-C',classes,'.')
        app.run(app.JAVA11/'bin/java','-cp',app.CACHE/'r8.jar','com.android.tools.r8.D8',
                '--min-api','26','--lib',app.CACHE/'android.jar','--output',work,work/'bridge.jar')
        data=(work/'classes.dex').read_bytes()
        (work/'native_weight_dex.inc').write_text('static unsigned char native_weight_dex[] = {\n'+
            ',\n'.join(','.join(str(x) for x in data[n:n+32]) for n in range(0,len(data),32))+'\n};\n')
        flags+=['-I'+str(work)]
    output = ROOT / ('dist/monster-companion-native-probe.so' if args.probe == 'basic'
                     else 'dist/monster-companion-dart-probe.so' if args.probe == 'dart'
                     else 'dist/monster-companion-passive-rx.so' if args.probe == 'passive-rx'
                     else 'dist/monster-companion-controller-version.so' if args.probe == 'controller-version'
                     else 'dist/monster-companion-serial-inventory.so' if args.probe == 'serial-inventory'
                     else 'dist/monster-companion-semantic-weight.so')
    output.parent.mkdir(exist_ok=True)
    subprocess.run([str(candidates[0]), *flags, '-std=gnu11', '-shared', '-fPIC', '-O2',
                    '-Wall', '-Wextra', '-Werror', '-Wl,-z,relro,-z,now',
                    '-Wl,-soname,' + output.name,
                    str(ROOT / ('app/src/main/native' if args.probe == 'weight' else 'tests/native') / source), '-o', str(output),
                    '-llog', '-ldl'], check=True)
    print('Built native artifact:', output)


if __name__ == '__main__':
    main()
