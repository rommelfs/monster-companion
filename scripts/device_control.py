"""Paired short-lived weight/rotation bridge. NO load or training-start action.

Fresh app accessibility snapshots replace slow competing UiAutomation scans.
Only a signed request, fresh native profile, load-OFF snapshot and visible
absolute target can reach the independently tested own shell drag runner.
"""
import base64
import hashlib
import hmac
import json
from pathlib import Path
import re
import subprocess
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET
from family_planner import FamilyStore,encoded,private_file
from device_actions import NATIVE_UI_LOCK,RemoteUiLease
import weight_ui_adapter as weight

REMOTE='/sdcard/Android/data/de.monstercompanion.app/files/'
ACTIONS=frozenset({'weight_set','rotate'})

class Rejected(ValueError):pass

def envelope(device,purpose,data,seconds=5):
    now=int(time.time());claim={'schema_version':1,'purpose':purpose,'device_id':device['device_id'],'issued_at_epoch':now,'expires_at_epoch':now+seconds,'data':data}
    raw=encoded(claim);return {'payload':raw,'mac':hmac.new(base64.b64decode(device['secret']),raw.encode(),hashlib.sha256).hexdigest()}

def verify(device,value,purpose,now=None):
    now=int(time.time()) if now is None else now
    if not isinstance(value,dict) or set(value)!={'payload','mac'} or not isinstance(value['payload'],str) or len(value['payload'])>20000:raise Rejected('invalid_control_envelope')
    raw=value['payload'];expected=hmac.new(base64.b64decode(device['secret']),raw.encode(),hashlib.sha256).hexdigest()
    if not isinstance(value['mac'],str) or not hmac.compare_digest(expected,value['mac']):raise Rejected('invalid_control_mac')
    claim=json.loads(raw)
    if claim.get('schema_version')!=1 or claim.get('purpose')!=purpose or claim.get('device_id')!=device['device_id']:raise Rejected('wrong_control_channel')
    issued=claim.get('issued_at_epoch');expires=claim.get('expires_at_epoch')
    if type(issued) is not int or type(expires) is not int or not now-15<=issued<=now+2 or not now<expires<=issued+15:raise Rejected('control_expired')
    return claim

def request(device,value,now=None):
    claim=verify(device,value,'device_control_request',now);req=claim['data']
    if not isinstance(req,dict) or req.get('action') not in ACTIONS:raise Rejected('control_action_not_allowed')
    common={'request_id','session_id','boot_count','action','profile_id'}
    expected=common|({'expected_kg','target_kg'} if req['action']=='weight_set' else set())
    if set(req)!=expected or type(req['boot_count']) is not int or req['boot_count']<0:raise Rejected('invalid_control_request')
    for key in ['request_id','session_id']:
        if not isinstance(req[key],str) or str(uuid.UUID(req[key]))!=req[key]:raise Rejected('invalid_control_identity')
    if not isinstance(req['profile_id'],str):raise Rejected('invalid_control_profile')
    if req['action']=='weight_set':
        if not req['profile_id']:raise Rejected('control_profile_missing')
        for key in ['expected_kg','target_kg']:
            if type(req[key]) not in (int,float):raise Rejected('invalid_control_weight')
            weight.number(req[key])
    return req,claim['expires_at_epoch']

def snapshot_state(data):
    if not isinstance(data,dict) or data.get('package')!=weight.PACKAGE or data.get('load_off') is not True or data.get('unit')!='kg':raise Rejected('load_off_not_confirmed')
    box=data.get('bounds');rows=data.get('values')
    if not isinstance(box,list) or len(box)!=4 or any(type(v) is not int for v in box) or not isinstance(rows,list) or not 5<=len(rows)<=64:raise Rejected('invalid_control_geometry')
    root=ET.Element('hierarchy');ET.SubElement(root,'node',{'package':weight.PACKAGE,'content-desc':'FREIES TRAINING kg'});ET.SubElement(root,'node',{'package':weight.PACKAGE,'content-desc':'EINSCHALTEN','enabled':'true','clickable':'true'})
    def rect(b):
        if not isinstance(b,list) or len(b)!=4 or any(type(v) is not int for v in b):raise Rejected('invalid_control_geometry')
        return f'[{b[0]},{b[1]}][{b[2]},{b[3]}]'
    wheel=ET.SubElement(root,'node',{'package':weight.PACKAGE,'class':'android.widget.HorizontalScrollView','enabled':'true','scrollable':'true','bounds':rect(box)})
    for row in rows:
        if not isinstance(row,list) or len(row)!=2 or type(row[0]) not in (int,float):raise Rejected('invalid_control_geometry')
        ET.SubElement(wheel,'node',{'package':weight.PACKAGE,'content-desc':str(row[0]),'bounds':rect(row[1])})
    result=weight.inspect(ET.tostring(root))
    if result['current_kg']!=data.get('current_kg'):raise Rejected('control_weight_inconsistent')
    result['read_at']=time.monotonic();return result

def tables(store):
    with store.db:
        store.db.execute('CREATE TABLE IF NOT EXISTS device_controls(request_id TEXT PRIMARY KEY,payload TEXT NOT NULL,status TEXT NOT NULL,message TEXT NOT NULL)')
        store.db.execute('CREATE TABLE IF NOT EXISTS device_rotation(serial TEXT PRIMARY KEY,state TEXT NOT NULL)')

def accept(store,req):
    raw=encoded(req);old=store.db.execute('SELECT payload FROM device_controls WHERE request_id=?',(req['request_id'],)).fetchone()
    if old:
        if old['payload']!=raw:raise Rejected('control_request_changed')
        return False
    with store.db:store.db.execute('INSERT INTO device_controls VALUES(?,?,?,?)',(req['request_id'],raw,'running','Gerätezustand wird geprüft …'))
    return True  # durable before any possible input; interrupted requests are never replayed

class Bridge:
    def __init__(self,db,adb,serial,key,stop):
        self.store=FamilyStore(db);self.store._owner(key);tables(self.store);self.device=self.store._parent_device();self.adb=adb;self.serial=serial;self.stop=stop
        self.ui=weight.Device(adb,serial);self.jar=Path(__file__).resolve().parents[1]/'dist/monster-companion-weight-drag.jar'
        with self.store.db:self.store.db.execute("UPDATE device_controls SET status='blocked',message='Steuerung unterbrochen · Anzeige am Gerät prüfen' WHERE status='running'")
    def read(self,name):
        result=subprocess.run(self.ui.base+['shell','cat',REMOTE+name],capture_output=True,timeout=3)
        if result.returncode:return None
        if len(result.stdout)>30000:raise Rejected('control_file_too_large')
        return json.loads(result.stdout)
    def publish(self,name,purpose,data,seconds=5):
        with tempfile.TemporaryDirectory(prefix='monster-control-') as folder:
            file=Path(folder)/name;private_file(file,encoded(envelope(self.device,purpose,data,seconds)))
            self.ui.run('push',str(file),REMOTE+name+'.incoming',timeout=4);self.ui.run('shell','mv',REMOTE+name+'.incoming',REMOTE+name,timeout=3)
    def boot(self):return int(self.ui.run('shell','settings','get','global','boot_count',timeout=3).strip())
    def live(self,expires):
        if self.stop.is_set() or time.time()>=expires:raise Rejected('control_expired')
    def probe(self,req,expires):
        self.live(expires);challenge=str(uuid.uuid4());data={k:req[k] for k in ['request_id','session_id']};data['challenge_id']=challenge
        self.publish('device-control-probe.json','device_control_probe',data,2);deadline=time.monotonic()+1.8
        while time.monotonic()<deadline:
            self.live(expires);value=self.read('device-control-snapshot.json')
            if value:
                try:reply=verify(self.device,value,'device_control_snapshot')['data']
                except Rejected:reply={}
                if all(reply.get(k)==data[k] for k in data):
                    if reply.get('profile_id')!=req['profile_id'] or reply.get('boot_count')!=req['boot_count']:raise Rejected('active_profile_changed')
                    return snapshot_state(reply.get('weight'))
            self.stop.wait(.07)
        raise Rejected('control_snapshot_missing')
    def set_weight(self,req,expires):
        from active_profile import device as active_device
        started=time.monotonic()
        if active_device(self.store,self.adb,self.serial)['profile_id']!=req['profile_id']:raise Rejected('active_profile_changed')
        print(json.dumps({'control_native_profile_ms':round((time.monotonic()-started)*1000)}),flush=True)
        self.live(expires);before=self.probe(req,expires);command=weight.plan(before,req['target_kg'],req['expected_kg'])
        if command['before_kg']==command['target_kg']:return 'Gewicht ist bereits auf '+str(req['target_kg'])+' kg eingestellt · Last aus'
        self.ui.focus();self.live(expires)
        if time.monotonic()-before['read_at']>.4:raise Rejected('native_read_too_old')
        try:self.ui.run('shell','env','CLASSPATH='+weight.REMOTE_JAR,'app_process','/system/bin',weight.SHELL_CLASS,str(command['x']),str(command['y']),str(command['end_x']),timeout=4)
        except subprocess.SubprocessError:raise Rejected('control_input_unknown_no_retry') from None
        time.sleep(.25)
        try:after=self.probe(req,expires)
        except Exception:raise Rejected('control_readback_unknown_no_retry') from None
        if after['current_kg']!=req['target_kg']:raise Rejected('control_target_not_confirmed')
        return 'Gewicht auf '+str(req['target_kg'])+' kg zurückgelesen · Last bleibt aus'
    def wm(self,*args):return self.ui.run('shell','wm',*args,timeout=3).decode().strip()
    def rotation(self):
        raw=self.ui.run('shell','dumpsys','window','displays',timeout=3).decode();match=re.search(r'mRotation=(\d+)',raw)
        if not match:raise Rejected('display_rotation_unknown')
        return int(match.group(1))
    def setting(self,name,value=None):
        if name not in ('user_rotation','accelerometer_rotation'):raise Rejected('display_setting_unsupported')
        if value is not None:self.ui.run('shell','settings','put','system',name,str(value),timeout=3)
        return int(self.ui.run('shell','settings','get','system',name,timeout=3).strip())
    def restore_screen(self,state):
        self.wm('user-rotation',*state['user'].split());self.wm('fixed-to-user-rotation',state['fixed'])
        self.setting('user_rotation',state['user_setting']);self.setting('accelerometer_rotation',state['auto_setting'])
    def rotate(self,expires):
        original={'user':self.wm('user-rotation'),'fixed':self.wm('fixed-to-user-rotation'),'rotation':self.rotation(),'auto_setting':self.setting('accelerometer_rotation'),'user_setting':self.setting('user_rotation')}
        if original['user'] not in ['free','lock 0','lock 1','lock 2','lock 3'] or original['fixed'] not in ['default','enabled','disabled'] or original['rotation'] not in (0,2):raise Rejected('display_state_unsupported')
        saved=self.store.db.execute('SELECT state FROM device_rotation WHERE serial=?',(self.serial,)).fetchone();saved=json.loads(saved[0]) if saved else None
        restoring=saved is not None and original['rotation']==saved['target'] and original['fixed']=='enabled' and original['user']=='lock '+str(saved['target'])
        target=saved['original'] if restoring else {'user':'lock '+str(2 if original['rotation']==0 else 0),'fixed':'enabled','rotation':2 if original['rotation']==0 else 0}
        self.live(expires)
        if not restoring:
            with self.store.db:self.store.db.execute('INSERT OR REPLACE INTO device_rotation VALUES(?,?)',(self.serial,encoded({'original':original,'target':target['rotation']})))
        try:
            if restoring:self.restore_screen(target)
            else:self.wm('user-rotation',*target['user'].split());self.wm('fixed-to-user-rotation',target['fixed'])
            time.sleep(.7)
            actual=self.rotation()
            if actual!=target['rotation']:raise Rejected('display_rotation_not_confirmed')
            if restoring and (self.setting('user_rotation')!=target['user_setting'] or self.setting('accelerometer_rotation')!=target['auto_setting']):raise Rejected('display_rotation_not_confirmed')
            if restoring:
                with self.store.db:self.store.db.execute('DELETE FROM device_rotation WHERE serial=?',(self.serial,))
            return 'Vorherige Dreheinstellung wiederhergestellt · geprüft' if restoring else 'Bildschirm um 180° gedreht · am Gerät geprüft'
        except Exception:
            self.restore_screen(original)
            if not restoring:
                with self.store.db:self.store.db.execute('DELETE FROM device_rotation WHERE serial=?',(self.serial,))
            raise
    def execute(self,req,expires):
        if req.get('action')=='weight_set':raise Rejected('weight_control_suspended')
        self.live(expires)
        if req['boot_count']!=self.boot():raise Rejected('control_boot_changed')
        if not NATIVE_UI_LOCK.acquire(blocking=False):raise Rejected('native_ui_busy')
        try:
            with RemoteUiLease(self.adb,self.serial):
                if req['action']=='weight_set':return self.set_weight(req,expires)
                if req['action']=='rotate':return self.rotate(expires)
                raise Rejected('control_action_not_allowed')
        finally:NATIVE_UI_LOCK.release()
    def status(self,req,row):
        # A completed operation can outlast the idle heartbeat. Renew readiness
        # before acknowledging it, so the very next spoken command is accepted.
        self.publish('device-control-heartbeat.json','device_control_heartbeat',{'ready':True,'boot_count':self.boot_count},5)
        self.publish('device-control-status.json','device_control_status',{'request_id':req['request_id'],'session_id':req['session_id'],'status':row['status'],'message':row['message']})
    def loop(self):
        boot=self.boot();self.boot_count=boot;self.ui.run('push',str(self.jar),weight.REMOTE_JAR,timeout=8);last='';heartbeat=0
        try:
            while not self.stop.is_set():
                try:
                    if time.monotonic()-heartbeat>1:
                        self.publish('device-control-heartbeat.json','device_control_heartbeat',{'ready':True,'boot_count':boot},5);heartbeat=time.monotonic()
                    value=self.read('device-control-request.json')
                    if value:
                        req,expires=request(self.device,value)
                        if req['request_id']!=last:
                            if accept(self.store,req):
                                started=time.monotonic()
                                try:message=self.execute(req,expires);status='completed'
                                except Exception as error:
                                    status='blocked';message=friendly(error)
                                    safe=str(error) if re.fullmatch('[a-z0-9_]{1,80}',str(error)) else type(error).__name__
                                    print(json.dumps({'device_control_error':safe}),flush=True)
                                print(json.dumps({'device_control_action':req['action'],'status':status,'elapsed_ms':round((time.monotonic()-started)*1000)}),flush=True)
                                with self.store.db:self.store.db.execute('UPDATE device_controls SET status=?,message=? WHERE request_id=?',(status,message,req['request_id']))
                            row=self.store.db.execute('SELECT status,message FROM device_controls WHERE request_id=?',(req['request_id'],)).fetchone();self.status(req,row);last=req['request_id']
                except Exception:pass  # invalid/expired envelopes never become input
                self.stop.wait(.15)
        finally:
            try:self.publish('device-control-heartbeat.json','device_control_heartbeat',{'ready':False,'boot_count':boot},1)
            except Exception:pass
            self.store.close()

def friendly(error):
    code=str(error)
    return {'weight_control_suspended':'Gewichtssteuerung gesperrt · Sollgewicht nicht sicher bestätigt',
            'native_ui_busy':'Spotify-Bedienung läuft · keine Gewichtsänderung · bitte danach erneut sprechen',
            'active_profile_changed':'Speediance-Benutzer hat gewechselt · keine Änderung',
            'load_off_not_confirmed':'Last nicht eindeutig aus · kein Gewicht gesetzt',
            'control_expired':'Steuerauftrag abgelaufen · keine neue Aktion',
            'control_boot_changed':'Gerät wurde neu gestartet · Auftrag verworfen',
            'expected_weight_changed':'Gewicht hat sich inzwischen geändert · keine neue Aktion',
            'absolute_target_not_visible':'Zielgewicht liegt außerhalb des sichtbaren Wählers · bitte Bereich am Gerät wählen',
            'control_target_not_confirmed':'Zielgewicht nicht zurückgelesen · Anzeige am Gerät prüfen · kein erneutes Senden',
            'control_input_unknown_no_retry':'Bedienausgang unbekannt · Anzeige am Gerät prüfen · kein erneutes Senden',
            'control_readback_unknown_no_retry':'Gewichtsänderung ausgeführt, Rückmeldung fehlt · Anzeige am Gerät prüfen · kein erneutes Senden',
            'control_snapshot_missing':'Keine aktuelle Trainingsansicht bestätigt · Anzeige am Gerät prüfen',
            'display_rotation_not_confirmed':'Bildschirmdrehung nicht bestätigt · vorherige Einstellung wiederhergestellt'}.get(code,'Steuerung nicht bestätigt · Anzeige am Gerät prüfen · kein erneutes Senden')

def run(db,adb,serial,key,stop):
    bridge=None
    try:bridge=Bridge(db,adb,serial,key,stop);bridge.loop()
    finally:
        if bridge is not None:
            try:bridge.store.close()
            except Exception:pass
