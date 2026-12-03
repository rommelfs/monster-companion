#!/usr/bin/env python3
"""Build standalone opt-in 18→17 kg semantic-action diagnostic; never starts load.

No device action is performed by this builder. Runtime requires explicit
confirmed_probe=18-to-17-load-off, fresh visible 18 kg and uniquely OFF load.
"""
import importlib.util
import zipfile
from pathlib import Path
spec=importlib.util.spec_from_file_location('app_build',Path(__file__).with_name('build.py'))
app=importlib.util.module_from_spec(spec);spec.loader.exec_module(app)
out=app.CACHE/'weight-step-probe';out.mkdir(exist_ok=True)
manifest=out/'AndroidManifest.xml'
manifest.write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="de.monstercompanion.weightprobe">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33" />
<application android:label="Monster Companion Weight Step Probe" />
<instrumentation android:name="de.monstercompanion.app.WeightStepProbe" android:targetPackage="de.monstercompanion.weightprobe" />
</manifest>''')
classes=out/'classes';classes.mkdir(exist_ok=True);android=app.CACHE/'android.jar'
source=app.ROOT/'app/src/main/java/de/monstercompanion/app'
app.run(app.JAVA/'bin/javac','-encoding','UTF-8','-classpath',android,'-d',classes,app.ROOT/'tests/WeightStepProbe.java',source/'CommandParser.java',source/'TrainingControls.java',source/'WeightWheelGeometry.java')
app.run(app.JAVA/'bin/jar','cf',out/'probe.jar','-C',classes,'.')
app.run(app.JAVA11/'bin/java','-cp',app.CACHE/'r8.jar','com.android.tools.r8.D8','--min-api','26','--lib',android,'--output',out,out/'probe.jar')
app.run(app.BT/'aapt','package','-f','-M',manifest,'-I',android,'-F',out/'unsigned.apk')
with zipfile.ZipFile(out/'unsigned.apk','a',compression=zipfile.ZIP_DEFLATED) as z:z.write(out/'classes.dex','classes.dex')
app.run(app.BT/'zipalign','-f','4',out/'unsigned.apk',out/'aligned.apk')
apk=app.OUT/'monster-companion-weight-step-probe.apk'
app.run(app.BT/'apksigner','sign','--ks',app.CACHE/'debug.keystore','--ks-pass','pass:android','--key-pass','pass:android','--out',apk,out/'aligned.apk')
app.run(app.BT/'apksigner','verify',apk)
print('Built standalone single-step probe:',apk)
