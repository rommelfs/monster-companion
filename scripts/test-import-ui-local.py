#!/usr/bin/env python3
"""Run production import widgets on the cached local Android-13 test runtime."""
from pathlib import Path
import os
import subprocess
root=Path(__file__).resolve().parents[1];cache=root/'.build-cache/native-render'
classpath=str(root/'.build-cache/classes')+os.pathsep+(cache/'classpath.txt').read_text();jdk=Path('/opt/homebrew/opt/openjdk@21/bin')
subprocess.run([str(jdk/'javac'),'--release','17','-encoding','UTF-8','-cp',classpath,'-d',str(cache/'classes'),str(root/'tests/ImportReviewLocalTest.java'),str(root/'tests/DeviceChatGptLocalTest.java')],check=True)
opens=['java.base/java.lang','java.base/java.util','java.base/java.io','java.base/java.net','java.base/java.security','java.base/java.text','java.base/jdk.internal.access','java.desktop/java.awt.font','jdk.compiler/com.sun.tools.javac.api']
args=['--enable-native-access=ALL-UNNAMED']+['--add-opens='+x+'=ALL-UNNAMED' for x in opens]
args+=['-Djava.io.tmpdir='+str(cache/'tmp'),'-Dmaven.repo.local='+str(cache/'m2'),'-Drobolectric.dependency.repo.url=https://repo.maven.apache.org/maven2','-cp',str(cache/'classes')+os.pathsep+classpath,'org.junit.runner.JUnitCore','de.monstercompanion.app.ImportReviewLocalTest','de.monstercompanion.app.DeviceChatGptLocalTest']
subprocess.run([str(jdk/'java')]+args,cwd=root,check=True)
