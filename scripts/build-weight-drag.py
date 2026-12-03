#!/usr/bin/env python3
"""Compile own shell drag runner; does not connect to a device."""
import importlib.util
import zipfile
from pathlib import Path
spec=importlib.util.spec_from_file_location('app_build',Path(__file__).with_name('build.py'))
app=importlib.util.module_from_spec(spec);spec.loader.exec_module(app)
out=app.CACHE/'weight-drag';out.mkdir(exist_ok=True)
app.run(app.JAVA/'bin/javac','-encoding','UTF-8','-classpath',app.CACHE/'android.jar','-d',out,app.ROOT/'app/src/main/java/de/monstercompanion/shell/ShellWeightDrag.java')
app.run(app.JAVA/'bin/jar','cf',out/'classes.jar','-C',out,'de')
app.run(app.JAVA11/'bin/java','-cp',app.CACHE/'r8.jar','com.android.tools.r8.D8','--min-api','26','--lib',app.CACHE/'android.jar','--output',out,out/'classes.jar')
jar=app.OUT/'monster-companion-weight-drag.jar'
with zipfile.ZipFile(jar,'w',compression=zipfile.ZIP_DEFLATED) as z:z.write(out/'classes.dex','classes.dex')
print('Built own shell runner:',jar)
