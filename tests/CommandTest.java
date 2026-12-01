import de.monstercompanion.app.MusicCommands;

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
      {"Spotify öffnen und lauter", "none"}
    };
    for (String[] c : cases) {
      String actual = MusicCommands.classify(c[0]);
      if (!actual.equals(c[1])) throw new AssertionError(c[0] + ": " + actual + " != " + c[1]);
    }
    for (String phrase : MusicCommands.phrases()) {
      if (MusicCommands.classify(phrase).equals("none"))
        throw new AssertionError("Grammar phrase has no command: " + phrase);
    }
    if (!MusicCommands.grammarJson().contains("\"[unk]\""))
      throw new AssertionError("Unknown-speech path missing");
    System.out.println(cases.length + " command cases passed");
  }
}
