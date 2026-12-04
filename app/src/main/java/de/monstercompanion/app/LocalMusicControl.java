package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.JSONObject;

/** Resolve the signed native family identity locally, off the UI thread.
 * Spotify account verification still belongs to the existing account wrapper.
 */
final class LocalMusicControl {
  static final ExecutorService worker=Executors.newSingleThreadExecutor();
  static JSONObject identity(Context app)throws Exception{
    long until=android.os.SystemClock.elapsedRealtime()+5000;
    while(true){
      try(LocalAdb lease=LocalAdb.lease()){
        if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException();
        return new LocalControlProfiles(app).current();
      }catch(java.io.IOException busy){
        if(!"Gerätebedienung bereits belegt · keine Änderung".equals(busy.getMessage())||android.os.SystemClock.elapsedRealtime()>=until)throw busy;
        android.os.SystemClock.sleep(100);
      }
    }
  }
  static String submit(Context context,String action){
    if(!action.matches("play|play_pause|next|previous"))return "Musikbefehl nicht erlaubt";
    Context app=context.getApplicationContext();
    worker.execute(()->{
      String message,stage="native_identity",errorType="";
      try{
        JSONObject profile;
        synchronized(LocalDeviceControl.LOCK){profile=identity(app);}
        stage="spotify_account";
        SpotifyControlStore wrapper=new SpotifyControlStore(app);String id=profile.getString("profile_id");
        if(wrapper.ready(id))message=MusicCommands.dispatchSpotify(app,action);
        else if(!wrapper.helperAvailable())message="Spotify-Kontoprüfung braucht die Rechner-Verbindung · Helfer nicht erreichbar";
        else {wrapper.request(id,action,true);message="Spotify-Konto wird geprüft · Musikbefehl wird danach ausgeführt";}
      }catch(Exception error){errorType=error.getClass().getSimpleName();android.util.Log.w("MonsterMusicControl",stage+":"+errorType);message="Gerätebedienung bereits belegt · keine Änderung".equals(error.getMessage())?"Gerätebedienung ist belegt · Musikbefehl nicht ausgeführt":"Speediance-Profil oder Spotify-Zuordnung nicht bestätigt · Musik unverändert";}
      try{ParentStore.write(new File(app.getExternalFilesDir(null),"music-command-status.json"),new JSONObject().put("stage",stage).put("error_type",errorType).put("action",action).put("result",message).put("at_epoch",System.currentTimeMillis()/1000).toString());}catch(Exception ignored){}
      OverlayService.musicResult(action,message);
    });
    return "Spotify-Profil wird lokal geprüft …";
  }
}
