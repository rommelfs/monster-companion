package de.monstercompanion.app;
import android.os.SystemClock;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.util.*;

/** Historical display-only pipeline fixtures plus current incident gates. No motor-state proof. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LocalDeviceControlLocalTest {
  @Test public void guidedReadbackBindsTheActualSetAndPerSideWeight()throws Exception{
    TrainingControls.Element set=new TrainingControls.Element("Doppelgriff-Bankdrücken\n1\n / \n4\n Sätze",true,true,true,false,0,0);
    TrainingControls.Element unit=new TrainingControls.Element("0\n12\nEinseitiges Gewicht (kg)",true,true,false,false,0,0);
    JSONObject slot=GuidedWeightUi.active(java.util.Arrays.asList(set,unit)).put("window_id",42);
    Assert.assertEquals("per_side",slot.getString("side"));
    Assert.assertEquals(1,slot.getInt("set"));
    TrainingControls.Element row = new TrainingControls.Element("1.\n14 kg\n × 0/12 wiederholung(en)",true,true,true,false,0,0);
    Assert.assertTrue(GuidedWeightUi.hasSetRows(java.util.Arrays.asList(set,unit,row)));
    Assert.assertFalse(GuidedWeightUi.hasSetRows(java.util.Arrays.asList(set,unit)));
    TrainingControls.Element combined = new TrainingControls.Element("Beidseitiges Gewicht (kg)",true,true,false,false,0,0);
    Assert.assertEquals(GuidedWeightUi.COMBINED,GuidedWeightUi.active(Arrays.asList(set,combined)).getString("side"));
    Assert.assertNull(GuidedWeightUi.active(Arrays.asList(set,unit,combined)));
    Assert.assertFalse(GuidedWeightUi.sameSlot(slot,new JSONObject(slot.toString()).put("set",2)));
    Assert.assertFalse(GuidedWeightUi.sameSlot(slot,new JSONObject(slot.toString()).put("side","left")));
    Assert.assertNull(GuidedWeightUi.active(java.util.Arrays.asList(set,unit,unit)));
  }
  @Test public void guidedWeightBatchesOnlyConsecutiveVisibleTicks()throws Exception{
    JSONObject wheel=new JSONObject("{\"current_kg\":12,\"guided\":{\"side\":\"per_side\"},\"bounds\":[36,1578,1044,1752],\"values\":[[9,[36,1578,148,1752]],[9.5,[148,1578,260,1752]],[10,[260,1578,372,1752]],[11,[372,1578,484,1752]],[12,[484,1578,596,1752]],[13,[596,1578,708,1752]],[14,[708,1578,820,1752]]]}");
    LocalControlRules.Plan lower=GuidedWeightUi.gesture(wheel,12,9);
    Assert.assertEquals(9,lower.target,0);
    Assert.assertEquals(988,lower.end);
    LocalControlRules.Plan higher=GuidedWeightUi.gesture(wheel,12,14);
    Assert.assertEquals(14,higher.target,0);
    Assert.assertEquals(316,higher.end);
    Assert.assertThrows(IllegalArgumentException.class,()->GuidedWeightUi.gesture(wheel,12,12.5));
    Assert.assertThrows(IllegalArgumentException.class,()->GuidedWeightUi.gesture(wheel,11,10));
    wheel.getJSONArray("values").getJSONArray(5).put(0,14);
    Assert.assertThrows(IllegalArgumentException.class,()->GuidedWeightUi.gesture(wheel,12,15));
  }
  @Test public void guidedLoadActivationRequiresTheSameSlotSideAndRiverpodWeight()throws Exception{
    JSONObject slot=new JSONObject()
        .put("exercise","Langhantelrudern").put("set",1).put("set_count",4)
        .put("side",GuidedWeightUi.COMBINED).put("window_id",42);
    JSONObject view=state(55).put("guided",new JSONObject(slot.toString()));
    GuidedWeightUi.requireLoadActivation(view,slot,55);
    rejects(()->GuidedWeightUi.requireLoadActivation(view,slot,92));
    rejects(()->GuidedWeightUi.requireLoadActivation(view,new JSONObject(slot.toString()).put("set",2),55));
    rejects(()->GuidedWeightUi.requireLoadActivation(view,new JSONObject(slot.toString()).put("side",GuidedWeightUi.PER_SIDE),55));
    rejects(()->GuidedWeightUi.requireLoadActivation(view.put("load_off",false),slot,55));
  }
  @Test public void guidedFullRangeDragRequiresTheMeasuredGrid()throws Exception{
    for (double[] pair : new double[][]{{7,34,3360},{34,7,-3360},{3.5,34,4144},{34,3.5,-4144},{7,50,5152},{50,7,-5152}}) {
      JSONObject wheel=guidedWheel(pair[0],GuidedWeightUi.PER_SIDE);
      LocalControlRules.Plan plan=GuidedWeightUi.gesture(wheel,pair[0],pair[1]);
      Assert.assertTrue(plan.extended);
      Assert.assertEquals(pair[1],plan.target,0);
      Assert.assertEquals(pair[2],plan.x-plan.end,0);
    }
    JSONObject wheel=guidedWheel(34,GuidedWeightUi.PER_SIDE);
    wheel.getJSONArray("values").getJSONArray(8).put(1,new JSONArray("[933,1578,1044,1752]"));
    LocalControlRules.Plan fallback=GuidedWeightUi.gesture(wheel,34,7);
    Assert.assertFalse(fallback.extended);
    Assert.assertEquals(30,fallback.target,0);
    Assert.assertFalse(LocalControlRules.weightGesture(speedianceWheel(7,5),12,7,34).extended);
    rejects(()->GuidedWeightUi.gesture(guidedWheel(7,GuidedWeightUi.PER_SIDE),7,3));
    rejects(()->GuidedWeightUi.gesture(guidedWheel(7,GuidedWeightUi.PER_SIDE),7,100));
    for(double[] pair : new double[][]{{7,100},{100,7}}){
      LocalControlRules.Plan plan=GuidedWeightUi.gesture(guidedWheel(pair[0],GuidedWeightUi.COMBINED),pair[0],pair[1]);
      Assert.assertTrue(plan.extended);
      Assert.assertEquals(10752,Math.abs(plan.x-plan.end));
    }
  }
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
  @Test public void incidentGateBlocksWeightBeforeAnyTransportOrCachedSuccess()throws Exception {
    Fake f=ready();String message=f.execute(CommandParser.parse("Gewicht auf zehn Kilo"));Assert.assertEquals(WeightControlSafety.message(),message);Assert.assertEquals(0,f.motions);Assert.assertEquals(0,f.focusCalls);Assert.assertEquals(3,f.states.size());
    CommandParser.Command relative=CommandParser.parse("Erhöhe Gewicht um fünf Kilo");
    Assert.assertEquals("weight_adjust",relative.action);
    Assert.assertTrue(f.execute(relative).contains("Sprachsteuerung im Overlay"));
    Assert.assertTrue(TrainingAccessibilityService.execute(relative).contains("lokalen Adapter"));
    Assert.assertEquals(0,f.motions);Assert.assertEquals(0,f.focusCalls);Assert.assertEquals(3,f.states.size());
  }
  @Test public void incidentGateBlocksActivationEvenWithNoAccessibilityService(){Assert.assertEquals(WeightControlSafety.message(),TrainingAccessibilityService.execute(CommandParser.parse("Gewicht einschalten")));}
  @Test public void incidentGateKeepsOffMediaAndRotationAvailable(){for(String action:new String[]{"load_off","rotate","pause","play","skip_rest","weight_adjust"})Assert.assertFalse(WeightControlSafety.blocked(action));Assert.assertTrue(WeightControlSafety.blocked("weight_set"));Assert.assertTrue(WeightControlSafety.blocked("load_on"));}
  @Test public void loadActivationDoesNotInterruptABusyOverlay()throws Exception {
    final java.util.List<String> notices=new java.util.ArrayList<>();
    OverlayService overlay=new OverlayService(){
      @Override void showStatus(String s,boolean transientMessage){notices.add(s);}
    };
    try{
      overlay.busy=true;
      String phrase="Gewicht einschalten";
      overlay.execute(CommandParser.parse(phrase),phrase,1);
      Assert.assertEquals(Collections.singletonList("Vorheriger Trainingsbefehl wird noch verarbeitet · bitte kurz warten"),notices);
      Assert.assertFalse(overlay.stopAfterAction);Assert.assertNull(overlay.deviceControl);Assert.assertTrue(overlay.busy);
    }finally{overlay.commands.shutdownNow();overlay.main.removeCallbacksAndMessages(null);}
  }
  @Test public void overlayDispatchesLoadOnOnlyToTheGuardedAdapter()throws Exception{
    java.util.concurrent.BlockingQueue<String> results=new java.util.concurrent.LinkedBlockingQueue<>();
    OverlayService overlay=new OverlayService(){
      @Override void commandStatus(CommandParser.Command command,String outcome,long at){results.add(command.action+":"+outcome);}
      @Override void showStatus(String s,boolean transientMessage){}
      @Override void updateMic(){}
      @Override void ui(Runnable r){r.run();}
    };
    try{
      overlay.deviceControl=new Fake(){
        @Override String activateLoad(java.util.function.BooleanSupplier permitted){
          Assert.assertTrue(permitted.getAsBoolean());
          overlay.stopAfterAction=true;
          Assert.assertFalse(permitted.getAsBoolean());
          overlay.stopAfterAction=false;
          return "Geschützter Adapter";
        }
        @Override String execute(CommandParser.Command command){throw new AssertionError("Legacy executor must not receive load_on");}
      };
      String phrase="Schalte bitte die Last ein";
      overlay.execute(CommandParser.parse(phrase),phrase,1);
      Assert.assertEquals("load_on:Geschützter Adapter",results.poll(2,java.util.concurrent.TimeUnit.SECONDS));
      Assert.assertTrue(results.isEmpty());
    }finally{overlay.commands.shutdownNow();overlay.main.removeCallbacksAndMessages(null);}
  }
  @Test public void loadActivationNeedsMatchingMainWeightAndLastOffInTheSameWindow()throws Exception{
    JSONObject state=state(10).put("standard_main_ready",true).put("window_id",4);
    LocalControlRules.requireLoadActivationWeight(state,4,10);
    rejects(()->LocalControlRules.requireLoadActivationWeight(state,4,92));
    rejects(()->LocalControlRules.requireLoadActivationWeight(state,5,10));
    state.put("load_off",false);
    rejects(()->LocalControlRules.requireLoadActivationWeight(state,4,10));
  }
  @Test public void overlayDispatchesRelativeAndAbsoluteWeightsToTheSameWheelPath()throws Exception{
    java.util.concurrent.Semaphore completed=new java.util.concurrent.Semaphore(0);
    java.util.concurrent.BlockingQueue<CommandParser.Command> commands=new java.util.concurrent.LinkedBlockingQueue<>();
    OverlayService overlay=new OverlayService(){
      @Override void commandStatus(CommandParser.Command command,String outcome,long at){
        if(outcome.equals("App-Wert bestätigt"))completed.release();
      }
      @Override void showStatus(String s,boolean transientMessage){}
      @Override void updateMic(){}
      @Override void ui(Runnable r){r.run();}
    };
    try{
      overlay.deviceControl=new Fake(){
        @Override String adjustWeight(CommandParser.Command command,java.util.function.BooleanSupplier permitted){
          Assert.assertTrue(permitted.getAsBoolean());
          commands.add(command);
          return "App-Wert bestätigt";
        }
      };
      for(String phrase:new String[]{"Erhöhe das Gewicht um fünf Kilo","Senke das Gewicht um zwei komma fünf Kilo","Gewicht auf 34 Kilo"}){
        overlay.execute(CommandParser.parse(phrase),phrase,1);
        Assert.assertTrue(completed.tryAcquire(2,java.util.concurrent.TimeUnit.SECONDS));
      }
      Assert.assertEquals(Double.valueOf(5),commands.remove().deltaKilograms);
      Assert.assertEquals(Double.valueOf(-2.5),commands.remove().deltaKilograms);
      CommandParser.Command absolute=commands.remove();
      Assert.assertEquals("weight_set",absolute.action);
      Assert.assertEquals(Double.valueOf(34),absolute.kilograms);
      Assert.assertNull(absolute.deltaKilograms);
    }finally{overlay.commands.shutdownNow();overlay.main.removeCallbacksAndMessages(null);}
  }
  @Test public void regressionDisplayedTenCannotConfirmStoredNinetyTwo()throws Exception {
    JSONObject receipt=new JSONObject("{phase:'confirmed',before_kg:92,target_kg:10,after_kg:10,load_off:true,action_issued:true,app_configuration_kg:92,controller_setpoint_kg:92}");
    rejects(()->LocalNativeWeight.confirmed(receipt,92,10));
  }
  @Test public void regressionMatchingWheelWithoutConfigurationAndControllerProofIsNotSuccess()throws Exception {
    JSONObject receipt=new JSONObject("{phase:'confirmed',before_kg:92,target_kg:10,after_kg:10,load_off:true,action_issued:true}");
    rejects(()->LocalNativeWeight.confirmed(receipt,92,10));
  }
  @Test public void regressionAlreadyDisplayedTenCannotProveNextActivationIsTen()throws Exception {
    JSONObject receipt=new JSONObject("{phase:'preview',before_kg:10,target_kg:10,after_kg:10,load_off:true,action_issued:false}");
    rejects(()->LocalNativeWeight.confirmed(receipt,10,10));
  }
  @Test public void historicalDisplayReceiptDoesNotEstablishCommittedLoad()throws Exception{Fake f=ready();rejects(()->f.weight(command()));Assert.assertEquals(1,f.motions);Assert.assertTrue(f.focusCalls>=3);}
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
  @Test public void alreadyAtTargetDoesNotMoveOrClaimCommittedWeight()throws Exception{Fake f=ready();f.states.clear();f.states.add(state(15));f.states.add(state(15));f.states.add(state(15));rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);}
  @Test public void distantTargetDisplayReceiptCannotBecomeSuccessfulWeightCommand()throws Exception{Fake f=ready();f.states.clear();f.states.add(state(16));f.states.add(state(16));f.states.add(state(34));rejects(()->f.weight(CommandParser.parse("Gewicht auf 34 Kilo")));Assert.assertEquals(1,f.motions);}
  @Test public void ambiguousRasterDoesNotFallBackOrRetry()throws Exception{Fake f=ready();f.nativeReject="target_index_ambiguous";rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);Assert.assertFalse(f.inputStarted);}
  @Test public void rejectedNativeProfileDoesNotFallBack()throws Exception{Fake f=ready();f.nativeReject="profile_changed";rejects(()->f.weight(command()));Assert.assertEquals(0,f.motions);Assert.assertFalse(f.inputStarted);}
  @Test public void combinedIdentityPidStillRejectsRootAndAmbiguousProcesses()throws Exception{
    Assert.assertEquals("12345",LocalNativeWeight.identityPid("2000\n12345\n"));
    rejects(()->LocalNativeWeight.identityPid("0\n12345"));rejects(()->LocalNativeWeight.identityPid("2000\n12345 67890"));rejects(()->LocalNativeWeight.identityPid("2000\n"));rejects(()->LocalNativeWeight.identityPid("10118\n12345"));
  }
  @Test public void localIntegrityHashIsFreshForEveryRead()throws Exception{
    File f=new File(RuntimeEnvironment.getApplication().getFilesDir(),"hash-check.so");ParentStore.write(f,"first");String first=LocalNativeWeight.fileHash(f);ParentStore.write(f,"changed");Assert.assertNotEquals(first,LocalNativeWeight.fileHash(f));
  }
  @Test public void matchingProfileCannotUpgradeWheelReceiptToCommittedWeight()throws Exception{
    JSONObject r=new JSONObject("{phase:'confirmed',before_kg:16,target_kg:15,after_kg:15,load_off:true,action_issued:true}");
    JSONArray rows=new JSONArray().put(identity(101));rejects(()->LocalNativeWeight.confirmedMapped(r,rows,16,15));
    r.put("profile_id",identity(102).getString("profile_id"));rejects(()->LocalNativeWeight.confirmedMapped(r,rows,16,15));
    r.put("profile_id",identity(101).getString("profile_id"));rejects(()->LocalNativeWeight.confirmedMapped(r,rows,16,15));
  }
  @Test public void malformedOrDuplicateCandidateMapNeverDispatches()throws Exception{
    String id=LocalNativeWeight.nonce();rejects(()->LocalNativeWeight.mappedRequest(id,new JSONArray().put(identity(101)).put(identity(101)),16,34,123));
    rejects(()->LocalNativeWeight.mappedRequest(id,new JSONArray().put(identity(101).put("profile_id","';bad")),16,34,123));
  }
  @Test public void matchingTargetAndOffStateStillDoNotProveCommittedWeight()throws Exception{
    JSONObject r=new JSONObject("{phase:'confirmed',before_kg:16,target_kg:15,after_kg:15,load_off:true,action_issued:true}");rejects(()->LocalNativeWeight.confirmed(r,16,15));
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
  @Test public void loadAndTrainingActionsNotInLocalAllowlist()throws Exception{Fake f=ready();Assert.assertTrue(f.execute(CommandParser.parse("Gewicht einschalten")).contains("gesperrt"));Assert.assertEquals(0,f.motions);}
  @Test public void unitAndPackageMustMatch()throws Exception{rejects(()->LocalControlRules.plan(state(16).put("unit","lb"),16,15));rejects(()->LocalControlRules.plan(state(16).put("package","other"),16,15));}
  @Test public void explicitOffRequired()throws Exception{rejects(()->LocalControlRules.plan(state(16).put("load_off",false),16,15));rejects(()->LocalControlRules.plan(state(16).put("error","stale"),16,15));}
  @Test public void relativeGestureRequiresTheSameIdleWindowAndWeight()throws Exception{
    JSONObject view=state(24).put("window_id",12).put("standard_main_ready",true);
    rejects(()->LocalControlRules.directGesture(view,13,24,29));
    rejects(()->LocalControlRules.directGesture(view,12,25,30));
    rejects(()->LocalControlRules.directGesture(new JSONObject(view.toString()).put("load_off",false),12,24,29));
    rejects(()->LocalControlRules.directGesture(new JSONObject(view.toString()).put("standard_main_ready",false),12,24,29));
  }
  @Test public void directGestureUsesUniformGridAndOneBoundedStrokeInEitherDirection()throws Exception{
    JSONObject view=state(34).put("window_id",12).put("standard_main_ready",true);
    LocalControlRules.Plan up=LocalControlRules.directGesture(view,12,34,39);
    LocalControlRules.Plan down=LocalControlRules.directGesture(view,12,34,29);
    LocalControlRules.Plan shortStroke=LocalControlRules.directGesture(view,12,34,33);
    Assert.assertEquals(500,up.x-up.end);
    Assert.assertEquals(39,up.target,0);
    Assert.assertEquals(500,down.end-down.x);
    Assert.assertEquals(29,down.target,0);
    Assert.assertEquals(100,shortStroke.end-shortStroke.x);
    Assert.assertEquals(800,LocalControlRules.directGesture(view,12,34,42).x
        -LocalControlRules.directGesture(view,12,34,42).end);
    rejects(()->LocalControlRules.directGesture(view,12,34,43));
    rejects(()->LocalControlRules.directGesture(view,12,34,35.5));
    Assert.assertTrue(LocalControlRules.allowedReadback(36,34,39));
    Assert.assertFalse(LocalControlRules.allowedReadback(40,34,39));
    Assert.assertTrue(LocalControlRules.allowedReadback(32,34,29));
    Assert.assertFalse(LocalControlRules.allowedReadback(92,34,29));
  }
  @Test public void absoluteTargetAlreadySetRequiresMatchingWheelAndProducesNoMotion()throws Exception{
    JSONObject view=state(34).put("window_id",12).put("standard_main_ready",true);
    LocalControlRules.Plan unchanged=LocalControlRules.directGesture(view,12,34,34);
    Assert.assertEquals(34,unchanged.target,0);
    Assert.assertEquals(unchanged.x,unchanged.end);
    rejects(()->LocalControlRules.directGesture(view,12,92,34));
    JSONObject high=state(92).put("window_id",12).put("standard_main_ready",true);
    rejects(()->LocalControlRules.directGesture(high,12,92,34));
    rejects(()->LocalControlRules.directGesture(view.put("current_kg",33),12,34,34));
  }
  @Test public void observedHalfKiloTicksWorkAcrossTenKg()throws Exception{
    JSONObject view=state(9.5).put("window_id",12).put("standard_main_ready",true);
    JSONArray rows=view.getJSONArray("values");
    double[] numbers={7.5,8,8.5,9,9.5,10,11,12,13};
    for(int i=0;i<numbers.length;i++)rows.getJSONArray(i).put(0,numbers[i]);
    LocalControlRules.Plan up=LocalControlRules.directGesture(view,12,9.5,11);
    LocalControlRules.Plan down=LocalControlRules.directGesture(view,12,9.5,9);
    Assert.assertEquals(200,up.x-up.end);
    Assert.assertEquals(100,down.end-down.x);
    Assert.assertTrue(LocalControlRules.allowedReadback(9.5,11,9));
    Assert.assertFalse(LocalControlRules.allowedReadback(10.5,11,9));
    rows.getJSONArray(5).put(1,new JSONArray("[551,1500,650,1700]"));
    rejects(()->LocalControlRules.directGesture(view,12,9.5,11));
  }
  private JSONObject speedianceWheel(double current,double minimum)throws Exception{
    return speedianceWheel(current,minimum,100);
  }
  private JSONObject guidedWheel(double current,String side)throws Exception{
    double minimum=GuidedWeightUi.PER_SIDE.equals(side)?3.5:7;
    return speedianceWheel(current,minimum,GuidedWeightUi.maximumKg(side)).put("guided",new JSONObject().put("side",side));
  }
  private JSONObject speedianceWheel(double current,double minimum,double maximum)throws Exception{
    List<Double> weights=new ArrayList<>();
    for(double value=minimum;value<=maximum;value+=value<10?0.5:1)weights.add(value);
    int selected=weights.indexOf(current);
    Assert.assertTrue(selected>=0);
    JSONArray rows=new JSONArray();
    for(int tick=Math.max(0,selected-4);tick<=Math.min(weights.size()-1,selected+4);tick++){
      int left=484+(tick-selected)*112;
      rows.put(new JSONArray().put(weights.get(tick)).put(new JSONArray().put(left).put(1578).put(left+112).put(1752)));
    }
    return state(current).put("window_id",12).put("standard_main_ready",true)
        .put("bounds",new JSONArray("[36,1578,1044,1752]")).put("values",rows);
  }
  @Test public void largeJumpUsesShortPlannedStrokesAcrossTheMixedGrid()throws Exception{
    for(double start:new double[]{6,7,34}){
      double target=start<10?34:7, current=start;
      List<Double> confirmed=new ArrayList<>();
      for(int step=0;step<8&&current!=target;step++){
        LocalControlRules.Plan gesture=LocalControlRules.nextGesture(speedianceWheel(current,Math.min(start,7)),12,current,target);
        Assert.assertTrue(Math.abs(gesture.x-gesture.end)<=900);
        Assert.assertTrue(gesture.target!=current&&LocalControlRules.allowedReadback(gesture.target,current,target));
        current=gesture.target;
        confirmed.add(current);
      }
      Assert.assertEquals(target,current,0);
      Assert.assertTrue(confirmed.size()>1);
      if(start==7)Assert.assertEquals(Arrays.asList(10.0,18.0,26.0,34.0),confirmed);
    }
    rejects(()->LocalControlRules.nextGesture(speedianceWheel(7,7),12,7,6));
    rejects(()->LocalControlRules.nextGesture(speedianceWheel(34,7).put("load_off",false),12,34,7));
    rejects(()->LocalControlRules.nextGesture(speedianceWheel(9.5,7).put("current_kg",10),12,9.5,34));
    // An unobserved change from half- to whole-kilo spacing at 10 must
    // never extend the first stroke, even when it fits inside the wheel.
    rejects(()->LocalControlRules.directGesture(speedianceWheel(7,7),12,7,11));
  }
  @Test public void fullRangeDragUsesSignedRasterDistanceInBothDirections()throws Exception{
    for(double[] example:new double[][]{{7,34,3360},{34,7,-3360},{12,32,2240},{32,12,-2240},
        {7,100,10752},{100,7,-10752},{34,8.5,-3024}}){
      LocalControlRules.Plan plan=LocalControlRules.weightGesture(speedianceWheel(example[0],7),12,example[0],example[1]);
      Assert.assertTrue(plan.extended);
      Assert.assertEquals(example[1],plan.target,0);
      Assert.assertEquals(example[2],plan.x-plan.end,0);
    }
    JSONObject view=speedianceWheel(34,7);
    rejects(()->LocalControlRules.weightGesture(view,13,34,7));
    rejects(()->LocalControlRules.weightGesture(view,12,34,6));
    rejects(()->LocalControlRules.weightGesture(view,12,34,101));
    rejects(()->LocalControlRules.weightGesture(view.put("load_off",false),12,34,7));
    Assert.assertFalse(LocalControlRules.weightGesture(state(34).put("window_id",12).put("standard_main_ready",true),12,34,7).extended);
  }
  @Test public void everyTargetPairInTheMeasuredRasterFitsOneGesture()throws Exception{
    List<Double> weights=new ArrayList<>();
    for(double value=7;value<=100;value+=value<10?0.5:1)weights.add(value);
    for(int from=0;from<weights.size();from++){
      double current=weights.get(from);
      JSONObject view=speedianceWheel(current,7);
      for(int to=0;to<weights.size();to++){
        double target=weights.get(to);
        LocalControlRules.Plan plan=LocalControlRules.weightGesture(view,12,current,target);
        Assert.assertEquals(target,plan.target,0);
        Assert.assertEquals((to-from)*112,plan.x-plan.end);
      }
    }
  }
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
