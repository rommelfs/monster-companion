"""Read-only training context. Titles give labelled hints, never medical suitability."""
from datetime import datetime, timezone, timedelta
import re
import unicodedata

LABELS={'push':'Push','pull':'Pull','legs':'Legs','upper_body':'Oberkörper','core':'Core','full_body':'Ganzkörper'}
PATTERNS={'push':r'\bpush\b','pull':r'\bpull\b','legs':r'\b(?:legs|leg day|beine)\b',
          'upper_body':r'\b(?:upper body|oberkörper)\b','core':r'\b(?:core|bauch)\b',
          'full_body':r'\b(?:full body|fullbody|ganzkörper)\b'}

def title_hint(title):
    text=unicodedata.normalize('NFKC',title).casefold()
    matches=[kind for kind,pattern in PATTERNS.items() if re.search(pattern,text)]
    return matches[0] if len(matches)==1 else None


def project_history(data,start,end,*,now=None):
    """Strict adapter for the native GET record list, with epoch-millisecond end times.

    Wire shape/timestamp units must still be confirmed on the user's live endpoint.
    Unknown wrappers and ambiguous records are rejected, never treated as no workouts.
    """
    from speediance_api import ApiReadError
    now=now or datetime.now(timezone.utc)
    if not isinstance(data,list) or len(data)>5000:raise ApiReadError('Unsupported training-record response')
    output=[];seen=set()
    lower=int(datetime.fromisoformat(start).replace(tzinfo=timezone.utc).timestamp()*1000)
    upper=int((datetime.fromisoformat(end).replace(tzinfo=timezone.utc).timestamp()+86400)*1000)
    for row in data:
        if not isinstance(row,dict):raise ApiReadError('Unsupported training record')
        identity=row.get('id');a=row.get('startTimestamp');b=row.get('endTimestamp')
        if type(identity) not in (int,str) or not str(identity) or str(identity) in seen:raise ApiReadError('Ambiguous training record identity')
        seen.add(str(identity))
        if b is None or (type(b) is int and b==0):continue # Unfinished records do not become training history.
        if type(a) is not int or type(b) is not int or not 946684800000<=a<b<=int(now.timestamp()*1000)+300000:
            raise ApiReadError('Unsupported training-record timestamps')
        if not lower<=a<upper:raise ApiReadError('Training record outside requested window')
        title=row.get('title')
        if not isinstance(title,str) or not title.strip() or len(title)>500:raise ApiReadError('Unsupported training-record title')
        kind=title_hint(title)
        output.append({'ended_at':datetime.fromtimestamp(b/1000,timezone.utc).isoformat(),
                       'title':title.strip(),'kind':kind,'kind_label':LABELS.get(kind,'Typ offen'),
                       'classification_basis':'title_hint' if kind else 'unknown'})
    output.sort(key=lambda x:x['ended_at'],reverse=True)
    return {'status':'available','records':output[:3],'window_start':start,'window_end':end,
            'source':'speediance_saved_training_records','classification':'title_hints_only'}


def normalized_history(value):
    if not isinstance(value,dict) or value.get('status')!='available' or value.get('source')!='speediance_saved_training_records':
        return {'status':'unavailable','records':[]}
    rows=value.get('records')
    if not isinstance(rows,list) or len(rows)>3:return {'status':'unavailable','records':[]}
    clean=[]
    try:
        for row in rows:
            stamp=datetime.fromisoformat(row['ended_at'])
            if stamp.tzinfo is None or stamp>datetime.now(timezone.utc)+timedelta(minutes=5):raise ValueError()
            title=row['title']
            if not isinstance(title,str) or not 1<=len(title)<=500:raise ValueError()
            kind=title_hint(title)
            clean.append({'ended_at':stamp.astimezone(timezone.utc).isoformat(),'title':title,
                          'kind':kind,'kind_label':LABELS.get(kind,'Typ offen'),
                          'classification_basis':'title_hint' if kind else 'unknown'})
        return {'status':'available','records':sorted(clean,key=lambda r:r['ended_at'],reverse=True),
                'window_start':value['window_start'],'window_end':value['window_end'],
                'source':'speediance_saved_training_records','classification':'title_hints_only'}
    except (KeyError,ValueError,TypeError):return {'status':'unavailable','records':[]}


def recent_history(value,*,now=None):
    now=now or datetime.now(timezone.utc)
    rows=value.get('records',[])
    if value.get('status')!='available' or not rows:return False
    try:
        return all(timedelta(minutes=-5)<=now-datetime.fromisoformat(r['ended_at'])<=timedelta(days=31) for r in rows)
    except (KeyError,ValueError,TypeError):return False


def normalized_muscles(value):
    from speediance_api import MUSCLE_STATES
    unavailable={'status':'unavailable','muscles':[],'freshness_status':'unknown','planning_usable':False}
    if not isinstance(value,dict) or value.get('status')!='available':return unavailable
    rows=value.get('muscles')
    if not isinstance(rows,list) or not 1<=len(rows)<=64:return unavailable
    clean=[];seen=set()
    for row in rows:
        if not isinstance(row,dict):return unavailable
        key,raw=row.get('muscle_config_id'),row.get('raw_status')
        if type(key) is not int or key<=0 or key in seen or type(raw) is not int:return unavailable
        seen.add(key);_,state,label=MUSCLE_STATES.get(raw,(None,'unknown','Unbekannt'))
        name=row.get('name')
        clean.append({'muscle_config_id':key,'raw_status':raw,'state':state,'label_de':label,
                      'name':name if isinstance(name,str) else 'Muskel '+str(key)})
    return {'status':'available','muscles':clean,'freshness_status':'unknown','planning_usable':False,
            'source_updated_at':None,'time_basis':'undated_server_snapshot'}


def display_context(store,pid):
    ctx=store.context(pid);snapshot=ctx['snapshot'];history=normalized_history(snapshot.get('training_history'))
    suggestion=None
    rows=history['records']
    # Rotation is only a labelled orientation, never an assertion of recovery or suitability.
    if (ctx['role']=='adult' and not ctx['blocking_reasons'] and
        (ctx['complaint_review'] or {}).get('mode')!='manual_plans_only' and len(rows)>=2 and recent_history(history) and
        all(r['kind'] in ('push','pull','legs') for r in rows)):
        allowed=[k for k in ('push','pull','legs') if store.exercise_options(pid,kind=k,limit=1)]
        order=[k for k in allowed if k not in [r['kind'] for r in rows]]
        order += [r['kind'] for r in reversed(rows) if r['kind'] in allowed]
        if order:suggestion={'kind':order[0],'label':LABELS[order[0]],'basis':'history_rotation',
                             'note':'Nur Verlaufsrotation aus Trainingsnamen; Erholung und Einschränkungen prüfen.'}
    display=normalized_muscles(snapshot.get('muscle_display'))
    known={r['muscle_config_id']:r for r in display['muscles']}
    ids={i for e in snapshot['catalog'] for i in (e.get('main_muscle_ids') or [])+(e.get('auxiliary_muscle_ids') or [])}|set(known)
    muscles=[{'muscle_config_id':i,'name':snapshot.get('muscle_catalog_names',{}).get(str(i)) or known.get(i,{}).get('name','Muskel '+str(i)),
              'label_de':known.get(i,{}).get('label_de','Nicht verfügbar'),'state':known.get(i,{}).get('state','unknown'),
              'excluded':i in ctx['excluded_muscle_ids'],'time_basis':'undated_server_snapshot'} for i in sorted(ids)]
    return {'training_history':history,'muscle_display':display,'muscle_options':muscles,'avoid_core':11 in ctx['excluded_muscle_ids'],
            'fetched_at':snapshot.get('fetched_at'),'rotation_suggestion':suggestion}
