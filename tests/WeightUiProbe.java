package de.monstercompanion.uiprobe;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import de.monstercompanion.app.CommandParser;
import de.monstercompanion.app.TrainingControls;
import java.util.*;
import org.json.*;

/** Read-only standalone probe. Never performs a UI action. */
public class WeightUiProbe extends Instrumentation {
  final ArrayList<TrainingControls.Element> elements = new ArrayList<>();
  final StringBuilder page = new StringBuilder();
  final StringBuilder details = new StringBuilder();
  int ranges = 0, scrollers = 0;
  void ownControls(AccessibilityNodeInfo node,JSONArray controls,int depth)throws Exception{
    if(node==null)return;
    try{
      if(depth>30||controls.length()>100)return;
      if(node.isVisibleToUser()&&node.isEnabled()&&node.isClickable()){
        Rect bounds=new Rect();node.getBoundsInScreen(bounds);controls.put(new JSONObject().put("text",node.getText()==null?"":node.getText()).put("description",node.getContentDescription()==null?"":node.getContentDescription()).put("left",bounds.left).put("top",bounds.top).put("right",bounds.right).put("bottom",bounds.bottom));
      }
      for(int i=0;i<node.getChildCount();i++)ownControls(node.getChild(i),controls,depth+1);
    }finally{node.recycle();}
  }

  public void onCreate(Bundle args) {
    super.onCreate(args);
    start();
  }

  void walk(AccessibilityNodeInfo node, int depth) {
    if (node == null) return;
    try {
      if (depth > 30 || elements.size() > 700) return;
      String label =
          ((node.getText() == null ? "" : node.getText().toString())
                  + " "
                  + (node.getContentDescription() == null
                      ? ""
                      : node.getContentDescription().toString()))
              .trim();
      if (node.isVisibleToUser()) page.append(' ').append(label);
      boolean progress =
          node.getActionList()
              .contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
      boolean click =
          node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
      AccessibilityNodeInfo.RangeInfo range = node.getRangeInfo();
      elements.add(
          new TrainingControls.Element(
              label,
              node.isVisibleToUser(),
              node.isEnabled(),
              click,
              progress && range != null,
              range == null ? Float.NaN : range.getMin(),
              range == null ? Float.NaN : range.getMax()));
      if (progress && range != null) ranges++;
      if ("android.widget.HorizontalScrollView"
          .contentEquals(node.getClassName() == null ? "" : node.getClassName())) {
        scrollers++;
        details
            .append("horizontal_scroll: enabled=")
            .append(node.isEnabled())
            .append(" range=")
            .append(range != null)
            .append(" actions=");
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList())
          details.append(action.getId()).append(',');
        details.append('\n');
      }
      for (int i = 0; i < node.getChildCount(); i++) walk(node.getChild(i), depth + 1);
    } finally {
      node.recycle();
    }
  }

  public void onStart() {
    Bundle result = new Bundle();
    try {
      UiAutomation automation =
          getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
      AccessibilityServiceInfo info=automation.getServiceInfo();info.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;automation.setServiceInfo(info);
      JSONArray controls=new JSONArray();
      for(android.view.accessibility.AccessibilityWindowInfo window:automation.getWindows())try{
        AccessibilityNodeInfo candidate=window.getRoot();
        if(candidate!=null){if("de.monstercompanion.app".contentEquals(candidate.getPackageName()))ownControls(candidate,controls,0);else candidate.recycle();}
      }finally{window.recycle();}
      result.putString("own_overlay_controls",controls.toString());
      AccessibilityNodeInfo root = automation.getRootInActiveWindow();
      String pkg = root == null ? "" : String.valueOf(root.getPackageName());
      if (!TrainingControls.PACKAGE.equals(pkg))
        throw new IllegalStateException("Speediance is not foreground");
      walk(root, 0);
      TrainingControls.Decision decision =
          TrainingControls.choose(
              pkg, page.toString(), elements, CommandParser.parse("Gewicht auf 18,5 Kilo"));
      result.putString("package", pkg);
      result.putInt("nodes", elements.size());
      result.putInt("absolute_weight_ranges", ranges);
      result.putInt("horizontal_scrollers", scrollers);
      result.putInt("production_policy_target", decision.index);
      result.putString("production_policy_result", decision.message);
      result.putString("skip_rest_without_pause",TrainingControls.choose(pkg,page.toString(),elements,CommandParser.parse("Pause überspringen")).message);
      result.putString("load_off_when_already_off",TrainingControls.choose(pkg,page.toString(),elements,CommandParser.parse("Gewicht ausschalten")).message);
      result.putString("scroll_capabilities", details.toString());
      result.putBoolean("weight_action_performed", false);
      result.putInt("uid", android.os.Process.myUid());
      finish(-1, result);
    } catch (Throwable e) {
      result.putString("error", e.toString());
      finish(0, result);
    }
  }
}
