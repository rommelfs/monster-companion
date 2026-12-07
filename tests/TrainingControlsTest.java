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

  public static void main(String[] args) throws Exception {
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
    check("Gewicht abschalten",app,"Rudern Satz 1 Beidseitiges Gewicht (kg) 55",0,button("AUSSCHALTEN"));
    check("Pause verlängern",app,"Satz 1 Pause",1,button("Pause überspringen"),button("+15 s"));
    check("Pause verlängern",app,"Satz 1", -1,button("+15 s"));
    check("Pause verlängern",app,"Satz 1 Pause",-1,button("Pause überspringen"),button("+15 s"),button("+15 s"));
    if (!TrainingControls.mainWeightKgLabel("Beidseitiges Gewicht (kg)")
        || !TrainingControls.mainWeightKgLabel("BILATERAL WEIGHT (kg)")
        || !TrainingControls.mainWeightKgLabel(
            "0 kg Volumen 0 kJ Ausgangsenergie\nBeidseitiges Gewicht (kg)")
        || TrainingControls.mainWeightKgLabel("Beidseitiges Gewicht (lb)")
        || TrainingControls.mainWeightKgLabel("Beidseitiges Gewicht")
        || TrainingControls.mainWeightKgLabel("Einseitiges Gewicht (kg)"))
      throw new AssertionError("Only the Speediance bilateral kg label identifies the main weight");
    if(!TrainingControls.freeLiftReady(Arrays.asList(button("FREE LIFT"),button("New Set\nReady")))
        ||!TrainingControls.freeLiftReady(Arrays.asList(button("FREIES TRAINING"),button("Neues Set\nBereit")))
        ||TrainingControls.freeLiftReady(Arrays.asList(button("FREE LIFT"),button("Not ready")))
        ||TrainingControls.mainWeightKgLabel("BILATERAL WEIGHT (lb)"))
      throw new AssertionError("The local weight controls require the same verified kg context in both languages");
    String template="MC60 20261203 abcdef123456";
    TrainingControls.Element card=button(template+"\nInsgesamt 7 Übungen\nAlle anzeigen");
    TrainingControls.Element listHeading=button("MEINE VORLAGE");
    if(TrainingControls.templateListTarget(app,Arrays.asList(button("SCHNELLSTART"),button("Mein Brauch\n103"),button(template)))!=1
        ||TrainingControls.templateListTarget(app,Arrays.asList(button("Mein Brauch\n103")))!=-1
        ||TrainingControls.templateTarget(app,template,Arrays.asList(listHeading,card))!=1
        ||TrainingControls.templateTarget(app,template,Arrays.asList(button("MY TEMPLATE"),button(template+"\nTotal 7 exercises\nView all")))!=1)
      throw new AssertionError("Template navigation requires the Speediance home and list landmarks");
    if(TrainingControls.templateTarget(app,template,Arrays.asList(listHeading,card,card))!=-1
        ||TrainingControls.templateTarget("other",template,Arrays.asList(listHeading,card))!=-1
        ||TrainingControls.templateTarget(app,template,Arrays.asList(button("Starten"),button(template)))!=-1
        ||!TrainingControls.templateDetails(app,template,Arrays.asList(button(template.toUpperCase(java.util.Locale.ROOT)),button("Trainingsübersicht\nTab 1 von 2"),button("Starten"))))
      throw new AssertionError("Navigation must verify the detail page and never select Start");
    if(TrainingControls.weightContextError(app,Arrays.asList(card,button("Bereit"),button("Standard")))==null
        ||TrainingControls.weightContextError(app,Arrays.asList(button("Freies Training"),button("Bereit")))!=null)
      throw new AssertionError("A template session must never use the Free Lift weight path");
    GuidedCourseReadback.Value readback = GuidedCourseReadback.parse("MC_COURSE_WEIGHT_V2 2025 0 10055550 2 13.5", "2025");
    if (!"13.5".equals(readback.kg.toPlainString()))
      throw new AssertionError("Preserve fractional set weight");
    GuidedCourseReadback.Value playback = GuidedCourseReadback.parse("MC_COURSE_WEIGHT_V2 2025 1 10055550 2 13.5 1", "2025");
    if (playback.paused != 1)
      throw new AssertionError("The live course must preserve the pause state");
    for (String otherSlot : Arrays.asList(
        "MC_COURSE_WEIGHT_V2 2025 0 10055550 3 13.5",
        "MC_COURSE_WEIGHT_V2 2025 0 10055551 2 13.5",
        "MC_COURSE_WEIGHT_V2 2025 1 10055550 2 13.5")) {
      if (readback.sameSlot(GuidedCourseReadback.parse(otherSlot, "2025")))
        throw new AssertionError("Another native exercise or set must not confirm the command");
    }
    for (String invalid : Arrays.asList(
        "MC_COURSE_WEIGHT_V2 2026 0 10055550 2 13.5",
        "MC_COURSE_WEIGHT_V2 2025 0 10055550 2 121",
        "MC_COURSE_WEIGHT_V2 2025 0 10055550 2 NaN",
        "MC_COURSE_WEIGHT_V2 2025 0 10055550 2 13.5\nMC_COURSE_WEIGHT_V2 2025 0 10055550 2 13.5")) {
      try {
        GuidedCourseReadback.parse(invalid, "2025");
        throw new AssertionError("Ambiguous, stale or invalid readback accepted");
      } catch (java.io.IOException expected) {}
    }
    System.out.println(
        "Training UI policy and label checks passed (no hardware actions)");
  }
}
