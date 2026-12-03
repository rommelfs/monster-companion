package de.monstercompanion.app;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.File;
import java.security.KeyStore;
import org.json.*;

/** Synthetic, isolated app-private fixtures. Never accesses real family approval state. */
public class ParentModeInstrumentation extends Instrumentation {
  int checks;
  interface Checked {void run() throws Exception;}
  void ok(boolean value,String label){if(!value)throw new AssertionError(label);checks++;}
  void denied(Checked action,String label)throws Exception {try{action.run();}catch(SecurityException expected){checks++;return;}throw new AssertionError(label);}
  JSONObject envelope(ParentStore s,JSONObject payload)throws Exception {String raw=payload.toString();return new JSONObject().put("payload",raw).put("mac",s.mac(raw));}
  JSONObject review(String device,long expiry)throws Exception {
    JSONObject exercise=new JSONObject().put("movement_id",900000000000123L).put("sets",2).put("repetitions",6).put("rest_seconds",30);
    JSONObject content=new JSONObject().put("name","Synthetic adventure").put("kind","pull").put("duration_minutes",20).put("exercises",new JSONArray().put(exercise));
    JSONObject plan=new JSONObject().put("plan_id","test-plan").put("version",1).put("content",content).put("content_hash","content-v1").put("constraints_hash","constraints-v1")
        .put("titles",new JSONObject().put("900000000000123","Synthetic row")).put("conflicts",new JSONArray());
    JSONObject child=new JSONObject().put("profile_id","test-child").put("display_name","Synthetic child").put("role","child").put("context_ready",true)
        .put("constraints_hash","constraints-v1").put("plans",new JSONArray().put(plan)).put("excluded_muscles",new JSONArray()).put("blocked_movements",new JSONArray()).put("complaint_text","");
    return new JSONObject().put("schema_version",1).put("device_id",device).put("bundle_id","bundle-v1")
        .put("exported_at_epoch",System.currentTimeMillis()/1000-5).put("expires_at_epoch",expiry).put("profiles",new JSONArray().put(child));
  }
  @Override public void onCreate(Bundle args){super.onCreate(args);start();}
  @Override public void onStart(){
    Bundle result=new Bundle();String namespace="parent-test-"+java.util.UUID.randomUUID();File external=new File(getTargetContext().getFilesDir(),namespace+"-input");external.mkdirs();
    Context context=new ContextWrapper(getTargetContext()){@Override public File getExternalFilesDir(String type){return external;}};
    try {
      checks+=MuscleGraphicsChecks.run();
      checks+=WorkoutProgressChecks.run(this,context,namespace+"-progress");
      checks+=ImportReviewChecks.run(this,context,namespace+"-imports");
      ParentStore store=new ParentStore(context,namespace);
      ok(!store.paired()&&!store.configured()&&!store.active(),"initial locked");
      byte[] secret=new byte[32];java.util.Arrays.fill(secret,(byte)7);String device=java.util.UUID.randomUUID().toString();
      String code="987654321098",pin="836294",newPin="725183";
      JSONObject setup=new JSONObject().put("schema_version",1).put("device_id",device).put("secret",ParentStore.b64(secret)).put("enrollment_hash",ParentStore.hash(code));
      ParentStore.write(new File(external,"parent-setup.json"),setup.toString());store.importInputs();
      ok(store.paired()&&!new File(external,"parent-setup.json").exists(),"one-time setup consumed");
      ok(!ParentStore.read(new File(store.root,"credentials.json")).contains(ParentStore.b64(secret)),"secret wrapped by Android Keystore");
      store.setPinRequired(false);store.openWithoutPin();
      ok(store.active()&&!store.configured(),"paired family can opt out before first PIN setup");
      store.setPinRequired(true);
      denied(()->store.setup("000000000000",pin,pin),"wrong enrollment code rejected");
      store.setup(code,pin,pin);ok(store.active()&&store.configured(),"owner setup unlocks");
      ok(!store.state().has("enrollment_hash")&&!store.state().toString().contains(pin),"no plaintext PIN or reusable enrollment code");
      JSONObject review=review(device,System.currentTimeMillis()/1000+3600);
      JSONObject publicView=new JSONObject().put("exported_at_epoch",System.currentTimeMillis()/1000-5).put("expires_at_epoch",System.currentTimeMillis()/1000+3600)
          .put("profiles",new JSONArray().put(new JSONObject().put("profile_id","test-child").put("role","child").put("context_ready",true).put("constraints_hash","constraints-v1")));
      ParentStore.write(new File(external,"family-profiles.json"),publicView.toString());
      ParentStore.write(new File(external,"parent-review.json"),envelope(store,review).toString());store.importInputs();
      ok(!new File(external,"parent-review.json").exists(),"private review consumed");
      store.lock();
      denied(()->store.approve("bundle-v1","test-child","test-plan",1,"content-v1","constraints-v1"),"locked approval denied");
      ok(store.localPlans("test-child","constraints-v1").length()==0,"unapproved draft hidden");
      denied(()->store.login("000000"),"wrong PIN denied");store.login(pin);
      denied(()->store.approve("bundle-v1","test-child","test-plan",1,"wrong","constraints-v1"),"changed content denied");
      denied(()->store.approve("bundle-v1","test-child","test-plan",1,"content-v1","wrong"),"changed constraints denied");
      denied(()->store.approve("bundle-v1","other-child","test-plan",1,"content-v1","constraints-v1"),"cross profile denied");
      JSONObject publicChild=publicView.getJSONArray("profiles").getJSONObject(0);publicChild.put("constraints_hash","newer-public-constraints");
      ParentStore.write(new File(external,"family-profiles.json"),publicView.toString());
      denied(()->store.approve("bundle-v1","test-child","test-plan",1,"content-v1","constraints-v1"),"new family context invalidates stale review");
      publicChild.put("constraints_hash","constraints-v1");ParentStore.write(new File(external,"family-profiles.json"),publicView.toString());
      store.approve("bundle-v1","test-child","test-plan",1,"content-v1","constraints-v1");
      store.approve("bundle-v1","test-child","test-plan",1,"content-v1","constraints-v1");ok(store.receipts().length()==1,"duplicate approval is idempotent");store.lock();
      ok(store.localPlans("test-child","constraints-v1").length()==1,"approved plan visible after locking");
      ok(store.localPlans("test-child","changed-constraints").length()==0,"old approval does not bypass new constraints");
      JSONObject event=store.verify(store.receipts().getJSONObject(0));ok(event.getString("profile_id").equals("test-child"),"receipt authenticated and bound");
      ParentStore reopened=new ParentStore(context,namespace);ok(reopened.localPlans("test-child","constraints-v1").length()==1,"approval survives reopening");
      ok(!reopened.active(),"session does not survive reopening");
      JSONObject forged=envelope(store,review);forged.put("mac","0000");ParentStore.write(new File(external,"parent-review.json"),forged.toString());
      denied(()->store.importInputs(),"tampered review rejected");new File(external,"parent-review.json").delete();
      ok(store.review().getString("bundle_id").equals("bundle-v1"),"valid review preserved on tamper");
      store.login(pin);
      JSONObject generationRequest=new JSONObject().put("request_id","synthetic-generation").put("profile_id","synthetic-adult");
      JSONObject signed=store.signGeneration(generationRequest),claim=store.verify(signed);
      ok(claim.getString("purpose").equals("workout_generation")&&claim.getJSONObject("request").getString("request_id").equals("synthetic-generation"),"generation authorization binds exact request and purpose");
      ok(!claim.has("plan_id")&&!claim.has("approved"),"generation authorization cannot act as plan approval");
      store.lock();denied(()->store.signGeneration(generationRequest),"locked owner cannot sign a model request");
      ok(store.pinRequired(),"existing installation retains PIN protection by default");
      denied(()->store.setPinRequired(false),"disabling configured PIN requires authentication");
      denied(()->store.openWithoutPin(),"PIN-protected review cannot bypass authentication");
      store.login(pin);store.setPinRequired(false);
      ok(!store.active()&&!store.pinRequired(),"disabling PIN relocks existing session");
      ParentStore optional=new ParentStore(context,namespace);
      ok(!optional.pinRequired(),"optional PIN choice survives reopening");
      ok(optional.verify(optional.signGeneration(generationRequest)).getString("purpose").equals("workout_generation"),"PIN-free generation retains signed request binding");
      denied(()->optional.approve("bundle-v1","test-child","test-plan",1,"content-v1","constraints-v1"),"PIN-free generation does not open parent review");
      int receiptsBeforeOptional=optional.receipts().length();optional.openWithoutPin();
      ok(optional.active()&&optional.receipts().length()==receiptsBeforeOptional,"PIN-free parent review creates no automatic approval");
      optional.lock();optional.setPinRequired(true);
      denied(()->optional.signGeneration(generationRequest),"reenabling PIN protects generation immediately");
      denied(()->optional.openWithoutPin(),"reenabling PIN protects child review immediately");
      ok(store.childApprovalRequired(),"child approval remains required by default independently of PIN");
      store.login(pin);store.setPolicy(false,false);
      JSONObject policy=store.verify(new JSONObject(ParentStore.read(new File(external,"family-policy.json"))));
      ok(policy.getString("purpose").equals("family_policy")&&!policy.getBoolean("child_approval_required"),"optional child approval policy is signed for host sync");
      JSONObject candidate=new JSONObject().put("approved",false).put("approval_optional",true).put("constraints_hash","constraints-v1");
      JSONObject optionalView=new JSONObject(publicView.toString()).put("family_policy",policy);
      ok(store.optionalPlanAllowed(optionalView,publicChild,candidate),"matching current optional child draft is selectable");
      JSONObject mismatched=new JSONObject(candidate.toString()).put("constraints_hash","other-constraints");
      ok(!store.optionalPlanAllowed(optionalView,publicChild,mismatched),"optional selection cannot bypass changed exclusions");
      JSONObject stale=new JSONObject(optionalView.toString());stale.getJSONObject("family_policy").put("revision",0);
      ok(!store.optionalPlanAllowed(stale,publicChild,candidate),"optional selection waits for exact host policy acknowledgement");
      int beforePolicy=store.receipts().length();store.setPolicy(false,true);
      ok(!store.optionalPlanAllowed(optionalView,publicChild,candidate)&&store.receipts().length()==beforePolicy,"reenabling child approval immediately hides drafts without creating approvals");
      store.setPolicy(true,true);
      store.login(pin);store.touched=SystemClock.elapsedRealtime()-ParentStore.SESSION_MS;
      denied(()->store.approve("bundle-v1","test-child","test-plan",1,"content-v1","constraints-v1"),"idle session expired");
      store.login(pin);store.changePin(newPin,newPin);store.lock();denied(()->store.login(pin),"old PIN invalid after change");store.login(newPin);
      JSONObject uiPlan=new JSONObject(review.getJSONArray("profiles").getJSONObject(0).getJSONArray("plans").getJSONObject(0).toString());
      uiPlan.put("plan_id","ui-plan").put("content_hash","ui-content-v1");
      review.getJSONArray("profiles").getJSONObject(0).getJSONArray("plans").put(uiPlan);
      ParentStore.write(new File(store.root,"review.json"),envelope(store,review).toString());
      FamilyActivity activity=(FamilyActivity)startActivitySync(new android.content.Intent(getTargetContext(),FamilyActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
      final Throwable[] uiFailure={null};
      runOnMainSync(()->{try{
        activity.parents=store;activity.parentMode=new ParentMode(activity,store);
        activity.parentMode.settings();
        android.app.AlertDialog settings=activity.parentMode.dialogs.get(activity.parentMode.dialogs.size()-1);
        android.widget.CheckBox protect=findCheck(settings.getWindow().getDecorView());
        ok(protect!=null&&protect.isChecked(),"PIN settings display current protection");
        protect.setChecked(false);settings.getButton(-1).performClick();
        ok(!store.pinRequired()&&!store.active(),"settings save explicit PIN opt-out and relock");
        activity.parentMode.open();
        ok(!store.pinRequired()&&store.active(),"child plan review opens without PIN when opted out");
        activity.parentMode.reviewPlan("test-child","ui-plan",1);
        android.app.AlertDialog reviewDialog=activity.parentMode.dialogs.get(activity.parentMode.dialogs.size()-1);
        android.widget.Button previewButton=findButton(reviewDialog.getWindow().getDecorView(),"Importvorschau");
        ok(previewButton!=null,"protected plan offers import preview");int beforePreview=store.receipts().length();previewButton.performClick();
        android.app.AlertDialog importDialog=activity.parentMode.dialogs.get(activity.parentMode.dialogs.size()-1);
        ok((importDialog.getWindow().getAttributes().flags&android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0,"child import preview blocks screenshots");
        android.view.View expand=findDescription(importDialog.getWindow().getDecorView(),"Satzdetails anzeigen");
        ok(expand!=null,"Native Flow exercise row exposes accessible disclosure");
        ok(findVisibleText(importDialog.getWindow().getDecorView(),"Satz 1 ·")==null,"set details initially collapsed");expand.performClick();
        ok(findVisibleText(importDialog.getWindow().getDecorView(),"Satz 1 ·")!=null,"opening shows exact set details");expand.performClick();
        ok(findVisibleText(importDialog.getWindow().getDecorView(),"Satz 1 ·")==null,"details collapse without closing review");
        ok(store.receipts().length()==beforePreview,"preview cannot approve a child plan");importDialog.getButton(-1).performClick();
        android.widget.Button complete=findButton(reviewDialog.getWindow().getDecorView(),"Prüfung abschließen");
        ok(complete!=null,"full plan review offers explicit completion");complete.performClick();
        android.app.AlertDialog confirm=activity.parentMode.dialogs.get(activity.parentMode.dialogs.size()-1);
        ok(!confirm.getButton(-1).isEnabled(),"approval disabled before explicit acknowledgement");
        android.widget.CheckBox checked=findCheck(confirm.getWindow().getDecorView());checked.setChecked(true);
        ok(confirm.getButton(-1).isEnabled(),"acknowledgement enables exact version approval");confirm.getButton(-1).performClick();
        ok(store.locallyApproved("test-child","ui-plan",1,"constraints-v1")&&!store.active(),"UI approval commits synthetic version and relocks");
        activity.parentMode.lock();store.login(newPin);activity.parentMode.home();
        ok((activity.getWindow().getAttributes().flags&android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0,"parent view blocks screenshots");
        activity.parentMode.importPreview("test-child","ui-plan",1);
        ok(activity.parentMode.dialogs.size()>1,"import preview belongs to parent session");
        callActivityOnPause(activity);ok(!store.active()&&activity.parentMode.dialogs.isEmpty(),"leaving locks and dismisses private views");activity.finish();
      }catch(Throwable failure){uiFailure[0]=failure;}});
      if(uiFailure[0]!=null)throw new AssertionError("Parent UI lifecycle",uiFailure[0]);
      store.setPinRequired(true);
      store.login(newPin);
      JSONObject expired=review(device,System.currentTimeMillis()/1000-1);ParentStore.write(new File(store.root,"review.json"),envelope(store,expired).toString());
      denied(()->store.approve("bundle-v1","test-child","test-plan",1,"content-v1","constraints-v1"),"expired source cannot approve");
      ok(store.localPlans("test-child","constraints-v1").length()==0,"expired source cannot expose choices");
      for(int i=0;i<5;i++)denied(()->store.login("000000"),"wrong PIN rate limited");
      ParentStore restarted=new ParentStore(context,namespace);denied(()->restarted.login(newPin),"lockout persists after reopening even with correct PIN");
      result.putString("protocol_mac",store.mac("Monster Companion parent protocol v1"));
      result.putString("result","PASS "+checks+" isolated parent security checks; no real approvals or training actions");finish(-1,result);
    }catch(Throwable failure){result.putString("result","FAIL "+failure.getClass().getSimpleName()+": "+failure.getMessage());finish(0,result);}
    finally {
      delete(new File(getTargetContext().getFilesDir(),namespace));delete(external);
      try{KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);keys.deleteEntry("monster-companion-"+namespace);}catch(Exception ignored){}
    }
  }
  android.view.View findDescription(android.view.View view,String suffix){
    if(view.getContentDescription()!=null&&view.getContentDescription().toString().endsWith(suffix))return view;
    if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++){android.view.View found=findDescription(group.getChildAt(i),suffix);if(found!=null)return found;}}return null;
  }
  android.widget.TextView findVisibleText(android.view.View view,String value){
    if(view.getVisibility()!=android.view.View.VISIBLE)return null;
    if(view instanceof android.widget.TextView&&((android.widget.TextView)view).getText().toString().contains(value))return (android.widget.TextView)view;
    if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++){android.widget.TextView found=findVisibleText(group.getChildAt(i),value);if(found!=null)return found;}}return null;
  }
  android.widget.Button findButton(android.view.View view,String title){
    if(view instanceof android.widget.Button && ((android.widget.Button)view).getText().toString().equals(title))return (android.widget.Button)view;
    if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++){android.widget.Button result=findButton(group.getChildAt(i),title);if(result!=null)return result;}}return null;
  }
  android.widget.CheckBox findCheck(android.view.View view){
    if(view instanceof android.widget.CheckBox)return (android.widget.CheckBox)view;
    if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++){android.widget.CheckBox result=findCheck(group.getChildAt(i));if(result!=null)return result;}}return null;
  }
  void delete(File f){if(f.isDirectory()){File[] files=f.listFiles();if(files!=null)for(File child:files)delete(child);}f.delete();}
}
