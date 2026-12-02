package de.monstercompanion.app;

import android.os.Bundle;
import android.os.Handler;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.File;

/** One short local request form. No ChatGPT calls or plan approval. */
public class WorkoutRequestActivity extends CompanionDialogActivity {
  WorkoutRequestStore store;
  JSONObject view;
  JSONArray adults=new JSONArray();
  Spinner profile,kind,rest;
  CheckBox warm,cool,lowSetup;
  EditText notes;
  TextView durationText,status;
  Button submit;
  int duration=30;
  boolean saving,foreground;
  ParentStore parent;
  OwnerGate ownerGate;
  TextView connection;
  LinearLayout previews;
  String lastRequestId="",lastStatusContent="";
  boolean connected;
  final Handler updates=new Handler();
  final Runnable poll=()->{refreshPlanning();if(foreground)updates.postDelayed(this.poll,2000);};
  int dp(int value){return units(value);}
  @Override public void onCreate(Bundle state){super.onCreate(state);store=new WorkoutRequestStore(this);try{parent=new ParentStore(this);parent.importInputs();ownerGate=new OwnerGate(this,parent);}catch(Exception unavailable){}render();}
  @Override public void onResume(){super.onResume();foreground=true;if(ownerGate!=null)ownerGate.resume();updates.post(poll);}
  @Override public void onPause(){foreground=false;updates.removeCallbacks(poll);if(ownerGate!=null)ownerGate.pause();super.onPause();}
  TextView label(String value){TextView t=new TextView(this);t.setText(value);t.setTextColor(0xffe6eeea);t.setTextSize(16);t.setPadding(0,dp(12),0,dp(6));return t;}
  Button button(String value,Runnable action){Button b=new Button(this);b.setText(value);b.setAllCaps(false);b.setOnClickListener(v->action.run());return b;}
  CheckBox check(LinearLayout body,String value,boolean on){CheckBox box=new CheckBox(this);box.setText(value);box.setTextSize(17);box.setTextColor(Color.WHITE);box.setChecked(on);body.addView(box,new LinearLayout.LayoutParams(-1,dp(48)));return box;}
  Spinner spinner(LinearLayout body,String[] labels,boolean disableLast){
    Spinner s=new Spinner(this);
    s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels){
      @Override public boolean areAllItemsEnabled(){return !disableLast;}
      @Override public boolean isEnabled(int position){return !disableLast||position<labels.length-1;}
      @Override public View getView(int position,View convert,ViewGroup parent){TextView t=(TextView)super.getView(position,convert,parent);t.setTextColor(Color.WHITE);t.setTextSize(17);return t;}
      @Override public View getDropDownView(int position,View convert,ViewGroup parent){TextView t=(TextView)super.getDropDownView(position,convert,parent);t.setTextColor(isEnabled(position)?Color.BLACK:0xff888888);t.setBackgroundColor(Color.WHITE);return t;}
    });body.addView(s,new LinearLayout.LayoutParams(-1,dp(50)));return s;
  }
  void render(){
    LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(20),0,dp(20),dp(20));ScrollView scroll=new ScrollView(this);scroll.addView(body);dialogContent("Training zusammenstellen",scroll);
    try {
      if(view==null)view=new JSONObject(ParentStore.read(new File(getExternalFilesDir(null),"family-profiles.json")));
      adults=new JSONArray();JSONArray profiles=view.getJSONArray("profiles");
      for(int i=0;i<profiles.length();i++)if(profiles.getJSONObject(i).getString("role").equals("adult"))adults.put(profiles.getJSONObject(i));
      if(adults.length()==0)throw new IllegalStateException();
      body.addView(label("Für wen?"));String[] names=new String[adults.length()];for(int i=0;i<names.length;i++)names[i]=adults.getJSONObject(i).getString("display_name");
      profile=spinner(body,names,false);
      String initial=getIntent().getStringExtra("profile_id");if(initial==null)initial=getPreferences(0).getString("profile_id",view.optString("owner_profile_id",""));
      int selected=0;for(int i=0;i<adults.length();i++)if(adults.getJSONObject(i).getString("profile_id").equals(initial))selected=i;profile.setSelection(selected);
      body.addView(label("Dauer insgesamt · inklusive Aufwärmen und Cool-down"));
      LinearLayout length=new LinearLayout(this);length.setGravity(Gravity.CENTER_VERTICAL);
      Button minus=button("− 15",()->step(-1)),plus=button("+ 15",()->step(1));minus.setContentDescription("15 Minuten kürzer");plus.setContentDescription("15 Minuten länger");
      durationText=label("");durationText.setTextSize(23);durationText.setGravity(Gravity.CENTER);
      length.addView(minus,new LinearLayout.LayoutParams(dp(96),dp(52)));length.addView(durationText,new LinearLayout.LayoutParams(0,dp(60),1));length.addView(plus,new LinearLayout.LayoutParams(dp(96),dp(52)));body.addView(length);
      warm=check(body,"Aufwärmen",true);cool=check(body,"Cool-down",true);
      body.addView(label("Trainingsart"));kind=spinner(body,WorkoutOptions.LABELS,true);kind.setSelection(5);
      body.addView(label("Historienvorschläge werden verfügbar, sobald der Trainingsverlauf angebunden ist."));
      lowSetup=check(body,"Wenig Umbau zwischen Übungen",true);
      body.addView(label("Pause zwischen Sätzen"));String[] pauses=new String[WorkoutOptions.REST.length];for(int i=0;i<pauses.length;i++)pauses[i]=WorkoutOptions.REST[i]+" Sekunden";rest=spinner(body,pauses,false);rest.setSelection(2);
      body.addView(label("Weitere Wünsche für dieses Training · optional"));
      notes=new EditText(this);notes.setTextColor(Color.WHITE);notes.setHintTextColor(0xff9eafa5);notes.setHint("Zum Beispiel: heute ruhiger, gerne mit Langhantel …");notes.setTextSize(16);notes.setGravity(Gravity.TOP);notes.setMinLines(3);notes.setMaxLines(6);notes.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);notes.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2000)});body.addView(notes,new LinearLayout.LayoutParams(-1,-2));
      body.addView(label("Deine gespeicherten Ausschlüsse bleiben verbindlich. Weitere Wünsche gelten nur für diesen Entwurf. Bitte keine Angaben über Kinder eingeben."));
      connection=label("ChatGPT-Verbindung wird geprüft …");body.addView(connection);
      Button usage=button("ChatGPT-Nutzung verwalten",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/settings/usage")));}catch(Exception missingBrowser){status.setText("Nutzung am Rechner verwalten: chatgpt.com/settings/usage");}});body.addView(usage);
      status=label("Ohne Verbindung bleibt dein Wunsch lokal gespeichert.");body.addView(status);
      submit=button("Entwurf anfordern",()->save());body.addView(submit,new LinearLayout.LayoutParams(-1,dp(56)));
      profile.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){restore();}});
      previews=new LinearLayout(this);previews.setOrientation(1);body.addView(previews);
      restore();refreshPlanning();
    }catch(Exception unavailable){body.removeAllViews();body.addView(label("Familienprofile bitte einmal über den verbundenen Rechner übernehmen. Danach kannst du hier einen Trainingswunsch zusammenstellen."));}
  }
  void step(int direction){duration=WorkoutOptions.durationStep(duration,direction);durationText.setText(duration+" Min");}
  void restore(){
    try {
      String id=adults.getJSONObject(profile.getSelectedItemPosition()).getString("profile_id");JSONObject saved=store.defaults(id);
      duration=saved==null?30:saved.getInt("duration_minutes");warm.setChecked(saved==null||saved.getBoolean("warm_up"));cool.setChecked(saved==null||saved.getBoolean("cool_down"));lowSetup.setChecked(saved==null||saved.getBoolean("low_setup"));
      kind.setSelection(5);rest.setSelection(2);
      if(saved!=null){for(int i=0;i<WorkoutOptions.KINDS.length;i++)if(WorkoutOptions.KINDS[i].equals(saved.getString("kind")))kind.setSelection(i);for(int i=0;i<WorkoutOptions.REST.length;i++)if(WorkoutOptions.REST[i]==saved.getInt("rest_seconds"))rest.setSelection(i);}
      notes.setText("");durationText.setText(duration+" Min");getPreferences(0).edit().putString("profile_id",id).apply();
    }catch(Exception unavailable){duration=30;durationText.setText("30 Min");}
  }
  JSONObject options()throws Exception {
    int type=kind.getSelectedItemPosition();if(type<0||type>=WorkoutOptions.KINDS.length)throw new IllegalArgumentException("Bitte eine verfügbare Trainingsart wählen.");
    return new JSONObject().put("duration_minutes",duration).put("warm_up",warm.isChecked()).put("cool_down",cool.isChecked()).put("kind",WorkoutOptions.KINDS[type])
        .put("low_setup",lowSetup.isChecked()).put("rest_seconds",WorkoutOptions.REST[rest.getSelectedItemPosition()]).put("notes",notes.getText().toString());
  }
  void refreshPlanning(){
    if(connection==null||previews==null)return;
    try {
      JSONObject state=new JSONObject(ParentStore.read(new File(getExternalFilesDir(null),"planning-status.json")));
      boolean fresh=Math.abs(System.currentTimeMillis()/1000-state.getLong("updated_at_epoch"))<45;
      connected=fresh&&state.getJSONObject("chatgpt").optBoolean("using_chatgpt_plan",false);
      connection.setText(connected?"ChatGPT verbunden · Nutzung deines ChatGPT-Plans · jede Anfrage mit PIN bestätigen":"ChatGPT am verbundenen Rechner anmelden bzw. die Verbindung starten.");
      submit.setText(connected?"Mit ChatGPT Entwurf erstellen":"Trainingswunsch lokal speichern");
      String selected=adults.getJSONObject(profile.getSelectedItemPosition()).getString("profile_id");
      String signature=selected+String.valueOf(state.optJSONArray("requests"));if(signature.equals(lastStatusContent))return;lastStatusContent=signature;previews.removeAllViews();
      JSONArray requests=state.optJSONArray("requests");if(requests==null)return;
      int shown=0;
      for(int i=0;i<requests.length()&&shown<5;i++){
        JSONObject request=requests.getJSONObject(i);if(!selected.equals(request.optString("profile_id")))continue;shown++;
        String stage=request.optString("status");
        if(stage.equals("draft_ready")&&request.has("preview")){
          JSONObject preview=request.getJSONObject("preview");Button open=button(preview.getJSONObject("content").getString("name")+" · Entwurf ansehen",()->preview(preview));previews.addView(open);
        }else previews.addView(label(stage.equals("generating")?"ChatGPT erstellt deinen Entwurf …":stage.equals("awaiting_owner_authorization")?"Ein älterer Wunsch wartet auf deine ausdrückliche Autorisierung.":stage.equals("error")||stage.equals("blocked")?"Planung nicht abgeschlossen: "+request.optString("message","Bitte aktuelle Profilhinweise oder die Anmeldung prüfen."):"Anfrage wartet auf Planung."));
      }
    }catch(Exception unavailable){connected=false;connection.setText("ChatGPT am verbundenen Rechner anmelden bzw. die Verbindung starten.");submit.setText("Trainingswunsch lokal speichern");}
  }
  void preview(JSONObject preview){
    try {
      JSONObject content=preview.getJSONObject("content");StringBuilder text=new StringBuilder("Entwurf · "+content.getInt("duration_minutes")+" Minuten\nGewichte werden nicht vorgegeben.\n\n");
      JSONArray rows=content.getJSONArray("exercises");
      for(int i=0;i<rows.length();i++){
        JSONObject row=rows.getJSONObject(i);String phase=row.optString("phase","main");
        text.append(phase.equals("warm_up")?"Aufwärmen":phase.equals("cool_down")?"Cool-down":"Hauptteil").append(" · ").append(row.getString("title")).append("\n");
        if(row.has("sets"))text.append(row.getInt("sets")).append(" Sätze · ");
        if(row.has("repetitions"))text.append(row.getInt("repetitions")).append(" Wiederholungen");
        if(row.has("duration_seconds"))text.append(row.getInt("duration_seconds")).append(" Sekunden");
        text.append(" · Pause ").append(row.optInt("rest_seconds",0)).append(" s\n\n");
      }
      text.append(preview.getJSONArray("conflicts").length()==0?"Aktuelle Katalogausschlüsse sind geprüft. Bitte vor Verwendung selbst prüfen. Es wird kein Training gestartet.":"Die aktuellen Profilhinweise verhindern die Verwendung dieses Entwurfs.");
      new AlertDialog.Builder(this,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(content.getString("name")).setMessage(text.toString()).setNeutralButton("Importvorschau",(d,w)->{try{JSONObject model=preview.optJSONObject("import_preview");if(model==null)model=ImportPreview.fromPlan(preview,adults.getJSONObject(profile.getSelectedItemPosition()).getString("display_name"),false,false,view.optLong("expires_at_epoch",0));ImportPreview.show(this,model);}catch(Exception unavailable){status.setText("Importvorschau nach dem nächsten Abgleich erneut öffnen.");}}).setPositiveButton("Schließen",null).show();
    }catch(Exception unavailable){status.setText("Entwurf bitte nach dem nächsten Abgleich erneut öffnen.");}
  }
  void save(){
    if(saving)return;
    try {
      JSONObject target=adults.getJSONObject(profile.getSelectedItemPosition()),options=options();
      if(connected){
        if(ownerGate==null){status.setText("Kontoinhaber-PIN bitte zuerst im Elternmodus einrichten.");return;}
        ownerGate.request("Trainingsentwurf für "+target.getString("display_name")+" erstellen",()->persist(target,options,true));
      }else persist(target,options,false);
    }catch(Exception error){status.setText(error instanceof IllegalArgumentException?error.getMessage():"Speichern nicht abgeschlossen. Bitte erneut versuchen.");}
  }
  void persist(JSONObject target,JSONObject options,boolean authorize)throws Exception {
    saving=true;submit.setEnabled(false);
    try {
      JSONObject request=store.enqueue(target,options,authorize?parent:null);lastRequestId=request.getString("request_id");
      try{store.remember(target.getString("profile_id"),options);}catch(Exception defaultsUnavailable){}
      boolean exported=store.export();notes.setText("");
      status.setText(exported?(authorize?"Anfrage bestätigt. Dein Entwurf erscheint hier, sobald ChatGPT ihn erstellt und Companion die Ausschlüsse erneut geprüft hat.":"Trainingswunsch lokal gespeichert. Er löst keinen Modellaufruf aus."):"Lokal gespeichert; Übertragungskopie noch nicht bereit.");
    }finally{saving=false;submit.setEnabled(true);}
  }
}
