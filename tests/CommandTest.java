import de.monstercompanion.app.ScreenCommands;
import de.monstercompanion.app.VoiceCommands;

/** Exercises German commands and rejects ambiguous/unrequested instructions. */
public class CommandTest {
  public static void main(String[] args) {
    String[][] cases = {
      {"Gewicht einschalten","load_on"},{"Schalte bitte das Gewicht ein","load_on"},{"Last an","load_on"},
      {"Gewicht ausschalten","load_off"},{"Schalte bitte die Last aus","load_off"},{"Last aus","load_off"},
      {"Gewicht nicht einschalten","none"},{"Gewicht einschalten und erhöhen","none"},{"Gewicht einschaltem","none"},{"einschalten","none"},
      {"Spotify öffnen", "open"},
      {"Öffne Spotify!", "open"},
      {"Musik pausieren", "pause"},
      {"MUSIK ABSPIELEN", "play"},
      {"nächstes Lied", "next"},
      {"  zurück  ", "previous"},
      {"Musik lauter", "up"},
      {"Leiser.", "down"},
      {"nicht pausieren", "none"},
      {"Gewicht erhöhen", "none"},
      {"spiele meine Trainingsplaylist", "none"},
      {"", "none"},
      {"Spotify öffnen und lauter", "none"},
      {"Bildschirm drehen", "rotate"},
      {"BILDSCHIRM DREHEN!", "rotate"},
      {"nicht bildschirm drehen", "none"},
      {"Bildschirm drehen und Musik starten", "none"},
      {"drehen", "none"},
      {"Kannst du bitte die Musik pausieren?", "pause"},
      {"Pausiere bitte die Musik", "pause"},
      {"Musik bitte kurz anhalten", "pause"},
      {"Spiel bitte die Musik ab", "play"},
      {"Mach mal die Musik wieder an", "play"},
      {"Könntest du bitte leiser", "down"},
      {"Musik pausierem", "pause"},
      {"Dreh bitte den Bildschirm", "rotate"},
      {"Bildschrim drehen", "rotate"},
      {"Pause überspringen", "skip_rest"},
      {"Überspringe Pause", "skip_rest"},
      {"Überspring bitte die Pause", "skip_rest"},
      {"Beende bitte die Pause", "skip_rest"},
      {"Weiter mit dem Training", "skip_rest"},
      {"Überspringe bitte die Trainingspause", "skip_rest"},
      {"Weiter mit dem Training und Musik abspielen", "none"},
      {"Weiter mit dem Training nicht", "none"},
      {"Trainingspause überspringem", "none"},
      {"überspringe nicht die Pause", "none"},
      {"Pause überspringem", "none"},
      {"Überspringe das Lied", "next"},
      {"überspringen", "none"},
      {"Pause überspringen und Gewicht erhöhen", "none"},
      {"Gewicht auf zehn Kilo", "weight_set"},
      {"Setze bitte das Gewicht auf 12,5 kg", "weight_set"},
      {"Gewicht auf 12.5 kg", "weight_set"},
      {"Gewicht auf fünfundzwanzig Kilogramm", "weight_set"},
      {"Stelle das Gewicht auf fünf komma fünf Kilo", "weight_set"},
      {"Gewicht auf 0 Kilo", "none"},
      {"Gewicht auf -5 Kilo", "none"},
      {"Gewicht auf 12,25 kg", "none"},
      {"Gewicht auf 150 kg", "none"},
      {"Gewicht auf 5", "none"},
      {"Gewicht auf fünf Pfund", "none"},
      {"Gewicht auf fünf oder zehn Kilo", "none"},
      {"Gewicht nicht auf zehn Kilo", "none"},
      {"Gewicht auf zehm Kilo", "none"},
      {"Mach mal schwerer", "none"},
      {"zwei Kilo mehr", "none"},
      {"Gewicht auf 20 Kilo und Musik abspielen", "none"},
      {"bitte", "none"},
      {"Ich möchte kein Training starten", "none"}
    };
    for (String[] c : cases) {
      String actual = VoiceCommands.classify(c[0]);
      if (!actual.equals(c[1])) throw new AssertionError(c[0] + ": " + actual + " != " + c[1]);
    }
    if (Math.abs(
                de.monstercompanion.app.CommandParser.parse("Gewicht auf fünf komma fünf Kilo")
                        .kilograms
                    - 5.5)
            > 0.0001
        || de.monstercompanion.app.CommandParser.parse("Gewicht auf fünfundzwanzig Kilo").kilograms
            != 25d) throw new AssertionError("Numeric target changed");
    for (String phrase : VoiceCommands.phrases()) {
      if (VoiceCommands.classify(phrase).equals("none"))
        throw new AssertionError("Grammar phrase has no command: " + phrase);
    }
    if (!VoiceCommands.grammarJson().contains("\"[unk]\""))
      throw new AssertionError("Unknown-speech path missing");
    String feedback = de.monstercompanion.app.CommandFeedback.format(
        "Pausiere bitte die Musik", "Musikpause angefordert · aktiver Player");
    if (!feedback.contains("„Pausiere bitte die Musik“\nMusikpause angefordert")
        || feedback.contains("pausiert"))
      throw new AssertionError("Feedback must preserve recognition and distinguish a request from success");
    if (ScreenCommands.opposite(0) != 2
        || ScreenCommands.opposite(2) != 0
        || ScreenCommands.opposite(1) != -1
        || ScreenCommands.opposite(3) != -1) throw new AssertionError("Unexpected rotation target");
    System.out.println(cases.length + " command cases passed");
  }
}
