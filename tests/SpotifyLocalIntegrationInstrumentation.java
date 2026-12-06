package de.monstercompanion.app;
import android.app.Instrumentation;
import android.content.*;
import android.os.*;
import java.lang.reflect.Field;
import java.io.File;
import org.json.*;

/** Fixed on-device Spotify tests. No motor or training executor. */
public final class SpotifyLocalIntegrationInstrumentation extends Instrumentation {
 String mode="prepare";
 @Override public void onCreate(Bundle args){super.onCreate(args);if(args!=null)mode=args.getString("mode","prepare");start();}
 OverlayService service()throws Exception{Field f=OverlayService.class.getDeclaredField("running");f.setAccessible(true);return (OverlayService)f.get(null);}

 boolean speedianceFocused()throws Exception{
  return java.util.regex.Pattern.compile("mCurrentFocus=.*com.speediance.faraday/")
      .matcher(LocalAdb.read("dumpsys window")).find();
 }

 int spotifyPlayback()throws Exception{
  String pkg="";int state=-1,count=0;
  for(String raw:LocalAdb.shell("dumpsys media_session").split("\n")){
   String line=raw.trim();if(line.startsWith("package="))pkg=line.substring(8);
   if(!pkg.equals("com.spotify.music")||!line.startsWith("state=PlaybackState"))continue;
   java.util.regex.Matcher value=java.util.regex.Pattern.compile("state=PlaybackState \\{state=(\\d+)").matcher(line);
   if(value.find()){state=Integer.parseInt(value.group(1));count++;pkg="";}
  }
  return count==1?state:-1;
 }

 boolean waitForPlayback(int expected)throws Exception{
  long until=SystemClock.elapsedRealtime()+5000;
  do{if(spotifyPlayback()==expected)return true;SystemClock.sleep(120);}while(SystemClock.elapsedRealtime()<until);
  return false;
 }

 void currentVersion(Context context,JSONObject out)throws Exception{
  if(!speedianceFocused())throw new SecurityException("speediance_foreground_required");
  context.stopService(new Intent(context,OverlayService.class));
  long until=SystemClock.elapsedRealtime()+15000;
  while((!TrainingAccessibilityService.available()||service()!=null)&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(80);
  if(!TrainingAccessibilityService.available()||service()!=null)throw new SecurityException("accessibility_not_ready_or_microphone_active");
  String id=LocalMusicControl.identity(context).getString("profile_id");
  SpotifyControlStore store=new SpotifyControlStore(context);
  String expected=store.label(id);
  if(expected.isEmpty())throw new SecurityException("spotify_account_mapping_required");

  LocalSpotifyController.perform(context,"prepare",id);
  JSONObject proof=store.latest();
  boolean ready=proof!=null&&store.verifiedProcess(id,LocalAdb.read("pidof com.spotify.music"));
  out.put("prepared",ready).put("prepare_error",proof==null?"none":proof.optString("error"));
  if(!ready||!speedianceFocused())return;

  int before=spotifyPlayback(),target=before==3?2:3;
  out.put("initial_playback",before);
  long began=SystemClock.elapsedRealtime();
  try{
   LocalSpotifyController.perform(context,before==3?"play_pause":"play",id);
   long dispatched=SystemClock.elapsedRealtime();
   boolean changed=waitForPlayback(target);
   JSONObject after=store.latest();
   boolean sameProof=after!=null&&proof.optLong("verified_elapsed",-1)==after.optLong("verified_elapsed",-2)
       &&proof.optLong("generation",-1)==after.optLong("generation",-2)&&store.generation()==proof.optLong("generation");
   out.put("warm_dispatch_ms",dispatched-began).put("warm_confirmed_ms",SystemClock.elapsedRealtime()-began)
       .put("playback_changed",changed).put("same_account_proof",sameProof)
       .put("warm_speediance_foreground",speedianceFocused());
  }finally{
   MusicCommands.dispatchSpotify(context,before==3?"play":"pause");
   out.put("media_restored",waitForPlayback(before==3?3:2));
  }

  LocalSpotifyUi menu=new LocalSpotifyUi(context,id);
  boolean alternateSelected=false;
  try(LocalAdb lease=LocalAdb.lease()){
   LocalSpotifyUi.Node root=menu.open();
   if(!expected.equals(LocalSpotifyUi.current(root)))throw new SecurityException("initial_account_changed");
   LocalSpotifyUi.Node expand=LocalSpotifyUi.accountExpander(root);
   if(expand!=null){menu.tap(expand);root=menu.tree();}
   java.util.List<String> saved=LocalSpotifyUi.saved(root);
   out.put("alternate_accounts",saved.size());
   JSONObject family=new JSONObject(ParentStore.read(DevicePlanning.file(context,"family-profiles.json")));
   JSONArray profiles=family.getJSONArray("profiles");
   for(int i=0;i<profiles.length();i++){
    JSONObject profile=profiles.getJSONObject(i);
    if(!profile.optString("role").equals("adult")||profile.optString("profile_id").equals(id))continue;
    String alternative=store.label(profile.optString("profile_id"));
    if(!alternative.isEmpty()&&saved.contains(alternative)&&!LocalSpotifyUi.requiresPin(LocalSpotifyUi.target(root,alternative))){
     out.put("switch_attempted",true);
     alternateSelected=alternative.equals(menu.select(alternative));break;
    }
   }
  }catch(Exception inventory){out.put("inventory_error",inventory.getClass().getSimpleName());}
  finally{out.put("inventory_returned_to_speediance",menu.finishReturn());}
  out.put("alternate_selected",alternateSelected);
  if(out.optBoolean("switch_attempted")){
   LocalSpotifyController.perform(context,"prepare",id);
   out.put("switch_account_confirmed",store.verifiedProcess(id,LocalAdb.read("pidof com.spotify.music")))
       .put("switch_speediance_foreground",speedianceFocused());
  }
  out.put("passed",out.optBoolean("warm_speediance_foreground")&&out.optBoolean("same_account_proof")
      &&out.optBoolean("playback_changed")&&out.optBoolean("media_restored")&&alternateSelected
      &&out.optBoolean("switch_account_confirmed")&&out.optBoolean("switch_speediance_foreground"));
 }
 @Override public void onStart(){Bundle result=new Bundle();JSONObject out=new JSONObject();Context context=getTargetContext();
  try{
   if(mode.equals("current_version")){
    currentVersion(context,out);
    out.put("training_started",false).put("load_activated",false);
    result.putString("local_spotify",out.toString());finish(out.optBoolean("passed")?-1:0,result);return;
   }
   if(context.getSharedPreferences("overlay",0).getBoolean("voice_enabled",true))throw new SecurityException("microphone_must_remain_off");
   SpotifyControlStore store=new SpotifyControlStore(context);
   JSONObject saved=store.state();out.put("mapping_existed_before_refresh",saved.optJSONObject("bindings")!=null);
   String beforeHash=ParentStore.hash(saved.toString());
   JSONObject actual=LocalMusicControl.identity(context);String id=actual.getString("profile_id");
   out.put("app_runs_without_root",android.os.Process.myUid()>=10000).put("shell_uid_2000",LocalAdb.read("id").startsWith("uid=2000(shell)"));
   if(mode.equals("persistence")){
    out.put("mapping_persisted",!store.label(id).isEmpty()).put("bindings_count",store.state().optJSONObject("bindings").length()).put("verification_invalid_after_process_restart",!store.ready(id)).put("passed",!store.label(id).isEmpty()&&!store.ready(id));
   }else if(mode.equals("edit")){
    String label=store.label(id);if(label.isEmpty())throw new IllegalStateException("existing_binding_required");
    ActivityMonitor monitor=addMonitor(SpotifyBindingActivity.class.getName(),null,false);
    try{
     context.startActivity(new Intent(context,SpotifyBindingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
     SpotifyBindingActivity editor=(SpotifyBindingActivity)monitor.waitForActivityWithTimeout(5000);if(editor==null)throw new IllegalStateException("editor_not_opened");
     long end=SystemClock.elapsedRealtime()+12000;boolean[] ready={false};
     while(SystemClock.elapsedRealtime()<end){runOnMainSync(()->ready[0]=editor.save.isEnabled());if(ready[0])break;SystemClock.sleep(100);}
     if(!ready[0])throw new IllegalStateException("editor_profile_not_ready");
     runOnMainSync(()->{if(!label.equals(editor.name.getText().toString()))throw new SecurityException("editor_wrong_account");editor.save.performClick();});
     end=SystemClock.elapsedRealtime()+10000;while(!editor.isFinishing()&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(100);
     out.put("editor_closed_after_save",editor.isFinishing()).put("mapping_saved_privately",label.equals(new SpotifyControlStore(context).label(id))).put("passed",editor.isFinishing()&&label.equals(store.label(id)));
    }finally{removeMonitor(monitor);}
   }else{
    context.startForegroundService(new Intent(context,OverlayService.class).setAction("show_spotify_player"));
    long end=SystemClock.elapsedRealtime()+12000;OverlayService overlay=null;
    while(SystemClock.elapsedRealtime()<end){overlay=service();if(overlay!=null&&overlay.musicPlayer!=null&&store.currentProfile()!=null)break;SystemClock.sleep(100);}
    if(overlay==null||overlay.musicPlayer==null||store.currentProfile()==null)throw new IllegalStateException("local_profile_or_player_missing");
    final SpotifyMiniPlayer player=overlay.musicPlayer;
    if(mode.equals("mismatch"))LocalSpotifyController.submit(context,"prepare","00000000-0000-0000-0000-000000000000");
    else runOnMainSync(player::prepare);
    end=SystemClock.elapsedRealtime()+45000;
    while(LocalSpotifyController.busy()&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(100);
    JSONObject status=store.latest();if(status==null||LocalSpotifyController.busy())throw new IllegalStateException("local_job_not_completed");
    boolean verified=store.ready(id),blocked="blocked".equals(status.optString("status")),pin=status.optString("error").contains("pin");
    out.put("native_profile_read_locally",id.equals(store.currentProfile()==null?"":store.currentProfile().optString("profile_id"))).put("account_verified",verified).put("status",status.optString("status")).put("error",status.optString("error")).put("pin_blocked",pin).put("mapping_unchanged",beforeHash.equals(ParentStore.hash(store.state().toString())));
    if(mode.equals("mismatch"))out.put("passed",blocked&&!verified&&status.optString("error").contains("Benutzer hat gewechselt"));
    else out.put("passed",verified||(blocked&&pin&&!verified));
    String windows=LocalAdb.read("dumpsys window");boolean nativeFocus=windows.contains("mCurrentFocus=")&&java.util.regex.Pattern.compile("mCurrentFocus=.*com.speediance.faraday/").matcher(windows).find();out.put("speediance_foreground",nativeFocus);
    if(!nativeFocus){out.put("passed",false);String owner="other_or_null";for(String line:windows.split("\n"))if(line.contains("mCurrentFocus=")){if(line.contains("com.spotify.music/"))owner="spotify";else if(line.contains("de.monstercompanion.app/"))owner="companion";}out.put("unexpected_focus_owner",owner);}
    runOnMainSync(player::close);out.put("player_removed",!player.attached);
   }
  }catch(Throwable failure){try{out.put("passed",false).put("failure",failure.getClass().getSimpleName()+":"+failure.getMessage());}catch(Exception ignored){}}
  try{out.put("mode",mode).put("training_started",false).put("load_activated",false).put("weight_changes",false).put("media_commands_sent",0);}catch(Exception ignored){}
  result.putString("local_spotify",out.toString());finish(out.optBoolean("passed")?-1:0,result);
 }
}
