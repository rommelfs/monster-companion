#!/usr/bin/env python3
"""Compile/run the pure Java transaction simulation. No Android/device access."""
from pathlib import Path
import os,subprocess
root=Path(__file__).resolve().parents[1]
cache=root/'.build-cache/native-render'
cp=(cache/'classpath.txt').read_text()
out=root/'.build-cache/manufacturer-weight-tests'
out.mkdir(exist_ok=True)
jdk=Path('/opt/homebrew/opt/openjdk@21/bin')
sources=[root/'app/src/main/java/de/monstercompanion/app'/n for n in (
    'CommandParser.java', 'WeightControlSafety.java', 'ManufacturerWeightTransaction.java')]
subprocess.run([str(jdk/'javac'),'--release','8','-encoding','UTF-8','-cp',cp,'-d',str(out),*map(str,sources),str(root/'tests/ManufacturerWeightTransactionTest.java')],check=True,cwd=root)
subprocess.run([str(jdk/'java'),'-cp',str(out)+os.pathsep+cp,'org.junit.runner.JUnitCore','de.monstercompanion.app.ManufacturerWeightTransactionTest'],check=True,cwd=root)
