package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.util.UUID;
import org.json.*;

/** Paired short-lived control channel. No load or training-start action exists. */
final class DeviceControlStore {
  interface Auth {
    String deviceId()throws Exception;
    JSONObject verify(JSONObject value)throws Exception;
    JSONObject sign(String purpose,JSONObject data,int seconds)throws Exception;
  }
  static Auth paired(Context c)throws Exception{
    final ParentStore parent=new ParentStore(c);
    return new Auth(){public String deviceId()throws Exception{return parent.state().getString("device_id");}public JSONObject verify(JSONObject value)throws Exception{return parent.verify(value);}public JSONObject sign(String purpose,JSONObject data,int seconds)throws Exception{return parent.signControl(purpose,data,seconds);}};
  }
  final Context context;final Auth auth;final File root;
  final String session=UUID.randomUUID().toString();volatile String pending="";String lastProbe="";long until;
  CommandParser.Command command;String heard="";
  DeviceControlStore(Context c)throws Exception{this(c,paired(c));}
  DeviceControlStore(Context c,Auth pairedAuth)throws Exception{context=c;auth=pairedAuth;root=c.getExternalFilesDir(null);if(root==null)throw new IllegalStateException("Steuerordner fehlt");}
  int boot(){return android.provider.Settings.Global.getInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);}
  JSONObject read(String name,String purpose)throws Exception{
    JSONObject value=auth.verify(new JSONObject(ParentStore.read(new File(root,name))));long now=System.currentTimeMillis()/1000;
    if(!purpose.equals(value.getString("purpose"))||!auth.deviceId().equals(value.getString("device_id"))||value.getLong("issued_at_epoch")>now+2||value.getLong("expires_at_epoch")<=now||value.getLong("expires_at_epoch")>now+20)throw new SecurityException("Steuerrückmeldung veraltet");
    return value.getJSONObject("data");
  }
  String begin(CommandParser.Command next,String text)throws Exception{
    if(!pending.isEmpty())return "Vorheriger Steuerbefehl wird noch verarbeitet";
    if(!next.action.equals("weight_set")&&!next.action.equals("rotate"))throw new SecurityException("Steuerbefehl nicht erlaubt");
    JSONObject heartbeat;
    try{heartbeat=read("device-control-heartbeat.json","device_control_heartbeat");}catch(Exception missing){return "Rechner-Steuerung nicht verbunden · keine Änderung";}
    if(!heartbeat.optBoolean("ready")||heartbeat.optInt("boot_count",-2)!=boot())return "Rechner-Steuerung nicht bereit · keine Änderung";
    JSONObject req=new JSONObject().put("request_id",UUID.randomUUID().toString()).put("session_id",session).put("boot_count",boot()).put("action",next.action).put("profile_id","");
    if(next.action.equals("weight_set")){
      JSONObject profile=new ActiveProfileStore(context).current();if(profile==null)return "Speediance-Profil nicht bestätigt · kein Gewicht gesetzt";
      JSONObject weight=new JSONObject(TrainingAccessibilityService.weightState());
      if(weight.has("error"))return weight.getString("error");
      JSONObject after=new ActiveProfileStore(context).current();if(after==null||!profile.getString("profile_id").equals(after.getString("profile_id")))return "Speediance-Benutzer hat gewechselt · keine Änderung";
      if(next.kilograms==null||!Double.isFinite(next.kilograms)||next.kilograms<=0||next.kilograms>110||next.kilograms*2!=Math.rint(next.kilograms*2))return "Zielgewicht nicht eindeutig";
      req.put("profile_id",profile.getString("profile_id")).put("expected_kg",weight.getDouble("current_kg")).put("target_kg",next.kilograms);
    }
    until=android.os.SystemClock.elapsedRealtime()+17000;command=next;heard=text;
    try{ParentStore.write(new File(root,"device-control-request.json"),auth.sign("device_control_request",req,15).toString());pending=req.getString("request_id");}
    catch(Exception failure){pending="";throw failure;}
    return next.action.equals("rotate")?"Bildschirmdrehung wird am Gerät geprüft …":"Gewicht auf "+next.kilograms+" kg · Last und Ziel werden geprüft …";
  }
  JSONObject probe()throws Exception{
    if(pending.isEmpty())return null;
    File file=new File(root,"device-control-probe.json");if(!file.exists())return null;
    JSONObject probe=read("device-control-probe.json","device_control_probe");
    if(!pending.equals(probe.optString("request_id"))||!session.equals(probe.optString("session_id"))||probe.optString("challenge_id").equals(lastProbe))return null;
    if(!command.action.equals("weight_set"))return null;
    lastProbe=probe.getString("challenge_id");return probe;
  }
  void reply(JSONObject probe)throws Exception{
    if(!pending.equals(probe.optString("request_id")))return;
    JSONObject data=new JSONObject().put("request_id",pending).put("session_id",session).put("challenge_id",probe.getString("challenge_id")).put("boot_count",boot());
    JSONObject profile=new ActiveProfileStore(context).current();data.put("profile_id",profile==null?"":profile.optString("profile_id"));
    JSONObject weight;
    try{weight=new JSONObject(TrainingAccessibilityService.weightState());}catch(Exception unavailable){weight=new JSONObject().put("error","Trainingsansicht nicht lesbar");}
    data.put("weight",weight);ParentStore.write(new File(root,"device-control-snapshot.json"),auth.sign("device_control_snapshot",data,2).toString());
  }
  String result(){
    if(pending.isEmpty())return null;
    try{
      JSONObject row=read("device-control-status.json","device_control_status");
      if(pending.equals(row.optString("request_id"))&&session.equals(row.optString("session_id"))&&("completed".equals(row.optString("status"))||"blocked".equals(row.optString("status")))){pending="";return row.getString("message");}
    }catch(Exception ignored){}
    if(android.os.SystemClock.elapsedRealtime()>until){pending="";return "Keine bestätigte Rückmeldung · Gewicht am Gerät prüfen · kein erneutes Senden";}
    return null;
  }
}
