package de.monstercompanion.nativebridge;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLog;
import android.os.*;
import java.time.Duration;
import com.speediance.faraday.MainActivity;
/** Executes the real bridge against own test doubles; no Android device or motor. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33,qualifiers="w720dp-h1280dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeWeightBridgeLocalTest {
 ActivityController<MainActivity> controller;MainActivity activity;MainActivity.Jni jni;
 final String profile="00000000-0000-0000-0000-000000000101";
 @Before public void setup(){controller=Robolectric.buildActivity(MainActivity.class).create().start().resume().visible();activity=controller.get();jni=activity.lastEngine.flutterJNI;identity(101,10);Shadows.shadowOf((PowerManager)activity.getSystemService(android.content.Context.POWER_SERVICE)).setIsInteractive(true);ShadowLog.clear();io.flutter.plugin.common.StandardMessageCodec.beforeEncode=null;}
 @After public void cleanup(){controller.pause().stop().destroy();}
 void identity(long user,int region){activity.getSharedPreferences("FlutterSharedPreferences",0).edit().putString("flutter.HealthUserInfo","{appUserId:"+user+"}").putString("flutter.users","[{appUserId:"+user+",serverType:"+region+",token:'synthetic-secret-never-log'}]").commit();}
 JSONObject call(double expected,double target)throws Exception{return call("10:101:"+profile,expected,target,2500);}
 JSONObject call(String map,double expected,double target,long ttl)throws Exception{
  String id=java.util.UUID.randomUUID().toString().replace("-","").substring(0,24);
  NativeWeightBridge.run(activity,"set-mapped31502|"+id+"|"+map+"|"+expected+"|"+target+"|"+(SystemClock.elapsedRealtime()+ttl));
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700));
  for(ShadowLog.LogItem l:ShadowLog.getLogsForTag("MCNativeWeight"))if(l.msg.contains(id))return new JSONObject(l.msg);
  throw new AssertionError("No response");
 }
 @Test public void mappedProbeNeverSendsAnyActionEvenForDifferentTarget()throws Exception{
  String id=java.util.UUID.randomUUID().toString().replace("-","").substring(0,24);
  NativeWeightBridge.run(activity,"probe-mapped31502|"+id+"|10:101:"+profile+"|16|34|"+(SystemClock.elapsedRealtime()+2500));
  Assert.assertEquals(0,jni.actions);JSONObject result=new JSONObject(ShadowLog.getLogsForTag("MCNativeWeight").get(0).msg);Assert.assertEquals("preview",result.getString("phase"));Assert.assertEquals(16,result.getDouble("after_kg"),0);
 }
 @Test public void farTargetChecksAndConfirmsCurrentBoundProfile()throws Exception{JSONObject r=call(16,34);Assert.assertEquals("confirmed",r.getString("phase"));Assert.assertEquals(profile,r.getString("profile_id"));Assert.assertEquals(34,r.getDouble("after_kg"),0);Assert.assertTrue(r.getBoolean("load_off"));Assert.assertEquals(1,jni.actions);}
 @Test public void unmappedCurrentUserCannotAct()throws Exception{identity(102,10);JSONObject r=call(16,34);Assert.assertEquals("profile_not_authorized",r.getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void wrongRegionCannotAct()throws Exception{identity(101,20);Assert.assertEquals("profile_not_authorized",call(16,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void visibleMotorFaultCannotAct()throws Exception{jni.bridge.fault=true;jni.bridge.render();Assert.assertEquals("motor_fault_visible",call(16,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void loadOnCannotAct()throws Exception{jni.bridge.loadOn=true;jni.bridge.render();Assert.assertEquals("load_off_not_unique",call(16,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void staleExpectedWeightCannotAct()throws Exception{Assert.assertEquals("expected_weight_changed",call(15,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void ambiguousIndexCannotAct()throws Exception{Assert.assertEquals("target_index_ambiguous",call(16,8).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void sleepingDisplayCannotAct()throws Exception{Shadows.shadowOf((PowerManager)activity.getSystemService(android.content.Context.POWER_SERVICE)).setIsInteractive(false);Assert.assertEquals("display_not_interactive",call(16,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void otherWindowFocusCannotAct()throws Exception{activity.focused=false;Assert.assertEquals("native_focus_missing",call(16,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void profileChangeImmediatelyBeforeActionCannotAct()throws Exception{io.flutter.plugin.common.StandardMessageCodec.beforeEncode=()->identity(102,10);Assert.assertEquals("profile_changed",call(16,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void loadChangeImmediatelyBeforeActionCannotAct()throws Exception{io.flutter.plugin.common.StandardMessageCodec.beforeEncode=()->{jni.bridge.loadOn=true;jni.bridge.render();};Assert.assertEquals("load_off_not_unique",call(16,34).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void duplicateCandidateCannotAct()throws Exception{String row="10:101:"+profile;Assert.assertEquals("profile_candidates_ambiguous",call(row+","+row,16,34,2500).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void profileChangeAfterActionIsUnconfirmedAndNeverRetried()throws Exception{jni.afterAction=()->identity(102,10);Assert.assertEquals("unconfirmed",call(16,34).getString("phase"));Assert.assertEquals(1,jni.actions);}
 @Test public void loadChangeAfterActionIsUnconfirmedAndNeverRetried()throws Exception{jni.afterAction=()->{jni.bridge.loadOn=true;jni.bridge.render();};Assert.assertEquals("unconfirmed",call(16,34).getString("phase"));Assert.assertEquals(1,jni.actions);}
 @Test public void expiredRequestCannotAct()throws Exception{Assert.assertEquals("expired_or_invalid_request",call("10:101:"+profile,16,34,-1).getString("reason"));Assert.assertEquals(0,jni.actions);}
 @Test public void noOpDoesNotSendActionAndDoesNotLogSecrets()throws Exception{Assert.assertEquals("preview",call(16,16).getString("phase"));Assert.assertEquals(0,jni.actions);for(ShadowLog.LogItem log:ShadowLog.getLogsForTag("MCNativeWeight"))Assert.assertFalse(log.msg.contains("synthetic-secret"));}
}
