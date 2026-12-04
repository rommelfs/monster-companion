#!/usr/bin/env python3
"""Run the actual Java weight bridge against own test doubles; no hardware."""
from pathlib import Path
import os,subprocess
root=Path(__file__).resolve().parents[1];cache=root/'.build-cache/native-render'
cp=(cache/'classpath.txt').read_text();jdk=Path('/opt/homebrew/opt/openjdk@21/bin')
# Override cached UI-render classes with the freshly built production APK classes.
cp=str(root/'.build-cache/classes')+os.pathsep+cp
output=root/'.build-cache/native-bridge-tests';output.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','17','-encoding','UTF-8','-cp',cp,'-d',str(output),*[str(p) for p in (root/'tests/native-fixtures').rglob('*.java')],*[str(root/'app/src/main/native'/n) for n in ('NativeWeightBridge.java','NativeWeightGeometry.java','NativeWeightChecks.java','NativeWeightProfiles.java')],str(root/'tests/NativeWeightBridgeLocalTest.java')],check=True)
opens=['java.base/java.lang','java.base/java.util','java.base/java.io','java.base/java.net','java.base/java.security','java.base/java.text','java.base/jdk.internal.access','java.desktop/java.awt.font','jdk.compiler/com.sun.tools.javac.api']
args=['--enable-native-access=ALL-UNNAMED']+['--add-opens='+x+'=ALL-UNNAMED' for x in opens]
args+=['-Djava.io.tmpdir='+str(cache/'tmp'),'-Dmaven.repo.local='+str(cache/'m2'),'-Drobolectric.dependency.repo.url=https://repo.maven.apache.org/maven2','-cp',str(output)+os.pathsep+cp,'org.junit.runner.JUnitCore','de.monstercompanion.nativebridge.NativeWeightBridgeLocalTest']
subprocess.run([str(jdk/'java')]+args,cwd=root,check=True)
