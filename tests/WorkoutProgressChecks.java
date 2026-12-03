package de.monstercompanion.app;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import java.io.File;
import java.security.KeyStore;
import java.util.UUID;
import org.json.*;

/** Fake request outbox and fake bridge status; never publishes to the real bridge. */
final class WorkoutProgressChecks {
  static int checks;
  static void ok(boolean value,String label){if(!value)throw new AssertionError(label);checks++;}
  static JSONObject status(JSONObject profile,JSONObject request,String stage)throws Exception {
    JSONArray rows=new JSONArray();if(request!=null)rows.put(new JSONObject().put("request_id",request.getString("request_id")).put("profile_id",profile.getString("profile_id")).put("status",stage));
    return new JSONObject().put("updated_at_epoch",System.currentTimeMillis()/1000).put("chatgpt",new JSONObject().put("using_chatgpt_plan",true)).put("requests",rows);
  }
  static void publish(Context context,JSONObject state)throws Exception {ParentStore.write(new File(context.getExternalFilesDir(null),"planning-status.json"),state.toString());}
  static void delete(File file){if(file.isDirectory()){File[] rows=file.listFiles();if(rows!=null)for(File row:rows)delete(row);}file.delete();}
  static int run(Instrumentation instrumentation,Context context,String namespace)throws Exception {
    checks=0;ParentStore parent=new ParentStore(context,namespace+"-owner");WorkoutRequestStore store=new WorkoutRequestStore(context,namespace);
    JSONObject profile=new JSONObject().put("profile_id",UUID.randomUUID().toString()).put("display_name","Synthetic adult").put("role","adult");
    JSONObject options=new JSONObject().put("duration_minutes",60).put("warm_up",true).put("cool_down",true).put("kind","pull").put("low_setup",true).put("rest_seconds",30).put("notes","");
    WorkoutRequestActivity activity=null;
    android.content.SharedPreferences preferences=context.getSharedPreferences(WorkoutRequestActivity.class.getSimpleName(),0);
    String previousProfile=preferences.getString("profile_id",null);
    try{
      byte[] secret=new byte[32];java.util.Arrays.fill(secret,(byte)3);
      ParentStore.write(new File(context.getExternalFilesDir(null),"parent-setup.json"),new JSONObject().put("schema_version",1).put("device_id",UUID.randomUUID().toString()).put("secret",ParentStore.b64(secret)).put("enrollment_hash",ParentStore.hash("synthetic-code")).toString());
      parent.importInputs();parent.setPinRequired(false);
      publish(context,status(profile,null,""));
      JSONObject request=store.enqueue(profile,options,parent);
      ok(store.pending(profile.getString("profile_id"),new JSONArray())!=null,"unacknowledged request locks form");
      try{store.enqueue(profile,options,parent);throw new AssertionError("duplicate accepted");}catch(IllegalStateException expected){checks++;}
      ok(store.requests().length()==1,"double tap creates exactly one outbox entry");
      WorkoutRequestStore reopened=new WorkoutRequestStore(context,namespace);
      ok(reopened.pending(profile.getString("profile_id"),new JSONArray())!=null,"request survives dialog recreation");
      JSONObject generating=status(profile,request,"generating");
      ok(reopened.pending(profile.getString("profile_id"),generating.getJSONArray("requests")).getString("status").equals("generating"),"known stage follows matching request");
      JSONObject other=new JSONObject(profile.toString()).put("profile_id",UUID.randomUUID().toString());
      ok(reopened.pending(other.getString("profile_id"),generating.getJSONArray("requests"))==null,"other profiles remain independent");
      JSONObject wrongProfile=status(other,request,"draft_ready");
      ok(reopened.pending(profile.getString("profile_id"),wrongProfile.getJSONArray("requests"))!=null,"cross profile completion cannot unlock request");
      publish(context,generating);
      activity=(WorkoutRequestActivity)instrumentation.startActivitySync(new Intent(instrumentation.getTargetContext(),WorkoutRequestActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      final WorkoutRequestActivity a=activity;final Throwable[] failure={null};
      instrumentation.runOnMainSync(()->{try{
        a.store=store;a.parent=parent;a.ownerGate=new OwnerGate(a,parent);
        a.view=new JSONObject().put("owner_profile_id",profile.getString("profile_id")).put("expires_at_epoch",System.currentTimeMillis()/1000+3600).put("profiles",new JSONArray().put(profile));
        ParentStore.write(new File(context.getExternalFilesDir(null),"active-profile.json"),new JSONObject().put("status","bound").put("profile_id",profile.getString("profile_id")).put("role","adult").put("observed_at_epoch",System.currentTimeMillis()/1000).put("expires_at_epoch",System.currentTimeMillis()/1000+18).toString());
        a.activeStore=new ActiveProfileStore(context);a.render();
        ok(!a.submit.isEnabled()&&a.submit.getAlpha()<1f&&a.progress.getVisibility()==View.VISIBLE&&a.progress.isIndeterminate(),"reopened real form dims and disables button and displays animated progress");
        a.save();a.submit.performClick();ok(store.requests().length()==1,"repeated real button activation cannot enqueue again");
        publish(context,status(profile,null,""));a.refreshPlanning();
        ok(!a.submit.isEnabled(),"missing bridge acknowledgement cannot unlock request");
        new File(context.getExternalFilesDir(null),"planning-status.json").delete();a.refreshPlanning();
        ok(!a.submit.isEnabled()&&a.status.getText().toString().contains("Verbindung unterbrochen"),"disconnection preserves lock and explains wait");
        publish(context,status(profile,request,"draft_ready"));a.refreshPlanning();
        ok(a.submit.isEnabled()&&a.submit.getAlpha()==1f&&a.progress.getVisibility()==View.GONE,"completed request hides progress and permits new draft");
        ok(a.status.getText().toString().contains("im Kalender planen"),"completion is explicit");
        ok(new WorkoutRequestStore(context,namespace).pending(profile.getString("profile_id"),new JSONArray())==null,"completed request stays completed across reopen and absent status");
        JSONObject second=store.enqueue(profile,options,parent);publish(context,status(profile,second,"error"));a.refreshPlanning();
        ok(a.submit.isEnabled()&&store.pending(profile.getString("profile_id"),store.planningRequests())==null,"error releases pending request");
        ok(a.previews.getChildCount()==0&&a.status.getText().toString().startsWith("Erstellung nicht abgeschlossen"),"failed latest request appears once in fixed footer without duplicate inline error");
        JSONObject third=store.enqueue(profile,options,parent);publish(context,status(profile,third,"blocked"));a.refreshPlanning();
        ok(a.submit.isEnabled(),"blocked request permits corrected draft");
        JSONObject fourth=store.enqueue(profile,options,parent);publish(context,status(profile,fourth,"awaiting_owner_authorization"));a.refreshPlanning();
        ok(a.submit.isEnabled(),"expired authorization allows new explicit request");
        store.enqueue(profile,options);ok(store.pending(profile.getString("profile_id"),new JSONArray())==null,"unsigned offline wish has no false generation progress");
      }catch(Throwable error){failure[0]=error;}});
      if(failure[0]!=null)throw new AssertionError("Workout progress UI: "+failure[0].getClass().getSimpleName()+": "+failure[0].getMessage(),failure[0]);
      return checks;
    }finally{
      if(activity!=null){final WorkoutRequestActivity a=activity;instrumentation.runOnMainSync(()->a.finish());}
      if(previousProfile==null)preferences.edit().remove("profile_id").commit();else preferences.edit().putString("profile_id",previousProfile).commit();
      delete(store.root);delete(parent.root);new File(context.getExternalFilesDir(null),"planning-status.json").delete();
      KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);keys.deleteEntry(parent.alias);
    }
  }
}
