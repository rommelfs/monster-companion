package de.monstercompanion.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Public-client Sign in with ChatGPT on this device. No desktop credentials are imported. */
final class DeviceChatGpt {
  static final String AUTH="https://auth.openai.com";
  static final String API="https://api.openai.com/v1";
  static final String USAGE="https://chatgpt.com/settings/usage";
  static final String CALLBACK_PATH="/auth/callback";
  private static final String TOKEN=AUTH+"/api/accounts/oauth/token";
  private static final String DYNAMIC_CLIENT="dynamic_agent_client";
  private static final String SCOPES="openid profile email offline_access resource.invoke chatgpt.tokens.use.direct";
  private static final String KEY_ALIAS="monster-companion-chatgpt";
  private static final Object SESSION_LOCK=new Object();
  private static final SecureRandom RANDOM=new SecureRandom();
  private static final int URL64=Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING;

  private final File connectionFile;
  private final android.content.SharedPreferences registration;

  DeviceChatGpt(Context context){
    connectionFile=new File(context.getFilesDir(),"device-chatgpt-session.json");
    registration=context.getSharedPreferences("device-chatgpt-registration",Context.MODE_PRIVATE);
  }

  static final class Attempt {
    final String state=randomSecret(),nonce=randomSecret(),verifier=randomSecret();
    final String redirect,url,clientId,expectedSubject;

    Attempt(int port,String hostId,String clientId,String expectedSubject)throws Exception{
      if(port<1||port>65535)throw new IllegalArgumentException();
      this.clientId=clientId;
      this.expectedSubject=expectedSubject;
      redirect="http://127.0.0.1:"+port+CALLBACK_PATH;
      String values=form("client_id",clientId.isEmpty()?DYNAMIC_CLIENT:clientId,
          "ext_agent_host_id",hostId,"response_type","code","redirect_uri",redirect,
          "scope",SCOPES,"resource",API,"state",state,"nonce",nonce,
          "code_challenge_method","S256","code_challenge",sha256(verifier));
      if(clientId.isEmpty())values+="&"+form("agent_name_hint","Monster Companion");
      url=AUTH+"/api/accounts/authorize?"+values;
    }

    String acceptClient(String returned)throws IOException{
      String issued=returned==null||returned.isEmpty()?clientId:returned;
      if(!issued.matches("[A-Za-z0-9._:-]{3,200}")||DYNAMIC_CLIENT.equals(issued)
          ||(!clientId.isEmpty()&&!clientId.equals(issued)))throw new IOException("client_mismatch");
      return issued;
    }
  }

  Attempt begin(int port,boolean newAccount)throws Exception{
    synchronized(SESSION_LOCK){
      String hostId=registration.getString("host_id","");
      if(hostId.isEmpty()){
        hostId="urn:uuid:"+UUID.randomUUID();
        if(!registration.edit().putString("host_id",hostId).commit())throw new IOException("registration_storage");
      }
      String client=registration.getString("client_id","");
      String subject=registration.getString("subject","");
      return new Attempt(port,hostId,newAccount?"":client,newAccount?"":subject);
    }
  }

  void connect(Attempt attempt,String code,String returnedClient,BooleanSupplier active)throws Exception{
    synchronized(SESSION_LOCK){
      if(connectionFile.exists()&&(attempt.clientId.isEmpty()||!attempt.clientId.equals(registration.getString("client_id",""))))
        throw new IOException("sign_out_first");
      String client=attempt.acceptClient(returnedClient);
      if(code==null||code.isEmpty()||code.length()>4096)throw new IOException("authorization_code_missing");
      JSONObject tokens=json(TOKEN,form("grant_type","authorization_code","client_id",client,"code",code,
          "code_verifier",attempt.verifier,"redirect_uri",attempt.redirect,"resource",API),null);
      JSONObject session=accept(tokens,client,attempt.expectedSubject,attempt.nonce,null);
      if(!active.getAsBoolean())throw new IOException("login_cancelled");
      writeSession(session);
      if(!registration.edit().putString("client_id",client).putString("subject",session.getString("sub")).commit()){
        connectionFile.delete();
        throw new IOException("registration_storage");
      }
    }
  }

  boolean connected(){return connectionFile.isFile();}

  boolean hasRegistration(){return !registration.getString("client_id","").isEmpty();}

  String savedEmail()throws Exception{
    synchronized(SESSION_LOCK){return readSession().optString("email","");}
  }

  int availableModelCount()throws Exception{
    synchronized(SESSION_LOCK){
      return planningModels().length();
    }
  }

  private static ArrayList<JSONObject> models(String token)throws Exception{
    JSONArray rows=json(API+"/models",null,token).getJSONArray("models");
    ArrayList<JSONObject> visible=new ArrayList<>();
    for(int i=0;i<rows.length();i++){
      JSONObject model=rows.getJSONObject(i);
      if("list".equals(model.optString("visibility"))&&!model.optString("slug").isEmpty())visible.add(model);
    }
    if(visible.isEmpty())throw new IOException("no_models");
    return visible;
  }

  JSONArray planningModels()throws Exception{
    synchronized(SESSION_LOCK){return new JSONArray(models(accessToken()));}
  }

  /** Receives only the projected input of an authorized adult planning request. */
  JSONObject completeDraft(String model,String effort,String instructions,JSONObject projectedInput,JSONObject responseSchema)throws Exception{
    synchronized(SESSION_LOCK){
      String token=accessToken();
      if(!model.matches("[a-zA-Z0-9._-]{1,120}")||!(effort.isEmpty()||"low".equals(effort)))throw new IOException("invalid_planning_model");
      JSONObject body=new JSONObject().put("model",model).put("instructions",instructions)
          .put("input",new JSONArray().put(new JSONObject().put("role","user").put("content",projectedInput.toString())))
          .put("store",false).put("stream",true)
          .put("text",new JSONObject().put("format",new JSONObject().put("type","json_schema").put("name","training_draft")
              .put("strict",true).put("schema",responseSchema)));
      if(!effort.isEmpty())body.put("reasoning",new JSONObject().put("effort",effort));
      HttpURLConnection connection=connection(API+"/responses",token);
      try{
        connection.setRequestProperty("Accept","text/event-stream");
        connection.setReadTimeout(30000);
        send(connection,"application/json",body.toString());
        int status=connection.getResponseCode();
        if(status!=200)throw new IOException("openai_http_"+status);
        try(InputStream input=connection.getInputStream()){return completeResponse(input);}
      }finally{connection.disconnect();}
    }
  }


  static JSONObject completeResponse(InputStream raw)throws Exception{
    InputStream input=new java.io.BufferedInputStream(raw);
    int total=0;
    long deadline=android.os.SystemClock.elapsedRealtime()+120000;
    ByteArrayOutputStream line=new ByteArrayOutputStream();
    StringBuilder event=new StringBuilder();
    while(!Thread.currentThread().isInterrupted()&&android.os.SystemClock.elapsedRealtime()<deadline){
      int value=input.read();
      if(value<0)break;
      if(++total>4_000_000||line.size()>1_000_000)throw new IOException("response_too_large");
      if(value!='\n'){
        line.write(value);
        continue;
      }
      String row=new String(line.toByteArray(),StandardCharsets.UTF_8).trim();
      line.reset();
      if(row.startsWith("data:")){
        if(event.length()>0)event.append('\n');
        event.append(row.substring(5).trim());
      }else if(row.isEmpty()&&event.length()>0){
        if("[DONE]".contentEquals(event))break;
        JSONObject document=new JSONObject(event.toString());
        event.setLength(0);
        String type=document.optString("type");
        if("response.failed".equals(type)||"response.incomplete".equals(type)||"error".equals(type))
          throw new IOException("inference_failed");
        if("response.completed".equals(type))return completedDraft(document.getJSONObject("response"));
      }
    }
    throw new IOException("inference_incomplete");
  }

  private static JSONObject completedDraft(JSONObject response)throws Exception{
    if(!"completed".equals(response.optString("status")))throw new IOException("inference_incomplete");
    StringBuilder result=new StringBuilder();
    JSONArray output=response.getJSONArray("output");
    for(int i=0;i<output.length();i++){
      JSONObject item=output.getJSONObject(i);
      if(!"message".equals(item.optString("type")))continue;
      JSONArray contents=item.getJSONArray("content");
      for(int j=0;j<contents.length();j++){
        JSONObject content=contents.getJSONObject(j);
        String type=content.optString("type");
        if("refusal".equals(type))throw new IOException("inference_refused");
        if("output_text".equals(type))result.append(content.getString("text"));
        if(result.length()>200000)throw new IOException("draft_too_large");
      }
    }
    return new JSONObject(result.toString());
  }

  /** Sign-out clears local credentials even if the server could not confirm revocation. */
  boolean signOut()throws Exception{
    synchronized(SESSION_LOCK){
      boolean revoked=false;
      try{
        JSONObject session=readSession();
        if(!session.has("refresh_token"))return true;
        String endpoint=json(AUTH+"/.well-known/openid-configuration",null,null).getString("revocation_endpoint");
        if(!endpoint.startsWith(AUTH+"/"))throw new IOException("revocation_endpoint");
        request(endpoint,form("token",session.getString("refresh_token"),"token_type_hint","refresh_token",
            "client_id",session.getString("client_id")),null,1024);
        revoked=true;
      }catch(Exception unavailable){
        // The activity reports an unconfirmed remote sign-out without exposing token details.
      }finally{
        if(connectionFile.exists()&&!connectionFile.delete())throw new IOException("local_signout_failed");
      }
      return revoked;
    }
  }

  private String accessToken()throws Exception{
    JSONObject session=readSession();
    if(!session.has("access_token"))throw new IOException("sign_in_required");
    if(session.getLong("expires_at")<=now()+60){
      String client=session.getString("client_id");
      JSONObject reply=json(TOKEN,form("grant_type","refresh_token","client_id",client,
          "refresh_token",session.getString("refresh_token"),"resource",API),null);
      session=accept(reply,client,session.getString("sub"),null,session);
      writeSession(session);
    }
    return session.getString("access_token");
  }

  private JSONObject accept(JSONObject tokens,String client,String subject,String nonce,JSONObject previous)throws Exception{
    String access=tokens.optString("access_token","");
    String refresh=tokens.optString("refresh_token","");
    long ttl=tokens.optLong("expires_in",0);
    if(!"Bearer".equalsIgnoreCase(tokens.optString("token_type"))||!singleLine(access)||ttl<=0||ttl>86400)
      throw new IOException("invalid_token_response");
    if(refresh.isEmpty()&&previous!=null)refresh=previous.optString("refresh_token","");
    if(!singleLine(refresh))throw new IOException("missing_refresh_token");
    String scope=tokens.optString("scope",previous==null?"":previous.getString("scope"));
    if(!allowsPlan(scope))throw new IOException("plan_permission_missing");
    JSONObject identity=previous;
    String idToken=tokens.optString("id_token","");
    if(!idToken.isEmpty()){
      identity=verifyIdentity(idToken,json(AUTH+"/.well-known/jwks.json",null,null).getJSONArray("keys"),client,nonce,now());
    }else if(nonce!=null||identity==null)throw new IOException("identity_missing");
    if(!subject.isEmpty()&&!subject.equals(identity.getString("sub")))throw new IOException("account_mismatch");
    return new JSONObject().put("client_id",client).put("sub",identity.getString("sub")).put("email",identity.optString("email",""))
        .put("access_token",access).put("refresh_token",refresh).put("scope",scope).put("expires_at",now()+ttl);
  }

  static boolean allowsPlan(String scope){
    HashSet<String> values=new HashSet<>(Arrays.asList(scope.trim().split("\\s+")));
    return values.contains("chatgpt.tokens.use.direct")&&values.contains("resource.invoke");
  }

  static JSONObject verifyIdentity(String token,JSONArray keys,String client,String nonce,long now)throws Exception{
    if(token.length()>32000)throw new IOException("identity_size");
    String[] parts=token.split("\\.",-1);
    if(parts.length!=3)throw new IOException("identity_format");
    JSONObject header=new JSONObject(new String(Base64.decode(parts[0],URL64),StandardCharsets.UTF_8));
    String algorithm=header.optString("alg"),kid=header.optString("kid");
    if(kid.isEmpty()||!("RS256".equals(algorithm)||"ES256".equals(algorithm)))throw new IOException("identity_algorithm");
    JSONObject key=null;
    for(int i=0;i<keys.length();i++){
      JSONObject candidate=keys.getJSONObject(i);
      if(kid.equals(candidate.optString("kid"))&&"sig".equals(candidate.optString("use","sig"))
          &&algorithm.equals(candidate.optString("alg",algorithm))){
        if(key!=null)throw new IOException("identity_key_ambiguous");
        key=candidate;
      }
    }
    if(key==null)throw new IOException("identity_key_missing");
    PublicKey publicKey;
    byte[] signature=Base64.decode(parts[2],URL64);
    if("RS256".equals(algorithm)){
      if(!"RSA".equals(key.optString("kty")))throw new IOException("identity_key_type");
      BigInteger n=unsigned(key.getString("n"));
      if(n.bitLength()<2048||n.bitLength()>8192)throw new IOException("identity_key_size");
      publicKey=KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n,unsigned(key.getString("e"))));
    }else{
      if(!"EC".equals(key.optString("kty"))||!"P-256".equals(key.optString("crv")))throw new IOException("identity_key_type");
      AlgorithmParameters parameters=AlgorithmParameters.getInstance("EC");
      parameters.init(new ECGenParameterSpec("secp256r1"));
      ECPoint point=new ECPoint(unsigned(key.getString("x")),unsigned(key.getString("y")));
      publicKey=KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point,parameters.getParameterSpec(ECParameterSpec.class)));
      signature=ecdsa(signature);
    }
    Signature verifier=Signature.getInstance("RS256".equals(algorithm)?"SHA256withRSA":"SHA256withECDSA");
    verifier.initVerify(publicKey);
    verifier.update((parts[0]+"."+parts[1]).getBytes(StandardCharsets.US_ASCII));
    if(!verifier.verify(signature))throw new IOException("identity_signature");
    JSONObject claims=new JSONObject(new String(Base64.decode(parts[1],URL64),StandardCharsets.UTF_8));
    Object aud=claims.opt("aud");
    boolean audience=client.equals(aud);
    if(aud instanceof JSONArray){
      JSONArray targets=(JSONArray)aud;
      for(int i=0;i<targets.length();i++)if(client.equals(targets.optString(i)))
        audience=targets.length()==1||client.equals(claims.optString("azp"));
    }
    if(!AUTH.equals(claims.optString("iss"))||!audience||!client.equals(claims.optString("azp",client))
        ||claims.getLong("exp")<=now||claims.getLong("iat")>now+30||claims.getLong("iat")<=0
        ||!singleLine(claims.optString("sub"))||claims.optLong("nbf",0)>now+30
        ||nonce!=null&&!sameSecret(nonce,claims.optString("nonce")))throw new IOException("identity_claims");
    return new JSONObject().put("sub",claims.getString("sub")).put("email",claims.optString("email",""));
  }

  private static byte[] ecdsa(byte[] raw)throws IOException{
    if(raw.length!=64)throw new IOException("identity_signature_format");
    byte[] r=new BigInteger(1,Arrays.copyOfRange(raw,0,32)).toByteArray();
    byte[] s=new BigInteger(1,Arrays.copyOfRange(raw,32,64)).toByteArray();
    ByteArrayOutputStream der=new ByteArrayOutputStream();
    der.write(0x30);der.write(r.length+s.length+4);
    der.write(0x02);der.write(r.length);der.write(r,0,r.length);
    der.write(0x02);der.write(s.length);der.write(s,0,s.length);
    return der.toByteArray();
  }

  private static BigInteger unsigned(String value){return new BigInteger(1,Base64.decode(value,URL64));}

  private static long now(){return System.currentTimeMillis()/1000;}

  private static JSONObject json(String address,String form,String token)throws Exception{
    return new JSONObject(new String(request(address,form,token,2_000_000),StandardCharsets.UTF_8));
  }

  private static HttpURLConnection connection(String address,String token)throws IOException{
    URL url=new URL(address);
    String host=url.getHost();
    if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||(url.getPort()!=-1&&url.getPort()!=443)
        ||!("auth.openai.com".equals(host)||"api.openai.com".equals(host))
        ||token!=null&&(!"api.openai.com".equals(host)||!singleLine(token)))throw new IOException("endpoint_rejected");
    HttpURLConnection conn=(HttpURLConnection)url.openConnection();
    conn.setInstanceFollowRedirects(false);
    conn.setConnectTimeout(12000);
    conn.setReadTimeout(15000);
    conn.setRequestProperty("Accept","application/json");
    if(token!=null)conn.setRequestProperty("Authorization","Bearer "+token);
    return conn;
  }

  private static void send(HttpURLConnection conn,String type,String payload)throws IOException{
    byte[] body=payload.getBytes(StandardCharsets.UTF_8);
    conn.setRequestMethod("POST");
    conn.setDoOutput(true);
    conn.setRequestProperty("Content-Type",type);
    conn.setFixedLengthStreamingMode(body.length);
    try(java.io.OutputStream out=conn.getOutputStream()){out.write(body);}
  }

  private static byte[] request(String address,String form,String token,int limit)throws IOException{
    HttpURLConnection conn=connection(address,token);
    try{
      if(form!=null)send(conn,"application/x-www-form-urlencoded",form);
      int status=conn.getResponseCode();
      if(status!=200)throw new IOException("openai_http_"+status);
      try(InputStream input=conn.getInputStream()){
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        for(int count;(count=input.read(buffer))!=-1;){
          if(output.size()+count>limit)throw new IOException("response_too_large");
          output.write(buffer,0,count);
        }
        return output.toByteArray();
      }
    }finally{conn.disconnect();}
  }

  private JSONObject readSession()throws Exception{
    return readProtected(connectionFile);
  }

  static synchronized JSONObject readProtected(File file)throws Exception{
    if(!file.exists())return new JSONObject();
    JSONObject stored=new JSONObject(ParentStore.read(file));
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(stored.getString("iv"),Base64.NO_WRAP)));
    byte[] plaintext=cipher.doFinal(Base64.decode(stored.getString("sealed"),Base64.NO_WRAP));
    try{return new JSONObject(new String(plaintext,StandardCharsets.UTF_8));}
    finally{Arrays.fill(plaintext,(byte)0);}
  }

  private void writeSession(JSONObject session)throws Exception{
    writeProtected(connectionFile,session);
  }

  static synchronized void writeProtected(File file,JSONObject session)throws Exception{
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE,key());
    byte[] plaintext=session.toString().getBytes(StandardCharsets.UTF_8);
    try{
      JSONObject stored=new JSONObject().put("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
          .put("sealed",Base64.encodeToString(cipher.doFinal(plaintext),Base64.NO_WRAP));
      ParentStore.write(file,stored.toString());
    }finally{Arrays.fill(plaintext,(byte)0);}
  }

  private static synchronized SecretKey key()throws Exception{
    KeyStore store=KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    if(store.containsAlias(KEY_ALIAS))return (SecretKey)store.getKey(KEY_ALIAS,null);
    KeyGenerator generator=KeyGenerator.getInstance("AES","AndroidKeyStore");
    generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
    return generator.generateKey();
  }

  static boolean sameSecret(String expected,String received){
    return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),received.getBytes(StandardCharsets.UTF_8));
  }

  private static boolean singleLine(String value){
    return !value.isEmpty()&&value.length()<=32000&&value.indexOf('\r')<0&&value.indexOf('\n')<0;
  }

  private static String randomSecret(){
    byte[] bytes=new byte[32];RANDOM.nextBytes(bytes);return Base64.encodeToString(bytes,URL64);
  }

  private static String sha256(String value)throws Exception{
    return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)),URL64);
  }

  private static String form(String... pairs)throws IOException{
    ArrayList<String> pieces=new ArrayList<>();
    for(int i=0;i<pairs.length;i+=2)
      pieces.add(URLEncoder.encode(pairs[i],"UTF-8")+"="+URLEncoder.encode(pairs[i+1],"UTF-8"));
    return String.join("&",pieces);
  }
}
