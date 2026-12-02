import base64
import io
import json
from pathlib import Path
import sys
import tempfile
import time
import unittest
from unittest.mock import patch,Mock
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import chatgpt_auth as a
try:
    import jwt
    from cryptography.hazmat.primitives.asymmetric import rsa
except ImportError:
    jwt=None

@unittest.skipIf(jwt is None,'Run with .build-cache/ai-venv/bin/python for OAuth signature tests')
class AuthTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.key=rsa.generate_private_key(public_exponent=65537,key_size=2048)
        jwk=json.loads(jwt.algorithms.RSAAlgorithm.to_jwk(cls.key.public_key()));jwk.update(kid='test-key',use='sig',alg='RS256');cls.jwk=jwk
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.root=Path(self.tmp.name)/'auth';self.client=a.ChatGPT(self.root)
        self.registration={'client_id':'oaiapp_synthetic','ext_agent_host_id':'urn:uuid:test'}
    def tearDown(self):self.tmp.cleanup()
    def token(self,**changes):
        claims={'iss':a.AUTH,'aud':self.registration['client_id'],'sub':'synthetic-owner','iat':int(time.time()),'exp':int(time.time())+600,'nonce':'expected',**changes}
        return jwt.encode(claims,self.key,algorithm='RS256',headers={'kid':'test-key'})
    def test_identity_verifies_signature_issuer_audience_expiry_and_nonce(self):
        with patch.object(self.client,'document',return_value={'keys':[self.jwk]}):
            self.assertEqual(self.client.verify_identity(self.token(),self.registration['client_id'],'expected')['subject'],'synthetic-owner')
            for change in ({'iss':'https://other.invalid'},{'aud':'other'},{'exp':1},{'nonce':'wrong'}):
                with self.assertRaises(a.ChatGPTError):self.client.verify_identity(self.token(**change),self.registration['client_id'],'expected')
            raw=jwt.encode({'sub':'forged'},'x'*32,algorithm='HS256',headers={'kid':'test-key'})
            with self.assertRaises(a.ChatGPTError):self.client.verify_identity(raw,self.registration['client_id'],'expected')
    def test_plan_scope_is_required_and_account_cannot_change(self):
        tokens={'access_token':'SYNTHETIC_ACCESS','refresh_token':'SYNTHETIC_REFRESH','token_type':'Bearer','expires_in':3600,'scope':a.SCOPES,'id_token':self.token()}
        with patch.object(self.client,'document',return_value={'keys':[self.jwk]}):
            session=self.client.accept_tokens(tokens,self.registration,nonce='expected')
            self.assertEqual(session['identity']['subject'],'synthetic-owner')
            with self.assertRaises(a.ChatGPTError):self.client.accept_tokens({**tokens,'scope':'openid email'},self.registration,nonce='expected')
            changed={**tokens,'id_token':self.token(sub='another-owner')}
            with self.assertRaises(a.ChatGPTError):self.client.accept_tokens(changed,self.registration,nonce='expected',previous=session)
    def test_host_registration_is_stable_and_private(self):
        first=self.client.registration();second=self.client.registration();self.assertEqual(first,second)
        self.assertEqual((self.root/'registration.json').stat().st_mode&0o777,0o600)
        self.assertEqual(self.root.stat().st_mode&0o777,0o700)
    def test_credentials_cannot_be_sent_to_foreign_hosts_or_redirected(self):
        for url in ('https://evil.invalid/v1','http://api.openai.com/v1'):
            with self.assertRaises(a.ChatGPTError):self.client.request(url,token='SYNTHETIC_ACCESS')
        with self.assertRaises(a.ChatGPTError):self.client.request(a.AUTH+'/.well-known/jwks.json',token='SYNTHETIC_ACCESS')
        with self.assertRaises(a.ChatGPTError):a.NoRedirect().redirect_request(None,None,None,None,None,None)
    def test_refresh_rotates_credentials_together_and_preserves_identity(self):
        session={'client_id':self.registration['client_id'],'access_token':'OLD','refresh_token':'OLD_REFRESH','expires_at':0,'scopes':a.SCOPES.split(),
                 'identity':{'subject':'synthetic-owner','issuer':a.AUTH,'email':''},'id_token':'retained'}
        a.atomic_private(self.root/'registration.json',self.registration);a.atomic_private(self.root/'credentials.json',session)
        tokens={'access_token':'NEW','refresh_token':'NEW_REFRESH','token_type':'Bearer','expires_in':3600}
        with patch.object(self.client,'document',return_value=tokens):self.assertEqual(self.client.access_token(),'NEW')
        saved=self.client.read('credentials.json');self.assertEqual(saved['refresh_token'],'NEW_REFRESH');self.assertEqual(saved['identity'],session['identity'])
    def test_revocation_error_disables_connection_until_a_new_validated_session(self):
        a.atomic_private(self.root/'credentials.json',{'scopes':a.SCOPES.split(),'saved_at':100})
        self.assertTrue(self.client.status()['connected'])
        a.atomic_private(self.root/'auth-error.json',{'at':200})
        self.assertFalse(self.client.status()['connected'])
        a.atomic_private(self.root/'credentials.json',{'scopes':a.SCOPES.split(),'saved_at':300})
        self.assertTrue(self.client.status()['connected'])
    def stream(self,events):
        return io.BytesIO(b''.join(b'data: '+json.dumps(event).encode()+b'\n\n' for event in events))
    def test_inference_requires_completed_terminal_event_and_uses_public_stateless_route(self):
        events=[{'type':'response.output_text.delta','delta':'{"ok":true}'},{'type':'response.completed','response':{'status':'completed','output':[]}}]
        with patch.object(self.client,'access_token',return_value='SYNTHETIC_ACCESS'),patch.object(self.client,'request',return_value=self.stream(events)) as request:
            self.assertEqual(self.client.infer('available-model','instructions',{'anonymous':True},{'type':'object'}),{'ok':True})
            args=request.call_args;self.assertEqual(args.args[0],a.API+'/responses');self.assertIs(args.kwargs['body']['store'],False);self.assertIs(args.kwargs['body']['stream'],True)
            self.assertNotIn('tools',args.kwargs['body']);self.assertNotIn('previous_response_id',args.kwargs['body'])
        for events in ([{'type':'response.output_text.delta','delta':'{}'}],[{'type':'response.failed','response':{'error':{'code':'subscription_sharing_usage_limit_exceeded'}}}]):
            with patch.object(self.client,'access_token',return_value='SYNTHETIC_ACCESS'),patch.object(self.client,'request',return_value=self.stream(events)):
                with self.assertRaises(a.ChatGPTError):self.client.infer('available-model','instructions',{}, {})

    def test_low_effort_is_sent_and_failed_stream_cannot_reuse_success_metrics(self):
        events=[{'type':'response.output_text.delta','delta':'{}'},{'type':'response.completed','response':{'status':'completed','output':[]}}]
        with patch.object(self.client,'access_token',return_value='SYNTHETIC_ACCESS'),patch.object(self.client,'request',return_value=self.stream(events)) as request:
            self.client.infer('available-model','instructions',{}, {},reasoning_effort='low')
            self.assertEqual(request.call_args.kwargs['body']['reasoning'],{'effort':'low'})
            self.assertGreaterEqual(self.client.last_inference_stats['elapsed_seconds'],0)
        with patch.object(self.client,'access_token',return_value='SYNTHETIC_ACCESS'),patch.object(self.client,'request',return_value=self.stream(events[:1])):
            with self.assertRaises(a.ChatGPTError):self.client.infer('available-model','instructions',{}, {})
            self.assertIsNone(self.client.last_inference_stats)
