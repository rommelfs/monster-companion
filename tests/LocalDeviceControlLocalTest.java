package de.monstercompanion.app;
import android.os.SystemClock;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.util.*;

/** Production local weight pipeline, fake transport only. No hardware/network. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LocalDeviceControlLocalTest {
  static JSONObject state(double current)throws Exception{
    JSONArray rows=new JSONArray();for(int i=-4;i<=4;i++)rows.put(new JSONArray().put(current+i).put(new JSONArray().put(50+(i+4)*100).put(1500).put(150+(i+4)*100).put(1700)));
    return new JSONObject().put("package","com.speediance.faraday").put("load_off",true).put("unit","kg").put("current_kg",current).put("bounds",new JSONArray("[50,1500,950,1700]")).put("values",rows);
  }
  static JSONObject identity(long id)throws Exception{return new JSONObject().put("profile_id",String.format(java.util.Locale.ROOT,"00000000-0000-0000-0000-%012d",id)).put("server_type",1).put("app_user_id",id);}
  static class Fake extends LocalDeviceControl {
    final Queue<JSONObject> states=new LinkedList<>(),identities=new LinkedList<>();int motions,focusCalls;boolean brokenRunner,brokenFocus,missingAfter;String nativeReject="";
    Fake()throws Exception{super(RuntimeEnvironment.getApplication());deadline=SystemClock.elapsedRealtime()+20000;ParentStore.write(journal,"{}");}
    JSONObject next(Queue<JSONObject> q)throws Exception{if(q.isEmpty())throw new IOException("No fresh fixture");return q.remove();}
    @Override JSONObject profile()throws Exception{throw new AssertionError("No external current-profile lookup on fast path");}
    @Override JSONArray mappedProfiles()throws Exception{return new JSONArray().put(identity(101)).put(identity(102));}
    @Override JSONObject snapshot()throws Exception{if(missingAfter&&motions>0)throw new IOException("Readback missing");return next(states);}
    @Override void focus()throws Exception{live();focusCalls++;if(brokenFocus)throw new IOException("Native focus missing");}
    @Override String nativeAgent()throws Exception{if(brokenRunner)throw new IOException("Agent unavailable");return "/own/agent.so";}
    @Override String nativePid(){return "12345";}
    @Override JSONObject nativeSet(String agent,String pid,String options,String id)throws Exception{
      String[] parts=options.split("\\|",-1);double expected=Double.parseDouble(parts[3]),target=Double.parseDouble(parts[4]);
      JSONObject r=new JSONObject().put("request_id",id).put("action_issued",false);
      if(!nativeReject.isEmpty())return r.put("phase","rejected").put("reason",nativeReject);
      focus();JSONObject initial=next(identities);LocalControlRules.plan(next(states),expected,expected);
      focus();if(!LocalControlRules.sameProfile(initial,next(identities)))return r.put("phase","rejected").put("reason","profile_changed");
      if(expected!=target)motions++;
      focus();if(!LocalControlRules.sameProfile(initial,next(identities)))return r.put("phase","unconfirmed").put("action_issued",expected!=target).put("reason","profile_changed");
      return r.put("profile_id",initial.getString("profile_id")).put("phase",expected==target?"preview":"confirmed").put("before_kg",expected).put("target_kg",target).put("after_kg",target).put("load_off",true).put("action_issued",expected!=target);
    }
  }
  Fake ready()throws Exception{Fake f=new Fake();f.states.add(state(16));f.states.add(state(16));f.states.add(state(15));for(int i=0;i<3;i++)f.identities.add(identity(101));return f;}
  CommandParser.Command command(){return CommandParser.parse("Gewicht auf fünfzehn Kilo");}
  interface Check{void run()throws Exception;}
  void rejects(Check check)throws Exception{try{check.run();Assert.fail("Expected rejection");}catch(IllegalArgumentException|SecurityException|IOException expected){}}
  @Test public void successfulWeightIsReadBack()throws Exception{Fake f=ready();Assert.assertTrue(f.weight(command()).contains("zurückgelesen"));Assert.assertEquals(1,f.motions);Assert.assertTrue(f.focusCalls>=3);}
  @Test public void profileSwitchBeforeMotionRejects()throws Exception{Fake f=ready();f.identities.clear();f.identities.add(identity(101));f.identities.add(identity(102));rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void sameIdDifferentRegionRejects()throws Exception{Fake f=ready();f.identities.clear();f.identities.add(identity(101));f.identities.add(identity(101).put("server_type",2));rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void secondReadMustStillShowExpectedWeight()throws Exception{Fake f=ready();f.states.clear();f.states.add(state(16));f.states.add(state(17));rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void loadMustRemainOffBeforeMotion()throws Exception{Fake f=ready();f.states.clear();f.states.add(state(16));f.states.add(state(16).put("load_off",false));rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void missingReadbackNeverRetries()throws Exception{Fake f=ready();f.missingAfter=true;rejects(()->f.weight(command()));Assert.assertEquals(1,f.motions);Assert.assertTrue(f.inputStarted);}
  @Test public void wrongReadbackNeverRetries()throws Exception{Fake f=ready();f.states.clear();f.states.add(state(16));f.states.add(state(16));f.states.add(state(14));rejects(()->f.weight(command()));Assert.assertEquals(1,f.motions);}
  @Test public void postMotionProfileChangeIsUnconfirmed()throws Exception{Fake f=ready();f.identities.clear();f.identities.add(identity(101));f.identities.add(identity(101));f.identities.add(identity(102));rejects(()->f.weight(command()));Assert.assertEquals(1,f.motions);}
  @Test public void bundledAgentMustBeReadyBeforeMotion()throws Exception{Fake f=ready();f.brokenRunner=true;rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void focusMustBeNative()throws Exception{Fake f=ready();f.brokenFocus=true;rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void expiredRequestNeverMoves()throws Exception{Fake f=ready();f.deadline=SystemClock.elapsedRealtime()-1;rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void alreadyAtTargetDoesNotMove()throws Exception{Fake f=ready();f.states.clear();f.states.add(state(15));f.states.add(state(15));f.states.add(state(15));Assert.assertTrue(f.weight(command()).contains("zurückgelesen"));Assert.assertEquals(0,f.motions);}
  @Test public void distantTargetUsesOneAbsoluteAction()throws Exception{Fake f=ready();f.states.clear();f.states.add(state(16));f.states.add(state(16));f.states.add(state(34));Assert.assertTrue(f.weight(CommandParser.parse("Gewicht auf 34 Kilo")).contains("zurückgelesen"));Assert.assertEquals(1,f.motions);}
  @Test public void ambiguousRasterDoesNotFallBackOrRetry()throws Exception{Fake f=ready();f.nativeReject="target_index_ambiguous";rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);Assert.assertFalse(f.inputStarted);}
  @Test public void rejectedNativeProfileDoesNotFallBack()throws Exception{Fake f=ready();f.nativeReject="profile_changed";rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);Assert.assertFalse(f.inputStarted);}
  @Test public void nativeBindingMustBelongToSignedCandidates()throws Exception{
    JSONObject r=new JSONObject("{phase:'confirmed',before_kg:16,target_kg:15,after_kg:15,load_off:true,action_issued:true}");
    JSONArray rows=new JSONArray().put(identity(101));rejects(()->LocalNativeWeight.confirmedMapped(r,rows,16,15));
    r.put("profile_id",identity(102).getString("profile_id"));rejects(()->LocalNativeWeight.confirmedMapped(r,rows,16,15));
    r.put("profile_id",identity(101).getString("profile_id"));LocalNativeWeight.confirmedMapped(r,rows,16,15);
  }
  @Test public void malformedOrDuplicateCandidateMapNeverDispatches()throws Exception{
    String id=LocalNativeWeight.nonce();rejects(()->LocalNativeWeight.mappedRequest(id,new JSONArray().put(identity(101)).put(identity(101)),16,34,123));
    rejects(()->LocalNativeWeight.mappedRequest(id,new JSONArray().put(identity(101).put("profile_id","';bad")),16,34,123));
  }
  @Test public void nativeConfirmationMustMatchTargetAndOffState()throws Exception{
    JSONObject r=new JSONObject("{phase:'confirmed',before_kg:16,target_kg:15,after_kg:15,load_off:true,action_issued:true}");LocalNativeWeight.confirmed(r,16,15);
    rejects(()->LocalNativeWeight.confirmed(new JSONObject(r.toString()).put("load_off",false),16,15));
    rejects(()->LocalNativeWeight.confirmed(new JSONObject(r.toString()).put("after_kg",14),16,15));
    rejects(()->LocalNativeWeight.confirmed(new JSONObject(r.toString()).put("phase","preview"),16,15));
  }
  @Test public void missingNativeReceiptNeverRetriesOrFallsBack()throws Exception{
    Fake f=new Fake(){@Override JSONObject nativeSet(String agent,String pid,String options,String id)throws Exception{motions++;throw new IOException("Lost native reply");}};
    f.states.add(state(16));f.states.add(state(16));f.identities.add(identity(101));f.identities.add(identity(101));
    rejects(()->f.weight(command()));Assert.assertEquals(1,f.motions);Assert.assertTrue(f.inputStarted);
  }
  @Test public void replacedSpeedianceProcessCannotBeConfirmed()throws Exception{
    Fake f=new Fake(){int reads;@Override String nativePid(){return ++reads==1?"12345":"67890";}};
    f.states.add(state(16));f.states.add(state(16));f.states.add(state(15));for(int i=0;i<3;i++)f.identities.add(identity(101));
    rejects(()->f.weight(command()));Assert.assertEquals(1,f.motions);Assert.assertTrue(f.inputStarted);
  }
  @Test public void agentPathCannotContainArtOptionSeparatorOrShellText()throws Exception{
    String id=LocalNativeWeight.nonce(),options=LocalNativeWeight.request(id,identity(101),16,34,123456);
    // ART splits on the FIRST '=', even in the middle of an installation path.
    rejects(()->LocalNativeWeight.dispatch("/data/app/~~padded==/own/lib/arm64/libmonster_weight_bridge.so","123",options,id));
    rejects(()->LocalNativeWeight.dispatch("/data/local/tmp/monster-companion-weight-';id;.so","123",options,id));
  }
  @Test public void nativeRequestAndReceiptAreBoundToUniqueNonce()throws Exception{
    String id=LocalNativeWeight.nonce();Assert.assertTrue(LocalNativeWeight.request(id,identity(101),16,34,123456).startsWith("set-semantic31502|"+id+"|101|1|16.0|34.0|"));
    rejects(()->LocalNativeWeight.request("x'|bad",identity(101),16,34,123456));
    Assert.assertNull(LocalNativeWeight.find("I MCNativeWeight: {\"request_id\":\"other\",\"phase\":\"confirmed\"}",id));
    String line="I MCNativeWeight: {\"request_id\":\""+id+"\",\"phase\":\"confirmed\"}";
    Assert.assertNotNull(LocalNativeWeight.find(line,id));rejects(()->LocalNativeWeight.find(line+"\n"+line,id));
  }
  @Test public void loadAndTrainingActionsNotInLocalAllowlist()throws Exception{Fake f=ready();Assert.assertTrue(f.execute(CommandParser.parse("Gewicht einschalten")).contains("nicht erlaubt"));Assert.assertEquals(0,f.motions);}
  @Test public void unitAndPackageMustMatch()throws Exception{rejects(()->LocalControlRules.plan(state(16).put("unit","lb"),16,15));rejects(()->LocalControlRules.plan(state(16).put("package","other"),16,15));}
  @Test public void explicitOffRequired()throws Exception{rejects(()->LocalControlRules.plan(state(16).put("load_off",false),16,15));rejects(()->LocalControlRules.plan(state(16).put("error","stale"),16,15));}
  @Test public void targetMustBeVisible()throws Exception{rejects(()->LocalControlRules.plan(state(16),16,30));}
  @Test public void rejectMalformedAndOverlappingBounds()throws Exception{JSONObject s=state(16);s.getJSONArray("values").getJSONArray(1).put(1,new JSONArray("[40,1500,200,1700]"));rejects(()->LocalControlRules.plan(s,16,15));}
  @Test public void selectedValueMustMatchReportedWeight()throws Exception{rejects(()->LocalControlRules.plan(state(16).put("current_kg",17),17,15));}
  @Test public void rejectUnsafeOrAmbiguousNumbers()throws Exception{for(double n:new double[]{Double.NaN,Double.POSITIVE_INFINITY,-1,0,110.5,16.3})rejects(()->LocalControlRules.kg(n));}
  @Test public void restoresAllDisplaySettings()throws Exception{JSONObject s=new JSONObject("{user:'free',fixed:'default',rotation:0,auto_setting:1,user_setting:0}");LocalDeviceControl.validDisplay(s);Assert.assertTrue(LocalDeviceControl.sameDisplay(s,new JSONObject(s.toString())));Assert.assertFalse(LocalDeviceControl.sameDisplay(s,new JSONObject(s.toString()).put("auto_setting",0)));rejects(()->LocalDeviceControl.validDisplay(new JSONObject(s.toString()).put("fixed","arbitrary command")));}
  @Test public void interruptedRotationCanRestoreItsOwnPartialChange()throws Exception{JSONObject original=new JSONObject("{user:'free',fixed:'default',rotation:0,auto_setting:1,user_setting:0}");JSONObject saved=new JSONObject().put("original",original).put("target",2);JSONObject partial=new JSONObject("{user:'lock 2',fixed:'default',rotation:0,auto_setting:0,user_setting:2}");Assert.assertTrue(LocalDeviceControl.interruptedRotation(saved,partial));Assert.assertFalse(LocalDeviceControl.interruptedRotation(saved,original));}
  @Test public void interruptedRotationDoesNotOverwriteUnrelatedChanges()throws Exception{JSONObject saved=new JSONObject("{original:{user:'free',fixed:'default',rotation:0,auto_setting:1,user_setting:0},target:2}");JSONObject other=new JSONObject("{user:'lock 0',fixed:'disabled',rotation:0,auto_setting:0,user_setting:0}");rejects(()->LocalDeviceControl.interruptedRotation(saved,other));}
  static class LatchedDisplay extends LocalDeviceControl {
    JSONObject state=new JSONObject("{user:'lock 2',fixed:'enabled',rotation:2,auto_setting:0,user_setting:2}");boolean seeded;
    LatchedDisplay()throws Exception{super(RuntimeEnvironment.getApplication());}
    @Override JSONObject display()throws Exception{return new JSONObject(state.toString());}
    @Override void screen(String command)throws Exception{
      if(command.startsWith("wm user-rotation lock ")){int n=Integer.parseInt(command.substring(command.length()-1));state.put("user","lock "+n).put("user_setting",n).put("auto_setting",0);if(state.getString("fixed").equals("enabled")){state.put("rotation",n);seeded=true;}}
      else if(command.equals("wm user-rotation free"))state.put("user","free").put("auto_setting",1);
      else if(command.startsWith("wm fixed-to-user-rotation ")){String fixed=command.substring("wm fixed-to-user-rotation ".length());state.put("fixed",fixed);if(fixed.equals("enabled")&&state.getString("user").startsWith("lock ")){state.put("rotation",state.getInt("user_setting"));seeded=true;}}
      else if(command.startsWith("settings put system user_rotation "))state.put("user_setting",Integer.parseInt(command.substring(command.length()-1)));
      else if(command.startsWith("settings put system accelerometer_rotation "))state.put("auto_setting",Integer.parseInt(command.substring(command.length()-1)));
      else throw new AssertionError("Unexpected display command");
    }
  }
  @Test public void restoresLatchedHomeDisplayBeforeReleasingPolicies()throws Exception{LatchedDisplay f=new LatchedDisplay();JSONObject original=new JSONObject("{user:'free',fixed:'default',rotation:0,auto_setting:1,user_setting:0}");f.restore(original);Assert.assertTrue(f.seeded);Assert.assertTrue(LocalDeviceControl.sameDisplay(original,f.display()));}
  @Test public void bootRequiresPermissionsAndCanBeDisabled()throws Exception{
    android.content.Context c=RuntimeEnvironment.getApplication();c.getSharedPreferences("overlay",0).edit().putBoolean("autostart",false).commit();
    new BootReceiver().onReceive(c,new android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED));Assert.assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
    c.getSharedPreferences("overlay",0).edit().putBoolean("autostart",true).commit();new BootReceiver().onReceive(c,new android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED));Assert.assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
  }
  @Test public void bootStartsOnlyOwnBootstrapNotACommand()throws Exception{
    android.content.Context c=RuntimeEnvironment.getApplication();org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
    c.getSharedPreferences("overlay",0).edit().putBoolean("autostart",true).commit();BootReceiver receiver=new BootReceiver();receiver.onReceive(c,new android.content.Intent("other"));Assert.assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
    receiver.onReceive(c,new android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED));android.content.Intent start=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();Assert.assertNotNull(start);Assert.assertEquals(BootStartActivity.class.getName(),start.getComponent().getClassName());Assert.assertNull(start.getExtras());Assert.assertTrue((start.getFlags()&android.content.Intent.FLAG_ACTIVITY_NEW_TASK)!=0);
  }
}
