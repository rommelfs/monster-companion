package de.monstercompanion.app;

import android.content.Context;
import java.io.IOException;
import org.json.JSONObject;

/** Playback metadata is ephemeral and scoped to the currently verified Spotify process. */
final class SpotifyTrackReader {
  private SpotifyTrackReader() {}

  static JSONObject read(Context context, String profile) throws Exception {
    SpotifyControlStore accounts = new SpotifyControlStore(context);
    String pid = LocalAdb.read("pidof com.spotify.music");
    if (!accounts.verifiedProcess(profile, pid)) return new JSONObject();
    String path = context.getApplicationInfo().sourceDir;
    if (!path.matches("/data/app/[A-Za-z0-9_~./+=-]+/base\\.apk"))
      throw new IOException("Eigene APK nicht eindeutig");
    String reply = LocalAdb.shell("env CLASSPATH=" + path
        + " app_process /system/bin de.monstercompanion.shell.ShellSpotifyTrack");
    if (!pid.equals(LocalAdb.read("pidof com.spotify.music")) || !accounts.verifiedProcess(profile, pid))
      return new JSONObject();
    return new JSONObject(reply);
  }
}
