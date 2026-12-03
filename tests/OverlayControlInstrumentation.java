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
  String runId,mode,restoreKg;File root;JSONArray results=new JSONArray();
  @Override public void onCreate(Bundle args){super.onCreate(args);runId=args==null?"":args.getString("run_id","");mode=args==null?"":args.getString("mode","");restoreKg=args==null?null:args.getString("restore_kg");start();}
  OverlayService service()throws Exception{Field field=OverlayService.class.getDeclaredField("running");field.setAccessible(true);return (OverlayService)field.get(null);}
  boolean submit(String phrase)throws Exception{
    CommandParser.Command command=CommandParser.parse(phrase);
    if(!command.action.equals("weight_set")&&!command.action.equals("rotate"))throw new SecurityException("Non-load test allowlist");
    long before=System.currentTimeMillis()/1000;String previous="";try{previous=ParentStore.read(new File(root,"voice-command-status.json"));}catch(Exception ignored){}
    OverlayService overlay=service();if(overlay==null)throw new IllegalStateException("Overlay absent");
    final boolean[] delivered={false};
    SpeechEngine.deliver(new JSONObject().put("text",phrase).put("result",new JSONArray().put(new JSONObject().put("conf",.99))),new SpeechEngine.Listener(){
      public void status(String s){}public void partial(String s){}public void done(){}
      public void result(String text){delivered[0]=true;new Handler(Looper.getMainLooper()).post(()->overlay.execute(CommandParser.parse(text),text));}
    });
    if(!delivered[0])throw new IllegalStateException("Decoder rejected fixture");
    long deadline=SystemClock.elapsedRealtime()+35000;JSONObject receipt=null;
    while(SystemClock.elapsedRealtime()<deadline){
      try{String raw=ParentStore.read(new File(root,"voice-command-status.json"));JSONObject row=new JSONObject(raw);
        if(!raw.equals(previous)&&row.optLong("at_epoch")>=before&&command.action.equals(row.optString("action"))&&(command.kilograms==null||command.kilograms.doubleValue()==row.optDouble("target_kg",-1))){receipt=row;break;}
      }catch(Exception ignored){}SystemClock.sleep(100);
    }
    boolean success=receipt!=null&&(command.action.equals("rotate")?receipt.optString("result").contains("geprüft"):receipt.optString("result").contains("zurückgelesen"));
    JSONObject check=new JSONObject().put("action",command.action).put("target_kg",command.kilograms==null?JSONObject.NULL:command.kilograms).put("message",receipt==null?"No fresh final receipt":receipt.optString("result"));
    if(receipt!=null)check.put("at_epoch",receipt.optLong("at_epoch"));
    if(command.action.equals("weight_set")){
      JSONObject nativeState=new JSONObject(TrainingAccessibilityService.weightState());check.put("native_kg",nativeState.optDouble("current_kg",-1)).put("load_off",nativeState.optBoolean("load_off"));success=success&&nativeState.optBoolean("load_off")&&nativeState.optDouble("current_kg",-1)==command.kilograms;
    }else check.put("display_rotation",((android.view.WindowManager)getTargetContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation());
    check.put("passed",success);results.put(check);
    return success;
  }
  @Override public void onStart(){Bundle result=new Bundle();
    try{
      if(mode.equals("display_state")){
        Context c=getTargetContext();File f=new File(c.getFilesDir(),"local-control-rotation.json");
        JSONObject state=new JSONObject().put("current",new LocalDeviceControl(c).display()).put("saved",f.isFile()?new JSONObject(ParentStore.read(f)):JSONObject.NULL);
        result.putString("display_state",state.toString());finish(-1,result);return;
      }
      java.util.UUID.fromString(runId);if(!mode.equals("weights")&&!mode.equals("rotation")&&!mode.equals("local_checks")&&!mode.equals("weight_guard"))throw new SecurityException("Unknown test mode");
      Context c=getTargetContext();root=c.getExternalFilesDir(null);c.startForegroundService(new Intent(c,OverlayService.class));
      long deadline=SystemClock.elapsedRealtime()+10000;while(service()==null&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(100);
      ParentStore.write(new File(root,"control-test-ready.json"),new JSONObject().put("run_id",runId).put("ready",service()!=null).toString());
      deadline=SystemClock.elapsedRealtime()+30000;boolean go=false;
      while(SystemClock.elapsedRealtime()<deadline){try{JSONObject gate=new JSONObject(ParentStore.read(new File(root,"control-test-go.json")));if(runId.equals(gate.optString("run_id"))){go=true;break;}}catch(Exception ignored){}SystemClock.sleep(100);}
      if(!go)throw new IllegalStateException("Host did not confirm fresh preconditions");
      // Allows the host to disconnect after the gate; commands themselves run locally.
      SystemClock.sleep(5000);
      if(mode.equals("local_checks")){
        for(int i=0;i<3;i++){
          long began=SystemClock.elapsedRealtime();
          try(LocalAdb lease=LocalAdb.lease()){
            if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("Local shell mismatch");
            JSONObject profile=new LocalControlProfiles(c).current();if(profile.optString("profile_id").isEmpty())throw new SecurityException("No bound native profile");
            if(!new LocalDeviceControl(c).runner("--check").equals("own_runner_ready uid=2000 no_input_sent"))throw new SecurityException("Own runner unavailable");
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
        check.put("action","weight_guard").put("passed",blocked).put("native_profile_verified_before_guard",blocked).put("weight_input_blocked",blocked);
        check.remove("load_off");check.put("load_state","not_confirmed");
      }else if(mode.equals("weights")){
        JSONObject state=new JSONObject(TrainingAccessibilityService.weightState());double initial=state.getDouble("current_kg");
        if(!state.optBoolean("load_off")||initial<12||initial>105)throw new IllegalStateException("Native OFF state or bounded test weight missing");
        boolean proceed=true;
        if(restoreKg!=null){double restore=Double.parseDouble(restoreKg);if(!Double.isFinite(restore)||restore<12||restore>105||restore*2!=Math.rint(restore*2))throw new SecurityException("Invalid restore target");if(restore!=initial){proceed=submit("Gewicht auf "+restore+" Kilo");if(proceed)initial=restore;}}
        if(proceed&&submit("Gewicht auf "+(initial-1)+" Kilo"))submit("Gewicht auf "+initial+" Kilo");
      }else if(submit("Bildschirm drehen"))submit("Bildschirm drehen");
      result.putString("cases",results.toString());result.putBoolean("load_activated",false);result.putBoolean("training_started",false);result.putString("scope",mode.equals("local_checks")?"Production local lease, native profile and runner readiness; no input":"Decoded speech through production OverlayService; no actual microphone stimulus");finish(-1,result);
    }catch(Throwable failure){result.putString("error",failure.toString());result.putString("cases",results.toString());finish(0,result);}
  }
}
