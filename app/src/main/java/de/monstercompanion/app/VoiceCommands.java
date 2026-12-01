package de.monstercompanion.app;

/** Shared allowlist for the decoder and command dispatcher. */
public final class VoiceCommands {
  private VoiceCommands() {}

  public static String[] phrases() {
    return CommandParser.phrases();
  }

  public static String classify(String raw) {
    return CommandParser.parse(raw).action;
  }

  public static String grammarJson() {
    StringBuilder json = new StringBuilder("[");
    for (String phrase : phrases()) json.append('"').append(phrase).append("\",");
    return json.append("\"[unk]\"]").toString();
  }

  public static String run(android.content.Context context, String action) {
    if (action.equals("none")) return "Kein eindeutiger Befehl erkannt";
    return action.equals("rotate")
        ? ScreenCommands.rotate(context)
        : MusicCommands.run(context, action);
  }
}
