package de.monstercompanion.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.spotify.android.appremote.api.ConnectionParams;
import com.spotify.android.appremote.api.Connector;
import com.spotify.android.appremote.api.PlayerApi;
import com.spotify.android.appremote.api.SpotifyAppRemote;
import com.spotify.protocol.client.CallResult;
import com.spotify.protocol.types.PlayerState;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/** Official Spotify playback adapter. This class never opens an authorization screen. */
final class SpotifyFamilyRemote implements AutoCloseable {
  private static final String REDIRECT_URI = "http://127.0.0.1:18765/spotify/callback";
  private static final long PRECONNECT_MS = 20_000;
  private static SpotifyFamilyRemote waiting;
  private static String waitingProfile;
  private static String waitingClient;
  private static long waitingUntil;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final CompletableFuture<SpotifyAppRemote> connected = new CompletableFuture<>();
  private boolean closed;
  private SpotifyAppRemote remote;
  private volatile long connectedAt;

  static synchronized void preconnect(Context context, String profile, String clientId) {
    if (reusable(profile, clientId)) return;
    if (waiting != null) waiting.close();
    SpotifyFamilyRemote next = new SpotifyFamilyRemote(context, clientId);
    waiting = next;
    waitingProfile = profile;
    waitingClient = clientId;
    waitingUntil = SystemClock.elapsedRealtime() + PRECONNECT_MS;
    next.main.postDelayed(() -> expire(next), PRECONNECT_MS);
  }

  static synchronized SpotifyFamilyRemote take(Context context, String profile, String clientId) {
    if (reusable(profile, clientId)) {
      SpotifyFamilyRemote connection = waiting;
      waiting = null;
      return connection;
    }
    if (waiting != null) waiting.close();
    waiting = null;
    return new SpotifyFamilyRemote(context, clientId);
  }

  private static boolean reusable(String profile, String clientId) {
    return waiting != null && profile.equals(waitingProfile) && clientId.equals(waitingClient)
        && SystemClock.elapsedRealtime() < waitingUntil && !waiting.connected.isCompletedExceptionally();
  }

  private static synchronized void expire(SpotifyFamilyRemote expected) {
    if (waiting != expected) return;
    waiting = null;
    expected.close();
  }

  SpotifyFamilyRemote(Context context, String clientId) {
    ConnectionParams params = new ConnectionParams.Builder(clientId)
        .setRedirectUri(REDIRECT_URI)
        .showAuthView(false)
        .build();
    main.post(() -> {
      try {
        SpotifyAppRemote.connect(context, params, new Connector.ConnectionListener() {
          @Override public void onConnected(SpotifyAppRemote session) {
            if (closed) {
              SpotifyAppRemote.disconnect(session);
              return;
            }
            remote = session;
            connectedAt = SystemClock.elapsedRealtime();
            connected.complete(session);
          }

          @Override public void onFailure(Throwable failure) {
            connected.completeExceptionally(failure);
          }
        });
      } catch (RuntimeException failure) {
        connected.completeExceptionally(failure);
      }
    });
  }

  PlayerApi player() throws Exception {
    return await(connected, 9_000, "spotify_remote_connection_failed").getPlayerApi();
  }

  long connectedAt() { return connectedAt; }

  PlayerState state(PlayerApi player) throws Exception {
    PlayerState state = call(player::getPlayerState);
    if (state == null) throw new IOException("spotify_remote_state_missing");
    return state;
  }

  String toggle(PlayerApi player, PlayerState before) throws Exception {
    boolean pause = !before.isPaused;
    if (pause) call(player::pause);
    else call(player::resume);
    long deadline = SystemClock.elapsedRealtime() + 3_000;
    do {
      PlayerState after = state(player);
      if (after.isPaused == pause && (pause || after.track != null))
        return pause ? "Spotify pausiert" : "Spotify spielt";
      SystemClock.sleep(120);
    } while (SystemClock.elapsedRealtime() < deadline);
    throw new IOException("spotify_remote_playback_unconfirmed");
  }

  private <T> T call(Supplier<CallResult<T>> request) throws Exception {
    CompletableFuture<T> result = new CompletableFuture<>();
    main.post(() -> {
      try {
        CallResult<T> call = request.get();
        call.setResultCallback(result::complete);
        call.setErrorCallback(result::completeExceptionally);
      } catch (RuntimeException failure) {
        result.completeExceptionally(failure);
      }
    });
    return await(result, 2_500, "spotify_remote_call_failed");
  }

  private static <T> T await(CompletableFuture<T> result, long timeout, String code) throws Exception {
    try {
      return result.get(timeout, TimeUnit.MILLISECONDS);
    } catch (ExecutionException failed) {
      throw new IOException(code, failed.getCause());
    } catch (TimeoutException failed) {
      throw new IOException(code, failed);
    }
  }

  @Override public void close() {
    main.post(() -> {
      closed = true;
      if (remote != null) {
        SpotifyAppRemote.disconnect(remote);
        remote = null;
      }
    });
  }
}
