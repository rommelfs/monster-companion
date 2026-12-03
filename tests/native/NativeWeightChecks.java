package de.monstercompanion.nativebridge;

/** Fail-closed scene checks; shared with device-free regression fixtures. */
public final class NativeWeightChecks {
  public static void scene(boolean free,boolean kg,boolean otherUnit,int on,int off) {
    if(!free||!kg||otherUnit)throw new IllegalArgumentException("free_training_kg_not_unique");
    if(on!=1||off!=0)throw new IllegalArgumentException("load_off_not_unique");
  }
}
