package de.monstercompanion.app;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.File;
import org.json.*;

/** App-private account mapping and local verification; never consumes host status or queues host jobs. */
final class SpotifyControlStore {
 static final Object CONFIG_LOCK=new Object();
 static final Object INVALIDATION_LOCK=new Object();
 static final long MONITORED_VERIFICATION_MS=2*60*60*1000L;
 final Context context;final File root;
 SpotifyControlStore(Context c){context=c.getApplicationContext();root=new File(context.getFilesDir(),"spotify-control");root.mkdirs();}
 JSONObject read(String name){try{return new JSONObject(ParentStore.read(new File(root,name+".json")));}catch(Exception e){return new JSONObject();}}
 void write(String name,JSONObject value)throws Exception{ParentStore.write(new File(root,name+".json"),value.toString());}
 long boot(){return Settings.Global.getInt(context.getContentResolver(),"boot_count",-1);}
 long generation(){return context.getSharedPreferences("spotify-control",0).getLong("generation",0);}
 JSONObject state(){return read("local-bindings");}
 void configure(JSONArray profiles)throws Exception{
  synchronized(CONFIG_LOCK){JSONObject bindings=new JSONObject(),overrides=state().optJSONObject("overrides");if(overrides==null)overrides=new JSONObject();JSONObject retained=new JSONObject();
  for(int i=0;i<profiles.length();i++){
   JSONObject p=profiles.getJSONObject(i);String id=p.getString("profile_id");
   String label=p.optString("spotify_label","");
   if(p.has("server_type")&&p.has("app_user_id")){
    String nativeId=LocalControlProfiles.spotifyNativeId(p);
    if(!overrides.has(id)&&overrides.has(nativeId))overrides.put(id,overrides.getString(nativeId));
    overrides.remove(nativeId);
   }
   if(overrides.has(id)){label=overrides.getString(id);retained.put(id,label);}
   if(!label.isEmpty())bindings.put(id,label);
  }
  for(java.util.Iterator<String> keys=overrides.keys();keys.hasNext();){
   String id=keys.next();
   if(!id.startsWith("spotify-native-"))continue;
   String label=overrides.getString(id);
   bindings.put(id,label);retained.put(id,label);
  }
  validateLabels(bindings);
  JSONObject value=new JSONObject().put("bindings",bindings).put("overrides",retained);File file=new File(root,"local-bindings.json");
  ParentStore.writeIfChanged(file,value.toString());
  }
 }
 static void validateLabels(JSONObject bindings)throws Exception{
  java.util.Set<String> used=new java.util.HashSet<>();java.util.Iterator<String> keys=bindings.keys();while(keys.hasNext()){
   String label=bindings.getString(keys.next());if(label.trim().isEmpty()||!label.equals(label.trim())||label.length()>200||label.indexOf('\n')>=0||label.indexOf('\r')>=0||!used.add(label))throw new SecurityException("Spotify-Kontoname ungültig oder bereits einem anderen Benutzer zugeordnet");
  }
 }
 void saveMapping(String profile,String label)throws Exception{
  synchronized(CONFIG_LOCK){JSONObject value=state(),bindings=value.optJSONObject("bindings"),overrides=value.optJSONObject("overrides");if(bindings==null)bindings=new JSONObject();if(overrides==null)overrides=new JSONObject();
   bindings.put(profile,label);validateLabels(bindings);overrides.put(profile,label);write("local-bindings",new JSONObject().put("bindings",bindings).put("overrides",overrides));invalidate();
  }
 }
 String label(String profile){JSONObject b=state().optJSONObject("bindings");return b==null?"":b.optString(profile);}
 JSONObject latest(){JSONObject value=read("local-status");return value.has("status")?value:null;}
 boolean helperAvailable(){return false;}
 JSONObject currentProfile(){JSONObject value=read("local-profile");long age=SystemClock.elapsedRealtime()-value.optLong("observed_elapsed",Long.MIN_VALUE/2);
  return value.optLong("boot",-2)==boot()&&value.optInt("process_id",-1)==android.os.Process.myPid()&&age>=0&&age<15000&&!value.optString("profile_id").isEmpty()?value:null;
 }
 void profile(JSONObject value)throws Exception{
  String previous=read("local-profile").optString("profile_id");
  if(!previous.isEmpty()&&!previous.equals(value.getString("profile_id")))invalidate();
  write("local-profile",new JSONObject(value.toString()).put("boot",boot()).put("process_id",android.os.Process.myPid()).put("observed_elapsed",SystemClock.elapsedRealtime()));
 }
 void clearProfile(){try{
  if(read("local-profile").has("profile_id"))invalidate();
  write("local-profile",new JSONObject());
 }catch(Exception ignored){}}
 boolean ready(String profile){return ready(profile,latest());}
 private boolean ready(String profile,JSONObject row){
  if(row==null||!profile.equals(row.optString("profile_id"))||!"completed".equals(row.optString("status")))return false;
  JSONObject active=currentProfile();long now=SystemClock.elapsedRealtime();String mapped=label(profile);
  return active!=null&&profile.equals(active.optString("profile_id"))&&!mapped.isEmpty()&&mapped.equals(row.optString("verified_label"))
   &&row.optLong("boot",-2)==boot()&&row.optInt("process_id",-1)==android.os.Process.myPid()&&row.optLong("generation",-1)==generation()&&now>=row.optLong("verified_elapsed",Long.MAX_VALUE)&&now-row.optLong("verified_elapsed",0)<(TrainingAccessibilityService.available()?MONITORED_VERIFICATION_MS:60000)
   &&mapped.equals(context.getSharedPreferences("spotify-control",0).getString("observed_label",mapped));
 }
 boolean verifiedProcess(String profile,String pid){
  if(!validPid(pid))return false;
  JSONObject row=read("local-status");
  return pid.equals(row.optString("spotify_pid"))&&ready(profile,row);
 }
 private static boolean validPid(String pid){return pid!=null&&pid.matches("[1-9][0-9]{0,6}");}
 boolean pending(String profile){JSONObject row=latest();return LocalSpotifyController.busy()&&row!=null&&profile.equals(row.optString("profile_id"))&&"preparing".equals(row.optString("status"));}
 void status(String profile,String status,String message,String error)throws Exception{
  write("local-status",new JSONObject().put("profile_id",profile).put("status",status).put("message",message).put("error",error).put("at_epoch",System.currentTimeMillis()/1000));
 }
 void confirmed(String profile,String label,long expectedGeneration,String pid)throws Exception{
  synchronized(INVALIDATION_LOCK){
   if(expectedGeneration!=generation()||!label.equals(label(profile))||!validPid(pid))
    throw new SecurityException("spotify_verification_invalidated");
   recordObserved(label);
   write("local-status",new JSONObject().put("profile_id",profile).put("status","completed").put("message","Spotify-Konto direkt am Gerät bestätigt").put("verified_label",label).put("verified_at",System.currentTimeMillis()/1000).put("verified_elapsed",SystemClock.elapsedRealtime()).put("boot",boot()).put("process_id",android.os.Process.myPid()).put("spotify_pid",pid).put("generation",expectedGeneration));
  }
 }
 static boolean checking(Context c){return c.getSharedPreferences("spotify-control",0).getLong("check_until",0)>SystemClock.elapsedRealtime();}
 static boolean checking(Context c,long eventTime){android.content.SharedPreferences prefs=c.getSharedPreferences("spotify-control",0);return checking(c)||(eventTime>=prefs.getLong("check_from",Long.MAX_VALUE)&&eventTime<=prefs.getLong("check_end",0));}
 static void checking(Context c,boolean value){long now=SystemClock.elapsedRealtime();android.content.SharedPreferences.Editor edit=c.getSharedPreferences("spotify-control",0).edit().putLong("check_until",value?now+60000:0);if(value)edit.putLong("check_from",now).putLong("check_end",now+60000);else edit.putLong("check_end",now+300);edit.apply();}
 void observe(String name){
  if(name==null||name.isEmpty())return;
  synchronized(INVALIDATION_LOCK){
   JSONObject proof=latest();
   if(proof!=null&&"completed".equals(proof.optString("status"))
       &&proof.optLong("generation",-1)==generation()&&!name.equals(proof.optString("verified_label")))
    invalidate();
   recordObserved(name);
  }
 }
 private void recordObserved(String name){
  context.getSharedPreferences("spotify-control",0).edit().putString("observed_label",name).apply();
 }
 String deferred(String profile){return "";}
 void invalidate(){synchronized(INVALIDATION_LOCK){context.getSharedPreferences("spotify-control",0).edit().putLong("generation",generation()+1).apply();}}
 void request(String profile,String action,boolean retry)throws Exception{
  if(label(profile).isEmpty())throw new IllegalStateException("Für dieses Profil ist noch kein Spotify-Konto zugeordnet.");
  LocalSpotifyController.submit(context,action,profile);
 }
}
