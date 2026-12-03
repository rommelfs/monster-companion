package de.monstercompanion.app;
import android.content.*;
final class SpeedianceNavigation {
 static String open(Context context){
  Intent intent=context.getPackageManager().getLaunchIntentForPackage("com.speediance.faraday");
  if(intent==null)return "Speediance ist nicht verfügbar";
  try{intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);context.startActivity(intent);return "Zurück zu Speediance";}catch(RuntimeException error){return "Speediance konnte nicht geöffnet werden";}
 }
}
