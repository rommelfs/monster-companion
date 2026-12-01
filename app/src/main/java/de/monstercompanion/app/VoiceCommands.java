package de.monstercompanion.app;

/** Shared allowlist for the decoder and command dispatcher. */
public final class VoiceCommands {
  private VoiceCommands() {}

  public static String[] phrases() {
    String[] music = MusicCommands.phrases();
    String[] all = java.util.Arrays.copyOf(music, music.length + 1);
    all[music.length] = "bildschirm drehen";
    return all;
  }

  public static String classify(String raw) {
    String normalized = raw.toLowerCase(java.util.Locale.GERMAN).trim().replaceAll("[.!?,]", "");
    return normalized.equals("bildschirm drehen") ? "rotate" : MusicCommands.classify(raw);
  }

  public static String grammarJson() {
    StringBuilder json = new StringBuilder("[");
    for (String phrase : phrases()) json.append('"').append(phrase).append("\",");
    return json.append("\"[unk]\"]").toString();
  }

  public static String run(android.content.Context context, String action) {
    return action.equals("rotate") ? ScreenCommands.rotate(context) : MusicCommands.run(context, action);
  }
}
