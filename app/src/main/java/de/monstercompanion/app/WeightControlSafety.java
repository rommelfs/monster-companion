package de.monstercompanion.app;

/** Keep the legacy executor gated. Weight and load-on use the guarded overlay routes. */
final class WeightControlSafety {
  static boolean blocked(String action){return "weight_set".equals(action)||"load_on".equals(action);}
  static String message(){return "Befehl über diesen Steuerweg gesperrt · bitte am Gerät prüfen";}
}
