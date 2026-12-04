package de.monstercompanion.app;

import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Synchronous worker-only local controls. Exactly weight_set/rotate; no inbox,
 * load actions, training start, physical retry or fallback to a computer.
 */
class LocalDeviceControl {
  static final Object LOCK=new Object();
  final Context context;final File journal,rotation;final LocalControlProfiles profiles;
  long deadline;boolean inputStarted;String stage="idle";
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
  JSONObject profile()throws Exception{return profiles.current();}
  String runner(String parameters)throws Exception{
    String path=context.getApplicationInfo().sourceDir;
    if(!path.matches("/data/app/[A-Za-z0-9_~./+=-]+/base\\.apk"))throw new SecurityException("Eigene APK nicht eindeutig");
    if(!parameters.equals("--check")&&!parameters.matches("[0-9]{1,4} [0-9]{1,4} [0-9]{1,4}"))throw new SecurityException("Eingabe nicht erlaubt");
    return LocalAdb.shell("env CLASSPATH="+path+" app_process /system/bin de.monstercompanion.shell.ShellWeightDrag "+parameters);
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
    String agent=nativeAgent(),pid=nativePid();mark("agent_and_pid");live();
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
    stage="readback_weight";live();JSONObject after=snapshot();LocalControlRules.plan(after,target,target);mark("independent_weight_readback");
    stage="readback_process";if(!pid.equals(nativePid()))throw new IOException("Speediance-Prozess während der Bedienung gewechselt");mark("process_readback");
    return "Gewicht auf "+target+" kg zurückgelesen · Last bleibt aus";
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
  String execute(CommandParser.Command command){
    synchronized(LOCK){
      if(!command.action.equals("weight_set")&&!command.action.equals("rotate"))return "Lokaler Steuerbefehl nicht erlaubt · keine Änderung";
      lastTick=SystemClock.elapsedRealtime();timings=new JSONObject();deadline=lastTick+20000;inputStarted=false;nativeResult=null;stage="lease";JSONObject record=new JSONObject();
      try(LocalAdb lease=LocalAdb.lease()){
        if(!LocalAdb.read("id").startsWith("uid=2000(shell)"))throw new SecurityException("Lokaler Shell-Zugang nicht bestätigt");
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
