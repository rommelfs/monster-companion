package de.monstercompanion.app;
import android.content.Context;
import java.io.File;
import java.util.UUID;
import org.json.*;
/** Signed local wrapper requests; Spotify sessions and PINs remain in the native Spotify app. */
final class SpotifyControlStore {
 final Context context;final File root;
 SpotifyControlStore(Context c){context=c;root=new File(c.getFilesDir(),"spotify-control");root.mkdirs();}
 JSONObject state(){try{return new JSONObject(ParentStore.read(new File(context.getExternalFilesDir(null),"spotify-status.json")));}catch(Exception e){return new JSONObject();}}
 String label(String profile){JSONObject b=state().optJSONObject("bindings");return b==null?"":b.optString(profile);}
 boolean helperAvailable(){long age=System.currentTimeMillis()/1000-state().optLong("updated_at_epoch",0);return age>=-5&&age<=25;}
 JSONObject latest(){JSONArray rows=state().optJSONArray("requests");return rows==null?null:rows.optJSONObject(0);}
 boolean ready(String profile){if(localUnacknowledged(profile))return false;JSONObject row=latest();long now=System.currentTimeMillis()/1000;return row!=null&&profile.equals(row.optString("profile_id"))&&"completed".equals(row.optString("status"))&&!label(profile).isEmpty()&&label(profile).equals(row.optString("verified_label"))&&now-row.optLong("verified_at",0)<(TrainingAccessibilityService.available()?900:60)&&(!context.getSharedPreferences("spotify-control",0).contains("observed_label")||label(profile).equals(context.getSharedPreferences("spotify-control",0).getString("observed_label","")))&&row.optLong("verified_at")>=context.getSharedPreferences("spotify-control",0).getLong("invalidated_at",0);}
 boolean localUnacknowledged(String profile){try{File f=new File(root,"outbox.json");if(!f.exists())return false;JSONArray rows=new JSONArray(ParentStore.read(f));if(rows.length()==0)return false;JSONObject local=new JSONObject(rows.getJSONObject(rows.length()-1).getString("payload")).getJSONObject("request");JSONObject remote=latest();long age=System.currentTimeMillis()/1000-local.optLong("created_at_epoch",0);if(age< -5||age>120)return false;return profile.equals(local.optString("profile_id"))&&(remote==null||!local.optString("request_id").equals(remote.optString("request_id")));}catch(Exception e){return false;}}
 boolean pending(String profile){if(localUnacknowledged(profile))return true;JSONObject row=latest();return row!=null&&profile.equals(row.optString("profile_id"))&&("queued".equals(row.optString("status"))||"preparing".equals(row.optString("status")));}
 static boolean checking(Context c){return c.getSharedPreferences("spotify-control",0).getLong("check_until",0)>android.os.SystemClock.elapsedRealtime();}
 static boolean checking(Context c,long eventTime){android.content.SharedPreferences prefs=c.getSharedPreferences("spotify-control",0);return checking(c)||(eventTime>=prefs.getLong("check_from",Long.MAX_VALUE)&&eventTime<=prefs.getLong("check_end",0));}
 static void checking(Context c,boolean value){long now=android.os.SystemClock.elapsedRealtime();android.content.SharedPreferences.Editor edit=c.getSharedPreferences("spotify-control",0).edit().putLong("check_until",value?now+60000:0);if(value)edit.putLong("check_from",now).putLong("check_end",now+60000);else edit.putLong("check_end",now+300);edit.apply();}
 void observe(String name){if(name!=null&&!name.isEmpty())context.getSharedPreferences("spotify-control",0).edit().putString("observed_label",name).apply();}
 String deferred(String profile){android.content.SharedPreferences prefs=context.getSharedPreferences("spotify-control",0);String pid=prefs.getString("deferred_profile",""),action=prefs.getString("deferred_action","");if(action.isEmpty())return "";long age=System.currentTimeMillis()/1000-prefs.getLong("deferred_at",0);if(age>30||!profile.equals(pid)){prefs.edit().remove("deferred_action").apply();return "";}JSONObject last=latest();if(last!=null&&profile.equals(last.optString("profile_id"))&&"blocked".equals(last.optString("status"))){prefs.edit().remove("deferred_action").apply();return "";}if(!ready(profile))return "";prefs.edit().remove("deferred_action").apply();return action;}
 void invalidate(){context.getSharedPreferences("spotify-control",0).edit().putLong("invalidated_at",System.currentTimeMillis()/1000+1).apply();}
 void request(String profile,String action,boolean retry)throws Exception{
  if(label(profile).isEmpty())throw new IllegalStateException("Für dieses Profil ist noch kein Spotify-Konto zugeordnet.");
  if(pending(profile)){String pendingAction="";try{JSONArray local=new JSONArray(ParentStore.read(new File(root,"outbox.json")));pendingAction=new JSONObject(local.getJSONObject(local.length()-1).getString("payload")).getJSONObject("request").optString("action");}catch(Exception ignored){}
   if(!action.equals("prepare")&&!action.equals(pendingAction))context.getSharedPreferences("spotify-control",0).edit().putString("deferred_profile",profile).putString("deferred_action",action).putLong("deferred_at",System.currentTimeMillis()/1000).apply();return;}
  JSONObject row=latest();if(!retry&&row!=null&&profile.equals(row.optString("profile_id"))&&"blocked".equals(row.optString("status")))return;
  File file=new File(root,"outbox.json");JSONArray rows=file.exists()?new JSONArray(ParentStore.read(file)):new JSONArray();if(rows.length()>=500)throw new IllegalStateException("Spotify-Abgleich erforderlich.");
  if(!action.equals("prepare"))context.getSharedPreferences("spotify-control",0).edit().remove("deferred_action").apply();
  JSONObject req=new JSONObject().put("request_id",UUID.randomUUID().toString()).put("profile_id",profile).put("action",action).put("created_at_epoch",System.currentTimeMillis()/1000);
  rows.put(new ParentStore(context).signMusic(req));ParentStore.write(file,rows.toString());ParentStore.write(new File(context.getExternalFilesDir(null),"spotify-requests.json"),rows.toString());
 }
}
