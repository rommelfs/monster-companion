package de.monstercompanion.app;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.*;
import java.io.File;
import java.lang.reflect.Field;
import org.json.*;

/** Fixed decoded-voice integration checks; never starts training or activates load.
 * Separate signed test APK. The production APK exposes no test entry point.
 */
public final class OverlayControlInstrumentation extends Instrumentation {
  String runId,mode,restoreKg;boolean freshSpotifyCheck;File root;JSONArray results=new JSONArray();
  @Override public void onCreate(Bundle args){super.onCreate(args);freshSpotifyCheck=args!=null&&"true".equals(args.getString("fresh_spotify_check"));runId=args==null?"":args.getString("run_id","");mode=args==null?"":args.getString("mode","");restoreKg=args==null?null:args.getString("restore_kg");start();}
  OverlayService service()throws Exception{Field field=OverlayService.class.getDeclaredField("running");field.setAccessible(true);return (OverlayService)field.get(null);}
  boolean submit(String phrase)throws Exception{
    long began=SystemClock.elapsedRealtime();
    CommandParser.Command command=CommandParser.parse(phrase);
    if(!command.action.equals("weight_set")&&!command.action.equals("rotate"))throw new SecurityException("Non-load test allowlist");
    long before=System.currentTimeMillis()/1000;String previous="";try{previous=ParentStore.read(new File(root,"voice-command-status.json"));}catch(Exception ignored){}
    OverlayService overlay=service();if(overlay==null)throw new IllegalStateException("Overlay absent");
    SpeechEngine.deliver(new JSONObject().put("text",phrase).put("result",new JSONArray().put(new JSONObject().put("conf",.99))),overlay.recognitionListener());
    long deadline=SystemClock.elapsedRealtime()+35000;JSONObject receipt=null;
    while(SystemClock.elapsedRealtime()<deadline){
      try{String raw=ParentStore.read(new File(root,"voice-command-status.json"));JSONObject row=new JSONObject(raw);
        if(!raw.equals(previous)&&row.optLong("at_epoch")>=before&&command.action.equals(row.optString("action"))&&(command.kilograms==null||command.kilograms.doubleValue()==row.optDouble("target_kg",-1))){receipt=row;break;}
      }catch(Exception ignored){}SystemClock.sleep(10);
    }
    boolean success=receipt!=null&&(command.action.equals("rotate")?receipt.optString("result").contains("geprüft"):receipt.optString("result").contains("zurückgelesen"));
    JSONObject check=new JSONObject().put("action",command.action).put("target_kg",command.kilograms==null?JSONObject.NULL:command.kilograms).put("message",receipt==null?"No fresh final receipt":receipt.optString("result"));
    if(receipt!=null)check.put("at_epoch",receipt.optLong("at_epoch")).put("command_to_confirmation_ms",receipt.optLong("command_latency_ms",-1));
    if(command.action.equals("weight_set")){
      JSONObject nativeState=new JSONObject(TrainingAccessibilityService.weightState());check.put("native_kg",nativeState.optDouble("current_kg",-1)).put("load_off",nativeState.optBoolean("load_off"));success=success&&nativeState.optBoolean("load_off")&&nativeState.optDouble("current_kg",-1)==command.kilograms;
      try{JSONObject record=new JSONObject(ParentStore.read(new File(getTargetContext().getFilesDir(),"local-control-last.json")));check.put("native_result",record.optJSONObject("native_result")).put("timings_ms",record.optJSONObject("timings_ms"));}catch(Exception ignored){}
    }else check.put("display_rotation",((android.view.WindowManager)getTargetContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation());
    check.put("passed",success).put("elapsed_ms",SystemClock.elapsedRealtime()-began);results.put(check);
    return success;
  }
  int spotifyPlayback()throws Exception{
    String current="";int found=-1,count=0;
    for(String line:LocalAdb.shell("dumpsys media_session").split("\n")){
      String text=line.trim();if(text.startsWith("package="))current=text.substring(8);
      if(current.equals("com.spotify.music")&&text.startsWith("state=PlaybackState")){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("state=PlaybackState \\{state=([0-9]+)").matcher(text);
        if(m.find()){found=Integer.parseInt(m.group(1));count++;current="";}
      }
    }return count==1?found:-1;
  }
  boolean spotifyVoice(String phrase,int expected)throws Exception{
    CommandParser.Command command=CommandParser.parse(phrase);
    if(!command.action.equals("play")&&!command.action.equals("pause"))throw new SecurityException("Music-only test");
    long began=SystemClock.elapsedRealtime();OverlayService overlay=service();
    SpeechEngine.deliver(new JSONObject().put("text",phrase).put("result",new JSONArray().put(new JSONObject().put("conf",.99))),new SpeechEngine.Listener(){
      public void status(String s){}public void partial(String s){}public void done(){}
      public void result(String text){new Handler(Looper.getMainLooper()).post(()->overlay.execute(CommandParser.parse(text),text));}
    });
    long until=SystemClock.elapsedRealtime()+55000;int observed=-1;
    do{SystemClock.sleep(300);observed=spotifyPlayback();if(observed==expected)break;}while(SystemClock.elapsedRealtime()<until);
    boolean passed=observed==expected;results.put(new JSONObject().put("action",command.action).put("expected_spotify_state",expected).put("observed_spotify_state",observed).put("passed",passed).put("at_epoch",System.currentTimeMillis()/1000).put("elapsed_ms",SystemClock.elapsedRealtime()-began));return passed;
  }
  @Override public void onStart(){Bundle result=new Bundle();
    try{
      if(mode.equals("display_state")){
        Context c=getTargetContext();File f=new File(c.getFilesDir(),"local-control-rotation.json");
        JSONObject state=new JSONObject().put("current",new LocalDeviceControl(c).display()).put("saved",f.isFile()?new JSONObject(ParentStore.read(f)):JSONObject.NULL);
        state.put("voice_enabled",c.getSharedPreferences("overlay",0).getBoolean("voice_enabled",true)).put("autostart",BootStart.enabled(c)).put("input",c.getSharedPreferences("overlay",0).getInt("input",0)).put("microphone_permission",new MicrophoneMonitor(c,()->{}).permitted()).put("usb_audio_available",new MicrophoneMonitor(c,()->{}).find(SpeechEngine.INPUT_USB)!=null);
        result.putString("display_state",state.toString());finish(-1,result);return;
      }
      java.util.UUID.fromString(runId);if(!mode.equals("weights")&&!mode.equals("single_weight")&&!mode.equals("mapped_probe")&&!mode.equals("spotify")&&!mode.equals("weight_reject")&&!mode.equals("key_probe")&&!mode.equals("rotation")&&!mode.equals("local_checks")&&!mode.equals("long_lease")&&!mode.equals("weight_guard"))throw new SecurityException("Unknown test mode");
      Context c=getTargetContext();root=c.getExternalFilesDir(null);c.startForegroundService(new Intent(c,OverlayService.class));
      long deadline=SystemClock.elapsedRealtime()+10000;while(service()==null&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(100);
      ParentStore.write(new File(root,"control-test-ready.json"),new JSONObject().put("run_id",runId).put("ready",service()!=null).toString());
      deadline=SystemClock.elapsedRealtime()+30000;boolean go=false;
      while(SystemClock.elapsedRealtime()<deadline){try{JSONObject gate=new JSONObject(ParentStore.read(new File(root,"control-test-go.json")));if(runId.equals(gate.optString("run_id"))){go=true;break;}}catch(Exception ignored){}SystemClock.sleep(100);}
      if(!go)throw new IllegalStateException("Host did not confirm fresh preconditions");
      // Allows the host to disconnect after the gate; commands themselves run locally.
      SystemClock.sleep(5000);
      if(mode.equals("key_probe")){
        LocalDeviceControl control=new LocalDeviceControl(c);control.deadline=SystemClock.elapsedRealtime()+20000;
        JSONObject before,after,firstProfile;long keyMs,changeMs;long began=SystemClock.elapsedRealtime();
        File probeJournal=new File(c.getFilesDir(),"key-probe-last.json");
        try(LocalAdb lease=LocalAdb.lease()){
          if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("Shell UID mismatch");
          control.focus();firstProfile=control.profile();before=control.snapshot();double initial=before.getDouble("current_kg");LocalControlRules.plan(before,initial,initial);
          if(initial<=1||initial>100)throw new SecurityException("Probe weight outside bounded range");
          if(!LocalControlRules.sameProfile(firstProfile,control.profile()))throw new SecurityException("Native profile changed");
          before=control.snapshot();LocalControlRules.plan(before,initial,initial);long readAt=SystemClock.elapsedRealtime();control.focus();control.live();
          if(SystemClock.elapsedRealtime()-readAt>400)throw new SecurityException("Snapshot too old");
          ParentStore.write(probeJournal,new JSONObject().put("request_id",runId).put("status","running").put("key_code",20).put("before_kg",initial).toString());
          long keyAt=SystemClock.elapsedRealtime();LocalAdb.shell("input keyevent KEYCODE_DPAD_DOWN");keyMs=SystemClock.elapsedRealtime()-keyAt;
          long settleUntil=SystemClock.elapsedRealtime()+1500;
          do{SystemClock.sleep(40);after=control.snapshot();LocalControlRules.plan(after,after.getDouble("current_kg"),after.getDouble("current_kg"));if(after.getDouble("current_kg")!=initial)break;}while(SystemClock.elapsedRealtime()<settleUntil);
          changeMs=SystemClock.elapsedRealtime()-keyAt;
          if(!LocalControlRules.sameProfile(firstProfile,control.profile()))throw new SecurityException("Native profile changed after key");
          ParentStore.write(probeJournal,new JSONObject().put("request_id",runId).put("status","read_back").put("before_kg",initial).put("after_kg",after.getDouble("current_kg")).put("load_off",true).toString());
        }
        double initial=before.getDouble("current_kg"),value=after.getDouble("current_kg"),delta=value-initial;String restored="No weight change";
        if(delta!=0){LocalControlRules.plan(after,value,initial);restored=control.execute(CommandParser.parse("Gewicht auf "+initial+" Kilo"));}
        JSONObject finalState=new JSONObject(TrainingAccessibilityService.weightState());
        boolean success=(delta==-.5||delta==-1)&&restored.contains("zurückgelesen")&&finalState.optBoolean("load_off")&&finalState.optDouble("current_kg",-1)==initial;
        results.put(new JSONObject().put("action","key_probe").put("before_kg",initial).put("after_key_kg",value).put("delta_kg",delta).put("key_roundtrip_ms",keyMs).put("key_to_readback_ms",changeMs).put("elapsed_ms",SystemClock.elapsedRealtime()-began).put("restored_kg",finalState.optDouble("current_kg",-1)).put("load_off",finalState.optBoolean("load_off")).put("restore_message",restored).put("passed",success).put("at_epoch",System.currentTimeMillis()/1000));
      }else if(mode.equals("mapped_probe")){
        try(LocalAdb lease=LocalAdb.lease()){
          if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("Nonroot shell required");
          LocalControlProfiles profiles=new LocalControlProfiles(c);JSONArray rows=profiles.mappings();
          String id=LocalNativeWeight.nonce(),agent=LocalNativeWeight.agent(c),pid=LocalNativeWeight.pid();
          String options=LocalNativeWeight.mappedRequest(id,rows,16,34,SystemClock.elapsedRealtime()+2500).replace("set-mapped31502|","probe-mapped31502|");
          long began=SystemClock.elapsedRealtime();JSONObject reply=LocalNativeWeight.dispatch(agent,pid,options,id);
          boolean bound=false;for(int n=0;n<rows.length();n++)if(rows.getJSONObject(n).getString("profile_id").equals(reply.optString("profile_id")))bound=true;
          results.put(new JSONObject().put("action","mapped_profile_probe").put("passed",bound&&!reply.optBoolean("action_issued",true)&&("rejected".equals(reply.optString("phase"))||"preview".equals(reply.optString("phase")))).put("native_result",reply).put("at_epoch",System.currentTimeMillis()/1000).put("elapsed_ms",SystemClock.elapsedRealtime()-began));
        }
      }else if(mode.equals("local_checks")||mode.equals("long_lease")){
        for(int i=0;i<(mode.equals("long_lease")?2:3);i++){
          long began=SystemClock.elapsedRealtime();
          try(LocalAdb lease=LocalAdb.lease()){
            if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("Local shell mismatch");
            JSONObject profile=new LocalControlProfiles(c).current();if(profile.optString("profile_id").isEmpty())throw new SecurityException("No bound native profile");
            if(!new LocalDeviceControl(c).runner("--check").equals("own_runner_ready uid=2000 no_input_sent"))throw new SecurityException("Own runner unavailable");
            if(mode.equals("long_lease")&&i==0)SystemClock.sleep(13000);
          }
          results.put(new JSONObject().put("action","local_checks").put("passed",true).put("at_epoch",System.currentTimeMillis()/1000).put("elapsed_ms",SystemClock.elapsedRealtime()-began));
        }
      }else if(mode.equals("weight_guard")){
        // Never send this negative test from a usable weight page: no navigation
        // into training, no valid load-OFF wheel and therefore no possible motion.
        JSONObject initial=new JSONObject(TrainingAccessibilityService.weightState());
        if(!initial.has("error"))throw new SecurityException("Guard test requires no usable weight view");
        File journal=new File(c.getFilesDir(),"local-control-last.json");String previous="";
        try{previous=new JSONObject(ParentStore.read(journal)).optString("request_id");}catch(Exception ignored){}
        boolean accepted=submit("Gewicht auf dreizehn Kilo");
        JSONObject record=new JSONObject(ParentStore.read(journal));JSONObject check=results.getJSONObject(results.length()-1);
        boolean blocked=!accepted&&!record.optString("request_id").isEmpty()&&!record.optString("request_id").equals(previous)
            &&"weight_set".equals(record.optString("action"))&&record.optDouble("target_kg",-1)==13
            &&"blocked".equals(record.optString("status"))&&"initial_weight".equals(record.optString("stage"))
            &&record.optInt("boot_count",-1)==android.provider.Settings.Global.getInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-2);
        check.put("action","weight_guard").put("passed",blocked).put("signed_profile_mapping_verified_before_guard",blocked).put("weight_input_blocked",blocked);
        check.remove("load_off");check.put("load_state","not_confirmed");
      }else if(mode.equals("spotify")){
        if(freshSpotifyCheck)new SpotifyControlStore(c).invalidate();
        if(spotifyVoice("Musik abspielen",3)){
          spotifyVoice("Musik pausieren",2);SystemClock.sleep(4000);
          SpotifyControlStore wrapper=new SpotifyControlStore(c);JSONObject last=wrapper.latest();
          results.getJSONObject(results.length()-1).put("last_spotify_account_cache_ready",last!=null&&wrapper.ready(last.optString("profile_id")));
        }
      }else if(mode.equals("weight_reject")){
        JSONObject before=new JSONObject(TrainingAccessibilityService.weightState());double initial=before.getDouble("current_kg");
        if(!before.optBoolean("load_off"))throw new SecurityException("OFF required");
        double target=Double.parseDouble(restoreKg);LocalControlRules.kg(target);
        submit("Gewicht auf "+target+" Kilo");
        JSONObject record=new JSONObject(ParentStore.read(new File(c.getFilesDir(),"local-control-last.json")));
        JSONObject nativeReply=record.optJSONObject("native_result"),after=new JSONObject(TrainingAccessibilityService.weightState());
        JSONObject check=results.getJSONObject(results.length()-1);
        check.put("expected_rejection",true).put("passed","blocked".equals(record.optString("status"))&&nativeReply!=null&&
            LocalNativeWeight.rejected(nativeReply)&&"target_index_ambiguous".equals(nativeReply.optString("reason"))&&
            after.optBoolean("load_off")&&after.optDouble("current_kg",-1)==initial);
      }else if(mode.equals("single_weight")){
        double target=Double.parseDouble(restoreKg);LocalControlRules.kg(target);
        submit("Gewicht auf "+target+" Kilo");
      }else if(mode.equals("weights")){
        JSONObject state=new JSONObject(TrainingAccessibilityService.weightState());double initial=state.getDouble("current_kg");
        if(!state.optBoolean("load_off")||initial<12||initial>105)throw new IllegalStateException("Native OFF state or bounded test weight missing");
        boolean proceed=true;
        if(restoreKg!=null){double restore=Double.parseDouble(restoreKg);if(!Double.isFinite(restore)||restore<12||restore>105||restore*2!=Math.rint(restore*2))throw new SecurityException("Invalid restore target");if(restore!=initial){proceed=submit("Gewicht auf "+restore+" Kilo");if(proceed)initial=restore;}}
        if(proceed&&submit("Gewicht auf "+(initial-1)+" Kilo"))submit("Gewicht auf "+initial+" Kilo");
      }else if(submit("Bildschirm drehen"))submit("Bildschirm drehen");
      result.putString("cases",results.toString());result.putBoolean("load_activated",false);result.putBoolean("training_started",false);result.putString("scope",mode.equals("local_checks")||mode.equals("long_lease")?"Production local lease, native profile and runner readiness; no input":mode.equals("key_probe")?"One Android DPAD_DOWN key with production profile/load guards; no voice stimulus":"Decoded speech through production OverlayService; no actual microphone stimulus");finish(-1,result);
    }catch(Throwable failure){result.putString("error",failure.toString());result.putString("cases",results.toString());finish(0,result);}
  }
}
