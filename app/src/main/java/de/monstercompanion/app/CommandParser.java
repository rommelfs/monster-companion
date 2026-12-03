package de.monstercompanion.app;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** German phrase matching. Fuzzy matching never changes a number or a training command. */
public final class CommandParser {
  public static final class Command {
    public final String action;
    public final Double kilograms;
    public final String prompt;

    Command(String action, Double kilograms, String prompt) {
      this.action = action;
      this.kilograms = kilograms;
      this.prompt = prompt;
    }
  }

  private static final LinkedHashMap<String, String> ALIASES = new LinkedHashMap<>();

  public static boolean trainingAction(String action){return action.equals("weight_set")||action.equals("skip_rest")||action.equals("load_on")||action.equals("load_off");}
  static {
    add("load_on","Gewicht einschalten","schalte das Gewicht ein","Gewicht an","Last einschalten","schalte die Last ein","Last an","Gewicht aktivieren","aktiviere das Gewicht");
    add("load_off","Gewicht ausschalten","schalte das Gewicht aus","Gewicht aus","Last ausschalten","schalte die Last aus","Last aus","Gewicht deaktivieren","deaktiviere das Gewicht");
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
        "überspringe die trainingspause");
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
    String full = normalize(raw);
    if (full.matches(
        ".*\\b(nicht|kein|keine|keinen|keiner|niemals|nein|abbrechen|abbruch|stoppe nicht)\\b.*"))
      return new Command("none", null, "Kein Befehl ausgeführt");
    String s = polite(full);
    if (s.matches(".*\\b(und|dann|danach|oder)\\b.*"))
      return new Command("none", null, "Bitte einen Befehl nach dem anderen");
    String exact = ALIASES.get(s);
    if (exact != null) return new Command(exact, null, null);
    Command weight = weight(s);
    if (weight != null) return weight;
    // One small spelling/recognition error in a multiword media/display phrase only.
    String best = null;
    for (Map.Entry<String, String> alias : ALIASES.entrySet()) {
      if (trainingAction(alias.getValue())
          || !s.contains(" ")
          || s.length() < 9
          || Math.abs(alias.getKey().length() - s.length()) > 1) continue;
      if (distance(s, alias.getKey()) <= 1) {
        if (best != null && !best.equals(alias.getValue())) return unknown();
        best = alias.getValue();
      }
    }
    return best == null ? unknown() : new Command(best, null, null);
  }

  private static Command unknown() {
    return new Command("none", null, "Nicht eindeutig · z. B. „Musik pausieren“");
  }

  private static Command weight(String s) {
    boolean hasWeight = s.matches(".*\\b(gewicht|kilo|kilogramm|kg|schwerer|leichter)\\b.*");
    if (!hasWeight) return null;
    String num = "([a-z0-9]+(?:[,.][0-9]+| komma [a-z0-9]+)?(?: (?:komma|einhalb|halb))?)";
    String unit = "(?:kilo|kilogramm|kg)";
    String[] absolute = {
      "(?:setze|stell|stelle|andere) (?:das )?gewicht auf " + num + " " + unit,
      "gewicht (?:auf )?" + num + " " + unit + "(?: einstellen|setzen|andern)?",
      "auf " + num + " " + unit + "(?: einstellen|setzen)?",
      num + " " + unit + "(?: einstellen|setzen)"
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
    return new Command("none", null, "Auf wie viel Kilo? Zum Beispiel „Gewicht auf zehn Kilo“");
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
