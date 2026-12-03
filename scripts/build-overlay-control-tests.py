#!/usr/bin/env python3
"""Build opt-in decoded-voice integration tests; no device action."""
import importlib.util
import os
import zipfile
from pathlib import Path
spec=importlib.util.spec_from_file_location('app_build',Path(__file__).with_name('build.py'));app=importlib.util.module_from_spec(spec);spec.loader.exec_module(app)
out=app.CACHE/'overlay-control-tests';out.mkdir(exist_ok=True)
manifest=out/'AndroidManifest.xml';manifest.write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="de.monstercompanion.controltests">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33"/>
<application android:label="Companion Non-load Overlay Integration Tests"/>
<instrumentation android:name="de.monstercompanion.app.OverlayControlInstrumentation" android:targetPackage="de.monstercompanion.app"/>
</manifest>''')
classes=out/'classes';classes.mkdir(exist_ok=True);android=app.CACHE/'android.jar'
app.run(app.JAVA/'bin/javac','-encoding','UTF-8','-classpath',str(android)+os.pathsep+str(app.CACHE/'classes'),'-d',classes,app.ROOT/'tests/OverlayControlInstrumentation.java')
app.run(app.JAVA/'bin/jar','cf',out/'test.jar','-C',classes,'.')
app.run(app.JAVA11/'bin/java','-cp',app.CACHE/'r8.jar','com.android.tools.r8.D8','--min-api','26','--lib',android,'--output',out,out/'test.jar')
app.run(app.BT/'aapt','package','-f','-M',manifest,'-I',android,'-F',out/'unsigned.apk')
with zipfile.ZipFile(out/'unsigned.apk','a',compression=zipfile.ZIP_DEFLATED) as z:z.write(out/'classes.dex','classes.dex')
app.run(app.BT/'zipalign','-f','4',out/'unsigned.apk',out/'aligned.apk')
apk=app.OUT/'monster-companion-overlay-control-tests.apk'
app.run(app.BT/'apksigner','sign','--ks',app.CACHE/'debug.keystore','--ks-pass','pass:android','--key-pass','pass:android','--out',apk,out/'aligned.apk')
app.run(app.BT/'apksigner','verify',apk)
print('Built non-load overlay tests:',apk)
