package de.monstercompanion.app;

import android.content.Context;
import android.os.SystemClock;
import java.io.File;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

/** One local worker. Closed action list; no host fallback, passwords or motor commands. */
final class LocalSpotifyController {
 static final ExecutorService worker=Executors.newSingleThreadExecutor();
 static final AtomicBoolean operation=new AtomicBoolean(),refreshing=new AtomicBoolean();
 static volatile long nextProfileRead;
 static boolean busy(){return operation.get();}
 static JSONObject readProfile(Context context)throws Exception{
  JSONObject value=LocalMusicControl.identity(context);
  SpotifyControlStore store=new SpotifyControlStore(context);
  store.configure(new LocalControlProfiles(context).mappings());store.profile(value);return value;
 }
 static void refreshProfile(Context context){
  long now=SystemClock.elapsedRealtime();if(busy()||now<nextProfileRead||!refreshing.compareAndSet(false,true))return;
  nextProfileRead=now+6000;Context app=context.getApplicationContext();
  worker.execute(()->{try{readProfile(app);}catch(Exception unavailable){new SpotifyControlStore(app).clearProfile();}finally{refreshing.set(false);}});
 }
 static String submit(Context context,String action,String expectedProfile){
  if(!action.matches("prepare|play|play_pause|next|previous"))return "Musikbefehl nicht erlaubt";
  if(!operation.compareAndSet(false,true))return "Spotify-Kontoprüfung läuft bereits …";
  Context app=context.getApplicationContext();
  worker.execute(()->{try{perform(app,action,expectedProfile);}finally{operation.set(false);}});
  return "Spotify wird direkt am Gerät geprüft …";
 }
 static String message(Exception error){String code=error.getMessage()==null?"":error.getMessage();
  if(code.equals("spotify_parent_pin_required"))return "Spotify verlangt die Elternfreigabe für den Wechsel aus dem Kinderkonto · direkt in Spotify freigeben, danach hier erneut prüfen";
  if(code.contains("pin")||code.contains("login"))return "Spotify benötigt Anmeldung oder Eltern-PIN · bitte in Spotify freigeben, danach erneut prüfen";
  if(code.contains("profile_changed")||code.contains("Benutzer hat gewechselt"))return "Speediance-Benutzer hat gewechselt · Musik unverändert";
  if(code.contains("nicht zugeordnet")||code.contains("mapping_missing"))return "Spotify-Konto für diesen Speediance-Benutzer noch nicht eingerichtet";
  return "Spotify-Konto nicht bestätigt · lokale Verbindung oder Spotify-Ansicht prüfen";
 }
 static void perform(Context context,String action,String expectedProfile){
  SpotifyControlStore store=new SpotifyControlStore(context);String id="",result="",stage="native_identity",error="";LocalSpotifyUi ui=null;
  try{
   synchronized(LocalDeviceControl.LOCK){
    JSONObject profile=readProfile(context);id=profile.getString("profile_id");
    if(expectedProfile!=null&&!expectedProfile.equals(id))throw new SecurityException("Speediance-Benutzer hat gewechselt");
    String label=store.label(id);if(label.isEmpty())throw new SecurityException("spotify_mapping_missing");
    stage="spotify_account";
    String spotifyPid="";
    if(!action.equals("prepare")&&TrainingAccessibilityService.available()&&store.ready(id))
     spotifyPid=LocalAdb.read("pidof com.spotify.music");
    if(!store.verifiedProcess(id,spotifyPid)){
     long generation=store.generation();store.status(id,"preparing","Spotify-Konto wird lokal geprüft …","");
     ui=new LocalSpotifyUi(context,id);
     try(LocalAdb lease=LocalAdb.lease()){
      if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("shell_uid_mismatch");
      LocalSpotifyUi.Node root=ui.open();
      spotifyPid=LocalAdb.read("pidof com.spotify.music");
      if(!LocalSpotifyUi.current(root).equals(label))ui.select(label);
      if(!ui.restore(true))throw new java.io.IOException("spotify_return_failed");
      profile=new LocalControlProfiles(context).current();
      if(!id.equals(profile.getString("profile_id")))throw new SecurityException("active_speediance_profile_changed");
      store.profile(profile);
      if(!ui.finishReturn())throw new java.io.IOException("spotify_return_failed");
      if(!spotifyPid.equals(LocalAdb.read("pidof com.spotify.music")))throw new SecurityException("spotify_process_changed");
      store.confirmed(id,label,generation,spotifyPid);ui=null;
     }
    }
    if(!store.verifiedProcess(id,spotifyPid))throw new SecurityException("spotify_verification_invalidated");
    stage="spotify_media";
    result=action.equals("prepare")?"Spotify-Konto direkt am Gerät bestätigt":MusicCommands.dispatchSpotify(context,action);
   }
  }catch(Exception failure){
   error=failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage();result=message(failure);
   try{store.status(id,"blocked",result,error);}catch(Exception ignored){}
  }finally{
   if(ui!=null)ui.finishReturn();
   try{ParentStore.write(new File(context.getExternalFilesDir(null),"music-command-status.json"),new JSONObject().put("profile_id",id).put("action",action).put("stage",stage).put("result",result).put("error_type",error).put("at_epoch",System.currentTimeMillis()/1000).toString());}catch(Exception ignored){}
   OverlayService.musicResult(action,result);
  }
 }
}
