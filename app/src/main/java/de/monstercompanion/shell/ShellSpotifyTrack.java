package de.monstercompanion.shell;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Looper;
import android.os.Process;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import org.json.JSONObject;

/** Read the current Spotify track from Android's media session under the existing ADB shell UID. */
public final class ShellSpotifyTrack {
  private static final String SPOTIFY = "com.spotify.music";
  private static final int COVER_PX = 160;

  public static void main(String[] args) throws Exception {
    if (args.length != 0 || Process.myUid() != 2000)
      throw new SecurityException("Existing ADB shell only");
    if (Looper.myLooper() == null) Looper.prepareMainLooper();
    Class<?> activityThread = Class.forName("android.app.ActivityThread");
    Object thread = activityThread.getMethod("systemMain").invoke(null);
    Context system = (Context) activityThread.getMethod("getSystemContext").invoke(thread);
    Context shell = system.createPackageContext("com.android.shell", 0);
    initializeMediaModule();
    MediaSessionManager manager = shell.getSystemService(MediaSessionManager.class);

    MediaController selected = null;
    int sessions = 0, playingSessions = 0;
    for (MediaController controller : manager.getActiveSessions(null)) {
      if (!SPOTIFY.equals(controller.getPackageName())) continue;
      sessions++;
      PlaybackState state = controller.getPlaybackState();
      if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
        playingSessions++;
        selected = controller;
      } else if (sessions == 1) {
        selected = controller;
      }
    }
    JSONObject reply = new JSONObject();
    if (selected != null && (sessions == 1 || playingSessions == 1)) {
      PlaybackState state = selected.getPlaybackState();
      if (state != null) reply.put("playing", state.getState() == PlaybackState.STATE_PLAYING);
      MediaMetadata metadata = selected.getMetadata();
      if (metadata != null) {
        MediaDescription description = metadata.getDescription();
        reply.put("title", label(metadata.getText(MediaMetadata.METADATA_KEY_TITLE), description.getTitle()));
        reply.put("artist", label(metadata.getText(MediaMetadata.METADATA_KEY_ARTIST),
            metadata.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST), description.getSubtitle()));
        Bitmap image = description.getIconBitmap();
        if (image == null) image = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (image == null) image = contentArtwork(shell, description.getIconUri());
        if (image != null) reply.put("cover", thumbnail(image));
      }
    }
    System.out.println(reply);
    System.exit(0);
  }

  private static void initializeMediaModule() throws ReflectiveOperationException {
    // app_process starts outside Zygote's media module initialization.
    Class<?> initializer;
    try {
      initializer = Class.forName("android.media.MediaFrameworkPlatformInitializer");
    } catch (ClassNotFoundException legacy) {
      return;
    }
    if (initializer.getMethod("getMediaServiceManager").invoke(null) != null) return;
    Class<?> serviceManager = Class.forName("android.media.MediaServiceManager");
    initializer.getMethod("setMediaServiceManager", serviceManager)
        .invoke(null, serviceManager.getConstructor().newInstance());
  }

  private static String label(CharSequence... values) {
    for (CharSequence value : values) {
      if (value == null) continue;
      String text = value.toString().replaceAll("[\\r\\n\\p{Cntrl}]+", " ").trim();
      if (!text.isEmpty()) return text.substring(0, Math.min(256, text.length()));
    }
    return "";
  }

  private static Bitmap contentArtwork(Context shell, Uri uri) {
    if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null
        || !uri.getAuthority().startsWith(SPOTIFY + ".")) return null;
    try {
      BitmapFactory.Options size = new BitmapFactory.Options();
      size.inJustDecodeBounds = true;
      try (InputStream input = shell.getContentResolver().openInputStream(uri)) {
        BitmapFactory.decodeStream(input, null, size);
      }
      if (size.outWidth <= 0 || size.outHeight <= 0 || size.outWidth > 4096 || size.outHeight > 4096)
        return null;
      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inSampleSize = Math.max(1, Math.max(size.outWidth, size.outHeight) / COVER_PX);
      try (InputStream input = shell.getContentResolver().openInputStream(uri)) {
        return BitmapFactory.decodeStream(input, null, options);
      }
    } catch (Exception unavailable) {
      return null;
    }
  }

  private static String thumbnail(Bitmap image) {
    float scale = Math.min(1f, (float) COVER_PX / Math.max(image.getWidth(), image.getHeight()));
    Bitmap small = Bitmap.createScaledBitmap(image, Math.max(1, Math.round(image.getWidth() * scale)),
        Math.max(1, Math.round(image.getHeight() * scale)), true);
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    if (!small.compress(Bitmap.CompressFormat.JPEG, 83, output)) return "";
    return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
  }
}
