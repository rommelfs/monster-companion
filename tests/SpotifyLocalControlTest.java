package de.monstercompanion.app;
import android.content.*;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33,shadows={SpotifyLocalControlTest.NoDevice.class,
    SpotifyLocalControlTest.AccountMonitor.class,SpotifyLocalControlTest.SpotifyProcess.class,
    SpotifyLocalControlTest.Media.class})
public class SpotifyLocalControlTest {
 @Implements(value=LocalSpotifyController.class,isInAndroidSdk=false)
 public static class NoDevice {
  static int reads;
  @Implementation protected static void refreshProfile(Context context){}
  @Implementation protected static JSONObject readProfile(Context context)throws Exception {
   reads++;
   JSONObject value=new JSONObject().put("profile_id","a").put("display_name","Person A");new SpotifyControlStore(context).profile(value);return value;
  }
 }
 @Implements(value=TrainingAccessibilityService.class,isInAndroidSdk=false)
 public static class AccountMonitor {
  static boolean running;
  @Implementation protected static boolean available(){return running;}
 }
 @Implements(value=LocalAdb.class,isInAndroidSdk=false)
 public static class SpotifyProcess {
  @Implementation protected static String read(String command){
   Assert.assertEquals("pidof com.spotify.music",command);return "1234";
  }
 }
 @Implements(value=MusicCommands.class,isInAndroidSdk=false)
 public static class Media {
  static String dispatched;
  @Implementation protected static String dispatchSpotify(Context context,String action){
   dispatched=action;return "Spotify-Befehl angefordert";
  }
 }
 Context context;SpotifyControlStore store;
 @Before public void setup()throws Exception {
  AccountMonitor.running=false;NoDevice.reads=0;Media.dispatched=null;
  context=RuntimeEnvironment.getApplication();Settings.Global.putInt(context.getContentResolver(),"boot_count",3);
  store=new SpotifyControlStore(context);
  store.configure(new JSONArray().put(new JSONObject().put("profile_id","a").put("spotify_label","account-a")).put(new JSONObject().put("profile_id","b").put("spotify_label","account-b")));
  store.profile(new JSONObject().put("profile_id","a").put("display_name","Person A"));store.confirmed("a","account-a",store.generation(),"1234");
 }
 @Test public void privateMappingSurvivesFreshStoreAndHostCacheCannotOverwriteIt()throws Exception {
  ParentStore.write(new File(context.getExternalFilesDir(null),"spotify-status.json"),"{bindings:{a:'intruder'}}");
  Assert.assertEquals("account-a",new SpotifyControlStore(context).label("a"));Assert.assertTrue(store.ready("a"));Assert.assertFalse(store.ready("b"));
 }
 @Test public void invalidationCannotBeUndoneByOldReceipt()throws Exception {long gen=store.generation();store.invalidate();Assert.assertFalse(store.ready("a"));try{store.confirmed("a","account-a",gen,"1234");Assert.fail();}catch(SecurityException expected){}}
 @Test public void fastPlaybackRequiresTheVerifiedSpotifyProcess()throws Exception {
  Assert.assertTrue(store.verifiedProcess("a","1234"));
  Assert.assertFalse(store.verifiedProcess("a","4321"));
  Assert.assertFalse(store.verifiedProcess("a","1234 4321"));
  Assert.assertFalse(store.verifiedProcess("b","1234"));
  store.invalidate();Assert.assertFalse(store.verifiedProcess("a","1234"));
 }
 @Test public void proofsFromBeforeProcessBindingCannotAuthorizeFastPlayback()throws Exception {
  JSONObject row=store.latest();row.remove("spotify_pid");store.write("local-status",row);
  Assert.assertFalse(store.verifiedProcess("a","1234"));
 }
 @Test public void verifiedPlaybackSkipsAccountScreenAndReadsNativeProfileOnce(){
  AccountMonitor.running=true;
  LocalSpotifyController.perform(context,"next","a");
  Assert.assertEquals("next",Media.dispatched);
  Assert.assertEquals(1,NoDevice.reads);
  Assert.assertEquals("completed",store.latest().optString("status"));
  Assert.assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
 }
 @Test public void monitoredProofSurvivesUsualWorkoutButExpires()throws Exception {
  org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(50));
  store.profile(new JSONObject().put("profile_id","a"));
  Assert.assertFalse(store.verifiedProcess("a","1234"));
  AccountMonitor.running=true;Assert.assertTrue(store.verifiedProcess("a","1234"));
  org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(71));
  store.profile(new JSONObject().put("profile_id","a"));
  Assert.assertFalse(store.verifiedProcess("a","1234"));
 }
 @Test public void rebootNeverReusesOldAccountVerification(){Settings.Global.putInt(context.getContentResolver(),"boot_count",4);Assert.assertNull(store.currentProfile());Assert.assertFalse(store.ready("a"));Assert.assertEquals("account-a",new SpotifyControlStore(context).label("a"));}
 @Test public void processRestartInvalidatesVerificationButPreservesMapping()throws Exception {
  JSONObject row=store.latest();row.put("process_id",android.os.Process.myPid()+1);store.write("local-status",row);
  Assert.assertFalse(new SpotifyControlStore(context).ready("a"));Assert.assertEquals("account-a",new SpotifyControlStore(context).label("a"));
 }
 @Test public void expiredIdentityDisablesEvenFreshSpotifyVerification()throws Exception {JSONObject p=store.currentProfile();p.put("observed_elapsed",SystemClock.elapsedRealtime()-16000);store.write("local-profile",p);Assert.assertFalse(store.ready("a"));}
 @Test public void wrongLabelOrFutureReceiptCannotAuthorizePlayback()throws Exception {
  JSONObject row=store.latest();row.put("verified_label","account-b");store.write("local-status",row);Assert.assertFalse(store.ready("a"));
  row.put("verified_label","account-a").put("verified_elapsed",SystemClock.elapsedRealtime()+10000);store.write("local-status",row);Assert.assertFalse(store.ready("a"));
 }
 @Test public void changedObservedSpotifyAccountImmediatelyBlocksCachedVerification(){store.observe("account-b");Assert.assertFalse(store.ready("a"));}
 @Test public void locallyEditedMappingSurvivesReloadAndSignedBaseRefresh()throws Exception {
  store.saveMapping("a","renamed-account-a");Assert.assertFalse(store.ready("a"));
  store.configure(new JSONArray().put(new JSONObject().put("profile_id","a").put("spotify_label","account-a")).put(new JSONObject().put("profile_id","b").put("spotify_label","account-b")));
  Assert.assertEquals("renamed-account-a",new SpotifyControlStore(context).label("a"));Assert.assertEquals("account-b",store.label("b"));
 }
 @Test public void duplicateOrEmptyLocalBindingNeverChangesSavedMapping()throws Exception {
  String original=store.state().toString();for(String invalid:new String[]{"account-b","","bad\nname"})try{store.saveMapping("a",invalid);Assert.fail();}catch(SecurityException expected){}
  Assert.assertEquals(original,new SpotifyControlStore(context).state().toString());
 }
 @Test public void changedNativeUserStopsBeforeSpotifyAndSendsNoMedia(){
  int before=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().size();LocalSpotifyController.perform(context,"play","b");
  Assert.assertEquals("blocked",store.latest().optString("status"));Assert.assertEquals(before,Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().size());
 }
 @Test public void missingMappingStopsBeforeSpotify()throws Exception {
  store.configure(new JSONArray());LocalSpotifyController.perform(context,"play","a");Assert.assertEquals("blocked",store.latest().optString("status"));Assert.assertEquals("spotify_mapping_missing",store.latest().optString("error"));
 }
 @Test public void duplicateRequestsAndNonMusicActionsNeverQueueHostJobs(){
  Assert.assertTrue(LocalSpotifyController.submit(context,"load_on","a").contains("nicht erlaubt"));
  LocalSpotifyController.operation.set(true);try{Assert.assertTrue(LocalSpotifyController.submit(context,"play","a").contains("bereits"));Assert.assertFalse(new File(context.getExternalFilesDir(null),"spotify-requests.json").exists());}finally{LocalSpotifyController.operation.set(false);}
 }
}
