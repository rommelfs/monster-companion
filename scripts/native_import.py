"""Create a new marked template using confirmed kg and native group variants only.

No existing template is overwritten, no training or motor route is available.
All network writes have a durable pre-send marker and are reconciled by name/code.
"""
import copy
import json
from decimal import Decimal,InvalidOperation
from pathlib import Path
from family_planner import FamilyError
from template_transfer import UPDATE,ACTION_FIELDS,editor_wire_body_kg,compare_template,_send_once,csv,numeric_csv

CONFIG_FIELDS=('isUseDevice','isLeftRight','isBarbell','countType','plate','accessories')


def kg(value):
    if type(value) not in (str,int,float):raise FamilyError('invalid_confirmed_weight')
    try:number=Decimal(str(value).replace(',','.'))
    except InvalidOperation:raise FamilyError('invalid_confirmed_weight') from None
    if not number.is_finite() or not Decimal('0')<number<=Decimal('220') or number*2!=(number*2).to_integral_value():raise FamilyError('invalid_confirmed_weight')
    return float(number)


def configuration(group):
    return {k:group.get(k) for k in CONFIG_FIELDS}


def accessory_ids(value):
    if not isinstance(value,str) or (value and any(not x.isdecimal() or int(x)<=0 for x in value.split(','))):raise FamilyError('unsupported_import_accessories')
    return sorted(set(int(x) for x in value.split(','))) if value else []


def build(content,groups,weights,name):
    if not isinstance(name,str) or not name.startswith('MC60 ') or len(name)>40:raise FamilyError('invalid_import_name')
    rows=[];weighted=set()
    for pos,e in enumerate(content['exercises'],1):
        g=groups[e['movement_id']]
        accessory_ids(g.get('accessories'))
        if type(g.get('id')) is not int or g['id']!=e['movement_id'] or type(g.get('isUseDevice')) is not int or g['isUseDevice'] not in (0,1) or type(g.get('isLeftRight')) is not int or g['isLeftRight'] not in (0,1):raise FamilyError('unsupported_import_configuration')
        # Native-editor readbacks select status=0, isDisplay=1 variants.
        variants=[v for v in g.get('actionLibraryList',[]) if type(v.get('id')) is int and v['id']>0 and v.get('groupId')==g['id'] and v.get('deviceType')==1 and v.get('status')==0 and v.get('isDisplay')==1]
        if not variants:raise FamilyError('import_variant_unavailable')
        sides=[1,2] if g['isLeftRight']==1 else [0]
        timed='duration_seconds' in e
        if timed==('repetitions' in e):raise FamilyError('unresolved_import_dosage')
        sets=e.get('sets');rest=e.get('rest_seconds');dose=e['duration_seconds'] if timed else e['repetitions']
        if type(sets) is not int or not 1<=sets<=100 or type(rest) is not int or not 0<=rest<=180 or type(dose) is not int or dose<len(sides):raise FamilyError('unresolved_import_dosage')
        weight=0
        if g['isUseDevice']==1:
            if g.get('plate')!='1':raise FamilyError('unsupported_import_weight_metric')
            weighted.add(str(pos))
            if str(pos) not in weights:raise FamilyError('weight_confirmation_required')
            weight=kg(weights[str(pos)])
        native_sides=sides*sets;count=len(native_sides)
        row={key:None for key in ACTION_FIELDS}
        row.update(actionLibraryId=variants[0]['id'],capacity=0,templatePresetId=-1,
                   setsAndReps=','.join(str((dose+i%len(sides))//len(sides) if timed else dose) for i in range(count)),
                   weights=','.join([str(weight)]*count),level=','.join(['0']*count),sportMode=','.join(['1']*count),
                   leftRight=','.join(map(str,native_sides)),counterweight2=','.join(['0']*count),percent1rmStr=','.join(['100']*count),
                   selectCompletionMethod=','.join(['0' if timed else '1']*count),
                   breakTime2=','.join(str(rest if i%len(sides)==len(sides)-1 else 0) for i in range(count)))
        rows.append(row)
    if set(weights)!=weighted:raise FamilyError('weight_positions_do_not_match')
    cover=groups[content['exercises'][0]['movement_id']].get('img')
    return {'id':None,'code':None,'name':name,'coverImg':None,'coverImg2':cover,'bgColor':0,'templateSort':0,
            'totalCapacity':0,'templateType':0,'deviceType':1,'aiCoachId':None,'actionLibraryList':rows}


def find(client,name):
    found=[]
    for page in range(1,21):
        data=client.get('/app/v4/customTrainingTemplate/page',{'pageNo':page,'pageSize':100})['data']
        records=data if isinstance(data,list) else data.get('records') if isinstance(data,dict) else None
        if not isinstance(records,list):raise FamilyError('template_list_incomplete')
        found.extend(r for r in records if isinstance(r,dict) and r.get('name')==name)
        # Gym 3.14.01 returns its complete native list directly here.
        total=len(data) if isinstance(data,list) else data.get('total')
        if (type(total) is int and page*100>=total) or (total is None and len(records)<100):break
    else:raise FamilyError('template_list_incomplete')
    if len(found)>1:raise FamilyError('duplicate_import_template')
    if not found:return None
    code=found[0].get('code')
    if not isinstance(code,str) or not code:raise FamilyError('import_template_identity_missing')
    return client.get('/app/v3/customTrainingTemplate/detailByCode',{'code':code,'weightUnit':1})['data']


def verify(body,native,content,account_id,groups=None):
    if not isinstance(native,dict) or native.get('createUserId')!=account_id or type(native.get('id')) is not int or native['id']<=0 or not native.get('code'):raise FamilyError('import_account_or_identity_mismatch')
    expected=copy.deepcopy(body);expected.update(id=native['id'],code=native['code'])
    if compare_template(expected,native):raise FamilyError('import_readback_mismatch')
    actual=native.get('actionLibraryList',[])
    if [r.get('groupId') for r in actual]!=[e['movement_id'] for e in content['exercises']]:raise FamilyError('import_exercise_order_mismatch')
    if groups is not None:
        for e,row in zip(content['exercises'],actual):
            if accessory_ids(row.get('accessories'))!=accessory_ids(groups[e['movement_id']].get('accessories')):raise FamilyError('import_accessories_mismatch')
    return expected


def create(client,body,content,receipt,*,groups=None):
    if not client.verified or body.get('id') is not None or body.get('code') is not None or not body.get('name','').startswith('MC60 ') or body.get('deviceType')!=1:raise FamilyError('invalid_new_template_write')
    native=find(client,body['name'])
    if native is None:
        if Path(receipt).exists():raise FamilyError('import_needs_reconciliation')
        _send_once(client,'POST',UPDATE,editor_wire_body_kg(body),receipt)
        native=find(client,body['name'])
        if native is None:raise FamilyError('import_needs_reconciliation')
    expected=verify(body,native,content,client.session.app_user_id,groups)
    return expected,native
