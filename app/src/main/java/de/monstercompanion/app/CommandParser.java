package de.monstercompanion.app;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Local German and English phrase matching. Fuzzy matching is limited to media and display. */
public final class CommandParser {
  public static final class Command {
    public final String action;
    public final Double kilograms;
    public final Double deltaKilograms;
    public final String prompt;

    Command(String action, Double kilograms, String prompt) {
      this(action, kilograms, null, prompt);
    }

    private Command(String action, Double kilograms, Double deltaKilograms, String prompt) {
      this.action = action;
      this.kilograms = kilograms;
      this.deltaKilograms = deltaKilograms;
      this.prompt = prompt;
    }
  }

  private static final LinkedHashMap<String, String> ALIASES = new LinkedHashMap<>();
  private static final LinkedHashMap<String,String> ENGLISH_ALIASES=new LinkedHashMap<>();
  private static final String WEIGHT_NUMBER =
      "([a-z0-9]+(?:[,.][0-9]+| komma [a-z0-9]+)?(?: (?:komma|einhalb|halb))?)";
  private static final String WEIGHT_UNIT = "(?:kilo|kilogramm|kg)";
  private static final String WEIGHT_SUBJECT = "(?:gewicht|last)";
  private static final Pattern DIGIT_WEIGHT=Pattern.compile(
      WEIGHT_SUBJECT+" (?:auf |in )?ziffern (\\p{Alnum}+(?: \\p{Alnum}+){0,2}) "+WEIGHT_UNIT);
  private static final Pattern INCREASE_WEIGHT = relativeWeightPattern("erhohe", "erhohen", "hoch|rauf", "mehr");
  private static final Pattern DECREASE_WEIGHT =
      relativeWeightPattern("senke|reduziere|verringere", "senken|reduzieren|verringern", "runter|herunter", "weniger");

  static boolean weightChange(String action) {
    return "weight_set".equals(action) || "weight_adjust".equals(action);
  }

  public static boolean trainingAction(String action) {
    return weightChange(action) || "skip_rest".equals(action) || "load_on".equals(action)
        || "load_off".equals(action) || guidedAction(action) || "extend_rest".equals(action);
  }
  static boolean guidedAction(String action) {
    return action.equals("workout_pause") || action.equals("workout_resume")
        || action.equals("next_set") || action.equals("previous_set")
        || exerciseAction(action)
        || action.equals("guided_overview") || action.equals("guided_end")
        || action.equals("query_weight");
  }
  static boolean exerciseAction(String action) {
    return action.equals("next_exercise") || action.equals("previous_exercise");
  }
  static {
    add("load_on","Gewicht einschalten","schalte das Gewicht ein","Gewicht an","Last einschalten","schalte die Last ein","Last an",
        "Gewicht aktivieren","aktiviere das Gewicht","Last aktivieren","aktiviere die Last",
        "Gewicht anschalten","Last anschalten","Gewicht anmachen","mach das Gewicht an","mach die Last an",
        "Gewicht ein schalten","Last ein schalten","Gewicht an schalten","Last an schalten","schalte das Gewicht an");
    add("load_off","Gewicht ausschalten","schalte das Gewicht aus","Gewicht aus","Last ausschalten","schalte die Last aus","Last aus",
        "Gewicht deaktivieren","deaktiviere das Gewicht","Last deaktivieren","deaktiviere die Last",
        "Gewicht abschalten","schalte das Gewicht ab","Last abschalten","schalte die Last ab",
        "Gewicht ausmachen","mach das Gewicht aus","mach die Last aus",
        "Gewicht aus schalten","Last aus schalten","Gewicht ab schalten","Last ab schalten");
    add(
        "open",
        "spotify",
        "spotify öffnen",
        "öffne spotify",
        "starte spotify",
        "spotify aufmachen");
    add(
        "pause",
        "pause",
        "pausieren",
        "musik pausieren",
        "musik hausieren",
        "pausiere musik",
        "pausiere die musik",
        "musik aus",
        "mach die musik aus",
        "musik stoppen",
        "stoppe die musik",
        "stopp",
        "stop",
        "musik anhalten",
        "halte die musik an",
        "spotify pausieren",
        "pausiere spotify");
    add(
        "play",
        "musik abspielen",
        "spiele musik ab",
        "spiele die musik ab",
        "musik starten",
        "starte die musik",
        "spiele die musik",
        "spiel musik",
        "spiel die musik ab",
        "abspielen",
        "musik fortsetzen",
        "musik weiterlaufen lassen",
        "setze die musik fort",
        "spotify abspielen",
        "musik weiter",
        "mach die musik wieder an",
        "mach die musik weiter",
        "mach musik an",
        "mach die musik an");
    add(
        "next",
        "weiter",
        "nächster titel",
        "nächstes lied",
        "nächster song",
        "zum nächsten titel",
        "spiele den nächsten titel",
        "überspring den titel",
        "überspringe das lied",
        "lied überspringen",
        "titel überspringen",
        "song überspringen");
    add(
        "previous",
        "zurück",
        "vorheriger titel",
        "vorheriges lied",
        "vorheriger song",
        "letztes lied",
        "spiele den vorherigen titel",
        "ein lied zurück");
    add(
        "up",
        "lauter",
        "musik lauter",
        "mach die musik lauter",
        "mach musik lauter",
        "musik aufdrehen",
        "dreh die musik lauter",
        "musik lauter machen",
        "lautstärke erhöhen",
        "erhöhe die lautstärke");
    add(
        "down",
        "leiser",
        "musik leiser",
        "mach die musik leiser",
        "mach musik leiser",
        "musik runterdrehen",
        "dreh die musik leiser",
        "musik leiser machen",
        "lautstärke verringern",
        "verringere die lautstärke");
    add(
        "rotate",
        "bildschirm drehen",
        "dreh bildschirm",
        "drehe den bildschirm",
        "dreh den bildschirm",
        "drehe bildschirm",
        "bildschirm umdrehen",
        "dreh den bildschirm um",
        "bildschirm wenden",
        "screen drehen",
        "flip screen");
    add(
        "skip_rest",
        "pause überspringen",
        "überspringen pause",
        "überspringe pause",
        "überspringe die pause",
        "überspring die pause",
        "pause beenden",
        "beende die pause",
        "rest überspringen",
        "pausenzeit überspringen",
        "weiter mit dem training",
        "trainingspause beenden",
        "trainingspause überspringen",
        "überspringe die trainingspause", "die pause bitte überspringen", "pause auslassen", "lass die pause aus",
        "satzpause überspringen", "überspringe die satzpause");
    add("workout_pause","Training pausieren","pausiere das Training","halte das Training an","Training anhalten","Kurs pausieren");
    add("workout_resume","Training fortsetzen","setze das Training fort","Training weiterführen","Training weiterlaufen lassen","Kurs fortsetzen");
    add("next_set","nächster Satz","zum nächsten Satz","nächsten Satz auswählen","einen Satz weiter");
    add("previous_set","vorheriger Satz","zum vorherigen Satz","einen Satz zurück");
    add("next_exercise","nächste Übung","zur nächsten Übung","wechsle zur nächsten Übung","eine Übung weiter");
    add("previous_exercise","vorherige Übung","zur vorherigen Übung","zurück zur vorherigen Übung","eine Übung zurück");
    add("guided_overview","Übungsübersicht öffnen","Übungsliste öffnen","zeige die Übungsliste","Trainingsübersicht öffnen");
    add("guided_end","Training beenden","beende das Training","Training verlassen");
    add("query_weight","Satzgewicht lesen","aktuelles Satzgewicht","welches Gewicht ist eingestellt","wie viel wiegt der Satz");
    add("extend_rest","Pause verlängern","Pausenzeit verlängern","verlängere die Satzpause","15 Sekunden mehr Pause","fünfzehn Sekunden mehr Pause");

    english("open","open spotify","launch spotify","show spotify","spotify open");
    english("play","play music","play the music","resume music","start the music","music play","play spotify");
    english("pause","pause music","pause the music","stop music","stop the music","music pause","pause spotify");
    english("next","next track","next song","skip track","skip this song","play the next song");
    english("previous","previous track","previous song","go back a track","last song","play the previous song");
    english("up","volume up","turn up the volume","increase volume","raise the volume","make the music louder");
    english("down","volume down","turn down the volume","decrease volume","lower the volume","make the music quieter");
    english("rotate","flip screen","rotate screen","turn the screen upside down","screen flip");
    english("skip_rest","skip rest","skip the rest","skip the rest period","end the rest break","rest skip","skip the break");
    english("load_on","turn on the weight","turn the weight on","turn on the load","turn the load on","enable the load","enable weight","activate the weight","weight on","load on");
    english("load_off","turn off the weight","turn the weight off","turn off the load","turn the load off","disable the load","disable weight","deactivate the weight","weight off","load off");
    english("workout_pause","pause workout","pause the workout","pause training","pause the training");
    english("workout_resume","resume workout","resume the workout","continue the workout","resume training");
    english("next_set","next set","go to the next set");
    english("previous_set","previous set","go back one set");
    english("next_exercise","next exercise","go to the next exercise");
    english("previous_exercise","previous exercise","go to the previous exercise","go back one exercise");
    english("guided_overview","show exercise list","open the exercise list","show workout overview");
    english("guided_end","end workout","end the workout","exit the workout");
    english("query_weight","read set weight","what is the set weight","current set weight","what weight is set");
    english("extend_rest","extend rest","extend the rest period","add fifteen seconds to the rest","add 15 seconds to the rest");
  }

  private static void english(String action,String... phrases){
    for(String phrase:phrases)ENGLISH_ALIASES.put(englishPolite(phrase),action);
  }

  private static void add(String action, String... phrases) {
    for (String phrase : phrases) ALIASES.put(polite(normalize(phrase)), action);
  }

  public static String normalize(String text) {
    String s =
        Normalizer.normalize(
                text == null ? "" : text.toLowerCase(Locale.GERMAN), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "")
            .replace("ß", "ss");
    return s.replaceAll("[!?;:]|(?<![0-9])\\.|\\.(?![0-9])", " ").replaceAll("\\s+", " ").trim();
  }

  private static String polite(String s) {
    return s.replaceAll("\\b(bitte|mal|doch|eben|kurz|jetzt|die|das|den|der)\\b", " ")
        .trim()
        .replaceFirst("^(kannst du|konntest du|konnen sie|wurdest du|ich mochte)\\s+", "")
        .replaceAll("\\s+", " ")
        .trim();
  }

  public static Command parse(String raw) {
    return parse(raw,false);
  }

  public static Command parse(String raw,boolean english) {
    if(english)return parseEnglish(raw);
    String full = normalize(raw);
    if (full.matches(
        ".*\\b(nicht|kein|keine|keinen|keiner|niemals|nein|abbrechen|abbruch|stoppe nicht)\\b.*"))
      return new Command("none", null, "Kein Befehl ausgeführt");
    // Vosk can split German compounds. Join only exact units-and-tens words;
    // any remaining conjunction still rejects a combined/ambiguous command.
    // The local decoder can split "erhöhe" into these two words. Require
    // the complete explicit object and relative preposition after the split.
    String commandText=full.replaceFirst("^(?:er|der) hohe (?=das gewicht um )","erhohe ");
    String s = polite(commandText).replaceAll(
        "\\b(ein|eins|zwei|zwo|drei|vier|funf|sechs|sieben|acht|neun) ?und ?(zwanzig|dreissig|vierzig|funfzig|sechzig|siebzig|achtzig|neunzig)\\b",
        "$1und$2").replaceAll("\\bein hundert\\b","einhundert");
    if (s.matches(".*\\b(und|dann|danach|oder)\\b.*"))
      return new Command("none", null, "Bitte einen Befehl nach dem anderen");
    String exact = ALIASES.get(s);
    if (exact != null) return new Command(exact, null, null);
    Command weight = weight(s);
    if (weight != null) return weight;
    return fuzzy(s,ALIASES,unknown());
  }

  private static Command fuzzy(String s,Map<String,String> aliases,Command unknown) {
    // One small spelling/recognition error in a multiword media/display phrase only.
    String best = null;
    for (Map.Entry<String, String> alias : aliases.entrySet()) {
      if (trainingAction(alias.getValue())
          || !s.contains(" ")
          || s.length() < 9
          || Math.abs(alias.getKey().length() - s.length()) > 1) continue;
      if (distance(s, alias.getKey()) <= 1) {
        if (best != null && !best.equals(alias.getValue())) return unknown;
        best = alias.getValue();
      }
    }
    return best == null ? unknown : new Command(best, null, null);
  }

  private static String englishPolite(String s){
    return s.replaceAll("\\b(?:please|the|now)\\b", " ").trim().replaceAll(" +", " ")
        .replaceFirst("^(?:could you|can you|would you) +", "");
  }

  private static final String EN_UNIT="(?:kg|kilos?|kilograms?)";
  private static final String EN_AMOUNT="([a-z0-9. ]{1,40}?) "+EN_UNIT;
  private static final String EN_SUBJECT="(?:weight|load)";
  private static final String EN_CHANGE="(increase|raise|add|decrease|lower|reduce|subtract)";
  private static final Pattern EN_ABSOLUTE=Pattern.compile("(?:(?:set|change|adjust) )?"+EN_SUBJECT+" to "+EN_AMOUNT);
  private static final Pattern EN_RELATIVE=Pattern.compile(EN_CHANGE+" "+EN_SUBJECT+" by "+EN_AMOUNT);
  private static final Pattern EN_REVERSED=Pattern.compile(EN_SUBJECT+" "+EN_CHANGE+" by "+EN_AMOUNT);
  private static final Pattern EN_ADD_REMOVE=Pattern.compile("(add|subtract) "+EN_AMOUNT+" (to|from) "+EN_SUBJECT);
  private static final String[] EN_ONES={"zero","one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen"};
  private static final String[] EN_TENS={"twenty","thirty","forty","fifty","sixty","seventy","eighty","ninety"};

  private static Command parseEnglish(String raw){
    String full=normalize(raw).replace('’','\'').replaceAll("(?<=[a-z])-(?=[a-z])"," ");
    if(full.matches(".*\\b(?:not|no|never|cancel|cannot|dont|don't|won't|doesn't|shouldn't|mustn't)\\b.*"))
      return new Command("none",null,"No command executed");
    String s=englishPolite(full).replaceAll("\\band a half (?="+EN_UNIT+"\\b)","point five ");
    if(s.matches(".*\\b(?:and|then|or)\\b.*"))
      return new Command("none",null,"Say one command at a time");
    String exact=ENGLISH_ALIASES.get(s);
    if(exact!=null)return new Command(exact,null,null);
    Matcher match=EN_ABSOLUTE.matcher(s);
    if(match.matches())return englishWeight(match.group(1),0);
    match=EN_RELATIVE.matcher(s);
    if(match.matches())return englishWeight(match.group(2),weightDirection(match.group(1)));
    match=EN_REVERSED.matcher(s);
    if(match.matches())return englishWeight(match.group(2),weightDirection(match.group(1)));
    match=EN_ADD_REMOVE.matcher(s);
    if(match.matches()&&match.group(1).equals("add")==match.group(3).equals("to"))
      return englishWeight(match.group(2),weightDirection(match.group(1)));
    Command unknown=new Command("none",null,"Command unclear · try ‘Pause the music’");
    if(s.matches(".*\\b(?:weight|load|kilograms?|kg|kilos?)\\b.*"))return unknown;
    return fuzzy(s,ENGLISH_ALIASES,unknown);
  }

  private static int weightDirection(String verb){
    return verb.matches("increase|raise|add")?1:-1;
  }

  private static Command englishWeight(String number,int direction){
    Double kg=englishNumber(number);
    if(kg==null||kg<=0||kg>110||kg*2!=Math.rint(kg*2))
      return new Command("none",null,"Say a clear weight in 0.5 kg increments");
    return direction==0?new Command("weight_set",kg,null):new Command("weight_adjust",null,direction*kg,null);
  }

  private static Double englishNumber(String number){
    if(number.matches("[0-9]+(?:\\.[0-9]+)?"))return Double.valueOf(number);
    boolean half=number.endsWith(" point five")||number.endsWith(" point 5");
    String whole=half?number.substring(0,number.indexOf(" point ")):number;
    double decimal=half?.5:0;
    if(whole.matches("[0-9]+"))return Double.parseDouble(whole)+decimal;
    for(int i=0;i<EN_ONES.length;i++)if(whole.equals(EN_ONES[i]))return i+decimal;
    for(int i=0;i<EN_TENS.length;i++){
      int tens=(i+2)*10;
      if(whole.equals(EN_TENS[i]))return tens+decimal;
      for(int unit=1;unit<10;unit++)if(whole.equals(EN_TENS[i]+" "+EN_ONES[unit]))return tens+unit+decimal;
    }
    return whole.equals("one hundred")?100+decimal:null;
  }

  private static Command unknown() {
    return new Command("none", null, "Nicht eindeutig · z. B. „Musik pausieren“");
  }

  private static Pattern relativeWeightPattern(String imperative,String infinitive,String direction,String quantity) {
    String amount = WEIGHT_NUMBER + " " + WEIGHT_UNIT;
    return Pattern.compile("(?:" + imperative + ") " + WEIGHT_SUBJECT + " um " + amount
        + "|" + WEIGHT_SUBJECT + " um " + amount + " (?:" + infinitive + "|" + direction + ")"
        + "|" + WEIGHT_SUBJECT + " (?:" + infinitive + ") um " + amount
        + "|um " + amount + " " + WEIGHT_SUBJECT + " (?:" + infinitive + ")"
        + "|" + amount + " " + quantity + " " + WEIGHT_SUBJECT
        + "|(?:geh|gehe) " + amount + " (?:" + direction + ")");
  }

  private static Command relativeWeight(String text, Pattern pattern, int sign) {
    Matcher match = pattern.matcher(text);
    if (!match.matches()) return null;
    String amount=null;
    for(int i=1;i<=match.groupCount()&&amount==null;i++)amount=match.group(i);
    Double kilograms=amount==null?null:number(amount);
    if (kilograms == null || kilograms <= 0 || kilograms > 110
        || kilograms * 2 != Math.rint(kilograms * 2)) {
      return new Command("none", null, "Bitte einen eindeutigen Betrag in 0,5-kg-Schritten nennen");
    }
    return new Command("weight_adjust", null, sign * kilograms, null);
  }

  private static Command weight(String s) {
    boolean hasWeight = s.matches(".*\\b(gewicht|last|kilo|kilogramm|kg|schwerer|leichter)\\b.*");
    if (!hasWeight) return null;
    Matcher digits = DIGIT_WEIGHT.matcher(s);
    if (digits.matches()) {
      int value=0;
      for(String word:digits.group(1).split(" ")){
        Double digit=number(word);
        if(digit==null||digit<0||digit>9||digit!=Math.rint(digit))return unknown();
        value=value*10+digit.intValue();
      }
      if(value>0&&value<=110)return new Command("weight_set",(double)value,null);
      return unknown();
    }
    Command relative = relativeWeight(s, INCREASE_WEIGHT, 1);
    if (relative != null) return relative;
    relative = relativeWeight(s, DECREASE_WEIGHT, -1);
    if (relative != null) return relative;
    String amount = WEIGHT_NUMBER + " " + WEIGHT_UNIT;
    String[] absolute = {
      "(?:setze|stell|stelle|andere) " + WEIGHT_SUBJECT + " auf " + amount,
      WEIGHT_SUBJECT + " (?:auf )?" + amount + "(?: einstellen|stellen|setzen|andern)?",
      WEIGHT_SUBJECT + " (?:einstellen|stellen|setzen|andern) auf " + amount,
      "auf " + amount + " " + WEIGHT_SUBJECT + " (?:einstellen|stellen|setzen|andern)",
      "auf " + amount + "(?: einstellen|stellen|setzen)?",
      amount + "(?: einstellen|setzen)"
    };
    for (String regex : absolute) {
      Matcher m = Pattern.compile("^" + regex + "$").matcher(s);
      if (m.matches()) {
        Double n = number(m.group(1));
        if (n == null || n <= 0 || n > 110 || Math.abs(n * 2 - Math.rint(n * 2)) > 0.00001)
          return new Command(
              "none", null, "Bitte ein eindeutiges Zielgewicht in 0,5-kg-Schritten nennen");
        return new Command("weight_set", n, null);
      }
    }
    return new Command("none", null, "Richtung und Betrag nennen, z. B. „Gewicht um fünf Kilo erhöhen“");
  }

  static Double number(String value) {
    if (value.matches("\\d+(?:[,.]\\d+)?")) return Double.valueOf(value.replace(',', '.'));
    if (value.endsWith("einhalb")) {
      String base = value.substring(0, value.length() - 7).replaceFirst("und$", "").trim();
      Double n = number(base);
      return n == null ? null : n + 0.5;
    }
    if (value.contains(" komma ")) {
      String[] parts = value.split(" komma ");
      if (parts.length != 2) return null;
      Double a = number(parts[0]), b = number(parts[1]);
      return a != null && b != null && b >= 0 && b <= 9 ? a + b / 10 : null;
    }
    String[] names = {
      "null",
      "eins",
      "zwei",
      "drei",
      "vier",
      "funf",
      "sechs",
      "sieben",
      "acht",
      "neun",
      "zehn",
      "elf",
      "zwolf",
      "dreizehn",
      "vierzehn",
      "funfzehn",
      "sechzehn",
      "siebzehn",
      "achtzehn",
      "neunzehn"
    };
    if (value.equals("ein") || value.equals("eine")) return 1d;
    if (value.equals("zwo")) return 2d;
    for (int i = 0; i < names.length; i++) if (value.equals(names[i])) return (double) i;
    String[] tens = {
      "zwanzig", "dreissig", "vierzig", "funfzig", "sechzig", "siebzig", "achtzig", "neunzig"
    };
    for (int i = 0; i < tens.length; i++) {
      if (value.equals(tens[i])) return (i + 2) * 10d;
      if (value.endsWith("und" + tens[i])) {
        Double one = number(value.substring(0, value.length() - tens[i].length() - 3));
        if (one != null && one > 0 && one < 10) return (i + 2) * 10d + one;
      }
    }
    if (value.equals("hundert") || value.equals("einhundert")) return 100d;
    return null;
  }

  private static int distance(String a, String b) {
    if (a.length() == b.length()) {
      int first = -1, second = -1, count = 0;
      for (int i = 0; i < a.length(); i++)
        if (a.charAt(i) != b.charAt(i)) {
          if (count == 0) first = i;
          if (count == 1) second = i;
          count++;
        }
      if (count == 2
          && second == first + 1
          && a.charAt(first) == b.charAt(second)
          && a.charAt(second) == b.charAt(first)) return 1;
    }
    int[] row = new int[b.length() + 1];
    for (int j = 0; j < row.length; j++) row[j] = j;
    for (int i = 1; i <= a.length(); i++) {
      int diagonal = row[0];
      row[0] = i;
      for (int j = 1; j <= b.length(); j++) {
        int old = row[j];
        row[j] =
            Math.min(
                Math.min(row[j] + 1, row[j - 1] + 1),
                diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
        diagonal = old;
      }
    }
    return row[b.length()];
  }

  public static String[] phrases() {
    return ALIASES.keySet().toArray(new String[0]);
  }
}
