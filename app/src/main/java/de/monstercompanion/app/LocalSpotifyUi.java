package de.monstercompanion.app;

import android.content.*;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Xml;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Local, bounded port of the visible Spotify account wrapper. No login/token access.
 * Caller must resolve the intended account from its trusted profile mapping.
 */
final class LocalSpotifyUi {
  static final String PACKAGE="com.spotify.music", PATH="/data/local/tmp/monster-companion-spotify-ui.xml";
  final Context context;final String expectedProfile;final long deadline=SystemClock.elapsedRealtime()+24000;
  LocalSpotifyUi(Context context,String profile){this.context=context;expectedProfile=profile;}
  static final class Node {
    String text="",description="",packageName="",bounds="";Node parent;boolean enabled,clickable;
    final List<Node> children=new ArrayList<>();
    List<Node> all(){List<Node> out=new ArrayList<>();out.add(this);for(Node n:children)out.addAll(n.all());return out;}
  }
  void live()throws IOException{if(Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline)throw new IOException("spotify_local_timeout");}
  String command(String fixed)throws Exception {
    live();try(LocalAdb adb=new LocalAdb()){
      adb.deadline=Math.min(deadline,SystemClock.elapsedRealtime()+14000);adb.socket.setSoTimeout(12000);
      adb.open("shell:"+fixed);return adb.text(500000);
    }
  }
  void identity()throws Exception {
    live();JSONObject actual=new LocalControlProfiles(context).spotifyCurrent();
    if(!expectedProfile.equals(actual.getString("profile_id")))throw new SecurityException("active_speediance_profile_changed");
  }
  void focus()throws Exception {
    if(!focused(PACKAGE))throw new IOException("spotify_ui_interrupted");
  }
  private boolean focused(String packageName)throws Exception {
    String windows=LocalAdb.read("dumpsys window");
    for(String line:windows.split("\n"))if(line.contains("mCurrentFocus=")&&line.contains(packageName+"/"))return true;
    return false;
  }
  static Node parse(String xml)throws Exception {
    if(xml.length()>500000||xml.contains("<!DOCTYPE")||xml.contains("<!ENTITY"))throw new IOException("spotify_tree_invalid");
    XmlPullParser parser=Xml.newPullParser();parser.setInput(new StringReader(xml));
    Node root=new Node(),current=root;int nodes=0,depth=0;
    for(int event=parser.next();event!=XmlPullParser.END_DOCUMENT;event=parser.next()){
      if(event==XmlPullParser.START_TAG&&"node".equals(parser.getName())){
        if(++nodes>2500||++depth>60)throw new IOException("spotify_tree_limit");
        Node n=new Node();n.parent=current;n.text=attr(parser,"text");n.description=attr(parser,"content-desc");
        n.packageName=attr(parser,"package");n.bounds=attr(parser,"bounds");n.enabled="true".equals(attr(parser,"enabled"));
        n.clickable="true".equals(attr(parser,"clickable"));
        current.children.add(n);current=n;
      }else if(event==XmlPullParser.END_TAG&&"node".equals(parser.getName())){current=current.parent;depth--;}
    }return root;
  }
  static String attr(XmlPullParser p,String key){String value=p.getAttributeValue(null,key);return value==null?"":value;}
  static boolean profileMarker(Node n){return PACKAGE.equals(n.packageName)&&(n.text.equals("Profil ansehen")||n.text.equals("View profile"));}
  static String current(Node root) {
    List<Node> markers=new ArrayList<>();for(Node n:root.all())if(profileMarker(n))markers.add(n);
    if(markers.size()!=1)return "";
    List<String> names=new ArrayList<>();for(Node n:markers.get(0).parent.all())if(n!=markers.get(0)&&PACKAGE.equals(n.packageName)&&!n.text.trim().isEmpty())names.add(n.text.trim());
    return names.size()==1?names.get(0):"";
  }
  static List<String> saved(Node root)throws Exception {
    Node scope=accountScope(root);List<String> labels=new ArrayList<>();String own=current(root);
    for(Node n:scope.all())if(PACKAGE.equals(n.packageName)&&!n.text.trim().isEmpty()&&!n.text.equals("Profil ansehen")&&!n.text.equals("View profile")&&!n.text.equals("Konto hinzufügen")&&!n.text.equals("Add account")&&!n.text.equals(own))labels.add(n.text.trim());
    return labels;
  }
  static Node accountScope(Node root)throws Exception {
    List<Node> markers=new ArrayList<>();for(Node n:root.all())if(profileMarker(n))markers.add(n);
    if(markers.size()!=1)throw new IOException("spotify_account_menu_unknown");
    Node scope=markers.get(0).parent;
    for(int depth=0;depth<4&&scope!=null;depth++,scope=scope.parent){
      for(Node n:scope.all())if(PACKAGE.equals(n.packageName)&&(n.text.equals("Konto hinzufügen")||n.text.equals("Add account")||n.description.equals("Ausblenden")||n.description.equals("Hide")||n.description.equals("Einblenden")||n.description.equals("Show")))return scope;
    }throw new IOException("spotify_account_menu_unknown");
  }
  static Node target(Node root,String label)throws Exception {
    List<Node> matches=new ArrayList<>();for(Node n:accountScope(root).all())if(PACKAGE.equals(n.packageName)&&n.text.trim().equals(label))matches.add(n);
    if(matches.size()!=1)throw new IOException("spotify_account_login_required_or_ambiguous");return matches.get(0);
  }
  static Node accountExpander(Node root)throws Exception {
    List<Node> matches=new ArrayList<>();for(Node n:accountScope(root).all())if(PACKAGE.equals(n.packageName)&&(n.description.equals("Einblenden")||n.description.equals("Show")))matches.add(n);
    if(matches.size()>1)throw new IOException("spotify_account_menu_ambiguous");return matches.isEmpty()?null:matches.get(0);
  }
  static boolean requiresPin(Node target){
    Node scope=target;
    for(int depth=0;depth<3&&scope!=null;depth++,scope=scope.parent){
      for(Node n:scope.all())if(PACKAGE.equals(n.packageName)&&(n.description.equals("PIN erforderlich")||n.description.equals("PIN required")))return true;
      if(scope.clickable)return false;
    }return false;
  }
  Node tree()throws Exception {
    live();focus();Node direct=TrainingAccessibilityService.spotifyTree();
    if(direct!=null){focus();return direct;}
    command("rm -f "+PATH);String result=command("uiautomator dump "+PATH);
    if(!result.contains("UI hier"))throw new IOException("spotify_ui_not_ready");
    Node root=parse(command("cat "+PATH));focus();return root;
  }
  void tap(Node node)throws Exception {
    if(!PACKAGE.equals(node.packageName)||!node.enabled)throw new IOException("spotify_control_not_visible");
    Matcher m=Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]").matcher(node.bounds);
    if(!m.matches())throw new IOException("spotify_control_not_visible");
    int x1=Integer.parseInt(m.group(1)),y1=Integer.parseInt(m.group(2)),x2=Integer.parseInt(m.group(3)),y2=Integer.parseInt(m.group(4));
    if(x2<=x1||y2<=y1)throw new IOException("spotify_control_not_visible");
    // Only the exact Spotify node's center; no arbitrary user-supplied command or text.
    focus();command("input tap "+((x1+x2)/2)+" "+((y1+y2)/2));SystemClock.sleep(350);
  }
  Node menu()throws Exception {
    Node root=tree();if(!current(root).isEmpty())return root;
    List<Node> controls=new ArrayList<>();for(Node n:root.all())if(PACKAGE.equals(n.packageName)){
      if(Pattern.compile("\\b(pin|passwort|password)\\b",Pattern.CASE_INSENSITIVE).matcher(n.text+" "+n.description).find())throw new IOException("spotify_user_login_or_pin_required");
      if(isProfileControl(n))controls.add(n);
    }
    if(controls.size()!=1)throw new IOException("spotify_profile_control_missing");tap(controls.get(0));return tree();
  }
  static boolean isProfileControl(Node node) {
    return isProfileControl(node.packageName, node.description);
  }
  static boolean isProfileControl(String packageName, String description) {
    return PACKAGE.equals(packageName)
        && Arrays.asList("Zum Profil und zu den Einstellungen", "Open profile and settings",
            "Your profile and settings").contains(description);
  }
  Node open()throws Exception {
    if(!context.getSystemService(android.os.PowerManager.class).isInteractive())throw new IOException("spotify_screen_asleep");
    identity();SpotifyControlStore.checking(context,true);OverlayService.accountCheck(true);
    // The overlay is hidden during account verification; service activity
    // launches can therefore be denied by Android's background-start policy.
    if(focused(PACKAGE)){
      try{return menu();}
      catch(IOException unrecognized){if("spotify_user_login_or_pin_required".equals(unrecognized.getMessage()))throw unrecognized;}
    }
    command("am start -a android.intent.action.VIEW -d spotify:home -p com.spotify.music");
    Exception last=null;
    for(int i=0;i<8;i++){SystemClock.sleep(500);try{return menu();}catch(IOException e){last=e;if("spotify_user_login_or_pin_required".equals(e.getMessage()))throw e;}}
    throw last;
  }
  String select(String label)throws Exception {
    identity();Node root=menu();if(current(root).equals(label)){identity();return label;}
    Node expander=accountExpander(root);
    if(expander!=null){tap(expander);root=tree();}
    Node account=target(root,label);
    if(requiresPin(account))throw new IOException("spotify_parent_pin_required");
    tap(account);
    for(int i=0;i<2;i++){SystemClock.sleep(350);root=menu();if(current(root).equals(label)){identity();return label;}}
    throw new IOException("spotify_account_switch_not_verified");
  }
  String confirmedAccount(Node menu) throws Exception {
    Node expander=accountExpander(menu);
    if(expander!=null){tap(expander);menu=tree();}
    String name=current(menu);
    if(name.isEmpty())throw new IOException("spotify_user_login_required");
    target(menu,name);
    return name;
  }
  boolean restore(){
    return restore(false);
  }
  boolean finishReturn(){
    try{
      if(focused(TrainingControls.PACKAGE)){finishCheck();return true;}
    }catch(Exception ignored){}
    return restore();
  }
  private void finishCheck(){
    SpotifyControlStore.checking(context,false);
    OverlayService.accountCheck(false);
  }
  boolean restore(boolean keepChecking){
    SpeedianceNavigation.open(context);
    // Account checks temporarily hide our overlay. Android can then deny a
    // service's background activity launch. Use the already-authorized local
    // shell solely to bring the existing manufacturer activity back, even
    // after the account-check deadline has expired.
    try{if(!focused(TrainingControls.PACKAGE))LocalAdb.shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n com.speediance.faraday/.MainActivity");}catch(Exception ignored){}
    try{command("rm -f "+PATH);}catch(Exception ignored){}
    boolean returned=false;int stable=0;
    try{for(int i=0;i<12;i++){stable=focused(TrainingControls.PACKAGE)?stable+1:0;if(stable>=4){returned=true;break;}SystemClock.sleep(150);}}catch(Exception ignored){}
    if(!keepChecking)finishCheck();return returned;
  }
}
