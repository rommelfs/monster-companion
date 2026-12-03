#!/usr/bin/env python3
"""Account-bound historical load references for drafts. No defaults or equipment writes.

Gym 3.14.01 history DTO field_1b is weight (serializer 0x2cc65cc).
The strength/plate=1 display at 0x1ebe1e8 formats that value without unit
conversion and labels it kg at 0x1ebe21c. Template POST uses a different unit.
Historical values are draft references, never approvals or load activation.
"""
from datetime import date,datetime,timedelta,timezone
from decimal import Decimal,InvalidOperation
import json
from family_planner import FamilyError,encoded,now_iso,parse_time
from speediance_api import ApiReadError


def number(value):
    if type(value) not in (int,float):raise ApiReadError('Invalid historical numeric value')
    try:d=Decimal(str(value))
    except InvalidOperation:raise ApiReadError('Invalid historical load') from None
    if not d.is_finite() or not 0<=d<=220:raise ApiReadError('Historical load out of range')
    return float(d)


def project(data,requested,*,today=None):
    today=today or datetime.now(timezone.utc).date()
    if not isinstance(data,dict) or not isinstance(data.get('actionGroupHistoryList'),list):raise ApiReadError('Unknown action history shape')
    result={};requested=set(requested)
    for group in data['actionGroupHistoryList']:
        if not isinstance(group,dict):raise ApiReadError('Invalid history group')
        gid=group.get('actionLibraryGroupId');rows=group.get('records')
        if type(gid) is not int or gid not in requested or gid in result or not isinstance(rows,list) or len(rows)>500:raise ApiReadError('Unexpected or duplicate history group')
        clean=[];seen=set()
        for row in rows:
            if not isinstance(row,dict):raise ApiReadError('Invalid historical record')
            stamp=row.get('startTime');day=row.get('trainingDate')
            try:
                parsed=date.fromisoformat(day);dt=datetime.strptime(stamp,'%Y-%m-%d %H:%M:%S')
                # The native response can group a shortly-after-midnight start
                # under the previous training day. Keep both source fields;
                # do not invent a timezone or reject a valid adjacent day.
                if parsed.isoformat()!=day or abs((dt.date()-parsed).days)>1 or parsed>today or dt.date()>today:raise ValueError()
            except (TypeError,ValueError):raise ApiReadError('Invalid historical training date') from None
            if stamp in seen:raise ApiReadError('Ambiguous historical record identity')
            seen.add(stamp)
            if any(type(row.get(k)) is not int for k in ('isBarbell','countType','setCount')):raise ApiReadError('Missing history configuration')
            sets=row.get('setDetails')
            if not isinstance(sets,list) or not 0<=len(sets)<=100 or row['setCount']!=len(sets):raise ApiReadError('Incomplete historical sets')
            output=[];indexes=set()
            for item in sets:
                if not isinstance(item,dict) or any(type(item.get(k)) is not int for k in ('index','sportMode','completionMethod','finishCount','targetCount')) or (item.get('isMixLoad') is not None and type(item['isMixLoad']) is not int):raise ApiReadError('Invalid historical set')
                index=item['index']
                if index<0 or index in indexes or item['finishCount']<0 or item['targetCount']<0:raise ApiReadError('Ambiguous historical set')
                indexes.add(index);weight=item.get('weight')
                output.append({**{k:item[k] for k in ('index','sportMode','completionMethod','finishCount','targetCount')},'isMixLoad':item.get('isMixLoad'),'weight':None if weight is None else number(weight)})
            if indexes!=set(range(len(sets))):raise ApiReadError('Historical set order incomplete')
            clean.append({**{k:row[k] for k in ('isBarbell','countType')},'plate':row.get('plate'),'date':day,'start_time':stamp,'sets':sorted(output,key=lambda s:s['index'])})
        result[gid]=sorted(clean,key=lambda r:r['start_time'],reverse=True)
    if set(result)!=requested:raise ApiReadError('Incomplete requested history groups')
    return result


def reference(exercise,group,records):
    result={'status':'confirmation_required','weight_kg':None,'source':'none','source_date':None,
            'requires_confirmation':True,'reason':'no_matching_history','source_sets':[],
            'side_count':2 if group.get('isLeftRight')==1 else 1 if group.get('isLeftRight')==0 else None}
    if group.get('id')!=exercise['movement_id']:raise ApiReadError('Movement group mismatch')
    if group.get('isUseDevice')==0:
        return {**result,'status':'not_required','requires_confirmation':False,'reason':'no_device_load'}
    if group.get('isUseDevice')!=1:return {**result,'reason':'equipment_metadata_unknown'}
    for record in records:
        if any(record.get(k)!=group.get(k) for k in ('isBarbell','countType','plate')):continue
        # Only the native, verified plain-weight kg branch. Other resistance modes
        # cannot be silently reinterpreted as a standard cable load.
        valid=[s for s in record['sets'] if s['sportMode']==1 and s['isMixLoad']==0 and s['completionMethod'] in (0,1)
               and s['weight'] is not None and s['weight']>0 and s['targetCount']>0 and s['finishCount']>=s['targetCount']]
        if group.get('plate')!='1':return {**result,'reason':'unsupported_equipment_metric'}
        if group.get('isLeftRight')==1:
            by_index={s['index']:s for s in valid}
            pairs=[(by_index[i],by_index[i+1]) for i in sorted(by_index) if i%2==0 and i+1 in by_index]
            if not pairs:continue
            chosen=list(pairs[-1])
            if chosen[0]['weight']!=chosen[1]['weight']:return {**result,'reason':'asymmetric_history_requires_side_confirmation','source_date':record['date']}
        elif group.get('isLeftRight')==0 and valid:chosen=[valid[-1]]
        else:continue
        # Repetition/time, unilateral grouping and barbell metadata remain visible.
        # Never extrapolate, choose a maximum, invent progression or approve a load.
        return {**result,'status':'history_reference','weight_kg':chosen[-1]['weight'],'source':'speediance_completed_set',
                'source_date':record['date'],'source_sets':[s['index']+1 for s in chosen],
                'reason':'last_completed_set_pair' if len(chosen)==2 else 'last_completed_set',
                'sport_mode':1,'is_barbell':record['isBarbell'],'count_type':record['countType'],
                'source_completion_method':chosen[-1]['completionMethod'],'source_target_count':chosen[-1]['targetCount'],
                'target_dosage_changed':chosen[-1]['completionMethod']!=(0 if 'duration_seconds' in exercise else 1)
                    or chosen[-1]['targetCount']!=exercise.get('duration_seconds',exercise.get('repetitions')),
                'scope':'native_speediance_group_value'}
    if records:result['reason']='no_completed_compatible_set'
    return result


def table_exists(store):
    return bool(store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='plan_weight_history'").fetchone())


def current(store,profile_id,plan):
    if not table_exists(store):return None
    row=store.db.execute('SELECT data FROM plan_weight_history WHERE profile_id=? AND plan_id=? AND version=?',(profile_id,plan['plan_id'],plan['version'])).fetchone()
    if not row:return None
    data=json.loads(row[0])
    if data['content_hash']!=plan['content_hash'] or data['constraints_hash']!=plan['constraints_hash'] or plan['conflicts']:return None
    age=datetime.now(timezone.utc)-parse_time(data['fetched_at'])
    if age>timedelta(hours=24) or age<-timedelta(minutes=5):return None
    return data


def refresh(store,profile_id,plan_id,version,reader):
    profile=store.profile(profile_id);plan=store.plan(profile_id,plan_id,version)
    if profile['role']=='child' and not plan['selectable']:raise FamilyError('Child historical loads require parent-approved plan')
    if plan['conflicts']:raise FamilyError('Restrictions block historical load transfer')
    if (profile['server_type'],profile['app_user_id'])!=(reader.session.server_type,reader.session.app_user_id):raise FamilyError('History account does not match profile')
    reader.verify_account()
    exercises=plan['content']['exercises'];ids=list(dict.fromkeys(e['movement_id'] for e in exercises));groups={};history={};unavailable=set()
    for offset in range(0,len(ids),16):
        chunk=ids[offset:offset+16];rows=reader.get('/app/actionLibraryGroup/list',{'ids':','.join(map(str,chunk))})['data']
        if not isinstance(rows,list) or len(rows)!=len(chunk) or {r.get('id') for r in rows}!=set(chunk):raise ApiReadError('Incomplete load metadata')
        groups.update({r['id']:r for r in rows})
        weighted=[key for key in chunk if groups[key].get('isUseDevice')==1]
        # Live comparison: CSV multi-group calls can return empty records for
        # later groups depending on order. Never infer absence from that form.
        for gid in weighted:
            try:records=project(reader.get('/app/report/userActionTrainingHistory',{'actionLibraryGroupIdList':str(gid)})['data'],[gid])
            except ApiReadError:
                unavailable.add(gid);continue
            history.update(records);cache_groups(store,profile_id,records)
    loads=[]
    for i,e in enumerate(exercises,1):
        # Match the exact detail configuration used by the native importer;
        # the list projection can omit flags for exercises without cable load.
        detail=reader.get('/app/actionLibraryGroup/'+str(e['movement_id']))['data']
        if not isinstance(detail,dict) or detail.get('id')!=e['movement_id']:raise ApiReadError('Incomplete native configuration')
        groups[e['movement_id']]=detail
        value=reference(e,groups[e['movement_id']],history.get(e['movement_id'],[]))
        if e['movement_id'] in unavailable:value['reason']='history_unavailable'
        from native_import import configuration
        loads.append({'position':i,**value,'configuration':configuration(groups[e['movement_id']])})
    result={'schema_version':1,'content_hash':plan['content_hash'],'constraints_hash':plan['constraints_hash'],'fetched_at':now_iso(),
            'loads':loads}
    # Revalidate after the network round trip; never bind returned data to a changed draft.
    checked=store.plan(profile_id,plan_id,version)
    if checked['content_hash']!=plan['content_hash'] or checked['constraints_hash']!=plan['constraints_hash'] or checked['conflicts']:raise FamilyError('Plan changed while reading historical loads')
    with store.db:
        store.db.execute('CREATE TABLE IF NOT EXISTS plan_weight_history(profile_id TEXT NOT NULL,plan_id TEXT NOT NULL,version INTEGER NOT NULL,data TEXT NOT NULL,PRIMARY KEY(profile_id,plan_id,version))')
        store.db.execute('INSERT INTO plan_weight_history VALUES(?,?,?,?) ON CONFLICT(profile_id,plan_id,version) DO UPDATE SET data=excluded.data',(profile_id,plan_id,version,encoded(result)))
    return result


def refresh_device(store,profile_id,plan_id,version,adb,serial):
    return refresh(store,profile_id,plan_id,version,device_reader(store,profile_id,adb,serial))


def device_reader(store,profile_id,adb,serial):
    from speediance_api import load_device_sessions,WebConfig,ProfileApi
    profile=store.profile(profile_id);sessions,_=load_device_sessions(adb,serial)
    matches=[s for s in sessions if(s.server_type,s.app_user_id)==(profile['server_type'],profile['app_user_id'])]
    if len(matches)!=1:raise ApiReadError('Exact history account session unavailable')
    return ProfileApi(WebConfig.download(),matches[0])


def known_groups(store,profile_id):
    if not store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='group_weight_history'").fetchone():return {}
    if 'verified_single' not in {r[1] for r in store.db.execute('PRAGMA table_info(group_weight_history)')}:return {}
    result={}
    for row in store.db.execute('SELECT group_id,data,fetched_at FROM group_weight_history WHERE profile_id=? AND verified_single=1',(profile_id,)):
        age=datetime.now(timezone.utc)-parse_time(row[2])
        if age>timedelta(hours=24) or age<-timedelta(minutes=5):continue
        records=json.loads(row[1])
        if records and any(s['finishCount']>=s['targetCount']>0 for r in records for s in r['sets']):result[row[0]]=records[0]['date']
    return result


def cache_groups(store,profile_id,records):
    with store.db:
        store.db.execute('CREATE TABLE IF NOT EXISTS group_weight_history(profile_id TEXT NOT NULL,group_id INTEGER NOT NULL,data TEXT NOT NULL,fetched_at TEXT NOT NULL,verified_single INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(profile_id,group_id))')
        if 'verified_single' not in {r[1] for r in store.db.execute('PRAGMA table_info(group_weight_history)')}:
            store.db.execute('ALTER TABLE group_weight_history ADD COLUMN verified_single INTEGER NOT NULL DEFAULT 0')
        for gid,items in records.items():
            store.db.execute('INSERT INTO group_weight_history(profile_id,group_id,data,fetched_at,verified_single) VALUES(?,?,?,?,1) ON CONFLICT(profile_id,group_id) DO UPDATE SET data=excluded.data,fetched_at=excluded.fetched_at,verified_single=1',(profile_id,gid,encoded(items),now_iso()))


def refresh_candidates(store,profile_id,options,reader):
    """Read only eligible adult candidates; weights stay out of the model input."""
    from chatgpt_planner import candidate_pool
    profile=store.profile(profile_id);ctx=store.context(profile_id)
    if profile['role']!='adult' or ctx['blocking_reasons']:raise FamilyError('Eligible adult context required')
    if (profile['server_type'],profile['app_user_id'])!=(reader.session.server_type,reader.session.app_user_id):raise FamilyError('History account does not match profile')
    # Bounded discovery is separate from the complete selected-plan lookup.
    # Query only singles; cached CSV absences are deliberately untrusted.
    reader.verify_account();pool=candidate_pool(store,ctx,options,limit=1200);ids=[e['movement_id'] for e in pool];all_records={}
    checked=set()
    if store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='group_weight_history'").fetchone() and 'verified_single' in {r[1] for r in store.db.execute('PRAGMA table_info(group_weight_history)')}:
        for row in store.db.execute('SELECT group_id,fetched_at FROM group_weight_history WHERE profile_id=? AND verified_single=1',(profile_id,)):
            age=datetime.now(timezone.utc)-parse_time(row[1])
            if -timedelta(minutes=5)<=age<=timedelta(hours=24):checked.add(row[0])
    # Leave request budget for account checks and the final selected exercises.
    ids=[gid for gid in ids if gid not in checked][:32]
    for gid in ids:
        try:all_records.update(project(reader.get('/app/report/userActionTrainingHistory',{'actionLibraryGroupIdList':str(gid)})['data'],[gid]))
        except ApiReadError:continue
    if store.context(profile_id)['constraints_hash']!=ctx['constraints_hash']:raise FamilyError('Restrictions changed while reading candidate history')
    cache_groups(store,profile_id,all_records)
    return {'candidates_read':len(ids),'groups_with_records':sum(bool(x) for x in all_records.values()),'discovery_complete':False}
