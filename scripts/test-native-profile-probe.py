#!/usr/bin/env python3
"""Read-only mapped native probe, usable without opening training or installing APK.

Uses the owner-authorized local family mapping and a PROBE-only native prefix.
Never dispatches a weight action, even if a free-training page happens to be open.
"""
import argparse,hashlib,json,re,shlex,sqlite3,subprocess,time,uuid
from pathlib import Path
from device_actions import RemoteUiLease
from family_planner import FamilyStore,private_file,encoded
ROOT=Path(__file__).resolve().parents[1]

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--serial',required=True);p.add_argument('--owner-key',type=Path,required=True);p.add_argument('--db',type=Path,default=ROOT/'diagnostics/family/family.sqlite');p.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'));args=p.parse_args()
 store=FamilyStore.__new__(FamilyStore);store.db=sqlite3.connect(args.db.resolve().as_uri()+'?mode=ro',uri=True);store.db.row_factory=sqlite3.Row
 try:
  store._owner(args.owner_key.read_text().strip());rows=[dict(r) for r in store.db.execute('SELECT profile_id,server_type,app_user_id FROM profiles')]
 finally:store.db.close()
 if not 1<=len(rows)<=16:raise ValueError('invalid_mapping')
 packed=','.join(str(r['server_type'])+':'+str(r['app_user_id'])+':'+r['profile_id'] for r in rows)
 if not re.fullmatch(r'[0-9a-f,:-]{1,1800}',packed):raise ValueError('invalid_mapping')
 binary=ROOT/'dist/monster-companion-semantic-weight.so';digest=hashlib.sha256(binary.read_bytes()).hexdigest()
 remote='/data/local/tmp/monster-companion-readonly-map-'+digest[:16]+'.so';nonce=uuid.uuid4().hex[:24]
 adb=[args.adb,'-s',args.serial]
 def run(*cmd):return subprocess.check_output(adb+list(cmd),stderr=subprocess.DEVNULL,timeout=12).decode().strip()
 reply=None;elapsed=0
 try:
  with RemoteUiLease(args.adb,args.serial):
   if not run('shell','id').startswith('uid=2000(shell)'):raise ValueError('nonroot_shell_required')
   pid=run('shell','pidof','com.speediance.faraday')
   if not re.fullmatch('[1-9][0-9]{0,6}',pid):raise ValueError('native_process_not_unique')
   run('push',str(binary),remote)
   if run('shell','sha256sum',remote).split()[0]!=digest:raise ValueError('agent_checksum_mismatch')
   uptime=float(run('shell','cat','/proc/uptime').split()[0]);options='probe-mapped31502|'+nonce+'|'+packed+'|16|34|'+str(int(uptime*1000)+2500)
   started=time.monotonic();run('shell',shlex.join(['am','attach-agent','com.speediance.faraday',remote+'='+options]))
   until=time.monotonic()+2
   while time.monotonic()<until:
    for line in run('shell','logcat','-d','-t','1500','--pid='+pid,'-s','MCNativeWeight:I','*:S').splitlines():
     match=re.search(r'(\{"request_id".*)',line)
     if match:
      candidate=json.loads(match[1])
      if candidate.get('request_id')==nonce:reply=candidate
    if reply:break
    time.sleep(.025)
   elapsed=round((time.monotonic()-started)*1000)
 finally:
  run('shell','rm','-f',remote)
 bound=bool(reply and any(reply.get('profile_id')==r['profile_id'] for r in rows))
 passed=bound and reply.get('phase') in ('preview','rejected') and reply.get('action_issued') is False
 # Never print or publish native account IDs, local family UUIDs or the protocol payload.
 safe={k:v for k,v in (reply or {}).items() if k not in ('profile_id','request_id')}
 report={'passed':passed,'profile_bound_to_owner_mapping':bound,'native_result':safe,'dispatch_to_observed_result_ms':elapsed,'training_started':False,'load_activated':False,'weight_action_issued':False,'actual_weight_latency_test':False}
 out=ROOT/'diagnostics/voice-0170'/('readonly-map-'+nonce+'.json');out.parent.mkdir(parents=True,exist_ok=True);private_file(out,encoded(report));print(json.dumps(report,ensure_ascii=False));print('Report:',out)
 return 0 if passed else 1
if __name__=='__main__':raise SystemExit(main())
