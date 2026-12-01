#!/usr/bin/env python3
"""Build a standalone read-only UI probe. Never performs a UI action.

Run scripts/build.py first. Install the probe APK and invoke:
adb shell am instrument -w de.monstercompanion.uiprobe/.WeightUiProbe
Uninstall de.monstercompanion.uiprobe when finished.
"""
from pathlib import Path
import sys
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build as app

out = app.CACHE / 'ui-probe'
out.mkdir(parents=True, exist_ok=True)
manifest = out / 'AndroidManifest.xml'
manifest.write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="de.monstercompanion.uiprobe">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33" />
    <application android:label="Monster Companion UI Probe" />
    <instrumentation android:name=".WeightUiProbe"
        android:targetPackage="de.monstercompanion.uiprobe" />
</manifest>''')
classes = out / 'classes'
classes.mkdir(exist_ok=True)
android = app.CACHE / 'android.jar'
source = app.ROOT / 'app/src/main/java/de/monstercompanion/app'
app.run(app.JAVA / 'bin/javac', '-encoding', 'UTF-8', '-classpath', android,
        '-d', classes, app.ROOT / 'tests/WeightUiProbe.java',
        source / 'CommandParser.java', source / 'TrainingControls.java')
app.run(app.JAVA / 'bin/jar', 'cf', out / 'probe.jar', '-C', classes, '.')
app.run(app.JAVA11 / 'bin/java', '-cp', app.CACHE / 'r8.jar',
        'com.android.tools.r8.D8', '--min-api', '26', '--lib', android,
        '--output', out, out / 'probe.jar')
app.run(app.BT / 'aapt', 'package', '-f', '-M', manifest, '-I', android,
        '-F', out / 'unsigned.apk')
with zipfile.ZipFile(out / 'unsigned.apk', 'a', compression=zipfile.ZIP_DEFLATED) as z:
    z.write(out / 'classes.dex', 'classes.dex')
app.run(app.BT / 'zipalign', '-f', '4', out / 'unsigned.apk', out / 'aligned.apk')
apk = app.OUT / 'monster-companion-ui-probe.apk'
app.run(app.BT / 'apksigner', 'sign', '--ks', app.CACHE / 'debug.keystore',
        '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
        '--out', apk, out / 'aligned.apk')
app.run(app.BT / 'apksigner', 'verify', apk)
print('Built standalone read-only probe:', apk)
