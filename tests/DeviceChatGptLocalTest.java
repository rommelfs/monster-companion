package de.monstercompanion.app;

import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33)
public class DeviceChatGptLocalTest {
  @Test public void initialRegistrationAndRenewalHaveSeparateIdentifiers()throws Exception{
    DeviceChatGpt.Attempt first=new DeviceChatGpt.Attempt(19062,"urn:uuid:fixture","","");
    DeviceChatGpt.Attempt next=new DeviceChatGpt.Attempt(19063,"urn:uuid:fixture","oaiapp_fixture","adult-fixture");
    Uri begin=Uri.parse(first.url),renew=Uri.parse(next.url);
    assertEquals("dynamic_agent_client",begin.getQueryParameter("client_id"));
    assertEquals("Monster Companion",begin.getQueryParameter("agent_name_hint"));
    assertEquals("http://127.0.0.1:19062/auth/callback",begin.getQueryParameter("redirect_uri"));
    assertEquals("S256",begin.getQueryParameter("code_challenge_method"));
    assertNotEquals(first.verifier,begin.getQueryParameter("code_challenge"));
    assertNotEquals(first.state,next.state);
    assertNotEquals(first.nonce,next.nonce);
    assertEquals("oaiapp_fixture",renew.getQueryParameter("client_id"));
    assertNull(renew.getQueryParameter("agent_name_hint"));
    assertEquals("oaiapp_fixture",next.acceptClient(null));
    assertThrows(IOException.class,()->next.acceptClient("oaiapp_other"));
    assertThrows(IOException.class,()->first.acceptClient("dynamic_agent_client"));
    assertFalse(DeviceChatGpt.allowsPlan("openid email profile"));
    assertFalse(DeviceChatGpt.allowsPlan("openid chatgpt.tokens.use.direct"));
    assertTrue(DeviceChatGpt.allowsPlan("openid resource.invoke chatgpt.tokens.use.direct"));
  }

  @Test public void callbackRequiresExactLoopbackHostPathAndOneMatchingState()throws Exception{
    assertEquals("sample-code",callback("/auth/callback?state=sample-state&code=sample-code","127.0.0.1:19062").getQueryParameter("code"));
    assertThrows(IOException.class,()->callback("/auth/callback?state=wrong&code=x","127.0.0.1:19062"));
    assertThrows(IOException.class,()->callback("/auth/callback?state=sample-state&state=sample-state&code=x","127.0.0.1:19062"));
    assertThrows(IOException.class,()->callback("/auth/callback?state=sample-state&code=x&error=access_denied","127.0.0.1:19062"));
    assertThrows(IOException.class,()->callback("/other?state=sample-state&code=x","127.0.0.1:19062"));
    assertThrows(IOException.class,()->callback("/auth/callback?state=sample-state&code=x","localhost:19062"));
  }

  private static Uri callback(String path,String host)throws Exception{
    String message="GET "+path+" HTTP/1.1\r\nHost: "+host+"\r\n\r\n";
    return ChatGptAccountActivity.readCallback(new ByteArrayInputStream(message.getBytes(StandardCharsets.US_ASCII)),19062,"sample-state");
  }

  @Test public void onlyCompletedResponsesCanBecomeDraftInput()throws Exception{
    JSONObject output=new JSONObject().put("type","message").put("content",new JSONArray()
        .put(new JSONObject().put("type","output_text").put("text","{\"result\":\"draft\"}")));
    JSONObject response=new JSONObject().put("status","completed").put("output",new JSONArray().put(output));
    String partial="data: {\"type\":\"response.output_text.delta\",\"delta\":\"{}\"}\n\n";
    assertThrows(IOException.class,()->DeviceChatGpt.completeResponse(stream(partial+"data: [DONE]\n\n")));
    JSONObject event=new JSONObject().put("type","response.completed").put("response",response);
    assertEquals("draft",DeviceChatGpt.completeResponse(stream(partial+"data: "+event+"\n\n")).getString("result"));
    response.put("status","incomplete");
    assertThrows(IOException.class,()->DeviceChatGpt.completeResponse(stream("data: "+event+"\n\n")));
    response.put("status","completed");
    output.put("content",new JSONArray().put(new JSONObject().put("type","refusal")));
    assertThrows(IOException.class,()->DeviceChatGpt.completeResponse(stream("data: "+event+"\n\n")));
  }

  private static ByteArrayInputStream stream(String value){
    return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
  }

  @Test public void signedIdentityIsBoundToOpenAiClientExpiryAndAuthorizationAttempt()throws Exception{
    long now=2_000_000_000;
    KeyPair pair=KeyPairGenerator.getInstance("RSA").generateKeyPair();
    RSAPublicKey publicKey=(RSAPublicKey)pair.getPublic();
    JSONArray keys=new JSONArray().put(new JSONObject().put("kty","RSA").put("alg","RS256").put("kid","fixture")
        .put("n",encoded(publicKey.getModulus().toByteArray())).put("e",encoded(publicKey.getPublicExponent().toByteArray())));
    JSONObject claims=new JSONObject().put("iss",DeviceChatGpt.AUTH).put("aud","oaiapp_fixture")
        .put("iat",now-10).put("exp",now+600).put("nonce","fixture-nonce").put("sub","fixture-owner");
    String signed=jwt(pair,claims);
    assertEquals("fixture-owner",DeviceChatGpt.verifyIdentity(signed,keys,"oaiapp_fixture","fixture-nonce",now).getString("sub"));
    assertThrows(IOException.class,()->DeviceChatGpt.verifyIdentity(signed,keys,"oaiapp_other","fixture-nonce",now));
    assertThrows(IOException.class,()->DeviceChatGpt.verifyIdentity(signed,keys,"oaiapp_fixture","different-nonce",now));
    assertThrows(IOException.class,()->DeviceChatGpt.verifyIdentity(signed,keys,"oaiapp_fixture","fixture-nonce",now+601));
    String wrongIssuer=jwt(pair,claims.put("iss","https://invalid.example"));
    assertThrows(IOException.class,()->DeviceChatGpt.verifyIdentity(wrongIssuer,keys,"oaiapp_fixture","fixture-nonce",now));
    String modified=signed.substring(0,signed.lastIndexOf('.')+1)+encoded(new byte[256]);
    assertThrows(IOException.class,()->DeviceChatGpt.verifyIdentity(modified,keys,"oaiapp_fixture","fixture-nonce",now));
  }

  private static String jwt(KeyPair pair,JSONObject claims)throws Exception{
    String header=encoded("{\"alg\":\"RS256\",\"kid\":\"fixture\"}".getBytes(StandardCharsets.UTF_8));
    String payload=header+"."+encoded(claims.toString().getBytes(StandardCharsets.UTF_8));
    Signature signer=Signature.getInstance("SHA256withRSA");
    signer.initSign(pair.getPrivate());
    signer.update(payload.getBytes(StandardCharsets.US_ASCII));
    return payload+"."+encoded(signer.sign());
  }

  private static String encoded(byte[] data){return Base64.getUrlEncoder().withoutPadding().encodeToString(data);}
}
