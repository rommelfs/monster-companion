#!/usr/bin/env python3
"""Build the one-shot read-only agent probe. Never connects to a device."""
import argparse
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ndk', type=Path, required=True)
    args = parser.parse_args()
    ndk = args.ndk.resolve()
    candidates = sorted(ndk.glob('toolchains/llvm/prebuilt/*/bin/aarch64-linux-android26-clang'))
    flags = []
    if not candidates:
        candidates = sorted(ndk.glob('toolchains/aarch64-linux-android-4.9/prebuilt/*/bin/aarch64-linux-android-gcc'))
        sysroot = ndk / 'platforms/android-24/arch-arm64'
        if not sysroot.is_dir():
            parser.error('No supported ARM64 Android compiler/sysroot found')
        flags = ['--sysroot=' + str(sysroot)]
    if len(candidates) != 1:
        parser.error('Expected exactly one supported ARM64 Android compiler')
    output = ROOT / 'dist/monster-companion-native-probe.so'
    output.parent.mkdir(exist_ok=True)
    subprocess.run([str(candidates[0]), *flags, '-shared', '-fPIC', '-O2',
                    '-Wall', '-Wextra', '-Werror', '-Wl,-z,relro,-z,now',
                    '-Wl,-soname,monster-native-probe.so',
                    str(ROOT / 'tests/native/agent_probe.c'), '-o', str(output),
                    '-llog', '-ldl'], check=True)
    print('Built diagnostic-only agent (not part of overlay APK):', output)


if __name__ == '__main__':
    main()
