#!/usr/bin/env python3
"""Opt-in paired overlay pipeline checks, without load activation/training start.

Requires an already open native free training with load OFF. Stimulus is a
decoded German speech segment; actual BOYA recognition is a separate user test.
"""
import argparse
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET
from weight_ui_adapter import Device,bounds

ROOT=Path(__file__).resolve().parents[1];OWN='de.monstercompanion.app';REMOTE='/sdcard/Android/data/'+OWN+'/files/'
def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--serial',required=True);parser.add_argument('--mode',choices=['weights','rotation'],required=True);parser.add_argument('--restore-kg',type=float);args=parser.parse_args()
    if args.restore_kg is not None and args.mode!='weights':parser.error('Weight restore requires weights mode')
    d=Device(str(Path.home()/'Library/Android/sdk/platform-tools/adb'),args.serial)
    before=d.read();print('Native precondition: load OFF, '+str(before['current_kg'])+' kg',flush=True)
    def repair():subprocess.run([sys.executable,str(ROOT/'scripts/install-device.py'),'--serial',args.serial,'--enable-companion-accessibility'],cwd=ROOT,check=True)
    run_id=str(uuid.uuid4());out=ROOT/'diagnostics/voice-0132'/('overlay-'+args.mode+'-'+run_id);out.mkdir(parents=True)
    d.run('install','-r',str(ROOT/'dist/monster-companion-overlay-control-tests.apk'),timeout=50)
    process=None;raw=''
    try:
        with (out/'instrumentation.txt').open('w') as stream:
            command=d.base+['shell','am','instrument','-w','-e','run_id',run_id,'-e','mode',args.mode]
            if args.restore_kg is not None:command+=['-e','restore_kg',str(args.restore_kg)]
            command+=['de.monstercompanion.controltests/de.monstercompanion.app.OverlayControlInstrumentation'];process=subprocess.Popen(command,stdout=stream,stderr=subprocess.STDOUT)
            deadline=time.monotonic()+15;ready=False
            while time.monotonic()<deadline and process.poll() is None:
                result=subprocess.run(d.base+['shell','cat',REMOTE+'control-test-ready.json'],capture_output=True,timeout=3)
                try:row=json.loads(result.stdout);ready=row.get('run_id')==run_id and row.get('ready')
                except ValueError:ready=False
                if ready:break
                time.sleep(.2)
            if not ready:raise RuntimeError('Test overlay not ready; no command sent')
            repair()
            with tempfile.TemporaryDirectory() as folder:
                file=Path(folder)/'control-test-go.json';file.write_text(json.dumps({'run_id':run_id}));d.run('push',str(file),REMOTE+file.name)
            process.wait(timeout=65)
        raw=(out/'instrumentation.txt').read_text();print(raw,flush=True)
    finally:
        if process is not None and process.poll() is None:process.terminate();process.wait(timeout=5)
        d.run('uninstall','de.monstercompanion.controltests',timeout=15);d.run('shell','rm','-f',REMOTE+'control-test-go.json',REMOTE+'control-test-ready.json');repair()
        # Restore normal running microphone/dock after instrumentation ends.
        d.run('shell','am','start','-n',OWN+'/.MainActivity');time.sleep(.5)
        d.run('shell','uiautomator','dump','/sdcard/companion-restart.xml',timeout=25)
        root=ET.fromstring(d.run('shell','cat','/sdcard/companion-restart.xml'))
        choices=[n for n in root.iter('node') if n.get('package')==OWN and n.get('text','').casefold()=='overlay starten']
        if len(choices)!=1:raise RuntimeError('Own overlay restart control missing')
        b=bounds(choices[0]);d.run('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2));d.run('shell','rm','-f','/sdcard/companion-restart.xml')
    match=re.search(r'^INSTRUMENTATION_RESULT: cases=(.+)$',raw,re.M)
    cases=json.loads(match.group(1)) if match else []
    expected=2+(1 if args.restore_kg is not None and before['current_kg']!=args.restore_kg else 0)
    passed=len(cases)==expected and all(c.get('passed') for c in cases)
    if args.mode=='rotation':passed=passed and [c.get('display_rotation') for c in cases] in ([2,0],[0,2])
    (out/'report.json').write_text(json.dumps({'passed':passed,'cases':cases,'actual_microphone_stimulus':False,'training_started':False,'load_activated':False},indent=2,ensure_ascii=False))
    print('Report: '+str(out/'report.json'));return 0 if passed else 1
if __name__=='__main__':raise SystemExit(main())
