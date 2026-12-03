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
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {}

  @Override
  public void onInterrupt() {}

  @Override
  public void onDestroy() {
    if (instance == this) instance = null;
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
    AccessibilityNodeInfo root = getRootInActiveWindow();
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
