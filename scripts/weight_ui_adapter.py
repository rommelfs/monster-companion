#!/usr/bin/env python3
"""Own rootless ADB weight-wheel adapter. Default: read/preview only.

No training navigation, load activation, motor protocol, third-party helper,
native offsets, or automatic retries. --apply requires an explicit expected kg
value, fresh native load-OFF UI and a visible absolute target.
"""
import argparse
import json
import math
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE='com.speediance.faraday'
SHELL_CLASS='de.monstercompanion.shell.ShellWeightDrag'
REMOTE_JAR='/data/local/tmp/monster-companion-weight-drag.jar'

class Rejected(ValueError):
    pass

def label(node):
    return (node.get('text','')+' '+node.get('content-desc','')).strip()

def bounds(node):
    found=re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',node.get('bounds',''))
    if not found:raise Rejected('invalid_bounds')
    return tuple(map(int,found.groups()))

def number(value):
    if not re.fullmatch(r'[0-9]+(?:[.,][0-9]+)?',str(value)):raise Rejected('invalid_kg')
    value=float(str(value).replace(',','.'))
    if not math.isfinite(value) or not 0<value<=110 or value*2!=round(value*2):raise Rejected('invalid_kg')
    return value

def inspect(xml):
    root=ET.fromstring(xml)
    nodes=[n for n in root.iter('node') if n.get('package')==PACKAGE]
    text=' '.join(label(n) for n in nodes).lower()
    if not any(t in text for t in ['freies training','free lift','freelift']):raise Rejected('native_training_not_visible')
    if not re.search(r'\bkg\b',text) or re.search(r'\b(lb|lbs|pounds|pfund)\b',text):raise Rejected('kg_unit_not_unique')
    on=[n for n in nodes if label(n).casefold() in ('einschalten','turn on')]
    off=[n for n in nodes if label(n).casefold() in ('ausschalten','turn off')]
    if len(on)!=1 or off or on[0].get('enabled')!='true' or on[0].get('clickable')!='true':raise Rejected('load_off_not_unique')
    wheels=[]
    for node in nodes:
        if node.get('class')!='android.widget.HorizontalScrollView' or node.get('enabled')!='true' or node.get('scrollable')!='true':continue
        children=list(node)
        if not 5<=len(children)<=64:continue
        values=[];valid=True;box=bounds(node)
        for child in children:
            try:value=number(label(child));b=bounds(child)
            except Rejected:valid=False;break
            if b[2]<=b[0] or b[3]<=b[1]:continue  # clipped, invisible edge
            if not (box[0]<=b[0]<b[2]<=box[2] and box[1]<=b[1]<b[3]<=box[3]):valid=False;break
            if values and (value-values[-1][0] not in (.5,1) or b[0]<values[-1][1][2]):valid=False;break
            values.append((value,b))
        if not valid or len(values)<5:continue
        center=(box[0]+box[2])/2
        selected=[v for v,b in values if b[0]<center<b[2]]
        if len(selected)==1:wheels.append({'current_kg':selected[0],'bounds':box,'values':values})
    if len(wheels)!=1:raise Rejected('numeric_wheel_not_unique')
    return wheels[0]

def plan(state,target,expected):
    target=number(target);expected=number(expected)
    if state['current_kg']!=expected:raise Rejected('expected_weight_changed')
    matches=[b for value,b in state['values'] if value==target]
    if len(matches)!=1:raise Rejected('absolute_target_not_visible')
    box=state['bounds'];x=(box[0]+box[2])//2;y=(box[1]+box[3])//2
    b=matches[0];end=x+x-(b[0]+b[2])//2
    if not box[0]+8<end<box[2]-8 or abs(end-x)>400:raise Rejected('drag_outside_visible_wheel')
    return {'before_kg':expected,'target_kg':target,'x':x,'y':y,'end_x':end,'load_off':True}

class Device:
    def __init__(self,adb,serial):self.base=[adb,'-s',serial]
    def run(self,*args,timeout=15):return subprocess.check_output(self.base+list(args),timeout=timeout)
    def focus(self):
        raw=self.run('shell','dumpsys','window','displays').decode()
        lines=[s for s in raw.splitlines() if 'mCurrentFocus=' in s]
        if len(lines)!=1 or PACKAGE+'/'+PACKAGE+'.MainActivity' not in lines[0]:raise Rejected('native_focus_changed')
    def read(self):
        self.focus();self.run('shell','rm','-f','/sdcard/monster-weight-read.xml')
        result=self.run('shell','uiautomator','dump','/sdcard/monster-weight-read.xml',timeout=25)
        if b'UI hier' not in result:raise Rejected('fresh_ui_dump_missing')
        try:
            state=inspect(self.run('shell','cat','/sdcard/monster-weight-read.xml'))
            state['read_at']=time.monotonic()
        finally:self.run('shell','rm','-f','/sdcard/monster-weight-read.xml')
        self.focus();return state

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial',required=True);parser.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    parser.add_argument('--target-kg');parser.add_argument('--expected-kg');parser.add_argument('--apply',action='store_true');parser.add_argument('--gesture-jar',type=Path)
    args=parser.parse_args();device=Device(args.adb,args.serial)
    if not device.run('shell','id','-u').strip()==b'2000':raise Rejected('requires_existing_nonroot_shell')
    if args.apply:
        if args.target_kg is None or args.expected_kg is None or args.gesture_jar is None or not args.gesture_jar.is_file():raise Rejected('explicit_target_expected_and_own_jar_required')
        device.run('push',str(args.gesture_jar),REMOTE_JAR,timeout=25)
    state=device.read()
    report={'current_kg':state['current_kg'],'load_off':True,'action_issued':False,'training_started':False,'load_activated':False}
    if args.target_kg is not None:
        if args.expected_kg is None:raise Rejected('expected_weight_required')
        command=plan(state,args.target_kg,args.expected_kg);report['preview']=command
        if args.apply and command['before_kg']!=command['target_kg']:
            device.focus()
            if time.monotonic()-state['read_at']>.4:raise Rejected('native_read_too_old')
            try:
                # Only this own bounded horizontal drag runner; never a load click.
                device.run('shell','env','CLASSPATH='+REMOTE_JAR,'app_process','/system/bin',SHELL_CLASS,str(command['x']),str(command['y']),str(command['end_x']),timeout=8)
                report['action_issued']=True
            except subprocess.SubprocessError:
                report.update(action_issued=True,error='drag_outcome_unknown_no_retry')
                print(json.dumps(report));return
            time.sleep(.35)
            try:
                after=device.read();report.update(after_kg=after['current_kg'],load_still_off=True,target_confirmed=after['current_kg']==command['target_kg'])
            except Exception:report.update(target_confirmed=False,error='readback_missing_no_retry')
    print(json.dumps(report))

if __name__=='__main__':main()
