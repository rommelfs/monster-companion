package de.monstercompanion.app;

import android.os.Bundle;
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
  boolean saving;
  int dp(int value){return units(value);}
  @Override public void onCreate(Bundle state){super.onCreate(state);store=new WorkoutRequestStore(this);render();}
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
      body.addView(label("Deine gespeicherten Ausschlüsse bleiben verbindlich. Weitere Wünsche gelten nur für diesen Entwurf."));
      status=label("Die Angaben werden lokal gespeichert. Die Verbindung zur ChatGPT-Planung steht noch aus.");body.addView(status);
      submit=button("Entwurf anfordern",()->save());body.addView(submit,new LinearLayout.LayoutParams(-1,dp(56)));
      profile.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){restore();}});
      restore();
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
  void save(){
    if(saving)return;saving=true;submit.setEnabled(false);
    try {
      JSONObject target=adults.getJSONObject(profile.getSelectedItemPosition()),options=options();
      store.enqueue(target,options);
      try{store.remember(target.getString("profile_id"),options);}catch(Exception defaultsUnavailable){/* The request is already durable. */}
      boolean exported=store.export();notes.setText("");
      status.setText(exported?"Trainingswunsch gespeichert. Er wartet auf die Planung; beim nächsten ausdrücklichen Abgleich kann der Rechner ihn übernehmen.":"Trainingswunsch lokal gespeichert. Die Übertragungskopie konnte noch nicht bereitgestellt werden.");
      submit.setText("Weiteren Entwurf anfordern");
    }catch(Exception error){status.setText(error instanceof IllegalArgumentException?error.getMessage():"Speichern nicht abgeschlossen. Bitte erneut versuchen.");}
    finally{saving=false;submit.setEnabled(true);}
  }
}
