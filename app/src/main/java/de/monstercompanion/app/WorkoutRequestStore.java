package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.util.UUID;
import org.json.*;

/** Durable adult wishes. Does not create, approve or execute plans and has no network calls. */
final class WorkoutRequestStore {
  final Context context;
  final File root;
  WorkoutRequestStore(Context context){this(context,DevicePlanning.enabled(context)?"workout-device-requests":"workout-requests");}
  WorkoutRequestStore(Context context,String namespace){this.context=context;root=new File(context.getFilesDir(),namespace);root.mkdirs();}
  static JSONObject clean(JSONObject options)throws Exception {
    String[] fields={"duration_minutes","warm_up","cool_down","kind","low_setup","rest_seconds","notes"};
    if(options.length()!=fields.length+(options.has("muscle_ids")?1:0))throw new IllegalArgumentException("Ungültige Trainingsangaben.");
    for(String field:fields)if(!options.has(field))throw new IllegalArgumentException("Trainingsangaben unvollständig.");
    for(String field:new String[]{"warm_up","cool_down","low_setup"})if(!(options.get(field) instanceof Boolean))throw new IllegalArgumentException("Auswahl unvollständig.");
    if(!(options.get("duration_minutes") instanceof Integer)||!(options.get("rest_seconds") instanceof Integer)||!(options.get("notes") instanceof String))throw new IllegalArgumentException("Ungültige Trainingsangaben.");
    WorkoutOptions.validate(options.getInt("duration_minutes"),options.getString("kind"),options.getInt("rest_seconds"),options.getString("notes"));
    if(options.has("muscle_ids")){JSONArray ids=options.getJSONArray("muscle_ids");java.util.HashSet<Integer> seen=new java.util.HashSet<>();if(ids.length()>64)throw new IllegalArgumentException("Zu viele Muskelgruppen.");for(int i=0;i<ids.length();i++){if(!(ids.get(i) instanceof Integer)||ids.getInt(i)<=0||!seen.add(ids.getInt(i)))throw new IllegalArgumentException("Ungültige Muskelgruppe.");}}
    JSONObject result=new JSONObject(options.toString());result.put("notes",result.getString("notes").trim());return result;
  }
  JSONArray requests()throws Exception {File file=new File(root,"outbox.json");return file.exists()?new JSONArray(ParentStore.read(file)):new JSONArray();}
  JSONObject planningState()throws Exception {return new JSONObject(ParentStore.read(DevicePlanning.file(context,"planning-status.json")));}
  JSONArray planningRequests(){try{JSONArray rows=planningState().optJSONArray("requests");return rows==null?new JSONArray():rows;}catch(Exception missing){return new JSONArray();}}
  JSONObject pending(String profileId,JSONArray remote)throws Exception {
    File file=new File(root,"completed.json");JSONObject completed=file.exists()?new JSONObject(ParentStore.read(file)):new JSONObject();
    boolean changed=false;JSONObject pending=null;JSONArray queue=requests();
    for(int i=0;i<queue.length();i++){
      JSONObject request=queue.getJSONObject(i);if(!profileId.equals(request.optString("profile_id"))||!request.has("authorization"))continue;
      String id=request.getString("request_id");if(completed.has(id))continue;
      String stage="awaiting_delivery";String message="";
      for(int j=0;j<remote.length();j++){
        JSONObject row=remote.getJSONObject(j);if(id.equals(row.optString("request_id"))&&profileId.equals(row.optString("profile_id"))){stage=row.optString("status");message=row.optString("message");break;}
      }
      if(DevicePlanning.enabled(context)&&stage.equals("awaiting_delivery")&&!DevicePlanning.dispatched(id))stage="blocked";
      if(PlanningProgress.finished(stage)){completed.put(id,stage);changed=true;continue;}
      pending=new JSONObject(request.toString()).put("status",stage).put("message",message);
    }
    if(changed)ParentStore.write(file,completed.toString());
    return pending;
  }
  JSONObject enqueue(JSONObject profile,JSONObject options)throws Exception {return enqueue(profile,options,null);}
  JSONObject enqueue(JSONObject profile,JSONObject options,ParentStore owner)throws Exception {
    if(!profile.getString("role").equals("adult"))throw new SecurityException("Neue Trainingswünsche hier nur für Erwachsenenprofile.");
    String id=profile.getString("profile_id");UUID.fromString(id);
    if(pending(id,planningRequests())!=null)throw new IllegalStateException("Für dieses Profil wird bereits ein Entwurf erstellt.");
    JSONArray queue=requests();if(queue.length()>=500)throw new IllegalStateException("Bitte offene Wünsche zunächst mit dem Rechner abgleichen.");
    JSONObject request=new JSONObject().put("schema_version",1).put("request_id",UUID.randomUUID().toString()).put("profile_id",id)
        .put("created_at_epoch",System.currentTimeMillis()/1000).put("options",clean(options));
    if(owner!=null)request.put("authorization",owner.signGeneration(request));
    queue.put(request);ParentStore.write(new File(root,"outbox.json"),queue.toString());
    if(owner!=null&&DevicePlanning.enabled(context))DevicePlanning.submit(context,"draft",request);
    return request;
  }
  boolean export(){
    if(DevicePlanning.enabled(context))return true;
    try {File external=context.getExternalFilesDir(null);if(external==null)return false;
      ParentStore.writeIfChanged(new File(external,"workout-requests.json"),requests().toString());return true;
    }catch(Exception failure){return false;}
  }
  JSONObject defaults(String id)throws Exception {
    File file=new File(root,"defaults.json");JSONObject profiles=file.exists()?new JSONObject(ParentStore.read(file)):new JSONObject();
    return profiles.optJSONObject(id);
  }
  void remember(String id,JSONObject options)throws Exception {
    File file=new File(root,"defaults.json");JSONObject profiles=file.exists()?new JSONObject(ParentStore.read(file)):new JSONObject();
    JSONObject clean=clean(options);clean.put("notes","");profiles.put(id,clean);ParentStore.write(file,profiles.toString());
  }
}
