package de.monstercompanion.app;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.view.KeyEvent;
import java.util.Locale;

public final class MusicCommands {
  private static final String[] PHRASES = {
    "spotify", "spotify öffnen", "öffne spotify", "pause", "musik pausieren",
    "musik stoppen", "stopp", "musik abspielen", "musik starten", "abspielen",
    "weiter", "nächster titel", "nächstes lied", "zurück", "vorheriger titel",
    "lauter", "musik lauter", "leiser", "musik leiser"
  };

  private MusicCommands() {}

  public static String[] phrases() {
    return PHRASES.clone();
  }

  /** Constrain the acoustic decoder, while preserving an unknown-speech escape. */
  public static String grammarJson() {
    StringBuilder json = new StringBuilder("[");
    for (String phrase : PHRASES) json.append('"').append(phrase).append("\",");
    return json.append("\"[unk]\"]").toString();
  }

  public static String classify(String raw) {
    String s = raw.toLowerCase(Locale.GERMAN).trim().replaceAll("[.!?,]", "");
    if (s.equals("spotify") || s.equals("spotify öffnen") || s.equals("öffne spotify"))
      return "open";
    if (s.equals("pause")
        || s.equals("musik pausieren")
        || s.equals("musik stoppen")
        || s.equals("stopp")) return "pause";
    if (s.equals("musik abspielen") || s.equals("musik starten") || s.equals("abspielen"))
      return "play";
    if (s.equals("weiter") || s.equals("nächster titel") || s.equals("nächstes lied"))
      return "next";
    if (s.equals("zurück") || s.equals("vorheriger titel")) return "previous";
    if (s.equals("lauter") || s.equals("musik lauter")) return "up";
    if (s.equals("leiser") || s.equals("musik leiser")) return "down";
    return "none";
  }

  public static String run(Context c, String action) {
    AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    if (action.equals("open")) {
      Intent i = c.getPackageManager().getLaunchIntentForPackage("com.spotify.music");
      if (i == null) return "Spotify ist noch nicht installiert";
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      c.startActivity(i);
      return "Spotify geöffnet";
    }
    if (action.equals("up") || action.equals("down")) {
      audio.adjustStreamVolume(
          AudioManager.STREAM_MUSIC,
          action.equals("up") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
          AudioManager.FLAG_SHOW_UI);
      return action.equals("up") ? "Medienlautstärke erhöht" : "Medienlautstärke verringert";
    }
    int key =
        action.equals("play")
            ? KeyEvent.KEYCODE_MEDIA_PLAY
            : action.equals("pause")
                ? KeyEvent.KEYCODE_MEDIA_PAUSE
                : action.equals("next")
                    ? KeyEvent.KEYCODE_MEDIA_NEXT
                    : action.equals("previous") ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : 0;
    if (key == 0) return "Kein Musikbefehl erkannt";
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    return "Befehl an aktiven Player gesendet";
  }
}
