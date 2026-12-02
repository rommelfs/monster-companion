package de.monstercompanion.templateadapter;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.regex.*;
import org.json.*;

/** Own root-free adapter for one test template. No process injection or third-party bridge. */
public final class TemplateAdapter extends Instrumentation {
  private Bundle args;
  private final JSONArray nodes = new JSONArray();
  private int count;
  private boolean truncated;
  private AccessibilityNodeInfo target;
  private int matches;
  private String wanted;
  private boolean prefix;
  private String expected;
  private boolean editable;
  private String action;
  private static final String TEST_NAME = "MC TEST 20261201-2130";
  private String templateName;
  private String exerciseName;
  private static final String TEST_EXERCISE = "Sitzender Latzug mit zwei Griffen (Hauptrahmen)";

  @Override
  public void onCreate(Bundle args) {
    super.onCreate(args);
    this.args = args == null ? new Bundle() : args;
    start();
  }

  private void walk(AccessibilityNodeInfo node, int depth) throws Exception {
    if (node == null) return;
    try {
      if (depth > 35 || count >= 900) {
        truncated = true;
        return;
      }
      int id = count++;
      if (node.isVisibleToUser()) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        JSONArray actions = new JSONArray();
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList())
          actions.put(action.getId());
        nodes.put(
            new JSONObject()
                .put("id", id)
                .put("depth", depth)
                .put("text", node.getText() == null ? "" : node.getText())
                .put(
                    "description",
                    node.getContentDescription() == null ? "" : node.getContentDescription())
                .put("class", node.getClassName())
                .put("enabled", node.isEnabled())
                .put("editable", node.isEditable())
                .put("clickable", node.isClickable())
                .put("checked", node.isChecked())
                .put("selected", node.isSelected())
                .put("bounds", bounds.flattenToString())
                .put("actions", actions));
        if (eligible(node)) {
          matches++;
          if (target == null) target = AccessibilityNodeInfo.obtain(node);
        }
      }
      for (int i = 0; i < node.getChildCount(); i++) walk(node.getChild(i), depth + 1);
    } finally {
      node.recycle();
    }
  }

  @Override
  public void onStart() {
    Bundle result = new Bundle();
    try {
      action = args.getString("action", "inspect");
      templateName=args.getString("template_name",TEST_NAME);
      exerciseName=args.getString("exercise",TEST_EXERCISE);
      if(!templateName.equals(TEST_NAME)&&(!templateName.matches("MC60 [A-Za-z0-9 -]{1,35}")||templateName.length()>40))throw new IllegalArgumentException("Only a marked MC60 import template is allowed");
      if(exerciseName.length()<1||exerciseName.length()>200||exerciseName.contains("\n"))throw new IllegalArgumentException("Invalid exercise title");
      if (action.equals("open_templates")) {
        wanted = "MEIN BRAUCH\n";
        prefix = true;
      } else if (action.equals("create_template")) {
        wanted = "Vorlage erstellen";
        expected = "MEINE VORLAGE";
      } else if (action.equals("name_template")) {
        editable = true;
        expected = "Vorlage & Neu";
      } else if (action.equals("add_exercise")) {
        wanted = "Übung hinzufügen\n";
        prefix = true;
        expected = "Vorlage & Neu";
      } else if (action.equals("save_template")) {
        wanted = "Speichern";
        expected = "Vorlage & Neu";
      } else if (action.equals("open_test_template")) {
        wanted = templateName + "\n";
        prefix = true;
        expected = "MEINE VORLAGE";
      } else if (action.equals("search_exercise")) {
        editable = true;
        expected = "Suche";
      } else if (action.equals("submit_search")) {
        wanted = "Suche";
        expected = "Suche";
      } else if (action.equals("select_exercise")) {
        wanted = exerciseName;
        expected = args.containsKey("exercise")?"Übungsdetails":"ÜBUNG HINZUFÜGEN";
      } else if (action.equals("confirm_exercise")) {
        wanted = "Hinzufügen";
        expected = args.containsKey("exercise")?"Ausgewählte Bewegung":"ÜBUNG HINZUFÜGEN";
      } else if (action.equals("read_test_template")) {
        expected = templateName;
      } else if (!action.equals("inspect")) throw new IllegalArgumentException("Unknown operation");
      UiAutomation automation =
          getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
      AccessibilityNodeInfo root = automation.getRootInActiveWindow();
      if (root == null || !"com.speediance.faraday".contentEquals(root.getPackageName())) {
        if (root != null) root.recycle();
        throw new IllegalStateException("Speediance must be foreground");
      }
      walk(root, 0);
      if (truncated) throw new IllegalStateException("Incomplete UI snapshot; no action permitted");
      JSONObject template = null;
      if (action.equals("read_test_template")) template = readTemplate();
      boolean performed = false;
      if (wanted != null || editable) {
        if (expected != null && !nodes.toString().contains(expected))
          throw new IllegalStateException("Unexpected template editor page");
        if (matches != 1 || target == null || !target.refresh() || !eligible(target))
          throw new IllegalStateException("No unique visible template navigation target");
        if (action.equals("save_template") && !nodes.toString().contains(templateName))
          throw new IllegalStateException(
              "Only the explicitly named new test template may be saved");
        if (editable) {
          target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
          Thread.sleep(250);
          if (!target.refresh() || !eligible(target))
            throw new IllegalStateException("Template name field changed before text entry");
          Bundle text = new Bundle();
          text.putCharSequence(
              AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, action.equals("search_exercise")?exerciseName:templateName);
          performed = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text);
        } else performed = target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if (!performed) throw new IllegalStateException("Speediance rejected the UI action");
      }
      result.putString(
          "snapshot",
          new JSONObject()
              .put("nodes", nodes)
              .put("uid", android.os.Process.myUid())
              .put("action_performed", performed)
              .put("template", template == null ? JSONObject.NULL : template)
              .toString());
      finish(-1, result);
    } catch (Exception e) {
      result.putString("error", e.toString());
      finish(0, result);
    } finally {
      if (target != null) target.recycle();
    }
  }

  private boolean eligible(AccessibilityNodeInfo node) {
    String label =
        (node.getText() == null ? "" : node.getText().toString())
            + (node.getContentDescription() == null ? "" : node.getContentDescription().toString());
    return node.isVisibleToUser()
        && node.isEnabled()
        && node.isClickable()
        && (editable
            ? node.isEditable()
                && (action.equals("search_exercise") || label.startsWith("Benutzerdefinierte Vorlage") || label.equals(templateName))
            : !node.isEditable() && wanted != null && (prefix ? label.startsWith(wanted) : label.equals(wanted)));
  }

  private JSONObject readTemplate() throws Exception {
    boolean name = false, overview = false;
    int exerciseCount = 0;
    JSONArray sets = new JSONArray();
    Pattern pattern =
        Pattern.compile(
            "^(\\d+)\\.\\n([0-9]+(?:[.,][0-9]+)?)\\n(kg|lbs)\\n\\((\\d+)RM\\)\\n\\s*×\\s*(\\d+)\\nwiederholung\\(en\\)$");
    for (int i = 0; i < nodes.length(); i++) {
      JSONObject node = nodes.getJSONObject(i);
      String label = node.getString("text") + node.getString("description");
      if (label.equals(templateName) && !node.getBoolean("editable")) name = true;
      if (label.equals("Trainingsübersicht\nTab 1 von 2")) overview = true;
      if (label.equals(TEST_EXERCISE + "\nTraining")) exerciseCount++;
      Matcher m = pattern.matcher(label);
      if (m.matches())
        sets.put(
            new JSONObject()
                .put("number", Integer.parseInt(m.group(1)))
                .put("weight", Double.parseDouble(m.group(2).replace(',', '.')))
                .put("unit", m.group(3))
                .put("rm", Integer.parseInt(m.group(4)))
                .put("reps", Integer.parseInt(m.group(5))));
    }
    if (!name || !overview || exerciseCount != 1 || sets.length() != 4)
      throw new IllegalStateException(
          "Saved test-template detail does not match the supported readback contract");
    return new JSONObject()
        .put("name", TEST_NAME)
        .put("exercise", TEST_EXERCISE)
        .put("sets", sets)
        .put("source", "speediance_saved_template_detail")
        .put("vendor_id", JSONObject.NULL)
        .put("profile_binding_verified", false);
  }
}
