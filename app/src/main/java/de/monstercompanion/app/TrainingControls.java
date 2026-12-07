package de.monstercompanion.app;

import java.util.*;

/** Own policy for documented Android UI actions, independent of any remote helper. */
public final class TrainingControls {
  static int templateTarget(String app,String name,List<Element> elements){
    if(!PACKAGE.equals(app)||!validTemplateName(name)
        ||!(visibleLine(elements,"Meine Vorlage")||visibleLine(elements,"My Template")))return -1;
    return uniqueButton(elements,label->{
      String[] lines=label.split("\\r?\\n");
      if(lines.length!=3||!name.equals(lines[0].trim()))return false;
      String count=CommandParser.normalize(lines[1]);
      String details=CommandParser.normalize(lines[2]);
      return (count.matches("insgesamt [0-9]+ ubungen?")&&details.equals("alle anzeigen"))
          ||(count.matches("(?:total )?[0-9]+ exercises?(?: in total)?")&&(details.equals("view all")||details.equals("show all")));
    });
  }
  static boolean validTemplateName(String name){return name!=null&&name.matches("MC60 [0-9]{8} [a-f0-9]{12}");}
  static int templateListTarget(String app,List<Element> elements){
    if(!PACKAGE.equals(app)||!(visibleLine(elements,"Schnellstart")||visibleLine(elements,"Quick Start")))return -1;
    return uniqueButton(elements,label->CommandParser.normalize(label).matches("(?:mein brauch|meine vorlagen?|my custom|my templates?) [0-9]+"));
  }
  static boolean templateDetails(String app,String name,List<Element> elements){
    return PACKAGE.equals(app)&&validTemplateName(name)&&visibleLine(elements,name)
        &&(visibleLine(elements,"Trainingsübersicht")||visibleLine(elements,"Workout Overview")||visibleLine(elements,"Training Overview"))
        &&uniqueButton(elements,label->label.equalsIgnoreCase("Starten")||label.equalsIgnoreCase("Start"))>=0;
  }
  private static int uniqueButton(List<Element> elements,java.util.function.Predicate<String> labelMatches){
    int match=-1;
    for(int i=0;i<elements.size();i++){
      Element element=elements.get(i);
      if(!element.visible||!element.enabled||!element.click||!labelMatches.test(element.label))continue;
      if(match>=0)return -1;
      match=i;
    }
    return match;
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

  static boolean motorFault(String page){String s=CommandParser.normalize(page);return s.contains("fehlercode")||s.contains("error code")||(s.contains("motor")&&(s.contains("gesperrt")||s.contains("locked")));}
  static boolean mainWeightKgLabel(String label) {
    String normalized = " " + CommandParser.normalize(label) + " ";
    return normalized.contains(" beidseitiges gewicht (kg) ")||normalized.contains(" bilateral weight (kg) ");
  }

  static boolean freeLift(List<Element> elements){
    return visibleLine(elements,"freies training")||visibleLine(elements,"free lift");
  }

  static boolean freeLiftReady(List<Element> elements){
    return (visibleLine(elements,"freies training")&&visibleLine(elements,"bereit"))
        ||(visibleLine(elements,"free lift")&&visibleLine(elements,"ready"));
  }

  static String weightContextError(String app,List<Element> elements){
    if(!PACKAGE.equals(app))return "Bitte Speediance öffnen · keine Änderung";
    if(!freeLift(elements))return "Gewicht per Sprache nur in „Freies Training“ verfügbar · keine Änderung";
    return null;
  }

  private static boolean visibleLine(List<Element> elements,String expected){
    for(Element element:elements){
      if(!element.visible)continue;
      String label=element.label.trim();
      if(label.equalsIgnoreCase(expected))return true;
      if(label.indexOf('\n')>=0)
        for(String line:label.split("\n"))if(line.trim().equalsIgnoreCase(expected))return true;
    }
    return false;
  }

  static boolean loadLabel(String action,String raw){String label=CommandParser.normalize(raw);return action.equals("load_on")?java.util.Arrays.asList("einschalten","turn on","gewicht einschalten","last einschalten").contains(label):action.equals("load_off")&&java.util.Arrays.asList("ausschalten","turn off","gewicht ausschalten","last ausschalten").contains(label);}
  public static Decision choose(
      String packageName, String page, List<Element> elements, CommandParser.Command command) {
    if (!PACKAGE.equals(packageName))
      return reject("Bitte zuerst das Training am Gym Monster öffnen");
    if (!trainingPage(page))
      return reject("Keine eindeutige Trainingsansicht erkannt · keine Änderung");
    if(command.action.equals("load_on")||command.action.equals("load_off")){
      if(!CommandParser.normalize(page).matches("(?s).*\\b[0-9]+(?:[.,][0-9]+)?\\b.*")||!CommandParser.normalize(page).matches("(?s).*\\b(kg|kilo|kilogramm|lb|lbs)\\b.*"))return reject("Aktuelle Gewichtsvorgabe nicht eindeutig sichtbar · keine Laständerung");
      int target=-1,opposite=0;String other=command.action.equals("load_on")?"load_off":"load_on";
      for(int i=0;i<elements.size();i++){Element e=elements.get(i);if(!e.visible||!e.enabled||!e.click)continue;if(loadLabel(command.action,e.label)){if(target>=0)return reject("Lastzustand nicht eindeutig · keine Änderung");target=i;}if(loadLabel(other,e.label))opposite++;}
      if(target>=0&&opposite==0)return new Decision(target,false,command.action.equals("load_on")?"Last mit vorhandenem Gewicht einschalten angefordert":"Last ausschalten angefordert");
      if(target<0&&opposite==1)return reject(command.action.equals("load_on")?"Gewicht ist bereits eingeschaltet":"Gewicht ist bereits ausgeschaltet");
      return reject("Keine eindeutige Lasttaste sichtbar · keine Laständerung");
    }
    if(command.action.equals("extend_rest")){
      Decision rest=choose(packageName,page,elements,CommandParser.parse("Pause überspringen"));
      if(rest.index<0)return reject("Keine aktive Satzpause erkannt");
      int add=uniqueButton(elements,label->CommandParser.normalize(label)
          .matches("\\+\\s*15\\s*(?:s|sek|sekunden|sec|seconds)"));
      return add<0?reject("Keine eindeutige Taste für 15 Sekunden mehr Pause"):
          new Decision(add,false,"15 Sekunden mehr Pause angefordert");
    }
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
