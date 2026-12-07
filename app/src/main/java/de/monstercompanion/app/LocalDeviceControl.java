package de.monstercompanion.app;

import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.*;
import org.json.*;

/** Local controls for the weight wheel, guarded load activation and rotation. */
class LocalDeviceControl {
  static final Object LOCK=new Object();
  final Context context;final File journal,rotation;final LocalControlProfiles profiles;
  long deadline;String preflightPid;boolean inputStarted;String stage="idle";
  LocalDeviceControl(Context c)throws Exception{
    context=c;profiles=new LocalControlProfiles(c);journal=new File(c.getFilesDir(),"local-control-last.json");rotation=new File(c.getFilesDir(),"local-control-rotation.json");
  }
  void live()throws IOException{if(Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)throw new IOException("Steuerbefehl abgelaufen · keine erneute Eingabe");}
  void focus()throws Exception{
    live();String raw=LocalAdb.read("dumpsys window");int matches=0;
    for(String line:raw.split("\n"))if(line.contains("mCurrentFocus=")){if(!line.contains("com.speediance.faraday/com.speediance.faraday.MainActivity"))throw new IOException("Speediance nicht im Vordergrund · keine Änderung");matches++;}
    if(matches!=1)throw new IOException("Speediance-Fokus nicht bestätigt · keine Änderung");
  }
  JSONObject snapshot()throws Exception{
    live();JSONObject s=new JSONObject(TrainingAccessibilityService.weightState());if(s.has("error"))throw new IllegalArgumentException(s.getString("error"));return s;
  }
  private JSONObject adjustableSnapshot()throws Exception{
    live();JSONObject state=new JSONObject(TrainingAccessibilityService.adjustableWeightState());
    if(state.has("error"))throw new IllegalArgumentException(state.getString("error"));
    return state;
  }
  JSONObject profile()throws Exception{return profiles.current();}
  private String dragCommand()throws Exception{
    String path=context.getApplicationInfo().sourceDir;
    if(!path.matches("/data/app/[A-Za-z0-9_~./+=-]+/base\\.apk"))throw new SecurityException("Eigene APK nicht eindeutig");
    return "env CLASSPATH="+path+" app_process /system/bin de.monstercompanion.shell.ShellWeightDrag ";
  }
  String runner(String parameters)throws Exception{
    if(!parameters.equals("--check"))throw new SecurityException("Nur die Runner-Verfügbarkeit darf geprüft werden");
    return LocalAdb.shell(dragCommand()+parameters);
  }

  private LocalAdb openDragSession()throws Exception{
    LocalAdb session=new LocalAdb();
    try{
      session.deadline=deadline;
      session.open("shell:if [ -t 0 ]; then stty -echo || exit 74; fi; exec "+dragCommand()+"--session");
      if(!"own_drag_ready".equals(session.asciiLine()))throw new IOException("Wischpfad nicht bereit");
      return session;
    }catch(Exception failure){
      session.close();
      throw failure;
    }
  }
  String nativeAgent()throws Exception{return LocalNativeWeight.agent(context);}
  String nativePid()throws Exception{return LocalNativeWeight.pid();}
  JSONObject nativeSet(String agent,String pid,String options,String id)throws Exception{return LocalNativeWeight.dispatch(agent,pid,options,id);}
  JSONObject nativeResult,timings=new JSONObject();long lastTick=SystemClock.elapsedRealtime();
  void mark(String name)throws Exception{long now=SystemClock.elapsedRealtime();timings.put(name,now-lastTick);lastTick=now;}
  JSONArray mappedProfiles()throws Exception{return profiles.mappings();}
  String weight(CommandParser.Command command)throws Exception{
    if(command.kilograms==null)throw new IllegalArgumentException("Zielgewicht fehlt");double target=LocalControlRules.kg(command.kilograms);
    live();if(SpotifyControlStore.checking(context))throw new IOException("Spotify-Prüfung läuft · bitte danach erneut sprechen");
    stage="profile_mapping";JSONArray authorized=mappedProfiles();mark("profile_mapping");
    stage="initial_weight";JSONObject first=snapshot();double expected=first.getDouble("current_kg");LocalControlRules.plan(first,expected,expected);mark("initial_weight");
    String agent=nativeAgent(),pid=preflightPid!=null?preflightPid:nativePid();mark("agent_and_pid");live();
    if(SpotifyControlStore.checking(context))throw new IOException("Spotify-Prüfung läuft · keine Änderung");
    String id=LocalNativeWeight.nonce();
    String options=LocalNativeWeight.mappedRequest(id,authorized,expected,target,Math.min(deadline,SystemClock.elapsedRealtime()+2500));
    JSONObject pending=new JSONObject(ParentStore.read(journal));pending.put("status","dispatch_pending").put("native_request_id",id);ParentStore.write(journal,pending.toString());mark("request_and_journal");
    // Current identity is deliberately NOT cached: the native agent resolves it
    // against these signed candidates and rechecks it before and after the action.
    stage="native_set";inputStarted=true;
    nativeResult=nativeSet(agent,pid,options,id);mark("native_dispatch_and_confirmation");
    if(!id.equals(nativeResult.optString("request_id")))throw new IOException("Falsche native Rückmeldung");
    if(LocalNativeWeight.rejected(nativeResult)){inputStarted=false;throw new IllegalArgumentException(LocalNativeWeight.rejection(nativeResult));}
    LocalNativeWeight.confirmedMapped(nativeResult,authorized,expected,target);
    stage="readback_weight";live();JSONObject after=snapshot();LocalControlRules.plan(after,target,target);mark("display_weight_readback");
    stage="readback_process";if(!pid.equals(nativePid()))throw new IOException("Speediance-Prozess während der Bedienung gewechselt");mark("process_readback");
    // Never resurrect the old success claim by changing just the receipt
    // validator. This legacy path has no committed-value readback producer.
    throw new IOException("Nur Wähleranzeige gelesen · Gewichtsübernahme nicht bestätigt");
  }
  int setting(String name)throws Exception{return Integer.parseInt(LocalAdb.read("settings get system "+name));}
  JSONObject display()throws Exception{
    String raw=LocalAdb.read("dumpsys window displays");Matcher m=Pattern.compile("mRotation=(\\d+)").matcher(raw);if(!m.find())throw new IOException("Displayrotation nicht lesbar");
    return new JSONObject().put("user",LocalAdb.read("wm user-rotation")).put("fixed",LocalAdb.read("wm fixed-to-user-rotation")).put("rotation",Integer.parseInt(m.group(1))).put("auto_setting",setting("accelerometer_rotation")).put("user_setting",setting("user_rotation"));
  }
  static void validDisplay(JSONObject s)throws Exception{
    if(!s.getString("user").matches("free|lock [0-3]")||!s.getString("fixed").matches("default|enabled|disabled")||s.getInt("rotation")<0||s.getInt("rotation")>3||s.getInt("user_setting")<0||s.getInt("user_setting")>3||s.getInt("auto_setting")<0||s.getInt("auto_setting")>1)throw new SecurityException("Displayzustand nicht unterstützt");
  }
  void screen(String command)throws Exception{LocalAdb.shell(command);}
  void restore(JSONObject s)throws Exception{
    validDisplay(s);
    // On the native home page, releasing the policy while still at 180 degrees
    // can latch that actual rotation. First apply and read back the saved angle.
    screen("wm user-rotation lock "+s.getInt("rotation"));screen("wm fixed-to-user-rotation enabled");
    long until=SystemClock.elapsedRealtime()+1800;boolean applied=false;
    do{if(display().getInt("rotation")==s.getInt("rotation")){applied=true;break;}SystemClock.sleep(80);}while(SystemClock.elapsedRealtime()<until);
    if(!applied)throw new IOException("Ausgangsdrehung nicht bestätigt");
    screen("settings put system user_rotation "+s.getInt("user_setting"));screen("settings put system accelerometer_rotation "+s.getInt("auto_setting"));
    screen("wm user-rotation "+s.getString("user"));screen("wm fixed-to-user-rotation "+s.getString("fixed"));
  }
  static boolean sameDisplay(JSONObject a,JSONObject b)throws Exception{for(String k:new String[]{"user","fixed","rotation","auto_setting","user_setting"})if(!a.get(k).equals(b.get(k)))return false;return true;}
  static boolean interruptedRotation(JSONObject saved,JSONObject now)throws Exception{
    JSONObject old=saved.getJSONObject("original");validDisplay(old);int target=saved.getInt("target");if(target!=0&&target!=2)throw new SecurityException("Drehbeleg ungültig");
    if(sameDisplay(old,now))return false;
    boolean ownPartial=now.getString("user").equals("lock "+target)&&now.getInt("user_setting")==target&&now.getInt("auto_setting")==0
        &&(now.getString("fixed").equals(old.getString("fixed"))||now.getString("fixed").equals("enabled"))
        &&(now.getInt("rotation")==old.getInt("rotation")||now.getInt("rotation")==target);
    if(!ownPartial)throw new SecurityException("Unterbrochene Drehung · veränderte Displayeinstellungen bitte prüfen");return true;
  }
  int boot(){return android.provider.Settings.Global.getInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);}
  String rotate()throws Exception{
    JSONObject before=display();validDisplay(before);int actual=before.getInt("rotation");if(actual!=0&&actual!=2)throw new IOException("Drehung nur aus Hochformat möglich");
    JSONObject saved=rotation.isFile()?new JSONObject(ParentStore.read(rotation)):null;
    boolean pending=saved!=null&&saved.optBoolean("pending");
    boolean returning=saved!=null&&saved.getInt("boot_count")==boot()&&(pending?interruptedRotation(saved,before):sameDisplay(before,saved.getJSONObject("applied")));
    JSONObject original=returning?saved.getJSONObject("original"):before;validDisplay(original);live();
    if(!returning)ParentStore.write(rotation,new JSONObject().put("boot_count",boot()).put("original",original).put("target",actual==0?2:0).put("pending",true).toString());
    try{
      inputStarted=true;
      if(returning)restore(original);
      else {LocalAdb.shell("wm user-rotation lock "+(actual==0?2:0));LocalAdb.shell("wm fixed-to-user-rotation enabled");}
      SystemClock.sleep(700);live();JSONObject after=display();
      if(returning){if(!sameDisplay(original,after))throw new IOException("Drehrückstellung nicht bestätigt");if(!rotation.delete())throw new IOException("Drehbeleg nicht abgeschlossen");return "Vorherige Dreheinstellung wiederhergestellt · geprüft";}
      if(after.getInt("rotation")!=(actual==0?2:0)||!after.getString("fixed").equals("enabled")||!after.getString("user").equals("lock "+(actual==0?2:0)))throw new IOException("Bildschirmdrehung nicht bestätigt");
      ParentStore.write(rotation,new JSONObject().put("boot_count",boot()).put("original",original).put("applied",after).toString());return "Bildschirm um 180° gedreht · am Gerät geprüft";
    }catch(Exception e){restore(before);if(!returning)rotation.delete();throw e;}
  }
  private void recordWeightAdjustment(JSONObject record)throws Exception{
    ParentStore.write(journal,record.toString());
    File directory=context.getExternalFilesDir(null);
    if(directory!=null)ParentStore.write(new File(directory,"weight-adjust-status.json"),record.toString());
  }

  private void requireSpeedianceBuild()throws Exception{
    android.content.pm.PackageInfo info=context.getPackageManager().getPackageInfo(TrainingControls.PACKAGE,0);
    if(!"3.15.02".equals(info.versionName)||info.versionCode!=31502)
      throw new IOException("Gewichtssteuerung für diese Speediance-Version nicht bestätigt");
  }

  String activateLoad(BooleanSupplier permitted){
    synchronized(LOCK){
      deadline=SystemClock.elapsedRealtime()+7500;
      try(LocalAdb lease=LocalAdb.lease()){
        requireSpeedianceBuild();
        int bootCount=boot();
        if(bootCount<0)throw new IOException("Speediance-Prozess nicht eindeutig");
        String identity=LocalNativeWeight.identityPid(LocalAdb.read("id -u && pidof com.speediance.faraday"));
        focus();
        JSONObject initial=adjustableSnapshot();
        JSONObject slot=initial.optJSONObject("guided");
        if(slot!=null)return activateGuidedLoad(slot,identity,bootCount,permitted);
        JSONArray mapped=mappedProfiles();
        try(LocalNativeProfile session=new LocalNativeProfile()){
          session.adb.deadline=deadline;
          LocalNativeProfile.MainWeightReader reader=session.new MainWeightReader();
          if(!reader.mappedBy(mapped))throw new IOException("Speediance-Profil nicht zugeordnet");
          double storedKg=reader.kilograms();
          focus();
          JSONObject view=snapshot();
          int window=view.getInt("window_id");
          LocalControlRules.requireLoadActivationWeight(view,window,storedKg);
          if(boot()!=bootCount||!identity.equals(LocalAdb.read("pidof com.speediance.faraday"))
              ||reader.kilograms()!=storedKg)throw new IOException("Speediance-Profil oder Hauptgewicht geändert");
          long validUntil=deadline;
          return TrainingAccessibilityService.activateLoad(window,storedKg,()->
              SystemClock.elapsedRealtime()<validUntil&&permitted.getAsBoolean()&&!SpotifyControlStore.checking(context));
        }
      }catch(IllegalArgumentException|IOException failure){
        String message=failure.getMessage();
        if(message!=null&&!message.isEmpty()&&message.length()<=180)return message;
        return "Einschalten nicht eindeutig bestätigt · Lastanzeige prüfen";
      }catch(Exception failure){
        return "Einschalten nicht eindeutig bestätigt · Lastanzeige prüfen";
      }
    }
  }

  private String activateGuidedLoad(JSONObject slot,String pid,int bootCount,BooleanSupplier permitted)throws Exception{
    try(LocalNativeProfile reader=new LocalNativeProfile()){
      reader.adb.deadline=deadline;
      String profile=guidedIdentity(reader,pid,bootCount,permitted);
      GuidedCourseReadback.Value model=GuidedCourseReadback.observe(context,pid);
      requireSameGuidedSet(model,model,slot);
      JSONObject view=guidedView(slot);
      double kg=model.kg.doubleValue();
      GuidedWeightUi.requireLoadActivation(view,slot,kg);
      requireGuidedIdentity(profile,reader,pid,bootCount,permitted);
      GuidedCourseReadback.Value latest=GuidedCourseReadback.observe(context,pid);
      requireSameGuidedSet(model,latest,slot);
      if(latest.kg.doubleValue()!=kg)throw new IOException("Satzgewicht hat sich seit der Prüfung geändert");
      long validUntil=Math.min(deadline,SystemClock.elapsedRealtime()+700);
      return TrainingAccessibilityService.activateLoad(slot.getInt("window_id"),kg,slot,()->
          SystemClock.elapsedRealtime()<validUntil&&permitted.getAsBoolean()&&!SpotifyControlStore.checking(context));
    }
  }

  String guidedCommand(String action,BooleanSupplier permitted){
    synchronized(LOCK){
      long started=SystemClock.elapsedRealtime();
      deadline=started+8000;
      if(CommandParser.exerciseAction(action))return guidedExerciseCommand(action,permitted,started);
      try(LocalAdb lease=LocalAdb.lease();LocalNativeProfile reader=new LocalNativeProfile()){
        requireSpeedianceBuild();
        int bootCount=boot();
        if(bootCount<0)throw new IOException("Speediance-Prozess nicht eindeutig");
        String pid=LocalNativeWeight.identityPid(LocalAdb.read("id -u && pidof com.speediance.faraday"));
        reader.adb.deadline=deadline;
        JSONObject slot=new JSONObject(TrainingAccessibilityService.guidedControlState());
        if(!slot.has("window_id"))return "Bitte den geführten Satz in Speediance öffnen";
        if(!action.equals("workout_pause")&&!slot.getBoolean("load_off"))
          return "Bitte zuerst die Last ausschalten";
        String profile=guidedIdentity(reader,pid,bootCount,permitted);
        GuidedCourseReadback.Value before=GuidedCourseReadback.observe(context,pid);
        if(before.set!=slot.getInt("set"))throw new IOException("Geführter Satz hat sich geändert");
        boolean playback=action.equals("workout_pause")||action.equals("workout_resume");
        int expectedPause=action.equals("workout_pause")?1:0;
        boolean navigation=action.equals("next_set")||action.equals("previous_set");
        int nextSet=before.set+(action.equals("next_set")?1:-1);
        if(playback){
          if(before.paused<0)return "Pausenzustand nicht eindeutig lesbar";
          if(before.paused==expectedPause)
            return expectedPause==1?"Training ist bereits pausiert":"Training läuft bereits";
        }
        if(navigation&&(nextSet<1||nextSet>slot.getInt("set_count")))
          return "Kein weiterer Satz dieser Übung in dieser Richtung";
        long validUntil=Math.min(deadline,SystemClock.elapsedRealtime()+700);
        if(!TrainingAccessibilityService.clickGuidedControl(action,slot,()->
            SystemClock.elapsedRealtime()<validUntil&&permitted.getAsBoolean()&&!SpotifyControlStore.checking(context)))
          return "Speediance-Bedienelement nicht eindeutig · keine Aktion ausgeführt";
        if(action.equals("guided_overview"))return "Öffnen der Übungsliste angefordert";
        if(action.equals("guided_end"))return "Beenden in Speediance bestätigen";
        long until=Math.min(deadline,SystemClock.elapsedRealtime()+1600);
        do{
          SystemClock.sleep(90);
          live();
          GuidedCourseReadback.Value after;
          try{after=GuidedCourseReadback.observe(context,pid);}catch(IOException updating){continue;}
          JSONObject current;
          try{current=new JSONObject(TrainingAccessibilityService.guidedControlState());}
          catch(JSONException updating){continue;}
          if(current.optInt("window_id",-1)!=slot.getInt("window_id")||after.set!=current.optInt("set",-1))continue;
          if(playback&&before.sameSlot(after)&&GuidedWeightUi.sameSet(slot,current)&&after.paused==expectedPause){
            requireGuidedIdentity(profile,reader,pid,bootCount,permitted);
            return expectedPause==1?"Training pausiert · bestätigt":"Training fortgesetzt · bestätigt";
          }
          if(navigation&&after.exerciseId.equals(before.exerciseId)&&after.exerciseIndex==before.exerciseIndex
              &&after.set==nextSet&&slot.getString("exercise").equals(current.optString("exercise"))
              &&current.optInt("set_count")==slot.getInt("set_count")&&current.optBoolean("load_off")){
            requireGuidedIdentity(profile,reader,pid,bootCount,permitted);
            return "Satz "+nextSet+"/"+slot.getInt("set_count")+" · Satzwechsel bestätigt";
          }
        }while(SystemClock.elapsedRealtime()<until);
        return "Speediance-Befehl gesendet · Ergebnis am Gerät prüfen";
      }catch(Exception failure){
        return "Geführter Satz oder Profil nicht eindeutig bestätigt";
      }
    }
  }

  private String guidedExerciseCommand(String action,BooleanSupplier permitted,long started){
    try(LocalAdb lease=LocalAdb.lease()){
      requireSpeedianceBuild();
      int bootCount=boot();
      if(bootCount<0)throw new IOException("Speediance-Prozess nicht eindeutig");
      String pid=LocalNativeWeight.identityPid(LocalAdb.read("id -u && pidof com.speediance.faraday"));
      JSONObject slot=new JSONObject(TrainingAccessibilityService.guidedControlState());
      if(!slot.has("window_id"))return "Bitte den geführten Satz in Speediance öffnen";
      if(!slot.getBoolean("load_off"))return "Bitte zuerst die Last ausschalten";
      FutureTask<GuidedCourseReadback.Value> readback=startGuidedRead(pid);
      try(LocalNativeProfile reader=new LocalNativeProfile(pid)){
        reader.adb.deadline=deadline;
        String profile=guidedIdentity(reader,pid,bootCount,permitted);
        GuidedCourseReadback.Value before=awaitGuidedRead(readback);
        if(before.set!=slot.getInt("set"))throw new IOException("Geführter Satz hat sich geändert");
        return changeGuidedExercise(action,slot,before,profile,reader,pid,bootCount,permitted,started);
      }finally{readback.cancel(true);}
    }catch(Exception failure){
      return "Geführter Satz oder Profil nicht eindeutig bestätigt";
    }
  }

  private String changeGuidedExercise(String action,JSONObject slot,GuidedCourseReadback.Value before,
      String profile,LocalNativeProfile reader,String pid,int bootCount,BooleanSupplier permitted,long started)throws Exception{
    int direction=action.equals("next_exercise")?1:-1;
    int nextIndex=before.exerciseIndex+direction;
    if(nextIndex<0)return "Erste Übung im Training";
    BooleanSupplier allowed=()->SystemClock.elapsedRealtime()<deadline&&permitted.getAsBoolean()
        &&!SpotifyControlStore.checking(context);
    if(!TrainingAccessibilityService.clickGuidedControl("guided_overview",slot,allowed))
      return "Übungsliste nicht eindeutig erreichbar";
    long opened=SystemClock.elapsedRealtime();

    JSONObject target=null;
    String expanded="";
    boolean allowScroll=true;
    long selectUntil=Math.min(deadline,opened+2200);
    do{
      SystemClock.sleep(40);
      if(!allowed.getAsBoolean())return "Übungswechsel abgebrochen";
      String reply=TrainingAccessibilityService.stepGuidedExercise(slot,direction,expanded,allowScroll,null,allowed);
      if(!reply.startsWith("{"))continue;
      JSONObject step=new JSONObject(reply);
      switch(step.optString("status")){
        case "unavailable": return "Keine weitere sichtbare Übung in dieser Richtung";
        case "ambiguous": return "Benachbarte Übung nicht eindeutig erkannt";
        case "expanded": expanded=step.getString("exercise");break;
        case "scrolled": allowScroll=false;break;
        case "ready": target=step;break;
      }
    }while(target==null&&SystemClock.elapsedRealtime()<selectUntil);
    if(target==null)return "Satz 1 der benachbarten Übung nicht eindeutig verfügbar";
    long ready=SystemClock.elapsedRealtime();

    requireSameGuidedSet(before,readGuidedWithProfile(profile,reader,pid,bootCount,permitted),slot);
    long validUntil=Math.min(deadline,SystemClock.elapsedRealtime()+850);
    String reply;
    do{
      reply=TrainingAccessibilityService.stepGuidedExercise(slot,direction,expanded,false,target,
          ()->SystemClock.elapsedRealtime()<validUntil&&allowed.getAsBoolean());
      if(!reply.equals("{}")||!allowed.getAsBoolean())break;
      SystemClock.sleep(40);
    }while(SystemClock.elapsedRealtime()<validUntil);
    if(!reply.startsWith("{")||!new JSONObject(reply).optString("status").equals("selected"))
      return "Benachbarte Übung hat sich geändert · keine Übung ausgewählt";
    long selected=SystemClock.elapsedRealtime();

    long confirmUntil=Math.min(deadline,selected+2400);
    do{
      SystemClock.sleep(40);
      live();
      JSONObject current;
      try{current=new JSONObject(TrainingAccessibilityService.guidedControlState());}
      catch(JSONException updating){continue;}
      if(!guidedExerciseMatches(slot,target,current))continue;
      GuidedCourseReadback.Value after;
      try{after=readGuidedWithProfile(profile,reader,pid,bootCount,permitted);}
      catch(ExecutionException updating){continue;}
      if(after.exerciseIndex==nextIndex&&!before.exerciseId.equals(after.exerciseId)&&after.set==1){
        if(!guidedExerciseMatches(slot,target,new JSONObject(TrainingAccessibilityService.guidedControlState())))break;
        android.util.Log.i("MonsterGuidedExercise","open_ms="+(opened-started)+" find_ms="+(ready-opened)
            +" select_ms="+(selected-ready)+" confirm_ms="+(SystemClock.elapsedRealtime()-selected));
        return current.getString("exercise")+" · Satz 1 · Übungswechsel bestätigt";
      }
    }while(SystemClock.elapsedRealtime()<confirmUntil);
    return "Übungswechsel nicht bestätigt · Anzeige prüfen";
  }

  private GuidedCourseReadback.Value readGuidedWithProfile(String profile,LocalNativeProfile reader,
      String pid,int bootCount,BooleanSupplier permitted)throws Exception{
    FutureTask<GuidedCourseReadback.Value> readback=startGuidedRead(pid);
    try{
      requireGuidedIdentity(profile,reader,pid,bootCount,permitted);
      return awaitGuidedRead(readback);
    }finally{readback.cancel(true);}
  }

  private GuidedCourseReadback.Value awaitGuidedRead(FutureTask<GuidedCourseReadback.Value> readback)throws Exception{
    live();
    return readback.get(Math.max(1,deadline-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);
  }

  private FutureTask<GuidedCourseReadback.Value> startGuidedRead(String pid){
    FutureTask<GuidedCourseReadback.Value> result=new FutureTask<>(()->GuidedCourseReadback.observe(context,pid));
    Thread thread=new Thread(result,"guided-course-readback");
    thread.setDaemon(true);
    thread.start();
    return result;
  }

  private static boolean guidedExerciseMatches(JSONObject source,JSONObject target,JSONObject slot){
    return slot.optBoolean("load_off")&&slot.optInt("window_id",-1)==source.optInt("window_id",-2)
        &&slot.optInt("set")==1&&slot.optInt("set_count",-1)==target.optInt("set_count",-2)
        &&slot.optString("exercise").equals(target.optString("exercise"));
  }

  String adjustWeight(CommandParser.Command command,BooleanSupplier permitted){
    boolean absolute="weight_set".equals(command.action);
    Double amount=absolute?command.kilograms:command.deltaKilograms;
    if(!CommandParser.weightChange(command.action)||amount==null||!Double.isFinite(amount)
        ||amount==0||(absolute&&amount<0)||Math.abs(amount)>110||amount*2!=Math.rint(amount*2))
      return "Eindeutige Gewichtsänderung in kg angeben";
    synchronized(LOCK){
      long started=SystemClock.elapsedRealtime();
      long dispatchUntil=started+110000;
      deadline=dispatchUntil;
      int issued=0;
      Double lastConfirmed=null;
      JSONArray steps=new JSONArray(),stepTimings=new JSONArray();
      JSONObject record=new JSONObject();
      try(LocalAdb lease=LocalAdb.lease(135)){
        record.put("action",command.action).put("at_epoch",System.currentTimeMillis()/1000)
            .put("controller_setpoint_verified",false).put("steps",steps).put("step_timings",stepTimings);
        if(absolute)record.put("target_kg",amount);
        else record.put("delta_kg",amount);
        requireSpeedianceBuild();
        String identity=LocalNativeWeight.identityPid(LocalAdb.read("id -u && pidof com.speediance.faraday"));
        int bootCount=boot();
        if(bootCount<0)throw new IOException("Speediance-Prozess nicht eindeutig");
        focus();
        JSONObject initial=adjustableSnapshot();
        if(initial.has("guided"))return adjustGuidedWeight(initial,amount,absolute,identity,bootCount,record,steps,stepTimings,permitted);
        JSONArray mapped=mappedProfiles();
        try(LocalNativeProfile session=new LocalNativeProfile()){
          session.adb.deadline=deadline;
          LocalNativeProfile.MainWeightReader reader=session.new MainWeightReader();
          if(!reader.mappedBy(mapped))throw new IOException("Speediance-Profil nicht zugeordnet");
          double start=reader.kilograms(), current=start;
          double target=LocalControlRules.kg(absolute?amount:start+amount);
          focus();
          JSONObject view=snapshot();
          int window=view.getInt("window_id");
          LocalControlRules.weightGesture(view,window,current,target);
          record.put("before_kg",start).put("target_kg",target).put("delta_kg",target-start).put("status","running");
          recordWeightAdjustment(record);

          try(LocalAdb drag=start==target?null:openDragSession()){
            while(true){
              deadline=dispatchUntil;
              session.adb.deadline=deadline;
              live();
              if(boot()!=bootCount||!identity.equals(LocalAdb.read("pidof com.speediance.faraday")))
                throw new IOException("Speediance-Prozess geändert");
              if(reader.kilograms()!=current)throw new IOException("Gespeichertes Hauptgewicht geändert");
              view=snapshot();
              LocalControlRules.Plan gesture=LocalControlRules.weightGesture(view,window,current,target);
              lastConfirmed=current;
              if(current==target)break;
              double stepTarget=gesture.target;
              int distance=Math.abs(gesture.x-gesture.end);
              String mode=gesture.extended?"--extended ":distance<=150?"--fast ":"--direct ";
              String input=mode+gesture.x+" "+gesture.y+" "+gesture.end;
              if(gesture.extended)record.put("input","extended_drag").put("drag_pixels",distance);
              live();
              if(!permitted.getAsBoolean()||SpotifyControlStore.checking(context))
                throw new IOException("Gewichtsänderung abgebrochen");

              long sending=SystemClock.elapsedRealtime();
              if(issued==0)record.put("preflight_ms",sending-started);
              long validUntil=Math.min(dispatchUntil,sending+750);
              String request=input+" "+validUntil+"\n";
              drag.deadline=dispatchUntil;
              drag.socket.setSoTimeout(gesture.extended?10000:2500);
              issued++;
              drag.write(request.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
              if(!"own_drag_finished requires_native_readback".equals(drag.asciiLine()))
                throw new IOException("Eingabe nicht eindeutig abgeschlossen");

              // Always allow the already-sent gesture its own readback window.
              long released=SystemClock.elapsedRealtime();
              deadline=released+2400;
              session.adb.deadline=deadline;
              SystemClock.sleep(135);
              while(true){
                live();
                Double stored=null;
                try{stored=reader.kilograms();}
                catch(LocalNativeProfile.WeightChangedDuringRead updating){/* Allow the app to settle before the next read. */}
                view=snapshot();
                LocalControlRules.requireWeightWindow(view,window);
                double shown=view.getDouble("current_kg");
                if((stored!=null&&!LocalControlRules.allowedReadback(stored,current,stepTarget))
                    ||!LocalControlRules.allowedReadback(shown,current,stepTarget))
                  throw new IOException("Unerwarteter Wert nach der Eingabe");
                live();
                if(stored!=null&&stored==stepTarget&&shown==stepTarget)break;
                SystemClock.sleep(35);
              }
              lastConfirmed=current=stepTarget;
              steps.put(current);
              stepTimings.put(new JSONObject().put("target_kg",current).put("gesture_ms",released-sending)
                  .put("readback_ms",SystemClock.elapsedRealtime()-released));
              record.put("gestures",issued).put("last_confirmed_kg",current);
              if(current==target)break;
              recordWeightAdjustment(record);
            }
          }
          if(boot()!=bootCount||!identity.equals(LocalAdb.read("pidof com.speediance.faraday")))throw new IOException("Speediance-Prozess geändert");
          record.put("status","app_verified").put("duration_ms",SystemClock.elapsedRealtime()-started)
              .put("gestures",issued).put("after_kg",target);
          recordWeightAdjustment(record);
          return weightLabel(target)+" kg · "+(issued>0?"":"bereits eingestellt · ")+"App-Wert bestätigt · Last aus";
        }
      }catch(Exception failure){
        String message=failure instanceof IOException||failure instanceof IllegalArgumentException||failure instanceof SecurityException
            ? failure.getMessage():null;
        if(message==null||message.length()>180)message="Profil oder Trainingszustand nicht bestätigt · keine Änderung";
        try{record.put("action",command.action).put("at_epoch",System.currentTimeMillis()/1000)
            .put("duration_ms",SystemClock.elapsedRealtime()-started)
            .put("gestures",issued).put("status",issued>0?"uncertain":"blocked")
            .put("last_confirmed_kg",lastConfirmed).put("error_type",failure.getClass().getSimpleName()).put("diagnostic",message);
          recordWeightAdjustment(record);}catch(Exception ignored){}
        if(issued>0)return "Zielgewicht nicht bestätigt · zuletzt "+weightLabel(lastConfirmed)+" kg bestätigt · Gewicht und Lastzustand am Gerät prüfen";
        return message;
      }
    }
  }

  private String adjustGuidedWeight(JSONObject view,double amount,boolean absolute,String pid,int bootCount,
      JSONObject record,JSONArray steps,JSONArray stepTimings,BooleanSupplier permitted){
    long started=SystemClock.elapsedRealtime();
    int issued=0;
    JSONArray wheelSteps=new JSONArray();
    Double confirmed=null;
    try(LocalNativeProfile profileReader=new LocalNativeProfile()){
      long limit=Math.min(deadline,SystemClock.elapsedRealtime()+45000);
      deadline=limit;
      profileReader.adb.deadline=limit;
      JSONObject slot=view.getJSONObject("guided");
      double start=view.getDouble("current_kg"),current=start;
      double target=LocalControlRules.kg(absolute?amount:start+amount);
      String side=slot.getString("side");
      if(target>GuidedWeightUi.maximumKg(side))throw new IllegalArgumentException("Zielgewicht überschreitet das Maximum für diese Seitenangabe");
      if(target>10&&target!=Math.rint(target))throw new IllegalArgumentException("Ziel liegt außerhalb des sichtbaren kg-Rasters");
      try(LocalAdb drag=start==target?null:openDragSession()){
        String profile=guidedIdentity(profileReader,pid,bootCount,permitted);
        GuidedCourseReadback.Value model=GuidedCourseReadback.observe(context,pid);
        view=guidedView(slot);
        requireGuidedWeight(model,slot,start,view);
        record.put("context","guided_set").put("set",slot.getInt("set")).put("side",side)
            .put("exercise",slot.getString("exercise")).put("exercise_id",model.exerciseId)
            .put("exercise_index",model.exerciseIndex).put("set_count",slot.getInt("set_count"))
            .put("readback_source","riverpod")
            .put("before_kg",current).put("target_kg",target).put("delta_kg",target-start).put("status","running");
        confirmed=current;
        recordWeightAdjustment(record);
        while(current!=target){
          if(issued>0){
            requireGuidedIdentity(profile,profileReader,pid,bootCount,permitted);
            GuidedCourseReadback.Value before=GuidedCourseReadback.observe(context,pid);
            requireSameGuidedSet(model,before,slot);
            view=guidedView(slot);
            requireGuidedWeight(before,slot,current,view);
          }
          LocalControlRules.Plan gesture=GuidedWeightUi.gesture(view,current,target);
          if(!TrainingAccessibilityService.guidedTouchClear(slot.getInt("window_id"),gesture.x,gesture.end,gesture.y))
            throw new IOException("Gewichtswähler ist überdeckt");
          int distance=Math.abs(gesture.end-gesture.x);
          String mode=gesture.extended?"--guided-extended":distance<=150?"--fast":"--direct";
          if(gesture.extended)record.put("input","extended_drag").put("drag_pixels",distance);
          if(!permitted.getAsBoolean()||SpotifyControlStore.checking(context))throw new IOException("Geführte Gewichtsänderung abgebrochen");
          live();
          drag.deadline=limit;
          drag.socket.setSoTimeout(gesture.extended?10000:2500);
          long sent=SystemClock.elapsedRealtime();
          if(issued==0)record.put("preflight_ms",sent-started);
          long validUntil=Math.min(limit,sent+500);
          String request=mode+" "+gesture.x+" "+gesture.y+" "+gesture.end+" "+validUntil+"\n";
          issued++;
          drag.write(request.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
          if(!"own_drag_finished requires_native_readback".equals(drag.asciiLine()))throw new IOException("Eingabe nicht eindeutig abgeschlossen");
          long released=SystemClock.elapsedRealtime();
          wheelSteps.put(gesture.target);
          waitForGuidedReadback(slot,pid,model,current,gesture.target,profile,profileReader,bootCount,permitted);
          current=confirmed=gesture.target;
          steps.put(current);
          stepTimings.put(new JSONObject().put("target_kg",current).put("gesture_ms",released-sent)
              .put("readback_ms",SystemClock.elapsedRealtime()-released));
          record.put("gestures",issued).put("last_confirmed_kg",confirmed);
          if(current!=target)recordWeightAdjustment(record);
        }
      }
      record.put("status","guided_set_verified").put("gestures",issued).put("wheel_steps_kg",wheelSteps)
          .put("after_kg",target).put("last_confirmed_kg",confirmed).put("load_off",true)
          .put("duration_ms",SystemClock.elapsedRealtime()-started);
      recordWeightAdjustment(record);
      return slot.getString("exercise")+" · Satz "+slot.getInt("set")+"/"+slot.getInt("set_count")+
          " · "+weightLabel(target)+(GuidedWeightUi.COMBINED.equals(side)?" kg gesamt":" kg pro Seite")
          +" · App-Wert bestätigt · Last aus";
    }catch(Exception failure){
      String reason=failure instanceof IOException||failure instanceof IllegalArgumentException?failure.getMessage():null;
      if(reason==null||reason.length()>180)reason="Geführter Satz nicht eindeutig lesbar";
      try{
        record.put("context","guided_set").put("status",issued>0?"uncertain":"blocked")
            .put("gestures",issued).put("wheel_steps_kg",wheelSteps)
            .put("last_confirmed_kg",confirmed).put("diagnostic",reason).put("duration_ms",SystemClock.elapsedRealtime()-started);
        recordWeightAdjustment(record);
      }catch(Exception ignored){}
      if(issued>0)return "Geführtes Zielgewicht nicht bestätigt · Last aus lassen und Anzeige prüfen";
      return reason+" · keine Gewichtsänderung";
    }
  }

  private String guidedIdentity(LocalNativeProfile reader,String pid,int bootCount,BooleanSupplier permitted)throws Exception{
    live();
    if(!permitted.getAsBoolean()||SpotifyControlStore.checking(context)||boot()!=bootCount
        ||!pid.equals(LocalAdb.read("pidof com.speediance.faraday")))
      throw new IOException("Profil, Training oder Freigabe hat sich geändert");
    return profiles.current(reader).getString("profile_id");
  }

  private void requireGuidedIdentity(String expected,LocalNativeProfile reader,String pid,int bootCount,
      BooleanSupplier permitted)throws Exception{
    if(!expected.equals(guidedIdentity(reader,pid,bootCount,permitted)))
      throw new IOException("Aktives Speediance-Profil hat sich geändert");
  }

  private JSONObject guidedView(JSONObject slot)throws Exception{
    JSONObject view=adjustableSnapshot();
    if(!GuidedWeightUi.sameSlot(slot,view.optJSONObject("guided"))||!view.optBoolean("load_off"))
      throw new IOException("Übung, Satz, Seitenbezug oder Last aus haben sich geändert");
    return view;
  }

  private static void requireSameGuidedSet(GuidedCourseReadback.Value original,
      GuidedCourseReadback.Value observed,JSONObject slot)throws Exception{
    if(observed.set!=slot.getInt("set")||!original.sameSlot(observed))
      throw new IOException("Riverpod meldet eine andere Übung oder einen anderen Satz");
  }

  private static void requireGuidedWeight(GuidedCourseReadback.Value value,JSONObject slot,
      double kg,JSONObject view)throws Exception{
    if(value.set!=slot.getInt("set")||value.kg.doubleValue()!=kg||view.getDouble("current_kg")!=kg)
      throw new IOException("Riverpod-Satzgewicht und Gewichtswähler nicht eindeutig bestätigt");
  }

  private void waitForGuidedReadback(JSONObject slot,String pid,GuidedCourseReadback.Value model,
      double before,double target,String profile,LocalNativeProfile profileReader,int bootCount,
      BooleanSupplier permitted)throws Exception{
    long until=Math.min(deadline,SystemClock.elapsedRealtime()+2400);
    do{
      live();
      SystemClock.sleep(35);
      JSONObject candidate;
      try{candidate=new JSONObject(TrainingAccessibilityService.adjustableWeightState());}
      catch(JSONException transition){continue;}
      if(candidate.has("error"))continue;
      if(!GuidedWeightUi.sameSlot(slot,candidate.optJSONObject("guided"))||!candidate.optBoolean("load_off"))
        throw new IOException("Übung, Satz, Seitenbezug oder Last aus haben sich geändert");
      double shown=candidate.getDouble("current_kg");
      if(!LocalControlRules.allowedReadback(shown,before,target))
        throw new IOException("Unerwarteter Wert im geführten Gewichtswähler");
      if(shown!=target)continue;
      GuidedCourseReadback.Value observed;
      try{observed=GuidedCourseReadback.observe(context,pid);}
      catch(IOException transition){continue;}
      requireSameGuidedSet(model,observed,slot);
      double stored=observed.kg.doubleValue();
      if(!LocalControlRules.allowedReadback(stored,before,target))
        throw new IOException("Unerwartetes Riverpod-Satzgewicht");
      if(stored==target){
        requireGuidedIdentity(profile,profileReader,pid,bootCount,permitted);
        requireGuidedWeight(observed,slot,target,guidedView(slot));
        return;
      }
    }while(SystemClock.elapsedRealtime()<until);
    throw new IOException("Riverpod hat das geführte Zielgewicht nicht rechtzeitig bestätigt");
  }

  private static String weightLabel(double kg){return kg==Math.rint(kg)?Long.toString((long)kg):Double.toString(kg).replace('.',',');}

  String execute(CommandParser.Command command){
    if(WeightControlSafety.blocked(command.action))return WeightControlSafety.message();
    // A future removal of the incident lock must not restore the retired
    // wheel writer. The replacement transport remains explicitly unavailable.
    if(command.action.equals("weight_set"))return ManufacturerWeightTransaction.production().message;
    if(command.action.equals("weight_adjust"))return "Relative Gewichtssteuerung benötigt die Sprachsteuerung im Overlay";
    synchronized(LOCK){
      if(!command.action.equals("weight_set")&&!command.action.equals("rotate"))return "Lokaler Steuerbefehl nicht erlaubt · keine Änderung";
      lastTick=SystemClock.elapsedRealtime();timings=new JSONObject();deadline=lastTick+20000;preflightPid=null;inputStarted=false;nativeResult=null;stage="lease";JSONObject record=new JSONObject();
      try(LocalAdb lease=LocalAdb.lease()){
        if(command.action.equals("weight_set"))preflightPid=LocalNativeWeight.identityPid(LocalAdb.read("id -u && pidof com.speediance.faraday"));
        else if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("Lokaler Shell-Zugang nicht bestätigt");
        record.put("request_id",UUID.randomUUID().toString()).put("boot_count",boot()).put("action",command.action).put("status","running");
        if(command.kilograms!=null)record.put("target_kg",command.kilograms);ParentStore.write(journal,record.toString());
        mark("lease_identity_journal");String result=command.action.equals("weight_set")?weight(command):rotate();
        if(nativeResult!=null)record.put("native_result",nativeResult);record.put("timings_ms",timings).put("status","completed");ParentStore.write(journal,record.toString());return result;
      }catch(Exception failure){
        String message=inputStarted?"Änderung nicht sicher bestätigt · Anzeige am Gerät prüfen · kein erneutes Senden":failure instanceof IllegalArgumentException||failure instanceof SecurityException||failure instanceof IOException?failure.getMessage():"Lokaler Steuerweg oder Speediance-Profil nicht bestätigt · keine Änderung";
        if(message==null||message.length()>180)message="Lokale Steuerung nicht bestätigt · keine Änderung";
        android.util.Log.w("MonsterLocalControl",stage+":"+failure.getClass().getSimpleName());
        try{record.put("timings_ms",timings);if(nativeResult!=null)record.put("native_result",nativeResult);record.put("status",inputStarted?"uncertain":"blocked").put("stage",stage).put("error_type",failure.getClass().getSimpleName());ParentStore.write(journal,record.toString());}catch(Exception ignored){}
        return message;
      }
    }
  }
}
