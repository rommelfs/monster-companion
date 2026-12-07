package de.monstercompanion.app;

import android.accessibilityservice.AccessibilityService;
import android.os.*;
import android.view.accessibility.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Reads Speediance UI and uses its native controls for training commands. */
public class TrainingAccessibilityService extends AccessibilityService {
  private static volatile TrainingAccessibilityService instance;
  private static final CommandParser.Command LOAD_ON=CommandParser.parse("Gewicht einschalten");
  private static final CommandParser.Command LOAD_OFF=CommandParser.parse("Gewicht ausschalten");
  private static final String LOAD_NOT_CONFIRMED="Einschalten nicht eindeutig bestätigt · Lastanzeige prüfen";
  final ThreadPoolExecutor reads = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(1));
  private final ExecutorService navigation=Executors.newSingleThreadExecutor();
  private final java.util.concurrent.atomic.AtomicBoolean openingTemplate=new java.util.concurrent.atomic.AtomicBoolean();

  @Override
  protected void onServiceConnected() {
    new SpotifyControlStore(this).invalidate();
    instance = this;
    OverlayService.accessibilityChanged();
    observeSpeedianceLanguage();
  }

  long spotifyScanAt;
  long languageScanAt;

  static void observeSpeedianceLanguage(){
    TrainingAccessibilityService service=instance;
    if(service!=null&&OverlayService.followsSpeedianceLanguage())service.inspectSpeedianceLanguage();
  }

  void inspectSpeedianceLanguage(){
    long now=SystemClock.uptimeMillis();
    if(now-languageScanAt<1500)return;
    languageScanAt=now;
    try{reads.execute(()->{
      AccessibilityNodeInfo root=getRootInActiveWindow();
      if(root==null)return;
      try{
        if(!TrainingControls.PACKAGE.contentEquals(String.valueOf(root.getPackageName())))return;
        boolean de=hasVisibleLabel(root,"Freies Training")||hasVisibleLabel(root,"Meine Vorlage");
        boolean en=hasVisibleLabel(root,"Free Lift")||hasVisibleLabel(root,"My Template");
        if(de!=en)CompanionLanguage.speediance(en?"en":"de");
      }catch(RuntimeException ignored){}finally{root.recycle();}
    });}catch(RejectedExecutionException ignored){}
  }

  private static boolean hasVisibleLabel(AccessibilityNodeInfo root,String value){
    List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByText(value);
    try{
      for(AccessibilityNodeInfo node:nodes){
        if(!node.isVisibleToUser())continue;
        for(String line:label(node).split("\\r?\\n"))if(line.trim().equalsIgnoreCase(value))return true;
      }
      return false;
    }finally{for(AccessibilityNodeInfo node:nodes)node.recycle();}
  }
  /** Detached, read-only Spotify tree. Never retains live nodes or reads other apps. */
  static LocalSpotifyUi.Node spotifyTree() throws java.io.IOException {
    TrainingAccessibilityService service=instance;if(service==null)return null;
    AccessibilityNodeInfo root=service.getRootInActiveWindow();if(root==null)return null;
    try{
      if(!"com.spotify.music".contentEquals(root.getPackageName()))return null;
      // Spotify's feed may contain a large off-screen tree. When its account
      // menu is open, copy only the header and adjacent account switcher.
      List<AccessibilityNodeInfo> markers=root.findAccessibilityNodeInfosByText("Profil ansehen");
      if(markers.isEmpty())markers=root.findAccessibilityNodeInfosByText("View profile");
      try{
        if(markers.size()==1){AccessibilityNodeInfo parent=markers.get(0).getParent();
          if(parent!=null)try{AccessibilityNodeInfo header=parent.getParent();if(header!=null)try{return copySpotify(header,null,0,new int[]{0},SystemClock.uptimeMillis()+6000);}finally{header.recycle();}}finally{parent.recycle();}
        }
        LocalSpotifyUi.Node controls=new LocalSpotifyUi.Node();
        for(String description:Arrays.asList("Zum Profil und zu den Einstellungen","Open profile and settings","Your profile and settings")){
          List<AccessibilityNodeInfo> matches=root.findAccessibilityNodeInfosByText(description);
          try{for(AccessibilityNodeInfo match:matches)if(description.contentEquals(match.getContentDescription()==null?"":match.getContentDescription())&&"com.spotify.music".contentEquals(match.getPackageName()==null?"":match.getPackageName()))controls.children.add(copySpotify(match,controls,0,new int[]{0},SystemClock.uptimeMillis()+1000));}finally{for(AccessibilityNodeInfo match:matches)match.recycle();}
        }
        // Some Spotify views do not index content descriptions for text
        // searches. Fall back to a bounded copy; do not treat an unindexed
        // profile button as a missing or verified account.
        return controls.children.isEmpty()?copySpotify(root,null,0,new int[]{0},SystemClock.uptimeMillis()+6000):controls;
      }finally{for(AccessibilityNodeInfo marker:markers)marker.recycle();}
    }finally{root.recycle();}
  }
  static LocalSpotifyUi.Node spotifySideHeader(android.graphics.Rect side) throws java.io.IOException {
    TrainingAccessibilityService service = instance;
    if (service == null) return null;
    AccessibilityNodeInfo root = service.getRootInActiveWindow();
    if (root == null) return null;
    try {
      if (!LocalSpotifyUi.PACKAGE.equals(String.valueOf(root.getPackageName()))) return null;
      android.graphics.Rect header = new android.graphics.Rect(side);
      header.bottom = header.top + header.height() / 3;
      return copySpotify(root, null, 0, new int[] {0}, SystemClock.uptimeMillis() + 450, header);
    } finally { root.recycle(); }
  }
  /** Reads the profile menu without scanning the Spotify feed while it loads. */
  static LocalSpotifyUi.Node spotifyAccountHeader() throws java.io.IOException {
    TrainingAccessibilityService service = instance;
    if (service == null) return null;
    AccessibilityNodeInfo root = service.getRootInActiveWindow();
    if (root == null) return null;
    try {
      if (!LocalSpotifyUi.PACKAGE.equals(String.valueOf(root.getPackageName()))) return null;
      List<AccessibilityNodeInfo> markers = root.findAccessibilityNodeInfosByText("Profil ansehen");
      if (markers.isEmpty()) markers = root.findAccessibilityNodeInfosByText("View profile");
      try {
        if (markers.size() != 1) return null;
        AccessibilityNodeInfo row = markers.get(0).getParent();
        if (row == null) return null;
        try {
          AccessibilityNodeInfo header = row.getParent();
          if (header == null) return null;
          try { return copySpotify(header, null, 0, new int[] {0}, SystemClock.uptimeMillis() + 700); }
          finally { header.recycle(); }
        } finally { row.recycle(); }
      } finally { for (AccessibilityNodeInfo marker : markers) marker.recycle(); }
    } finally { root.recycle(); }
  }

  /** Finds the coordinates of the labelled profile control in Spotify’s own pane. */
  static android.graphics.Rect spotifyProfileButton(android.graphics.Rect side) {
    TrainingAccessibilityService service = instance;
    if (service == null) return null;
    AccessibilityNodeInfo root = service.getRootInActiveWindow();
    if (root == null) return null;
    android.graphics.Rect header = new android.graphics.Rect(side);
    header.bottom = header.top + header.height() / 4;
    java.util.ArrayDeque<AccessibilityNodeInfo> pending = new java.util.ArrayDeque<>();
    pending.add(root);
    long deadline = SystemClock.uptimeMillis() + 700;
    int inspected = 0;
    try {
      while (!pending.isEmpty() && inspected++ < 120 && SystemClock.uptimeMillis() < deadline) {
        AccessibilityNodeInfo node = pending.remove();
        try {
          if (!LocalSpotifyUi.PACKAGE.equals(String.valueOf(node.getPackageName()))) continue;
          android.graphics.Rect bounds = new android.graphics.Rect();
          node.getBoundsInScreen(bounds);
          if (!bounds.isEmpty() && !android.graphics.Rect.intersects(bounds, header)) continue;
          if (!bounds.isEmpty() && header.contains(bounds) && node.isVisibleToUser()
              && node.isEnabled() && LocalSpotifyUi.isProfileControl(
                  LocalSpotifyUi.PACKAGE, String.valueOf(node.getContentDescription()))) {
            return bounds;
          }
          for (int i = 0; i < node.getChildCount() && pending.size() < 120
              && SystemClock.uptimeMillis() < deadline; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) pending.add(child);
          }
        } finally { node.recycle(); }
      }
      return null;
    } finally {
      while (!pending.isEmpty()) pending.remove().recycle();
    }
  }

  private static LocalSpotifyUi.Node copySpotify(AccessibilityNodeInfo source,LocalSpotifyUi.Node parent,int depth,int[] count,long deadline)throws java.io.IOException{
    return copySpotify(source,parent,depth,count,deadline,null);
  }
  private static LocalSpotifyUi.Node copySpotify(AccessibilityNodeInfo source,LocalSpotifyUi.Node parent,int depth,int[] count,long deadline,android.graphics.Rect region)throws java.io.IOException{
    if(depth>60||++count[0]>2500||SystemClock.uptimeMillis()>deadline)throw new java.io.IOException("spotify_tree_limit");
    android.graphics.Rect bounds=new android.graphics.Rect();source.getBoundsInScreen(bounds);
    if(region!=null&&!bounds.isEmpty()&&!android.graphics.Rect.intersects(bounds,region))return null;
    LocalSpotifyUi.Node n=new LocalSpotifyUi.Node();n.parent=parent;
    n.packageName=source.getPackageName()==null?"":source.getPackageName().toString();
    n.text=source.getText()==null?"":source.getText().toString();n.description=source.getContentDescription()==null?"":source.getContentDescription().toString();
    n.enabled=source.isEnabled();n.clickable=source.isClickable();n.bounds=bounds.toShortString();
    for(int i=0;i<source.getChildCount();i++){AccessibilityNodeInfo child=source.getChild(i);if(child!=null)try{
      LocalSpotifyUi.Node copy=copySpotify(child,n,depth+1,count,deadline,region);if(copy!=null)n.children.add(copy);
    }finally{child.recycle();}}
    return n;
  }
  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {
    if(TrainingControls.PACKAGE.contentEquals(String.valueOf(event.getPackageName()))){
      if(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        OverlayService.spotifyProfileWindowChanged();
      if(OverlayService.followsSpeedianceLanguage())inspectSpeedianceLanguage();
      return;
    }
    if(!"com.spotify.music".contentEquals(event.getPackageName()==null?"":event.getPackageName()))return;
    if(SpotifyControlStore.checking(this,event.getEventTime()))return;
    SpotifyControlStore wrapper=new SpotifyControlStore(this);if(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)wrapper.invalidate();
    if(SystemClock.elapsedRealtime()-spotifyScanAt<500)return;spotifyScanAt=SystemClock.elapsedRealtime();
    try{reads.execute(()->{AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null)return;try{if("com.spotify.music".contentEquals(root.getPackageName())){java.util.List<AccessibilityNodeInfo> markers=root.findAccessibilityNodeInfosByText("Profil ansehen");if(markers.isEmpty())markers=root.findAccessibilityNodeInfosByText("View profile");try{if(markers.size()==1){AccessibilityNodeInfo parent=markers.get(0).getParent();if(parent!=null)try{String name="";int names=0;for(int i=0;i<parent.getChildCount()&&i<12;i++){AccessibilityNodeInfo n=parent.getChild(i);if(n!=null)try{String value=label(n);if(!value.isEmpty()&&!value.equals("Profil ansehen")&&!value.equals("View profile")){name=value;names++;}}finally{n.recycle();}}if(names==1)wrapper.observe(name);}finally{parent.recycle();}}}finally{for(AccessibilityNodeInfo node:markers)node.recycle();}}}catch(RuntimeException ignored){}finally{root.recycle();}});}catch(RejectedExecutionException ignored){}
  }

  @Override
  public void onInterrupt() { new SpotifyControlStore(this).invalidate(); }

  @Override
  public void onDestroy() {
    if (instance == this) {
      new SpotifyControlStore(this).invalidate();
      instance = null;
    }
    OverlayService.accessibilityChanged();
    reads.shutdownNow();
    navigation.shutdownNow();
    super.onDestroy();
  }

  static final class Snapshot implements AutoCloseable {
    final ArrayList<AccessibilityNodeInfo> nodes = new ArrayList<>();
    final ArrayList<TrainingControls.Element> elements = new ArrayList<>();
    final ArrayList<Integer> parents = new ArrayList<>();
    final StringBuilder page = new StringBuilder();
    String packageName = "";
    final long deadline;
    boolean incomplete;

    Snapshot(long budgetMs){deadline=SystemClock.uptimeMillis()+budgetMs;}

    @Override
    public void close() {
      for (AccessibilityNodeInfo node : nodes) node.recycle();
    }
  }

  private static String label(AccessibilityNodeInfo node) {
    StringBuilder s = new StringBuilder();
    if (node.getText() != null) s.append(node.getText());
    if (node.getContentDescription() != null) s.append(' ').append(node.getContentDescription());
    return s.toString().trim();
  }

  private void walk(AccessibilityNodeInfo node, Snapshot snapshot, int depth, int parent) {
    if (node == null) return;
    if (snapshot.nodes.size() >= 700 || depth > 30 || SystemClock.uptimeMillis() >= snapshot.deadline) {
      snapshot.incomplete = true;
      node.recycle();
      return;
    }
    int index=snapshot.nodes.size();
    snapshot.nodes.add(node);
    snapshot.parents.add(parent);
    String own = label(node);
    if (node.isVisibleToUser() && snapshot.page.length() < 20000)
      snapshot.page.append(' ').append(own);
    boolean progress =
        node.getActionList()
            .contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    boolean click =
        node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
    String controlLabel = own;
    // A native clickable wrapper can contain one label; do not guess arbitrary
    // ancestors/coordinates.
    if (click && controlLabel.isEmpty() && node.getChildCount() == 1) {
      AccessibilityNodeInfo child = node.getChild(0);
      if (child != null) {
        controlLabel = label(child);
        child.recycle();
      }
    }
    AccessibilityNodeInfo.RangeInfo range = node.getRangeInfo();
    snapshot.elements.add(
        new TrainingControls.Element(
            controlLabel,
            node.isVisibleToUser(),
            node.isEnabled(),
            click,
            progress && range != null,
            range == null ? Float.NaN : range.getMin(),
            range == null ? Float.NaN : range.getMax()));
    int children=node.getChildCount();
    for (int i = 0; i < children; i++) {
      if(snapshot.nodes.size()>=700 || SystemClock.uptimeMillis()>=snapshot.deadline){snapshot.incomplete=true;break;}
      walk(node.getChild(i), snapshot, depth + 1,index);
    }
  }

  private Snapshot capture() {
    return capture(false);
  }

  private Snapshot capture(boolean requireFocusedWindow) {
    return capture(requireFocusedWindow,150);
  }

  static boolean spotifyColdStartHome() {
    TrainingAccessibilityService service = instance;
    if (service == null) return false;
    try (Snapshot view = service.capture(true, 450)) {
      return !view.incomplete && TrainingControls.templateListTarget(view.packageName, view.elements) >= 0;
    }
  }

  private Snapshot capture(boolean requireFocusedWindow,long budgetMs) {
    Snapshot snapshot = new Snapshot(budgetMs);
    AccessibilityNodeInfo root=null;
    java.util.List<AccessibilityWindowInfo> windows=getWindows();try{for(AccessibilityWindowInfo window:windows)if(window.isFocused()){root=window.getRoot();break;}}finally{for(AccessibilityWindowInfo window:windows)window.recycle();}
    if(root==null&&!requireFocusedWindow)root=getRootInActiveWindow();
    if (root == null) return snapshot;
    String packageName = String.valueOf(root.getPackageName());
    if (!TrainingControls.PACKAGE.equals(packageName)) {
      root.recycle();
      return snapshot;
    }
    snapshot.packageName = packageName;
    try {walk(root, snapshot, 0,-1);return snapshot;}
    catch(RuntimeException failure){snapshot.close();throw failure;}
  }

  private String apply(CommandParser.Command command) {
    PowerManager power = getSystemService(PowerManager.class);
    if (!power.isInteractive()) return "Bildschirm ist aus · kein Befehl ausgeführt";
    try (Snapshot snapshot = capture()) {
      if(snapshot.incomplete)return "Trainingsansicht zu aufwendig · keine Aktion ausgeführt";
      TrainingControls.Decision decision =
          TrainingControls.choose(
              snapshot.packageName, snapshot.page.toString(), snapshot.elements, command);
      if (decision.index < 0) return decision.message;
      AccessibilityNodeInfo node = snapshot.nodes.get(decision.index);
      if (!node.refresh() || !node.isEnabled() || !node.isVisibleToUser())
        return "Ansicht hat sich geändert · bitte erneut sprechen";
      if(Thread.currentThread().isInterrupted() || SystemClock.uptimeMillis()>=snapshot.deadline)
        return "Trainingsansicht nicht rechtzeitig bestätigt · keine Aktion ausgeführt";
      if((command.action.equals("load_on")||command.action.equals("load_off"))&&!TrainingControls.loadLabel(command.action,label(node)))return "Lastzustand hat sich geändert · keine Aktion";
      boolean accepted;
      if (decision.progress) {
        Bundle args = new Bundle();
        args.putFloat(
            AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, command.kilograms.floatValue());
        accepted =
            node.performAction(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), args);
      } else accepted = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
      return accepted ? decision.message : "Speediance hat die Bedienaktion nicht angenommen";
    } catch (RuntimeException e) {
      return "Trainingsansicht nicht lesbar · bitte am Gerät prüfen";
    }
  }

  private static String call(Callable<String> action) {
    TrainingAccessibilityService service = instance;
    if (service == null) return "Bitte die Monster-Companion-Bedienungshilfe aktivieren";
    FutureTask<String> result = new FutureTask<>(action);
    try {
      service.reads.execute(result);
      return result.get(2, TimeUnit.SECONDS);
    } catch (Exception e) {
      result.cancel(true);
      service.reads.purge();
      return "Keine eindeutige Rückmeldung · Anzeige am Gerät prüfen";
    }
  }

  public static String execute(CommandParser.Command command) {
    if(WeightControlSafety.blocked(command.action))return WeightControlSafety.message();
    if(CommandParser.weightChange(command.action))return "Gewichtssteuerung benötigt den eigenen lokalen Adapter";
    if(command.action.equals("load_off"))return deactivateLoad();
    TrainingAccessibilityService service = instance;
    return call(() -> service.apply(command));
  }

  public static String weightState(){
    return weightState(false);
  }

  static String adjustableWeightState(){return weightState(true);}

  static String guidedCourseSlot() {
    TrainingAccessibilityService service = instance;
    return call(() -> {
      try (Snapshot view = service.capture(true, 550)) {
        PowerManager power = service.getSystemService(PowerManager.class);
        if (!power.isInteractive() || view.incomplete || !TrainingControls.PACKAGE.equals(view.packageName))
          return "{}";
        JSONObject slot = GuidedWeightUi.active(view.elements);
        if (slot == null || GuidedWeightUi.hasSetRows(view.elements)
            || TrainingControls.motorFault(CommandParser.normalize(view.page.toString())))
          return "{}";
        TrainingControls.Decision idle = loadOnDecision(view);
        if (idle.index < 0 || view.elements.stream().anyMatch(element ->
            element.visible && TrainingControls.loadLabel("load_off", element.label)))
          return "{}";
        return slot.put("window_id", view.nodes.get(idle.index).getWindowId()).toString();
      }
    });
  }

  private static String weightState(boolean allowGuided){
    TrainingAccessibilityService service=instance;
    return call(()->{
      try(Snapshot snapshot=service.capture(true,allowGuided?550:150)){
        return service.inspectWeight(snapshot,loadOnDecision(snapshot),allowGuided).toString();
      }catch(Exception failure){return "{\"error\":\"Trainingsansicht nicht rechtzeitig lesbar · keine Änderung\"}";}
    });
  }

  private static TrainingControls.Decision loadOnDecision(Snapshot snapshot){
    return TrainingControls.choose(snapshot.packageName,snapshot.page.toString(),snapshot.elements,LOAD_ON);
  }

  private JSONObject inspectWeight(Snapshot snapshot,TrainingControls.Decision idle)throws Exception{
    return inspectWeight(snapshot,idle,false);
  }

  private JSONObject inspectWeight(Snapshot snapshot,TrainingControls.Decision idle,boolean allowGuided)throws Exception{
        if(!getSystemService(PowerManager.class).isInteractive()||snapshot.incomplete)throw new IllegalStateException();
        String page=CommandParser.normalize(snapshot.page.toString());
        if(TrainingControls.motorFault(page))return new JSONObject().put("error","Speediance meldet einen Motorfehler · keine Änderung");
        String contextError=TrainingControls.weightContextError(snapshot.packageName,snapshot.elements);
        JSONObject guided=allowGuided&&contextError!=null&&TrainingControls.PACKAGE.equals(snapshot.packageName)
            ?GuidedWeightUi.active(snapshot.elements):null;
        if(contextError!=null&&guided==null)return new JSONObject().put("error",contextError);
        boolean stopVisible=snapshot.elements.stream().anyMatch(element->element.visible&&TrainingControls.loadLabel("load_off",element.label));
        if(idle.index<0||stopVisible||!page.matches("(?s).*\\bkg\\b.*")||page.matches("(?s).*\\b(lb|lbs|pfund)\\b.*"))return new JSONObject().put("error","Last aus und kg-Anzeige nicht eindeutig bestätigt");
        JSONObject found=null;
        for(AccessibilityNodeInfo node:snapshot.nodes){
          if(!node.isVisibleToUser()||!node.isEnabled()||!node.isScrollable()||!"android.widget.HorizontalScrollView".contentEquals(node.getClassName()))continue;
          int count=node.getChildCount();if(count<5||count>64)continue;
          android.graphics.Rect box=new android.graphics.Rect();node.getBoundsInScreen(box);org.json.JSONArray values=new org.json.JSONArray();boolean valid=true;Double current=null;double previous=-1;int end=-1;
          for(int i=0;i<count;i++){
            AccessibilityNodeInfo child=node.getChild(i);
            try{
              if(child==null||!label(child).replace(',','.').matches("[0-9]+(?:\\.[0-9]+)?")){valid=false;break;}
              android.graphics.Rect b=new android.graphics.Rect();child.getBoundsInScreen(b);if(!child.isVisibleToUser()||b.width()<=0||b.height()<=0)continue;
              double value=Double.parseDouble(label(child).replace(',','.'));
              if(!Double.isFinite(value)||value<0||value>110||b.left<box.left||b.right>box.right||b.top<box.top||b.bottom>box.bottom||end>b.left||(previous>=0&&value-previous!=.5&&value-previous!=1)){valid=false;break;}
              if(b.left<box.centerX()&&box.centerX()<b.right){if(current!=null){valid=false;break;}current=value;}
              values.put(new org.json.JSONArray().put(value).put(new org.json.JSONArray().put(b.left).put(b.top).put(b.right).put(b.bottom)));previous=value;end=b.right;
            }finally{if(child!=null)child.recycle();}
          }
          if(!valid||values.length()<5||current==null)continue;if(found!=null)return new JSONObject().put("error","Mehrere Gewichtsregler sichtbar · keine Änderung");
          android.graphics.Rect load=new android.graphics.Rect();snapshot.nodes.get(idle.index).getBoundsInScreen(load);
          boolean standard=false;
          int mainLabels=0;
          for(TrainingControls.Element element:snapshot.elements)if(element.visible){
            String name=CommandParser.normalize(element.label);
            standard|=name.equals("standard");
            if(TrainingControls.mainWeightKgLabel(element.label))mainLabels++;
          }
          found=new JSONObject().put("package",snapshot.packageName).put("load_off",true).put("unit","kg").put("current_kg",current)
              .put("bounds",new org.json.JSONArray().put(box.left).put(box.top).put(box.right).put(box.bottom)).put("values",values)
              .put("window_id",node.getWindowId()).put("standard_main_ready",standard&&mainLabels==1&&TrainingControls.freeLiftReady(snapshot.elements)&&load.top-box.bottom>=20);
          if(guided!=null){
            android.graphics.Rect button=new android.graphics.Rect(378,1800,702,1920);
            int combined=GuidedWeightUi.COMBINED.equals(guided.getString("side"))?1:0;
            if(!standard||mainLabels!=combined||!load.equals(button)||GuidedWeightUi.hasSetRows(snapshot.elements))
              return new JSONObject().put("error","Geführtes Training oder Last aus nicht eindeutig bestätigt");
            guided.put("window_id",node.getWindowId());
            found.put("guided",guided);
          }
        }
        return found==null?new JSONObject().put("error","Kein eindeutiger sichtbarer kg-Wähler"):found;
  }

  static boolean guidedTouchClear(int windowId,int x1,int x2,int y){
    TrainingAccessibilityService service=instance;
    return "clear".equals(call(()->{
      List<AccessibilityWindowInfo> windows=service.getWindows();
      try{
        int layer=Integer.MIN_VALUE;
        for(AccessibilityWindowInfo window:windows){
          if(window.getId()==windowId&&window.isFocused())layer=window.getLayer();
        }
        if(layer==Integer.MIN_VALUE)return "blocked";
        android.graphics.Rect touch=new android.graphics.Rect(Math.min(x1,x2),y,Math.max(x1,x2)+1,y+1);
        android.graphics.Rect other=new android.graphics.Rect();
        for(AccessibilityWindowInfo window:windows){
          if(window.getLayer()<=layer)continue;
          window.getBoundsInScreen(other);
          if(android.graphics.Rect.intersects(touch,other))return "blocked";
        }
        return "clear";
      }finally{for(AccessibilityWindowInfo window:windows)window.recycle();}
    }));
  }

  static String activateLoad(int window,double storedKg,BooleanSupplier permitted){
    return activateLoad(window,storedKg,null,permitted);
  }

  static String activateLoad(int window,double storedKg,JSONObject slot,BooleanSupplier permitted){
    TrainingAccessibilityService service=instance;
    return call(()->{
      boolean attempted=false;
      try(Snapshot snapshot=service.capture(true,slot==null?150:550)){
        TrainingControls.Decision decision=loadOnDecision(snapshot);
        JSONObject state=service.inspectWeight(snapshot,decision,slot!=null);
        if(state.has("error"))return state.getString("error");
        if(slot==null)LocalControlRules.requireLoadActivationWeight(state,window,storedKg);
        else GuidedWeightUi.requireLoadActivation(state,slot,storedKg);
        AccessibilityNodeInfo button=snapshot.nodes.get(decision.index);
        if(!button.refresh()||button.getWindowId()!=window||!button.isVisibleToUser()||!button.isEnabled()
            ||!TrainingControls.loadLabel("load_on",label(button))
            ||!button.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
            ||instance!=service||Thread.currentThread().isInterrupted()||SystemClock.uptimeMillis()>=snapshot.deadline
            ||!permitted.getAsBoolean())return "Einschalten abgebrochen · Lastanzeige prüfen";
        attempted=true;
        if(!button.performAction(AccessibilityNodeInfo.ACTION_CLICK))return LOAD_NOT_CONFIRMED;
      }catch(IllegalArgumentException failure){
        return attempted?LOAD_NOT_CONFIRMED:failure.getMessage();
      }catch(Exception failure){
        return attempted?LOAD_NOT_CONFIRMED:"Trainingsansicht nicht rechtzeitig lesbar · keine Änderung";
      }

      long until=SystemClock.uptimeMillis()+1200;
      while(instance==service&&!Thread.currentThread().isInterrupted()&&SystemClock.uptimeMillis()<until){
        try(Snapshot snapshot=service.capture(true)){
          if(service.getSystemService(PowerManager.class).isInteractive()
              &&displayedLoadState(snapshot,window,slot,"load_off"))
            return "Last an · von Speediance bestätigt";
        }catch(RuntimeException failure){return LOAD_NOT_CONFIRMED;}
        SystemClock.sleep(65);
      }
      return LOAD_NOT_CONFIRMED;
    });
  }

  private static boolean displayedLoadState(Snapshot snapshot,int window,JSONObject slot,String button){
    String page=CommandParser.normalize(snapshot.page.toString());
    if(snapshot.incomplete||!TrainingControls.PACKAGE.equals(snapshot.packageName)
        ||TrainingControls.motorFault(page))return false;
    try{
      if(slot!=null&&!GuidedWeightUi.sameSet(slot,GuidedWeightUi.activeSet(snapshot.elements)))return false;
    }catch(Exception invalid){return false;}
    String opposite=button.equals("load_off")?"load_on":"load_off";
    int matches=0;
    for(int i=0;i<snapshot.elements.size();i++){
      TrainingControls.Element element=snapshot.elements.get(i);
      if(!element.visible||!element.enabled||!element.click)continue;
      if(TrainingControls.loadLabel(opposite,element.label))return false;
      if(TrainingControls.loadLabel(button,element.label)){
        if(snapshot.nodes.get(i).getWindowId()!=window)return false;
        matches++;
      }
    }
    return matches==1;
  }

  private static String deactivateLoad(){
    TrainingAccessibilityService service=instance;
    return call(()->{
      JSONObject slot;
      int window;
      try(Snapshot snapshot=service.capture(true,550)){
        if(!service.getSystemService(PowerManager.class).isInteractive()||snapshot.incomplete)
          return "Lastzustand nicht eindeutig · keine Aktion ausgeführt";
        TrainingControls.Decision result=TrainingControls.choose(snapshot.packageName,
            snapshot.page.toString(),snapshot.elements,LOAD_OFF);
        if(result.index<0)return result.message;
        slot=GuidedWeightUi.activeSet(snapshot.elements);
        AccessibilityNodeInfo button=snapshot.nodes.get(result.index);
        window=button.getWindowId();
        if(!button.refresh()||!TrainingControls.loadLabel("load_off",label(button))
            ||!clickNavigation(snapshot,result.index))return "Ausschalten nicht bestätigt · Lastanzeige prüfen";
      }
      long until=SystemClock.uptimeMillis()+1000;
      do{
        try(Snapshot snapshot=service.capture(true)){
          if(displayedLoadState(snapshot,window,slot,"load_on"))return "Last aus · von Speediance bestätigt";
        }
        SystemClock.sleep(65);
      }while(instance==service&&!Thread.currentThread().isInterrupted()&&SystemClock.uptimeMillis()<until);
      return "Ausschalten nicht bestätigt · Lastanzeige prüfen";
    });
  }

  private JSONObject guidedControlSlot(Snapshot snapshot)throws Exception{
    if(!getSystemService(PowerManager.class).isInteractive()||snapshot.incomplete
        ||!TrainingControls.PACKAGE.equals(snapshot.packageName)||GuidedWeightUi.hasSetRows(snapshot.elements)
        ||TrainingControls.motorFault(snapshot.page.toString()))return null;
    JSONObject slot=GuidedWeightUi.activeSet(snapshot.elements);
    if(slot==null)return null;
    TrainingControls.Decision off=loadOnDecision(snapshot), on=TrainingControls.choose(
        snapshot.packageName,snapshot.page.toString(),snapshot.elements,LOAD_OFF);
    int index=off.index>=0?off.index:on.index;
    if(index<0)return null;
    return slot.put("window_id",snapshot.nodes.get(index).getWindowId()).put("load_off",off.index>=0);
  }

  static String guidedControlState(){
    TrainingAccessibilityService service=instance;
    return call(()->{
      try(Snapshot snapshot=service.capture(true,550)){
        JSONObject slot=service.guidedControlSlot(snapshot);
        return slot==null?"{}":slot.toString();
      }
    });
  }

  static boolean clickGuidedControl(String action,JSONObject slot,BooleanSupplier permitted){
    TrainingAccessibilityService service=instance;
    return "clicked".equals(call(()->{
      try(Snapshot snapshot=service.capture(true,550)){
        JSONObject active=service.guidedControlSlot(snapshot);
        if(!GuidedWeightUi.sameSet(slot,active)||active.getInt("window_id")!=slot.getInt("window_id")
            ||(!action.equals("workout_pause")&&!active.getBoolean("load_off")))return "blocked";
        int x;
        switch(action){
          case "workout_pause":case "workout_resume":x=843;break;
          case "previous_set":x=795;break;
          case "next_set":x=891;break;
          case "guided_overview":x=84;break;
          case "guided_end":x=27;break;
          default:return "blocked";
        }
        android.graphics.Rect expected=new android.graphics.Rect(x,69,x+42,111);
        android.graphics.Rect bounds=new android.graphics.Rect();
        int found=-1;
        for(int i=0;i<snapshot.nodes.size();i++){
          AccessibilityNodeInfo node=snapshot.nodes.get(i);
          TrainingControls.Element element=snapshot.elements.get(i);
          if(!element.visible||!element.enabled||!element.click||!element.label.isEmpty()
              ||node.getWindowId()!=active.getInt("window_id")
              ||!"android.widget.ImageView".contentEquals(node.getClassName()))continue;
          node.getBoundsInScreen(bounds);
          if(!expected.equals(bounds))continue;
          if(found>=0)return "blocked";
          found=i;
        }
        return found>=0&&instance==service&&permitted.getAsBoolean()
            &&clickNavigation(snapshot,found)?"clicked":"blocked";
      }
    }));
  }

  static String stepGuidedExercise(JSONObject slot,int direction,String expanded,boolean allowScroll,
      JSONObject approved,BooleanSupplier permitted){
    TrainingAccessibilityService service=instance;
    return call(()->{
      try(Snapshot snapshot=service.capture(true,550)){
        JSONObject result=new JSONObject();
        if(snapshot.incomplete||!TrainingControls.PACKAGE.equals(snapshot.packageName)
            ||!service.getSystemService(PowerManager.class).isInteractive()
            ||TrainingControls.motorFault(snapshot.page.toString()))return "{}";
        int window=slot.getInt("window_id"),current=-1;
        for(int i=0;i<snapshot.elements.size();i++){
          TrainingControls.Element element=snapshot.elements.get(i);
          if(!element.visible)continue;
          if(TrainingControls.loadLabel("load_on",element.label)||TrainingControls.loadLabel("load_off",element.label))return "{}";
          if(!exerciseCardNode(snapshot,i,window))continue;
          java.util.regex.Matcher card=GuidedWeightUi.exerciseCard(element.label);
          if(!card.matches()||!card.group(1).equals(slot.getString("exercise")))continue;
          if(current>=0)return result.put("status","ambiguous").toString();
          if(Integer.parseInt(card.group(2))==slot.getInt("set_count"))current=i;
        }
        if(current<0||!GuidedWeightUi.hasSetRows(snapshot.elements))return "{}";

        int list=snapshot.parents.get(current);
        List<Integer> children=new ArrayList<>();
        for(int i=list+1;i<snapshot.parents.size();i++)if(snapshot.parents.get(i)==list)children.add(i);
        int targetPosition=children.indexOf(current)+direction;
        if(targetPosition<0||targetPosition>=children.size()
            ||!snapshot.elements.get(children.get(targetPosition)).visible){
          if(approved==null&&expanded.isEmpty()&&allowScroll&&permitted.getAsBoolean()&&instance==service
              &&scrollExerciseList(snapshot,list,window,direction))return result.put("status","scrolled").toString();
          return result.put("status","unavailable").toString();
        }
        int target=children.get(targetPosition);
        java.util.regex.Matcher card=GuidedWeightUi.exerciseCard(snapshot.elements.get(target).label);
        if(!exerciseCardNode(snapshot,target,window)||!card.matches()
            ||card.group(1).equals(slot.getString("exercise")))return result.put("status","ambiguous").toString();
        String exercise=card.group(1);
        if(!expanded.isEmpty()&&!expanded.equals(exercise))return result.put("status","ambiguous").toString();
        int setCount=Integer.parseInt(card.group(2));
        if(approved!=null&&(!exercise.equals(approved.getString("exercise"))||setCount!=approved.getInt("set_count")))
          return result.put("status","ambiguous").toString();

        int first=-1;
        for(int i=target+1;i<snapshot.elements.size()&&descendsFrom(snapshot,i,target);i++){
          TrainingControls.Element element=snapshot.elements.get(i);
          if(!element.visible||!element.enabled||!element.click||snapshot.nodes.get(i).getWindowId()!=window
              ||!"android.widget.ImageView".contentEquals(snapshot.nodes.get(i).getClassName())
              ||!GuidedWeightUi.firstSetRow(element.label))continue;
          if(first>=0)return result.put("status","ambiguous").toString();
          first=i;
        }
        if(first<0&&(!expanded.isEmpty()||approved!=null))return "{}";
        result.put("exercise",exercise).put("set_count",setCount);
        if(first>=0&&approved==null)return result.put("status","ready").toString();
        if(instance!=service||!permitted.getAsBoolean()||!clickNavigation(snapshot,first<0?target:first))
          return result.put("status","unavailable").toString();
        return result.put("status",first<0?"expanded":"selected").toString();
      }
    });
  }

  private static boolean exerciseCardNode(Snapshot snapshot,int i,int window){
    TrainingControls.Element element=snapshot.elements.get(i);
    AccessibilityNodeInfo node=snapshot.nodes.get(i);
    return element.visible&&element.enabled&&element.click&&snapshot.parents.get(i)>=0
        &&node.getWindowId()==window&&"android.view.View".contentEquals(node.getClassName());
  }

  private static boolean descendsFrom(Snapshot snapshot,int i,int parent){
    for(int ancestor=snapshot.parents.get(i);ancestor>=parent;ancestor=snapshot.parents.get(ancestor))
      if(ancestor==parent)return true;
    return false;
  }

  private static boolean scrollExerciseList(Snapshot snapshot,int list,int window,int direction){
    AccessibilityNodeInfo.AccessibilityAction action=direction>0?AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD
        :AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD;
    for(int i=list;i>=0;i=snapshot.parents.get(i)){
      AccessibilityNodeInfo node=snapshot.nodes.get(i);
      android.graphics.Rect bounds=new android.graphics.Rect();
      node.getBoundsInScreen(bounds);
      if(bounds.right>750||bounds.width()<650||bounds.height()<300)break;
      if(node.getWindowId()==window&&node.getActionList().contains(action)&&node.refresh()
          &&node.isVisibleToUser()&&node.isEnabled()&&SystemClock.uptimeMillis()<snapshot.deadline)
        return node.performAction(action.getId());
    }
    return false;
  }

  public static String checkConnection() {
    TrainingAccessibilityService service = instance;
    return call(
        () -> {
          try (Snapshot snapshot = service.capture()) {
            if(snapshot.incomplete)return "Trainingsansicht nur teilweise lesbar · keine Aktion verfügbar";
            if (snapshot.nodes.isEmpty()) return "Bedienungshilfe aktiv · bitte Speediance öffnen";
            int ranges = 0, rest = 0;
            for (TrainingControls.Element element : snapshot.elements) {
              if (element.visible && element.enabled && element.progress) ranges++;
              if (element.click
                  && CommandParser.normalize(element.label).equals("pause uberspringen")) rest++;
            }
            return "Speediance lesbar · " + ranges + " Regler · " + rest + " Pausentasten";
          }
        });
  }

  static boolean available(){return instance!=null;}
  static void openTemplate(String profile,String name){
    TrainingAccessibilityService service=instance;
    if(service==null||!TrainingControls.validTemplateName(name)||!service.openingTemplate.compareAndSet(false,true))return;
    try{
      service.navigation.execute(()->{
        String status;
        try{status=service.navigateTemplate(profile,name);}
        catch(RuntimeException failure){status="Vorlage in „Meine Vorlage“ öffnen · "+name;}
        finally{service.openingTemplate.set(false);}
        String feedback=status;
        new Handler(Looper.getMainLooper()).post(()->android.widget.Toast.makeText(service,feedback,android.widget.Toast.LENGTH_LONG).show());
      });
    }catch(RejectedExecutionException stopped){service.openingTemplate.set(false);}
  }

  private String navigateTemplate(String profile,String name){
    long deadline=SystemClock.uptimeMillis()+6500;
    boolean listOpened=false,templateOpened=false;
    while(instance==this&&!Thread.currentThread().isInterrupted()&&SystemClock.uptimeMillis()<deadline){
      JSONObject active=new ActiveProfileStore(this).current();
      if(active==null||!profile.equals(active.optString("profile_id")))return "Speediance-Profil nicht bestätigt · Vorlage bitte manuell öffnen";
      try(Snapshot snapshot=capture(true,650)){
        if(!snapshot.incomplete){
          if(TrainingControls.templateDetails(snapshot.packageName,name,snapshot.elements))return "Gespeicherte Vorlage geöffnet";
          int template=TrainingControls.templateTarget(snapshot.packageName,name,snapshot.elements);
          int list=TrainingControls.templateListTarget(snapshot.packageName,snapshot.elements);
          if(!templateOpened&&template>=0){
            if(!clickNavigation(snapshot,template))break;
            templateOpened=true;
          }else if(!listOpened&&!templateOpened&&list>=0){
            if(!clickNavigation(snapshot,list))break;
            listOpened=true;
          }
        }
      }
      SystemClock.sleep(200);
    }
    return "Vorlage in „Meine Vorlage“ öffnen · "+name;
  }

  private static boolean clickNavigation(Snapshot snapshot,int index){
    AccessibilityNodeInfo node=snapshot.nodes.get(index);
    return node.refresh()&&node.isVisibleToUser()&&node.isEnabled()
        &&TrainingControls.PACKAGE.contentEquals(node.getPackageName())
        &&snapshot.elements.get(index).label.equals(label(node))
        &&node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        &&!Thread.currentThread().isInterrupted()&&SystemClock.uptimeMillis()<snapshot.deadline
        &&node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
  }
  public static String describeContext() {
    TrainingAccessibilityService service = instance;
    return call(
        () -> {
          PowerManager power = service.getSystemService(PowerManager.class);
          if (!power.isInteractive()) return "Bildschirm ist aus · keine Trainingsaktion verfügbar";
          try (Snapshot snapshot = service.capture()) {
            if(snapshot.incomplete)return "Trainingsansicht nur teilweise lesbar · keine Aktion verfügbar";
            return TrainingControls.describe(
                snapshot.packageName, snapshot.page.toString(), snapshot.elements);
          }
        });
  }
}
