#!/usr/bin/env python3
"""Local owner-controlled ADB worker. Only specifically owner-authorized adult requests use SIWC.

No LAN listener, credential transfer to Android, model tools, training start, load activation or automatic approval.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import threading
import time
import traceback
from zoneinfo import ZoneInfo
from family_planner import FamilyStore,FamilyError,encoded,sync_device
from chatgpt_auth import ChatGPT,ChatGPTError,atomic_private,DEFAULT_ROOT
from chatgpt_planner import generate,request_status,verify_generation_authorization
from speediance_api import ApiReadError
from adb_server import AdbServer
REMOTE='/sdcard/Android/data/de.monstercompanion.app/files/'


class DeviceLink:
    """Reconnect only the configured WLAN debug peer; never retry device actions."""
    def __init__(self,adb,serial,transport=None):
        self.adb=adb;self.serial=serial;self.transport=transport or AdbServer(serial);self.checked=-100;self.ready=False
    def ensure(self):
        now=time.monotonic()
        if now-self.checked<10:
            if not self.ready:raise OSError('device_link_unavailable')
            return
        self.checked=now;self.ready=False
        def connected():
            try:return self.transport.state()==b'device'
            except OSError:return False
        if connected():self.ready=True;return
        if re.fullmatch(r'(?:[0-9]{1,3}\.){3}[0-9]{1,3}:[0-9]{1,5}',self.serial):
            self.transport.reconnect();self.ready=connected()
        if not self.ready:raise OSError('device_link_unavailable')


def completed(future,kind):
    try:return future.result()
    except Exception as error:
        return {'background_job_failed':True,'job':kind,'exception_type':type(error).__name__}


def adb_read(adb,name):
    p=adb.shell(['cat',REMOTE+name],timeout=15)
    if p.returncode:
        if b'No such file or directory' in p.stderr:return None
        raise OSError('Device unavailable')
    return json.loads(p.stdout)


def publish(adb,name,value):
    if not re.fullmatch(r'[a-z-]+\.json',name):raise ValueError('invalid_bridge_file')
    data=encoded(value).encode()
    path=REMOTE+name
    adb.send_file(path+'.incoming',data,timeout=20)
    result=adb.shell(['mv',path+'.incoming',path],timeout=15)
    if result.returncode:raise OSError('bridge_publish_failed')


class StatusPublisher:
    """Publish changes immediately; retain a 10-second readiness heartbeat."""
    def __init__(self,adb):self.adb=adb;self.sent={}
    def publish(self,name,value):
        content=dict(value);content.pop('updated_at_epoch',None)
        stamp=time.monotonic();previous=self.sent.get(name)
        digest=hashlib.sha256(encoded(content).encode()).digest()
        if previous is not None and previous[0]==digest and stamp-previous[1]<10:return False
        publish(self.adb,name,value);self.sent[name]=(digest,stamp);return True


def fingerprint(store):
    h=hashlib.sha256()
    for query in ('SELECT profile_id,preferences FROM profiles ORDER BY profile_id',
                  'SELECT profile_id,data FROM snapshots ORDER BY profile_id',
                  'SELECT plan_id,version,status,content_hash,approval_constraints_hash FROM plans ORDER BY plan_id,version',
                  'SELECT request_id,status FROM workout_requests ORDER BY request_id',
                  "SELECT key,value FROM settings WHERE key='family_policy'"):
        for row in store.db.execute(query):h.update(encoded(list(row)).encode())
    from history_weights import table_exists
    if table_exists(store):
        for row in store.db.execute('SELECT profile_id,plan_id,version,data FROM plan_weight_history ORDER BY profile_id,plan_id,version'):h.update(encoded(list(row)).encode())
    return h.hexdigest()


def code(error):
    value=error.code if isinstance(error,ChatGPTError) else str(error)
    return value if re.fullmatch('[a-z0-9_]{1,80}',value or '') else 'planning_failed'


def friendly(value):
    if value=='active_speediance_profile_changed':return 'Speediance-Benutzer hat gewechselt. Bitte den Dialog neu öffnen.'
    if value.startswith('owner_authorization'):return 'Bitte eine neue Anfrage mit deiner PIN bestätigen.'
    if value in ('sign_in_required','http_401','registration_mismatch'):return 'ChatGPT bitte am Rechner erneut anmelden.'
    if 'usage' in value:return 'ChatGPT-Nutzungslimit erreicht. Bitte Nutzung verwalten.'
    if value=='profile_changed_during_generation':return 'Die Profilhinweise haben sich während der Erstellung geändert. Bitte mit den aktuellen Angaben neu erstellen.'
    if value=='generated_plan_conflicts_with_profile':return 'Der Entwurf hat die abschließende Prüfung der Übungsauswahl nicht bestanden. Bitte neu erstellen.'
    if value in ('profile_context_requires_review','manual_plans_only'):return 'Die aktuellen Profilhinweise erfordern eine erneute Prüfung.'
    if value=='child_information_in_notes':return 'Bitte Angaben über Kinder aus dem Freitext entfernen; Kinderprofile bleiben lokal.'
    if value=='no_eligible_catalog_movements':return 'Für diese Auswahl sind nach den Ausschlüssen keine passenden Übungen verfügbar.'
    return 'Kein geprüfter Entwurf erstellt. Bitte Auswahl oder Verbindung prüfen und bei Bedarf neu anfordern.'


def job(db_path,adb_path,serial,key,request_id):
    store=FamilyStore(db_path);store.db.execute('CREATE TABLE IF NOT EXISTS planning_errors(request_id TEXT PRIMARY KEY,code TEXT NOT NULL)')
    started=time.monotonic();timings={}
    try:
        request=store.db.execute('SELECT profile_id,payload FROM workout_requests WHERE request_id=?',(request_id,)).fetchone()
        if not request:raise FamilyError('unknown_workout_request')
        from active_profile import device as active_device
        if active_device(store,adb_path,serial)['profile_id']!=request['profile_id']:raise FamilyError('active_speediance_profile_changed')
        def refresh():return sync_device(store,adb_path,serial,datetime.now(ZoneInfo('Europe/Berlin')).date().isoformat(),profile_id=request['profile_id'])
        refresh();timings['context_seconds']=round(time.monotonic()-started,3)
        from history_weights import device_reader,refresh as refresh_weights
        history_reader=None
        try:
            history_reader=device_reader(store,request['profile_id'],adb_path,serial)
            # Candidate history discovery is not on the interactive path.
            # Cached account-bound hints are sufficient; selected loads are read below.
        except (ApiReadError,FamilyError,OSError,TimeoutError):pass
        model_started=time.monotonic()
        plan=generate(store,request_id,ChatGPT(),key,refresh_after_inference=refresh,defer_ready=True)
        timings['generation_and_recheck_seconds']=round(time.monotonic()-model_started,3)
        loads_started=time.monotonic()
        try:
            if history_reader is not None:refresh_weights(store,plan['profile_id'],plan['plan_id'],plan['version'],history_reader)
        except (ApiReadError,FamilyError,OSError,TimeoutError):pass  # Draft remains; preview explicitly leaves weights unresolved.
        with store.db:store.db.execute('UPDATE workout_requests SET status=? WHERE request_id=?',('draft_ready',request_id))
        timings['selected_history_seconds']=round(time.monotonic()-loads_started,3);timings['total_seconds']=round(time.monotonic()-started,3)
        return {'draft_ready':True,'approved':False,'exercises':len(plan['content']['exercises']),'timings':timings}
    except Exception as error:
        value=code(error)
        with store.db:
            store.db.execute('UPDATE workout_requests SET status=? WHERE request_id=?',('blocked' if isinstance(error,FamilyError) else 'error',request_id))
            store.db.execute('INSERT INTO planning_errors VALUES(?,?) ON CONFLICT(request_id) DO UPDATE SET code=excluded.code',(request_id,value))
        frames=traceback.extract_tb(error.__traceback__)
        return {'draft_ready':False,'error':value,'exception_type':type(error).__name__,
                'exception_site':[{'file':Path(f.filename).name,'line':f.lineno,'function':f.name} for f in frames[-3:]]}
    finally:store.close()


def prepare_profile(db_path,adb_path,serial,pid):
    store=FamilyStore(db_path)
    try:
        sync_device(store,adb_path,serial,datetime.now(ZoneInfo('Europe/Berlin')).date().isoformat(),profile_id=pid)
        if store.profile(pid)['role']=='adult' and store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='ai_drafts'").fetchone():
            latest=store.db.execute("SELECT d.plan_id,d.version FROM ai_drafts d JOIN workout_requests r ON d.request_id=r.request_id WHERE r.profile_id=? AND r.status='draft_ready' ORDER BY d.generated_at DESC LIMIT 1",(pid,)).fetchone()
            if latest:
                from history_weights import refresh_device
                refresh_device(store,pid,latest['plan_id'],latest['version'],adb_path,serial)
        return {'profile_preview_refresh':'ready','model_calls':0}
    except (FamilyError,ApiReadError,OSError,TimeoutError):return {'profile_preview_refresh':'unavailable','model_calls':0}
    finally:store.close()


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--serial',required=True);p.add_argument('--owner-key',type=Path,required=True)
    p.add_argument('--db',type=Path,default=Path('diagnostics/family/family.sqlite'));p.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    p.add_argument('--poll-seconds',type=int,default=3);p.add_argument('--legacy-device-control',action='store_true',help='Opt in to the obsolete host weight/rotation bridge; not needed by current overlays');args=p.parse_args()
    if not 2<=args.poll_seconds<=60:raise SystemExit('Polling interval must be between 2 and 60 seconds')
    DEFAULT_ROOT.mkdir(mode=0o700,parents=True,exist_ok=True)
    lock_fd=os.open(DEFAULT_ROOT/'bridge.lock',os.O_CREAT|os.O_RDWR,0o600);lock=os.fdopen(lock_fd,'w')
    try:fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    except BlockingIOError:raise SystemExit('A Monster Companion planning bridge is already running')
    key=args.owner_key.read_text().strip();store=FamilyStore(args.db);store._owner(key);store._parent_device()
    from adult_imports import tables as import_tables,accept as import_accept,run as import_job
    import_tables(store)
    from spotify_wrapper import tables as spotify_tables,accept as spotify_accept,run as spotify_job,state as spotify_state
    spotify_tables(store)
    with store.db:store.db.execute("UPDATE spotify_requests SET status='blocked',error='spotify_operation_interrupted' WHERE status='preparing'")
    with store.db:store.db.execute("UPDATE adult_imports SET status='queued' WHERE status IN ('importing','booking')")
    store.db.execute('CREATE TABLE IF NOT EXISTS planning_errors(request_id TEXT PRIMARY KEY,code TEXT NOT NULL)')
    # Interrupted paid calls are never automatically repeated after a worker restart.
    with store.db:
        interrupted=list(store.db.execute("SELECT request_id FROM workout_requests WHERE status='generating'"))
        for row in interrupted:
            store.db.execute('UPDATE workout_requests SET status=? WHERE request_id=?',('error',row[0]))
            store.db.execute('INSERT INTO planning_errors VALUES(?,?) ON CONFLICT(request_id) DO UPDATE SET code=excluded.code',(row[0],'generation_interrupted'))
    adb=AdbServer(args.serial);adb.start_once(args.adb);link=DeviceLink(args.adb,args.serial,adb);publisher=StatusPublisher(adb);client=ChatGPT();last='';future=None;music_future=None
    started_at=time.time();active_checked=0;active_prepared=set()
    atomic_private(DEFAULT_ROOT/'bridge-process.json',{'pid':os.getpid(),'started_at':started_at})
    print('Monster Companion planning bridge started; model calls require an individual owner authorization.',flush=True)
    control_stop=threading.Event();control_thread=None
    if args.legacy_device_control:
        from device_control import run as control_run
        control_thread=threading.Thread(target=control_run,args=(args.db,args.adb,args.serial,key,control_stop),name='own-device-control',daemon=True)
        control_thread.start()
    with ThreadPoolExecutor(max_workers=2) as executor:
        try:
            while True:
                stop_file=DEFAULT_ROOT/'bridge-stop.json'
                if stop_file.exists() and json.loads(stop_file.read_text()).get('at',0)>=started_at:break
                try:
                    link.ensure()
                    if future is not None and future.done():
                        finished=future;future=None;print(json.dumps(completed(finished,'planning')),flush=True)
                    if music_future is not None and music_future.done():
                        finished=music_future;music_future=None;print(json.dumps(completed(finished,'spotify')),flush=True)
                    if time.monotonic()-active_checked>=6:
                        from active_profile import device as active_device
                        try:active=active_device(store,args.adb,args.serial,transport=adb)
                        except Exception:active={'status':'unavailable','observed_at_epoch':int(time.time()),'expires_at_epoch':0}
                        publish(adb,'active-profile.json',active);active_checked=time.monotonic()
                        if active.get('status')=='bound' and active['profile_id'] not in active_prepared and future is None:
                            active_prepared.add(active['profile_id'])
                            future=executor.submit(prepare_profile,args.db,args.adb,args.serial,active['profile_id'])

                    incoming=adb_read(adb,'workout-requests.json')
                    if incoming is not None:store.import_workout_requests(incoming,key)
                    # No plan-generation call can import or forge an approval. Only authenticated user receipts are accepted.
                    approvals=adb_read(adb,'parent-approvals.json')
                    if approvals is not None:store.import_parent_receipts(approvals,key)
                    policy=adb_read(adb,'family-policy.json')
                    if policy is not None:store.import_family_policy(policy,key)
                    music=adb_read(adb,'spotify-requests.json')
                    if music is not None:spotify_accept(store,music,key)
                    publisher.publish('spotify-status.json',spotify_state(store))
                    if music_future is None:
                        music=store.db.execute("SELECT request_id FROM spotify_requests WHERE status='queued' ORDER BY rowid LIMIT 1").fetchone()
                        if music:
                            with store.db:store.db.execute("UPDATE spotify_requests SET status='preparing' WHERE request_id=?",(music['request_id'],))
                            music_future=executor.submit(spotify_job,args.db,args.adb,args.serial,key,music['request_id'])
                    transfers=adb_read(adb,'import-requests.json')
                    if transfers is not None:import_accept(store,transfers,key)
                    if future is None:
                        transfer=store.db.execute("SELECT request_id FROM adult_imports WHERE status='queued' ORDER BY updated_at LIMIT 1").fetchone()
                        if transfer is not None:
                            from active_profile import device as active_device
                            current_native_profile=active_device(store,args.adb,args.serial)['profile_id']
                            with store.db:store.db.execute("UPDATE adult_imports SET status='importing' WHERE request_id=?",(transfer['request_id'],))
                            future=executor.submit(import_job,args.db,args.adb,args.serial,key,transfer['request_id'],active_profile_id=current_native_profile)
                    if future is None and client.status()['using_chatgpt_plan']:
                        for row in store.db.execute("SELECT request_id,payload FROM workout_requests WHERE status IN ('awaiting_planning','awaiting_context') ORDER BY received_at"):
                            request=json.loads(row['payload'])
                            try:
                                if store.profile(request['profile_id'])['role']!='adult':raise FamilyError('child_cloud_generation_disabled')
                                verify_generation_authorization(store,request)
                            except FamilyError:
                                with store.db:store.db.execute('UPDATE workout_requests SET status=? WHERE request_id=?',('awaiting_owner_authorization',row['request_id']))
                                continue
                            with store.db:store.db.execute('UPDATE workout_requests SET status=? WHERE request_id=?',('generating',row['request_id']))
                            future=executor.submit(job,args.db,args.adb,args.serial,key,row['request_id']);break
                    state=request_status(store)
                    errors={r[0]:r[1] for r in store.db.execute('SELECT request_id,code FROM planning_errors')}
                    for row in state:
                        if row['request_id'] in errors:row['message']=friendly(errors[row['request_id']])
                    connection=client.status()
                    publisher.publish('planning-status.json',{'schema_version':1,'updated_at_epoch':int(time.time()),'chatgpt':connection,'requests':state})
                    import_state=[]
                    for row in store.db.execute('SELECT request_id,profile_id,plan_id,source_version,confirmed_version,status,result,error,payload,import_key FROM adult_imports ORDER BY updated_at DESC,rowid DESC LIMIT 100'):
                        item={k:row[k] for k in row.keys() if k not in ('payload','import_key')};item['review']=json.loads(row['payload']).get('review');item['result']=json.loads(item['result']) if item['result'] else None
                        if item['result'] and item['result'].get('reservation_verified') and 'template_name' not in item['result']:item['result']['template_name']='MC60 '+item['result']['date'].replace('-','')+' '+row['import_key'][:12]
                        import_state.append(item)
                    publisher.publish('import-status.json',{'updated_at_epoch':int(time.time()),'requests':import_state})
                    current=fingerprint(store)
                    if current!=last:
                        publish(adb,'family-profiles.json',store.device_view());publish(adb,'parent-review.json',store.parent_review(key));last=current
                    atomic_private(DEFAULT_ROOT/'bridge-health.json',{'running':True,'updated_at':int(time.time()),'connected':connection['connected'],'transport':'adb_server_socket','legacy_device_control':args.legacy_device_control,'poll_seconds':args.poll_seconds})
                except Exception as error:
                    atomic_private(DEFAULT_ROOT/'bridge-health.json',{'running':True,'updated_at':int(time.time()),'error':code(error)})
                    print(json.dumps({'bridge_error':code(error)}),flush=True)
                time.sleep(args.poll_seconds)
        finally:
            control_stop.set()
            if control_thread is not None:control_thread.join(timeout=3)
            atomic_private(DEFAULT_ROOT/'bridge-health.json',{'running':False,'updated_at':int(time.time())})
            store.close();lock.close()


if __name__=='__main__':main()
