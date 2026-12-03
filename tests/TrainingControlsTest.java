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
    // The same continuation phrase may act only while a unique enabled rest control exists.
    String resume = "Weiter mit dem Training";
    check(resume, app, "Freies Training", -1);
    check(resume, app, "Satz 2 Pause", 0, button("Pause überspringen"));
    check(resume, "com.spotify.music", "Satz 2 Pause", -1, button("Pause überspringen"));
    check(resume, app, "Satz 2", -1, button("Weiter"), button("Last einschalten"));
    check(
        resume,
        app,
        "Satz 2 Pause",
        -1,
        new TrainingControls.Element("Pause überspringen", true, false, true, false, 0, 0));
    check(
        resume,
        app,
        "Satz 2 Pause",
        -1,
        new TrainingControls.Element("Pause überspringen", false, true, true, false, 0, 0));
    check(resume, app, "Satz 2 Pause", -1, button("Pause überspringen"), button("Skip rest"));
    if (!TrainingControls.describe(app, "Satz 2 Pause", Arrays.asList(button("Skip rest")))
        .contains("verfügbar"))
      throw new AssertionError("Available rest action missing from feedback");
    if (TrainingControls.describe(app, "Satz 2", Arrays.asList(button("Weiter")))
        .contains("verfügbar")) throw new AssertionError("Generic next advertised as rest action");
    check("Gewicht einschalten",app,"Freies Training 18 kg",0,button("EINSCHALTEN"));
    check("Gewicht ausschalten",app,"Satz 2 18 kg",0,button("TURN OFF"));
    check("Gewicht einschalten",app,"Freies Training 18 kg",-1,button("AUSSCHALTEN"));
    check("Gewicht ausschalten",app,"Freies Training 18 kg",-1,button("EINSCHALTEN"));
    check("Gewicht einschalten",app,"Freies Training 18 kg",-1,button("EINSCHALTEN"),button("AUSSCHALTEN"));
    check("Gewicht einschalten",app,"Freies Training 18 kg",-1,button("EINSCHALTEN"),button("EINSCHALTEN"));
    check("Gewicht einschalten",app,"Freies Training 18 kg",-1,button("Starten"));
    check("Gewicht einschalten",app,"Freies Training",-1,button("EINSCHALTEN"));
    check("Gewicht einschalten","com.spotify.music","Freies Training 18 kg",-1,button("EINSCHALTEN"));
    String template="MC60 20261203 abcdef123456";
    if(TrainingControls.templateTarget(app,template,Arrays.asList(button("Starten"),button(template)))!=1)throw new AssertionError("Exact template navigation");
    if(TrainingControls.templateTarget(app,template,Arrays.asList(button(template),button(template)))!=-1||TrainingControls.templateTarget("other",template,Arrays.asList(button(template)))!=-1||TrainingControls.templateTarget(app,"Starten",Arrays.asList(button("Starten")))!=-1)throw new AssertionError("Navigation must not start training or guess");
    System.out.println(
        "33 training UI policy cases and 2 context checks passed (no hardware actions)");
  }
}
