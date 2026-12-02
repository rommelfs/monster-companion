package de.monstercompanion.app;

import android.app.AlertDialog;
import android.os.Handler;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import java.util.ArrayList;
import org.json.*;

/** PIN gate and explicit review UI. No manufacturer or training actions. */
final class ParentMode {
  final FamilyActivity activity;
  final ParentStore store;
  final Handler handler=new Handler();
  final ArrayList<AlertDialog> dialogs=new ArrayList<>();
  boolean busy,foreground=true;
  int generation;
  final Runnable timeout;
  ParentMode(FamilyActivity activity,ParentStore store){this.activity=activity;this.store=store;timeout=() -> {if(!store.active())lock();else schedule();};}
  void schedule(){handler.removeCallbacks(timeout);handler.postDelayed(timeout,ParentStore.SESSION_MS);}
  void interaction(){if(store.unlocked&&!store.active()){lock();return;}if(store.active()){store.touch();schedule();}}
  void lock(){store.lock();handler.removeCallbacks(timeout);for(AlertDialog d:new ArrayList<>(dialogs))d.dismiss();dialogs.clear();activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);}
  void pause(){foreground=false;generation++;lock();}
  void resume(){foreground=true;}
  AlertDialog show(AlertDialog.Builder builder){
    activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    AlertDialog dialog=builder.create();dialog.setOnDismissListener(d -> dialogs.remove(dialog));dialogs.add(dialog);dialog.show();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);return dialog;
  }
  AlertDialog.Builder builder(){return new AlertDialog.Builder(activity,android.R.style.Theme_Material_Light_Dialog_Alert);}
  LinearLayout card(){LinearLayout card=new LinearLayout(activity);card.setOrientation(1);card.setPadding(activity.dp(20),activity.dp(8),activity.dp(20),activity.dp(16));return card;}
  void line(LinearLayout card,String value){card.addView(activity.text(value,17,0xff333d39));}
  ScrollView scroll(LinearLayout card){ScrollView s=new ScrollView(activity);s.addView(card);return s;}
  EditText field(LinearLayout card,String hint){EditText e=new EditText(activity);e.setSingleLine(true);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(12)});e.setTextColor(0xff26332c);e.setHintTextColor(0xff647268);e.setHint(hint);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);e.setImportantForAutofill(2);card.addView(e);return e;}
  void open(){
    try {
      if(!foreground||busy)return;
      if(!store.paired()){show(builder().setTitle("Elternmodus einrichten").setMessage("Einmalig am verbundenen Rechner koppeln. Danach richtest du hier deine eigene Eltern-PIN ein.").setPositiveButton("Schließen",(d,w)->lock()));return;}
      if(!store.pinRequired()){store.openWithoutPin();schedule();home();return;}
      if(store.active()){home();return;}
      credentials(!store.configured(),false);
    }catch(Exception e){error("Elternmodus konnte nicht geöffnet werden.");}
  }
  void credentials(boolean setup,boolean change){
    credentials(setup,change,()->home());
  }
  void credentials(boolean setup,boolean change,Runnable after){
    LinearLayout card=card();
    if(setup)line(card,"Der einmalige Einrichtungscode liegt auf deinem Rechner. Danach wählst du eine eigene PIN mit 6 bis 12 Ziffern.");
    EditText code=setup?field(card,"Einrichtungscode vom Rechner"):null;
    EditText pin=field(card,change||setup?"Neue Eltern-PIN (6–12 Ziffern)":"Eltern-PIN");
    EditText repeat=setup||change?field(card,"Neue PIN wiederholen"):null;
    TextView status=activity.text("",15,0xff803e2a);card.addView(status);
    AlertDialog dialog=show(builder().setTitle(change?"Eltern-PIN ändern":setup?"Eltern-PIN einrichten":"Elternmodus entsperren").setView(scroll(card))
        .setNegativeButton("Abbrechen",(d,w)->lock()).setPositiveButton("Bestätigen",null));
    dialog.getButton(-1).setOnClickListener(v -> {
      if(!foreground||busy)return;busy=true;int attemptGeneration=generation;
      String p=pin.getText().toString(),r=repeat==null?"":repeat.getText().toString(),c=code==null?"":code.getText().toString();
      pin.setText("");if(repeat!=null)repeat.setText("");if(code!=null)code.setText("");
      dialog.getButton(-1).setEnabled(false);status.setText("Wird geprüft …");
      new Thread(() -> {
        String failure=null;
        try{if(change)store.changePin(p,r);else if(setup)store.setup(c,p,r);else store.login(p);}
        catch(Exception e){failure=e instanceof SecurityException||e instanceof IllegalArgumentException?e.getMessage():"Prüfung nicht möglich. Bitte erneut versuchen.";}
        final String result=failure;
        activity.runOnUiThread(() -> {
          busy=false;
          if(!foreground||attemptGeneration!=generation||!dialog.isShowing()){store.lock();return;}
          if(result!=null){status.setText(result);dialog.getButton(-1).setEnabled(true);return;}
          dialog.dismiss();schedule();after.run();
        });
      },"parent-pin").start();
    });
  }
  void settings(){
    try {
      if(!foreground||busy)return;
      if(!store.paired()){error("Bitte zuerst am verbundenen Rechner koppeln.");return;}
      if(store.pinRequired()&&store.configured()&&!store.active()){
        credentials(false,false,()->settings());return;
      }
      LinearLayout card=card();
      line(card,"PIN-Schutz und Elternfreigabe sind unabhängig einstellbar. Die Einstellungen gelten für alle Familienprofile.");
      CheckBox protect=new CheckBox(activity);protect.setText("PIN-Schutz verwenden");protect.setTextColor(0xff26332c);protect.setChecked(store.pinRequired());card.addView(protect);
      CheckBox approval=new CheckBox(activity);approval.setText("Neue Kinderpläne nur nach Elternfreigabe");approval.setTextColor(0xff26332c);approval.setChecked(store.childApprovalRequired());card.addView(approval);
      line(card,"Ohne Elternfreigabe werden passende Kinderentwürfe nach dem Rechner-Abgleich direkt auswählbar. Sie erhalten keinen Freigabevermerk. Profil-Ausschlüsse und offene Gewichte werden weiterhin geprüft.");
      AlertDialog dialog=show(builder().setTitle("Familieneinstellungen").setView(scroll(card)).setNegativeButton("Abbrechen",(d,w)->lock()).setPositiveButton("Speichern",null));
      dialog.setOnCancelListener(d->lock());
      dialog.getButton(-1).setOnClickListener(v->{try{store.setPolicy(protect.isChecked(),approval.isChecked());lock();activity.render();}catch(Exception e){lock();error("Einstellungen und Abgleich bitte erneut prüfen.");}});
    }catch(Exception e){lock();error("PIN-Einstellungen konnten nicht geöffnet werden.");}
  }
  void home(){
    try {
      store.require();LinearLayout card=card();line(card,"Elternmodus ist entsperrt. Er sperrt sich beim Verlassen und nach zwei Minuten ohne Bedienung.");
      JSONObject review=store.review();
      if(review==null||!store.current(review))line(card,"Die Prüfunterlagen müssen über den verbundenen Rechner aktualisiert werden. Gespeicherte Freigaben bleiben erhalten.");
      else {
        JSONArray profiles=review.getJSONArray("profiles");
        for(int i=0;i<profiles.length();i++){
          JSONObject profile=profiles.getJSONObject(i);String id=profile.getString("profile_id");
          activity.button(card,profile.getString("display_name")+" · Pläne prüfen",()->reviewProfile(id));
        }
      }
      activity.button(card,"Freigaben zum Abgleich bereitstellen",()->{try{store.exportReceipts();error("Freigaben stehen für den Abgleich am verbundenen Rechner bereit.");}catch(Exception e){error("Abgleich nicht möglich. Gespeicherte Freigaben bleiben erhalten.");}});
      activity.button(card,"PIN-Schutz einstellen",()->settings());
      boolean configured=store.configured();
      activity.button(card,configured?"Eltern-PIN ändern":"Eltern-PIN einrichten",()->credentials(!configured,configured));
      AlertDialog home=show(builder().setTitle("Elternmodus").setView(scroll(card)).setNegativeButton("Elternmodus sperren",(d,w)->lock()));
      home.setOnCancelListener(d->lock());
    }catch(Exception e){lock();}
  }
  void reviewProfile(String id){
    try {
      store.require();JSONObject r=store.review();if(!store.current(r))throw new SecurityException();
      JSONObject profile=store.child(r,id);LinearLayout card=card();
      line(card,"Aktuelle Hinweise werden bei jeder Freigabe geprüft.");
      list(card,"Ausgeschlossene Muskeln",profile.getJSONArray("excluded_muscles"));
      list(card,"Ausgeschlossene Übungen",profile.getJSONArray("blocked_movements"));
      String complaint=profile.getString("complaint_text");line(card,"Weitere Beschwerden: "+(complaint.trim().isEmpty()?"Keine Angaben hinterlegt.":complaint));
      if(!profile.getBoolean("context_ready"))line(card,"Die Profilhinweise erfordern eine Aktualisierung oder Prüfung am Rechner. Freigaben sind gesperrt.");
      JSONArray plans=profile.getJSONArray("plans");if(plans.length()==0)line(card,"Keine neuen Trainingsentwürfe vorhanden.");
      for(int i=0;i<plans.length();i++){
        JSONObject plan=plans.getJSONObject(i);String planId=plan.getString("plan_id");int version=plan.getInt("version");
        boolean approved=store.locallyApproved(id,planId,version,profile.getString("constraints_hash"));
        activity.button(card,plan.getJSONObject("content").getString("name")+" · Version "+version+(approved?" · freigegeben":""),()->reviewPlan(id,planId,version));
      }
      show(builder().setTitle(profile.getString("display_name")+" · Trainingsprüfung").setView(scroll(card)).setNegativeButton("Zurück",null));
    }catch(Exception e){error("Bitte den Elternmodus und die aktuellen Prüfunterlagen erneut öffnen.");}
  }
  void list(LinearLayout card,String title,JSONArray values)throws Exception {
    line(card,title+": "+(values.length()==0?"Keine hinterlegt.":""));for(int i=0;i<values.length();i++)line(card,"• "+values.getString(i));
  }
  void reviewPlan(String profileId,String planId,int version){
    try {
      store.require();JSONObject r=store.review();if(!store.current(r))throw new SecurityException();
      JSONObject profile=store.child(r,profileId),plan=store.findPlan(profile,planId,version),content=plan.getJSONObject("content");
      String child=profile.getString("display_name");LinearLayout card=card();
      line(card,child+" · Version "+version+" · "+content.getInt("duration_minutes")+" Minuten");
      JSONArray exercises=content.getJSONArray("exercises");
      for(int i=0;i<exercises.length();i++){
        JSONObject e=exercises.getJSONObject(i);String detail=(i+1)+". "+plan.getJSONObject("titles").getString(String.valueOf(e.getLong("movement_id")));
        detail+="\nSätze: "+(e.has("sets")?e.getInt("sets"):"nicht festgelegt")+" · Wiederholungen: "+(e.has("repetitions")?e.getInt("repetitions"):"nicht festgelegt");
        if(e.has("duration_seconds"))detail+="\nDauer: "+e.getInt("duration_seconds")+" s";
        if(e.has("rest_seconds"))detail+=" · Pause: "+e.getInt("rest_seconds")+" s";
        detail+="\nGewicht: "+(e.has("weight_kg")?e.getDouble("weight_kg")+" kg":"nicht festgelegt");line(card,detail);
      }
      activity.button(card,"Importvorschau",()->importPreview(profileId,planId,version));
      list(card,"Ausgeschlossene Muskeln",profile.getJSONArray("excluded_muscles"));list(card,"Ausgeschlossene Übungen",profile.getJSONArray("blocked_movements"));
      line(card,"Weitere Beschwerden: "+(profile.getString("complaint_text").trim().isEmpty()?"Keine Angaben hinterlegt.":profile.getString("complaint_text")));
      boolean approved=store.locallyApproved(profileId,planId,version,profile.getString("constraints_hash"));
      boolean allowed=profile.getBoolean("context_ready")&&plan.getJSONArray("conflicts").length()==0;
      if(!allowed)line(card,"Freigabe gesperrt: Dieser Entwurf oder die Profilhinweise müssen zuerst am Rechner geprüft werden.");
      else if(approved)line(card,"Diese Version ist auf dem Gerät bereits freigegeben.");
      else activity.button(card,"Prüfung abschließen",()->confirm(r,profile,plan));
      line(card,"Die Freigabe macht genau diese Version in Companion auswählbar. Das Training wird separat am Gym Monster geöffnet und gestartet.");
      show(builder().setTitle(content.getString("name")).setView(scroll(card)).setNegativeButton("Zurück",null));
    }catch(Exception e){error("Prüfstand nicht verfügbar. Bitte erneut öffnen.");}
  }
  void importPreview(String profileId,String planId,int version){
    try {
      store.require();JSONObject r=store.review();if(!store.current(r))throw new SecurityException();
      JSONObject profile=store.child(r,profileId),plan=store.findPlan(profile,planId,version);
      JSONObject display=new JSONObject(plan.toString());JSONArray rows=display.getJSONObject("content").getJSONArray("exercises");
      for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);row.put("title",plan.getJSONObject("titles").getString(String.valueOf(row.getLong("movement_id"))));}
      boolean approved=store.locallyApproved(profileId,planId,version,profile.getString("constraints_hash"));
      JSONObject model=ImportPreview.fromPlan(display,profile.getString("display_name"),true,approved,r.optLong("expires_at_epoch",0));
      model.put("parent_approval_required",store.childApprovalRequired()).put("approval_optional",!store.childApprovalRequired());
      model.put("blockers",plan.getJSONArray("conflicts"));
      // Track this private dialog so backgrounding, timeout and explicit lock dismiss it.
      AlertDialog preview=show(ImportPreview.builder(activity,model));NativeFlow.decorate(preview);
    }catch(Exception unavailable){lock();error("Bitte den Elternmodus und die aktuellen Prüfunterlagen erneut öffnen.");}
  }
  void confirm(JSONObject r,JSONObject profile,JSONObject plan){
    try {
      store.require();String child=profile.getString("display_name");LinearLayout card=card();CheckBox checked=new CheckBox(activity);
      checked.setText("Ich habe diesen Plan und die aktuellen Hinweise für "+child+" geprüft.");checked.setTextColor(0xff26332c);card.addView(checked);
      AlertDialog dialog=show(builder().setTitle("Version "+plan.getInt("version")+" freigeben?").setView(card).setNegativeButton("Abbrechen",null).setPositiveButton("Für "+child+" freigeben",null));
      dialog.getButton(-1).setEnabled(false);checked.setOnCheckedChangeListener((b,on)->dialog.getButton(-1).setEnabled(on));
      dialog.getButton(-1).setOnClickListener(v->{
        if(!checked.isChecked()||!foreground)return;
        try {
          boolean exported=store.approve(r.getString("bundle_id"),profile.getString("profile_id"),plan.getString("plan_id"),plan.getInt("version"),plan.getString("content_hash"),plan.getString("constraints_hash"));
          lock();activity.render();error("Diese Planversion ist freigegeben und jetzt in der Kinderansicht auswählbar. "+(exported?"Der Abgleich mit dem Rechner steht bereit.":"Die Abgleichkopie muss im Elternmodus erneut bereitgestellt werden."));
        }catch(Exception e){lock();error("Freigabe nicht abgeschlossen. Bitte Prüfstand und Verbindung erneut prüfen.");}
      });
    }catch(Exception e){lock();}
  }
  void error(String message){show(builder().setTitle("Elternmodus").setMessage(message).setPositiveButton("Schließen",(d,w)->{if(!store.active())lock();}));}
}
