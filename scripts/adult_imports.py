"""Authenticated adult review -> immutable confirmed version -> template -> calendar.

No model approval, child import, training start or equipment operation is provided.
"""
import base64
import copy
from datetime import date,datetime,timedelta
import hashlib
import hmac
import json
from pathlib import Path
import time
import uuid
import re
from zoneinfo import ZoneInfo
from family_planner import FamilyError,FamilyStore,encoded,digest,now_iso,clean_plan,private_file
from native_import import kg,configuration,build,create,accessory_ids

ACTIVE=('queued','importing','booking','needs_reconciliation')


def tables(store):
    with store.db:
        store.db.execute('CREATE TABLE IF NOT EXISTS adult_imports(request_id TEXT PRIMARY KEY,import_key TEXT UNIQUE,profile_id TEXT,plan_id TEXT,source_version INTEGER,payload TEXT,status TEXT,confirmed_version INTEGER,result TEXT,error TEXT,updated_at INTEGER)')
        store.db.execute('CREATE TABLE IF NOT EXISTS adult_import_actions(request_id TEXT PRIMARY KEY,payload TEXT)')


def review(store,pid,plan_id,version):
    from history_weights import current
    profile=store.profile(pid);plan=store.plan(pid,plan_id,version);history=current(store,pid,plan)
    loads=history['loads'] if history else []
    eligible=profile['role']=='adult' and not plan['conflicts'] and len(loads)==len(plan['content']['exercises'])
    configs=[]
    for e,load in zip(plan['content']['exercises'],loads):
        config=load.get('configuration');configs.append(config)
        eligible=eligible and isinstance(config,dict) and type(config.get('isUseDevice')) is int and config['isUseDevice'] in (0,1) and config.get('isLeftRight') in (0,1)
        if isinstance(config,dict):
            try:accessory_ids(config.get('accessories'))
            except FamilyError:eligible=False
            if config.get('isUseDevice')==1:eligible=eligible and config.get('plate')=='1'
    return {'profile_id':pid,'plan_id':plan_id,'version':version,'content_hash':plan['content_hash'],'constraints_hash':plan['constraints_hash'],
            'configuration_hash':digest(configs),'eligible':bool(eligible),'role':profile['role']}


def status(store,pid,plan_id,version):
    if not store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='adult_imports'").fetchone():return None
    row=store.db.execute('SELECT request_id,status,confirmed_version,result,error FROM adult_imports WHERE profile_id=? AND plan_id=? AND (source_version=? OR confirmed_version=?) ORDER BY updated_at DESC,rowid DESC LIMIT 1',(pid,plan_id,version,version)).fetchone()
    if not row:return None
    return {'request_id':row['request_id'],'status':row['status'],'confirmed_version':row['confirmed_version'],
            'result':json.loads(row['result']) if row['result'] else None,'error':row['error']}


def accept(store,envelopes,capability):
    store._owner(capability);tables(store)
    if not isinstance(envelopes,list) or len(envelopes)>500:raise FamilyError('invalid_import_batch')
    device=store._parent_device();count=0
    for envelope in envelopes:
        if not isinstance(envelope,dict) or set(envelope)!={'payload','mac'} or not isinstance(envelope['payload'],str):raise FamilyError('invalid_import_authorization')
        expected=hmac.new(base64.b64decode(device['secret']),envelope['payload'].encode(),hashlib.sha256).hexdigest()
        if not isinstance(envelope['mac'],str) or not hmac.compare_digest(expected,envelope['mac']):raise FamilyError('invalid_import_authorization')
        claim=json.loads(envelope['payload'])
        if not isinstance(claim,dict) or set(claim)!={'purpose','device_id','request','issued_at_epoch','expires_at_epoch'} or claim['purpose']!='adult_plan_import' or claim['device_id']!=device['device_id']:raise FamilyError('invalid_import_authorization')
        req=claim['request'];rid=req.get('request_id') if isinstance(req,dict) else None
        try:
            if str(uuid.UUID(rid))!=rid:raise ValueError()
        except (ValueError,TypeError,AttributeError):raise FamilyError('invalid_import_request_id') from None
        old=store.db.execute('SELECT payload FROM adult_imports WHERE request_id=? UNION ALL SELECT payload FROM adult_import_actions WHERE request_id=?',(rid,rid)).fetchone()
        if old:
            if old['payload']!=encoded(req):raise FamilyError('import_request_changed')
            continue
        try:
            now=int(time.time());issued=claim['issued_at_epoch'];expiry=claim['expires_at_epoch']
            if type(issued) is not int or type(expiry) is not int or issued>now+300 or not issued<expiry<=issued+86400 or expiry<=now:raise FamilyError('import_authorization_expired')
            if 'reconcile_of' in req:
                original=store.db.execute('SELECT payload,status FROM adult_imports WHERE request_id=?',(req['reconcile_of'],)).fetchone()
                if original is None:raise FamilyError('unknown_import_request')
                before=json.loads(original['payload']);after={k:v for k,v in req.items() if k!='reconcile_of'}
                if {k:v for k,v in before.items() if k!='request_id'}!={k:v for k,v in after.items() if k!='request_id'}:raise FamilyError('import_request_changed')
                with store.db:
                    store.db.execute('INSERT INTO adult_import_actions VALUES(?,?)',(rid,encoded(req)))
                    if original['status']=='needs_reconciliation':store.db.execute('UPDATE adult_imports SET status=?,updated_at=? WHERE request_id=?',('queued',now,req['reconcile_of']))
                continue
            if set(req)!={'request_id','review','weights','date','reviewed'} or req['reviewed'] is not True:raise FamilyError('explicit_import_review_required')
            src=req['review']
            if not isinstance(src,dict) or set(src)!={'profile_id','plan_id','version','content_hash','constraints_hash','configuration_hash','eligible','role'}:raise FamilyError('invalid_import_review')
            if type(src['version']) is not int:raise FamilyError('invalid_import_review')
            if any(not isinstance(src[k],str) for k in ('profile_id','plan_id','content_hash','constraints_hash','configuration_hash')):raise FamilyError('invalid_import_review')
            if any(not re.fullmatch('[a-f0-9]{64}',src[k]) for k in ('content_hash','constraints_hash','configuration_hash')):raise FamilyError('invalid_import_review')
            current=review(store,src['profile_id'],src['plan_id'],src['version'])
            if current!=src or not current['eligible'] or current['role']!='adult':raise FamilyError('import_review_outdated')
            imported=store.db.execute("SELECT payload FROM adult_imports WHERE profile_id=? AND plan_id=? AND confirmed_version=? AND status='completed'",(src['profile_id'],src['plan_id'],src['version'])).fetchall()
            if any(json.loads(r['payload'])['date']==req['date'] for r in imported):continue
            try:day=date.fromisoformat(req['date']);today=datetime.now(ZoneInfo('Europe/Berlin')).date()
            except (ValueError,TypeError):raise FamilyError('invalid_import_date') from None
            if day.isoformat()!=req['date'] or not today<=day<=today+timedelta(days=365):raise FamilyError('invalid_import_date')
            from history_weights import current as historical
            plan=store.plan(src['profile_id'],src['plan_id'],src['version']);loads=historical(store,src['profile_id'],plan)['loads']
            wanted={str(i) for i,l in enumerate(loads,1) if l['configuration']['isUseDevice']==1}
            if not isinstance(req['weights'],dict) or set(req['weights'])!=wanted:raise FamilyError('weight_confirmation_required')
            for value in req['weights'].values():kg(value)
            key=digest({k:v for k,v in req.items() if k!='request_id'})
            existing=store.db.execute('SELECT request_id,status FROM adult_imports WHERE import_key=?',(key,)).fetchone()
            if existing:
                if existing['status']=='rejected':
                    with store.db:
                        store.db.execute('INSERT INTO adult_import_actions VALUES(?,?)',(rid,encoded(req)))
                        store.db.execute("UPDATE adult_imports SET status='queued',error=NULL,updated_at=? WHERE request_id=?",(now,existing['request_id']))
                continue
            with store.db:
                store.db.execute('INSERT INTO adult_imports VALUES(?,?,?,?,?,?,?,?,?,?,?)',(rid,key,src['profile_id'],src['plan_id'],src['version'],encoded(req),'queued',None,None,None,now))
            count+=1
        except FamilyError as error:
            src=req.get('review',{}) if isinstance(req,dict) else {}
            if not isinstance(src,dict):src={}
            with store.db:
                store.db.execute('INSERT INTO adult_imports VALUES(?,?,?,?,?,?,?,?,?,?,?)',
                    (rid,digest({'rejected':rid}),src.get('profile_id') if isinstance(src.get('profile_id'),str) else '',src.get('plan_id') if isinstance(src.get('plan_id'),str) else '',src.get('version') if type(src.get('version')) is int else 0,encoded(req),'rejected',None,None,str(error)[:120],int(time.time())))

    return count


def run(db_path,adb_path,serial,capability,rid,root=Path('diagnostics/imports/automatic'),*,active_profile_id=None,
        store_factory=FamilyStore,reader_factory=None,on_stage=None):
    from history_weights import device_reader,current as historical
    from calendar_delivery import prepare as calendar_intent,book_once
    store=store_factory(db_path);tables(store)
    def stage(value,**fields):
        columns=['status=?','updated_at=?'];values=[value,int(time.time())]
        for k,v in fields.items():columns.append(k+'=?');values.append(v)
        with store.db:store.db.execute('UPDATE adult_imports SET '+','.join(columns)+' WHERE request_id=?',(*values,rid))
        if on_stage is not None:on_stage()
    try:
        store._owner(capability);row=store.db.execute('SELECT * FROM adult_imports WHERE request_id=?',(rid,)).fetchone()
        if not row:raise FamilyError('unknown_import_request')
        if row['status']=='completed':return {'import_completed':True,'reused':True}
        if row['status']=='rejected':return {'import_completed':False,'error':row['error'],'training_started':False}
        if active_profile_id is not None and row['profile_id']!=active_profile_id:raise FamilyError('active_speediance_profile_changed')
        req=json.loads(row['payload']);src=req['review'];pid=src['profile_id'];source=store.plan(pid,src['plan_id'],src['version'])
        if source['content_hash']!=src['content_hash'] or store.profile(pid)['role']!='adult':raise FamilyError('import_review_outdated')
        stage('importing')
        reader=reader_factory(store,pid) if reader_factory else device_reader(store,pid,adb_path,serial)
        store.sync(pid,reader.context(req['date'],include_catalog=True))
        source=store.plan(pid,src['plan_id'],src['version'])
        if source['constraints_hash']!=src['constraints_hash'] or source['conflicts']:raise FamilyError('import_profile_changed')
        groups={e['movement_id']:reader.get('/app/actionLibraryGroup/'+str(e['movement_id']))['data'] for e in source['content']['exercises']}
        if digest([configuration(groups[e['movement_id']]) for e in source['content']['exercises']])!=src['configuration_hash']:raise FamilyError('import_configuration_changed')
        name='MC60 '+req['date'].replace('-','')+' '+row['import_key'][:12]
        folder=Path(root)/row['import_key']
        past=date.fromisoformat(req['date'])<datetime.now(ZoneInfo('Europe/Berlin')).date()
        if past and not (folder/'template-attempt.json').exists():raise FamilyError('import_date_expired')
        body=build(source['content'],groups,req['weights'],name)
        version=row['confirmed_version']
        if version is None:
            content=copy.deepcopy(source['content'])
            for i,e in enumerate(content['exercises'],1):
                if str(i) in req['weights']:e['weight_kg']=kg(req['weights'][str(i)])
                else:e.pop('weight_kg',None)
            content=clean_plan(content,'adult');history=historical(store,pid,source)
            with store.db:
                store.db.execute('BEGIN IMMEDIATE')
                checked=store.plan(pid,src['plan_id'],src['version'])
                if checked['content_hash']!=src['content_hash'] or checked['constraints_hash']!=src['constraints_hash'] or checked['conflicts']:raise FamilyError('import_review_outdated')
                version=store.db.execute('SELECT MAX(version)+1 FROM plans WHERE plan_id=?',(src['plan_id'],)).fetchone()[0]
                store.db.execute('INSERT INTO plans VALUES(?,?,?,?,?,?,?,?,?)',(src['plan_id'],version,pid,encoded(content),digest(content),'approved',now_iso(),now_iso(),src['constraints_hash']))
                store.db.execute('UPDATE adult_imports SET confirmed_version=? WHERE request_id=?',(version,rid))
                if history:
                    confirmed=copy.deepcopy(history);confirmed.update(content_hash=digest(content),fetched_at=now_iso())
                    for i,load in enumerate(confirmed['loads'],1):
                        if str(i) in req['weights']:load.update(status='confirmed',weight_kg=kg(req['weights'][str(i)]),requires_confirmation=False,source='explicit_device_review')
                    store.db.execute('INSERT INTO plan_weight_history VALUES(?,?,?,?)',(pid,src['plan_id'],version,encoded(confirmed)))
        plan=store.plan(pid,src['plan_id'],version)
        folder=Path(root)/row['import_key'];folder.mkdir(mode=0o700,parents=True,exist_ok=True)
        expected,native=create(reader,body,plan['content'],folder/'template-attempt.json',groups=groups)
        proof={'import_verified':True,'loads_confirmed':True,'target_account':{'server_type':store.profile(pid)['server_type'],'app_user_id':store.profile(pid)['app_user_id']},
               'content_hash':plan['content_hash'],'constraints_hash':plan['constraints_hash'],'template':expected}
        private_file(folder/'template-proof.json',encoded(proof));stage('booking')
        intent=calendar_intent(store,pid,src['plan_id'],version,req['date'],capability)
        booked=book_once(store,intent,proof,reader,folder/'calendar-attempt.json',capability,allow_create=not past)
        guard=getattr(reader,'operation_guard',None)
        if callable(guard):guard()
        result={'template_name':expected['name'],'reservation_verified':True,'date':req['date'],'native_duration_minutes':native['durationMinute'],'confirmed_version':version,'verified_at_epoch':int(time.time()),'training_started':False}
        stage('completed',result=encoded(result),error=None)
        if store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='ai_drafts'").fetchone():
            with store.db:store.db.execute('UPDATE ai_drafts SET version=? WHERE plan_id=? AND version=?',(version,src['plan_id'],src['version']))
        return {'import_completed':True,'calendar_verified':True,'training_started':False}
    except Exception as error:
        code=str(error) if isinstance(error,FamilyError) else 'import_connection_or_readback_failed'
        # A durable marker may already represent a successful server write.
        # The next explicit reconciliation reads before sending anything.
        uncertain='folder' in locals() and ((folder/'template-attempt.json').exists() or (folder/'calendar-attempt.json').exists())
        if uncertain and not (folder/'calendar-attempt.json').exists():
            try:
                result=json.loads((folder/'template-attempt.json').read_text())
                if type(result.get('response_code')) is int and result['response_code']!=0:uncertain=False
            except (OSError,ValueError):pass
        stage('needs_reconciliation' if uncertain else 'rejected',error=code if len(code)<120 else 'import_failed')
        return {'import_completed':False,'error':code if len(code)<120 else 'import_failed','training_started':False}
    finally:store.close()
