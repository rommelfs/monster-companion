#!/usr/bin/env python3
"""Repeatable offline + opt-in device command checks. NEVER activates load.

Default runs local tests only. --live requires an already opened native Free
Lift screen with load OFF. The fixed device list contains no start/load-on
operation. No calendar, plan generation, profile switch or approval is invoked.
"""
import argparse
from datetime import datetime
import json
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from zoneinfo import ZoneInfo
import weight_ui_adapter as weight

ROOT=Path(__file__).resolve().parents[1]
OWN='de.monstercompanion.app'
DEVICE_ACTIONS=frozenset({'open','play','pause','next','previous','up','down','rotate','skip_rest','load_off','none'})

def permitted(action):
    if action not in DEVICE_ACTIONS:raise ValueError('Command excluded from non-load suite')
    return action

def result_code(cases,allow_skipped_weights=False):
    if any(c['status']=='failed' for c in cases):return 1
    if any(c['status'] in ('unconfirmed','not_run') and not (allow_skipped_weights and c['name']=='weight_matrix') for c in cases):return 2
    return 0

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--live',action='store_true');parser.add_argument('--serial');parser.add_argument('--skip-local',action='store_true');parser.add_argument('--output',type=Path)
    parser.add_argument('--resume-controls',action='store_true',help='Only repeat media/rotation/dialog checks after a completed weight/context run')
    args=parser.parse_args()
    # This historical runner calls the display-only weight adapter directly,
    # bypassing the production incident gate. Never revive that route through
    # --live or --resume-controls; local regression checks remain available.
    if args.live:parser.error('Historical live suite disabled after the load-setpoint incident. Weight changes remain locked; use the bounded non-weight diagnostics and real BOYA tests instead.')
    if args.live and not args.serial:parser.error('--serial required with --live')
    stamp=datetime.now(ZoneInfo('Europe/Berlin')).strftime('%Y%m%d-%H%M%S')
    output=args.output or ROOT/'diagnostics/command-suite'/stamp/'report.json';output.parent.mkdir(parents=True,exist_ok=True)
    cases=[]
    def record(name,status,detail):
        cases.append({'name':name,'status':status,'detail':detail});print(name+': '+status,flush=True)
        output.write_text(json.dumps({'cases':cases,'load_activation_executed':False,'training_start_executed':False,'speech_scope':'Text decoding and command dispatch; no synthetic microphone input'},ensure_ascii=False,indent=2))
    def local(name,command):
        result=subprocess.run(command,cwd=ROOT,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
        (output.parent/(name+'.log')).write_text(result.stdout)
        record(name,'passed' if result.returncode==0 else 'failed','See local log; skipped tests remain marked in that log')
        if result.returncode:raise RuntimeError('Local check failed: '+name)
    record('load_on','excluded','No live path in this suite; supervised manual test only')
    if not args.skip_local:
        local('python',[sys.executable,'-m','unittest','discover','-s','tests','-p','test_*.py'])
        local('android_build_and_parser',[sys.executable,'scripts/build.py'])
        local('local_android_widgets',[sys.executable,'scripts/test-import-ui-local.py'])
    if not args.live:return
    adb=str(Path.home()/'Library/Android/sdk/platform-tools/adb');device=weight.Device(adb,args.serial)
    base=device.base
    def run(*command,timeout=30):return subprocess.check_output(base+list(command),timeout=timeout)
    def focus():
        return next((s for s in run('shell','dumpsys','window').decode().splitlines() if 'mCurrentFocus=' in s),'')
    def tree():
        run('shell','rm','-f','/sdcard/companion-command-test.xml');raw=run('shell','uiautomator','dump','/sdcard/companion-command-test.xml')
        if b'UI hier' not in raw:raise RuntimeError('Fresh hierarchy missing')
        try:return ET.fromstring(run('shell','cat','/sdcard/companion-command-test.xml'))
        finally:run('shell','rm','-f','/sdcard/companion-command-test.xml')
    def tap(text=None,description=None):
        if OWN not in focus():raise RuntimeError('Own control not focused; no touch sent')
        nodes=[n for n in tree().iter('node') if n.get('package')==OWN and ((text is not None and n.get('text','').casefold()==text.casefold()) or (description is not None and n.get('content-desc')==description))]
        if len(nodes)!=1:raise RuntimeError('Own test control not unique')
        left,top,right,bottom=weight.bounds(nodes[0]);run('shell','input','tap',str((left+right)//2),str((top+bottom)//2));time.sleep(.4)
    def repair():
        subprocess.run([sys.executable,str(ROOT/'scripts/install-device.py'),'--serial',args.serial,'--enable-companion-accessibility'],cwd=ROOT,check=True,stdout=subprocess.PIPE)
    def instrument(apk,component,name):
        run('install','-r',str(ROOT/'dist'/apk),timeout=60)
        package=component.split('/')[0]
        try:
            raw=run('shell','am','instrument','-w',component,timeout=75).decode();(output.parent/(name+'.txt')).write_text(raw);return raw
        finally:
            run('uninstall',package);repair()
    # Each small weight move is absolute, checked before and after, and never retried.
    if not args.resume_controls:
      initial=device.read();original=initial['current_kg'];record('native_off_precondition','passed','Fresh native kg wheel and unique OFF state')
    if args.resume_controls:record('weight_matrix','not_run','Control-only follow-up; prior weight report retained')
    elif not 12<=original<=108:record('weight_matrix','not_run','Outside bounded test range')
    else:
        local('build_weight_runner',[sys.executable,'scripts/build-weight-drag.py'])
        previous=original
        try:
            for target in [original-1,original,original+1,original]:
                permitted('weight_set')
                result=subprocess.run([sys.executable,str(ROOT/'scripts/weight_ui_adapter.py'),'--serial',args.serial,'--expected-kg',str(previous),'--target-kg',str(target),'--apply','--gesture-jar',str(ROOT/'dist/monster-companion-weight-drag.jar')],cwd=ROOT,capture_output=True,text=True,timeout=45)
                if result.returncode:record('weight_matrix','failed','State guard or runner failed; no automatic retry');break
                receipt=json.loads(result.stdout);(output.parent/('weight-'+str(previous)+'-to-'+str(target)+'.json')).write_text(json.dumps(receipt,indent=2))
                good=receipt.get('target_confirmed') and receipt.get('load_still_off')
                record('weight_'+str(previous)+'_to_'+str(target),'passed' if good else 'failed','Own ADB prototype; native target and OFF state read back')
                if not good:break
                previous=target
            after=device.read();record('weight_original_restored','passed' if after['current_kg']==original else 'failed','Original='+str(original)+' actual='+str(after['current_kg']))
        finally:run('shell','rm','-f',weight.REMOTE_JAR)
    if not args.resume_controls:
      local('build_ui_probe',[sys.executable,'scripts/build-ui-probe.py'])
      raw=instrument('monster-companion-ui-probe.apk','de.monstercompanion.uiprobe/.WeightUiProbe','context-actions')
      record('rest_skip_without_active_pause','passed' if 'Keine sichtbare Taste zum Überspringen der Trainingspause' in raw else 'unconfirmed','Read-only production selection; no training pause was created')
      record('load_off_already_off','passed' if 'Gewicht ist bereits ausgeschaltet' in raw else 'unconfirmed','Read-only idempotent-state selection; no load button clicked')
      local('build_overlay_control_tests',[sys.executable,'scripts/build-overlay-control-tests.py'])
      for mode in ['weights','rotation']:
        local('overlay_'+mode+'_integration',[sys.executable,'scripts/run-overlay-control-tests.py','--serial',args.serial,'--mode',mode])
    # Own music window invokes the existing authenticated account wrapper.
    def spotify_state():
        return json.loads(run('shell','cat','/sdcard/Android/data/'+OWN+'/files/spotify-status.json'))
    prior=spotify_state();prior_row=prior.get('requests',[{}])[0]
    permitted('open');run('shell','am','start','-n',OWN+'/.MainActivity','--ez','open_music_controls','true')
    time.sleep(.5)
    if prior_row.get('status')=='blocked' and OWN in focus():tap(text='Spotify-Konto prüfen / wechseln')
    ready=False;deadline=time.monotonic()+180;last={}
    while time.monotonic()<deadline:
        # Do not run a second UiAutomation client while the account wrapper scans Spotify.
        state=spotify_state();last=state.get('requests',[{}])[0]
        ready=last.get('status')=='completed' and state.get('bindings',{}).get(last.get('profile_id'))==last.get('verified_label') and time.time()-last.get('verified_at',0)<60
        if ready:break
        if last.get('status')=='blocked' and last.get('request_id')!=prior_row.get('request_id'):break
        time.sleep(1)
    record('spotify_account_wrapper','passed' if ready else 'unconfirmed','Current profile only; no account names stored in report')
    if last.get('status') in ('queued','preparing'):
        record('remaining_controls','not_run','Account worker still active; no competing UI test started');return result_code(cases,args.resume_controls)
    if OWN in focus():tap(description='Ansicht schließen')
    record('spotify_overlay_close','passed' if weight.PACKAGE in focus() else 'failed','Own compact window closed using its visible close control')
    local('build_device_commands',[sys.executable,'scripts/build-command-tests.py'])
    raw=instrument('monster-companion-command-tests.apk','de.monstercompanion.commandtests/de.monstercompanion.app.NonLoadCommandInstrumentation','production-commands')
    match=re.search(r'^INSTRUMENTATION_RESULT: cases=(.+)$',raw,re.M)
    if match:
        for case in json.loads(match.group(1)):record(case['name'],case['status'],case['detail'])
    else:record('production_commands','failed','No completed command report')
    # Restore the actual overlay after instrumentation ends its target process.
    run('shell','am','start','-n',OWN+'/.MainActivity');time.sleep(.7);tap(text='Overlay starten');time.sleep(1)
    run('shell','am','start','-n',OWN+'/.MainActivity');time.sleep(.5);tap(text='Training zusammenstellen')
    if OWN not in focus():raise RuntimeError('Workout view did not open')
    tap(description='Ansicht schließen');record('workout_dialog_touch_close','passed' if weight.PACKAGE in focus() else 'failed','Opened own view and tapped visible close; no draft generated')
    raw=run('shell','dumpsys','input').decode();record('touch_registered','passed' if 'ILITEK' in raw else 'failed','Android input device registration')
    raw=run('shell','dumpsys','audio').decode();record('boya_registered','passed' if 'BOYA' in raw else 'failed','Android audio device registration')
    raw=run('shell','dumpsys','accessibility').decode();bound=raw.split('Bound services:',1)[-1].split('Enabled services:',1)[0];record('own_accessibility_bound','passed' if 'label=Monster Companion' in bound else 'failed','Actual bound-service check')
    print('Report: '+str(output),flush=True)
    return result_code(cases,args.resume_controls)

if __name__=='__main__':raise SystemExit(main() or 0)
