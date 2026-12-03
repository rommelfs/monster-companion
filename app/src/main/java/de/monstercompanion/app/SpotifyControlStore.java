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
 JSONObject latest(){JSONArray rows=state().optJSONArray("requests");return rows==null?null:rows.optJSONObject(0);}
 boolean ready(String profile){JSONObject row=latest();long now=System.currentTimeMillis()/1000;return row!=null&&profile.equals(row.optString("profile_id"))&&"completed".equals(row.optString("status"))&&!label(profile).isEmpty()&&label(profile).equals(row.optString("verified_label"))&&now-row.optLong("verified_at",0)<60&&row.optLong("verified_at")>=context.getSharedPreferences("spotify-control",0).getLong("invalidated_at",0);}
 boolean localUnacknowledged(String profile){try{File f=new File(root,"outbox.json");if(!f.exists())return false;JSONArray rows=new JSONArray(ParentStore.read(f));if(rows.length()==0)return false;JSONObject local=new JSONObject(rows.getJSONObject(rows.length()-1).getString("payload")).getJSONObject("request");JSONObject remote=latest();return profile.equals(local.optString("profile_id"))&&(remote==null||!local.optString("request_id").equals(remote.optString("request_id")));}catch(Exception e){return false;}}
 boolean pending(String profile){if(localUnacknowledged(profile))return true;JSONObject row=latest();return row!=null&&profile.equals(row.optString("profile_id"))&&("queued".equals(row.optString("status"))||"preparing".equals(row.optString("status")));}
 void invalidate(){context.getSharedPreferences("spotify-control",0).edit().putLong("invalidated_at",System.currentTimeMillis()/1000+1).apply();}
 void request(String profile,String action,boolean retry)throws Exception{
  if(label(profile).isEmpty())throw new IllegalStateException("Für dieses Profil ist noch kein Spotify-Konto zugeordnet.");
  if(pending(profile))return;
  JSONObject row=latest();if(!retry&&row!=null&&profile.equals(row.optString("profile_id"))&&"blocked".equals(row.optString("status")))return;
  File file=new File(root,"outbox.json");JSONArray rows=file.exists()?new JSONArray(ParentStore.read(file)):new JSONArray();if(rows.length()>=500)throw new IllegalStateException("Spotify-Abgleich erforderlich.");
  JSONObject req=new JSONObject().put("request_id",UUID.randomUUID().toString()).put("profile_id",profile).put("action",action).put("created_at_epoch",System.currentTimeMillis()/1000);
  rows.put(new ParentStore(context).signMusic(req));ParentStore.write(file,rows.toString());ParentStore.write(new File(context.getExternalFilesDir(null),"spotify-requests.json"),rows.toString());
 }
}
