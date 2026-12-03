"""Calendar delivery for an exact, verified imported adult template. Never starts training.

A generated draft is not an import receipt. No booking is sent until the caller
supplies the complete, account-bound readback of its confirmed template import.
"""
from datetime import date
from pathlib import Path
from decimal import Decimal
import time
from family_planner import FamilyError,digest,private_file,encoded
from speediance_api import ApiReadError
from template_transfer import BOOK,compare_template,verify_month_reservation,_send_once,numeric_csv,csv


def prepare(store,profile_id,plan_id,version,day,capability):
    store._owner(capability)
    if type(version) is not int or version<1:raise FamilyError('Exact calendar plan version required')
    if not isinstance(day,str) or date.fromisoformat(day).isoformat()!=day:raise FamilyError('Invalid calendar date')
    profile=store.profile(profile_id);plan=store.plan(profile_id,plan_id,version)
    if profile['role']!='adult':raise FamilyError('This calendar delivery currently supports adult profiles only')
    value={'schema_version':1,'profile_id':profile_id,'plan_id':plan_id,'version':version,'date':day,
           'target_account':{'server_type':profile['server_type'],'app_user_id':profile['app_user_id']},
           'content_hash':plan['content_hash'],'constraints_hash':plan['constraints_hash']}
    return {**value,'intent_hash':digest(value)}


def display(store,profile_id,plan_id,version,day):
    profile=store.profile(profile_id);plan=store.plan(profile_id,plan_id,version)
    value={'profile_label':profile['display_name'],'date':day,'status':'awaiting_verified_import','reservation_verified':False}
    if store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='adult_imports'").fetchone():
        import json
        rows=store.db.execute("SELECT result FROM adult_imports WHERE profile_id=? AND plan_id=? AND confirmed_version=? AND status='cancelled'",(profile_id,plan_id,version))
        if any(json.loads(row[0]).get('date')==day for row in rows if row[0]):return {**value,'status':'cancelled_by_owner'}
    if not store.db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='calendar_deliveries'").fetchone():return value
    row=store.db.execute('SELECT content_hash,constraints_hash,verified_at FROM calendar_deliveries WHERE profile_id=? AND plan_id=? AND version=? AND date=?',(profile_id,plan_id,version,day)).fetchone()
    if row and row['content_hash']==plan['content_hash'] and row['constraints_hash']==plan['constraints_hash'] and not plan['conflicts']:
        value.update(status='verified_after_transfer',reservation_verified=True,verified_at_epoch=row['verified_at'])
    return value


def book_once(store,intent,proof,client,receipt,capability,*,allow_create=True):
    store._owner(capability)
    expected=prepare(store,intent['profile_id'],intent['plan_id'],intent['version'],intent['date'],capability)
    if expected!=intent:raise FamilyError('Calendar plan or account changed; review again')
    plan=store.plan(intent['profile_id'],intent['plan_id'],intent['version'])
    if plan['status']!='approved' or plan['conflicts'] or plan['approval_constraints_hash']!=plan['constraints_hash']:
        raise FamilyError('Calendar transfer requires the current reviewed adult plan')
    if (not isinstance(proof,dict) or proof.get('import_verified') is not True or proof.get('loads_confirmed') is not True
        or proof.get('target_account')!=intent['target_account'] or proof.get('content_hash')!=intent['content_hash']
        or proof.get('constraints_hash')!=intent['constraints_hash']):
        raise FamilyError('Complete confirmed template import required before calendar booking')
    body=proof.get('template');code=body.get('code') if isinstance(body,dict) else None
    if not isinstance(code,str) or not code or not str(body.get('name','')).startswith('MC60 '):raise FamilyError('Missing marked imported template')
    account=intent['target_account']
    if (client.session.server_type,client.session.app_user_id)!=(account['server_type'],account['app_user_id']):raise FamilyError('Wrong calendar session')
    client.verify_account()
    if not client.verified:raise FamilyError('Calendar account not verified')
    store.sync(intent['profile_id'],client.context(intent['date'],include_catalog=True))
    if prepare(store,intent['profile_id'],intent['plan_id'],intent['version'],intent['date'],capability)!=intent:
        raise FamilyError('Current manufacturer restrictions changed before calendar booking')
    plan=store.plan(intent['profile_id'],intent['plan_id'],intent['version'])
    if plan['conflicts']:raise FamilyError('Current restrictions block calendar booking')
    native=client.get('/app/v3/customTrainingTemplate/detailByCode',{'code':code,'weightUnit':1}).get('data')
    if not isinstance(native,dict) or native.get('createUserId')!=account['app_user_id'] or compare_template(body,native):raise FamilyError('Imported template readback does not match the reviewed template')
    if type(native.get('id')) is not int or native['id']<=0 or type(native.get('durationMinute')) is not int or native['durationMinute']<=0:raise FamilyError('Missing imported template identity or duration')
    if any(type(x.get('groupId')) is not int or type(x.get('actionLibraryId')) is not int or x['groupId']<=0 or x['actionLibraryId']<=0 for x in native.get('actionLibraryList',[])):raise FamilyError('Invalid imported exercise identities')
    if [x.get('groupId') for x in native.get('actionLibraryList',[])]!=[x['movement_id'] for x in plan['content']['exercises']]:raise FamilyError('Imported template exercise order changed')
    if type(native.get('deviceType')) is not int or native['deviceType']!=1:raise FamilyError('Unsupported calendar template device')
    for wanted,actual in zip(plan['content']['exercises'],native['actionLibraryList']):
        sides=csv(actual.get('leftRight'));pair=list(dict.fromkeys(sides))
        if pair not in (['0'],['1','2'],['2','1']) or type(wanted.get('sets')) is not int or sides!=pair*wanted['sets']:raise FamilyError('Imported side/set structure does not match the reviewed plan')
        timed='duration_seconds' in wanted
        if timed==('repetitions' in wanted):raise FamilyError('Unresolved reviewed set dosage')
        # Native editor pairs 1,2 with the repetition target repeated per side.
        dose=wanted['duration_seconds'] if timed else wanted['repetitions']
        if type(dose) is not int or dose<len(pair):raise FamilyError('Unresolved reviewed set dosage')
        goals=numeric_csv(actual.get('setsAndReps'))
        expected_goals=[Decimal((dose+i%len(pair))//len(pair) if timed else dose) for i in range(len(sides))]
        if goals!=expected_goals:raise FamilyError('Imported set goals differ from the reviewed plan')
        mode=csv(actual.get('selectCompletionMethod'))
        if not mode and actual.get('completionMethod')==0:mode=['0']*len(sides)
        if mode!=['0' if timed else '1']*len(sides):raise FamilyError('Imported completion mode differs from the reviewed plan')
        rest=wanted.get('rest_seconds')
        if type(rest) is not int or numeric_csv(actual.get('breakTime2'))!=[Decimal(rest if i%len(pair)==len(pair)-1 else 0) for i in range(len(sides))]:raise FamilyError('Imported pauses differ from the reviewed plan')
        if type(actual.get('isUseDevice')) is not int or actual['isUseDevice'] not in (0,1):raise FamilyError('Unknown imported load configuration')
        if actual['isUseDevice']==1:
            weight=wanted.get('weight_kg');values=numeric_csv(actual.get('weights'))
            if type(weight) not in (int,float) or not values or not 0<weight<=220 or any(x!=Decimal(str(weight)) for x in values):raise FamilyError('Imported weights are not explicitly confirmed in the reviewed plan')
    def month():
        value=client.get('/app/v4/trainingCalendar/month',{'date':intent['date'][:7]}).get('data')
        if not isinstance(value,list) or any(not isinstance(x,dict) or not isinstance(x.get('date'),str) or not isinstance(x.get('trainingPlanList'),list) or any(not isinstance(item,dict) for item in x['trainingPlanList']) for x in value):raise ApiReadError('Unknown calendar month shape')
        return value
    before=month()
    matches=[x for day in before if day.get('date')==intent['date'] for x in day['trainingPlanList'] if isinstance(x,dict) and x.get('code')==code]
    if not matches:
        if not allow_create:raise FamilyError('import_date_expired')
        if Path(receipt).exists():raise FileExistsError('Calendar attempt exists; reconcile instead of resending')
        _send_once(client,'POST',BOOK,{'status':1,'templateCode':code,'thatDay':intent['date'],'deviceType':1},receipt)
        observed=month()
    else:observed=before
    result=verify_month_reservation(native,observed,intent['date'])
    result.update(profile_id=intent['profile_id'],plan_id=intent['plan_id'],version=intent['version'],intent_hash=intent['intent_hash'],training_started=False)
    private_file(Path(str(receipt)+'.verified.json'),encoded(result))
    with store.db:
        store.db.execute('CREATE TABLE IF NOT EXISTS calendar_deliveries(profile_id TEXT,plan_id TEXT,version INTEGER,date TEXT,content_hash TEXT,constraints_hash TEXT,verified_at INTEGER,PRIMARY KEY(profile_id,plan_id,version,date))')
        store.db.execute('INSERT INTO calendar_deliveries VALUES(?,?,?,?,?,?,?) ON CONFLICT(profile_id,plan_id,version,date) DO UPDATE SET content_hash=excluded.content_hash,constraints_hash=excluded.constraints_hash,verified_at=excluded.verified_at',
                         (intent['profile_id'],intent['plan_id'],intent['version'],intent['date'],intent['content_hash'],intent['constraints_hash'],int(time.time())))
    return result
