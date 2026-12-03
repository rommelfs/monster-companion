package de.monstercompanion.app;
import android.content.Context;
import java.io.File;
import org.json.*;
/** Short-lived native account binding, published by the local read-only adapter. No default profile. */
final class ActiveProfileStore {
 final Context context;
 ActiveProfileStore(Context c){context=c;}
 JSONObject current(){try{
  JSONObject row=new JSONObject(ParentStore.read(new File(context.getExternalFilesDir(null),"active-profile.json")));long now=System.currentTimeMillis()/1000;
  if(!"bound".equals(row.optString("status"))||row.getLong("observed_at_epoch")>now+5||row.getLong("expires_at_epoch")<=now||row.getLong("expires_at_epoch")>now+30)return null;
  if(row.optString("profile_id").isEmpty())return null;return row;
 }catch(Exception unavailable){return null;}}
}
