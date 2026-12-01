#!/usr/bin/env python3
"""Build a separate on-device test APK; run scripts/build.py first.

Install both APKs, then use:
adb shell am instrument -w de.monstercompanion.tests/.RotationInstrumentation
The permitted case rotates twice and checks the original settings are restored.
The denied case verifies no changes occur. Never add this runner to the app APK.
"""
from pathlib import Path
import os
import zipfile
import build as app

out = app.CACHE / 'rotation-test'
out.mkdir(exist_ok=True)
manifest = out / 'AndroidManifest.xml'
manifest.write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="de.monstercompanion.tests">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33"/>
<application android:label="Monster Companion Rotation Test"/>
<instrumentation android:name=".RotationInstrumentation" android:targetPackage="de.monstercompanion.app"/>
</manifest>''')
classes = out / 'classes'
classes.mkdir(exist_ok=True)
android = app.CACHE / 'android.jar'
app.run(app.JAVA / 'bin/javac', '-encoding', 'UTF-8', '-classpath', str(android) + os.pathsep + str(app.CACHE / 'classes'), '-d', classes, app.ROOT / 'tests/RotationInstrumentation.java')
app.run(app.JAVA / 'bin/jar', 'cf', out / 'test.jar', '-C', classes, '.')
app.run(app.JAVA11 / 'bin/java', '-cp', app.CACHE / 'r8.jar', 'com.android.tools.r8.D8', '--min-api', '26', '--lib', android, '--output', out, out / 'test.jar')
app.run(app.BT / 'aapt', 'package', '-f', '-M', manifest, '-I', android, '-F', out / 'unsigned.apk')
with zipfile.ZipFile(out / 'unsigned.apk', 'a', compression=zipfile.ZIP_DEFLATED) as z:
    z.write(out / 'classes.dex', 'classes.dex')
app.run(app.BT / 'zipalign', '-f', '4', out / 'unsigned.apk', out / 'aligned.apk')
apk = app.OUT / 'monster-companion-rotation-test.apk'
app.run(app.BT / 'apksigner', 'sign', '--ks', app.CACHE / 'debug.keystore', '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', apk, out / 'aligned.apk')
print('Built:', apk)
