#!/usr/bin/env python3
"""Build the API-33 prototype using an existing Android SDK and Java 8.

Downloads are cached in .build-cache and checked against pinned SHA-256 hashes.
No installed SDK or global Java configuration is modified.
"""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import urllib.request
import zipfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / '.build-cache'
OUT = ROOT / 'dist'
SDK = Path(os.environ.get('ANDROID_SDK_ROOT', str(Path.home() / 'Library/Android/sdk')))
JAVA = Path(os.environ.get('JAVA8_HOME', '/Library/Java/JavaVirtualMachines/jdk1.8.0_141.jdk/Contents/Home'))
JAVA11 = Path(os.environ.get('JAVA11_HOME', '/Library/Java/JavaVirtualMachines/jdk-11.0.2.jdk/Contents/Home'))
BT = SDK / 'build-tools' / os.environ.get('ANDROID_BUILD_TOOLS', '27.0.3')
DEPS = {
    'r8.jar': ('https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.3.37/r8-8.3.37.jar', '59753e70a74f918389cc87f1b7d66b5c0862932559167425708ded159e3de439'),
    'platform33.zip': ('https://dl.google.com/android/repository/platform-33-ext3_r03.zip', 'b32b10f787867987f03ae8e101d217e053a9065b7136379fb353b388379aed1d'),
    'vosk.aar': ('https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/0.3.47/vosk-android-0.3.47.aar', 'e3b82bb877753569f5e5f007807e4bc6165c34ba04e772d1df93552af0d27ffa'),
    'jna.aar': ('https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.13.0/jna-5.13.0.aar', '3a03daf5a7212201c3a9b44f734dfc9babb3addcb5cbfa639f9f535e887925c0'),
    'model-de.zip': ('https://alphacephei.com/vosk/models/vosk-model-small-de-0.15.zip', 'b7e53c90b1f0a38456f4cd62b366ecd58803cd97cd42b06438e2c131713d5e43'),
}

def run(*args):
    subprocess.run([str(x) for x in args], cwd=ROOT, env={**os.environ, 'JAVA_HOME': str(JAVA)}, check=True)

def main():
    CACHE.mkdir(exist_ok=True)
    OUT.mkdir(exist_ok=True)
    for tool in ('javac', 'jar', 'keytool'):
        if not (JAVA / 'bin' / tool).is_file():
            raise SystemExit('Set JAVA8_HOME to a Java 8 JDK.')
    for name, (url, digest) in DEPS.items():
        dest = CACHE / name
        if not dest.exists():
            print('Downloading', name, flush=True)
            temporary = dest.with_suffix('.download')
            urllib.request.urlretrieve(url, temporary)
            temporary.replace(dest)
        if hashlib.sha256(dest.read_bytes()).hexdigest() != digest:
            raise SystemExit('Checksum mismatch: ' + name)
    with zipfile.ZipFile(CACHE / 'platform33.zip') as z:
        android = CACHE / 'android.jar'
        android.write_bytes(z.read(next(n for n in z.namelist() if n.endswith('/android.jar'))))
    for name in ('jna', 'vosk'):
        with zipfile.ZipFile(CACHE / (name + '.aar')) as z:
            z.extractall(CACHE / name)
    assets = CACHE / 'assets'
    assets.mkdir(exist_ok=True)
    shutil.copytree(ROOT / 'app/src/main/assets', assets, dirs_exist_ok=True)
    shutil.copyfile(CACHE / 'model-de.zip', assets / 'model-de.zip')
    classes = CACHE / 'classes'
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    jars = [CACHE / 'vosk/classes.jar', CACHE / 'jna/classes.jar']
    sources = sorted((ROOT / 'app/src/main/java').rglob('*.java'))
    run(JAVA / 'bin/javac', '-encoding', 'UTF-8', '-source', '1.8', '-target', '1.8', '-bootclasspath', str(JAVA / 'jre/lib/rt.jar') + os.pathsep + str(android), '-classpath', os.pathsep.join(map(str, jars)), '-d', classes, *sources)
    run(JAVA / 'bin/jar', 'cf', CACHE / 'app.jar', '-C', classes, '.')
    tests = CACHE / 'tests'
    tests.mkdir(exist_ok=True)
    test_cp = os.pathsep.join(map(str, [classes, android]))
    run(JAVA / 'bin/javac', '-encoding', 'UTF-8', '-classpath', test_cp, '-d', tests, ROOT / 'tests/CommandTest.java', ROOT / 'tests/TrainingControlsTest.java', ROOT / 'tests/WorkoutOptionsTest.java', ROOT / 'tests/ImportPreviewTextTest.java')
    run(JAVA / 'bin/java', '-classpath', str(tests) + os.pathsep + test_cp, 'CommandTest')
    run(JAVA / 'bin/java', '-classpath', str(tests) + os.pathsep + test_cp, 'de.monstercompanion.app.TrainingControlsTest')
    run(JAVA / 'bin/java', '-classpath', str(tests) + os.pathsep + test_cp, 'de.monstercompanion.app.WorkoutOptionsTest')
    run(JAVA / 'bin/java', '-classpath', str(tests) + os.pathsep + test_cp, 'de.monstercompanion.app.ImportPreviewTextTest')
    dex = CACHE / 'dex'
    dex.mkdir(exist_ok=True)
    run(JAVA11 / 'bin/java', '-cp', CACHE / 'r8.jar', 'com.android.tools.r8.D8', '--min-api', '26', '--lib', android, '--output', dex, CACHE / 'app.jar', *jars)
    run(sys.executable, ROOT/'scripts/build-native-agent-probe.py', '--ndk',
        os.environ.get('ANDROID_NDK_ROOT', str(SDK/'ndk-bundle')), '--probe', 'weight')
    unsigned = CACHE / 'unsigned.apk'
    if unsigned.exists():
        unsigned.unlink()
    run(BT / 'aapt', 'package', '-f', '-M', ROOT / 'app/src/main/AndroidManifest.xml', '-I', android, '-S', ROOT / 'app/src/main/res', '-A', assets, '-F', unsigned)
    with zipfile.ZipFile(unsigned, 'a', compression=zipfile.ZIP_DEFLATED) as z:
        z.write(dex / 'classes.dex', 'classes.dex')
        z.write(OUT/'monster-companion-semantic-weight.so', 'lib/arm64-v8a/libmonster_weight_bridge.so')
        for name in ('vosk', 'jna'):
            for so in (CACHE / name / 'jni/arm64-v8a').glob('*.so'):
                z.write(so, 'lib/arm64-v8a/' + so.name)
    aligned = CACHE / 'aligned.apk'
    run(BT / 'zipalign', '-f', '4', unsigned, aligned)
    keystore = CACHE / 'debug.keystore'
    if not keystore.exists():
        run(JAVA / 'bin/keytool', '-genkeypair', '-keystore', keystore, '-storepass', 'android', '-alias', 'androiddebugkey', '-keypass', 'android', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=Monster Companion Development')
    version = ET.parse(ROOT / 'app/src/main/AndroidManifest.xml').getroot().get('{http://schemas.android.com/apk/res/android}versionName')
    apk = OUT / ('monster-companion-' + version + '.apk')
    run(BT / 'apksigner', 'sign', '--ks', keystore, '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', apk, aligned)
    run(BT / 'apksigner', 'verify', apk)
    print('Built:', apk)
    # Ship the paired runtime companion alongside every APK build.
    run(sys.executable,ROOT/'scripts/build-weight-drag.py')

if __name__ == '__main__':
    main()
