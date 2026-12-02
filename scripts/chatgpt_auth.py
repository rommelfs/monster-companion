#!/usr/bin/env python3
"""Official SIWC public-client OAuth and bounded Responses streaming. Credentials stay local.

No ChatGPT cookies, Codex credentials, API-key fallback or backend-api endpoints.
"""
import argparse
import base64
from contextlib import contextmanager
import fcntl
import hashlib
import html
import hmac
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
from pathlib import Path
import re
import secrets
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import webbrowser

AUTH='https://auth.openai.com'
TOKEN=AUTH+'/api/accounts/oauth/token'
API='https://api.openai.com/v1'
USAGE='https://chatgpt.com/settings/usage'
SCOPES='openid profile email offline_access resource.invoke chatgpt.tokens.use.direct'
DIRECT='chatgpt.tokens.use.direct'
DEFAULT_ROOT=Path(__file__).resolve().parents[1]/'diagnostics/chatgpt'


class ChatGPTError(Exception):
    def __init__(self,code):self.code=code;super().__init__(code)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):raise ChatGPTError('redirect_rejected')


def atomic_private(path,value):
    path=Path(path);path.parent.mkdir(parents=True,mode=0o700,exist_ok=True)
    temporary=path.with_name(path.name+'.'+secrets.token_hex(8)+'.tmp')
    fd=os.open(temporary,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    try:
        with os.fdopen(fd,'w') as stream:json.dump(value,stream,ensure_ascii=False,allow_nan=False);stream.flush();os.fsync(stream.fileno())
        os.replace(temporary,path);os.chmod(path,0o600)
    finally:
        if temporary.exists():temporary.unlink()


class ChatGPT:
    def __init__(self,root=DEFAULT_ROOT,opener=None):
        self.root=Path(root);self.root.mkdir(mode=0o700,parents=True,exist_ok=True)
        self.opener=opener or urllib.request.build_opener(NoRedirect())

    @contextmanager
    def locked(self):
        fd=os.open(self.root/'session.lock',os.O_CREAT|os.O_RDWR,0o600)
        with os.fdopen(fd,'w') as lock:
            fcntl.flock(lock,fcntl.LOCK_EX)
            try:yield
            finally:fcntl.flock(lock,fcntl.LOCK_UN)

    def read(self,name):
        path=self.root/name
        return json.loads(path.read_text()) if path.exists() else {}

    def registration(self):
        with self.locked():
            value=self.read('registration.json')
            if not value:
                value={'ext_agent_host_id':'urn:uuid:'+str(uuid.uuid4())};atomic_private(self.root/'registration.json',value)
            return value

    def request(self,url,*,form=None,body=None,token=None,timeout=25):
        parsed=urllib.parse.urlsplit(url)
        if parsed.scheme!='https' or parsed.hostname not in ('auth.openai.com','api.openai.com') or parsed.username or parsed.password:
            raise ChatGPTError('endpoint_rejected')
        headers={'Accept':'application/json','User-Agent':'monster-companion/0.7.0'};data=None
        if form is not None:data=urllib.parse.urlencode(form).encode();headers['Content-Type']='application/x-www-form-urlencoded'
        if body is not None:data=json.dumps(body,allow_nan=False).encode();headers['Content-Type']='application/json'
        if token:
            if parsed.hostname!='api.openai.com':raise ChatGPTError('credential_target_rejected')
            headers['Authorization']='Bearer '+token
        try:return self.opener.open(urllib.request.Request(url,data=data,headers=headers),timeout=timeout)
        except urllib.error.HTTPError as error:
            if error.code in (400,401,403) and (token is not None or form is not None and form.get('grant_type')=='refresh_token'):
                atomic_private(self.root/'auth-error.json',{'at':time.time()})
            raise ChatGPTError('http_'+str(error.code)) from None
        except (urllib.error.URLError,TimeoutError,OSError):raise ChatGPTError('network_unavailable') from None

    def document(self,url,**kwargs):
        with self.request(url,**kwargs) as response:
            raw=response.read(2000001)
            if len(raw)>2000000:raise ChatGPTError('response_too_large')
            try:return json.loads(raw)
            except (ValueError,UnicodeError):raise ChatGPTError('invalid_response') from None

    def verify_identity(self,token,client_id,nonce=None):
        import jwt
        try:
            header=jwt.get_unverified_header(token);algorithm=header.get('alg')
            if algorithm not in ('RS256','ES256') or not isinstance(header.get('kid'),str):raise ValueError()
            jwks=self.document(AUTH+'/.well-known/jwks.json')
            keys=[key for key in jwks['keys'] if key.get('kid')==header['kid'] and key.get('use','sig')=='sig' and key.get('alg',algorithm)==algorithm]
            if len(keys)!=1:raise ValueError()
            key=jwt.PyJWK.from_dict(keys[0],algorithm=algorithm)
            claims=jwt.decode(token,key.key,algorithms=[algorithm],issuer=AUTH,audience=client_id,leeway=30,
                              options={'require':['iss','aud','exp','iat','sub']+(['nonce'] if nonce else [])})
            if not isinstance(claims['sub'],str) or not claims['sub']:raise ValueError()
            if nonce and (not isinstance(claims['nonce'],str) or not hmac.compare_digest(claims['nonce'],nonce)):raise ValueError()
            return {'subject':claims['sub'],'email':claims.get('email',''),'issuer':AUTH}
        except ChatGPTError:raise
        except Exception:raise ChatGPTError('invalid_identity') from None

    def accept_tokens(self,tokens,registration,*,nonce=None,previous=None):
        if not isinstance(tokens,dict) or not isinstance(tokens.get('access_token'),str) or not tokens['access_token']:
            raise ChatGPTError('invalid_token_response')
        if not isinstance(tokens.get('token_type'),str) or tokens['token_type'].lower()!='bearer':raise ChatGPTError('invalid_token_type')
        if type(tokens.get('expires_in')) is not int or tokens['expires_in']<=0:raise ChatGPTError('invalid_token_expiry')
        scopes=tokens.get('scope')
        if scopes is None and previous:scopes=' '.join(previous['scopes'])
        if not isinstance(scopes,str):raise ChatGPTError('missing_scope')
        scopes=sorted(set(scopes.split()))
        if DIRECT not in scopes or 'resource.invoke' not in scopes:raise ChatGPTError('plan_permission_missing')
        identity=previous.get('identity') if previous else None
        if tokens.get('id_token'):
            identity=self.verify_identity(tokens['id_token'],registration['client_id'],nonce)
            if previous and identity['subject']!=previous['identity']['subject']:raise ChatGPTError('account_mismatch')
        elif nonce or identity is None:raise ChatGPTError('missing_identity')
        refresh=tokens.get('refresh_token') or (previous or {}).get('refresh_token')
        if not isinstance(refresh,str) or not refresh:raise ChatGPTError('missing_refresh_token')
        return {'client_id':registration['client_id'],'ext_agent_host_id':registration['ext_agent_host_id'],
                'identity':identity,'access_token':tokens['access_token'],'refresh_token':refresh,
                'id_token':tokens.get('id_token') or (previous or {}).get('id_token'),
                'scopes':scopes,'expires_at':time.time()+tokens['expires_in'],'saved_at':time.time()}

    def access_token(self):
        with self.locked():
            session=self.read('credentials.json');registration=self.read('registration.json')
            if not session or DIRECT not in session.get('scopes',[]):raise ChatGPTError('sign_in_required')
            if session.get('client_id')!=registration.get('client_id'):raise ChatGPTError('registration_mismatch')
            if session['expires_at']<=time.time()+60:
                result=self.document(TOKEN,form={'grant_type':'refresh_token','client_id':session['client_id'],
                    'refresh_token':session['refresh_token'],'resource':API})
                session=self.accept_tokens(result,registration,previous=session);atomic_private(self.root/'credentials.json',session)
            return session['access_token']

    def status(self):
        session=self.read('credentials.json');failed=self.read('auth-error.json')
        connected=bool(session and DIRECT in session.get('scopes',[]) and failed.get('at',0)<session.get('saved_at',0))
        return {'connected':connected,
                'using_chatgpt_plan':connected,
                'manage_usage_url':USAGE}

    def models(self):
        doc=self.document(API+'/models',token=self.access_token())
        rows=doc.get('models')
        if not isinstance(rows,list):raise ChatGPTError('invalid_model_catalog')
        models=[{'slug':row['slug'],'display_name':row.get('display_name',row['slug']),
                 'supported_reasoning_levels':[x['effort'] for x in row.get('supported_reasoning_levels',[]) if isinstance(x,dict) and isinstance(x.get('effort'),str)]} for row in rows
                if row.get('visibility')=='list' and isinstance(row.get('slug'),str)]
        if not models:raise ChatGPTError('no_available_models')
        return models

    def infer(self,model,instructions,input_data,schema,*,reasoning_effort=None):
        body={'model':model,'instructions':instructions,'input':[{'role':'user','content':json.dumps(input_data,ensure_ascii=False,allow_nan=False)}],
              'store':False,'stream':True,'text':{'format':{'type':'json_schema','name':'training_draft','strict':True,'schema':schema}}}
        if reasoning_effort is not None:
            if reasoning_effort not in ('low','medium','high'):raise ChatGPTError('unsupported_reasoning_effort')
            body['reasoning']={'effort':reasoning_effort}
        self.last_inference_stats=None
        started=time.monotonic();first_output=None
        completed=None;chunks=[];size=0;event_lines=[]
        with self.request(API+'/responses',body=body,token=self.access_token(),timeout=120) as stream:
            while True:
                line=stream.readline(1000001)
                if not line:break
                size+=len(line)
                if size>4000000 or len(line)>1000000:raise ChatGPTError('response_too_large')
                if line.strip():
                    if line.startswith(b'data:'):event_lines.append(line[5:].strip())
                    continue
                if not event_lines:continue
                raw=b'\n'.join(event_lines);event_lines=[]
                if raw==b'[DONE]':break
                try:event=json.loads(raw)
                except ValueError:raise ChatGPTError('invalid_stream') from None
                kind=event.get('type')
                if kind in ('response.failed','response.incomplete','error'):
                    code=((event.get('response') or {}).get('error') or {}).get('code')
                    if code in ('subscription_sharing_usage_limit_exceeded','subscription_sharing_usage_unavailable'):
                        raise ChatGPTError(code)
                    raise ChatGPTError('inference_failed')
                if kind=='response.output_text.delta':
                    if first_output is None:first_output=time.monotonic()-started
                    chunks.append(event.get('delta',''))
                if kind=='response.completed':
                    completed=event.get('response')
                    if not isinstance(completed,dict) or completed.get('status')!='completed':raise ChatGPTError('inference_incomplete')
                    break
        if completed is None:raise ChatGPTError('inference_incomplete')
        contents=[item.get('text','') for output in completed.get('output',[]) if output.get('type')=='message'
                  for item in output.get('content',[]) if item.get('type')=='output_text']
        raw=''.join(contents) or ''.join(chunks)
        if len(raw)>200000:raise ChatGPTError('output_too_large')
        try:result=json.loads(raw,parse_constant=lambda value:(_ for _ in ()).throw(ValueError()))
        except ValueError:raise ChatGPTError('invalid_plan_json') from None
        self.last_inference_stats={'model':model,'reasoning_effort':reasoning_effort,'elapsed_seconds':round(time.monotonic()-started,3),'first_output_seconds':round(first_output,3) if first_output is not None else None}
        return result

    def logout(self):
        with self.locked():
            session=self.read('credentials.json');confirmed=False
            if session:
                try:
                    discovery=self.document(AUTH+'/.well-known/openid-configuration');url=discovery['revocation_endpoint']
                    if urllib.parse.urlsplit(url).hostname!='auth.openai.com':raise ChatGPTError('endpoint_rejected')
                    with self.request(url,form={'token':session['refresh_token'],'token_type_hint':'refresh_token','client_id':session['client_id']}) as response:confirmed=response.status==200
                except (ChatGPTError,KeyError):pass
                (self.root/'credentials.json').unlink(missing_ok=True)
            return {'signed_out':True,'remote_revocation_confirmed':confirmed}

    def login(self,*,open_browser=True,timeout=600):
        registration=self.registration();previous=self.read('credentials.json');verifier=secrets.token_urlsafe(64)
        state=secrets.token_urlsafe(32);nonce=secrets.token_urlsafe(32);started=time.monotonic();result={};consumed=False
        auth=self
        class Callback(BaseHTTPRequestHandler):
            def log_message(self,*args):pass
            def send(self,status,body,location=None):
                self.send_response(status);self.send_header('Cache-Control','no-store');self.send_header('Referrer-Policy','no-referrer')
                self.send_header('Content-Type','text/html; charset=utf-8');self.send_header('Content-Security-Policy',"default-src 'none'; style-src 'unsafe-inline'")
                if location:self.send_header('Location',location)
                self.end_headers();self.wfile.write(body.encode())
            def do_GET(self):
                nonlocal consumed,registration
                if self.client_address[0]!='127.0.0.1' or self.headers.get('Host')!='127.0.0.1:'+str(server.server_port):return self.send(400,'Ungültiger Zugriff.')
                parsed=urllib.parse.urlsplit(self.path)
                if parsed.path=='/':
                    return self.send(200,'<h1>Monster Companion</h1><p>Verbinde deinen ChatGPT-Zugang zur Erstellung eigener Trainingsentwürfe. Anfragen verwenden deinen ChatGPT-Plan. Wir übertragen ausgewählte Übungsdaten und deine Angaben; Hersteller-Zugangsdaten und Kinderprofile bleiben lokal.</p><p><a data-oai-siwc-button href="/start">Continue with ChatGPT</a></p><p><a href="https://chatgpt.com/settings/usage">Manage usage</a></p>')
                if parsed.path=='/start':return self.send(303,'',authorize_url)
                if parsed.path=='/success':return self.send(200,'<h1>Du verwendest deinen ChatGPT-Plan</h1><p>Verbunden als '+html.escape(auth.read('credentials.json').get('identity',{}).get('email') or 'ChatGPT-Kontoinhaber')+'.</p><p>Du kannst dieses Fenster schließen.</p><p><a href="https://chatgpt.com/settings/usage">Manage usage</a></p>')
                if parsed.path!='/auth/callback':return self.send(404,'Nicht gefunden.')
                params=urllib.parse.parse_qs(parsed.query,keep_blank_values=True)
                if any(len(values)!=1 for values in params.values()):return self.send(400,'Ungültige Rückmeldung.')
                if consumed or time.monotonic()-started>timeout:return self.send(409,'Diese Anmeldung ist nicht mehr gültig.')
                if not hmac.compare_digest(params.get('state',[''])[0],state):return self.send(400,'Anmeldung konnte nicht zugeordnet werden.')
                consumed=True
                try:
                    if 'error' in params:raise ChatGPTError('authorization_declined')
                    client_id=params.get('client_id',[registration.get('client_id','')])[0]
                    if not re.fullmatch(r'[A-Za-z0-9._:-]{3,200}',client_id) or client_id=='dynamic_agent_client':raise ChatGPTError('missing_issued_client')
                    if registration.get('client_id') and registration['client_id']!=client_id:raise ChatGPTError('registration_mismatch')
                    code=params.get('code',[''])[0]
                    if not code:raise ChatGPTError('missing_code')
                    with auth.locked():
                        registration={**registration,'client_id':client_id};atomic_private(auth.root/'registration.json',registration)
                        tokens=auth.document(TOKEN,form={'grant_type':'authorization_code','client_id':client_id,'code':code,
                            'code_verifier':verifier,'redirect_uri':redirect,'resource':API})
                        session=auth.accept_tokens(tokens,registration,nonce=nonce,previous=previous or None)
                        atomic_private(auth.root/'credentials.json',session)
                    result['connected']=True;self.send(303,'','/success')
                except ChatGPTError as error:result['error']=error.code;self.send(400,'Verbindung nicht abgeschlossen. Bitte in Monster Companion erneut anmelden.')
                except Exception:result['error']='login_failed';self.send(400,'Verbindung nicht abgeschlossen.')
        server=HTTPServer(('127.0.0.1',0),Callback);server.timeout=.5
        redirect='http://127.0.0.1:'+str(server.server_port)+'/auth/callback'
        params={'client_id':registration.get('client_id','dynamic_agent_client'),'ext_agent_host_id':registration['ext_agent_host_id'],
                'response_type':'code','redirect_uri':redirect,'scope':SCOPES,'resource':API,'state':state,'nonce':nonce,
                'code_challenge_method':'S256','code_challenge':base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip('=')}
        if not registration.get('client_id'):params['agent_name_hint']='Monster Companion'
        if previous and previous.get('id_token'):params['id_token_hint']=previous['id_token']
        authorize_url=AUTH+'/api/accounts/authorize?'+urllib.parse.urlencode(params)
        local='http://127.0.0.1:'+str(server.server_port)+'/'
        atomic_private(self.root/'login-status.json',{'pending':True,'local_url':local})
        print('Monster Companion: '+local,flush=True)
        if open_browser:webbrowser.open(local)
        try:
            while not result and time.monotonic()-started<timeout:server.handle_request()
            # Permit the browser's final success redirect without keeping the callback listener open indefinitely.
            if result.get('connected'):
                deadline=time.monotonic()+3
                while time.monotonic()<deadline:server.handle_request()
        finally:
            server.server_close();atomic_private(self.root/'login-status.json',{'pending':False,'connected':bool(result.get('connected'))})
        if not result.get('connected'):raise ChatGPTError(result.get('error','login_timeout'))
        return self.status()


def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--root',type=Path,default=DEFAULT_ROOT)
    parser.add_argument('command',choices=['login','status','models','logout']);args=parser.parse_args();client=ChatGPT(args.root)
    if args.command=='login':result=client.login()
    elif args.command=='status':result=client.status()
    elif args.command=='models':result=client.models()
    else:result=client.logout()
    print(json.dumps(result,ensure_ascii=False))


if __name__=='__main__':
    try:main()
    except ChatGPTError as error:raise SystemExit('ChatGPT: '+error.code)
