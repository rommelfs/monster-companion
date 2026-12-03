package de.monstercompanion.app;

import java.util.*;

/** Own policy for documented Android UI actions, independent of any remote helper. */
public final class TrainingControls {
  static int templateTarget(String app,String name,List<Element> elements){
    if(!PACKAGE.equals(app)||name==null||!name.matches("MC60 [0-9]{8} [a-f0-9]{12}"))return -1;
    int match=-1;for(int i=0;i<elements.size();i++){Element e=elements.get(i);if(e.visible&&e.enabled&&e.click&&name.equals(e.label)){if(match>=0)return -1;match=i;}}return match;
  }
  public static final String PACKAGE = "com.speediance.faraday";

  public static final class Element {
    public final String label;
    public final boolean visible, enabled, click, progress;
    public final float min, max;

    public Element(
        String label,
        boolean visible,
        boolean enabled,
        boolean click,
        boolean progress,
        float min,
        float max) {
      this.label = label;
      this.visible = visible;
      this.enabled = enabled;
      this.click = click;
      this.progress = progress;
      this.min = min;
      this.max = max;
    }
  }

  public static final class Decision {
    public final int index;
    public final boolean progress;
    public final String message;

    Decision(int index, boolean progress, String message) {
      this.index = index;
      this.progress = progress;
      this.message = message;
    }
  }

  private static Decision reject(String message) {
    return new Decision(-1, false, message);
  }

  private static boolean trainingPage(String page) {
    String context = CommandParser.normalize(page);
    return context.matches(
            "(?s).*\\b(wiederholungen|wiederholung|reps|satz|satze|ubung|workout|freelift)\\b.*")
        || context.contains("freies training")
        || context.contains("free lift");
  }

  public static String describe(String packageName, String page, List<Element> elements) {
    if (!PACKAGE.equals(packageName))
      return "Bitte Speediance öffnen · kein Trainingszustand gelesen";
    if (!trainingPage(page)) return "Speediance geöffnet · keine eindeutige Trainingsansicht";
    Decision rest = choose(packageName, page, elements, CommandParser.parse("Pause überspringen"));
    return rest.index >= 0
        ? "Trainingspause erkannt · „Pause überspringen“ verfügbar"
        : "Trainingsansicht erkannt · keine eindeutige Pausentaste · Gewichtssteuerung unter Last offen";
  }

  public static Decision choose(
      String packageName, String page, List<Element> elements, CommandParser.Command command) {
    if (!PACKAGE.equals(packageName))
      return reject("Bitte zuerst das Training am Gym Monster öffnen");
    if (!trainingPage(page))
      return reject("Keine eindeutige Trainingsansicht erkannt · keine Änderung");
    boolean weight = command.action.equals("weight_set");
    if (!weight && !command.action.equals("skip_rest"))
      return reject("Kein unterstützter Trainingsbefehl");
    if (weight
        && (command.kilograms == null
            || !Double.isFinite(command.kilograms)
            || command.kilograms <= 0
            || command.kilograms > 110
            || Math.abs(command.kilograms * 2 - Math.rint(command.kilograms * 2)) > 0.00001))
      return reject("Zielgewicht nicht eindeutig");
    int match = -1;
    for (int i = 0; i < elements.size(); i++) {
      Element e = elements.get(i);
      if (!e.visible || !e.enabled) continue;
      String label = CommandParser.normalize(e.label);
      boolean eligible;
      if (weight) {
        eligible =
            e.progress
                && Float.isFinite(e.min)
                && Float.isFinite(e.max)
                && e.min < e.max
                && command.kilograms >= e.min
                && command.kilograms <= e.max
                && label.matches(".*\\b(gewicht|weight|last)\\b.*")
                && label.matches(".*\\b(kg|kilo|kilogramm)\\b.*")
                && !label.matches(
                    ".*\\b(korpergewicht|body|zielgewicht|links|rechts|left|right|lbs|pfund)\\b.*");
      } else {
        eligible =
            e.click
                && (label.equals("pause uberspringen")
                    || label.equals("uberspringe pause")
                    || label.equals("uberspringe die pause")
                    || label.equals("skip rest")
                    || label.equals("rest uberspringen"));
      }
      if (eligible) {
        if (match >= 0) return reject("Mehrere passende Bedienelemente · bitte am Gerät auswählen");
        match = i;
      }
    }
    if (match < 0)
      return reject(
          weight
              ? "Kein direkt einstellbarer kg-Regler verfügbar · Gewicht unverändert"
              : "Keine sichtbare Taste zum Überspringen der Trainingspause");
    return new Decision(
        match,
        weight,
        weight ? "Gewichtseinstellung angefordert" : "Überspringen der Trainingspause angefordert");
  }
}
