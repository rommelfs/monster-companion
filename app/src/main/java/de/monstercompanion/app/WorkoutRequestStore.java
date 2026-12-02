package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.util.UUID;
import org.json.*;

/** Durable adult wishes. Does not create, approve or execute plans and has no network calls. */
final class WorkoutRequestStore {
  final Context context;
  final File root;
  WorkoutRequestStore(Context context){this(context,"workout-requests");}
  WorkoutRequestStore(Context context,String namespace){this.context=context;root=new File(context.getFilesDir(),namespace);root.mkdirs();}
  static JSONObject clean(JSONObject options)throws Exception {
    String[] fields={"duration_minutes","warm_up","cool_down","kind","low_setup","rest_seconds","notes"};
    if(options.length()!=fields.length)throw new IllegalArgumentException("Ungültige Trainingsangaben.");
    for(String field:fields)if(!options.has(field))throw new IllegalArgumentException("Trainingsangaben unvollständig.");
    for(String field:new String[]{"warm_up","cool_down","low_setup"})if(!(options.get(field) instanceof Boolean))throw new IllegalArgumentException("Auswahl unvollständig.");
    if(!(options.get("duration_minutes") instanceof Integer)||!(options.get("rest_seconds") instanceof Integer)||!(options.get("notes") instanceof String))throw new IllegalArgumentException("Ungültige Trainingsangaben.");
    WorkoutOptions.validate(options.getInt("duration_minutes"),options.getString("kind"),options.getInt("rest_seconds"),options.getString("notes"));
    JSONObject result=new JSONObject(options.toString());result.put("notes",result.getString("notes").trim());return result;
  }
  JSONArray requests()throws Exception {File file=new File(root,"outbox.json");return file.exists()?new JSONArray(ParentStore.read(file)):new JSONArray();}
  JSONObject enqueue(JSONObject profile,JSONObject options)throws Exception {return enqueue(profile,options,null);}
  JSONObject enqueue(JSONObject profile,JSONObject options,ParentStore owner)throws Exception {
    if(!profile.getString("role").equals("adult"))throw new SecurityException("Neue Trainingswünsche hier nur für Erwachsenenprofile.");
    String id=profile.getString("profile_id");UUID.fromString(id);
    JSONArray queue=requests();if(queue.length()>=500)throw new IllegalStateException("Bitte offene Wünsche zunächst mit dem Rechner abgleichen.");
    JSONObject request=new JSONObject().put("schema_version",1).put("request_id",UUID.randomUUID().toString()).put("profile_id",id)
        .put("created_at_epoch",System.currentTimeMillis()/1000).put("options",clean(options));
    if(owner!=null)request.put("authorization",owner.signGeneration(request));
    queue.put(request);ParentStore.write(new File(root,"outbox.json"),queue.toString());return request;
  }
  boolean export(){
    try {File external=context.getExternalFilesDir(null);if(external==null)return false;
      ParentStore.write(new File(external,"workout-requests.json"),requests().toString());return true;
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
