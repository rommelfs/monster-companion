#!/usr/bin/env python3
"""Run local adapter regression tests on cached Android 13 runtime, no hardware."""
from pathlib import Path
import os,subprocess
root=Path(__file__).resolve().parents[1];cache=root/'.build-cache/native-render'
cp=(cache/'classpath.txt').read_text();jdk=Path('/opt/homebrew/opt/openjdk@21/bin')
# Override cached UI-render classes with the freshly built production APK classes.
cp=str(root/'.build-cache/classes')+os.pathsep+cp
subprocess.run([str(jdk/'javac'),'--release','17','-encoding','UTF-8','-cp',cp,'-d',str(cache/'classes'),str(root/'tests/LocalDeviceControlLocalTest.java'),str(root/'tests/VoiceDeliveryLocalTest.java'),str(root/'tests/ManufacturerWeightUnavailableLocalTest.java')],check=True)
opens=['java.base/java.lang','java.base/java.util','java.base/java.io','java.base/java.net','java.base/java.security','java.base/java.text','java.base/jdk.internal.access','java.desktop/java.awt.font','jdk.compiler/com.sun.tools.javac.api']
args=['--enable-native-access=ALL-UNNAMED']+['--add-opens='+x+'=ALL-UNNAMED' for x in opens]
args+=['-Djava.io.tmpdir='+str(cache/'tmp'),'-Dmaven.repo.local='+str(cache/'m2'),'-Drobolectric.dependency.repo.url=https://repo.maven.apache.org/maven2','-cp',str(cache/'classes')+os.pathsep+cp,'org.junit.runner.JUnitCore','de.monstercompanion.app.LocalDeviceControlLocalTest','de.monstercompanion.app.VoiceDeliveryLocalTest','de.monstercompanion.app.ManufacturerWeightUnavailableLocalTest']
subprocess.run([str(jdk/'java')]+args,cwd=root,check=True)
