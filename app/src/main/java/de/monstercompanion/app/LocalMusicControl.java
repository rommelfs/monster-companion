package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.JSONObject;

/** Resolve the signed native family identity locally, off the UI thread.
 * Spotify account verification and switching also execute on the device.
 */
final class LocalMusicControl {
  static final ExecutorService worker=Executors.newSingleThreadExecutor();
  static JSONObject identity(Context app)throws Exception{
    long until=android.os.SystemClock.elapsedRealtime()+5000;
    while(true){
      try(LocalAdb lease=LocalAdb.lease()){
        if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException();
        return new LocalControlProfiles(app).spotifyCurrent();
      }catch(java.io.IOException busy){
        if(!"Gerätebedienung bereits belegt · keine Änderung".equals(busy.getMessage())||android.os.SystemClock.elapsedRealtime()>=until)throw busy;
        android.os.SystemClock.sleep(100);
      }
    }
  }
  static String submit(Context context,String action){return submit(context,action,null);}
  static String submit(Context context,String action,String expectedProfile){
    return LocalSpotifyController.submit(context,action,expectedProfile);
  }
}
