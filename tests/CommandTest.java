import de.monstercompanion.app.VoiceCommands;
import de.monstercompanion.app.ScreenCommands;

/** Exercises German commands and rejects ambiguous/unrequested instructions. */
public class CommandTest {
  public static void main(String[] args) {
    String[][] cases = {
      {"Spotify öffnen", "open"}, {"Öffne Spotify!", "open"},
      {"Musik pausieren", "pause"}, {"MUSIK ABSPIELEN", "play"},
      {"nächstes Lied", "next"}, {"  zurück  ", "previous"},
      {"Musik lauter", "up"}, {"Leiser.", "down"},
      {"nicht pausieren", "none"}, {"Gewicht erhöhen", "none"},
      {"spiele meine Trainingsplaylist", "none"}, {"", "none"},
      {"Spotify öffnen und lauter", "none"},
      {"Bildschirm drehen", "rotate"}, {"BILDSCHIRM DREHEN!", "rotate"},
      {"nicht bildschirm drehen", "none"}, {"Bildschirm drehen und Musik starten", "none"},
      {"drehen", "none"}
    };
    for (String[] c : cases) {
      String actual = VoiceCommands.classify(c[0]);
      if (!actual.equals(c[1])) throw new AssertionError(c[0] + ": " + actual + " != " + c[1]);
    }
    for (String phrase : VoiceCommands.phrases()) {
      if (VoiceCommands.classify(phrase).equals("none"))
        throw new AssertionError("Grammar phrase has no command: " + phrase);
    }
    if (!VoiceCommands.grammarJson().contains("\"[unk]\""))
      throw new AssertionError("Unknown-speech path missing");
    if (ScreenCommands.opposite(0) != 2 || ScreenCommands.opposite(2) != 0
        || ScreenCommands.opposite(1) != -1 || ScreenCommands.opposite(3) != -1)
      throw new AssertionError("Unexpected rotation target");
    System.out.println(cases.length + " command cases passed");
  }
}
