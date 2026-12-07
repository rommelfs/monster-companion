#!/usr/bin/env python3
"""Opt-in paired overlay pipeline checks, without load activation/training start.

Weight modes require an already open training with load OFF. Guided mode runs
one descending step directly through the production adapter.
Local read and rotation modes do not navigate into training. Stimulus is a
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
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--serial',required=True);parser.add_argument('--mode',choices=['weights','single_weight','guided_weight','guided_roundtrip','guided_maximum','guided_controls','guided_navigation','guided_exercises','weight_latency','mapped_probe','weight_reject','key_probe','spotify','rotation','local_checks','long_lease','weight_guard'],required=True);parser.add_argument('--restore-kg',type=float);parser.add_argument('--expected-side',choices=['per_side','combined']);parser.add_argument('--expected-start-kg',type=float);parser.add_argument('--fresh-spotify-check',action='store_true');parser.add_argument('--hold-music-lease-ms',type=int,choices=[0,2000],default=0);parser.add_argument('--offline',action='store_true',help='Require stopped host worker, then disconnect external ADB during commands');args=parser.parse_args()
    if args.fresh_spotify_check and args.mode!='spotify':parser.error('Spotify-only account check')
    if args.hold_music_lease_ms and args.mode!='spotify':parser.error('Read-only lease hold is music-only')
    if (args.mode=='guided_maximum')!=bool(args.expected_side):parser.error('Specify --expected-side only for guided_maximum mode')
    if args.expected_start_kg is not None and args.mode!='guided_maximum':parser.error('Explicit starting weight requires guided_maximum mode')
    if args.restore_kg is not None and args.mode not in ('weights','single_weight','guided_weight','weight_latency','weight_reject'):parser.error('Weight target requires weights mode')
    if args.mode in ('single_weight','guided_weight','weight_latency','weight_reject') and args.restore_kg is None:parser.error('Explicit target required')
    d=Device(str(Path.home()/'Library/Android/sdk/platform-tools/adb'),args.serial)
    before=None
    if args.mode in ('weights','single_weight','weight_latency','weight_reject','key_probe'):
        before=d.read();print('Native precondition: load OFF, '+str(before['current_kg'])+' kg',flush=True)
    elif args.mode in ('guided_weight','guided_roundtrip','guided_maximum'):
        d.focus()
        print('Guided adapter will verify the same open set and load OFF before each command',flush=True)
    elif args.mode in ('guided_navigation','guided_exercises'):
        d.focus()
        print('Guided navigation and return with the load off',flush=True)
    else:
        if args.mode=='weight_guard':d.focus()
        print('No training navigation or weight input in '+args.mode+' mode',flush=True)
    def repair():subprocess.run([sys.executable,str(ROOT/'scripts/install-device.py'),'--serial',args.serial,'--enable-companion-accessibility'],cwd=ROOT,check=True)
    if args.offline and args.mode=='spotify':parser.error('Spotify account switching currently requires the host helper')
    if args.offline:
        health=json.loads(subprocess.check_output([sys.executable,'scripts/start-chatgpt-bridge.py','status'],cwd=ROOT,text=True))
        if health.get('running'):raise RuntimeError('Stop host helper before offline tests')
    run_id=str(uuid.uuid4());out=ROOT/'diagnostics/voice-0170'/('overlay-'+args.mode+'-'+run_id);out.mkdir(parents=True)
    d.run('install','-r',str(ROOT/'dist/monster-companion-overlay-control-tests.apk'),timeout=50)
    process=None;raw='';disconnected_at=None;reconnected_at=None;remote_log='/data/local/tmp/monster-overlay-test-'+run_id+'.txt'
    try:
        with (out/'instrumentation.txt').open('w') as stream:
            command=d.base+['shell','am','instrument','-w','-e','run_id',run_id,'-e','mode',args.mode]
            if args.fresh_spotify_check:command+=['-e','fresh_spotify_check','true']
            if args.restore_kg is not None:command+=['-e','restore_kg',str(args.restore_kg)]
            if args.expected_side:command+=['-e','expected_side',args.expected_side]
            if args.expected_start_kg is not None:command+=['-e','expected_start_kg',str(args.expected_start_kg)]
            command+=['de.monstercompanion.controltests/de.monstercompanion.app.OverlayControlInstrumentation']
            if args.offline:
                import shlex
                script='nohup '+shlex.join(command[len(d.base)+1:])+' > '+shlex.quote(remote_log)+' 2>&1 < /dev/null &'
                d.run('shell',script)
            else:process=subprocess.Popen(command,stdout=stream,stderr=subprocess.STDOUT)
            deadline=time.monotonic()+15;ready=False
            while time.monotonic()<deadline and (process is None or process.poll() is None):
                result=subprocess.run(d.base+['shell','cat',REMOTE+'control-test-ready.json'],capture_output=True,timeout=3)
                try:row=json.loads(result.stdout);ready=row.get('run_id')==run_id and row.get('ready')
                except ValueError:ready=False
                if ready:break
                time.sleep(.2)
            if not ready:raise RuntimeError('Test overlay not ready; no command sent')
            repair()
            with tempfile.TemporaryDirectory() as folder:
                file=Path(folder)/'control-test-go.json';file.write_text(json.dumps({'run_id':run_id}))
                if args.hold_music_lease_ms:
                    from device_actions import RemoteUiLease
                    with RemoteUiLease(d.base[0],args.serial):
                        d.run('push',str(file),REMOTE+file.name);time.sleep(args.hold_music_lease_ms/1000)
                else:d.run('push',str(file),REMOTE+file.name)
            if args.offline:
                disconnected_at=time.time();subprocess.run([d.base[0],'disconnect',args.serial],check=True,capture_output=True,timeout=5)
                try:
                    for _ in range(3):time.sleep(15)
                finally:
                    reconnected_at=time.time();subprocess.run([d.base[0],'connect',args.serial],check=True,capture_output=True,timeout=8)
                stream.write(d.run('shell','cat',remote_log).decode())
            else:
                deadline=time.monotonic()+120
                while process.poll() is None:
                    if time.monotonic()>deadline:raise RuntimeError('Test instrumentation did not finish in time')
                    time.sleep(.5)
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
    expected=1 if args.mode in ('weight_guard','single_weight','guided_weight','mapped_probe','weight_reject','key_probe') else 6 if args.mode in ('weight_latency','guided_exercises') else 4 if args.mode=='guided_controls' else 3 if args.mode=='local_checks' else 2 if args.mode in ('long_lease','guided_navigation') else 2 if args.mode=='spotify' else 2+(1 if args.restore_kg is not None and before['current_kg']!=args.restore_kg else 0)
    if args.mode in ('guided_roundtrip','guided_maximum'):
        measured=[case for case in cases if not case.get('preparation')]
        passed=len(measured)==2 and all(c.get('passed') for c in cases)
    else:
        passed=len(cases)==expected and all(c.get('passed') for c in cases)
    if args.offline:passed=passed and all(disconnected_at<=c.get('at_epoch',0)<reconnected_at for c in cases)
    if args.mode=='rotation':passed=passed and [c.get('display_rotation') for c in cases] in ([2,0],[0,2])
    (out/'report.json').write_text(json.dumps({'passed':passed,'all_commands_under_500ms':bool(cases) and all(0<=c.get('command_to_confirmation_ms',-1)<=500 for c in cases),'cases':cases,'fresh_spotify_check':args.fresh_spotify_check,'read_only_lease_hold_ms':args.hold_music_lease_ms,'actual_microphone_stimulus':False,'training_started':False,'load_activated':False,'offline':args.offline,'host_disconnected_at_epoch':disconnected_at,'host_reconnected_at_epoch':reconnected_at},indent=2,ensure_ascii=False))
    print('Report: '+str(out/'report.json'));return 0 if passed else 1
if __name__=='__main__':raise SystemExit(main())
