package de.monstercompanion.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.view.Surface;
import android.view.WindowManager;

/** Uses Android's user rotation settings, with no shell, root or GMVoice dependency. */
public final class ScreenCommands {
  private ScreenCommands() {}

  public static int opposite(int rotation) {
    if (rotation == Surface.ROTATION_0) return Surface.ROTATION_180;
    if (rotation == Surface.ROTATION_180) return Surface.ROTATION_0;
    return -1;
  }

  public static synchronized String rotate(Context c) {
    if (!Settings.System.canWrite(c))
      return "Bitte in Monster Companion „Systemeinstellungen ändern“ erlauben";
    int rotation = ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE))
        .getDefaultDisplay().getRotation();
    int target = opposite(rotation);
    if (target < 0) return "Bildschirm drehen ist derzeit nur im Hochformat verfügbar";
    int auto = Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1);
    int user = Settings.System.getInt(c.getContentResolver(), Settings.System.USER_ROTATION, 0);
    SharedPreferences saved = c.getSharedPreferences("screen_rotation", Context.MODE_PRIVATE);
    boolean restoring = saved.getBoolean("pending", false)
        && rotation == saved.getInt("target", -1) && auto == 0 && user == rotation;
    int nextUser = restoring ? saved.getInt("user", 0) : target;
    int nextAuto = restoring ? saved.getInt("auto", 1) : 0;
    // Persist recovery information before changing settings, including across process restarts.
    if (!restoring && !saved.edit().putBoolean("pending", true).putInt("target", target)
        .putInt("auto", auto).putInt("user", user).commit())
      return "Bildschirmdrehung konnte nicht vorbereitet werden";
    try {
      if (!Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0)
          || !Settings.System.putInt(c.getContentResolver(), Settings.System.USER_ROTATION, nextUser)
          || !Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, nextAuto))
        throw new IllegalStateException("Android hat die Einstellung abgelehnt");
      if (restoring) saved.edit().remove("pending").apply();
      return restoring ? "Bildschirm zurückgedreht · vorherige Dreheinstellung wiederhergestellt"
          : "Bildschirmdrehung um 180° angefordert";
    } catch (RuntimeException e) {
      try {
        Settings.System.putInt(c.getContentResolver(), Settings.System.USER_ROTATION, user);
        Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, auto);
      } catch (RuntimeException ignored) { }
      return "Bildschirmdrehung fehlgeschlagen · Berechtigung und Ausrichtung prüfen";
    }
  }
}
