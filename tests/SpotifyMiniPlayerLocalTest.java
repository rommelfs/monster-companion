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
@Config(manifest=Config.NONE,sdk=33,qualifiers="w540dp-h960dp-xhdpi",shadows={SpotifyMiniPlayerLocalTest.NoRefresh.class,SpotifyMiniPlayerLocalTest.NoTrackIo.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class SpotifyMiniPlayerLocalTest {
  @Implements(value=LocalSpotifyController.class,isInAndroidSdk=false)
  public static class NoRefresh {
    static String submittedProfile, submittedAction;
    @Implementation protected static void refreshProfile(Context context){}
    @Implementation protected static String submit(Context context,String action,String profile){
      submittedProfile=profile;submittedAction=action;return "Spotify wird direkt am Gerät geprüft …";
    }
  }
  @Implements(value=SpotifyTrackReader.class,isInAndroidSdk=false)
  public static class NoTrackIo {
    @Implementation protected static JSONObject read(Context context,String profile) {
      return new JSONObject();
    }
  }
  Context context; SpotifyMiniPlayer player; File external; String first,second; int closes;
  @Before public void setup()throws Exception {
    NoRefresh.submittedProfile=null; NoRefresh.submittedAction=null;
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
  @Test public void firstPlayChecksTheNewProfileWhileTrackControlsStayLocked()throws Exception {
    active(second,"Person B");player.refresh();
    Assert.assertTrue(player.playback.isEnabled());
    Assert.assertFalse(player.next.isEnabled());
    Assert.assertFalse(player.previous.isEnabled());
    Assert.assertFalse(player.account.getText().toString().contains("spotify-a"));
    Assert.assertEquals(View.GONE,player.check.getVisibility());
    player.command("next");player.command("previous");
    Assert.assertNull(NoRefresh.submittedProfile);
    player.playback.performClick();
    Assert.assertEquals(second,NoRefresh.submittedProfile);
    Assert.assertEquals("mini_play_pause",NoRefresh.submittedAction);
    new SpotifyControlStore(context).status(second,"blocked","Spotify-Konto nicht bestätigt","");
    player.refresh();
    Assert.assertEquals(View.VISIBLE,player.check.getVisibility());
    player.check.performClick();
    Assert.assertEquals("prepare",NoRefresh.submittedAction);
    verified(second,"spotify-b");player.refresh();Assert.assertTrue(player.next.isEnabled());
  }
  @Test public void unlinkedProfileCanLinkTheActiveAccountWithoutPlayback() throws Exception {
    String unlinked=UUID.randomUUID().toString();
    active(unlinked,"Person C");player.refresh();
    Assert.assertFalse(player.playback.isEnabled());
    Assert.assertEquals(View.VISIBLE,player.check.getVisibility());
    player.check.performClick();
    Assert.assertEquals(unlinked,NoRefresh.submittedProfile);
    Assert.assertEquals("link",NoRefresh.submittedAction);
  }
  @Test public void expiredIdentityClearsOldAccountAndBlocksCommand()throws Exception {
    new SpotifyControlStore(context).clearProfile();player.command("next");
    Assert.assertEquals("",player.profileId);Assert.assertFalse(player.next.isEnabled());
    Assert.assertFalse(player.account.getText().toString().contains("spotify-a"));
    Assert.assertNull(NoRefresh.submittedAction);
  }
  @Test public void nativeWindowTransitionLocksBeforeNewProfileIsRead() {
    player.refresh();
    player.showTrack(new JSONObject(java.util.Collections.singletonMap("title","Previous song")));
    LocalSpotifyController.profileWindowChanged();
    try {
      player.refresh();
      Assert.assertEquals("Spotify",player.trackTitle.getText().toString());
      Assert.assertFalse(player.playback.isEnabled());
      player.command("play_pause");
      Assert.assertNull(NoRefresh.submittedAction);
    } finally {
      LocalSpotifyController.checkedProfileRevision=LocalSpotifyController.profileRevision.get();
    }
  }
  @Test public void showsCurrentArtworkAndClearsItWhenProfileChanges() throws Exception {
    player.showTrack(new JSONObject().put("title","Current song").put("artist","Artist name")
        .put("playing",true).put("cover",
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aOFQAAAAASUVORK5CYII="));
    Assert.assertEquals("Current song",player.trackTitle.getText().toString());
    Assert.assertEquals("Artist name",player.artist.getText().toString());
    Assert.assertNotNull(player.artwork.getDrawable());
    Assert.assertTrue(player.playback.active);
    active(second,"Person B");
    player.refresh();
    Assert.assertEquals("Spotify",player.trackTitle.getText().toString());
    Assert.assertEquals(View.GONE,player.artist.getVisibility());
    Assert.assertNull(player.artwork.getDrawable());
    Assert.assertFalse(player.playback.active);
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
