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
  @Test public void diagnosticQrDecodesToEmailWithOnlyRecentEvents()throws Exception{
    JSONArray events=new JSONArray();
    for(int i=1;i<=20;i++)events.put(new JSONObject().put("utc_epoch",100000+i)
        .put("provider","GEMINI").put("stage","provider_response")
        .put("result","gemini_draft_incomplete").put("elapsed_ms",9999)
        .put("prompt","private-prompt"));
    String report=new JSONObject().put("app_version","0.19.62").put("android_api",33)
        .put("events",events).put("api_key","private-key").toString();
    com.google.zxing.common.BitMatrix matrix=PlanningDiagnosticQr.matrix(report,512);
    int side=matrix.getWidth();
    int[] pixels=new int[side*side];
    for(int y=0;y<side;y++)for(int x=0;x<side;x++)pixels[y*side+x]=matrix.get(x,y)?0xff000000:0xffffffff;
    String scanned=new com.google.zxing.qrcode.QRCodeReader().decode(new com.google.zxing.BinaryBitmap(
        new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(side,side,pixels)))).getText();
    assertEquals(PlanningDiagnosticQr.mailto(report),scanned);
    assertTrue(scanned.startsWith("mailto:companion@rommelfangen.de?"));
    String body=java.net.URLDecoder.decode(scanned.split("&body=",2)[1],"UTF-8");
    assertTrue(body.contains("8/20"));
    assertTrue(body.contains("100013 GEMINI"));
    assertTrue(body.contains("100020 GEMINI"));
    assertFalse(body.contains("100012 GEMINI"));
    assertFalse(body.contains("private-"));
  }

  @Test public void diagnosticsNeverExportUnrecognizedExceptionText(){
    assertEquals("failed",PlanningDiagnostics.outcome(new IOException("key=secret prompt=personal")));
    assertEquals("http_429",PlanningDiagnostics.outcome(new IOException("planning_provider_http_429")));
    assertEquals("gemini_draft_incomplete",PlanningDiagnostics.outcome(new IOException("gemini_draft_incomplete")));
  }

  @Test public void geminiUsesStructuredOutputAndRejectsBlockedOrTruncatedDrafts()throws Exception{
    JSONObject schema=new JSONObject().put("type","object");
    JSONObject request=DeviceGemini.request("Draft instructions",new JSONObject(),schema);
    assertEquals("application/json",request.getJSONObject("generationConfig").getString("responseMimeType"));
    assertEquals("object",request.getJSONObject("generationConfig").getJSONObject("responseJsonSchema").getString("type"));
    JSONArray parts=new JSONArray().put(new JSONObject().put("thought",true).put("text","private reasoning"))
        .put(new JSONObject().put("text",new JSONObject().put("result","draft").toString()));
    JSONObject candidate=new JSONObject().put("finishReason","STOP").put("content",new JSONObject().put("parts",parts));
    JSONObject response=new JSONObject().put("candidates",new JSONArray().put(candidate));
    assertEquals("draft",DeviceGemini.parse(response).getString("result"));
    for(String reason:new String[]{"SAFETY","MAX_TOKENS"}){
      candidate.put("finishReason",reason);
      try{DeviceGemini.parse(response);fail("Incomplete draft accepted");}
      catch(IOException expected){assertEquals("gemini_draft_incomplete",expected.getMessage());}
    }
  }

  @Test public void claudeUsesTheExistingDraftSchemaAndRejectsIncompleteResponses()throws Exception{
    JSONObject schema=new JSONObject().put("type","object");
    JSONObject input=new JSONObject().put("duration_minutes",45);
    JSONObject payload=DeviceClaude.request("Draft instructions",input,schema);
    assertEquals(DeviceClaude.MODEL,payload.getString("model"));
    assertEquals("Draft instructions",payload.getString("system"));
    assertEquals(input.toString(),payload.getJSONArray("messages").getJSONObject(0).getString("content"));
    assertEquals("object",payload.getJSONObject("output_config").getJSONObject("format").getJSONObject("schema").getString("type"));
    JSONObject response=new JSONObject().put("stop_reason","end_turn").put("content",new JSONArray()
        .put(new JSONObject().put("type","text").put("text",new JSONObject().put("result","draft").toString())));
    assertEquals("draft",DeviceClaude.parse(response).getString("result"));
    for(String stop:new String[]{"max_tokens","refusal"}){
      try{DeviceClaude.parse(response.put("stop_reason",stop));fail("Incomplete draft accepted");}
      catch(IOException expected){assertEquals("claude_draft_incomplete",expected.getMessage());}
    }
  }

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
