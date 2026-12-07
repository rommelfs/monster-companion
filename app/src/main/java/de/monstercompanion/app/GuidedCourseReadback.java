package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Local, read-only observation of the active guided set. */
final class GuidedCourseReadback {
  private static final String LIBRARY = "libmonster_course_weight_read.so";
  private static final Pattern REPLY = Pattern.compile(
      "MC_COURSE_WEIGHT_V2 ([1-9][0-9]{0,6}) (0|[1-9][0-9]{0,3}) ([1-9][0-9]{0,18}) ([1-9][0-9]{0,3}) ([0-9]{1,3}(?:\\.[0-9]{1,8})?)(?: (-1|0|1))?");

  static final class Value {
    final int exerciseIndex;
    final String exerciseId;
    final int set;
    final BigDecimal kg;
    final int paused;

    Value(int exerciseIndex, String exerciseId, int set, BigDecimal kg, int paused) {
      this.exerciseIndex = exerciseIndex;
      this.exerciseId = exerciseId;
      this.set = set;
      this.kg = kg;
      this.paused = paused;
    }

    boolean sameSlot(Value other) {
      return other != null && exerciseIndex == other.exerciseIndex && exerciseId.equals(other.exerciseId)
          && set == other.set;
    }
  }

  static String read(Context context, boolean english) {
    try {
      JSONObject before = slot();
      if (before == null) return english
          ? "Open a guided workout with the load off and the set list closed."
          : "Geführtes Training bei Last aus und geschlossener Satzliste öffnen.";

      String pid = processId();
      Value value = observe(context, pid);
      JSONObject after = slot();
      if (!pid.equals(processId()) || !GuidedWeightUi.sameSlot(before, after)) return english
          ? "The workout view changed. Read the set weight again."
          : "Trainingsansicht geändert. Bitte Satzgewicht erneut lesen.";

      if (value.set != before.getInt("set")) throw new IOException("Unconfirmed live set");
      String amount = value.kg.stripTrailingZeros().toPlainString();
      if (!english) amount = amount.replace('.', ',');
      boolean combined = GuidedWeightUi.COMBINED.equals(before.getString("side"));
      String unit = combined ? (english ? " kg total" : " kg gesamt") : (english ? " kg per side" : " kg pro Seite");
      return before.getString("exercise") + " · " + (english ? "Set " : "Satz ")
          + before.getInt("set") + "/" + before.getInt("set_count")
          + "\n" + amount + unit + (english ? " · app model" : " · App-Modell");
    } catch (Exception unavailable) {
      return english ? "Set weight unavailable from the app model."
          : "Satzgewicht im App-Modell nicht eindeutig lesbar.";
    }
  }

  static Value observe(Context context, String pid) throws Exception {
    if (!pid.matches("[1-9][0-9]{0,6}")) throw new IOException("Unknown Speediance process");
    File directory = new File(context.getApplicationInfo().nativeLibraryDir).getCanonicalFile();
    File reader = new File(directory, LIBRARY).getCanonicalFile();
    if (!directory.equals(reader.getParentFile()) || !reader.isFile()
        || !reader.getPath().matches("/data/app/(?:~~[A-Za-z0-9_+=-]+/)?de\\.monstercompanion\\.app-[A-Za-z0-9_+=-]+/lib/arm64/libmonster_course_weight_read\\.so"))
      throw new IOException("Satzleser für diese Installation nicht verfügbar");

    // The package-installed executable accepts only a PID and opens the process read-only.
    String reply = LocalAdb.shell("su 0 '" + reader.getPath() + "' " + pid + " 2>/dev/null");
    return parse(reply, pid);
  }

  private static JSONObject slot() {
    try {
      JSONObject slot = new JSONObject(TrainingAccessibilityService.guidedCourseSlot());
      return slot.has("side") ? slot : null;
    } catch (Exception unavailable) {
      return null;
    }
  }

  private static String processId() throws Exception {
    String pid = LocalAdb.read("pidof com.speediance.faraday");
    if (!pid.matches("[1-9][0-9]{0,6}")) throw new IOException("Unknown Speediance process");
    return pid;
  }

  static Value parse(String reply, String pid) throws IOException {
    Matcher match = REPLY.matcher(reply);
    if (!match.matches() || !pid.equals(match.group(1)))
      throw new IOException("Riverpod-Satzgewicht nicht eindeutig lesbar");
    int exercise = Integer.parseInt(match.group(2)), set = Integer.parseInt(match.group(4));
    BigDecimal kg = new BigDecimal(match.group(5));
    if (exercise >= 1024 || set > 1024 || kg.compareTo(BigDecimal.valueOf(120)) > 0)
      throw new IOException("Ungültige Übung, Satznummer oder Gewicht");
    int paused=match.group(6)==null?-1:Integer.parseInt(match.group(6));
    return new Value(exercise, match.group(3), set, kg,paused);
  }

  private GuidedCourseReadback() {}
}
