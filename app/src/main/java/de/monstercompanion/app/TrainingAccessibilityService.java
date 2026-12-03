package de.monstercompanion.app;

import android.accessibilityservice.AccessibilityService;
import android.os.*;
import android.view.accessibility.*;
import java.util.*;
import java.util.concurrent.*;

/** Reads only Speediance UI, and performs a single explicit native UI action per command. */
public class TrainingAccessibilityService extends AccessibilityService {
  private static volatile TrainingAccessibilityService instance;
  final ThreadPoolExecutor reads = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(1));

  @Override
  protected void onServiceConnected() {
    instance = this;
    OverlayService.accessibilityChanged();
  }

  long spotifyScanAt;
  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {
    if(!"com.spotify.music".contentEquals(event.getPackageName()==null?"":event.getPackageName()))return;
    if(SpotifyControlStore.checking(this,event.getEventTime()))return;
    SpotifyControlStore wrapper=new SpotifyControlStore(this);if(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)wrapper.invalidate();
    if(SystemClock.elapsedRealtime()-spotifyScanAt<500)return;spotifyScanAt=SystemClock.elapsedRealtime();
    try{reads.execute(()->{AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null)return;try{if("com.spotify.music".contentEquals(root.getPackageName())){java.util.List<AccessibilityNodeInfo> markers=root.findAccessibilityNodeInfosByText("Profil ansehen");if(markers.isEmpty())markers=root.findAccessibilityNodeInfosByText("View profile");try{if(markers.size()==1){AccessibilityNodeInfo parent=markers.get(0).getParent();if(parent!=null)try{String name="";int names=0;for(int i=0;i<parent.getChildCount()&&i<12;i++){AccessibilityNodeInfo n=parent.getChild(i);if(n!=null)try{String value=label(n);if(!value.isEmpty()&&!value.equals("Profil ansehen")&&!value.equals("View profile")){name=value;names++;}}finally{n.recycle();}}if(names==1)wrapper.observe(name);}finally{parent.recycle();}}}finally{for(AccessibilityNodeInfo node:markers)node.recycle();}}}catch(RuntimeException ignored){}finally{root.recycle();}});}catch(RejectedExecutionException ignored){}
  }

  @Override
  public void onInterrupt() {}

  @Override
  public void onDestroy() {
    if (instance == this) instance = null;
    OverlayService.accessibilityChanged();
    reads.shutdownNow();
    super.onDestroy();
  }

  static final class Snapshot implements AutoCloseable {
    final ArrayList<AccessibilityNodeInfo> nodes = new ArrayList<>();
    final ArrayList<TrainingControls.Element> elements = new ArrayList<>();
    final StringBuilder page = new StringBuilder();
    String packageName = "";
    final long deadline = SystemClock.uptimeMillis() + 150;
    boolean incomplete;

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

  private void walk(AccessibilityNodeInfo node, Snapshot snapshot, int depth) {
    if (node == null) return;
    if (snapshot.nodes.size() >= 700 || depth > 30 || SystemClock.uptimeMillis() >= snapshot.deadline) {
      snapshot.incomplete = true;
      node.recycle();
      return;
    }
    snapshot.nodes.add(node);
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
      walk(node.getChild(i), snapshot, depth + 1);
    }
  }

  private Snapshot capture() {
    Snapshot snapshot = new Snapshot();
    AccessibilityNodeInfo root=null;
    java.util.List<AccessibilityWindowInfo> windows=getWindows();try{for(AccessibilityWindowInfo window:windows)if(window.isFocused()){root=window.getRoot();break;}}finally{for(AccessibilityWindowInfo window:windows)window.recycle();}
    if(root==null)root=getRootInActiveWindow();
    if (root == null) return snapshot;
    String packageName = String.valueOf(root.getPackageName());
    if (!TrainingControls.PACKAGE.equals(packageName)) {
      root.recycle();
      return snapshot;
    }
    snapshot.packageName = packageName;
    try {walk(root, snapshot, 0);return snapshot;}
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
      if(decision.index<0&&command.action.equals("weight_set"))return setVisibleWeight(command,snapshot);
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

  static final class Wheel {
    AccessibilityNodeInfo node;android.graphics.Rect bounds;Integer delta;double current;
  }
  Wheel wheel(Snapshot snapshot,double target){Wheel found=null;
    for(AccessibilityNodeInfo node:snapshot.nodes){if(!node.isVisibleToUser()||!node.isEnabled()||!node.isScrollable()||!"android.widget.HorizontalScrollView".contentEquals(node.getClassName()))continue;
      android.graphics.Rect bounds=new android.graphics.Rect();node.getBoundsInScreen(bounds);int count=node.getChildCount();if(count<5||count>64)continue;double[] values=new double[count];int[] left=new int[count],right=new int[count];boolean valid=true;
      for(int i=0;i<count;i++){AccessibilityNodeInfo child=node.getChild(i);try{if(child==null||!child.isVisibleToUser()){valid=false;break;}String text=label(child).replace(',','.');if(!text.matches("[0-9]+(?:\\.[0-9]+)?")){valid=false;break;}values[i]=Double.parseDouble(text);android.graphics.Rect b=new android.graphics.Rect();child.getBoundsInScreen(b);left[i]=b.left;right[i]=b.right;}finally{if(child!=null)child.recycle();}}
      if(!valid)continue;Integer delta=WeightWheelGeometry.delta(values,left,right,bounds.left,bounds.right,target);if(delta==null)continue;if(found!=null)return null;found=new Wheel();found.node=node;found.bounds=bounds;found.delta=delta;for(int i=0;i<count;i++)if(left[i]<=bounds.centerX()&&right[i]>=bounds.centerX())found.current=values[i];
    }return found;
  }
  private String setVisibleWeight(CommandParser.Command command,Snapshot snapshot){
    if(command.kilograms==null||!Double.isFinite(command.kilograms)||command.kilograms<=0||command.kilograms>110||Math.abs(command.kilograms*2-Math.rint(command.kilograms*2))>.0001)return "Zielgewicht nicht eindeutig";
    TrainingControls.Decision idle=TrainingControls.choose(snapshot.packageName,snapshot.page.toString(),snapshot.elements,CommandParser.parse("Gewicht einschalten"));
    if(idle.index<0)return "Gewicht nur bei eindeutig ausgeschalteter Last einstellbar · keine Änderung";
    Wheel wheel=wheel(snapshot,command.kilograms);if(wheel==null)return "Ziel nicht eindeutig im sichtbaren kg-Wähler · bitte den Bereich am Gerät wählen";
    if(wheel.delta==0)return "Gewicht ist bereits auf "+command.kilograms+" kg eingestellt";
    AccessibilityNodeInfo load=snapshot.nodes.get(idle.index);if(!load.refresh()||!TrainingControls.loadLabel("load_on",label(load))||!wheel.node.refresh()||Thread.currentThread().isInterrupted()||SystemClock.uptimeMillis()>=snapshot.deadline)return "Ansicht geändert · kein Gewicht gesetzt";
    final java.util.concurrent.CountDownLatch finished=new java.util.concurrent.CountDownLatch(1);final boolean[] moved={false};int x=wheel.bounds.centerX(),y=wheel.bounds.centerY();android.graphics.Path drag=new android.graphics.Path();drag.moveTo(x,y);drag.lineTo(x+wheel.delta,y);
    final android.accessibilityservice.GestureDescription.StrokeDescription stroke=new android.accessibilityservice.GestureDescription.StrokeDescription(drag,0,600,false);
    android.accessibilityservice.GestureDescription gesture=new android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build();
    final String[] gestureState={"keine Rückmeldung"};
    boolean sent=dispatchGesture(gesture,new GestureResultCallback(){@Override public void onCancelled(android.accessibilityservice.GestureDescription g){gestureState[0]="von Android abgebrochen";finished.countDown();}@Override public void onCompleted(android.accessibilityservice.GestureDescription g){moved[0]=true;finished.countDown();}},null);
    try{if(!sent)return "Android hat die Gewichtsbedienung abgelehnt";if(!finished.await(1100,TimeUnit.MILLISECONDS)||!moved[0])return "Gewichtsbedienung "+gestureState[0]+" · keine Bestätigung";Thread.sleep(250);try(Snapshot after=capture()){Wheel read=wheel(after,command.kilograms);TrainingControls.Decision off=TrainingControls.choose(after.packageName,after.page.toString(),after.elements,CommandParser.parse("Gewicht einschalten"));if(!after.incomplete&&read!=null&&off.index>=0&&Math.abs(read.current-command.kilograms)<.0001)return "Gewicht auf "+command.kilograms+" kg zurückgelesen · Last bleibt aus";}}
    catch(InterruptedException interrupted){Thread.currentThread().interrupt();}return "Zielgewicht nicht zurückgelesen · bitte Anzeige am Gerät prüfen";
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
    TrainingAccessibilityService service = instance;
    return call(() -> service.apply(command));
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
    TrainingAccessibilityService service=instance;if(service==null)return;
    try{service.reads.execute(()->{String message="Bitte die gespeicherte Vorlage in Speediance öffnen.";
      try{org.json.JSONObject active=new ActiveProfileStore(service).current();if(active==null||!profile.equals(active.optString("profile_id")))return;
        try(Snapshot snapshot=service.capture()){if(snapshot.incomplete)return;int index=TrainingControls.templateTarget(snapshot.packageName,name,snapshot.elements);
          if(index>=0){AccessibilityNodeInfo node=snapshot.nodes.get(index);if(node.refresh()&&node.isVisibleToUser()&&node.isEnabled()&&!Thread.currentThread().isInterrupted()&&SystemClock.uptimeMillis()<snapshot.deadline&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK))message="Gespeicherte Vorlage geöffnet · Training selbst starten.";}
          else if(name!=null&&!name.isEmpty())message="In Speediance diese Vorlage öffnen: "+name;
        }
      }catch(RuntimeException ignored){}
      final String feedback=message;new Handler(Looper.getMainLooper()).post(()->android.widget.Toast.makeText(service,feedback,android.widget.Toast.LENGTH_LONG).show());
    });}catch(java.util.concurrent.RejectedExecutionException ignored){}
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
