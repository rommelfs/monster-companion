#!/usr/bin/env python3
"""Scoped owner template update and booking. No equipment, training-start or motor routes.

Uses a native-editor-created template as the source of personal load/mode parameters.
A local timing plan cannot manufacture weights, movement variants or account bindings.
"""
import json
from pathlib import Path
import secrets
import time
import urllib.parse
import urllib.request
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
import copy
from speediance_api import ApiReadError

UPDATE='/app/v2/customTrainingTemplate'
BOOK='/app/templateReservation'
ROOT_FIELDS=('code','coverImg','coverImg2','id','bgColor','templateSort','name','totalCapacity','templateType','deviceType','aiCoachId')
ACTION_FIELDS=('actionLibraryId','breakTime2','capacity','setsAndReps','weights','level','sportMode','selectCompletionMethod',
               'leftRight','counterweight2','percent1rmStr','springGroupList','templatePresetId','trainingMethodId',
               'superGroupId','roundIndex','elementType','aiTrainingSection')


def fail(reason):raise ApiReadError(reason)


def csv(value):
    if value is None or value=='':return []
    if not isinstance(value,str):fail('Native per-set field is not CSV')
    return value.split(',')


def timing_patch(content,native,owner_id,*,allow_editor_defaults=False):
    if native.get('createUserId')!=owner_id or not str(native.get('name','')).startswith('MC60 '):fail('Not the owner marked import template')
    if native.get('deviceType')!=1:fail('Unsupported device')
    source=native.get('actionLibraryList');requested=content.get('exercises')
    if not isinstance(source,list) or not isinstance(requested,list) or len(source)!=len(requested):fail('Exercise count changed')
    if not allow_editor_defaults and any(row.get('isUseDevice')==1 for row in source):
        fail('Editor defaults are not historical loads; confirm draft weights before template transfer')
    if [x.get('groupId') for x in source]!=[x.get('movement_id') for x in requested]:fail('Exercise order/group mismatch')
    result={k:native.get(k) for k in ROOT_FIELDS};result['totalCapacity']=0;rows=[];mapping=[]
    for index,(exercise,row) in enumerate(zip(requested,source),1):
        seconds=exercise.get('duration_seconds');sets=exercise.get('sets');rest=exercise.get('rest_seconds')
        if type(seconds) is not int or seconds<10 or 'repetitions' in exercise or type(sets) is not int or not 1<=sets<=6 or type(rest) is not int or not 0<=rest<=180:fail('Only fully timed bounded sets are supported')
        sides=csv(row.get('leftRight'))
        if not sides or not set(sides)<={'0','1','2'} or ('0' in sides and len(set(sides))!=1):fail('Unverified side format')
        pair=list(dict.fromkeys(sides))
        if pair not in (['0'],['1','2'],['2','1']):fail('Unverified side pair')
        if seconds%len(pair):fail('Duration cannot be split equally across sides')
        count=len(sides);target={k:row.get(k) for k in ACTION_FIELDS}
        if type(target['actionLibraryId']) is not int or target['actionLibraryId']<=0:fail('Missing native variant ID')
        positions=[sides.index(side) for _ in range(sets) for side in pair]
        for field in ('weights','level','sportMode','counterweight2','percent1rmStr'):
            values=csv(row.get(field))
            if not values:
                if field in ('weights','sportMode') and row.get('isUseDevice')==1:fail('Personal native load parameters missing')
                continue
            if len(values)!=count:fail('Native per-set field lengths differ')
            target[field]=','.join(values[p] for p in positions)
        target['setsAndReps']=','.join(str(seconds//len(pair)) for _ in positions)
        target['leftRight']=','.join(side for _ in range(sets) for side in pair)
        target['breakTime2']=','.join(str(rest if side_index==len(pair)-1 else 0) for _ in range(sets) for side_index in range(len(pair)))
        # Native TrainingCompleteType.time is 0; timingCounts supports explicit per-set 0/1.
        target['selectCompletionMethod']=','.join('0' for _ in positions)
        target['capacity']=0;target['templatePresetId']=-1
        rows.append(target);mapping.append({'position':index,'phase':exercise['phase'],'logical_sets':sets,'native_set_rows':len(positions),
                                           'seconds_per_logical_set':seconds,'side_policy':'split_time_equally; pause_after_pair',
                                           'load_source':'native_editor_defaults' if row.get('isUseDevice')==1 else 'no_device_load',
                                           'training_history_verified':False})
    result['actionLibraryList']=rows
    return result,mapping


def numeric_csv(value):
    try:
        values=[Decimal(x) for x in csv(value)]
        if not all(x.is_finite() for x in values):fail('Nonfinite native set value')
        return values
    except InvalidOperation:fail('Invalid native numeric set value')


def compare_template(body,observed,*,previous_version=None):
    errors=[]
    for key in ('code','name','deviceType'):
        if body.get(key)!=observed.get(key):errors.append(key)
    # Native editor POST keeps the code but creates a new revision ID.
    if previous_version is None:
        if body.get('id')!=observed.get('id'):errors.append('id')
    elif type(previous_version) is not int or type(observed.get('version')) is not int or observed['version']!=previous_version+1 or type(observed.get('id')) is not int or observed['id']<=0:
        errors.append('version')
    expected=body['actionLibraryList'];actual=observed.get('actionLibraryList')
    if not isinstance(actual,list) or len(actual)!=len(expected):return errors+['exercise_count']
    for i,(wanted,found) in enumerate(zip(expected,actual),1):
        if wanted.get('actionLibraryId')!=found.get('actionLibraryId'):errors.append(f'exercise_{i}_variant')
        for key in ('setsAndReps','breakTime2','weights','leftRight','level','sportMode','counterweight2','percent1rmStr'):
            try:equal=numeric_csv(wanted.get(key))==numeric_csv(found.get(key))
            except ApiReadError:equal=False
            if not equal:errors.append(f'exercise_{i}_{key}')
        goal=csv(found.get('selectCompletionMethod'))
        if not goal and found.get('completionMethod')==0:goal=['0']*len(csv(found.get('setsAndReps')))
        if goal!=csv(wanted['selectCompletionMethod']):errors.append(f'exercise_{i}_goal_mode')
    return errors


def editor_wire_body_kg(body):
    """The native editor serializes pounds even when its UI/readback uses kg.

    3.14.01: editor 0x386e2bc -> 0x1ba1010 multiplies kg by the
    native decimal constant 2.2; 0x386e378 formats one fractional digit.
    This is the manufacturer's wire contract, not a physical unit calculator.
    """
    result=copy.deepcopy(body)
    for row in result['actionLibraryList']:
        values=numeric_csv(row.get('weights'))
        if any(x<0 or x>220 for x in values):fail('Invalid bounded kilogram load')
        if values:row['weights']=','.join(str((x*Decimal('2.2')).quantize(Decimal('0.1'),rounding=ROUND_HALF_UP)) for x in values)
    return result


def verify_month_reservation(template,month,day):
    """Verify the live-confirmed Gym v4 monthly reservation shape.

    v4 dayDataWithTrainingGoal returned no rows for the same planned workout;
    report that separately rather than inventing a day-entry mapping.
    Caller must verify the account and read the complete template first.
    """
    from datetime import date
    date.fromisoformat(day)
    if not isinstance(template.get('code'),str) or not template['code'] or not str(template.get('name','')).startswith('MC60 ') or type(template.get('durationMinute')) is not int or template['durationMinute']<=0:fail('Missing verified template identity')
    if not isinstance(month,list):fail('Unknown month response')
    entries=[]
    for row in month:
        if not isinstance(row,dict) or not isinstance(row.get('trainingPlanList'),list):fail('Unknown month day shape')
        for item in row['trainingPlanList']:
            if not isinstance(item,dict):fail('Unknown month entry shape')
            if row.get('date')==day and item.get('code')==template.get('code'):entries.append(item)
    if len(entries)!=1:fail('Reservation missing or duplicated')
    item=entries[0]
    if (template.get('deviceType')!=1 or type(template.get('id')) is not int
        or item.get('templateId')!=template['id'] or type(item.get('templateId')) is not int
        or type(item.get('templateReservationId')) is not int or item['templateReservationId']<=0
        or item.get('isReservation') is not True or type(item.get('isFinish')) is not int or item['isFinish']!=0
        or type(item.get('trainingPlanType')) is not int or item['trainingPlanType']!=3
        or item.get('title')!=template.get('name') or item.get('durationMinute')!=template.get('durationMinute')):
        fail('Reservation reference or planned status does not match the template')
    return {'date':day,'reservation_verified':True,'not_completed':True,
            'duration_minutes':item['durationMinute'],'verification_view':'v4_month'}


def write_once(client,method,path,body,receipt,*,store,profile_id,capability):
    """No retries. Reconcile a receipt/timeout by reading before considering another write."""
    store._owner(capability)
    if profile_id!=store._setting('owner_profile_id'):fail('This adapter currently supports only the owner import')
    profile=store.profile(profile_id)
    if profile['role']!='adult' or (profile['server_type'],profile['app_user_id'])!=(client.session.server_type,client.session.app_user_id):fail('Owner account mismatch')
    if not client.verified:fail('Verify selected account immediately before write')
    if (method,path) not in (('POST',UPDATE),('POST',BOOK)):fail('Not a template/booking operation')
    if path==UPDATE:
        if not str(body.get('name','')).startswith('MC60 ') or type(body.get('id')) is not int or body['id']<=0 or not body.get('code'):fail('Only the marked newly created owner template can be updated')
    else:
        from datetime import date
        if set(body)!={'status','templateCode','thatDay','deviceType'} or type(body['status']) is not int or body['status']!=1 or type(body['deviceType']) is not int or body['deviceType']!=1 or not isinstance(body['templateCode'],str) or not body['templateCode']:fail('Invalid create-booking body')
        try:
            if date.fromisoformat(body['thatDay']).isoformat()!=body['thatDay']:fail('Invalid booking day')
        except (ValueError,TypeError):fail('Invalid booking day')
    code=body['code'] if path==UPDATE else body['templateCode']
    current=client.get('/app/v3/customTrainingTemplate/detailByCode',{'code':code}).get('data')
    if not isinstance(current,dict) or current.get('createUserId')!=profile['app_user_id'] or not str(current.get('name','')).startswith('MC60 '):fail('Target is not the owner marked import')
    if path==UPDATE and any(current.get(k)!=body.get(k) for k in ('id','code','name','deviceType')):fail('Target template identity changed')
    # Revalidate exclusions at the write boundary, including previously approved
    # test templates. A technically valid round trip is not a suitability check.
    native_rows=current.get('actionLibraryList')
    if not isinstance(native_rows,list) or not native_rows:fail('Missing current template exercises')
    variants={r.get('actionLibraryId'):r.get('groupId') for r in native_rows if isinstance(r,dict)}
    wanted=body.get('actionLibraryList') if path==UPDATE else native_rows
    if not isinstance(wanted,list) or not wanted:fail('Missing proposed exercises')
    groups=[]
    for row in wanted:
        key=row.get('actionLibraryId') if isinstance(row,dict) else None
        if type(key) is not int or type(variants.get(key)) is not int:fail('Proposed variant requires a new native-editor review')
        groups.append({'movement_id':variants[key]})
    if store._issues(store.context(profile_id),{'exercises':groups}):fail('Current restrictions block this template; review required')
    wire=editor_wire_body_kg(body) if path==UPDATE else body
    return _send_once(client,method,path,wire,receipt)


def cancel_reservation_once(client,record,receipt,*,store,profile_id,capability):
    """Explicit owner cancellation of one receipt-bound test reservation only.

    Native reserve toggle 0x3bdfb78 builds status=0 for an existing reservation.
    It retains the template; this function never calls a template DELETE route.
    """
    from speediance_api import validate_read
    store._owner(capability)
    profile=store.profile(profile_id)
    if profile_id!=store._setting('owner_profile_id') or profile['role']!='adult' or not client.verified:fail('Verified owner cancellation required')
    target=record.get('target',{})
    if (profile['server_type'],profile['app_user_id'])!=(client.session.server_type,client.session.app_user_id) or target.get('app_user_id')!=profile['app_user_id'] or target.get('server_type')!=profile['server_type']:fail('Cancellation account mismatch')
    day=target.get('date');code=target.get('template_code')
    validate_read('/app/v4/trainingCalendar/dayDataWithTrainingGoal',{'dateStr':day,'deviceType':1})
    template=client.get('/app/v3/customTrainingTemplate/detailByCode',{'code':code,'weightUnit':1})['data']
    if template.get('createUserId')!=profile['app_user_id'] or template.get('id')!=target.get('template_id'):fail('Cancellation template identity changed')
    month=client.get('/app/v4/trainingCalendar/month',{'date':day[:7]})['data']
    verify_month_reservation(template,month,day)
    item=next(e for d in month if d['date']==day for e in d['trainingPlanList'] if e.get('code')==code)
    if item['templateReservationId']!=target.get('template_reservation_id'):fail('Reservation identity changed')
    return _send_once(client,'POST',BOOK,{'status':0,'templateCode':code,'thatDay':day,'deviceType':1},receipt)


def _send_once(client,method,path,wire,receipt):
    if method!='POST' or path not in (UPDATE,BOOK) or not client.verified:fail('Unverified or unsupported write')
    guard=getattr(client,'operation_guard',None)
    if callable(guard):guard()
    raw=json.dumps(wire,ensure_ascii=False,separators=(',',':'),allow_nan=False)
    receipt=Path(receipt);receipt.parent.mkdir(parents=True,exist_ok=True)
    # This marker deliberately precedes networking; interrupted sends are never blindly replayed.
    import os,hashlib
    marker={'method':method,'path':path,'body_sha256':hashlib.sha256(raw.encode()).hexdigest(),'attempted_at':time.time(),'verified':False}
    fd=os.open(receipt,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600)
    with os.fdopen(fd,'w') as stream:json.dump(marker,stream)
    ts=str(int(time.time()*1000));nonce=secrets.token_hex(6);cfg=client.config;s=client.session
    headers={'APP_TYPE':'WEB','appid':cfg.appid,'versioncode':cfg.version,'Token':s.token,'App_user_id':str(s.app_user_id),
             'timestamp':ts,'nonce':nonce,'sign':cfg.signature(path,{},ts,nonce,raw),'Content-Type':'application/json',
             'Accept':'application/json','Accept-Language':'de','timezone':'Europe/Berlin','utc_offset':'+0100',
             # Native WeightUnit enum: lbs=0, kg=1. The native signing interceptor
             # forwards weightUnit from request options into this HTTP header.
             'weightUnit':'1'}
    url='https://euapi.speediance.com/api'+path
    with client.opener.open(urllib.request.Request(url,data=raw.encode(),headers=headers,method=method),timeout=20) as response:data=response.read(2000001)
    if len(data)>2000000:fail('Write response exceeds limit; reconcile by reading')
    try:result=json.loads(data)
    except ValueError:fail('Invalid write response; reconcile by reading')
    marker['response_code']=result.get('code') if isinstance(result,dict) else None
    marker['response_message']=str(result.get('message',''))[:256] if isinstance(result,dict) else 'Invalid response'
    from speediance_api import write_private
    write_private(receipt,marker)
    if not isinstance(result,dict) or type(result.get('code')) is not int or result['code']!=0:raise ApiReadError('Write rejected; reconcile by reading',code=marker['response_code'])
    return result
