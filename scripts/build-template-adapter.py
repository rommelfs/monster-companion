#!/usr/bin/env python3
"""Build the independent, ADB-invoked template UI adapter using cached SDK dependencies."""
from pathlib import Path
import zipfile
import build as app

out = app.CACHE / 'template-adapter'
out.mkdir(parents=True, exist_ok=True)
manifest = out / 'AndroidManifest.xml'
manifest.write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="de.monstercompanion.templateadapter">
  <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33" />
  <application android:label="Monster Companion Template Adapter" android:allowBackup="false" />
  <instrumentation android:name=".TemplateAdapter" android:targetPackage="de.monstercompanion.templateadapter" />
</manifest>''')
classes = out / 'classes'
classes.mkdir(exist_ok=True)
android = app.CACHE / 'android.jar'
app.run(app.JAVA / 'bin/javac', '-encoding', 'UTF-8', '-classpath', android, '-d', classes,
        app.ROOT / 'tools/template-adapter/TemplateAdapter.java')
app.run(app.JAVA / 'bin/jar', 'cf', out / 'adapter.jar', '-C', classes, '.')
app.run(app.JAVA11 / 'bin/java', '-cp', app.CACHE / 'r8.jar', 'com.android.tools.r8.D8',
        '--min-api', '26', '--lib', android, '--output', out, out / 'adapter.jar')
app.run(app.BT / 'aapt', 'package', '-f', '-M', manifest, '-I', android, '-F', out / 'unsigned.apk')
with zipfile.ZipFile(out / 'unsigned.apk', 'a', compression=zipfile.ZIP_DEFLATED) as z:
    z.write(out / 'classes.dex', 'classes.dex')
app.run(app.BT / 'zipalign', '-f', '4', out / 'unsigned.apk', out / 'aligned.apk')
apk = app.OUT / 'monster-companion-template-adapter.apk'
app.run(app.BT / 'apksigner', 'sign', '--ks', app.CACHE / 'debug.keystore',
        '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', apk, out / 'aligned.apk')
app.run(app.BT / 'apksigner', 'verify', apk)
print('Built:', apk)
