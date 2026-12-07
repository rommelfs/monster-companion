package de.monstercompanion.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 33)
public class SpotifyColdStartAccessTest {
  private static final String DEVICE = "6a921cec-0c14-4ecc-aa7f-b05519bb7f50";
  private static final String FAMILY = "e8c57572-f9e2-480f-b3b2-e60293125eb0";
  private static final String OTHER = "c174178a-6c47-4fcc-96fa-882ac5fe975f";
  private static final String CLIENT = "0123456789abcdef0123456789abcdef";
  private static final long NOW = 12345678L;

  @Test public void installationWithoutPairedGrantCannotUseColdStart() throws Exception {
    Context context = RuntimeEnvironment.getApplication();
    SecurityException rejected = assertThrows(SecurityException.class,
        () -> SpotifyColdStartAccess.clientId(context, FAMILY));
    assertEquals("spotify_cold_start_unavailable", rejected.getMessage());
  }

  @Test public void entitlementCanBePreparedBeforeClientRegistration() throws Exception {
    assertEquals("", SpotifyColdStartAccess.permittedClient(grant("", new JSONArray().put(FAMILY)),
        DEVICE, NOW, FAMILY));
  }

  @Test public void clientIsAvailableOnlyForEntitledProfileOnPairedDevice() throws Exception {
    JSONObject config = grant(CLIENT, new JSONArray().put(FAMILY));
    assertEquals(CLIENT, SpotifyColdStartAccess.permittedClient(config, DEVICE, NOW, FAMILY));
    assertThrows(SecurityException.class,
        () -> SpotifyColdStartAccess.permittedClient(config, DEVICE, NOW, OTHER));
    assertThrows(SecurityException.class,
        () -> SpotifyColdStartAccess.permittedClient(config, OTHER, NOW, FAMILY));
  }

  @Test public void expiredImportsAreRejectedAndImportedGrantSurvivesItsTransferWindow() throws Exception {
    JSONObject config = grant(CLIENT, new JSONArray().put(FAMILY));
    assertThrows(SecurityException.class,
        () -> SpotifyColdStartAccess.validate(config, DEVICE, NOW + 600, true));
    assertEquals(CLIENT, SpotifyColdStartAccess.permittedClient(config, DEVICE, NOW + 600, FAMILY));
  }

  @Test public void emptyGrantRevokesAccess() throws Exception {
    assertThrows(SecurityException.class, () -> SpotifyColdStartAccess.permittedClient(
        grant("", new JSONArray()), DEVICE, NOW, FAMILY));
  }

  private static JSONObject grant(String client, JSONArray profiles) throws Exception {
    return new JSONObject().put("schema_version", 1).put("purpose", "spotify_cold_start")
        .put("device_id", DEVICE).put("issued_at_epoch", NOW).put("expires_at_epoch", NOW + 600)
        .put("data", new JSONObject().put("profiles", profiles).put("client_id", client));
  }
}
