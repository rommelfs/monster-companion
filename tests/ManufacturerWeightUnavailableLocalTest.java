package de.monstercompanion.app;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Simulates an accidental future Java lock removal, entirely off-device. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=33,shadows=ManufacturerWeightUnavailableLocalTest.FutureLockChange.class)
public class ManufacturerWeightUnavailableLocalTest {
  @Implements(value=WeightControlSafety.class,isInAndroidSdk=false)
  public static class FutureLockChange {
    @Implementation protected static boolean blocked(String action){return false;}
  }
  @Test public void unavailableProductionBindingStillDoesNotAuthorizeControl(){
    ManufacturerWeightTransaction.Result result=ManufacturerWeightTransaction.production();
    Assert.assertEquals(ManufacturerWeightTransaction.Status.UNAVAILABLE,result.status);
    Assert.assertFalse(result.applyAttempted);Assert.assertFalse(result.authorizesDeviceControl());
  }
  @Test public void futureLockChangeCannotResurrectOldWheelWriter()throws Exception{
    LocalDeviceControl adapter=new LocalDeviceControl(RuntimeEnvironment.getApplication()){
      @Override String weight(CommandParser.Command command){throw new AssertionError("Retired wheel path reached");}
      @Override String nativeAgent(){throw new AssertionError("Native transport reached");}
      @Override org.json.JSONObject profile(){throw new AssertionError("Device identity read unexpectedly");}
    };
    String result=adapter.execute(CommandParser.parse("Gewicht auf 34 Kilo"));
    Assert.assertTrue(result.contains("noch nicht angebunden"));Assert.assertFalse(adapter.inputStarted);
  }
}
