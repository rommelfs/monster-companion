package de.monstercompanion.app;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.provider.Settings;
import java.io.File;
import org.json.JSONObject;

/** Local boot policy. Never queues/replays a device command or opens training. */
final class BootStart {
  static boolean enabled(Context c){return c.getSharedPreferences("overlay",0).getBoolean("autostart",true);}
  static boolean permissions(Context c){return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED&&Settings.canDrawOverlays(c);}
  static void status(Context c,String phase,String error){try{
    File root=c.getExternalFilesDir(null);if(root==null)return;
    JSONObject state=new JSONObject().put("boot_count",Settings.Global.getInt(c.getContentResolver(),Settings.Global.BOOT_COUNT,-1)).put("phase",phase).put("at_epoch",System.currentTimeMillis()/1000);
    state.put("voice_enabled",c.getSharedPreferences("overlay",0).getBoolean("voice_enabled",true)).put("input",c.getSharedPreferences("overlay",0).getInt("input",0));
    if(error!=null)state.put("error_type",error);ParentStore.write(new File(root,"boot-status.json"),state.toString());
  }catch(Exception ignored){}}
}
