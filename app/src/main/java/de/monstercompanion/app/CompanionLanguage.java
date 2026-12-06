package de.monstercompanion.app;

import android.content.Context;

final class CompanionLanguage {
  static final String PREFERENCE="speech_language";
  static final String[] OPTIONS={"auto","de","en"};
  private static volatile String speediance="";

  static void speediance(String visibleLanguage){
    if(visibleLanguage.isEmpty()||visibleLanguage.equals(speediance))return;
    speediance=visibleLanguage;
    OverlayService.refreshLanguage();
  }

  static boolean english(Context context){
    String setting=context.getSharedPreferences("overlay",Context.MODE_PRIVATE).getString(PREFERENCE,"auto");
    return english(setting,speediance,context.getResources().getConfiguration().getLocales().get(0).getLanguage());
  }

  static boolean english(String setting,String detected,String fallback){
    if(setting.equals("en")||setting.equals("de"))return setting.equals("en");
    if(!detected.isEmpty())return detected.equals("en");
    return fallback.equals("en");
  }
}
