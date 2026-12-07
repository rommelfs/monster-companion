package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/** Local App Remote entitlement signed for a specific paired device and its family profiles. */
final class SpotifyColdStartAccess {
  static final String FILE = "spotify-cold-start.json";
  private static final String PURPOSE = "spotify_cold_start";

  private SpotifyColdStartAccess() {}

  /** An empty client ID means the family entitlement is staged but Spotify setup is pending. */
  static synchronized String clientId(Context context, String profileId) throws Exception {
    ParentStore signer = new ParentStore(context);
    File stored = new File(context.getFilesDir(), FILE);
    File external = context.getExternalFilesDir(null);
    File pending = external == null ? null : new File(external, FILE);
    if (!stored.isFile() && (pending == null || !pending.isFile()))
      throw new SecurityException("spotify_cold_start_unavailable");

    String deviceId = signer.state().getString("device_id");
    long now = System.currentTimeMillis() / 1000;
    JSONObject saved = stored.isFile() ? new JSONObject(ParentStore.read(stored)) : null;
    JSONObject config = saved == null ? null : signer.verify(saved);
    if (pending != null && pending.isFile()) {
      JSONObject envelope = new JSONObject(ParentStore.read(pending));
      JSONObject incoming = signer.verify(envelope);
      validate(incoming, deviceId, now, true);
      if (config != null) {
        validate(config, deviceId, now, false);
        long oldTime = config.getLong("issued_at_epoch");
        long newTime = incoming.getLong("issued_at_epoch");
        if (newTime < oldTime || (newTime == oldTime
            && !envelope.getString("payload").equals(saved.getString("payload"))))
          throw new SecurityException("spotify_cold_start_grant_older");
      }
      ParentStore.write(stored, envelope.toString());
      if (!pending.delete()) throw new IOException("spotify_cold_start_grant_incomplete");
      config = incoming;
    }
    return permittedClient(config, deviceId, now, profileId);
  }

  static String permittedClient(JSONObject config, String deviceId, long now, String profileId)
      throws Exception {
    JSONObject data = validate(config, deviceId, now, false);
    JSONArray profiles = data.getJSONArray("profiles");
    for (int i = 0; i < profiles.length(); i++) {
      if (profiles.getString(i).equals(profileId)) return data.optString("client_id", "");
    }
    throw new SecurityException("spotify_cold_start_profile_not_allowed");
  }

  static JSONObject validate(JSONObject config, String deviceId, long now, boolean incoming)
      throws Exception {
    if (config == null || config.optInt("schema_version") != 1
        || !PURPOSE.equals(config.optString("purpose")) || !deviceId.equals(config.optString("device_id")))
      throw new SecurityException("spotify_cold_start_wrong_device");
    long issued = config.getLong("issued_at_epoch");
    long end = config.getLong("expires_at_epoch");
    if (issued <= 0 || issued > now + 5 || end <= issued || end > issued + 600 || (incoming && end <= now))
      throw new SecurityException("spotify_cold_start_grant_expired");
    JSONObject data = config.getJSONObject("data");
    String client = data.optString("client_id", "");
    if (!client.isEmpty() && !client.matches("[0-9a-f]{32}"))
      throw new SecurityException("spotify_cold_start_client_invalid");
    JSONArray profiles = data.getJSONArray("profiles");
    if (profiles.length() > 16) throw new SecurityException("spotify_cold_start_grant_invalid");
    Set<String> unique = new HashSet<>();
    for (int i = 0; i < profiles.length(); i++) {
      String id = profiles.getString(i);
      if (!UUID.fromString(id).toString().equals(id) || !unique.add(id))
        throw new SecurityException("spotify_cold_start_grant_invalid");
    }
    return data;
  }
}
