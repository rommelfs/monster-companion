"""Own Spotify account wrapper using only visible, exact native UI controls.

No tokens/passwords, no PIN entry, no training UI actions. Each operation restores Speediance.
"""
import base64,hashlib,hmac,json,re,shlex,subprocess,time,uuid
import xml.etree.ElementTree as ET
from pathlib import Path
from family_planner import FamilyError,FamilyStore,encoded
ACTIONS={'prepare','play','play_pause','next','previous'}

def bindings(store):return json.loads(store._setting('spotify_bindings') or '{}')
def tables(store):
 with store.db:
  store.db.execute('CREATE TABLE IF NOT EXISTS spotify_requests(request_id TEXT PRIMARY KEY,profile_id TEXT,payload TEXT,status TEXT,error TEXT,verified_at INTEGER)')
  if 'verified_label' not in {r[1] for r in store.db.execute('PRAGMA table_info(spotify_requests)')}:store.db.execute('ALTER TABLE spotify_requests ADD COLUMN verified_label TEXT')
def accept(store,items,key):
 store._owner(key);tables(store);device=store._parent_device()
 if not isinstance(items,list) or len(items)>500:raise FamilyError('invalid_spotify_batch')
 for envelope in items:
  raw=envelope['payload'];claim=json.loads(raw);mac=hmac.new(base64.b64decode(device['secret']),raw.encode(),hashlib.sha256).hexdigest()
  if not hmac.compare_digest(mac,envelope.get('mac','')) or claim.get('purpose')!='spotify_account_prepare' or claim.get('device_id')!=device['device_id']:raise FamilyError('invalid_spotify_authorization')
  req=claim['request'];rid=req.get('request_id')
  if str(uuid.UUID(rid))!=rid:raise FamilyError('invalid_spotify_request')
  if set(req)!={'request_id','profile_id','action','created_at_epoch'} or req['action'] not in ACTIONS:raise FamilyError('invalid_spotify_request')
  old=store.db.execute('SELECT payload FROM spotify_requests WHERE request_id=?',(rid,)).fetchone()
  if old:
   if old['payload']!=encoded(req):raise FamilyError('spotify_request_changed')
   continue
  now=int(time.time());valid=type(claim.get('issued_at_epoch')) is int and type(claim.get('expires_at_epoch')) is int and claim['issued_at_epoch']<=now+300 and now<claim['expires_at_epoch']<=claim['issued_at_epoch']+86400
  valid=valid and type(req['created_at_epoch']) is int and now-120<=req['created_at_epoch']<=now+300
  store.profile(req['profile_id']);error=None if valid else 'spotify_authorization_expired'
  with store.db:store.db.execute('INSERT INTO spotify_requests(request_id,profile_id,payload,status,error,verified_at) VALUES(?,?,?,?,?,?)',(rid,req['profile_id'],encoded(req),'queued' if valid else 'blocked',error,None))

def current_account(root):
 parents={child:parent for parent in root.iter() for child in parent}
 markers=[n for n in root.iter('node') if n.get('package')=='com.spotify.music' and n.get('text') in ('Profil ansehen','View profile')]
 if len(markers)!=1:return None
 names=[n.get('text','').strip() for n in parents[markers[0]].iter('node') if n.get('text') and n not in markers]
 return names[0] if len(names)==1 and names[0] else None

def account_target(root,label):
 parents={c:p for p in root.iter() for c in p};marker=next((n for n in root.iter('node') if n.get('package')=='com.spotify.music' and n.get('text') in ('Profil ansehen','View profile')),None)
 if marker is None:raise FamilyError('spotify_account_menu_unknown')
 scope=parents[marker]
 for _ in range(4):
  if any(n.get('text') in ('Konto hinzufügen','Add account') for n in scope.iter('node')):break
  scope=parents.get(scope,scope)
 else:raise FamilyError('spotify_account_menu_unknown')
 matches=[n for n in scope.iter('node') if n.get('text','').strip()==label and n.get('package')=='com.spotify.music']
 if len(matches)!=1:raise FamilyError('spotify_account_login_required')
 return matches[0]

def playback_state(raw):
 current='';states=[]
 for line in raw.splitlines():
  text=line.strip()
  if text.startswith('package='):current=text[8:]
  if current=='com.spotify.music' and text.startswith('state=PlaybackState'):
   match=re.search(r'state=PlaybackState \{state=([0-9]+)',text)
   if match:states.append(int(match[1]));current=''
 return states[0] if len(states)==1 else None

class NativeUi:
 def __init__(self,adb,serial):self.adb=[adb,'-s',serial]
 def lease(self):
  from device_actions import RemoteUiLease
  return RemoteUiLease(self.adb[0],self.adb[2])
 def run(self,*args,timeout=20):
  # adb shell otherwise drops empty arguments and splits account labels with spaces.
  command=['shell',shlex.join(args[1:])] if args and args[0]=='shell' else list(args)
  return subprocess.check_output(self.adb+command,timeout=timeout)
 def tree(self):
  focus=self.run('shell','dumpsys','window').decode()
  if not any('mCurrentFocus=' in l and 'com.spotify.music' in l for l in focus.splitlines()):raise FamilyError('spotify_ui_interrupted')
  path='/sdcard/companion-spotify-wrapper.xml';self.run('shell','rm','-f',path)
  output=self.run('shell','uiautomator','dump',path,timeout=25)
  if b'UI hier' not in output:raise FamilyError('spotify_ui_not_ready')
  return ET.fromstring(self.run('shell','cat',path))
 def tap(self,node):
  focus=self.run('shell','dumpsys','window').decode()
  if not any('mCurrentFocus=' in l and 'com.spotify.music' in l for l in focus.splitlines()):raise FamilyError('spotify_ui_interrupted')
  b=[int(x) for x in re.findall(r'\d+',node.get('bounds',''))]
  if len(b)!=4 or b[2]<=b[0] or b[3]<=b[1]:raise FamilyError('spotify_control_not_visible')
  self.run('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2));time.sleep(.4)
 def menu(self):
  root=self.tree()
  if current_account(root):return root
  text=' '.join((n.get('text','')+' '+n.get('content-desc','')) for n in root.iter('node')).lower()
  if re.search(r'\b(?:pin|passwort|password)\b',text):raise FamilyError('spotify_user_login_or_pin_required')
  matches=[n for n in root.iter('node') if n.get('package')=='com.spotify.music' and n.get('content-desc') in ('Zum Profil und zu den Einstellungen','Open profile and settings','Your profile and settings')]
  if len(matches)!=1:raise FamilyError('spotify_profile_control_missing')
  self.tap(matches[0]);return self.tree()
 def prepare(self,label):
  self.run('shell','am','start','-n','de.monstercompanion.app/.MainActivity','--ez','spotify_account_check','true')
  self.run('shell','am','start','-W','-a','android.intent.action.VIEW','-d','spotify:home','-p','com.spotify.music')
  for attempt in range(8):
   time.sleep(.4)
   try:root=self.menu();break
   except FamilyError as error:
    if str(error) not in ('spotify_ui_interrupted','spotify_profile_control_missing','spotify_ui_not_ready'):raise
    if attempt==7:raise
  if current_account(root)==label:self.verified_label=label;return label
  self.tap(account_target(root,label))
  for _ in range(3):
   time.sleep(.6);root=self.menu()
   if current_account(root)==label:self.verified_label=label;return label
  raise FamilyError('spotify_account_switch_not_verified')
 def restore(self):
  # MainActivity uses standard launch mode. An ordinary explicit start creates
  # another Flutter engine/serial owner; bring its existing instance forward.
  self.run('shell','am','start','--activity-reorder-to-front','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER','-n','com.speediance.faraday/.MainActivity')
  command=['shell','am','start','-n','de.monstercompanion.app/.MainActivity','--ez','open_music_controls' if getattr(self,'return_controls',True) else 'finish_spotify_account_check','true']
  if getattr(self,'verified_label',''):command+=['--es','spotify_verified_label',self.verified_label]
  self.run(*command)

 def media(self,action,rid):
  expected=3 if action=='play' else None
  if action=='play_pause':
   before=playback_state(self.run('shell','dumpsys','media_session').decode());expected=2 if before==3 else 3
  self.run('shell','am','start','-n','de.monstercompanion.app/.MainActivity','--es','spotify_media_action',action,'--es','media_request_id',rid)
  for _ in range(12):
   time.sleep(.25)
   try:receipt=json.loads(self.run('shell','cat','/sdcard/Android/data/de.monstercompanion.app/files/spotify-dispatch-status.json'))
   except (ValueError,subprocess.CalledProcessError):continue
   if receipt.get('request_id')==rid:
    if not receipt.get('accepted'):raise FamilyError('spotify_media_receiver_unavailable')
    if expected is None:return
    until=time.monotonic()+8
    while time.monotonic()<until:
     if playback_state(self.run('shell','dumpsys','media_session').decode())==expected:return
     time.sleep(.3)
    raise FamilyError('spotify_media_state_not_confirmed')
  raise FamilyError('spotify_media_dispatch_not_confirmed')

def run(db,adb,serial,key,rid):
 from device_actions import NATIVE_UI_LOCK
 with NATIVE_UI_LOCK:return _run(db,adb,serial,key,rid)

def _run(db,adb,serial,key,rid):
 from active_profile import device
 store=FamilyStore(db);tables(store);ui=NativeUi(adb,serial);result={};ui_started=False;lease=None
 try:
  store._owner(key);row=store.db.execute('SELECT * FROM spotify_requests WHERE request_id=?',(rid,)).fetchone();req=json.loads(row['payload'])
  ui.return_controls=req['action']=='prepare'
  if row['status']=='completed':return {'spotify_account_verified':True,'reused':True,'training_started':False}
  if row['status']=='blocked':return {'spotify_account_verified':False,'error':row['error'],'training_started':False}
  if int(time.time())-req['created_at_epoch']>120:raise FamilyError('spotify_authorization_expired')
  candidate=ui.lease();candidate.__enter__();lease=candidate
  if device(store,adb,serial)['profile_id']!=row['profile_id']:raise FamilyError('active_speediance_profile_changed')
  label=bindings(store).get(row['profile_id'])
  if not label:raise FamilyError('spotify_account_not_linked')
  ui_started=True;verified=ui.prepare(label)
  if verified!=label:raise FamilyError('spotify_account_switch_not_verified')
  if device(store,adb,serial)['profile_id']!=row['profile_id']:raise FamilyError('active_speediance_profile_changed')
  if req['action']!='prepare':
   ui.media(req['action'],rid)
  with store.db:store.db.execute("UPDATE spotify_requests SET status='completed',error=NULL,verified_at=?,verified_label=? WHERE request_id=?",(int(time.time()),verified,rid))
  result={'spotify_account_verified':True,'training_started':False}
 except Exception as error:
  code=str(error) if isinstance(error,FamilyError) else 'spotify_wrapper_unavailable'
  with store.db:store.db.execute("UPDATE spotify_requests SET status='blocked',error=? WHERE request_id=?",(code[:100],rid))
  result={'spotify_account_verified':False,'error':code[:100],'training_started':False}
 finally:
  if ui_started:
   try:ui.restore()
   except Exception:
    result['return_to_speediance_failed']=True
    # Preserve the primary check failure instead of masking it with a return error.
    if result.get('spotify_account_verified'):
     with store.db:store.db.execute("UPDATE spotify_requests SET status='blocked',error='spotify_return_failed' WHERE request_id=?",(rid,))
  if lease is not None:lease.__exit__(None,None,None)
  store.close()
 return result

def state(store):
 tables(store);rows=[]
 for row in store.db.execute('SELECT request_id,profile_id,status,error,verified_at,verified_label,payload FROM spotify_requests ORDER BY rowid DESC LIMIT 100'):
  value=dict(row);value['action']=json.loads(value.pop('payload'))['action'];rows.append(value)
 return {'updated_at_epoch':int(time.time()),'bindings':bindings(store),'requests':rows}
