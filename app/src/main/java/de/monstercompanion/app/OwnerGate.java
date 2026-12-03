package de.monstercompanion.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.text.InputFilter;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;

/** A single explicit owner authorization, separate from training-plan approval. */
final class OwnerGate {
  interface Action {void run() throws Exception;}
  final CompanionDialogActivity activity;
  final ParentStore parent;
  AlertDialog dialog;
  boolean foreground=true,busy;
  int generation;
  OwnerGate(CompanionDialogActivity activity,ParentStore parent){this.activity=activity;this.parent=parent;}
  void resume(){foreground=true;}
  void pause(){foreground=false;generation++;parent.lock();if(dialog!=null)dialog.dismiss();dialog=null;}
  void request(String purpose,Action action){
    request(purpose,"ChatGPT-Anfrage bestätigen","Die Bestätigung gilt für genau diese Anfrage und nutzt deinen ChatGPT-Plan. Sie erteilt keine Trainingsfreigabe.",action);
  }
  void requestImport(Action action){
    request("Die geprüften Übungen, Sätze und Gewichte als neue Vorlage übernehmen und im ausgewählten Kalender planen.","Übernahme bestätigen","Diese Bestätigung gilt für genau diese Planversion. Es wird kein Training gestartet.",action);
  }
  void request(String purpose,String title,String explanation,Action action){
    if(busy||!foreground||(dialog!=null&&dialog.isShowing()))return;
    try {
      if(!parent.pinRequired()) {
        try{action.run();}finally{parent.lock();}
        return;
      }
      if(!parent.configured()) {
        new AlertDialog.Builder(activity,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("Kontoinhaber-PIN einrichten")
            .setMessage("Bestätige die Aktion mit deiner PIN aus dem Elternmodus. Richte sie dort einmalig ein.")
            .setNegativeButton("Abbrechen",null).setPositiveButton("Elternmodus öffnen",(d,w)->activity.startActivity(new Intent(activity,FamilyActivity.class).putExtra("open_parent_mode",true))).show();return;
      }
      LinearLayout card=new LinearLayout(activity);card.setOrientation(1);card.setPadding(24,16,24,16);
      TextView text=new TextView(activity);text.setText(purpose+"\n"+explanation);text.setTextColor(0xff26332c);card.addView(text);
      EditText pin=new EditText(activity);pin.setSingleLine(true);pin.setHint("PIN aus dem Elternmodus");pin.setTextColor(0xff26332c);pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);pin.setImportantForAutofill(2);pin.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});card.addView(pin);
      TextView status=new TextView(activity);status.setTextColor(0xff803e2a);card.addView(status);
      dialog=new AlertDialog.Builder(activity,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(title).setView(card).setNegativeButton("Abbrechen",null).setPositiveButton("Bestätigen",null).create();
      final AlertDialog prompt=dialog;prompt.setOnDismissListener(d->parent.lock());prompt.show();prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
      prompt.getButton(-1).setOnClickListener(v->{
        if(busy)return;busy=true;int attempt=generation;String value=pin.getText().toString();pin.setText("");prompt.getButton(-1).setEnabled(false);status.setText("Wird geprüft …");
        new Thread(()->{
          String error=null;try{parent.login(value);}catch(Exception failed){error=failed instanceof SecurityException?failed.getMessage():"PIN-Prüfung nicht möglich.";}
          final String failure=error;
          activity.runOnUiThread(()->{
            busy=false;if(!foreground||attempt!=generation||!prompt.isShowing()){parent.lock();return;}
            if(failure!=null){status.setText(failure);prompt.getButton(-1).setEnabled(true);return;}
            try{action.run();prompt.dismiss();}catch(Exception failed){status.setText("Anfrage nicht gespeichert. Bitte erneut versuchen.");prompt.getButton(-1).setEnabled(true);}
            finally{parent.lock();}
          });
        },"owner-request-authorization").start();
      });
    }catch(Exception unavailable){parent.lock();new AlertDialog.Builder(activity).setTitle("Anfrage nicht gespeichert").setMessage("Bitte die Verbindung und die PIN-Einstellungen prüfen und erneut versuchen.").setPositiveButton("Schließen",null).show();}
  }
}
