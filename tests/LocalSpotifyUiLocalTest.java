package de.monstercompanion.app;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33,shadows={LocalSpotifyUiLocalTest.ReadWindows.class,LocalSpotifyUiLocalTest.NoShell.class,LocalSpotifyUiLocalTest.DirectTree.class})
public class LocalSpotifyUiLocalTest {
  @Implements(value=TrainingAccessibilityService.class,isInAndroidSdk=false)
  public static class DirectTree {
    static LocalSpotifyUi.Node value;
    @Implementation protected static LocalSpotifyUi.Node spotifyTree(){return value;}
  }
  @Implements(value=LocalSpotifyUi.class,isInAndroidSdk=false)
  public static class NoShell {static int calls; @Implementation protected String command(String fixed){calls++;return "";} }
  @Implements(value=LocalAdb.class,isInAndroidSdk=false)
  public static class ReadWindows {
    static int calls,navigation;static boolean loseFocus,spotify;
    @Implementation protected static String read(String command){Assert.assertEquals("dumpsys window",command);calls++;return spotify||calls>1&&loseFocus?"mCurrentFocus=Window{ com.spotify.music/.SpotifyMainActivity}":"mCurrentFocus=Window{ com.speediance.faraday/.MainActivity}";}
    @Implementation protected static String shell(String command){
      Assert.assertEquals("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n com.speediance.faraday/.MainActivity",command);
      navigation++;spotify=false;return "";
    }
  }
  @Before public void reset(){DirectTree.value=null;NoShell.calls=0;ReadWindows.calls=ReadWindows.navigation=0;ReadWindows.loseFocus=ReadWindows.spotify=false;}
  String node(String label){return "<node package='com.spotify.music' enabled='true' bounds='[10,20][80,60]' text='"+label+"'/>";}
  LocalSpotifyUi.Node tree(String extra)throws Exception {
    return LocalSpotifyUi.parse("<hierarchy><node package='com.spotify.music'><node package='com.spotify.music'>"+node("Owner")+node("Profil ansehen")+"</node>"+node("Child A")+node("Konto hinzufügen")+extra+"</node></hierarchy>");
  }
  @Test public void actualAccountRequiresUniqueProfileMarker()throws Exception {
    Assert.assertEquals("Owner",LocalSpotifyUi.current(tree("")));
    Assert.assertEquals("",LocalSpotifyUi.current(tree(node("Profil ansehen"))));
  }
  @Test public void exactSavedAccountIsFound()throws Exception {
    Assert.assertEquals("Child A",LocalSpotifyUi.target(tree(""),"Child A").text);
    Assert.assertEquals(1,LocalSpotifyUi.saved(tree("")).size());
  }
  @Test public void duplicateAccountLabelsAreRejected()throws Exception {
    try{LocalSpotifyUi.target(tree(node("Child A")),"Child A");Assert.fail();}catch(java.io.IOException expected){}
  }
  @Test public void activeAccountIsRejectedIfAnotherSavedAccountHasTheSameName()throws Exception {
    Assert.assertEquals("Owner",returningUi().confirmedAccount(tree("")));
    try{ returningUi().confirmedAccount(tree(node("Owner")));Assert.fail(); }
    catch(java.io.IOException expected){}
  }
  @Test public void unrelatedPlaylistOrOtherPackageNeverBecomesAccount()throws Exception {
    LocalSpotifyUi.Node root=LocalSpotifyUi.parse("<hierarchy><node package='com.spotify.music'><node package='com.spotify.music'>"+node("Owner")+node("Profil ansehen")+"</node>"+node("Konto hinzufügen")+"</node>"+node("Playlist name")+"<node package='other.app' text='Other user'/></hierarchy>");
    for(String label:new String[]{"Playlist name","Other user"})try{LocalSpotifyUi.target(root,label);Assert.fail();}catch(java.io.IOException expected){}
  }
  @Test public void xmlEntitiesAndExcessiveDepthAreRejected()throws Exception {
    try{LocalSpotifyUi.parse("<!DOCTYPE x [<!ENTITY x SYSTEM 'file:///data/private'>]><hierarchy/>");Assert.fail();}catch(java.io.IOException expected){}
    String deep="<hierarchy>";for(int i=0;i<61;i++)deep+="<node>";
    try{LocalSpotifyUi.parse(deep);Assert.fail();}catch(java.io.IOException expected){}
  }
  @Test public void managedChildMenuWithoutAddAccountHasExactScopeAndPinGuard()throws Exception {
    String header="<hierarchy><node package='com.spotify.music'><node package='com.spotify.music'>"+node("Child A")+node("Profil ansehen")+"</node><node package='com.spotify.music' content-desc='Ausblenden'/><node package='com.spotify.music' clickable='true'>"+node("Owner")+"<node package='com.spotify.music' content-desc='PIN erforderlich'/></node></node>"+node("Playlist outside")+"</hierarchy>";
    LocalSpotifyUi.Node root=LocalSpotifyUi.parse(header);
    Assert.assertEquals("Child A",LocalSpotifyUi.current(root));Assert.assertTrue(LocalSpotifyUi.requiresPin(LocalSpotifyUi.target(root,"Owner")));
    try{LocalSpotifyUi.target(root,"Playlist outside");Assert.fail();}catch(java.io.IOException expected){}
  }
  @Test public void collapsedAccountListIsRecognizedBeforeSelectingAnotherAccount()throws Exception {
    LocalSpotifyUi.Node root=LocalSpotifyUi.parse("<hierarchy><node package='com.spotify.music'><node package='com.spotify.music'>"+node("Child A")+node("Profil ansehen")+"</node><node package='com.spotify.music' content-desc='Einblenden' enabled='true' bounds='[480,75][504,99]'/></node>"+node("Playlist outside")+"</hierarchy>");
    Assert.assertEquals("Child A",LocalSpotifyUi.current(root));Assert.assertEquals("Einblenden",LocalSpotifyUi.accountExpander(root).description);
    try{LocalSpotifyUi.target(root,"Playlist outside");Assert.fail();}catch(java.io.IOException expected){}
  }
  @Test public void expanderOutsideAccountHeaderIsNeverSelected()throws Exception {
    LocalSpotifyUi.Node root=tree("<node package='com.spotify.music' content-desc='Ausblenden'/>");
    LocalSpotifyUi.Node other=new LocalSpotifyUi.Node();other.packageName="com.spotify.music";other.description="Einblenden";root.children.add(other);
    Assert.assertNull(LocalSpotifyUi.accountExpander(root));
  }
  LocalSpotifyUi returningUi(){return new LocalSpotifyUi(RuntimeEnvironment.getApplication(),"fixture");}
  @Test public void returnRequiresSeveralConsecutiveNativeFocusReadbacks(){ReadWindows.calls=0;ReadWindows.loseFocus=false;Assert.assertTrue(returningUi().restore());Assert.assertTrue(ReadWindows.calls>=4);}
  @Test public void momentaryNativeFocusDoesNotCountAsCompletedReturn(){ReadWindows.calls=0;ReadWindows.loseFocus=true;Assert.assertFalse(returningUi().restore());Assert.assertTrue(ReadWindows.calls>4);}
  @Test public void liveAccessibilityTreeAvoidsUiAutomatorProcess()throws Exception{
    ReadWindows.spotify=true;DirectTree.value=tree("");
    Assert.assertEquals("Owner",LocalSpotifyUi.current(returningUi().tree()));Assert.assertEquals(0,NoShell.calls);
  }
  @Test public void expiredAccountCheckStillReturnsUsingSeparateLocalNavigation(){
    ReadWindows.spotify=true;LocalSpotifyUi ui=returningUi();org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(25));
    Assert.assertTrue(ui.restore());Assert.assertEquals(1,ReadWindows.navigation);
  }
  @Test public void settledReturnDoesNotLaunchSpeedianceAgain(){
    Assert.assertTrue(returningUi().finishReturn());
    Assert.assertEquals(0,ReadWindows.navigation);
    Assert.assertEquals(0,NoShell.calls);
  }
}
