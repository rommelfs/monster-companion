#!/usr/bin/env python3
"""Opt-in exact-build weight bridge test. Default preview; never load/training.

Requires an already open native free training with load OFF. The five negative
cases always use a no-op target, even if a guard were to regress. No retries.
Timing starts at agent dispatch; independent host preflight/readback excluded.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import secrets
import shlex
import subprocess
import time
from device_actions import RemoteUiLease
from speediance_api import load_device_sessions, write_private
from weight_ui_adapter import Device, number

ROOT=Path(__file__).resolve().parents[1]
REASONS={'profile':'profile_changed','region':'profile_region_changed',
         'stale':'expected_weight_changed','expired':'expired_or_invalid_request',
         'replay':'duplicate_or_busy'}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial',required=True)
    parser.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    parser.add_argument('--target-kg',type=number)
    parser.add_argument('--expected-kg',type=number)
    parser.add_argument('--apply',action='store_true')
    parser.add_argument('--case',choices=['normal',*REASONS],default='normal')
    args=parser.parse_args()
    if args.case=='normal' and args.target_kg is None:parser.error('--target-kg required')
    if args.apply and (args.case!='normal' or args.expected_kg is None):
        parser.error('--apply requires normal case and explicit --expected-kg')
    binary=ROOT/'dist/monster-companion-semantic-weight.so'
    digest=hashlib.sha256(binary.read_bytes()).hexdigest()
    remote='/data/local/tmp/monster-companion-semantic-weight-'+digest[:10]+'.so'
    nonce=secrets.token_hex(12);base=[args.adb,'-s',args.serial]
    output=ROOT/'diagnostics/native-31502-call'/('suite-'+args.case+'-'+nonce+'.json')
    record={'request_id':nonce,'case':args.case,'agent_sha256':digest,
            'root_invoked':False,'load_command_sent':False,'training_started':False,
            'timing_scope':'agent dispatch including native guards/action/ack; host preflight/readback excluded',
            'stage':'preflight','passed':False}

    def run(*parts,timeout=10):
        return subprocess.run(base+list(parts),capture_output=True,text=True,timeout=timeout)

    def save():write_private(output,record)

    def dispatch(options):
        record['stage']='dispatch_pending';record['action_may_have_been_issued']=args.apply;save()
        started=time.monotonic()
        result=run('shell',shlex.join(['am','attach-agent','com.speediance.faraday',remote+'='+options]))
        elapsed=round((time.monotonic()-started)*1000)
        reply=None;until=time.monotonic()+2
        while time.monotonic()<until:
            logs=run('shell','logcat','-d','-t','1500','--pid='+pid,'-s','MCNativeWeight:I','*:S').stdout
            for line in logs.splitlines():
                match=re.search(r'(\{"request_id".*)',line)
                if match:
                    value=json.loads(match[1])
                    if value.get('request_id')==nonce:reply=value
            if reply:break
            time.sleep(.025)
        return {'returncode':result.returncode,'dispatch_ms':elapsed,
                'request_to_observed_result_ms':round((time.monotonic()-started)*1000),
                'native_result':reply}

    assert run('shell','id').stdout.startswith('uid=2000(shell)'),'nonroot_shell_required'
    device=Device(args.adb,args.serial)
    try:
        with RemoteUiLease(args.adb,args.serial):
            sessions,active=load_device_sessions(args.adb,args.serial)
            matches=[x for x in sessions if x.app_user_id==active]
            assert len(matches)==1,'native_profile_not_unique'
            region=matches[0].server_type;user=active
            before=device.read()  # rejects unless native focus, kg, unique load OFF
            expected=before['current_kg']
            if args.expected_kg is not None:assert expected==args.expected_kg,'expected_weight_changed'
            target=args.target_kg
            pid=run('shell','pidof','com.speediance.faraday').stdout.strip();assert pid.isdigit()
            record.update(before_kg=expected,before_load_off=True,target_kg=target,apply=args.apply);save()
            print('Native precondition: mapped profile, load OFF, '+str(expected)+' kg',flush=True)
            if args.case!='normal':
                target=expected
                if args.case=='profile':
                    user=active+1
                    while any(x.app_user_id==user for x in sessions):user+=1
                if args.case=='region':region+=100
                if args.case=='stale':expected=expected+1 if expected<110 else expected-1;target=expected
            mode='set-semantic31502' if args.apply or args.case not in ('normal','replay') else 'probe-semantic31502'
            uptime=float(run('shell','cat','/proc/uptime').stdout.split()[0])
            deadline=int(uptime*1000)+(-1 if args.case=='expired' else 2500)
            options='|'.join(map(str,[mode,nonce,user,region,expected,target,deadline]))
            try:
                if run('shell','test','-e',remote).returncode:
                    assert run('push',str(binary),remote).returncode==0,'agent_transfer_failed'
                response=dispatch(options)
                if args.case=='replay':
                    assert response['native_result'] and response['native_result']['phase']=='preview','preview_not_confirmed'
                    response=dispatch(options)
                record.update(response)
                record['process_unchanged']=run('shell','pidof','com.speediance.faraday').stdout.strip()==pid
            finally:run('shell','rm','-f',remote)
            after=device.read();next_sessions,next_active=load_device_sessions(args.adb,args.serial)
            next_match=[x for x in next_sessions if x.app_user_id==next_active]
            record.update(after_kg=after['current_kg'],after_load_off=True,
                profile_unchanged=active==next_active and len(next_match)==1 and next_match[0].server_type==matches[0].server_type,
                remote_file_removed=run('shell','test','-e',remote).returncode==1)
            value=record.get('native_result') or {}
            guards=record['profile_unchanged'] and record['process_unchanged'] and record['remote_file_removed']
            if args.case!='normal':
                record['passed']=bool(guards and value.get('phase')=='rejected' and not value.get('action_issued')
                    and value.get('reason')==REASONS[args.case] and after['current_kg']==before['current_kg'])
            elif args.apply:
                record['latency_target_met']=bool(value.get('phase')=='confirmed' and value.get('elapsed_ms',10000)<=500
                    and record['request_to_observed_result_ms']<=500)
                record['passed']=bool(guards and value.get('phase')=='confirmed' and value.get('load_off')
                    and value.get('after_kg')==target and after['current_kg']==target and record['latency_target_met'])
            else:
                record['passed']=bool(guards and value.get('phase')=='preview' and not value.get('action_issued')
                    and after['current_kg']==before['current_kg'])
            record['stage']='finished';save()
    except Exception as error:
        record['stage']='incomplete';record['error_type']=type(error).__name__;save()
        print('Test incomplete; no automatic retry. Report: '+str(output));return 1
    print(json.dumps(record,ensure_ascii=False));print('Report: '+str(output))
    return 0 if record['passed'] else 1


if __name__=='__main__':raise SystemExit(main())
