package de.monstercompanion.app;
import android.content.*;
final class SpeedianceNavigation {
 static String open(Context context){
  Intent intent=context.getPackageManager().getLaunchIntentForPackage("com.speediance.faraday");
  if(intent==null)return "Speediance ist nicht verfügbar";
  try{intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);context.startActivity(intent);return "Zurück zu Speediance";}catch(RuntimeException error){return "Speediance konnte nicht geöffnet werden";}
 }
 static void openTraining(Context context,String profile,String template){
  String result=open(context);
  if(!result.equals("Zurück zu Speediance")){android.widget.Toast.makeText(context,result,android.widget.Toast.LENGTH_LONG).show();return;}
  if(!TrainingAccessibilityService.available()||!TrainingControls.validTemplateName(template)){
    android.widget.Toast.makeText(context,"Gespeicherte Vorlage unter „Meine Vorlage“ öffnen",android.widget.Toast.LENGTH_LONG).show();return;
  }
  new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->TrainingAccessibilityService.openTemplate(profile,template),600);
 }
}
