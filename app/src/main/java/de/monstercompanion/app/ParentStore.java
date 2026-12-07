package de.monstercompanion.app;

import android.content.Context;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.UUID;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

/** App-private parent credentials and authenticated, immutable review/approval records. */
final class ParentStore {
  static final long SESSION_MS=120000;
  final Context context;
  final File root;
  final String alias;
  boolean unlocked;
  long touched;
  ParentStore(Context context) throws Exception { this(context,"parent"); }
  ParentStore(Context context,String namespace) throws Exception {
    this.context=context;root=new File(context.getFilesDir(),namespace);root.mkdirs();
    alias="monster-companion-"+namespace;
  }
  static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
  static String hex(byte[] data) {
    StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();
  }
  static String hash(String s) throws Exception {return hex(MessageDigest.getInstance("SHA-256").digest(bytes(s)));}
  static byte[] random(int n) {byte[] b=new byte[n];new SecureRandom().nextBytes(b);return b;}
  static String b64(byte[] b) {return Base64.encodeToString(b,Base64.NO_WRAP);}
  static byte[] un64(String s) {return Base64.decode(s,Base64.NO_WRAP);}
  static boolean equal(String a,String b) {return a!=null&&b!=null&&MessageDigest.isEqual(bytes(a),bytes(b));}
  static String read(File file) throws Exception {
    try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
      byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4000000)throw new IOException("Datei zu groß");out.write(b,0,n);}
      return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
  }
  static void write(File file,String value) throws Exception {
    AtomicFile atomic=new AtomicFile(file);FileOutputStream stream=atomic.startWrite();
    try {stream.write(bytes(value));atomic.finishWrite(stream);}catch(Exception e){atomic.failWrite(stream);throw e;}
  }
  static void writeIfChanged(File file,String value) throws Exception {
    if(file.isFile()&&value.equals(read(file)))return;
    write(file,value);
  }
  JSONObject state() throws Exception {File f=new File(root,"credentials.json");return f.exists()?new JSONObject(read(f)):new JSONObject();}
  void save(JSONObject value) throws Exception {write(new File(root,"credentials.json"),value.toString());}
  SecretKey wrappingKey() throws Exception {
    KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
    if(!store.containsAlias(alias)) {
      KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
      gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());gen.generateKey();
    }
    return (SecretKey)store.getKey(alias,null);
  }
  String mac(String value) throws Exception {
    JSONObject state=state();Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE,wrappingKey(),new GCMParameterSpec(128,un64(state.getString("iv"))));
    byte[] secret=c.doFinal(un64(state.getString("wrapped_secret")));
    try {Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret,"HmacSHA256"));return hex(mac.doFinal(bytes(value)));}
    finally {java.util.Arrays.fill(secret,(byte)0);}
  }
  JSONObject localPlanningPair() throws Exception {
    JSONObject state=state();
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE,wrappingKey(),new GCMParameterSpec(128,un64(state.getString("iv"))));
    byte[] secret=cipher.doFinal(un64(state.getString("wrapped_secret")));
    try{return new JSONObject().put("device_id",state.getString("device_id")).put("secret",b64(secret));}
    finally{java.util.Arrays.fill(secret,(byte)0);}
  }
  boolean paired() throws Exception {return state().has("device_id");}
  boolean configured() throws Exception {return state().has("pin_hash");}
  boolean pinRequired() throws Exception {return state().optBoolean("pin_required",true);}
  boolean childApprovalRequired() throws Exception {return state().optBoolean("child_approval_required",true);}
  void setPolicy(boolean pin,boolean approval) throws Exception {
    if(!paired())throw new SecurityException("Bitte zuerst mit dem Rechner koppeln.");
    if(pinRequired()&&configured())require();
    JSONObject state=state();int revision=state.optInt("policy_revision",0);
    if(revision==Integer.MAX_VALUE)throw new SecurityException("Einstellungen müssen am Rechner geprüft werden.");
    state.put("pin_required",pin).put("child_approval_required",approval).put("policy_revision",revision+1);save(state);lock();publishPolicy();
  }
  void publishPolicy() throws Exception {
    JSONObject state=state();if(!state.has("policy_revision"))return;
    JSONObject policy=new JSONObject().put("schema_version",1).put("purpose","family_policy").put("device_id",state.getString("device_id"))
        .put("revision",state.getInt("policy_revision")).put("child_approval_required",childApprovalRequired());
    String raw=policy.toString();File external=context.getExternalFilesDir(null);if(external==null)throw new IOException("Abgleichordner fehlt");
    write(new File(external,"family-policy.json"),new JSONObject().put("payload",raw).put("mac",mac(raw)).toString());
  }
  boolean optionalPlanAllowed(JSONObject bundle,JSONObject profile,JSONObject plan) throws Exception {
    JSONObject policy=bundle.optJSONObject("family_policy");
    return !childApprovalRequired()&&profile.optString("role").equals("child")&&!plan.optBoolean("approved")&&plan.optBoolean("approval_optional")
        &&current(bundle)&&profile.optBoolean("context_ready")&&equal(profile.optString("constraints_hash"),plan.optString("constraints_hash",null))
        &&policy!=null&&!policy.optBoolean("child_approval_required",true)&&policy.optInt("revision",-1)==state().optInt("policy_revision",0)
        &&equal(policy.optString("device_id"),state().optString("device_id"));
  }
  void setPinRequired(boolean required) throws Exception {
    if(!paired())throw new SecurityException("Bitte zuerst mit dem Rechner koppeln.");
    if(pinRequired()&&configured())require();
    JSONObject state=state();state.put("pin_required",required);save(state);lock();
  }
  void openWithoutPin() throws Exception {
    if(!paired()||pinRequired())throw new SecurityException("PIN erforderlich.");
    unlocked=true;touched=SystemClock.elapsedRealtime();
  }
  void importInputs() throws Exception {
    File external=context.getExternalFilesDir(null);if(external==null)return;
    if(paired())publishPolicy();
    File setup=new File(external,"parent-setup.json");
    if(setup.exists()) {
      if(!paired()) {
        JSONObject input=new JSONObject(read(setup));byte[] secret=un64(input.getString("secret"));
        if(input.getInt("schema_version")!=1||secret.length!=32||!input.getString("enrollment_hash").matches("[0-9a-f]{64}"))throw new SecurityException("Einrichtung ungültig");
        UUID.fromString(input.getString("device_id"));
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,wrappingKey());
        JSONObject state=new JSONObject().put("device_id",input.getString("device_id")).put("enrollment_hash",input.getString("enrollment_hash"))
            .put("iv",b64(cipher.getIV())).put("wrapped_secret",b64(cipher.doFinal(secret)));
        java.util.Arrays.fill(secret,(byte)0);save(state);
      }
      if(!setup.delete())throw new IOException("Einrichtungsdatei konnte nicht entfernt werden");
    }
    File input=DevicePlanning.file(context,"parent-review.json");
    if(input.exists()&&paired()) {
      JSONObject envelope=new JSONObject(read(input));JSONObject payload=verify(envelope);
      if(!state().getString("device_id").equals(payload.getString("device_id"))||payload.getInt("schema_version")!=1)throw new SecurityException("Falsches Prüfgerät");
      JSONObject old=review();
      if(old!=null && payload.getLong("exported_at_epoch")<old.getLong("exported_at_epoch"))throw new SecurityException("Veraltete Prüfdatei");
      write(new File(root,"review.json"),envelope.toString());
      if(!input.delete())throw new IOException("Prüfdatei konnte nicht entfernt werden");
    }
  }
  JSONObject verify(JSONObject envelope) throws Exception {
    String raw=envelope.getString("payload");if(!equal(mac(raw),envelope.getString("mac")))throw new SecurityException("Prüfsignatur ungültig");
    return new JSONObject(raw);
  }
  JSONObject review() throws Exception {
    File f=new File(root,"review.json");if(!f.exists())return null;return verify(new JSONObject(read(f)));
  }
  boolean current(JSONObject review) throws Exception {
    long now=System.currentTimeMillis()/1000;
    return review!=null&&review.getLong("exported_at_epoch")<=now&&review.getLong("expires_at_epoch")>now;
  }
  int boot(){return android.provider.Settings.Global.getInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);}
  void checkWait(JSONObject state) throws Exception {
    long now=System.currentTimeMillis();
    if((state.optInt("lock_boot",-2)==boot()&&SystemClock.elapsedRealtime()<state.optLong("locked_elapsed",0))||now<state.optLong("locked_until",0)||now+300000<state.optLong("last_attempt",0))throw new SecurityException("Zu viele Versuche. Bitte später erneut versuchen.");
  }
  void failed(JSONObject state) throws Exception {
    int failures=state.optInt("failures",0)+1;state.put("failures",failures).put("last_attempt",System.currentTimeMillis());
    if(failures>=5){long delay=Math.min(3600000,300000L*(1L<<Math.min(4,(failures-5)/5)));state.put("locked_until",System.currentTimeMillis()+delay).put("locked_elapsed",SystemClock.elapsedRealtime()+delay).put("lock_boot",boot());}
    save(state);lock();throw new SecurityException("Eingabe nicht bestätigt. Nach fünf Fehlversuchen folgt eine Sperrzeit.");
  }
  static String pinHash(String pin,byte[] salt) throws Exception {
    PBEKeySpec spec=new PBEKeySpec(pin.toCharArray(),salt,210000,256);
    try{return b64(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());}finally{spec.clearPassword();}
  }
  void setup(String code,String pin,String repeat) throws Exception {
    JSONObject state=state();checkWait(state);
    if(configured()||!paired())throw new SecurityException("Einrichtung nicht verfügbar");
    if(!equal(hash(code),state.getString("enrollment_hash")))failed(state);
    validPin(pin,repeat);setPin(state,pin);state.remove("enrollment_hash");save(state);unlocked=true;touched=SystemClock.elapsedRealtime();
  }
  void validPin(String pin,String repeat) {
    if(!pin.matches("[0-9]{6,12}")||!pin.equals(repeat))throw new IllegalArgumentException("Bitte dieselbe PIN mit 6 bis 12 Ziffern zweimal eingeben.");
  }
  void setPin(JSONObject state,String pin) throws Exception {
    byte[] salt=random(16);state.put("pin_salt",b64(salt)).put("pin_hash",pinHash(pin,salt)).put("failures",0).put("locked_until",0).put("locked_elapsed",0);
  }
  void login(String pin) throws Exception {
    JSONObject state=state();checkWait(state);if(!configured())throw new SecurityException("PIN noch nicht eingerichtet");
    if(!pin.matches("[0-9]{6,12}")||!equal(pinHash(pin,un64(state.getString("pin_salt"))),state.getString("pin_hash")))failed(state);
    state.put("failures",0).put("locked_until",0).put("locked_elapsed",0).put("last_attempt",System.currentTimeMillis());save(state);unlocked=true;touched=SystemClock.elapsedRealtime();
  }
  void changePin(String pin,String repeat) throws Exception {require();validPin(pin,repeat);JSONObject state=state();setPin(state,pin);save(state);}
  void touch(){if(active())touched=SystemClock.elapsedRealtime();}
  void lock(){unlocked=false;touched=0;}
  boolean active(){if(unlocked&&SystemClock.elapsedRealtime()-touched>=SESSION_MS)lock();return unlocked;}
  void require(){if(!active())throw new SecurityException("Elternmodus ist gesperrt.");}
  JSONObject child(JSONObject review,String id) throws Exception {
    JSONArray profiles=review.getJSONArray("profiles");
    for(int i=0;i<profiles.length();i++){JSONObject p=profiles.getJSONObject(i);if(id.equals(p.getString("profile_id"))&&p.getString("role").equals("child"))return p;}
    throw new SecurityException("Kinderprofil nicht gefunden");
  }
  JSONObject findPlan(JSONObject profile,String id,int version) throws Exception {
    JSONArray plans=profile.getJSONArray("plans");for(int i=0;i<plans.length();i++){
      JSONObject p=plans.getJSONObject(i);if(id.equals(p.getString("plan_id"))&&version==p.getInt("version"))return p;}
    throw new SecurityException("Planversion nicht gefunden");
  }
  JSONArray receipts() throws Exception {File f=new File(root,"receipts.json");return f.exists()?new JSONArray(read(f)):new JSONArray();}
  boolean approve(String bundleId,String profileId,String planId,int version,String contentHash,String constraintsHash) throws Exception {
    require();JSONObject r=review();if(!current(r)||!bundleId.equals(r.getString("bundle_id")))throw new SecurityException("Prüfstand hat sich geändert. Bitte neu öffnen.");
    JSONObject profile=child(r,profileId),plan=findPlan(profile,planId,version);
    JSONObject publicView=new JSONObject(read(DevicePlanning.file(context,"family-profiles.json")));
    if(!current(publicView))throw new SecurityException("Familienhinweise müssen aktualisiert werden.");
    JSONArray publicProfiles=publicView.getJSONArray("profiles");boolean matches=false;
    for(int i=0;i<publicProfiles.length();i++){JSONObject p=publicProfiles.getJSONObject(i);
      if(profileId.equals(p.getString("profile_id"))&&p.getString("role").equals("child")&&p.optBoolean("context_ready",false)&&equal(constraintsHash,p.optString("constraints_hash","")))matches=true;
    }
    if(!matches)throw new SecurityException("Die Familienhinweise haben sich geändert. Bitte neu prüfen.");
    if(!profile.getBoolean("context_ready")||plan.getJSONArray("conflicts").length()!=0||!equal(contentHash,plan.getString("content_hash"))||
        !equal(constraintsHash,plan.getString("constraints_hash"))||!equal(constraintsHash,profile.getString("constraints_hash")))throw new SecurityException("Aktuelle Hinweise verhindern die Freigabe.");
    JSONArray existing=receipts();
    for(int i=0;i<existing.length();i++){
      JSONObject event=verify(existing.getJSONObject(i));
      if(profileId.equals(event.getString("profile_id"))&&planId.equals(event.getString("plan_id"))&&version==event.getInt("version")&&equal(contentHash,event.getString("content_hash"))&&equal(constraintsHash,event.getString("constraints_hash")))return publishReceiptCopy();
    }
    JSONObject event=new JSONObject().put("schema_version",1).put("device_id",state().getString("device_id")).put("bundle_id",bundleId)
        .put("event_id",UUID.randomUUID().toString()).put("profile_id",profileId).put("plan_id",planId).put("version",version)
        .put("content_hash",contentHash).put("constraints_hash",constraintsHash).put("approved_at_epoch",System.currentTimeMillis()/1000);
    String raw=event.toString();JSONArray receipts=receipts();receipts.put(new JSONObject().put("payload",raw).put("mac",mac(raw)));
    write(new File(root,"receipts.json"),receipts.toString());return publishReceiptCopy();
  }
  boolean publishReceiptCopy(){try{exportReceipts();return true;}catch(Exception failure){return false;}}
  void exportReceipts() throws Exception {
    require();File external=context.getExternalFilesDir(null);if(external==null)throw new IOException("Abgleichordner fehlt");
    write(new File(external,"parent-approvals.json"),receipts().toString());
  }
  JSONObject signGeneration(JSONObject request) throws Exception {
    return signRequest("workout_generation",request);
  }
  JSONObject signImport(JSONObject request) throws Exception {
    return signRequest("adult_plan_import",request);
  }
  JSONObject signMusic(JSONObject request) throws Exception {
    if(!paired())throw new SecurityException("Gerät nicht gekoppelt.");
    long now=System.currentTimeMillis()/1000;
    JSONObject claim=new JSONObject().put("purpose","spotify_account_prepare").put("device_id",state().getString("device_id")).put("request",new JSONObject(request.toString())).put("issued_at_epoch",now).put("expires_at_epoch",now+120);
    String raw=claim.toString();return new JSONObject().put("payload",raw).put("mac",mac(raw));
  }
  JSONObject signControl(String purpose,JSONObject data,int seconds)throws Exception{
    if(!purpose.equals("device_control_request")&&!purpose.equals("device_control_snapshot"))throw new SecurityException("Unbekannter Steuerkanal");
    if(!paired()||seconds<1||seconds>15)throw new SecurityException("Steuerverbindung fehlt");
    long now=System.currentTimeMillis()/1000;
    JSONObject claim=new JSONObject().put("schema_version",1).put("purpose",purpose).put("device_id",state().getString("device_id"))
      .put("issued_at_epoch",now).put("expires_at_epoch",now+seconds).put("data",data);
    String raw=claim.toString();return new JSONObject().put("payload",raw).put("mac",mac(raw));
  }
  JSONObject signRequest(String purpose,JSONObject request) throws Exception {
    if(pinRequired())require();
    if(!paired())throw new SecurityException("Gerät nicht gekoppelt.");
    long now=System.currentTimeMillis()/1000;
    JSONObject claim=new JSONObject().put("purpose",purpose).put("device_id",state().getString("device_id"))
        .put("request",new JSONObject(request.toString())).put("issued_at_epoch",now).put("expires_at_epoch",now+86400);
    String raw=claim.toString();return new JSONObject().put("payload",raw).put("mac",mac(raw));
  }
  boolean locallyApproved(String profileId,String planId,int version,String constraintsHash) throws Exception {
    JSONArray plans=localPlans(profileId,constraintsHash);
    for(int i=0;i<plans.length();i++){JSONObject p=plans.getJSONObject(i);if(planId.equals(p.getString("plan_id"))&&version==p.getInt("version"))return true;}
    return false;
  }
  JSONArray localPlans(String profileId,String constraintsHash) throws Exception {
    JSONArray result=new JSONArray();JSONObject r=review();if(!current(r))return result;
    JSONObject profile=child(r,profileId);if(!profile.getBoolean("context_ready")||!equal(constraintsHash,profile.getString("constraints_hash")))return result;
    JSONArray records=receipts();java.util.LinkedHashMap<String,JSONObject> selected=new java.util.LinkedHashMap<>();
    for(int i=records.length()-1;i>=0;i--){JSONObject event=verify(records.getJSONObject(i));
      if(!profileId.equals(event.getString("profile_id"))||!equal(constraintsHash,event.getString("constraints_hash")))continue;
      try {
        JSONObject p=findPlan(profile,event.getString("plan_id"),event.getInt("version"));String id=p.getString("plan_id");
        if((!selected.containsKey(id)||selected.get(id).getInt("version")<p.getInt("version"))&&equal(p.getString("content_hash"),event.getString("content_hash"))&&p.getJSONArray("conflicts").length()==0){
          JSONObject content=new JSONObject(p.getJSONObject("content").toString());JSONArray exercises=content.getJSONArray("exercises");
          for(int j=0;j<exercises.length();j++){JSONObject e=exercises.getJSONObject(j);e.put("title",p.getJSONObject("titles").getString(String.valueOf(e.getLong("movement_id"))));}
          selected.put(id,new JSONObject().put("plan_id",id).put("version",p.getInt("version")).put("approved",true).put("content",content));
        }
      }catch(SecurityException missing){/* Host already imported or removed this draft. */}
    }
    for(JSONObject plan:selected.values())result.put(plan);
    return result;
  }
}
