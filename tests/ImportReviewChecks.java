package de.monstercompanion.app;

import android.app.*;
import android.content.*;
import android.view.View;
import java.io.File;
import java.security.KeyStore;
import java.util.UUID;
import org.json.*;

/** Fake app-private outbox; real bridge and manufacturer accounts are never written. */
final class ImportReviewChecks {
  static int checks;
  static void ok(boolean v,String label){if(!v)throw new AssertionError(label);checks++;}
  static void delete(File f){if(f.isDirectory()){File[] rows=f.listFiles();if(rows!=null)for(File r:rows)delete(r);}f.delete();}
  static AlertDialog open(WorkoutRequestActivity a,JSONObject model,ImportReview editor)throws Exception {AlertDialog d=NativeFlow.builder(a).setView(ImportPreview.content(a,model,editor)).setPositiveButton("Prüfung schließen",null).create();d.show();NativeFlow.decorate(d);editor.attach(d);return d;}
  static int run(Instrumentation test,Context context,String namespace)throws Exception {
    checks=0;ParentStore parent=new ParentStore(context,namespace+"-owner");ImportRequestStore store=new ImportRequestStore(context,namespace);WorkoutRequestActivity activity=null;
    JSONObject source=new JSONObject().put("profile_id",UUID.randomUUID().toString()).put("plan_id",UUID.randomUUID().toString()).put("version",1).put("role","adult").put("eligible",true)
        .put("content_hash",new String(new char[64]).replace('\0','a')).put("constraints_hash",new String(new char[64]).replace('\0','b')).put("configuration_hash",new String(new char[64]).replace('\0','c'));
    ParentStore.write(new File(context.getExternalFilesDir(null),"active-profile.json"),new JSONObject().put("status","bound").put("profile_id",source.getString("profile_id")).put("role","adult").put("observed_at_epoch",System.currentTimeMillis()/1000).put("expires_at_epoch",System.currentTimeMillis()/1000+18).toString());
    String draftKey=source.getString("profile_id")+source.getString("plan_id")+1+source.getString("content_hash")+source.getString("constraints_hash")+source.getString("configuration_hash");
    SharedPreferences prefs=context.getSharedPreferences(WorkoutRequestActivity.class.getSimpleName(),0);String oldProfile=prefs.getString("profile_id",null);
    try {
      byte[] secret=new byte[32];java.util.Arrays.fill(secret,(byte)4);ParentStore.write(new File(context.getExternalFilesDir(null),"parent-setup.json"),new JSONObject().put("schema_version",1).put("device_id",UUID.randomUUID().toString()).put("secret",ParentStore.b64(secret)).put("enrollment_hash",ParentStore.hash("synthetic-code")).toString());parent.importInputs();parent.setPinRequired(false);
      JSONArray exercises=new JSONArray();for(int i=1;i<=3;i++)exercises.put(new JSONObject().put("movement_id",900000000000100L+i).put("title","Synthetic exercise "+i).put("sets",2).put("repetitions",6).put("rest_seconds",30).put("phase","main"));
      JSONObject plan=new JSONObject().put("version",1).put("content",new JSONObject().put("name","Synthetic review").put("duration_minutes",45).put("exercises",exercises));
      JSONObject model=ImportPreview.fromPlan(plan,"Synthetic adult",false,false,System.currentTimeMillis()/1000+3600).put("import_review",source);
      model.getJSONArray("exercises").getJSONObject(0).put("load",new JSONObject().put("status","history_reference").put("weight_kg",8).put("source_date","2026-01-01").put("side_count",1));
      model.getJSONArray("exercises").getJSONObject(1).put("load",new JSONObject().put("status","confirmation_required").put("weight_kg",JSONObject.NULL).put("side_count",2));
      model.getJSONArray("exercises").getJSONObject(2).put("load",new JSONObject().put("status","not_required"));
      activity=(WorkoutRequestActivity)test.startActivitySync(new Intent(test.getTargetContext(),WorkoutRequestActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));final WorkoutRequestActivity a=activity;final Throwable[] failure={null};
      test.runOnMainSync(()->{try {
        ImportReview editor=new ImportReview(a,model,store,parent);AlertDialog dialog=open(a,model,editor);
        ok(editor.weights.size()==2&&!editor.weights.containsKey("3"),"bodyweight row has no cable-weight input");
        ok(editor.weights.get("1").getText().toString().startsWith("8"),"history reference prefilled without approving");
        ok(editor.weights.get("2").getText().length()==0&&!editor.checks.get("1").isChecked(),"unknown kg empty and historical confirmation explicit");
        ok(!editor.submit.isEnabled(),"import disabled before weight and full-plan review");
        editor.weights.get("1").setText("8,5");editor.checks.get("1").setChecked(true);editor.weights.get("2").setText("6,25");editor.checks.get("2").setChecked(true);editor.reviewed.setChecked(true);
        ok(!editor.submit.isEnabled(),"unsupported kilogram step cannot be submitted");
        editor.weights.get("2").setText("6,5");ok(!editor.checks.get("2").isChecked(),"editing a weight clears its confirmation");editor.checks.get("2").setChecked(true);
        ok(editor.submit.isEnabled(),"all weights and full-plan review enable explicit import");editor.send();
        ok(store.requests().length()==1&&!editor.submit.isEnabled()&&editor.progress.getVisibility()==View.VISIBLE,"one signed durable request and visible progress");
        editor.send();ok(store.requests().length()==1,"repeated activation cannot duplicate import");
        JSONObject claim=parent.verify(store.requests().getJSONObject(0));ok(claim.getString("purpose").equals("adult_plan_import"),"import authorization has separate purpose from ChatGPT and child approval");
        JSONObject req=claim.getJSONObject("request");ok(req.getJSONObject("weights").getString("1").equals("8.5")&&req.getJSONObject("weights").getString("2").equals("6.5")&&req.getBoolean("reviewed"),"signed request binds exact explicit kg values and plan review");
        dialog.getButton(-1).performClick();ok(!dialog.isShowing()&&editor.closed,"fixed close button dismisses and stops polling while queued");
        ImportReview reopened=new ImportReview(a,model,new ImportRequestStore(context,namespace),parent);AlertDialog second=open(a,model,reopened);reopened.refresh();
        ok(!reopened.submit.isEnabled()&&reopened.weights.get("2").getText().toString().equals("6,5"),"reopen retains inputs and pending lock");
        JSONObject row=new JSONObject().put("request_id",req.getString("request_id")).put("profile_id",source.getString("profile_id")).put("plan_id",source.getString("plan_id")).put("source_version",1).put("confirmed_version",2).put("status","completed");
        ParentStore.write(new File(context.getExternalFilesDir(null),"import-status.json"),new JSONObject().put("requests",new JSONArray().put(row)).toString());reopened.refresh();
        ok(!reopened.submit.getText().toString().equals("Im Kalender gespeichert"),"completion without verified reservation cannot claim calendar success");
        row.put("result",new JSONObject().put("reservation_verified",true).put("date",req.getString("date")).put("native_duration_minutes",48).put("confirmed_version",2));
        ParentStore.write(new File(context.getExternalFilesDir(null),"import-status.json"),new JSONObject().put("requests",new JSONArray().put(row)).toString());reopened.refresh();
        ok(reopened.submit.getText().toString().equals("Im Kalender gespeichert")&&!reopened.submit.isEnabled()&&reopened.status.getText().toString().contains("48 Min"),"verified success displays actual native duration and prevents repeat import");
        second.getButton(-1).performClick();
      }catch(Throwable error){failure[0]=error;}});
      if(failure[0]!=null)throw new AssertionError("Import review UI: "+failure[0].getMessage(),failure[0]);return checks;
    }finally {
      if(activity!=null){final WorkoutRequestActivity a=activity;test.runOnMainSync(()->a.finish());}
      context.getSharedPreferences("import-inputs",0).edit().remove(draftKey).commit();if(oldProfile==null)prefs.edit().remove("profile_id").commit();else prefs.edit().putString("profile_id",oldProfile).commit();
      delete(store.root);delete(parent.root);new File(context.getExternalFilesDir(null),"import-status.json").delete();KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);keys.deleteEntry(parent.alias);
    }
  }
}
