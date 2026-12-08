"""Embedded planner orchestration. Android owns the foreground account and consent."""
from datetime import datetime
import json
from pathlib import Path
import secrets
import time
from zoneinfo import ZoneInfo

from adult_imports import accept, run, tables
from chatgpt_planner import generate, request_status, verify_generation_authorization
from family_planner import FamilyError, FamilyStore, digest, encoded, now_iso, private_file
from history_weights import refresh as refresh_weights
from speediance_api import AccountSession, ApiReadError, ProfileApi, WebConfig

SEED_TABLES = {
    'profiles': ('profile_id','server_type','app_user_id','display_name','role','age','preferences'),
    'snapshots': ('profile_id','data'),
    'reviews': ('profile_id','complaint_hash','reviewed_at','decision'),
    'plans': ('plan_id','version','profile_id','content','content_hash','status','created_at','approved_at','approval_constraints_hash'),
    'workout_requests': ('request_id','profile_id','request_hash','payload','status','received_at'),
    'ai_drafts': ('request_id','plan_id','version','model','generated_at'),
    'plan_weight_history': ('profile_id','plan_id','version','data'),
    'parent_exports': ('bundle_id','payload'),
    'parent_receipts': ('event_id','receipt'),
    'adult_imports': ('request_id','import_key','profile_id','plan_id','source_version','payload','status','confirmed_version','result','error','updated_at'),
    'adult_import_actions': ('request_id','payload'),
    'calendar_deliveries': ('profile_id','plan_id','version','date','content_hash','constraints_hash','verified_at'),
}
SCHEMA = {
    'ai_drafts': 'request_id TEXT PRIMARY KEY,plan_id TEXT NOT NULL,version INTEGER NOT NULL,model TEXT NOT NULL,generated_at TEXT NOT NULL',
    'plan_weight_history': 'profile_id TEXT,plan_id TEXT,version INTEGER,data TEXT NOT NULL,PRIMARY KEY(profile_id,plan_id,version)',
    'parent_exports': 'bundle_id TEXT PRIMARY KEY,payload TEXT NOT NULL',
    'parent_receipts': 'event_id TEXT PRIMARY KEY,receipt TEXT NOT NULL',
    'calendar_deliveries': 'profile_id TEXT,plan_id TEXT,version INTEGER,date TEXT,content_hash TEXT,constraints_hash TEXT,verified_at INTEGER,PRIMARY KEY(profile_id,plan_id,version,date)',
}


def today():
    return datetime.now(ZoneInfo('Europe/Berlin')).date().isoformat()


def seed_data(store, capability):
    store._owner(capability)
    records = {}
    for table, columns in SEED_TABLES.items():
        if store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",(table,)).fetchone():
            query = 'SELECT '+','.join(columns)+' FROM '+table
            if table=='workout_requests':
                # Historical drafts retain provenance; an in-flight charge never migrates as a pending request.
                query += " WHERE status='draft_ready'"
            rows = store.db.execute(query).fetchall()
            if table=='adult_imports' and any(r['status'] in {'needs_reconciliation','importing','booking','queued'} for r in rows):
                raise FamilyError('open_import_requires_reconciliation_before_migration')
            records[table] = [list(row) for row in rows]
    return {'owner_profile_id':store._setting('owner_profile_id'),
            'family_policy':json.loads(store._setting('family_policy') or '{}'),'tables':records}


class DeviceStore(FamilyStore):
    def __init__(self,path,paired):
        super().__init__(path)
        self.paired=paired

    def _parent_device(self):
        return self.paired


class OnDeviceModel:
    def __init__(self,rpc):
        self.rpc=rpc
    def models(self):
        return self.rpc('chatgpt_models',{})
    def infer(self,model,instructions,input_data,schema,reasoning_effort=None):
        return self.rpc('chatgpt_draft',{'model':model,'effort':reasoning_effort,'instructions':instructions,
                                         'input':input_data,'schema':schema})


class DevicePlanner:
    def __init__(self,root,rpc,reader=None):
        self.root=Path(root)
        self.rpc=rpc
        self.db=self.root/'family.sqlite'
        self.root.mkdir(mode=0o700,parents=True,exist_ok=True)
        self.paired=rpc('parent_device',{})
        self.open_store=lambda path:DeviceStore(path,self.paired)
        self.reader_factory=reader or self.reader
        capability_path=self.root/'owner-local.key'
        if not capability_path.exists():
            private_file(capability_path,secrets.token_hex(32)+'\n')
        self.capability=capability_path.read_text().strip()

    def initialize(self,data):
        store=self.open_store(self.db)
        try:
            if store._setting('owner_profile_id'):
                if store._setting('device_seed_hash')!=digest(data):
                    raise FamilyError('local_planner_already_initialized')
                self.publish_family(store)
                return
            if set(data)!={'owner_profile_id','family_policy','tables'} or set(data['tables'])-SEED_TABLES.keys():
                raise FamilyError('invalid_planning_migration')
            tables(store)
            with store.db:
                for name,ddl in SCHEMA.items():
                    store.db.execute('CREATE TABLE IF NOT EXISTS '+name+'('+ddl+')')
                for table,columns in SEED_TABLES.items():
                    rows=data['tables'].get(table,[])
                    if any(not isinstance(row,list) or len(row)!=len(columns) for row in rows):
                        raise FamilyError('invalid_planning_migration_rows')
                    store.db.executemany('INSERT INTO '+table+'('+','.join(columns)+') VALUES ('+','.join(['?']*len(columns))+')',rows)
                owner=store.profile(data['owner_profile_id'])
                if owner['role']!='adult':
                    raise FamilyError('invalid_planning_owner')
                for profile in store.profiles():
                    if profile['role']=='adult' and profile['age'] is not None and profile['age']<18:
                        raise FamilyError('invalid_adult_profile')
                store.db.executemany('INSERT INTO settings VALUES(?,?)',[
                    ('owner_profile_id',owner['profile_id']),('owner_key_hash',digest(self.capability)),
                    ('family_policy',encoded(data['family_policy'])),('device_seed_hash',digest(data))])
            self.publish_family(store)
        finally:
            store.close()

    def require_profile(self,expected=None):
        active=self.rpc('active_profile',{})
        if not active or not active.get('profile_id') or expected is not None and active['profile_id']!=expected:
            raise FamilyError('active_speediance_profile_changed')
        return active

    def reader(self,store,pid):
        profile=store.profile(pid)
        active=self.require_profile(pid)
        session_data=self.rpc('speediance_session',{'profile_id':pid})
        identity=(profile['server_type'],profile['app_user_id'])
        if identity!=(active['server_type'],active['app_user_id']) or identity!=(session_data['server_type'],session_data['app_user_id']):
            raise FamilyError('active_speediance_profile_changed')
        client=ProfileApi(WebConfig.download(),AccountSession(*identity,session_data['token']))
        client.operation_guard=lambda:self.require_profile(pid)
        return client

    def policy_and_reviews(self,store):
        state=self.rpc('parent_updates',{})
        if state.get('policy'):
            store.import_family_policy(state['policy'],self.capability)
        if state.get('receipts'):
            store.import_parent_receipts(state['receipts'],self.capability)

    def publish_family(self,store):
        private_file(self.root/'family-profiles.json',encoded(store.device_view()))
        private_file(self.root/'parent-review.json',encoded(store.parent_review(self.capability)))

    def publish_status(self,store):
        requests=request_status(store)
        private_file(self.root/'planning-status.json',encoded({'updated_at_epoch':int(time.time()),
            'chatgpt':{'using_chatgpt_plan':self.rpc('chatgpt_status',{}) is True},'requests':requests}))
        imports=[]
        for row in store.db.execute('SELECT request_id,profile_id,plan_id,source_version,confirmed_version,status,result,error,payload FROM adult_imports ORDER BY updated_at DESC LIMIT 100'):
            value=dict(row)
            value['review']=json.loads(value.pop('payload'))['review']
            value['result']=json.loads(value['result']) if value['result'] else None
            imports.append(value)
        private_file(self.root/'import-status.json',encoded({'updated_at_epoch':int(time.time()),'requests':imports}))

    def refresh_context(self,store,pid,reader=None):
        reader=reader or self.reader_factory(store,pid)
        result=reader.context(today(),include_catalog=True)
        self.require_profile(pid)
        store.sync(pid,result)
        return reader

    def recover(self,store):
        # A process death in a paid request or a manufacturer write stops that dispatch.
        # An explicit review retry will reconcile durable remote markers before writing.
        with store.db:
            store.db.execute("UPDATE workout_requests SET status='blocked' WHERE status='generating'")
            for row in store.db.execute("SELECT request_id,import_key FROM adult_imports WHERE status IN ('queued','importing','booking')").fetchall():
                folder=self.root/'receipts'/row['import_key']
                uncertain=any((folder/name).exists() for name in ('template-attempt.json','calendar-attempt.json'))
                state='needs_reconciliation' if uncertain else 'rejected'
                store.db.execute('UPDATE adult_imports SET status=?,error=?,updated_at=? WHERE request_id=?',
                    (state,'device_process_interrupted',int(time.time()),row['request_id']))

    def diagnostic(self,stage,outcome,began):
        try:
            self.rpc('planning_diagnostic',{'stage':stage,'outcome':outcome,
                'elapsed_ms':int((time.monotonic()-began)*1000)})
        except Exception:
            pass

    def plan(self,store,request):
        pid=request['profile_id']
        self.require_profile(pid)
        if store.profile(pid)['role']!='adult':
            raise FamilyError('child_cloud_generation_disabled')
        verify_generation_authorization(store,request)
        rid=request['request_id']
        previous=store.db.execute('SELECT status FROM workout_requests WHERE request_id=?',(rid,)).fetchone()
        if previous:
            # After a process interruption a previous model request is never repeated.
            return
        store.import_workout_requests([request],self.capability)
        with store.db:
            store.db.execute("UPDATE workout_requests SET status='generating' WHERE request_id=?",(rid,))
        self.publish_status(store)
        began=time.monotonic()
        try:
            reader=self.refresh_context(store,pid)
            plan=generate(store,rid,OnDeviceModel(self.rpc),self.capability,
                refresh_after_inference=lambda:self.refresh_context(store,pid,reader),defer_ready=True)
            try:
                refresh_weights(store,pid,plan['plan_id'],plan['version'],reader)
            except (ApiReadError,FamilyError,OSError,TimeoutError):
                # The review still requires confirmed configuration for import.
                pass
            self.require_profile(pid)
            with store.db:
                store.db.execute("UPDATE workout_requests SET status='draft_ready' WHERE request_id=?",(rid,))
            self.diagnostic('draft_pipeline','ok',began)
        except Exception:
            self.diagnostic('draft_pipeline','blocked',began)
            with store.db:
                store.db.execute("UPDATE workout_requests SET status='blocked' WHERE request_id=?",(rid,))
            raise

    def transfer(self,store,envelope):
        claim=json.loads(envelope['payload'])
        request=claim['request']
        pid=request['review']['profile_id']
        self.require_profile(pid)
        accept(store,[envelope],self.capability)
        if 'reconcile_of' in request:
            rid=request['reconcile_of']
        else:
            rid=request['request_id']
            key=digest({k:v for k,v in request.items() if k!='request_id'})
            existing=store.db.execute('SELECT request_id FROM adult_imports WHERE import_key=?',(key,)).fetchone()
            if existing:rid=existing[0]
        current=store.db.execute('SELECT status FROM adult_imports WHERE request_id=?',(rid,)).fetchone()
        if current and current[0]=='queued':
            self.publish_status(store)
            began=time.monotonic()
            try:
                result=run(self.db,None,None,self.capability,rid,root=self.root/'receipts',active_profile_id=pid,
                           store_factory=self.open_store,reader_factory=self.reader_factory,on_stage=lambda:self.publish_status(store))
                self.diagnostic('calendar_pipeline','ok' if result.get('calendar_verified') is True else 'blocked',began)
                return result
            except Exception:
                self.diagnostic('calendar_pipeline','blocked',began)
                raise
        return {'import_completed':False}

    def run(self,operation,data,*,recover=False):
        if operation=='initialize':
            self.initialize(data)
            return {}
        store=self.open_store(self.db)
        try:
            store._owner(self.capability)
            tables(store)
            if recover:self.recover(store)
            active=self.require_profile()
            match=store.profile(active['profile_id'])
            if (match['server_type'],match['app_user_id'])!=(active['server_type'],active['app_user_id']):
                raise FamilyError('active_speediance_profile_changed')
            stamp=int(time.time());prior=self.root/'active-profile.json'
            previous=json.loads(prior.read_text()).get('profile_id') if prior.is_file() else None
            private_file(self.root/'active-profile.json',encoded({**active,'role':match['role'],'status':'bound',
                         'observed_at_epoch':stamp,'expires_at_epoch':stamp+18}))
            if operation=='status' and previous==match['profile_id']:
                return {}
            if operation=='status':operation='sync'
            self.policy_and_reviews(store)
            if operation=='sync':
                self.refresh_context(store,match['profile_id'])
            elif operation=='draft':
                self.plan(store,data)
            elif operation=='import':
                return self.transfer(store,data)
            else:
                raise FamilyError('unsupported_planning_operation')
            return {}
        finally:
            try:
                self.publish_status(store)
                if operation!='status':
                    self.publish_family(store)
            finally:
                store.close()


def run_android(encoded_input):
    import _companion_android
    def rpc(operation,payload):
        response=json.loads(_companion_android.request(encoded({'op':operation,'data':payload}).encode()))
        if not response.get('ok'):
            raise FamilyError(response.get('error','device_planning_unavailable'))
        return response['result']
    try:
        job=json.loads(encoded_input)
        result=DevicePlanner(job['root'],rpc).run(job['op'],job['data'],recover=job.get('recover') is True)
        return encoded({'ok':True,'result':result}).encode()
    except Exception as error:
        # Keep account identifiers, clinical notes and endpoint response bodies out of logs.
        safe=str(error) if isinstance(error,FamilyError) and str(error).replace('_','').isalnum() and len(str(error))<95 else 'device_planning_unavailable'
        return encoded({'ok':False,'error':safe}).encode()
