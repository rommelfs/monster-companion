package de.monstercompanion.app;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.File;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33)
public class VoiceDeliveryLocalTest {
 @Test public void visibleMotorFaultIsNotAnOffConfirmation(){Assert.assertTrue(TrainingControls.motorFault("Der Motor befindet sich in einem gesperrten Zustand (Fehlercode 6)"));Assert.assertTrue(TrainingControls.motorFault("Motor locked (error code 6)"));Assert.assertFalse(TrainingControls.motorFault("Freies Training · 16 kg · Einschalten"));}
 @Test public void fastWeightEndpointRequiresFullTargetAndRealQuiet(){
  SpeechEndpoint e=new SpeechEndpoint(1000);e.partial("Gewicht auf 34 Kilo",1100);
  Assert.assertFalse(e.fastWeightEnd(1279,1100));Assert.assertTrue(e.fastWeightEnd(1280,1100));
  e.partial("Gewicht auf 34,5 Kilo",1250);Assert.assertFalse(e.fastWeightEnd(1280,1100));Assert.assertTrue(e.fastWeightEnd(1314,1100));
 }
 @Test public void fastEndpointNeverActivatesLoadOrAcceptsIncompleteNumber(){
  for(String text:new String[]{"Gewicht einschalten","Gewicht ausschalten","Gewicht auf 34","Gewicht auf","Gewicht nicht auf 34 Kilo","Musik abspielen"}){
   SpeechEndpoint e=new SpeechEndpoint(1000);e.partial(text,1100);Assert.assertFalse(e.fastWeightEnd(2000,1100));
  }
 }
 @Test public void stableCommandFinalizesEvenWithoutQuietPcm(){SpeechEndpoint e=new SpeechEndpoint(1000);e.partial("Musik abspielen",1100);Assert.assertFalse(e.finish(2299));Assert.assertTrue(e.finish(2300));}
 @Test public void changingTargetRestartsWait(){SpeechEndpoint e=new SpeechEndpoint(1000);e.partial("Gewicht auf dreißig Kilo",1100);e.partial("Gewicht auf vierunddreißig Kilo",2000);Assert.assertFalse(e.finish(2300));Assert.assertTrue(e.finish(3200));}
 @Test public void incompleteAndNegatedCommandsDoNotGetEarlyEndpoint(){for(String text:new String[]{"Gewicht auf","Gewicht nicht einschalten","nun"}){SpeechEndpoint e=new SpeechEndpoint(1000);e.partial(text,1100);Assert.assertFalse(e.finish(3000));Assert.assertTrue(e.finish(11000));}}
 @Test public void longNoiseSegmentResetsWithoutAnyListenerAction(){SpeechEndpoint e=new SpeechEndpoint(1000);Assert.assertTrue(e.finish(11000));e.reset(11000);Assert.assertFalse(e.finish(11001));}
 @Test public void finalTrainingResultStillRequiresConfidence()throws Exception{
  List<String> stages=new ArrayList<>(),heard=new ArrayList<>();SpeechEngine.Listener l=new SpeechEngine.Listener(){public void status(String s){}public void partial(String s){}public void done(){}public void result(String s){heard.add(s);}public void decision(String stage,CommandParser.Command c){stages.add(stage);}};
  JSONObject low=new JSONObject().put("text","Gewicht auf 34 Kilo").put("result",new JSONArray().put(new JSONObject().put("conf",.7)));
  SpeechEngine.deliver(low,l);Assert.assertTrue(heard.isEmpty());Assert.assertTrue(stages.contains("rejected_confidence"));
  stages.clear();SpeechEngine.deliver(new JSONObject(low.toString()).put("result",new JSONArray().put(new JSONObject().put("conf",.95))),l);Assert.assertEquals(1,heard.size());Assert.assertEquals(Arrays.asList("final_received","accepted_final"),stages);
 }
 @Test public void loadActivationConfidenceWasNotLowered()throws Exception{
  List<String> heard=new ArrayList<>();SpeechEngine.Listener l=new SpeechEngine.Listener(){public void status(String s){}public void partial(String s){}public void done(){}public void result(String s){heard.add(s);}};
  SpeechEngine.deliver(new JSONObject().put("text","Gewicht einschalten").put("result",new JSONArray().put(new JSONObject().put("conf",.85))),l);Assert.assertTrue(heard.isEmpty());
 }
 @Test public void spotifyPendingRequestExpiresInsteadOfBlockingForever()throws Exception{
  android.content.Context c=RuntimeEnvironment.getApplication();SpotifyControlStore store=new SpotifyControlStore(c);
  JSONObject request=new JSONObject().put("profile_id","test-profile").put("request_id","test-request").put("created_at_epoch",System.currentTimeMillis()/1000-121);
  File out=new File(store.root,"outbox.json");ParentStore.write(out,new JSONArray().put(new JSONObject().put("payload",new JSONObject().put("request",request).toString())).toString());
  Assert.assertFalse(store.localUnacknowledged("test-profile"));request.put("created_at_epoch",System.currentTimeMillis()/1000);ParentStore.write(out,new JSONArray().put(new JSONObject().put("payload",new JSONObject().put("request",request).toString())).toString());Assert.assertTrue(store.localUnacknowledged("test-profile"));
 }
 @Test public void helperAvailabilityUsesFreshnessNotJustExistingFile()throws Exception{
  android.content.Context c=RuntimeEnvironment.getApplication();SpotifyControlStore store=new SpotifyControlStore(c);File file=new File(c.getExternalFilesDir(null),"spotify-status.json");
  ParentStore.write(file,new JSONObject().put("updated_at_epoch",System.currentTimeMillis()/1000-60).toString());Assert.assertFalse(store.helperAvailable());ParentStore.write(file,new JSONObject().put("updated_at_epoch",System.currentTimeMillis()/1000).toString());Assert.assertTrue(store.helperAvailable());
 }
}
