package de.monstercompanion.app;

import android.graphics.Rect;
import android.os.SystemClock;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Reads the active account from Spotify's own menu in an Android side stage. */
final class SpotifySideAccount {
  private static final String SHELL = "dumpsys activity service com.android.systemui/.SystemUIService WMShell ";
  private static final String HOME = "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER"
      + " -f 0x10200000 -n com.speediance.faraday/.MainActivity";
  private static final Pattern DISPLAY = Pattern.compile("^RootTask id=\\d+ .*?displayId=(\\d+)");
  private static final Pattern TASK = Pattern.compile("^taskId=(\\d+): (\\S+) bounds="
      + "\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\].*?visible=(true|false)");
  private static final Pattern BOUNDS = Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]");
  private static final Pattern OVERLAY = Pattern.compile("(?m)^\\s*Display id ([1-9]\\d*): [^\\n]*type OVERLAY\\b");
  private static final String DISPLAY_SETTING = "overlay_display_devices";
  private static final String DISPLAY_CONFIG = "600x960/160";

  private SpotifySideAccount() {}

  static String verify(String expected, JSONObject timings) throws Exception {
    long began = SystemClock.elapsedRealtime();
    if (!TrainingAccessibilityService.spotifyColdStartHome())
      throw new SecurityException("spotify_side_home_required");
    try (LocalAdb lease = LocalAdb.lease()) {
      Task home = visibleHome(tasks());
      if (!focused(TrainingControls.PACKAGE)) throw new SecurityException("spotify_side_home_required");
      if (!LocalAdb.shell(SHELL + "help").contains("moveToSideStage <taskId>"))
        throw new IOException("spotify_side_unavailable");
      try {
        try (StagingDisplay staging = new StagingDisplay()) {
          int display = staging.id();
          LocalAdb.shell("am start --display " + display + " -f 0x18000000"
              + " -a android.intent.action.VIEW -d spotify:home -p com.spotify.music");
          Task spotify = waitForStaging(display, home.bounds);
          staging.recordTask(spotify.id);
          long showedSide = SystemClock.elapsedRealtime();
          timings.put("staging_ms", showedSide - began);
          LocalAdb.shell(SHELL + "moveToSideStage " + spotify.id + " 1");
          awaitSide(spotify.id, home.bounds);
          String pid = LocalAdb.read("pidof com.spotify.music");
          if (!pid.matches("[1-9][0-9]{0,6}")) throw new SecurityException("spotify_process_changed");
          String observed = readMenu(spotify.id, home.bounds, timings, showedSide);
          timings.put("side_account_ms", SystemClock.elapsedRealtime() - showedSide);
          if (!expected.equals(observed)) throw new SecurityException("spotify_side_account_mismatch");
          if (!pid.equals(LocalAdb.read("pidof com.spotify.music")))
            throw new SecurityException("spotify_process_changed");
          return pid;
        }
      } finally {
        restoreHome();
        timings.put("account_total_ms", SystemClock.elapsedRealtime() - began);
      }
    }
  }

  /** Owns the system test display and its Spotify task until close or shell timeout. */
  private static final class StagingDisplay implements AutoCloseable {
    private static final byte[] READY = "MC_SPOTIFY_DISPLAY".getBytes(StandardCharsets.US_ASCII);
    private final LocalAdb channel;
    private int taskId;

    StagingDisplay() throws Exception {
      channel = new LocalAdb();
      try {
        channel.socket.setSoTimeout(3_500);
        channel.deadline = SystemClock.elapsedRealtime() + 32_000;
        if (!"null".equals(LocalAdb.shell("settings get global " + DISPLAY_SETTING)))
          throw new IOException("spotify_side_display_in_use");
        // The independent Android shell cleans up even if the Companion process exits.
        channel.open("shell:mc_spotify_task=; if [ \"$(settings get global " + DISPLAY_SETTING + ")\" != null ]; then exit 75; fi; "
            + "mc_spotify_cleanup() { "
            + "if [ -n \"$mc_spotify_task\" ] && am stack list | awk -v mc_task=\"$mc_spotify_task\" "
            + "'$1==(\"taskId=\" mc_task \":\") && $2 ~ /^com[.]spotify[.]music\\//{found=1} END{exit !found}'; "
            + "then am stack remove \"$mc_spotify_task\" >/dev/null 2>&1; fi; "
            + "if [ \"$(settings get global " + DISPLAY_SETTING + ")\" = '" + DISPLAY_CONFIG + "' ]; "
            + "then settings delete global " + DISPLAY_SETTING + "; fi; }; "
            + "trap mc_spotify_cleanup EXIT; trap 'exit 1' HUP INT TERM; "
            + "settings put global " + DISPLAY_SETTING + " '" + DISPLAY_CONFIG + "' || exit 74; "
            + "echo MC_SPOTIFY_DISPLAY; read -r -t 9 mc_spotify_task || exit 73; "
            + "case \"$mc_spotify_task\" in ''|*[!0-9]*) mc_spotify_task=; exit 0;; esac; "
            + "read -r -t 20 mc_spotify_release");
        if (!java.util.Arrays.equals(READY, channel.exact(READY.length)))
          throw new IOException("spotify_side_unavailable");
      } catch (Exception failure) {
        channel.close();
        throw failure;
      }
    }

    int id() throws Exception {
      long deadline = SystemClock.elapsedRealtime() + 2_500;
      do {
        Matcher match = OVERLAY.matcher(LocalAdb.shell("cmd display get-displays"));
        if (match.find()) {
          int display = Integer.parseInt(match.group(1));
          if (match.find()) throw new IOException("spotify_side_display_in_use");
          return display;
        }
        SystemClock.sleep(120);
      } while (SystemClock.elapsedRealtime() < deadline);
      throw new IOException("spotify_side_unavailable");
    }

    void recordTask(int id) throws Exception {
      if (id <= 0) throw new IOException("spotify_side_unavailable");
      channel.write((id + "\n").getBytes(StandardCharsets.US_ASCII));
      taskId = id;
    }

    @Override public void close() throws Exception {
      try {
        channel.write("MC_SPOTIFY_CLOSED\n".getBytes(StandardCharsets.US_ASCII));
        channel.text(2048);
      } finally {
        channel.close();
        // Close only the exact Spotify task created above, before removing its staging display.
        if (taskId > 0 && spotifyTask(taskId, tasks()) != null)
          LocalAdb.shell("am stack remove " + taskId);
        if (DISPLAY_CONFIG.equals(LocalAdb.shell("settings get global " + DISPLAY_SETTING)))
          LocalAdb.shell("settings delete global " + DISPLAY_SETTING);
      }
    }
  }

  private static Task waitForStaging(int display, Rect screen) throws Exception {
    long deadline = SystemClock.elapsedRealtime() + 2_500;
    do {
      for (Task task : tasks()) {
        if (!task.spotify()) continue;
        if (task.display == 0 && task.visible && task.bounds.equals(screen))
          throw new IOException("spotify_side_unavailable");
        if (task.display == display && task.visible) return task;
      }
      SystemClock.sleep(120);
    } while (SystemClock.elapsedRealtime() < deadline);
    throw new IOException("spotify_side_unavailable");
  }

  private static Rect awaitSide(int id, Rect screen) throws Exception {
    long deadline = SystemClock.elapsedRealtime() + 3_000;
    do {
      Task task = spotifyTask(id, tasks());
      if (task == null) throw new IOException("spotify_side_unavailable");
      if (task.display == 0 && task.visible) {
        if (task.bounds.equals(screen)) throw new IOException("spotify_side_unavailable");
        if (screen.contains(task.bounds) && !task.bounds.isEmpty() && focused(LocalSpotifyUi.PACKAGE))
          return task.bounds;
      }
      SystemClock.sleep(120);
    } while (SystemClock.elapsedRealtime() < deadline);
    throw new IOException("spotify_side_unavailable");
  }

  private static String readMenu(int id, Rect screen, JSONObject timings, long showedSide) throws Exception {
    long deadline = SystemClock.elapsedRealtime() + 8_000;
    long tappedAt = 0;
    boolean expanded = false;
    do {
      Rect side = awaitSide(id, screen);
      if (tappedAt == 0) {
        Rect button = TrainingAccessibilityService.spotifyProfileButton(side);
        if (button != null) {
          tapBounds(button, id, screen, side);
          tappedAt = SystemClock.elapsedRealtime();
          timings.put("profile_menu_open_ms", tappedAt - showedSide);
          continue;
        }
      }
      LocalSpotifyUi.Node root = null;
      try { root = TrainingAccessibilityService.spotifyAccountHeader(); }
      catch (IOException slowHeader) { }
      if (root == null && (tappedAt != 0 && SystemClock.elapsedRealtime() - tappedAt >= 1200
          || tappedAt == 0 && SystemClock.elapsedRealtime() - showedSide >= 2200))
        root = TrainingAccessibilityService.spotifyTree();
      if (tappedAt == 0 && (root == null || LocalSpotifyUi.current(root).isEmpty())) {
        LocalSpotifyUi.Node controls = root;
        if (controls == null) try { controls = TrainingAccessibilityService.spotifySideHeader(side); }
        catch (IOException slowHeader) { }
        if (controls != null) {
          LocalSpotifyUi.Node control = null;
          for (LocalSpotifyUi.Node node : controls.all()) {
            if (!node.enabled || !LocalSpotifyUi.isProfileControl(node)) continue;
            if (control != null) throw new IOException("spotify_side_profile_ambiguous");
            control = node;
          }
          if (control != null) {
            tapControl(control, id, screen, side);
            tappedAt = SystemClock.elapsedRealtime();
            timings.put("profile_menu_open_ms", tappedAt - showedSide);
          }
        }
      }
      if (root != null) {
        String label = LocalSpotifyUi.current(root);
        if (!label.isEmpty()) {
          LocalSpotifyUi.Node expander = LocalSpotifyUi.accountExpander(root);
          if (expander == null) {
            LocalSpotifyUi.target(root, label);
            return label;
          }
          if (!expanded) {
            tapControl(expander, id, screen, side);
            expanded = true;
          }
        }
      }
      SystemClock.sleep(120);
    } while (SystemClock.elapsedRealtime() < deadline);
    throw new IOException("spotify_side_profile_unavailable");
  }

  private static void tapControl(LocalSpotifyUi.Node control, int id, Rect screen, Rect side) throws Exception {
    Matcher bounds = BOUNDS.matcher(control.bounds);
    if (!control.enabled || !LocalSpotifyUi.PACKAGE.equals(control.packageName) || !bounds.matches())
      throw new IOException("spotify_side_profile_unavailable");
    tapBounds(rect(bounds, 1), id, screen, side);
  }

  private static void tapBounds(Rect target, int id, Rect screen, Rect side) throws Exception {
    if (!side.contains(target) || target.isEmpty() || !awaitSide(id, screen).equals(side))
      throw new IOException("spotify_side_profile_unavailable");
    LocalAdb.shell("input tap " + target.centerX() + " " + target.centerY());
  }

  private static void restoreHome() throws Exception {
    if (!focused(TrainingControls.PACKAGE)) LocalAdb.shell(HOME);
    long deadline = SystemClock.elapsedRealtime() + 4_000;
    int stable = 0;
    do {
      stable = focused(TrainingControls.PACKAGE) ? stable + 1 : 0;
      if (stable >= 2) return;
      SystemClock.sleep(120);
    } while (SystemClock.elapsedRealtime() < deadline);
    throw new IOException("spotify_return_failed");
  }

  private static boolean focused(String pkg) throws Exception {
    return Pattern.compile("(?m)^\\s*mCurrentFocus=Window\\{[^\\n]*?\\s"
        + Pattern.quote(pkg) + "/").matcher(LocalAdb.shell("dumpsys window | grep 'mCurrentFocus=' ")).find();
  }

  private static Task visibleHome(List<Task> tasks) throws Exception {
    for (Task task : tasks) {
      if (task.display == 0 && task.visible && task.component.startsWith(TrainingControls.PACKAGE + "/"))
        return task;
    }
    throw new SecurityException("spotify_side_home_required");
  }

  private static Task spotifyTask(int id, List<Task> tasks) {
    for (Task task : tasks) if (task.id == id && task.spotify()) return task;
    return null;
  }

  private static List<Task> tasks() throws Exception {
    List<Task> tasks = new ArrayList<>();
    int display = -1;
    for (String line : LocalAdb.shell("am stack list").split("\\r?\\n")) {
      Matcher header = DISPLAY.matcher(line.trim());
      if (header.find()) display = Integer.parseInt(header.group(1));
      Matcher item = TASK.matcher(line.trim());
      if (display >= 0 && item.find()) tasks.add(new Task(display, Integer.parseInt(item.group(1)),
          item.group(2), rect(item, 3), "true".equals(item.group(7))));
    }
    return tasks;
  }

  private static Rect rect(Matcher match, int first) {
    return new Rect(Integer.parseInt(match.group(first)), Integer.parseInt(match.group(first + 1)),
        Integer.parseInt(match.group(first + 2)), Integer.parseInt(match.group(first + 3)));
  }

  private static final class Task {
    final int display;
    final int id;
    final String component;
    final Rect bounds;
    final boolean visible;

    Task(int display, int id, String component, Rect bounds, boolean visible) {
      this.display = display;
      this.id = id;
      this.component = component;
      this.bounds = bounds;
      this.visible = visible;
    }

    boolean spotify() { return component.startsWith(LocalSpotifyUi.PACKAGE + "/"); }
  }
}
