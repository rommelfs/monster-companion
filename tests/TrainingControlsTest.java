package de.monstercompanion.app;

import java.util.*;

/** Pure UI policy tests: no hardware, IPC, or helper dependency. */
public class TrainingControlsTest {
  static TrainingControls.Element slider(String label, boolean enabled, float max) {
    return new TrainingControls.Element(label, true, enabled, false, true, 0, max);
  }

  static TrainingControls.Element button(String label) {
    return new TrainingControls.Element(label, true, true, true, false, 0, 0);
  }

  static void check(
      String spoken, String pkg, String page, int expected, TrainingControls.Element... elements) {
    TrainingControls.Decision d =
        TrainingControls.choose(pkg, page, Arrays.asList(elements), CommandParser.parse(spoken));
    if (d.index != expected)
      throw new AssertionError(spoken + ": " + d.index + " != " + expected + " " + d.message);
  }

  public static void main(String[] args) {
    String app = TrainingControls.PACKAGE, weight = "Gewicht auf zehn Kilo";
    TrainingControls.Element kg = slider("Gewicht 5 kg", true, 50);
    check(weight, app, "Freies Training Wiederholungen", 0, kg);
    check(weight, "com.spotify.music", "Freies Training Wiederholungen", -1, kg);
    check(weight, app, "Profil", -1, kg);
    check(weight, app, "Satz 2", -1, slider("Gewicht 5 lbs", true, 50));
    check(weight, app, "Satz 2", -1, slider("Körpergewicht 5 kg", true, 50));
    check(weight, app, "Satz 2", -1, slider("Gewicht links 5 kg", true, 50));
    check(weight, app, "Satz 2", -1, slider("Gewicht 5 kg", false, 50));
    check(weight, app, "Satz 2", -1, slider("Gewicht 5 kg", true, 8));
    check(weight, app, "Satz 2", -1, kg, kg);
    check(weight, app, "Satz 2", -1, slider("Lautstärke", true, 100));
    check("Pause überspringen", app, "Übung 2 Pause", 0, button("Pause überspringen"));
    check("Überspringe Pause", app, "Übung 2 Pause", 0, button("Skip rest"));
    check("Pause überspringen", app, "Übung 2 Pause", -1, button("Übung überspringen"));
    check("Pause überspringen", app, "Übung 2 Pause", -1, button("Weiter"));
    check(
        "Pause überspringen",
        app,
        "Übung 2 Pause",
        -1,
        button("Pause überspringen"),
        button("Pause überspringen"));
    check(weight, app, "FREE LIFT BILATERAL WEIGHT (kg)", 0, kg);
    check(
        weight,
        app,
        "FREE LIFT BILATERAL WEIGHT (kg)",
        -1,
        new TrainingControls.Element("18", true, true, false, false, Float.NaN, Float.NaN));
    System.out.println("17 independent training UI policy cases passed (no hardware actions)");
  }
}
