package de.monstercompanion.app;

import android.os.Bundle;
import android.os.Handler;
import android.content.Intent;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.File;

/** Native Flow request form. PIN authorization and durable requests use the existing paths. */
public class WorkoutRequestActivity extends CompanionDialogActivity {
  WorkoutRequestStore store;
  JSONObject view;
  JSONArray adults=new JSONArray();
  Spinner profile,rest;
  Switch warm,cool,lowSetup;
  EditText notes;
  TextView durationText,status,connection;
  Button submit;
  Button[] kindButtons=new Button[6],presets=new Button[4];
  int duration=30,kindIndex=5;
  boolean saving,foreground,connected;
  ParentStore parent;
  OwnerGate ownerGate;
  LinearLayout previews;
  String lastRequestId="",lastStatusContent="";
  final Handler updates=new Handler();
  final Runnable poll=()->{refreshPlanning();if(foreground)updates.postDelayed(this.poll,2000);};
  int dp(int value){return units(value);}
  @Override public void onCreate(Bundle state){super.onCreate(state);store=new WorkoutRequestStore(this);try{parent=new ParentStore(this);parent.importInputs();ownerGate=new OwnerGate(this,parent);}catch(Exception unavailable){}render();}
  @Override public void onResume(){super.onResume();foreground=true;if(ownerGate!=null)ownerGate.resume();updates.post(poll);}
  @Override public void onPause(){foreground=false;updates.removeCallbacks(poll);if(ownerGate!=null)ownerGate.pause();super.onPause();}
  TextView label(String value){TextView t=NativeFlow.text(this,value,14,NativeFlow.MUTED);t.setPadding(0,dp(8),0,dp(6));return t;}
  Button button(String value,Runnable action){return NativeFlow.button(this,value,false,action);}
  void section(LinearLayout body,String value){NativeFlow.gap(body,22);body.addView(NativeFlow.heading(this,value,16));NativeFlow.gap(body,10);}
  Spinner spinner(String[] labels){
    Spinner s=new Spinner(this);s.setBackground(NativeFlow.background(this,NativeFlow.FIELD,12));s.setPadding(dp(8),0,dp(8),0);
    s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels){
      @Override public View getView(int position,View convert,ViewGroup parent){TextView t=(TextView)super.getView(position,convert,parent);t.setTextColor(NativeFlow.TEXT);t.setTextSize(15);return t;}
      @Override public View getDropDownView(int position,View convert,ViewGroup parent){TextView t=(TextView)super.getDropDownView(position,convert,parent);t.setTextColor(NativeFlow.TEXT);t.setBackgroundColor(NativeFlow.FIELD);t.setTextSize(16);t.setPadding(dp(14),dp(14),dp(14),dp(14));return t;}
    });return s;
  }
  void render(){
    LinearLayout body=NativeFlow.column(this);body.setPadding(dp(24),dp(4),dp(24),dp(24));ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(body);
    try {
      if(view==null)view=new JSONObject(ParentStore.read(new File(getExternalFilesDir(null),"family-profiles.json")));
      adults=new JSONArray();JSONArray profiles=view.getJSONArray("profiles");
      for(int i=0;i<profiles.length();i++)if(profiles.getJSONObject(i).getString("role").equals("adult"))adults.put(profiles.getJSONObject(i));
      if(adults.length()==0)throw new IllegalStateException();
      String[] names=new String[adults.length()];for(int i=0;i<names.length;i++)names[i]=adults.getJSONObject(i).getString("display_name");
      profile=spinner(names);profile.setContentDescription("Companion-Profil wählen");
      NativeFlow.window(this,profile,scroll);
      String initial=getIntent().getStringExtra("profile_id");if(initial==null)initial=getPreferences(0).getString("profile_id",view.optString("owner_profile_id",""));
      int selected=0;for(int i=0;i<adults.length();i++)if(adults.getJSONObject(i).getString("profile_id").equals(initial))selected=i;profile.setSelection(selected);
      TextView eyebrow=NativeFlow.text(this,"MONSTER COMPANION",11,NativeFlow.MUTED);eyebrow.setLetterSpacing(.15f);body.addView(eyebrow);NativeFlow.gap(body,8);
      body.addView(NativeFlow.heading(this,"Dein nächstes Training.",30));body.addView(label("Du gibst die Richtung vor."));
      section(body,"Wie viel Zeit hast du?");body.addView(label("Inklusive Aufwärmen und Cool-down"));
      LinearLayout length=new LinearLayout(this);length.setGravity(Gravity.CENTER_VERTICAL);
      Button minus=button("−",()->step(-1)),plus=button("+",()->step(1));minus.setContentDescription("15 Minuten kürzer");plus.setContentDescription("15 Minuten länger");
      durationText=NativeFlow.text(this,"",44,NativeFlow.TEXT);durationText.setGravity(Gravity.CENTER);durationText.setFontFeatureSettings("tnum");
      length.addView(minus,new LinearLayout.LayoutParams(dp(48),dp(48)));length.addView(durationText,new LinearLayout.LayoutParams(0,dp(78),1));length.addView(plus,new LinearLayout.LayoutParams(dp(48),dp(48)));body.addView(length);
      LinearLayout choices=new LinearLayout(this);
      for(int i=0;i<4;i++){final int minutes=(i+1)*15;Button b=button(minutes+" min",()->{duration=minutes;updateChoices();});presets[i]=b;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);if(i>0)lp.setMargins(dp(6),0,0,0);choices.addView(b,lp);}body.addView(choices);NativeFlow.gap(body,10);
      warm=NativeFlow.toggle(this,"Aufwärmen");cool=NativeFlow.toggle(this,"Cool-down");
      boolean narrow=getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density<440;
      LinearLayout toggles=new LinearLayout(this);toggles.setOrientation(narrow?1:0);
      if(narrow){toggles.addView(warm,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(toggles,8);toggles.addView(cool,new LinearLayout.LayoutParams(-1,-2));}
      else{toggles.addView(warm,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(8),0,0,0);toggles.addView(cool,lp);}body.addView(toggles);
      section(body,"Was steht heute an?");
      String[] labels={"Push\nDrücken","Pull\nZiehen","Legs\nBeine","Oberkörper","Core","Ganzkörper"};
      for(int row=0;row<2;row++){LinearLayout line=new LinearLayout(this);for(int col=0;col<3;col++){final int index=row*3+col;Button b=button(labels[index],()->{kindIndex=index;updateChoices();});b.setTextSize(14);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);kindButtons[index]=b;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(66),1);if(col>0)lp.setMargins(dp(6),0,0,0);line.addView(b,lp);}body.addView(line);NativeFlow.gap(body,6);}
      body.addView(label("Aus Trainingsverlauf · später verfügbar"));NativeFlow.gap(body,16);
      lowSetup=NativeFlow.toggle(this,"Wenig Umbau zwischen Übungen");body.addView(lowSetup,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(body,10);
      LinearLayout pauses=new LinearLayout(this);pauses.setGravity(Gravity.CENTER_VERTICAL);pauses.addView(NativeFlow.text(this,"Pause zwischen Sätzen",15,NativeFlow.TEXT),new LinearLayout.LayoutParams(0,-2,1));
      String[] pauseNames=new String[WorkoutOptions.REST.length];for(int i=0;i<pauseNames.length;i++)pauseNames[i]=WorkoutOptions.REST[i]+" s";rest=spinner(pauseNames);rest.setContentDescription("Pause zwischen Sätzen");rest.setSelection(2);pauses.addView(rest,new LinearLayout.LayoutParams(dp(100),dp(48)));body.addView(pauses);NativeFlow.gap(body,12);NativeFlow.rule(body);
      LinearLayout extras=NativeFlow.column(this);extras.setVisibility(View.GONE);
      Button expand=button("Weitere Wünsche  +",()->{});expand.setOnClickListener(v->{boolean show=extras.getVisibility()!=View.VISIBLE;extras.setVisibility(show?View.VISIBLE:View.GONE);expand.setText(show?"Weitere Wünsche  −":"Weitere Wünsche  +");expand.setSelected(show);expand.setContentDescription(show?"Weitere Trainingswünsche zuklappen":"Weitere Trainingswünsche aufklappen");});expand.setContentDescription("Weitere Trainingswünsche aufklappen");body.addView(expand,new LinearLayout.LayoutParams(-1,-2));
      notes=new EditText(this);notes.setTextColor(NativeFlow.TEXT);notes.setHintTextColor(NativeFlow.MUTED);notes.setHint("Heute etwas ruhiger, gerne mit Langhantel …");notes.setTextSize(16);notes.setGravity(Gravity.TOP);notes.setMinLines(2);notes.setMaxLines(6);notes.setBackground(NativeFlow.background(this,NativeFlow.FIELD,12));notes.setPadding(dp(12),dp(12),dp(12),dp(12));notes.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);notes.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2000)});extras.addView(notes,new LinearLayout.LayoutParams(-1,-2));extras.addView(label("Bitte keine Angaben über Kinder eingeben. Wünsche gelten nur für diesen Entwurf."));body.addView(extras);
      body.addView(label("Deine Profil-Ausschlüsse werden berücksichtigt."));NativeFlow.gap(body,10);NativeFlow.rule(body);NativeFlow.gap(body,14);
      status=label("");
      submit=NativeFlow.button(this,"Entwurf erstellen  →",true,()->save());body.addView(submit,new LinearLayout.LayoutParams(-1,dp(56)));
      connection=label("ChatGPT-Verbindung wird geprüft …");body.addView(connection);body.addView(status);
      Button usage=button("ChatGPT-Nutzung verwalten",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/settings/usage")));}catch(Exception missingBrowser){status.setText("Nutzung am Rechner verwalten: chatgpt.com/settings/usage");}});body.addView(usage,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(body,14);
      previews=NativeFlow.column(this);body.addView(previews);
      profile.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){restore();refreshPlanning();}});
      restore();refreshPlanning();
    }catch(Exception unavailable){body.removeAllViews();NativeFlow.window(this,NativeFlow.heading(this,"Monster Companion",16),scroll);body.addView(label("Familienprofile bitte einmal über den verbundenen Rechner übernehmen. Danach kannst du hier einen Trainingswunsch zusammenstellen."));}
  }
  void updateChoices(){
    if(durationText!=null){String value=String.valueOf(duration);android.text.SpannableString display=new android.text.SpannableString(value+" min");display.setSpan(new android.text.style.RelativeSizeSpan(.36f),value.length(),display.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);durationText.setText(display);durationText.setContentDescription(duration+" Minuten Trainingsdauer");}
    for(int i=0;i<presets.length;i++)if(presets[i]!=null)NativeFlow.choice(presets[i],duration==(i+1)*15,true);
    for(int i=0;i<kindButtons.length;i++)if(kindButtons[i]!=null){NativeFlow.choice(kindButtons[i],i==kindIndex,false);kindButtons[i].setContentDescription(WorkoutOptions.LABELS[i]+(i==kindIndex?" · ausgewählt":""));}
  }
  void step(int direction){duration=WorkoutOptions.durationStep(duration,direction);updateChoices();}
  void restore(){
    try {
      String id=adults.getJSONObject(profile.getSelectedItemPosition()).getString("profile_id");JSONObject saved=store.defaults(id);
      duration=saved==null?30:saved.getInt("duration_minutes");warm.setChecked(saved==null||saved.getBoolean("warm_up"));cool.setChecked(saved==null||saved.getBoolean("cool_down"));lowSetup.setChecked(saved==null||saved.getBoolean("low_setup"));kindIndex=5;rest.setSelection(2);
      if(saved!=null){for(int i=0;i<WorkoutOptions.KINDS.length;i++)if(WorkoutOptions.KINDS[i].equals(saved.getString("kind")))kindIndex=i;for(int i=0;i<WorkoutOptions.REST.length;i++)if(WorkoutOptions.REST[i]==saved.getInt("rest_seconds"))rest.setSelection(i);}
      notes.setText("");updateChoices();getPreferences(0).edit().putString("profile_id",id).apply();
    }catch(Exception unavailable){duration=30;updateChoices();}
  }
  JSONObject options()throws Exception {
    if(kindIndex<0||kindIndex>=WorkoutOptions.KINDS.length)throw new IllegalArgumentException("Bitte eine verfügbare Trainingsart wählen.");
    return new JSONObject().put("duration_minutes",duration).put("warm_up",warm.isChecked()).put("cool_down",cool.isChecked()).put("kind",WorkoutOptions.KINDS[kindIndex])
        .put("low_setup",lowSetup.isChecked()).put("rest_seconds",WorkoutOptions.REST[rest.getSelectedItemPosition()]).put("notes",notes.getText().toString());
  }
  void refreshPlanning(){
    if(connection==null||previews==null)return;
    try {
      JSONObject state=new JSONObject(ParentStore.read(new File(getExternalFilesDir(null),"planning-status.json")));
      boolean fresh=Math.abs(System.currentTimeMillis()/1000-state.getLong("updated_at_epoch"))<45;
      connected=fresh&&state.getJSONObject("chatgpt").optBoolean("using_chatgpt_plan",false);
      connection.setText(connected?"ChatGPT-Plan verbunden · Bestätigung mit deiner PIN":"ChatGPT am verbundenen Rechner anmelden bzw. die Verbindung starten.");
      submit.setText(connected?"Entwurf erstellen  →":"Wunsch lokal speichern");
      String selected=adults.getJSONObject(profile.getSelectedItemPosition()).getString("profile_id");
      String signature=selected+String.valueOf(state.optJSONArray("requests"));if(signature.equals(lastStatusContent))return;lastStatusContent=signature;previews.removeAllViews();
      JSONArray requests=state.optJSONArray("requests");if(requests==null)return;
      int shown=0;
      for(int i=0;i<requests.length()&&shown<5;i++){
        JSONObject request=requests.getJSONObject(i);if(!selected.equals(request.optString("profile_id")))continue;shown++;
        String stage=request.optString("status");
        if(stage.equals("draft_ready")&&request.has("preview")){
          JSONObject preview=request.getJSONObject("preview");Button open=button(preview.getJSONObject("content").getString("name")+" · Entwurf ansehen",()->preview(preview));previews.addView(open,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(previews,8);
        }else previews.addView(label(stage.equals("generating")?"ChatGPT erstellt deinen Entwurf …":stage.equals("awaiting_owner_authorization")?"Ein älterer Wunsch wartet auf deine ausdrückliche Autorisierung.":stage.equals("error")||stage.equals("blocked")?"Planung nicht abgeschlossen: "+request.optString("message","Bitte aktuelle Profilhinweise oder die Anmeldung prüfen."):"Anfrage wartet auf Planung."));
      }
    }catch(Exception unavailable){connected=false;connection.setText("ChatGPT am verbundenen Rechner anmelden bzw. die Verbindung starten.");submit.setText("Wunsch lokal speichern");}
  }
  void preview(JSONObject preview){
    try {
      JSONObject model=preview.optJSONObject("import_preview");
      if(model==null)model=ImportPreview.fromPlan(preview,adults.getJSONObject(profile.getSelectedItemPosition()).getString("display_name"),false,false,view.optLong("expires_at_epoch",0));
      ImportPreview.show(this,model);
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
