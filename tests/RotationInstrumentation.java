package de.monstercompanion.tests;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;
import android.view.WindowManager;
import de.monstercompanion.app.VoiceCommands;

/** Separate test APK: exercises the production dispatcher under the target app UID. */
public class RotationInstrumentation extends Instrumentation {
  @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

  private int rotation(Context c) {
    return ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();
  }

  private int setting(Context c, String key) {
    return Settings.System.getInt(c.getContentResolver(), key, -1);
  }

  @Override public void onStart() {
    Bundle result = new Bundle();
    Context c = getTargetContext();
    int before = rotation(c);
    int auto = setting(c, Settings.System.ACCELEROMETER_ROTATION);
    int user = setting(c, Settings.System.USER_ROTATION);
    result.putInt("uid", android.os.Process.myUid());
    result.putInt("rotation_before", before);
    String action = VoiceCommands.classify("Bildschirm drehen");
    try {
      if (!Settings.System.canWrite(c)) {
        result.putString("message", VoiceCommands.run(c, action));
        Thread.sleep(700);
        if (rotation(c) != before || setting(c, Settings.System.ACCELEROMETER_ROTATION) != auto
            || setting(c, Settings.System.USER_ROTATION) != user)
          throw new AssertionError("Settings changed without permission");
        result.putString("test", "permission_denied_no_change");
      } else {
        result.putString("first_message", VoiceCommands.run(c, action));
        Thread.sleep(1500);
        int after = rotation(c);
        result.putInt("rotation_after", after);
        if (after != (before == 0 ? 2 : 0)) throw new AssertionError("Display did not rotate");
        result.putString("second_message", VoiceCommands.run(c, action));
        Thread.sleep(1500);
        result.putInt("rotation_restored", rotation(c));
        if (rotation(c) != before || setting(c, Settings.System.ACCELEROMETER_ROTATION) != auto
            || setting(c, Settings.System.USER_ROTATION) != user)
          throw new AssertionError("Original rotation/settings not restored");
        result.putString("test", "rotate_and_restore_passed");
      }
      finish(-1, result);
    } catch (Throwable e) {
      result.putString("failure", e.toString());
      finish(0, result);
    }
  }
}
