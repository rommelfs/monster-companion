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
 static final java.util.concurrent.atomic.AtomicLong profileRevision=new java.util.concurrent.atomic.AtomicLong();
 static volatile long checkedProfileRevision;
 static boolean profileCheckPending(){return profileRevision.get()!=checkedProfileRevision;}
 static void profileWindowChanged(){profileRevision.incrementAndGet();}
 static boolean busy(){return operation.get();}
 static JSONObject readProfile(Context context)throws Exception{
  JSONObject value=LocalMusicControl.identity(context);
  SpotifyControlStore store=new SpotifyControlStore(context);
  store.configure(new LocalControlProfiles(context).spotifyMappings());
  String id=value.getString("profile_id");
  value.put("spotify_app_remote", !familyClient(context,id).isEmpty());
  store.profile(value);return value;
 }
 private static String familyClient(Context context,String profile){
  try{return SpotifyColdStartAccess.clientId(context,profile);}
  catch(Exception unavailable){return "";}
 }
 static void refreshProfile(Context context){
  long now=SystemClock.elapsedRealtime();
  if(busy()||(!profileCheckPending()&&now<nextProfileRead)||!refreshing.compareAndSet(false,true))return;
  nextProfileRead=now+2000;Context app=context.getApplicationContext();
  worker.execute(()->{
   long revision=profileRevision.get();
   try{readProfile(app);}catch(Exception unavailable){new SpotifyControlStore(app).clearProfile();}
   finally{
    checkedProfileRevision=revision;
    refreshing.set(false);
    OverlayService.spotifyProfileRefreshed();
   }
  });
 }
 static void preconnectMini(Context context,String profile){
  Context app=context.getApplicationContext();
  worker.execute(()->{
   if(busy()||!TrainingAccessibilityService.available())return;
   JSONObject active=new SpotifyControlStore(app).currentProfile();
   if(active==null||!profile.equals(active.optString("profile_id")))return;
   String client=familyClient(app,profile);
   if(!client.isEmpty())SpotifyFamilyRemote.preconnect(app,profile,client);
  });
 }
 static String submit(Context context,String action,String expectedProfile){
  if(!action.matches("link|prepare|play|play_pause|mini_play_pause|next|previous"))return "Musikbefehl nicht erlaubt";
  if(!operation.compareAndSet(false,true))return "Spotify-Kontoprüfung läuft bereits …";
  Context app=context.getApplicationContext();
  worker.execute(() -> {
   try {
    perform(app, action, expectedProfile);
   } finally {
    operation.set(false);
    OverlayService.spotifyOperationFinished();
   }
  });
  return action.equals("prepare") || action.equals("link")
      ? "Spotify-Konto wird verbunden …"
      : action.equals("play") || action.endsWith("play_pause")
          ? "Spotify-Wiedergabe wird angefordert …"
          : "Spotify-Befehl wird angefordert …";
 }
 static String message(Exception error){String code=error.getMessage()==null?"":error.getMessage();
  if(code.equals("spotify_account_already_linked")||code.contains("bereits einem anderen Benutzer zugeordnet"))
   return "Spotify-Konto ist bereits einem anderen Speediance-Profil zugeordnet";
  if(code.equals("spotify_confirmation_required"))return "Spotify-Konto im Mini-Player verbinden";
  if(code.equals("spotify_remote_connection_failed"))return "Spotify App Remote nicht freigegeben oder nicht erreichbar";
  if(code.equals("spotify_remote_playback_unconfirmed"))return "Spotify-Wiedergabe nicht bestätigt";
  if(code.equals("spotify_side_home_required"))return "Für Spotify zuerst zur Speediance-Startseite zurückkehren";
  if(code.equals("spotify_side_account_mismatch"))return "Anderes Spotify-Konto aktiv · bitte im Mini-Player das richtige Konto bestätigen";
  if(code.startsWith("spotify_side_"))
   return "Spotify-Konto konnte im geteilten Fenster nicht geprüft werden · bitte im Mini-Player bestätigen";
  if(code.equals("spotify_return_failed"))return "Spotify-Konto geprüft · bitte zu Speediance zurückkehren";
  if(code.equals("spotify_parent_pin_required"))return "Spotify verlangt die Elternfreigabe für den Wechsel aus dem Kinderkonto · direkt in Spotify freigeben, danach hier erneut prüfen";
  if(code.contains("pin")||code.contains("login"))return "Spotify benötigt Anmeldung oder Eltern-PIN · bitte in Spotify freigeben, danach erneut prüfen";
  if(code.contains("profile_changed")||code.contains("Benutzer hat gewechselt"))return "Speediance-Benutzer hat gewechselt · Musik unverändert";
  if(code.contains("nicht zugeordnet")||code.contains("mapping_missing"))return "Spotify-Konto für diesen Speediance-Benutzer noch nicht eingerichtet";
  return "Spotify-Konto nicht bestätigt · lokale Verbindung oder Spotify-Ansicht prüfen";
 }
 static void perform(Context context,String action,String expectedProfile){
  SpotifyControlStore store=new SpotifyControlStore(context);String id="",result="",stage="native_identity",error="";LocalSpotifyUi ui=null;
  boolean fromMini=action.equals("mini_play_pause");
  JSONObject timings=new JSONObject();
  long began=SystemClock.elapsedRealtime();
  try{
   synchronized(LocalDeviceControl.LOCK){
    JSONObject profile=readProfile(context);id=profile.getString("profile_id");
    if(expectedProfile!=null&&!expectedProfile.equals(id))throw new SecurityException("Speediance-Benutzer hat gewechselt");
    boolean linking=action.equals("link");
    String label=store.label(id);
    if(linking&&!label.isEmpty())throw new SecurityException("spotify_account_already_linked");
    if(!linking&&label.isEmpty())throw new SecurityException("spotify_mapping_missing");
    stage="spotify_account";
    if(fromMini){
     timings.put("profile_ms",SystemClock.elapsedRealtime()-began);
     if(!TrainingAccessibilityService.available())throw new SecurityException("spotify_confirmation_required");
     String spotifyPid=LocalAdb.read("pidof com.spotify.music");
     boolean startOnly=!store.verifiedProcess(id,spotifyPid);
     if(startOnly){
      stage="spotify_side_account";
      long generation=store.generation();
      store.status(id,"preparing","Spotify-Konto wird lokal geprüft …","");
      SpotifyControlStore.checking(context,true);
      try {
       spotifyPid=SpotifySideAccount.verify(label,timings);
       if(!id.equals(readProfile(context).getString("profile_id")))
        throw new SecurityException("active_speediance_profile_changed");
       if(!spotifyPid.equals(LocalAdb.read("pidof com.spotify.music")))
        throw new SecurityException("spotify_process_changed");
       store.confirmed(id,label,generation,spotifyPid);
      } finally { SpotifyControlStore.checking(context,false); }
     }
     String client=familyClient(context,id);
     if(!client.isEmpty()){
      stage="spotify_app_remote";
      long connecting=SystemClock.elapsedRealtime();
      try(SpotifyFamilyRemote remote=SpotifyFamilyRemote.take(context,id,client)){
       com.spotify.android.appremote.api.PlayerApi player=remote.player();
       timings.put("remote_wait_after_tap_ms",Math.max(0,remote.connectedAt()-connecting));
       com.spotify.protocol.types.PlayerState before=remote.state(player);
       checkMiniPlayback(context,store,id,spotifyPid,timings);
       long playing=SystemClock.elapsedRealtime();
       result=startOnly&&!before.isPaused ? "Spotify spielt" : remote.toggle(player,before);
       timings.put("playback_ms",SystemClock.elapsedRealtime()-playing);
       return;
      }catch(java.io.IOException remoteUnavailable){
       // A verified local account can also use Android's media controls.
       if(!"spotify_remote_connection_failed".equals(remoteUnavailable.getMessage()))throw remoteUnavailable;
      }
     }
     checkMiniPlayback(context,store,id,spotifyPid,timings);
     stage="spotify_media";
     result=dispatchAndCheck(context,startOnly?"play":"play_pause");
     return;
    }
    String spotifyPid="";
    boolean connectAccount = linking || action.equals("prepare");
    if(!connectAccount && TrainingAccessibilityService.available() && store.ready(id))
     spotifyPid=LocalAdb.read("pidof com.spotify.music");
    if(!store.verifiedProcess(id,spotifyPid)){
     if (!connectAccount) throw new SecurityException("spotify_confirmation_required");
     long generation=store.generation();store.status(id,"preparing","Spotify-Konto wird lokal geprüft …","");
     ui=new LocalSpotifyUi(context,id);
     try(LocalAdb lease=LocalAdb.lease()){
      if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("shell_uid_mismatch");
      LocalSpotifyUi.Node root=ui.open();
      spotifyPid=LocalAdb.read("pidof com.spotify.music");
      String observed=LocalSpotifyUi.current(root);
      if(linking)label=ui.confirmedAccount(root);
      else {
       if(!observed.equals(label)){ui.select(label);root=ui.menu();}
       if(!label.equals(ui.confirmedAccount(root)))throw new SecurityException("spotify_side_account_mismatch");
      }
      if(!ui.restore(true))throw new java.io.IOException("spotify_return_failed");
      profile=new LocalControlProfiles(context).spotifyCurrent();
      if(!id.equals(profile.getString("profile_id")))throw new SecurityException("active_speediance_profile_changed");
      profile.put("spotify_app_remote", !familyClient(context,id).isEmpty());
      store.profile(profile);
      if(!ui.finishReturn())throw new java.io.IOException("spotify_return_failed");
      if(!spotifyPid.equals(LocalAdb.read("pidof com.spotify.music")))throw new SecurityException("spotify_process_changed");
      if(linking){
       if(generation!=store.generation()||!store.label(id).isEmpty())
        throw new SecurityException("spotify_verification_invalidated");
       store.saveMapping(id,label);
       generation=store.generation();
      }
      store.confirmed(id,label,generation,spotifyPid);ui=null;
     }
    }
    if(!store.verifiedProcess(id,spotifyPid))throw new SecurityException("spotify_verification_invalidated");
    stage="spotify_media";
    result=connectAccount ? "Spotify-Konto direkt am Gerät bestätigt"
        : dispatchAndCheck(context, action);
   }
  }catch(Exception failure){
   error=failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage();result=message(failure);
   try{store.status(id,error.equals("spotify_confirmation_required")?"needs_account":"blocked",result,error);}
   catch(Exception ignored){}
  }finally{
   if(ui!=null)ui.finishReturn();
   try{
    JSONObject receipt=new JSONObject().put("profile_id",id).put("action",action).put("stage",stage)
      .put("result",result).put("error_type",error).put("at_epoch",System.currentTimeMillis()/1000);
    if(fromMini)receipt.put("timings",timings.put("total_ms",SystemClock.elapsedRealtime()-began));
    ParentStore.write(new File(context.getExternalFilesDir(null),"music-command-status.json"),receipt.toString());
   }catch(Exception ignored){}
   OverlayService.musicResult(action,result);
  }
 }

 private static void checkMiniPlayback(Context context,SpotifyControlStore store,String id,
     String spotifyPid,JSONObject timings)throws Exception {
  long began=SystemClock.elapsedRealtime();
  if(!id.equals(readProfile(context).getString("profile_id")))
   throw new SecurityException("active_speediance_profile_changed");
  String playbackPid=LocalAdb.read("pidof com.spotify.music");
  if(!spotifyPid.equals(playbackPid))throw new SecurityException("spotify_process_changed");
  if(!store.verifiedProcess(id,playbackPid))throw new SecurityException("spotify_verification_invalidated");
  timings.put("profile_recheck_ms",SystemClock.elapsedRealtime()-began);
 }

 private static String dispatchAndCheck(Context context, String action) throws Exception {
  if (!action.equals("play") && !action.equals("play_pause"))
   return MusicCommands.dispatchSpotify(context, action);
  int before = playbackState();
  boolean pause = action.equals("play_pause") && before == 3;
  if (!pause && before == 3) return "Spotify spielt";
  String requested = MusicCommands.dispatchSpotify(context, pause ? "pause" : "play");
  if (!requested.equals("Spotify-Befehl angefordert")) return requested;
  long deadline = SystemClock.elapsedRealtime() + 2600;
  do {
   int state = playbackState();
   if (!pause && state == 3) return "Spotify spielt";
   if (pause && state == 2) return "Spotify pausiert";
   SystemClock.sleep(180);
  } while (SystemClock.elapsedRealtime() < deadline);
  return pause ? "Spotify-Pause nicht bestätigt"
      : "Spotify startet nicht im Hintergrund · Wiedergabe in Spotify einmal vorbereiten";
 }

 private static int playbackState() throws Exception {
  String output = LocalAdb.shell("dumpsys media_session | awk '"
      + "/^[[:space:]]+package=/{spotify=($1==\"package=com.spotify.music\")} "
      + "spotify && /state=PlaybackState/{if (match($0,/state=[0-9]+/)) "
      + "print substr($0,RSTART+6,RLENGTH-6);spotify=0}'");
  for (String line : output.split("\n")) {
   if (line.trim().equals("3")) return 3;
  }
  return output.trim().equals("2") ? 2 : -1;
 }
}
