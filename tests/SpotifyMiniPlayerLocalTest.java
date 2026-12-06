package de.monstercompanion.app;

import android.content.*;
import android.view.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.File;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33,qualifiers="w540dp-h960dp-xhdpi",shadows=SpotifyMiniPlayerLocalTest.NoRefresh.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SpotifyMiniPlayerLocalTest {
  @Implements(value=LocalSpotifyController.class,isInAndroidSdk=false)
  public static class NoRefresh {
    static String submittedProfile;
    @Implementation protected static void refreshProfile(Context context){}
    @Implementation protected static String submit(Context context,String action,String profile){
      submittedProfile=profile;return "Spotify wird direkt am Gerät geprüft …";
    }
  }
  Context context; SpotifyMiniPlayer player; File external; String first,second; int closes;
  @Before public void setup()throws Exception {
    NoRefresh.submittedProfile=null;
    context=RuntimeEnvironment.getApplication(); external=context.getExternalFilesDir(null); external.mkdirs();
    context.getSharedPreferences("overlay",Context.MODE_PRIVATE).edit().putString(CompanionLanguage.PREFERENCE,"de").apply();
    first=UUID.randomUUID().toString();second=UUID.randomUUID().toString();
    player=new SpotifyMiniPlayer(context,context.getSystemService(WindowManager.class),()->closes++);
    active(first,"Person A"); verified(first,"spotify-a"); player.show();
  }
  @After public void cleanup(){player.dispose();}
  void active(String id,String name)throws Exception {
    long now=System.currentTimeMillis()/1000;
    new SpotifyControlStore(context).profile(new JSONObject().put("profile_id",id).put("display_name",name));
  }
  void verified(String id,String label)throws Exception {
    SpotifyControlStore store=new SpotifyControlStore(context);
    store.configure(new JSONArray().put(new JSONObject().put("profile_id",first).put("spotify_label","spotify-a")).put(new JSONObject().put("profile_id",second).put("spotify_label","spotify-b")));
    store.write("local-status",new JSONObject().put("status","completed").put("profile_id",id).put("verified_label",label).put("verified_elapsed",android.os.SystemClock.elapsedRealtime()).put("boot",store.boot()).put("process_id",android.os.Process.myPid()).put("generation",store.generation()));
  }
  @Test public void actualWindowIsBoundedNonmodalAndNotFocusable(){
    Assert.assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,player.layout.type);
    Assert.assertTrue((player.layout.flags&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)!=0);
    Assert.assertTrue((player.layout.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)!=0);
    Assert.assertEquals(0,player.layout.flags&WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    Assert.assertEquals(WindowManager.LayoutParams.WRAP_CONTENT,player.layout.height);
    Assert.assertTrue(player.layout.width>0);Assert.assertTrue(player.layout.width<context.getResources().getDisplayMetrics().widthPixels);
  }
  @Test public void mappedProfileCanRequestPlaybackAndVerificationWithOneTap()throws Exception {
    player.refresh();Assert.assertTrue(player.playback.isEnabled());Assert.assertTrue(player.account.getText().toString().contains("spotify-a"));
    active(second,"Person B");player.refresh();Assert.assertTrue(player.playback.isEnabled());
    Assert.assertTrue(player.profile.getText().toString().contains("Person B"));Assert.assertFalse(player.account.getText().toString().contains("spotify-a"));
    player.command("next");Assert.assertEquals(second,NoRefresh.submittedProfile);
    verified(second,"spotify-a");player.refresh();Assert.assertTrue(player.account.getText().toString().contains("bitte bestätigen"));
    verified(second,"spotify-b");player.refresh();Assert.assertTrue(player.playback.isEnabled());
  }
  @Test public void expiredIdentityClearsOldAccountAndBlocksCommand()throws Exception {
    new SpotifyControlStore(context).clearProfile();player.command("next");
    Assert.assertEquals("",player.profileId);Assert.assertFalse(player.next.isEnabled());
    Assert.assertFalse(player.account.getText().toString().contains("spotify-a"));
    Assert.assertTrue(player.feedback.getText().toString().contains("zuerst"));
  }
  @Test public void anotherProfilesReceiptIsNeverShown()throws Exception {
    ParentStore.write(new File(external,"music-command-status.json"),new JSONObject().put("profile_id",second).put("result","private-other-result").put("at_epoch",System.currentTimeMillis()/1000).toString());
    player.refresh();Assert.assertFalse(player.feedback.getText().toString().contains("private-other-result"));
  }
  @Test public void failedAccountCheckDoesNotStayInLoadingState()throws Exception {
    JSONObject status=new SpotifyControlStore(context).latest();
    status.put("status","blocked");
    new SpotifyControlStore(context).write("local-status",status);
    player.feedback.setText("Spotify-Konto wird geprüft …");player.refresh();
    Assert.assertTrue(player.playback.isEnabled());Assert.assertTrue(player.feedback.getText().toString().contains("nicht bestätigt"));
  }
  @Test public void openingTwiceKeepsOneWindowAndCloseRemovesIt(){
    View original=player.root;player.show();Assert.assertSame(original,player.root);Assert.assertTrue(player.attached);
    player.close();Assert.assertFalse(player.attached);Assert.assertEquals(1,closes);player.show();Assert.assertFalse(player.attached);
  }
  @Test public void hiddenWhileAccountChecksOrOtherDialogsAreOpen(){
    player.setSuppressed(true);Assert.assertEquals(View.GONE,player.root.getVisibility());
    player.setSuppressed(false);Assert.assertEquals(View.VISIBLE,player.root.getVisibility());
  }
  @Test public void outOfBoundsPositionIsClamped(){
    player.layout.x=100000;player.layout.y=100000;player.clamp();
    Assert.assertTrue(player.layout.x>=0);Assert.assertTrue(player.layout.x+player.layout.width<=context.getResources().getDisplayMetrics().widthPixels);
    Assert.assertTrue(player.layout.y<context.getResources().getDisplayMetrics().heightPixels);
  }
  @Test public void openUsesForegroundServiceWithoutLaunchingActivity(){
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    Assert.assertTrue(SpotifyWrapper.controls(context).contains("Steuerung"));
    Intent intent=Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
    Assert.assertNotNull(intent);Assert.assertEquals(OverlayService.class.getName(),intent.getComponent().getClassName());
    Assert.assertEquals("show_spotify_player",intent.getAction());
    Assert.assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
  }
}
