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
 @Test public void speechLanguageFollowsSpeedianceUnlessOverridden(){
  Assert.assertTrue(CompanionLanguage.english("auto","en","de"));
  Assert.assertFalse(CompanionLanguage.english("auto","de","en"));
  Assert.assertTrue(CompanionLanguage.english("auto","","en"));
  Assert.assertFalse(CompanionLanguage.english("de","en","en"));
  Assert.assertTrue(CompanionLanguage.english("en","de","de"));
 }
 @Test public void visibleMotorFaultIsNotAnOffConfirmation(){Assert.assertTrue(TrainingControls.motorFault("Der Motor befindet sich in einem gesperrten Zustand (Fehlercode 6)"));Assert.assertTrue(TrainingControls.motorFault("Motor locked (error code 6)"));Assert.assertFalse(TrainingControls.motorFault("Freies Training · 16 kg · Einschalten"));}
 @Test public void aShortPauseDoesNotFinalizeAnAbsoluteWeightBeforeANegation(){
  SpeechEndpoint e=new SpeechEndpoint(1000);e.partial("Gewicht auf 34 Kilo",1100);
  Assert.assertFalse(e.finish(1280));
  e.partial("Gewicht auf 34 Kilo doch nicht",1450);
  Assert.assertFalse(e.finish(3000));
 }
 @Test public void incompleteGermanWeightGetsTimeToFinishNearSegmentBoundary() {
  SpeechEndpoint endpoint=new SpeechEndpoint(1000);
  endpoint.partial("Senke das", 10800);
  Assert.assertTrue(endpoint.incompleteGermanWeight());
  Assert.assertFalse(endpoint.finish(11000,true));
  Assert.assertTrue(endpoint.finish(12550,true));
  endpoint.partial("Senke das Gewicht um zwei Kilo", 12600);
  Assert.assertFalse(endpoint.incompleteGermanWeight());
 }
 @Test public void stableCommandFinalizesEvenWithoutQuietPcm(){SpeechEndpoint e=new SpeechEndpoint(1000);e.partial("Musik abspielen",1100);Assert.assertFalse(e.finish(2299));Assert.assertTrue(e.finish(2300));}
 @Test public void changingTargetRestartsWait(){SpeechEndpoint e=new SpeechEndpoint(1000);e.partial("Gewicht auf dreißig Kilo",1100);e.partial("Gewicht auf vierunddreißig Kilo",2000);Assert.assertFalse(e.finish(2300));Assert.assertTrue(e.finish(3200));}
 @Test public void incompleteAndNegatedCommandsDoNotGetEarlyEndpoint(){for(String text:new String[]{"Gewicht auf","Gewicht nicht einschalten","nun"}){SpeechEndpoint e=new SpeechEndpoint(1000);e.partial(text,1100);Assert.assertFalse(e.finish(3000));Assert.assertTrue(e.finish(11000));}}
 @Test public void longNoiseSegmentResetsWithoutAnyListenerAction(){SpeechEndpoint e=new SpeechEndpoint(1000);Assert.assertTrue(e.finish(11000));e.reset(11000);Assert.assertFalse(e.finish(11001));}
 @Test public void finalTrainingResultStillRequiresConfidence()throws Exception{
  List<String> stages=new ArrayList<>(),heard=new ArrayList<>();SpeechEngine.Listener l=new SpeechEngine.Listener(){public void status(String s){}public void partial(String s){}public void done(){}public void result(String s){heard.add(s);}public void decision(String stage,CommandParser.Command c){stages.add(stage);}};
  JSONObject low=decoded("Gewicht auf 34 Kilo",.95,.95,.7,.95);
  SpeechEngine.deliver(low,l);Assert.assertTrue(heard.isEmpty());Assert.assertTrue(stages.contains("rejected_confidence"));
  stages.clear();SpeechEngine.deliver(decoded("Gewicht auf 34 Kilo",.95,.6,.95,.95),l);Assert.assertEquals(1,heard.size());Assert.assertEquals(Arrays.asList("final_received","accepted_final"),stages);
 }
 static JSONObject decoded(String text,double... scores)throws Exception {
  String[] tokens=text.split(" ");JSONArray words=new JSONArray();
  for(int i=0;i<tokens.length;i++)words.put(new JSONObject().put("word",tokens[i]).put("conf",scores[i]));
  return new JSONObject().put("text",text).put("result",words);
 }
 @Test public void lowNumberUnitOrIncompleteMetadataStillRejectsWeight()throws Exception {
  for(JSONObject value:new JSONObject[]{decoded("Gewicht auf vierunddreißig Kilo",.99,.99,.79,.99),decoded("Gewicht auf 34 Kilo",.99,.99,.99,.79),decoded("Gewicht auf 34 Kilo",.99,.49,.99,.99),new JSONObject().put("text","Gewicht auf 34 Kilo").put("result",new JSONArray().put(new JSONObject().put("conf",.99)))})Assert.assertFalse(SpeechEngine.confidentWeight(value,value.getString("text")));
  JSONObject mismatch=decoded("Gewicht auf 34 Kilo",.99,.99,.99,.99);mismatch.getJSONArray("result").getJSONObject(2).put("word","30");Assert.assertFalse(SpeechEngine.confidentWeight(mismatch,mismatch.getString("text")));
 }
 @Test public void splitCompoundHasExactTargetAndConfidentNumericParts()throws Exception {
  JSONObject value=decoded("Gewicht bitte auf vier und dreißig Kilo",.99,.6,.6,.99,.99,.99,.99);
  Assert.assertEquals(34d,CommandParser.parse(value.getString("text")).kilograms,0);Assert.assertTrue(SpeechEngine.confidentWeight(value,value.getString("text")));
  value.getJSONArray("result").getJSONObject(3).put("conf",.79);Assert.assertFalse(SpeechEngine.confidentWeight(value,value.getString("text")));
 }
 @Test public void confidenceScoresMustBeFiniteAndInRange()throws Exception {
  for(double invalid:new double[]{-1,1.1}){JSONObject value=decoded("Gewicht auf 34 Kilo",.99,.99,invalid,.99);Assert.assertFalse(SpeechEngine.confidentWeight(value,value.getString("text")));}
 }
 @Test public void boyaRetainsQuietSyllablesWithinAnUtteranceWithoutVoicingSilence(){
  PcmSpeechGate gate=new PcmSpeechGate(true);
  byte[] quiet=pcm(35);
  gate.process(quiet,quiet.length,900);
  Assert.assertArrayEquals(new byte[quiet.length],quiet);
  for(int i=0;i<3;i++){byte[] voice=pcm(120);gate.process(voice,voice.length,1000+i*50);}
  Assert.assertTrue(gate.voiced());
  long voiced=gate.voicedSamples;
  quiet=pcm(35);gate.process(quiet,quiet.length,1180);
  Assert.assertNotEquals(0,quiet[0]);
  Assert.assertEquals(voiced,gate.voicedSamples);
  quiet=pcm(35);gate.process(quiet,quiet.length,1400);
  Assert.assertArrayEquals(new byte[quiet.length],quiet);
 }
 private static byte[] pcm(int amplitude){
  byte[] result=new byte[2048];
  for(int i=0;i<1024;i++){
   int sample=i%2==0?amplitude:-amplitude;
   result[2*i]=(byte)sample;
   result[2*i+1]=(byte)(sample>>8);
  }
  return result;
 }
 @Test public void loadActivationConfidenceWasNotLowered()throws Exception{
  List<String> heard=new ArrayList<>();SpeechEngine.Listener l=new SpeechEngine.Listener(){public void status(String s){}public void partial(String s){}public void done(){}public void result(String s){heard.add(s);}};
  SpeechEngine.deliver(new JSONObject().put("text","Gewicht einschalten").put("result",new JSONArray().put(new JSONObject().put("conf",.85))),l);Assert.assertTrue(heard.isEmpty());
 }
 @Test public void loadWordsKeepDirectionCertainWithFlexibleSentenceOrder()throws Exception{
  List<String> heard=new ArrayList<>();
  SpeechEngine.Listener listener=new SpeechEngine.Listener(){
   public void status(String s){} public void partial(String s){} public void done(){}
   public void result(String s){heard.add(CommandParser.parse(s).action);}
  };
  SpeechEngine.deliver(decoded("schalte bitte die last ein",.826,1,1,1,.89),listener);
  SpeechEngine.deliver(decoded("last abschalten",.691,.89),listener);
  SpeechEngine.deliver(decoded("last aus",.691,1),listener);
  Assert.assertTrue(heard.isEmpty());
  SpeechEngine.deliver(decoded("schalte bitte die last ein",.826,1,1,1,1),listener);
  SpeechEngine.deliver(decoded("last abschalten",.691,1),listener);
  Assert.assertEquals(Arrays.asList("load_on","load_off"),heard);
 }
 @Test public void relativeDirectionAndAmountRequireAlignedConfidentWords()throws Exception {
  List<String> heard=new ArrayList<>();
  SpeechEngine.Listener listener=new SpeechEngine.Listener(){
   public void status(String s){} public void partial(String s){} public void done(){}
   public void result(String s){heard.add(s);}
  };
  String text="Erhöhe Gewicht um fünf Kilo";
  SpeechEngine.deliver(decoded(text,.79,.99,.99,.99,.99),listener);
  SpeechEngine.deliver(decoded(text,.99,.99,.79,.99,.99),listener);
  SpeechEngine.deliver(decoded(text,.99,.99,.99,.79,.99),listener);
  Assert.assertTrue(heard.isEmpty());
  SpeechEngine.deliver(decoded(text,.99,.99,.99,.99,.99),listener);
  Assert.assertEquals(Collections.singletonList(text),heard);
 }
 @Test public void englishUsesTheSameFinalWordGuardsAndRejectsConjunctions()throws Exception{
  List<String> actions=new ArrayList<>();
  SpeechEngine.Listener listener=new SpeechEngine.Listener(){
   public void status(String s){} public void partial(String s){} public void done(){}
   public void result(String s){actions.add(CommandParser.parse(s,true).action);}
  };
  SpeechEngine.deliver(decoded("turn the weight on",.99,.60,.99,.89),listener,true);
  SpeechEngine.deliver(decoded("increase weight by five kilos",.99,.99,.99,.79,.99),listener,true);
  SpeechEngine.deliver(decoded("do not turn the weight on",.99,.99,.99,.99,.99,.99),listener,true);
  SpeechEngine.deliver(decoded("turn the weight on and play music",.99,.99,.99,.99,.99,.99,.99),listener,true);
  Assert.assertTrue(actions.isEmpty());
  SpeechEngine.deliver(decoded("turn the weight on",.99,.60,.99,.99),listener,true);
  SpeechEngine.deliver(decoded("increase weight by five kilos",.99,.99,.99,.99,.99),listener,true);
  SpeechEngine.deliver(decoded("skip the rest",.99,.55,.99),listener,true);
  Assert.assertEquals(Arrays.asList("load_on","weight_adjust","skip_rest"),actions);
 }
 @Test public void legacyHostOutboxNeverBlocksLocalSpotify()throws Exception{
  android.content.Context c=RuntimeEnvironment.getApplication();SpotifyControlStore store=new SpotifyControlStore(c);
  JSONObject request=new JSONObject().put("profile_id","test-profile").put("request_id","test-request").put("created_at_epoch",System.currentTimeMillis()/1000-121);
  File out=new File(store.root,"outbox.json");ParentStore.write(out,new JSONArray().put(new JSONObject().put("payload",new JSONObject().put("request",request).toString())).toString());
  Assert.assertFalse(store.pending("test-profile"));request.put("created_at_epoch",System.currentTimeMillis()/1000);ParentStore.write(out,new JSONArray().put(new JSONObject().put("payload",new JSONObject().put("request",request).toString())).toString());Assert.assertFalse(store.pending("test-profile"));
 }
 @Test public void helperAvailabilityUsesFreshnessNotJustExistingFile()throws Exception{
  android.content.Context c=RuntimeEnvironment.getApplication();SpotifyControlStore store=new SpotifyControlStore(c);File file=new File(c.getExternalFilesDir(null),"spotify-status.json");
  ParentStore.write(file,new JSONObject().put("updated_at_epoch",System.currentTimeMillis()/1000-60).toString());Assert.assertFalse(store.helperAvailable());ParentStore.write(file,new JSONObject().put("updated_at_epoch",System.currentTimeMillis()/1000).toString());Assert.assertFalse(store.helperAvailable());
 }
}
