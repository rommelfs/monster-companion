#!/usr/bin/env python3
"""Test mini-player window and account boundaries locally, without hardware."""
from pathlib import Path
import os
import subprocess
root=Path(__file__).resolve().parents[1];cache=root/'.build-cache/native-render'
classpath=str(root/'.build-cache/classes')+os.pathsep+(cache/'classpath.txt').read_text();jdk=Path('/opt/homebrew/opt/openjdk@21/bin')
subprocess.run([str(jdk/'javac'),'--release','17','-encoding','UTF-8','-cp',classpath,'-d',str(cache/'classes'),str(root/'tests/LocalSpotifyUiLocalTest.java'),str(root/'app/src/main/java/de/monstercompanion/app/LocalSpotifyUi.java')],check=True)
opens=['java.base/java.lang','java.base/java.util','java.base/java.io','java.base/java.net','java.base/java.security','java.base/java.text','java.base/jdk.internal.access','java.desktop/java.awt.font','jdk.compiler/com.sun.tools.javac.api']
args=['--enable-native-access=ALL-UNNAMED']+['--add-opens='+x+'=ALL-UNNAMED' for x in opens]
args+=['-Djava.io.tmpdir='+str(cache/'tmp'),'-Dmaven.repo.local='+str(cache/'m2'),'-Drobolectric.dependency.repo.url=https://repo.maven.apache.org/maven2','-cp',str(cache/'classes')+os.pathsep+classpath,'org.junit.runner.JUnitCore','de.monstercompanion.app.LocalSpotifyUiLocalTest']
subprocess.run([str(jdk/'java')]+args,cwd=root,check=True)
