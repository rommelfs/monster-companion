package de.monstercompanion.app;

import android.app.*;
import android.content.*;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.io.File;
import java.util.ArrayList;
import java.util.UUID;

/** Local production-widget tests; fake status/outbox only, no signer or network. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33,qualifiers="w540dp-h960dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ImportReviewLocalTest {
  ActivityController<WorkoutRequestActivity> controller;WorkoutRequestActivity activity;ImportRequestStore store;ParentStore parent;JSONObject model,source;
  @Before public void setup()throws Exception {
    Context context=RuntimeEnvironment.getApplication();File external=context.getExternalFilesDir(null);external.mkdirs();
    String pid=UUID.randomUUID().toString();
    ParentStore.write(new File(external,"family-profiles.json"),new JSONObject().put("owner_profile_id",pid).put("expires_at_epoch",System.currentTimeMillis()/1000+3600).put("profiles",new JSONArray().put(new JSONObject().put("profile_id",pid).put("display_name","Beispielprofil").put("role","adult"))).toString());
    controller=Robolectric.buildActivity(WorkoutRequestActivity.class);activity=controller.get();activity.setTheme(android.R.style.Theme_Material_Dialog_NoActionBar);controller.create().start().resume().visible();Shadows.shadowOf(Looper.getMainLooper()).idle();
    store=new ImportRequestStore(activity,"local-ui-"+UUID.randomUUID());parent=new ParentStore(activity,"local-parent-"+UUID.randomUUID());
    source=new JSONObject().put("profile_id",pid).put("plan_id",UUID.randomUUID().toString()).put("version",1).put("content_hash","a").put("constraints_hash","b").put("configuration_hash","c").put("eligible",true).put("role","adult");
    activeBinding(pid);
    JSONArray exercises=new JSONArray();for(int i=1;i<=3;i++)exercises.put(new JSONObject().put("movement_id",900000000000100L+i).put("title","Beispielübung "+i).put("sets",2).put("repetitions",6).put("rest_seconds",30).put("phase","main"));
    model=ImportPreview.fromPlan(new JSONObject().put("version",1).put("content",new JSONObject().put("name","Beispieltraining").put("duration_minutes",45).put("exercises",exercises)),"Beispielprofil",false,false,System.currentTimeMillis()/1000+3600).put("import_review",source);
    model.getJSONArray("exercises").getJSONObject(0).put("load",new JSONObject().put("status","history_reference").put("weight_kg",8).put("source_date","2026-01-01").put("side_count",1));
    model.getJSONArray("exercises").getJSONObject(1).put("load",new JSONObject().put("status","confirmation_required").put("weight_kg",JSONObject.NULL).put("side_count",2));
    model.getJSONArray("exercises").getJSONObject(2).put("load",new JSONObject().put("status","not_required"));
  }
  AlertDialog open(ImportReview editor)throws Exception {AlertDialog d=NativeFlow.builder(activity).setView(ImportPreview.content(activity,model,editor)).create();d.show();NativeFlow.decorate(d);editor.attach(d);return d;}
  @After public void cleanup(){controller.pause().stop().destroy();}
  @Test public void initialFieldsAndImmediateTouchClose()throws Exception {
    ImportReview editor=new ImportReview(activity,model,store,parent);AlertDialog dialog=open(editor);
    Assert.assertEquals(2,editor.weights.size());Assert.assertTrue(editor.weights.get("1").getText().toString().startsWith("8"));Assert.assertEquals("",editor.weights.get("2").getText().toString());Assert.assertFalse(editor.submit.isEnabled());
    editor.closeButton.performClick();Assert.assertTrue(editor.closed);Assert.assertFalse(dialog.isShowing());Shadows.shadowOf(Looper.getMainLooper()).idle();
    Assert.assertEquals(0,store.requests().length());
  }
  @Test public void validationPersistenceAndVerifiedCompletion()throws Exception {
    ImportReview editor=new ImportReview(activity,model,store,parent);AlertDialog dialog=open(editor);
    editor.checks.get("1").setChecked(true);editor.weights.get("2").setText("6,25");editor.checks.get("2").setChecked(true);editor.reviewed.setChecked(true);Assert.assertFalse(editor.submit.isEnabled());
    editor.weights.get("2").setText("6,5");Assert.assertFalse(editor.checks.get("2").isChecked());editor.reviewed.setChecked(true);Assert.assertTrue(editor.submit.isEnabled());
    // Emulate an existing local request; the actual signer is tested separately on device.
    JSONObject req=new JSONObject().put("request_id",UUID.randomUUID().toString()).put("review",source).put("weights",new JSONObject().put("1","8").put("2","6.5")).put("date",editor.date).put("reviewed",true);
    ParentStore.write(new File(store.root,"outbox.json"),new JSONArray().put(new JSONObject().put("payload",new JSONObject().put("request",req).toString()).put("mac","local-ui-only-not-an-authorization")).toString());editor.refresh();Assert.assertFalse(editor.submit.isEnabled());Assert.assertEquals(View.VISIBLE,editor.progress.getVisibility());
    editor.closeButton.performClick();Assert.assertFalse(dialog.isShowing());Assert.assertTrue(editor.closed);
    ImportReview next=new ImportReview(activity,model,store,parent);AlertDialog reopened=open(next);next.refresh();Assert.assertFalse(next.submit.isEnabled());Assert.assertEquals("6,5",next.weights.get("2").getText().toString());
    JSONObject status=new JSONObject().put("request_id",req.getString("request_id")).put("profile_id",source.getString("profile_id")).put("plan_id",source.getString("plan_id")).put("source_version",1).put("confirmed_version",2).put("status","completed");
    File file=new File(activity.getExternalFilesDir(null),"import-status.json");ParentStore.write(file,new JSONObject().put("requests",new JSONArray().put(status)).toString());next.refresh();Assert.assertNotEquals("Zum Training",next.submit.getText().toString());
    status.put("result",new JSONObject().put("reservation_verified",true).put("date",editor.date).put("native_duration_minutes",48).put("confirmed_version",2));ParentStore.write(file,new JSONObject().put("requests",new JSONArray().put(status)).toString());next.refresh();Assert.assertEquals("Zum Training",next.submit.getText().toString());Assert.assertTrue(next.status.getText().toString().contains("48 Min"));Assert.assertTrue(next.submit.isEnabled());next.closeButton.performClick();Assert.assertFalse(reopened.isShowing());
  }
  @Test public void unchangedExportsDoNotRewriteAndFailedExportsRecover()throws Exception {
    Assert.assertTrue(store.export());
    File file=new File(activity.getExternalFilesDir(null),"import-requests.json");
    long sentinel=1000000000000L;Assert.assertTrue(file.setLastModified(sentinel));
    for(int i=0;i<20;i++)Assert.assertTrue(store.export());
    Assert.assertEquals(sentinel,file.lastModified());
    ParentStore.write(new File(store.root,"outbox.json"),"[{\"test\":1}]");
    Assert.assertTrue(store.export());Assert.assertTrue(ParentStore.read(file).contains("test"));
    Assert.assertTrue(file.delete());Assert.assertTrue(store.export());Assert.assertTrue(file.isFile());
    WorkoutRequestStore wishes=new WorkoutRequestStore(activity,"audit-wishes-"+UUID.randomUUID());
    Assert.assertTrue(wishes.export());File exported=new File(activity.getExternalFilesDir(null),"workout-requests.json");Assert.assertTrue(exported.setLastModified(sentinel));
    Assert.assertTrue(wishes.export());Assert.assertEquals(sentinel,exported.lastModified());
  }
  @Test public void pausedPreviewStopsPollingAndResumesWithoutLosingClose()throws Exception {
    ImportReview editor=new ImportReview(activity,model,store,parent);AlertDialog dialog=open(editor);
    Shadows.shadowOf(Looper.getMainLooper()).idle();String before=editor.status.getText().toString();
    editor.lifecycle.onActivityPaused(activity);Assert.assertTrue(editor.paused);
    JSONObject row=new JSONObject().put("profile_id",source.getString("profile_id")).put("plan_id",source.getString("plan_id")).put("source_version",1).put("status","completed")
      .put("result",new JSONObject().put("reservation_verified",true).put("native_duration_minutes",48).put("date",editor.date).put("confirmed_version",2));
    ParentStore.write(new File(activity.getExternalFilesDir(null),"import-status.json"),new JSONObject().put("requests",new JSONArray().put(row)).toString());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(6));
    Assert.assertEquals(before,editor.status.getText().toString());
    editor.lifecycle.onActivityResumed(activity);Shadows.shadowOf(Looper.getMainLooper()).idle();
    Assert.assertFalse(editor.paused);Assert.assertEquals("Zum Training",editor.submit.getText().toString());
    editor.closeButton.performClick();Assert.assertTrue(editor.closed);Assert.assertFalse(dialog.isShowing());
  }
  @Test public void accessibilityReadStopsAtBudgetAndNodeLimit()throws Exception {
    TrainingAccessibilityService service=new TrainingAccessibilityService();
    java.lang.reflect.Method walk=TrainingAccessibilityService.class.getDeclaredMethod("walk",android.view.accessibility.AccessibilityNodeInfo.class,TrainingAccessibilityService.Snapshot.class,int.class);walk.setAccessible(true);
    TrainingAccessibilityService.Snapshot expired=new TrainingAccessibilityService.Snapshot(150);
    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(151));
    walk.invoke(service,android.view.accessibility.AccessibilityNodeInfo.obtain(),expired,0);
    Assert.assertTrue(expired.incomplete);Assert.assertEquals(0,expired.nodes.size());
    android.view.accessibility.AccessibilityNodeInfo root=android.view.accessibility.AccessibilityNodeInfo.obtain();
    for(int i=0;i<1000;i++)Shadows.shadowOf(root).addChild(android.view.accessibility.AccessibilityNodeInfo.obtain());
    try(TrainingAccessibilityService.Snapshot limited=new TrainingAccessibilityService.Snapshot(150)){
      walk.invoke(service,root,limited,0);Assert.assertTrue(limited.incomplete);Assert.assertEquals(700,limited.nodes.size());
    }
  }

  @Test public void accessibilityIpcRunsAwayFromUiThread()throws Exception {
    TrainingAccessibilityService service=new TrainingAccessibilityService();
    java.lang.reflect.Field current=TrainingAccessibilityService.class.getDeclaredField("instance");current.setAccessible(true);Object previous=current.get(null);current.set(null,service);
    java.lang.reflect.Method call=TrainingAccessibilityService.class.getDeclaredMethod("call",java.util.concurrent.Callable.class);call.setAccessible(true);
    try {
      Thread ui=Thread.currentThread();
      String value=(String)call.invoke(null,(java.util.concurrent.Callable<String>)()->Thread.currentThread()==ui?"ui":"worker");
      Assert.assertEquals("worker",value);
      java.util.concurrent.CountDownLatch busy=new java.util.concurrent.CountDownLatch(1),release=new java.util.concurrent.CountDownLatch(1);
      service.reads.execute(()->{busy.countDown();try{release.await();}catch(InterruptedException ignored){}});Assert.assertTrue(busy.await(1,java.util.concurrent.TimeUnit.SECONDS));
      java.util.concurrent.atomic.AtomicBoolean ran=new java.util.concurrent.atomic.AtomicBoolean();
      String timeout=(String)call.invoke(null,(java.util.concurrent.Callable<String>)()->{ran.set(true);return "late";});
      Assert.assertTrue(timeout.contains("Keine eindeutige Rückmeldung"));release.countDown();
      service.reads.shutdown();Assert.assertTrue(service.reads.awaitTermination(1,java.util.concurrent.TimeUnit.SECONDS));Assert.assertFalse(ran.get());
    }finally{current.set(null,previous);service.reads.shutdownNow();}
  }

  Button setupButton(View view,String text){
    if(view instanceof Button&&((Button)view).getText().toString().equals(text))return (Button)view;
    if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++){Button found=setupButton(group.getChildAt(i),text);if(found!=null)return found;}}
    return null;
  }
  Button setupButton(MainActivity main,String german,String english){
    return setupButton(main.findViewById(android.R.id.content),CompanionLanguage.english(main)?english:german);
  }
  @Test public void activatedDevicePlannerUsesPrivateStatusAndKeepsDesktopOutboxesSeparate()throws Exception{
    Context context=RuntimeEnvironment.getApplication();
    File device=new File(context.getFilesDir(),"device-planning");device.mkdirs();
    File external=context.getExternalFilesDir(null);
    ParentStore.write(new File(external,"planning-status.json"),"{\"source\":\"desktop\"}");
    ParentStore.write(new File(device,"planning-status.json"),"{\"source\":\"device\"}");
    WorkoutRequestStore desktop=new WorkoutRequestStore(context);
    Assert.assertEquals("desktop",desktop.planningState().getString("source"));
    ParentStore.write(new File(device,"enabled"),"1");
    WorkoutRequestStore standalone=new WorkoutRequestStore(context);
    Assert.assertEquals("device",standalone.planningState().getString("source"));
    Assert.assertNotEquals(desktop.root,standalone.root);
    Assert.assertTrue(standalone.export());
    Assert.assertFalse(new File(external,"workout-requests.json").exists());
    Assert.assertTrue(new ImportRequestStore(context).export());
    Assert.assertFalse(new File(external,"import-requests.json").exists());
  }
  @Test public void familyShortcutsCanBeHiddenWithoutChangingApprovalPolicy()throws Exception{
    Context context=RuntimeEnvironment.getApplication();
    SharedPreferences preferences=context.getSharedPreferences("overlay",Context.MODE_PRIVATE);
    File bundle=new File(context.getExternalFilesDir(null),"family-profiles.json");
    JSONObject adult=new JSONObject().put("profile_id","adult-1").put("role","adult");
    JSONObject second=new JSONObject().put("profile_id","adult-2").put("role","adult");
    JSONObject child=new JSONObject().put("profile_id","child-1").put("role","child");
    JSONObject data=new JSONObject().put("schema_version",1).put("profiles",new JSONArray().put(adult));
    ParentStore.write(bundle,data.toString());
    Assert.assertFalse(FamilyVisibility.shown(context));
    ParentStore.write(bundle,data.put("profiles",new JSONArray().put(adult).put(adult)).toString());
    Assert.assertFalse(FamilyVisibility.shown(context));
    ParentStore.write(bundle,data.put("profiles",new JSONArray().put(adult).put(second)).toString());
    Assert.assertTrue(FamilyVisibility.shown(context));
    ParentStore.write(bundle,data.put("profiles",new JSONArray().put(child)).toString());
    Assert.assertTrue(FamilyVisibility.shown(context));

    ParentStore parent=new ParentStore(context);
    String policy=new JSONObject().put("pin_required",true).put("child_approval_required",true).toString();
    parent.save(new JSONObject(policy));
    OverlayService overlay=new OverlayService();
    org.robolectric.util.ReflectionHelpers.callInstanceMethod(overlay,"attachBaseContext",
        org.robolectric.util.ReflectionHelpers.ClassParameter.from(Context.class,context));
    overlay.windows=context.getSystemService(android.view.WindowManager.class);
    overlay.params=new android.view.WindowManager.LayoutParams();
    overlay.expanded=true;
    overlay.render();
    Assert.assertNotNull(setupButton(overlay.panel,"Familientraining"));
    Assert.assertNotNull(setupButton(overlay.panel,"Elternmodus"));
    try(var setup=Robolectric.buildActivity(MainActivity.class)){
      MainActivity main=setup.create().start().resume().visible().get();
      Assert.assertEquals(View.VISIBLE,main.familyShortcut.getVisibility());
      main.familyDisplay.performClick();
      AlertDialog choices=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
      choices.getListView().performItemClick(choices.getListView().getChildAt(2),2,2);
      Assert.assertEquals(View.GONE,main.familyShortcut.getVisibility());
      Assert.assertFalse(FamilyVisibility.shown(context));
      overlay.render();
      Assert.assertNull(setupButton(overlay.panel,"Familientraining"));
      Assert.assertNull(setupButton(overlay.panel,"Elternmodus"));
      Assert.assertNotNull(setupButton(overlay.panel,"Training zusammenstellen"));
      Assert.assertNotNull(setupButton(main,"Kontoinhaber-PIN verwalten","Manage owner PIN"));

      ParentStore.write(bundle,data.put("profiles",new JSONArray().put(adult)).toString());
      main.familyDisplay.performClick();
      choices=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
      choices.getListView().performItemClick(choices.getListView().getChildAt(1),1,1);
      Assert.assertEquals(View.VISIBLE,main.familyShortcut.getVisibility());
      Assert.assertTrue(FamilyVisibility.shown(context));
      Assert.assertEquals(policy,parent.state().toString());
    }finally{
      preferences.edit().remove(FamilyVisibility.PREFERENCE).commit();
      overlay.commands.shutdownNow();
      overlay.main.removeCallbacksAndMessages(null);
    }
  }
  @Test public void successfulOverlayStartClosesSetupActivity()throws Exception {
    Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    ActivityController<MainActivity> setup=Robolectric.buildActivity(MainActivity.class).create().start().resume().visible();
    try{MainActivity main=setup.get();setupButton(main,"Overlay starten","Start overlay").performClick();
      Assert.assertTrue(main.isFinishing());android.content.Intent started=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();Assert.assertNotNull(started);Assert.assertEquals(OverlayService.class.getName(),started.getComponent().getClassName());
    }finally{setup.pause().stop().destroy();org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);}
  }
  @Test public void deniedOverlayPermissionKeepsSetupAndExplicitCloseWorks()throws Exception {
    Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
    ActivityController<MainActivity> setup=Robolectric.buildActivity(MainActivity.class).create().start().resume().visible();
    try{MainActivity main=setup.get();setupButton(main,"Overlay starten","Start overlay").performClick();Assert.assertFalse(main.isFinishing());Assert.assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService());
      ArrayList<View> close=new ArrayList<>();String label=CompanionLanguage.english(main)?"Close settings":"Einstellungen schließen";
      main.findViewById(android.R.id.content).findViewsWithText(close,label,View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
      Assert.assertEquals(1,close.size());close.get(0).performClick();Assert.assertTrue(main.isFinishing());
    }finally{setup.pause().stop().destroy();}
  }

  void activeBinding(String pid)throws Exception{ParentStore.write(new File(activity.getExternalFilesDir(null),"active-profile.json"),new JSONObject().put("status","bound").put("profile_id",pid).put("role","adult").put("observed_at_epoch",System.currentTimeMillis()/1000).put("expires_at_epoch",System.currentTimeMillis()/1000+18).toString());}
  @Test public void spotifyFromSetupClosesSetupAndStartsMiniPlayerService()throws Exception {
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    ActivityController<MainActivity> setup=Robolectric.buildActivity(MainActivity.class).create().start().resume().visible();
    try{MainActivity main=setup.get();setupButton(main,"Spotify öffnen","Open Spotify").performClick();
      Assert.assertTrue(main.isFinishing());android.content.Intent started=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
      Assert.assertNotNull(started);Assert.assertEquals("show_spotify_player",started.getAction());
    }finally{setup.pause().stop().destroy();}
  }
  @Test public void loggedInProfileOverridesSavedChoiceAndSwitchClearsForm()throws Exception {
    String TestAdultA=source.getString("profile_id"),TestAdultB=UUID.randomUUID().toString();
    activity.view=new JSONObject().put("owner_profile_id",TestAdultB).put("expires_at_epoch",System.currentTimeMillis()/1000+3600).put("profiles",new JSONArray().put(new JSONObject().put("profile_id",TestAdultB).put("display_name","TestAdultB").put("role","adult")).put(new JSONObject().put("profile_id",TestAdultA).put("display_name","TestAdultA").put("role","adult")));
    activity.getPreferences(0).edit().putString("profile_id",TestAdultB).commit();activity.activeStore=new ActiveProfileStore(activity);activeBinding(TestAdultA);activity.render();
    Assert.assertEquals(TestAdultA,activity.boundProfile);Assert.assertEquals(1,activity.adults.length());Assert.assertNull(activity.profile.getParent());activity.notes.setText("Only TestAdultA");
    activeBinding(TestAdultB);ParentStore.write(new File(activity.getExternalFilesDir(null),"family-profiles.json"),activity.view.toString());activity.refreshBinding();
    Assert.assertEquals(TestAdultB,activity.boundProfile);Assert.assertEquals("",activity.notes.getText().toString());
  }
  @Test public void expiredNativeIdentityNeverFallsBackToOwner()throws Exception {
    ParentStore.write(new File(activity.getExternalFilesDir(null),"active-profile.json"),new JSONObject().put("status","bound").put("profile_id",source.getString("profile_id")).put("observed_at_epoch",0).put("expires_at_epoch",0).toString());
    activity.activeStore=new ActiveProfileStore(activity);activity.render();Assert.assertFalse(activity.bindingFresh);Assert.assertNull(activity.submit);
  }
  @Test public void changedAccountBlocksReviewedImport()throws Exception {
    ImportReview editor=new ImportReview(activity,model,store,parent);AlertDialog dialog=open(editor);editor.weights.get("2").setText("6");editor.checks.get("1").setChecked(true);editor.checks.get("2").setChecked(true);editor.reviewed.setChecked(true);Assert.assertTrue(editor.submit.isEnabled());
    activeBinding(UUID.randomUUID().toString());editor.refresh();Assert.assertFalse(editor.submit.isEnabled());editor.submit.performClick();Assert.assertEquals(0,store.requests().length());dialog.dismiss();
  }
  @Test public void spotifyOpenTargetsOwnNonmodalService()throws Exception {
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    String feedback=MusicCommands.run(activity,"open");android.content.Intent intent=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();Assert.assertNotNull(intent);Assert.assertEquals(OverlayService.class.getName(),intent.getComponent().getClassName());Assert.assertEquals("show_spotify_player",intent.getAction());Assert.assertTrue(feedback.contains("Steuerung"));
  }

  @Test public void singleReviewCoversAllWeightsAndEditsClearIt()throws Exception {
    ImportReview editor=new ImportReview(activity,model,store,parent);AlertDialog d=open(editor);
    Assert.assertEquals(View.GONE,editor.checks.get("1").getVisibility());
    editor.reviewed.setChecked(true);Assert.assertFalse(editor.submit.isEnabled());
    editor.weights.get("2").setText("6,5");Assert.assertFalse(editor.reviewed.isChecked());
    editor.reviewed.setChecked(true);Assert.assertTrue(editor.submit.isEnabled());
    Assert.assertFalse(editor.checks.get("1").isChecked());Assert.assertFalse(editor.checks.get("2").isChecked());
    editor.weights.get("1").setText("9");Assert.assertFalse(editor.submit.isEnabled());Assert.assertFalse(editor.reviewed.isChecked());d.dismiss();
  }
  @Test public void muscleFocusAndNotesRoundTripWithoutChangingOtherProfile()throws Exception {
    activity.activeStore=new ActiveProfileStore(activity);activity.render();activity.selectedMuscles.add(2);activity.notes.setText("Heute Schultern");
    JSONObject o=WorkoutRequestStore.clean(activity.options());Assert.assertEquals(2,o.getJSONArray("muscle_ids").getInt(0));Assert.assertEquals("Heute Schultern",o.getString("notes"));
    activity.restore();Assert.assertEquals(0,activity.selectedMuscles.size());Assert.assertEquals("",activity.notes.getText().toString());
  }

  @Test public void muscleDialogShowsEachStatusAndBlocksExcludedMuscles()throws Exception {
    activity.activeStore=new ActiveProfileStore(activity);activity.render();
    JSONArray rows=new JSONArray().put(new JSONObject().put("muscle_config_id",1).put("name","Latissimus").put("label_de","Bereit").put("state","ready")).put(new JSONObject().put("muscle_config_id",2).put("name","Bauch").put("label_de","Erholung").put("state","recovering").put("excluded",true));
    MusclePicker picker=new MusclePicker(activity,activity.boundProfile,rows,null,null,activity.selectedMuscles);picker.show();
    Assert.assertTrue(picker.alternatives.get(1).isEnabled());Assert.assertFalse(picker.alternatives.get(2).isEnabled());
    picker.toggle(2);Assert.assertFalse(picker.chosen.contains(2));Assert.assertTrue(picker.detail.getText().toString().contains("ausgeschlossen"));
    picker.toggle(1);picker.apply.performClick();Assert.assertTrue(activity.selectedMuscles.contains(1));Assert.assertFalse(activity.selectedMuscles.contains(2));
  }
  @Test public void frontBackHitTestingAndDragDoesNotSelect()throws Exception {
    MuscleLoadView graphic=new MuscleLoadView(activity);graphic.library=new MuscleLoadView.Library();
    graphic.library.figures[0].regions.add(new MuscleLoadView.Region(1,MuscleLoadView.path("M20 100 L80 100 L80 180 L20 180 Z")));
    graphic.library.figures[1].regions.add(new MuscleLoadView.Region(3,MuscleLoadView.path("M20 100 L80 100 L80 180 L20 180 Z")));
    graphic.layout(0,0,600,700);float scale=graphic.figureScale(),gap=NativeFlow.dp(activity,16),left=(600-(550*scale+gap))/2,top=(700-698*scale)/2;
    float x=left+50*scale,y=top+140*scale;Assert.assertEquals(1,graphic.muscleAt(x,y));Assert.assertEquals(3,graphic.muscleAt(x+275*scale+gap,y));Assert.assertEquals(0,graphic.muscleAt(0,0));
    java.util.Set<Integer> chosen=new java.util.HashSet<>();graphic.selection(chosen,java.util.Collections.emptySet(),new java.util.HashSet<>(java.util.Arrays.asList(1,3)),chosen::add);
    graphic.onTouchEvent(android.view.MotionEvent.obtain(0,0,0,x,y,0));graphic.onTouchEvent(android.view.MotionEvent.obtain(0,1,1,x,y,0));Assert.assertTrue(chosen.contains(1));
    chosen.clear();graphic.onTouchEvent(android.view.MotionEvent.obtain(0,2,0,x,y,0));graphic.onTouchEvent(android.view.MotionEvent.obtain(0,3,2,x+100,y,0));graphic.onTouchEvent(android.view.MotionEvent.obtain(0,4,1,x,y,0));Assert.assertTrue(chosen.isEmpty());
  }
  @Test public void pickerCancelAndResetAreLocalAndButtonsFitWindow()throws Exception {
    activity.activeStore=new ActiveProfileStore(activity);activity.render();activity.selectedMuscles.add(1);
    JSONArray rows=new JSONArray().put(new JSONObject().put("muscle_config_id",1).put("name","Latissimus"));
    MusclePicker picker=new MusclePicker(activity,activity.boundProfile,rows,null,null,activity.selectedMuscles);picker.show();Shadows.shadowOf(Looper.getMainLooper()).idle();
    View decor=picker.dialog.getWindow().getDecorView();int[] frame=new int[2],button=new int[2];decor.getLocationOnScreen(frame);picker.apply.getLocationOnScreen(button);
    Assert.assertTrue(picker.apply.getWidth()>0);Assert.assertTrue(button[0]>=frame[0]);Assert.assertTrue(button[0]+picker.apply.getWidth()<=frame[0]+decor.getWidth());
    setupButton(decor,"Zurücksetzen").performClick();Assert.assertTrue(picker.chosen.isEmpty());Assert.assertTrue(activity.selectedMuscles.contains(1));setupButton(decor,"×").performClick();Assert.assertTrue(activity.selectedMuscles.contains(1));
  }


  @Test public void completedCalendarOffersNavigationWithoutAnotherImport()throws Exception {
    ImportReview editor=new ImportReview(activity,model,store,parent);AlertDialog dialog=open(editor);
    JSONObject receipt=new JSONObject().put("profile_id",source.getString("profile_id")).put("plan_id",source.getString("plan_id")).put("source_version",1).put("status","completed").put("result",new JSONObject().put("reservation_verified",true).put("template_name","MC60 20261203 abcdef123456").put("native_duration_minutes",45).put("date",editor.date));
    ParentStore.write(new File(activity.getExternalFilesDir(null),"import-status.json"),new JSONObject().put("requests",new JSONArray().put(receipt)).toString());editor.refresh();
    Assert.assertEquals("Zum Training",editor.submit.getText().toString());Assert.assertTrue(editor.submit.isEnabled());Assert.assertFalse(dialog.getButton(-1).isShown());Assert.assertEquals("Importvorschau schließen",editor.closeButton.getContentDescription());editor.send();Assert.assertTrue(editor.closed);Assert.assertEquals(0,store.requests().length());
  }

  @Test public void speechSegmentsContinueAndLoadActivationNeedsConfidence()throws Exception {
    java.util.List<String> heard=new java.util.ArrayList<>(),messages=new java.util.ArrayList<>();int[] done={0};
    SpeechEngine.Listener listener=new SpeechEngine.Listener(){public void status(String s){messages.add(s);}public void partial(String s){}public void result(String s){heard.add(s);}public void done(){done[0]++;}};
    for(String text:new String[]{"Musik pausieren","Gewicht einschalten","Gewicht ausschalten"}){
      JSONArray words=new JSONArray();
      for(String word:text.split(" "))words.put(new JSONObject().put("word",word).put("conf",.95));
      SpeechEngine.deliver(new JSONObject().put("text",text).put("result",words),listener);
    }
    Assert.assertEquals(3,heard.size());Assert.assertEquals(0,done[0]);
    JSONArray unclear=new JSONArray().put(new JSONObject().put("word","Gewicht").put("conf",.99))
        .put(new JSONObject().put("word","einschalten").put("conf",.85));
    SpeechEngine.deliver(new JSONObject().put("text","Gewicht einschalten").put("result",unclear),listener);Assert.assertEquals(3,heard.size());Assert.assertTrue(messages.get(0).contains("keine Aktion"));
    SpeechEngine.deliver(new JSONObject().put("text","Gewicht einschalten"),listener);SpeechEngine.deliver(new JSONObject().put("text","Gewicht nicht einschalten"),listener);SpeechEngine.deliver(new JSONObject().put("text","Ein Gespräch im Hintergrund"),listener);Assert.assertEquals(3,heard.size());Assert.assertEquals(0,done[0]);
  }
  @Test public void readyPlanUsesPinnedPrimaryAndEditingReturnsToCreation()throws Exception {
    activity.activeStore=new ActiveProfileStore(activity);activity.render();
    JSONObject preview=new JSONObject().put("content",new JSONObject().put("name","Beispieltraining").put("duration_minutes",45)).put("import_preview",model);
    JSONObject row=new JSONObject().put("profile_id",source.getString("profile_id")).put("request_id",UUID.randomUUID().toString()).put("status","draft_ready").put("preview",preview);
    File remote=new File(activity.getExternalFilesDir(null),"planning-status.json");ParentStore.write(remote,new JSONObject().put("updated_at_epoch",System.currentTimeMillis()/1000).put("chatgpt",new JSONObject().put("using_chatgpt_plan",true)).put("requests",new JSONArray().put(row)).toString());activity.refreshPlanning();
    Assert.assertEquals("Prüfen & im Kalender planen",activity.submit.getText().toString());Assert.assertTrue(activity.submit.isEnabled());
    for(android.view.ViewParent parent=activity.submit.getParent();parent!=null;parent=parent.getParent())Assert.assertFalse(parent instanceof android.widget.ScrollView);
    activity.submit.performClick();AlertDialog d=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();Assert.assertTrue(d.isShowing());setupButton(d.getWindow().getDecorView(),"×").performClick();Assert.assertEquals(0,activity.store.requests().length());
    activity.notes.setText("Neue Wünsche");activity.refreshPlanning();Assert.assertEquals("Neuen Entwurf erstellen  →",activity.submit.getText().toString());
    row.put("request_id",UUID.randomUUID().toString());ParentStore.write(remote,new JSONObject().put("updated_at_epoch",System.currentTimeMillis()/1000).put("chatgpt",new JSONObject().put("using_chatgpt_plan",true)).put("requests",new JSONArray().put(row)).toString());activity.refreshPlanning();Assert.assertEquals("Prüfen & im Kalender planen",activity.submit.getText().toString());activity.newDraft.performClick();Assert.assertEquals("Neuen Entwurf erstellen  →",activity.submit.getText().toString());
  }

  @Test public void silenceAndDcDoNotBecomeVoiceAndNunIsNotShown(){
    PcmSpeechGate gate=new PcmSpeechGate();byte[] dc=new byte[6400];for(int i=0;i<dc.length;i+=2){dc[i]=100;dc[i+1]=1;}gate.process(dc,dc.length,1000);Assert.assertFalse(gate.voiced());for(byte b:dc)Assert.assertEquals(0,b);
    byte[] voice=new byte[6400];for(int i=0;i<3200;i++){short value=(short)(1000*Math.sin(i*.15));voice[2*i]=(byte)value;voice[2*i+1]=(byte)(value>>8);}gate.process(voice,voice.length,2000);Assert.assertTrue(gate.voiced());Assert.assertFalse(gate.quiet(2400));Assert.assertTrue(gate.quiet(2700));gate.reset();Assert.assertFalse(gate.voiced());
    Assert.assertFalse(PcmSpeechGate.meaningfulPartial("nun"));Assert.assertTrue(PcmSpeechGate.meaningfulPartial("Gewicht einschalten"));
  }
  @Test public void weightWheelUsesVisibleAbsoluteTargetsOnly(){
    double[] values={14,15,16,17,18,19,20,21,22};int[] left={36,148,260,372,484,596,708,820,932},right={148,260,372,484,596,708,820,932,1044};
    Assert.assertEquals(Integer.valueOf(224),WeightWheelGeometry.delta(values,left,right,36,1044,16));Assert.assertEquals(Integer.valueOf(0),WeightWheelGeometry.delta(values,left,right,36,1044,18));Assert.assertNull(WeightWheelGeometry.delta(values,left,right,36,1044,30));values[1]=14;Assert.assertNull(WeightWheelGeometry.delta(values,left,right,36,1044,16));
  }
  @Test public void spotifyCommandsTargetOnlyItsExportedReceiver(){
    android.content.Intent query=new android.content.Intent(android.content.Intent.ACTION_MEDIA_BUTTON).setPackage("com.spotify.music");android.content.pm.ResolveInfo receiver=new android.content.pm.ResolveInfo();receiver.activityInfo=new android.content.pm.ActivityInfo();receiver.activityInfo.packageName="com.spotify.music";receiver.activityInfo.name="com.spotify.mediasession.mediasession.receiver.MediaButtonReceiver";receiver.activityInfo.exported=true;receiver.activityInfo.enabled=true;
    Shadows.shadowOf(activity.getPackageManager()).addResolveInfoForIntent(query,receiver);int before=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().size();Assert.assertEquals("Spotify-Befehl angefordert",MusicCommands.dispatchSpotify(activity,"play"));java.util.List<android.content.Intent> sent=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents();Assert.assertEquals(before+2,sent.size());for(int i=before;i<sent.size();i++)Assert.assertEquals("com.spotify.music",sent.get(i).getComponent().getPackageName());
  }

  @Test public void hostSpotifyCacheNeverAuthorizesLocalPlayback()throws Exception {
    SpotifyControlStore wrapper=new SpotifyControlStore(activity);String pid=source.getString("profile_id");
    ParentStore.write(new File(activity.getExternalFilesDir(null),"spotify-status.json"),new JSONObject().put("bindings",new JSONObject().put(pid,"Owner")).put("requests",new JSONArray().put(new JSONObject().put("status","completed").put("profile_id",pid).put("verified_label","Owner"))).toString());
    Assert.assertEquals("",wrapper.label(pid));Assert.assertFalse(wrapper.ready(pid));Assert.assertEquals("",wrapper.deferred(pid));

  }

  static class ControlAuth implements DeviceControlStore.Auth {
    final String device=UUID.randomUUID().toString();
    public String deviceId(){return device;}
    String mac(String value)throws Exception{javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256");mac.init(new javax.crypto.spec.SecretKeySpec(new byte[32],"HmacSHA256"));return ParentStore.hex(mac.doFinal(ParentStore.bytes(value)));}
    public JSONObject verify(JSONObject value)throws Exception{String raw=value.getString("payload");if(!ParentStore.equal(mac(raw),value.getString("mac")))throw new SecurityException();return new JSONObject(raw);}
    public JSONObject sign(String purpose,JSONObject data,int seconds)throws Exception{long now=System.currentTimeMillis()/1000;String raw=new JSONObject().put("schema_version",1).put("purpose",purpose).put("device_id",device).put("issued_at_epoch",now).put("expires_at_epoch",now+seconds).put("data",data).toString();return new JSONObject().put("payload",raw).put("mac",mac(raw));}
  }
  JSONObject controlEnvelope(DeviceControlStore c,String purpose,JSONObject data,int seconds)throws Exception{
    return c.auth.sign(purpose,data,seconds);
  }
  DeviceControlStore readyControl()throws Exception{
    android.provider.Settings.Global.putInt(activity.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,2);
    DeviceControlStore c=new DeviceControlStore(activity,new ControlAuth());ParentStore.write(new File(c.root,"device-control-heartbeat.json"),controlEnvelope(c,"device_control_heartbeat",new JSONObject().put("ready",true).put("boot_count",2),5).toString());return c;
  }
  @Test public void pairedControlNeverOffersLoadActivationAndRejectsAnExpiredWorker()throws Exception{
    DeviceControlStore c=readyControl();
    try{c.begin(CommandParser.parse("Gewicht einschalten"),"");Assert.fail();}catch(SecurityException expected){}
    ParentStore.write(new File(c.root,"device-control-heartbeat.json"),controlEnvelope(c,"device_control_heartbeat",new JSONObject().put("ready",true).put("boot_count",2),-1).toString());
    Assert.assertTrue(c.begin(CommandParser.parse("Bildschirm drehen"),"").contains("nicht verbunden"));Assert.assertEquals("",c.pending);
  }
  @Test public void controlResultMustMatchSessionAndPendingRequestAndCannotBeReplayed()throws Exception{
    DeviceControlStore c=readyControl();c.begin(CommandParser.parse("Bildschirm drehen"),"Bildschirm drehen");String id=c.pending;
    c.begin(CommandParser.parse("Bildschirm drehen"),"nochmals");Assert.assertEquals(id,c.pending);
    JSONObject row=new JSONObject().put("request_id",id).put("session_id",UUID.randomUUID().toString()).put("status","completed").put("message","geprüft");
    ParentStore.write(new File(c.root,"device-control-status.json"),controlEnvelope(c,"device_control_status",row,5).toString());Assert.assertNull(c.result());Assert.assertEquals(id,c.pending);
    row.put("session_id",c.session);ParentStore.write(new File(c.root,"device-control-status.json"),controlEnvelope(c,"device_control_status",row,5).toString());Assert.assertEquals("geprüft",c.result());Assert.assertEquals("",c.pending);Assert.assertNull(c.result());
  }
  @Test public void rotatedRequestsAreShortLivedAndProcessRestartUsesANewSession()throws Exception{
    DeviceControlStore c=readyControl();c.begin(CommandParser.parse("Bildschirm drehen"),"");JSONObject envelope=new JSONObject(ParentStore.read(new File(c.root,"device-control-request.json")));JSONObject claim=c.auth.verify(envelope);
    Assert.assertEquals("device_control_request",claim.getString("purpose"));Assert.assertEquals("rotate",claim.getJSONObject("data").getString("action"));Assert.assertEquals(15,claim.getLong("expires_at_epoch")-claim.getLong("issued_at_epoch"));
    DeviceControlStore restarted=new DeviceControlStore(activity,c.auth);Assert.assertNotEquals(c.session,restarted.session);Assert.assertEquals("",restarted.pending);Assert.assertNull(restarted.result());
  }

}
