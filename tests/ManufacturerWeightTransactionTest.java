package de.monstercompanion.app;

import java.math.BigDecimal;
import java.util.Arrays;
import org.junit.*;
import static de.monstercompanion.app.ManufacturerWeightTransaction.*;

/** Tests the app-side contract without an Android runtime or manufacturer process. */
public class ManufacturerWeightTransactionTest {
  private static final String REQUEST_ID = "0123456789abcdef01234567";

  private static Binding binding() {
    return new Binding(BUILD, "android-boot", 2007, "test-profile", 10, 101,
        "bound-config-object", "free", "kg", "both");
  }

  private static Configuration config(Binding binding, String weight, long readAt, long revision) {
    return new Configuration(binding, Origin.MANUFACTURER_CONFIGURATION, new BigDecimal(weight),
        new BigDecimal("7"), new BigDecimal("110"), new BigDecimal("0.5"), true, readAt, revision);
  }

  private static MemoryBackend backend(Binding binding, Configuration after) {
    Configuration before = config(binding, "92", 1900, 5);
    return new MemoryBackend(before, before, after);
  }

  private static Request request(Binding binding, String target) {
    return new Request(REQUEST_ID, binding, new BigDecimal(target), 4000);
  }

  private static Result run(MemoryBackend backend, Binding binding) {
    return simulate(request(binding, "10"), backend, () -> 2000);
  }

  @Test public void productionRemainsBlockedBeforeAnyTransport() {
    Result result = production();
    Assert.assertEquals(Status.BLOCKED, result.status);
    Assert.assertFalse(result.applyAttempted);
    Assert.assertFalse(result.authorizesDeviceControl());
  }

  @Test public void appOnlyContractRequiresApplyThenUpdateAndReadsOnlyAppConfiguration() {
    Binding binding = binding();
    MemoryBackend backend = backend(binding, config(binding, "10", 2000, 6));
    Result result = run(backend, binding);
    Assert.assertEquals(Status.SIMULATED_APP_CONFIGURATION_VERIFIED, result.status);
    Assert.assertEquals(Arrays.asList("read_configuration", "recheck_configuration",
        "dart_apply_configuration_keep_load_off", "dart_update_without_load_restore",
        "read_configuration_after_update"), backend.operations);
    Assert.assertFalse(result.authorizesDeviceControl());
  }

  @Test public void staleNinetyTwoOrDisplayTenCannotConfirmAppConfiguration() {
    Binding binding = binding();
    Configuration wheel = new Configuration(binding, Origin.WHEEL, BigDecimal.TEN,
        new BigDecimal("7"), new BigDecimal("110"), new BigDecimal("0.5"), true, 2000, 6);
    for (Configuration after : Arrays.asList(config(binding, "92", 2000, 6), wheel)) {
      MemoryBackend backend = backend(binding, after);
      Assert.assertEquals(Status.UNCONFIRMED, run(backend, binding).status);
      Assert.assertEquals(1, backend.applies);
      Assert.assertEquals(1, backend.updates);
    }
  }

  @Test public void changedOwnerOrProfileStopsBeforeApply() {
    Binding binding = binding();
    Configuration before = config(binding, "92", 1900, 5);
    for (Binding changed : Arrays.asList(
        new Binding(BUILD, "android-boot", 2007, "test-profile", 10, 101,
            "different-owner", "free", "kg", "both"),
        new Binding(BUILD, "android-boot", 2007, "another-profile", 10, 102,
            "bound-config-object", "free", "kg", "both"))) {
      MemoryBackend backend = new MemoryBackend(before, config(changed, "92", 1999, 5), null);
      Assert.assertEquals(Status.REJECTED, run(backend, binding).status);
      Assert.assertEquals(0, backend.applies);
    }
  }

  @Test public void wrongUnitOrBuildStopsBeforeAnyOperation() {
    for (Binding binding : Arrays.asList(
        new Binding(BUILD, "android-boot", 2007, "test-profile", 10, 101,
            "bound-config-object", "free", "lbs", "both"),
        new Binding("wrong-build", "android-boot", 2007, "test-profile", 10, 101,
            "bound-config-object", "free", "kg", "both"))) {
      MemoryBackend backend = backend(binding, null);
      Assert.assertEquals(Status.REJECTED, run(backend, binding).status);
      Assert.assertTrue(backend.operations.isEmpty());
    }
  }

  @Test public void activeLoadOrUnknownGridStopsBeforeApply() {
    Binding binding = binding();
    for (Configuration before : Arrays.asList(
        new Configuration(binding, Origin.MANUFACTURER_CONFIGURATION, new BigDecimal("92"),
            new BigDecimal("7"), new BigDecimal("110"), new BigDecimal("0.5"), false, 1900, 5),
        new Configuration(binding, Origin.MANUFACTURER_CONFIGURATION, new BigDecimal("92"),
            new BigDecimal("7"), new BigDecimal("110"), new BigDecimal("0.1"), true, 1900, 5))) {
      MemoryBackend backend = new MemoryBackend(before, before, null);
      Assert.assertEquals(Status.REJECTED, run(backend, binding).status);
      Assert.assertEquals(0, backend.applies);
    }
  }

  @Test public void outOfRangeAndOffGridDoNotGetRounded() {
    Binding binding = binding();
    for (String target : Arrays.asList("6", "110.5", "10.2")) {
      MemoryBackend backend = backend(binding, null);
      Assert.assertEquals(Status.REJECTED, simulate(request(binding, target), backend, () -> 2000).status);
      Assert.assertEquals(0, backend.applies);
    }
  }

  @Test public void aChangedRevisionRequiresNewAppEvidenceAfterApply() {
    Binding binding = binding();
    for (Configuration after : Arrays.asList(
        config(binding, "10", 1999, 6), config(binding, "10", 2000, 5))) {
      Assert.assertEquals(Status.UNCONFIRMED, run(backend(binding, after), binding).status);
    }
  }

  @Test public void updateFailureAndDuplicateNeverRetryOrRevertTheSet() {
    Binding binding = binding();
    MemoryBackend backend = backend(binding, config(binding, "10", 2000, 6));
    backend.failUpdate = true;
    Assert.assertEquals(Status.UNCONFIRMED, run(backend, binding).status);
    Assert.assertEquals(Status.REJECTED, run(backend, binding).status);
    Assert.assertEquals(1, backend.applies);
    Assert.assertEquals(1, backend.updates);
    Assert.assertEquals(BigDecimal.TEN, backend.storedWeight);
  }

  @Test public void applyFailureSkipsUpdateAndDoesNotExecuteAgain() {
    Binding binding = binding();
    MemoryBackend backend = backend(binding, config(binding, "10", 2000, 6));
    backend.failApply = true;
    Assert.assertEquals(Status.UNCONFIRMED, run(backend, binding).status);
    Assert.assertEquals(Status.REJECTED, run(backend, binding).status);
    Assert.assertEquals(1, backend.applies);
    Assert.assertEquals(0, backend.updates);
  }

  @Test public void expiredRequestAndMissingContractNeverApply() {
    Binding binding = binding();
    MemoryBackend backend = backend(binding, config(binding, "10", 2000, 6));
    Assert.assertEquals(Status.REJECTED, simulate(request(binding, "10"), backend, () -> 4000).status);
    backend.contractAvailable = false;
    Assert.assertEquals(Status.REJECTED, run(backend, binding).status);
    Assert.assertTrue(backend.operations.isEmpty());
  }

  @Test public void postApplyTimeoutIsUnconfirmedAndNoAutomaticRetryFollows() {
    Binding binding = binding();
    MemoryBackend backend = backend(binding, config(binding, "10", 2000, 6));
    Result result = simulate(request(binding, "10"), backend, () -> backend.applies > 0 ? 5000 : 2000);
    Assert.assertEquals(Status.UNCONFIRMED, result.status);
    Assert.assertEquals(1, backend.applies);
  }
}
