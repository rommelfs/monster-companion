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
  ActiveProfileStore activeStore;String boundProfile="";boolean bindingFresh;
  Spinner profile,rest;
  Switch warm,cool,lowSetup;
  EditText notes;Button muscleSelect;final java.util.LinkedHashSet<Integer> selectedMuscles=new java.util.LinkedHashSet<>();
  TextView durationText,status,connection,historyText,muscleCaption,muscleExplanation;
  boolean muscleHintsExpanded,muscleReadFailed,historyHintsExpanded;
  TextView historyTitle,historyExplanation;
  LinearLayout historyPanel;
  Button rotationUse;
  MuscleLoadView muscleView;
  JSONObject lastMuscles;
  int rotationIndex=-1;
  Button submit,newDraft;JSONObject readyPreview;String readyRequestId="",formBaseline="";boolean editingNew;
  ProgressBar progress;
  JSONObject pendingRequest;
  boolean progressUnreadable;
  String progressProfile="";
  Button[] kindButtons=new Button[6],presets=new Button[4];
  int duration=30,kindIndex=5;
  boolean saving,foreground,connected;
  private boolean localPlanningMode;
  ParentStore parent;
  OwnerGate ownerGate;
  LinearLayout previews;
  String lastRequestId="",lastStatusContent="";
  final Handler updates=new Handler();
  final Runnable poll=()->{DevicePlanning.maintain(this);refreshBinding();refreshPlanning();if(foreground)updates.postDelayed(this.poll,2000);};
  int dp(int value){return units(value);}
  @Override public void onCreate(Bundle state){super.onCreate(state);localPlanningMode=DevicePlanning.enabled(this);store=new WorkoutRequestStore(this);activeStore=new ActiveProfileStore(this);try{parent=new ParentStore(this);parent.importInputs();ownerGate=new OwnerGate(this,parent);}catch(Exception unavailable){}render();}
  @Override public void onResume(){
    super.onResume();foreground=true;if(ownerGate!=null)ownerGate.resume();
    boolean devicePlanningEnabled=DevicePlanning.enabled(this);
    if(localPlanningMode!=devicePlanningEnabled){
      localPlanningMode=devicePlanningEnabled;store=new WorkoutRequestStore(this);view=null;render();
    }
    updates.post(poll);
  }
  @Override public void onPause(){foreground=false;updates.removeCallbacks(poll);if(ownerGate!=null)ownerGate.pause();super.onPause();}
  TextView label(String value){TextView t=NativeFlow.text(this,value,14,NativeFlow.MUTED);t.setPadding(0,dp(4),0,dp(4));return t;}
  Button button(String value,Runnable action){return NativeFlow.button(this,value,false,action);}
  void section(LinearLayout body,String value){NativeFlow.gap(body,12);body.addView(NativeFlow.heading(this,value,15));NativeFlow.gap(body,6);}
  Spinner spinner(String[] labels){
    Spinner s=new Spinner(this);s.setBackground(NativeFlow.background(this,NativeFlow.FIELD,12));s.setPadding(dp(8),0,dp(8),0);
    s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels){
      @Override public View getView(int position,View convert,ViewGroup parent){TextView t=(TextView)super.getView(position,convert,parent);t.setTextColor(NativeFlow.TEXT);t.setTextSize(15);return t;}
      @Override public View getDropDownView(int position,View convert,ViewGroup parent){TextView t=(TextView)super.getDropDownView(position,convert,parent);t.setTextColor(NativeFlow.TEXT);t.setBackgroundColor(NativeFlow.FIELD);t.setTextSize(16);t.setPadding(dp(14),dp(14),dp(14),dp(14));return t;}
    });return s;
  }
  void render(){
    connection=null;previews=null;submit=null;lastStatusContent="";readyPreview=null;readyRequestId="";formBaseline="";editingNew=false;
    LinearLayout body=NativeFlow.column(this);body.setPadding(dp(20),dp(2),dp(20),dp(16));ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(body);
    try {
      if(view==null)view=new JSONObject(ParentStore.read(DevicePlanning.file(this,"family-profiles.json")));
      JSONObject active=activeStore.current();bindingFresh=active!=null;if(active==null)throw new IllegalStateException("active profile unavailable");
      boundProfile=active.getString("profile_id");
      adults=new JSONArray();JSONArray profiles=view.getJSONArray("profiles");
      for(int i=0;i<profiles.length();i++)if(profiles.getJSONObject(i).getString("profile_id").equals(boundProfile)&&profiles.getJSONObject(i).getString("role").equals("adult"))adults.put(profiles.getJSONObject(i));
      if(adults.length()==0)throw new IllegalStateException("Dieses Speediance-Profil ist nicht für die Erwachsenen-ChatGPT-Planung freigegeben.");
      String[] names=new String[adults.length()];for(int i=0;i<names.length;i++)names[i]=adults.getJSONObject(i).getString("display_name");
      profile=spinner(names);profile.setEnabled(false);profile.setContentDescription("Aktives Speediance-Profil");
      LinearLayout footer=NativeFlow.column(this);footer.setPadding(dp(20),dp(10),dp(20),dp(10));NativeFlow.rule(footer);NativeFlow.gap(footer,8);
      LinearLayout profileHeader=new LinearLayout(this);profileHeader.setGravity(Gravity.CENTER_VERTICAL);profileHeader.addView(NativeFlow.heading(this,names[0]+" · Speediance",17),new LinearLayout.LayoutParams(0,-2,1));newDraft=button("Neu planen",()->{editingNew=true;refreshProgress(store.planningRequests());});newDraft.setTextSize(12);newDraft.setBackgroundColor(android.graphics.Color.TRANSPARENT);newDraft.setVisibility(View.GONE);profileHeader.addView(newDraft,new LinearLayout.LayoutParams(-2,dp(48)));
      NativeFlow.window(this,profileHeader,scroll,footer);
      profile.setSelection(0);
      body.addView(NativeFlow.heading(this,"Training planen",24));
      historyText=label("");historyText.setTextSize(13);muscleCaption=label("");muscleCaption.setTextSize(12);
      muscleCaption.setMinimumHeight(dp(44));muscleCaption.setGravity(Gravity.CENTER_VERTICAL);muscleCaption.setClickable(true);muscleCaption.setFocusable(true);
      muscleCaption.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x18ffffff),null,null));
      muscleCaption.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View v,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(v,info);info.setClassName("android.widget.Button");}});
      muscleCaption.setOnClickListener(v->{muscleHintsExpanded=!muscleHintsExpanded;renderMuscleHints();});
      muscleExplanation=label("");muscleExplanation.setTextSize(13);muscleExplanation.setPadding(dp(12),dp(10),dp(12),dp(10));muscleExplanation.setBackground(NativeFlow.background(this,NativeFlow.FIELD,12));muscleExplanation.setVisibility(View.GONE);
      NativeFlow.gap(body,10);boolean narrowContext=getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density<440;
      LinearLayout contextRow=new LinearLayout(this);contextRow.setOrientation(narrowContext?1:0);
      LinearLayout recent=NativeFlow.column(this);historyPanel=recent;historyTitle=NativeFlow.heading(this,"Zuletzt trainiert  ⌄",14);recent.addView(historyTitle);recent.addView(historyText);
      historyExplanation=label("");historyExplanation.setTextSize(12);historyExplanation.setVisibility(View.GONE);recent.addView(historyExplanation);
      recent.setMinimumHeight(dp(44));recent.setClickable(true);recent.setFocusable(true);recent.setOnClickListener(v->{historyHintsExpanded=!historyHintsExpanded;renderHistoryHints();});
      recent.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View v,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(v,info);info.setClassName("android.widget.Button");}});
      rotationUse=button("Verlaufsvorschlag übernehmen",()->{if(rotationIndex>=0){kindIndex=rotationIndex;updateChoices();}});rotationUse.setTextSize(13);rotationUse.setVisibility(View.GONE);recent.addView(rotationUse,new LinearLayout.LayoutParams(-1,-2));
      LinearLayout chart=NativeFlow.column(this);chart.addView(NativeFlow.heading(this,"Muskelbelastung",14));muscleView=new MuscleLoadView(this);muscleView.setOnClickListener(v->showMuscles());muscleView.setFocusable(true);chart.addView(muscleView,new LinearLayout.LayoutParams(-1,dp(140)));
      if(narrowContext){contextRow.addView(recent,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(contextRow,8);contextRow.addView(chart,new LinearLayout.LayoutParams(-1,-2));}
      else{contextRow.addView(recent,new LinearLayout.LayoutParams(0,-2,1.2f));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(10),0,0,0);contextRow.addView(chart,lp);}body.addView(contextRow);body.addView(muscleCaption);body.addView(muscleExplanation);
      section(body,"Dauer · inklusive Aufwärmen und Cool-down");
      LinearLayout length=new LinearLayout(this);length.setGravity(Gravity.CENTER_VERTICAL);
      Button minus=button("−",()->step(-1)),plus=button("+",()->step(1));minus.setContentDescription("15 Minuten kürzer");plus.setContentDescription("15 Minuten länger");
      durationText=NativeFlow.text(this,"",34,NativeFlow.TEXT);durationText.setGravity(Gravity.CENTER);durationText.setFontFeatureSettings("tnum");
      length.addView(minus,new LinearLayout.LayoutParams(dp(48),dp(48)));length.addView(durationText,new LinearLayout.LayoutParams(0,dp(56),1));length.addView(plus,new LinearLayout.LayoutParams(dp(48),dp(48)));body.addView(length);
      LinearLayout choices=new LinearLayout(this);
      for(int i=0;i<4;i++){final int minutes=(i+1)*15;Button b=button(minutes+" min",()->{duration=minutes;updateChoices();});presets[i]=b;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);if(i>0)lp.setMargins(dp(6),0,0,0);choices.addView(b,lp);}body.addView(choices);NativeFlow.gap(body,10);
      warm=NativeFlow.toggle(this,"Aufwärmen");cool=NativeFlow.toggle(this,"Cool-down");
      boolean narrow=getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density<440;
      LinearLayout toggles=new LinearLayout(this);toggles.setOrientation(narrow?1:0);
      if(narrow){toggles.addView(warm,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(toggles,8);toggles.addView(cool,new LinearLayout.LayoutParams(-1,-2));}
      else{toggles.addView(warm,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(8),0,0,0);toggles.addView(cool,lp);}body.addView(toggles);
      section(body,"Was steht heute an?");
      String[] labels={"Push","Pull","Legs","Oberkörper","Core","Ganzkörper"};
      for(int row=0;row<2;row++){LinearLayout line=new LinearLayout(this);for(int col=0;col<3;col++){final int index=row*3+col;Button b=button(labels[index],()->{kindIndex=index;updateChoices();});b.setTextSize(14);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);kindButtons[index]=b;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);if(col>0)lp.setMargins(dp(6),0,0,0);line.addView(b,lp);}body.addView(line);NativeFlow.gap(body,6);}
      NativeFlow.gap(body,8);
      notes=new EditText(this);notes.setTextColor(NativeFlow.TEXT);notes.setHintTextColor(NativeFlow.MUTED);notes.setHint("Heute etwas ruhiger, gerne mit Langhantel …");notes.setTextSize(16);notes.setGravity(Gravity.TOP);notes.setMinLines(2);notes.setMaxLines(6);notes.setBackground(NativeFlow.background(this,NativeFlow.FIELD,12));notes.setPadding(dp(12),dp(12),dp(12),dp(12));notes.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);notes.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2000)});notes.setHint("Optional: Was möchtest du heute trainieren? …");notes.setContentDescription("Optionaler Trainingsfokus als Freitext");body.addView(notes,new LinearLayout.LayoutParams(-1,-2));
      muscleSelect=button("Muskelgruppen wählen · optional",()->chooseMuscles());body.addView(muscleSelect,new LinearLayout.LayoutParams(-1,dp(48)));
      body.addView(label("Profilausschlüsse gelten auch für Freitext und Muskelwahl."));
      NativeFlow.gap(body,8);
      lowSetup=NativeFlow.toggle(this,"Wenig Umbau");
      LinearLayout preferenceRow=new LinearLayout(this);preferenceRow.setGravity(Gravity.CENTER_VERTICAL);preferenceRow.setOrientation(narrow?1:0);
      LinearLayout pauses=new LinearLayout(this);pauses.setGravity(Gravity.CENTER_VERTICAL);pauses.addView(NativeFlow.text(this,"Pause",14,NativeFlow.TEXT),new LinearLayout.LayoutParams(0,-2,1));
      String[] pauseNames=new String[WorkoutOptions.REST.length];for(int i=0;i<pauseNames.length;i++)pauseNames[i]=WorkoutOptions.REST[i]+" s";rest=spinner(pauseNames);rest.setContentDescription("Pause zwischen Sätzen");rest.setSelection(2);pauses.addView(rest,new LinearLayout.LayoutParams(dp(90),dp(48)));
      if(narrow){preferenceRow.addView(lowSetup,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(preferenceRow,6);preferenceRow.addView(pauses,new LinearLayout.LayoutParams(-1,-2));}
      else{preferenceRow.addView(lowSetup,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(10),0,0,0);preferenceRow.addView(pauses,lp);}body.addView(preferenceRow);NativeFlow.gap(body,8);
      JSONObject trainingContext=adults.getJSONObject(0).optJSONObject("training_context");body.addView(label(trainingContext!=null&&trainingContext.optBoolean("avoid_core")?"Profilvorgabe: Ohne Bauch-/Core-Übungen":"Deine Profil-Ausschlüsse werden berücksichtigt."));
      previews=NativeFlow.column(this);body.addView(previews);NativeFlow.gap(body,8);
      status=label("");status.setMaxLines(2);status.setEllipsize(android.text.TextUtils.TruncateAt.END);status.setVisibility(View.GONE);status.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int a,int c,int f){}public void onTextChanged(CharSequence t,int start,int before,int count){status.setVisibility(t.length()==0?View.GONE:View.VISIBLE);status.setContentDescription(t);}public void afterTextChanged(android.text.Editable t){}});footer.addView(status);
      status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
      progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xff68c6aa));progress.setVisibility(View.GONE);footer.addView(progress,new LinearLayout.LayoutParams(-1,dp(6)));
      submit=NativeFlow.button(this,"Entwurf erstellen  →",true,()->{refreshProgress(store.planningRequests());if(readyPreview!=null&&!editingNew&&pendingRequest==null)preview(readyPreview);else save();});footer.addView(submit,new LinearLayout.LayoutParams(-1,dp(52)));
      LinearLayout footnote=new LinearLayout(this);footnote.setGravity(Gravity.CENTER_VERTICAL);
      connection=NativeFlow.text(this,"Verbindung prüfen …",12,NativeFlow.MUTED);footnote.addView(connection,new LinearLayout.LayoutParams(0,-2,1));
      Button account=button("Konto",()->startActivity(new Intent(this,ChatGptAccountActivity.class)));account.setTextSize(12);account.setContentDescription("ChatGPT-Konto auf dem Gym Monster");footnote.addView(account,new LinearLayout.LayoutParams(dp(78),dp(48)));
      Button usage=button("Nutzung",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/settings/usage")));}catch(Exception missingBrowser){status.setText("Nutzung am Rechner verwalten: chatgpt.com/settings/usage");}});usage.setTextSize(12);usage.setContentDescription("ChatGPT-Nutzung verwalten");usage.setBackground(NativeFlow.background(this,NativeFlow.PANEL,12));footnote.addView(usage,new LinearLayout.LayoutParams(dp(86),dp(48)));footer.addView(footnote);
      restore();refreshPlanning();
    }catch(Exception unavailable){
      body.removeAllViews();NativeFlow.window(this,NativeFlow.heading(this,"Monster Companion",16),scroll);
      String waitingMessage=localPlanningMode?"Angemeldetes Speediance-Profil wird auf dem Gym Monster geprüft.":"Angemeldetes Speediance-Profil wird geprüft. Der Rechner-Helfer muss dafür erreichbar sein.";
      body.addView(label(bindingFresh?"Für dieses angemeldete Profil ist die Erwachsenen-ChatGPT-Planung nicht verfügbar. Freigegebene Kinderpläne bleiben im Familientraining erreichbar.":waitingMessage));
      body.addView(button("Speediance öffnen",()->{SpeedianceNavigation.open(this);finish();}));
    }
  }
  void refreshBinding(){
    if(activeStore==null)return;JSONObject active=activeStore.current();boolean fresh=active!=null;
    if(fresh&&!active.optString("profile_id").equals(boundProfile)){view=null;render();return;}
    bindingFresh=fresh;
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
      notes.setText("");selectedMuscles.clear();if(saved!=null){JSONArray ids=saved.optJSONArray("muscle_ids");if(ids!=null)for(int i=0;i<ids.length();i++)selectedMuscles.add(ids.getInt(i));}muscleSelectionCaption();updateChoices();
    }catch(Exception unavailable){duration=30;kindIndex=5;warm.setChecked(true);cool.setChecked(true);lowSetup.setChecked(true);rest.setSelection(2);notes.setText("");updateChoices();}
    finally{updateTrainingContext();}
  }
  void updateTrainingContext(){
    if(historyText==null||muscleView==null)return;historyHintsExpanded=false;muscleHintsExpanded=false;muscleReadFailed=false;rotationIndex=-1;rotationUse.setVisibility(View.GONE);
    try {
      JSONObject selected=adults.getJSONObject(profile.getSelectedItemPosition()),context=selected.optJSONObject("training_context");
      if(context==null)context=new JSONObject();JSONObject history=context.optJSONObject("training_history"),muscles=context.optJSONObject("muscle_display");
      boolean current=view.optLong("expires_at_epoch",0)>System.currentTimeMillis()/1000;
      if(history==null||!"available".equals(history.optString("status"))){historyText.setText("Verlauf nicht verfügbar");historyExplanation.setText("Der Verlauf wurde noch nicht erfolgreich abgeglichen. Entwürfe zählen nicht als absolvierte Trainings.");}
      else{
        JSONArray rows=history.getJSONArray("records");StringBuilder text=new StringBuilder(),explanation=new StringBuilder("Trainingsarten sind aus den Trainingsnamen abgeleitete Hinweise. Entwürfe zählen nicht als absolvierte Trainings.");
        for(int i=0;i<rows.length()&&i<3;i++){JSONObject r=rows.getJSONObject(i);if(i>0)text.append("\n");String day=java.time.OffsetDateTime.parse(r.getString("ended_at")).atZoneSameInstant(java.time.ZoneId.of("Europe/Berlin")).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM."));text.append(day).append(" · ").append(r.optString("kind_label","Typ offen"));explanation.append("\n").append(day).append(" · ").append(r.optString("title","Name nicht verfügbar"));}
        if(rows.length()==0)text.append("Keine Einträge im gelesenen Zeitraum");
        if(!current)explanation.append("\nGespeicherter Stand · bitte erneut abgleichen.");historyText.setText(text.toString());historyExplanation.setText(explanation.toString());
      }
      renderHistoryHints();
      JSONObject hint=context.optJSONObject("rotation_suggestion");
      if(current&&hint!=null){for(int i=0;i<WorkoutOptions.KINDS.length;i++)if(WorkoutOptions.KINDS[i].equals(hint.optString("kind")))rotationIndex=i;
        if(rotationIndex>=0){rotationUse.setVisibility(View.VISIBLE);rotationUse.setText("Abwechslung: "+hint.optString("label")+" · übernehmen");rotationUse.setContentDescription("Verlaufsrotation übernehmen. Erholung und Einschränkungen prüfen.");}}
      lastMuscles=muscles;muscleView.update(muscles);
      renderMuscleHints();
    }catch(Exception unavailable){lastMuscles=null;rotationIndex=-1;rotationUse.setVisibility(View.GONE);historyText.setText("Verlauf nicht verfügbar");historyExplanation.setText("Trainingskontext bitte erneut abgleichen.");renderHistoryHints();muscleView.update(null);muscleReadFailed=true;renderMuscleHints();}
  }
  void renderHistoryHints(){
    historyTitle.setText("Zuletzt trainiert  "+(historyHintsExpanded?"⌃":"⌄"));historyExplanation.setVisibility(historyHintsExpanded?View.VISIBLE:View.GONE);historyPanel.setSelected(historyHintsExpanded);
    historyPanel.setContentDescription("Zuletzt trainiert. "+historyText.getText()+". Hinweise "+(historyHintsExpanded?"einklappen":"ausklappen"));
  }
  void renderMuscleHints(){
    boolean available=lastMuscles!=null&&"available".equals(lastMuscles.optString("status"));
    String legend=available?"Bereit · Erholung · Überlastung":muscleReadFailed?"Muskelwerte nicht verfügbar":"Muskelwerte fehlen · Grafik neutral";
    android.text.SpannableString caption=new android.text.SpannableString(legend+"\nMesszeitpunkt unbekannt · Hinweise "+(muscleHintsExpanded?"⌃":"⌄"));
    if(available){String[] labels={"Bereit","Erholung","Überlastung"};int[] colors={0xff68c6aa,0xffe6c45a,0xffe48276};for(int i=0;i<labels.length;i++){int start=legend.indexOf(labels[i]);caption.setSpan(new android.text.style.ForegroundColorSpan(colors[i]),start,start+labels[i].length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}}
    muscleCaption.setText(caption);muscleCaption.setSelected(muscleHintsExpanded);
    muscleCaption.setContentDescription((available?"Farblegende: Grün bedeutet Bereit, Gelb Erholung, Rot Überlastung. ":legend+". ")+"Messzeitpunkt unbekannt. Hinweise "+(muscleHintsExpanded?"einklappen":"ausklappen"));
    muscleExplanation.setText((available?"Die Originalgrafik und Statuswerte stammen von Speediance. Grün steht für Bereit, Gelb für Erholung und Rot für Überlastung. Grau kann inaktiv oder ohne eindeutigen Wert bedeuten. ":"Es wurden noch keine bestätigten Muskelwerte für dieses Profil abgeglichen. Die Figur bleibt neutral. ")+"Die Abrufzeit belegt keinen Messzeitpunkt und die Anzeige erteilt keine Trainingsfreigabe. Tippe auf die Grafik, um sie zu vergrößern und die Einzelwerte zu sehen.");
    muscleExplanation.setVisibility(muscleHintsExpanded?View.VISIBLE:View.GONE);
  }

  void showMuscles(){
    try {
      LinearLayout card=NativeFlow.column(this);card.setPadding(dp(20),dp(10),dp(20),dp(10));
      MuscleLoadView graphic=new MuscleLoadView(this);graphic.library=muscleView.library;graphic.update(lastMuscles);card.addView(graphic,new LinearLayout.LayoutParams(-1,Math.min(dp(320),(int)(getResources().getDisplayMetrics().heightPixels*.36))));
      StringBuilder details=new StringBuilder("Originalgrafik und Statuswerte von Speediance. Messzeitpunkt unbekannt; keine Trainingsfreigabe.\n");
      JSONArray rows=lastMuscles==null?null:lastMuscles.optJSONArray("muscles");if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);details.append("\n").append(row.optString("name","Muskel")).append(": ").append(row.optString("label_de","Unbekannt"));}
      card.addView(label(details.toString()));ScrollView content=new ScrollView(this);content.addView(card);
      LinearLayout frame=NativeFlow.column(this);frame.addView(content,new LinearLayout.LayoutParams(-1,Math.min(dp(520),(int)(getResources().getDisplayMetrics().heightPixels*.57))));
      android.app.AlertDialog dialog=NativeFlow.builder(this).setTitle("Muskelbelastung · Speediance").setView(frame).setPositiveButton("Schließen",null).create();dialog.show();NativeFlow.decorate(dialog);
    }catch(Exception unavailable){status.setText("Muskelgrafik bitte nach dem nächsten Abgleich erneut öffnen.");}
  }
  JSONArray muscleOptions(){try{JSONObject c=adults.getJSONObject(0).optJSONObject("training_context");JSONArray rows=c==null?null:c.optJSONArray("muscle_options");if(rows!=null)return rows;return lastMuscles==null?new JSONArray():lastMuscles.optJSONArray("muscles");}catch(Exception e){return new JSONArray();}}
  void muscleSelectionCaption(){if(muscleSelect!=null)muscleSelect.setText(selectedMuscles.isEmpty()?"Muskelgruppen wählen · optional":"Muskelgruppen · "+selectedMuscles.size()+" ausgewählt");}
  void chooseMuscles(){new MusclePicker(this,boundProfile,muscleOptions(),lastMuscles,muscleView.library,selectedMuscles).show();}
  JSONObject options()throws Exception {
    if(kindIndex<0||kindIndex>=WorkoutOptions.KINDS.length)throw new IllegalArgumentException("Bitte eine verfügbare Trainingsart wählen.");
    return new JSONObject().put("duration_minutes",duration).put("warm_up",warm.isChecked()).put("cool_down",cool.isChecked()).put("kind",WorkoutOptions.KINDS[kindIndex])
        .put("low_setup",lowSetup.isChecked()).put("rest_seconds",WorkoutOptions.REST[rest.getSelectedItemPosition()]).put("notes",notes.getText().toString()).put("muscle_ids",new JSONArray(selectedMuscles));
  }
  void refreshPlanning(){
    if(connection==null||previews==null)return;
    try {
      JSONObject state=store.planningState();
      boolean fresh=Math.abs(System.currentTimeMillis()/1000-state.getLong("updated_at_epoch"))<45;
      connected=fresh&&state.getJSONObject("chatgpt").optBoolean("using_chatgpt_plan",false);
      String provider=DevicePlanning.enabled(this)?new PlanningApiAccount(this).selected().label:"ChatGPT-Plan";
      connection.setText(connected?provider+(parent!=null&&parent.pinRequired()?" · PIN-Bestätigung":" · verbunden"):
          DevicePlanning.enabled(this)?"KI-Konto und Speediance-Verbindung prüfen":fresh?"ChatGPT-Anmeldung am Rechner prüfen":"Rechner-Helfer nicht verbunden");
      String selected=adults.getJSONObject(profile.getSelectedItemPosition()).getString("profile_id");
      refreshProgress(state.optJSONArray("requests"));
      String signature=selected+String.valueOf(state.optJSONArray("requests"));if(signature.equals(lastStatusContent))return;lastStatusContent=signature;previews.removeAllViews();
      JSONArray requests=state.optJSONArray("requests");if(requests==null)return;
      LinearLayout older=NativeFlow.column(this);int ready=0;
      for(int i=0;i<requests.length()&&ready<5;i++){
        JSONObject request=requests.getJSONObject(i);if(!selected.equals(request.optString("profile_id")))continue;
        String stage=request.optString("status");
        if(stage.equals("draft_ready")&&request.has("preview")){
          JSONObject preview=request.getJSONObject("preview");String stamp=draftDate(request);LinearLayout target=ready++==0?previews:older;
          target.addView(label((ready==1?"Zuletzt erstellt · ":"Gespeichert · ")+stamp+" · "+preview.getJSONObject("content").optInt("duration_minutes")+" min"));
          target.addView(label(preview.getJSONObject("content").getString("name")));
          Button open=button("Prüfen & im Kalender planen",()->preview(preview));target.addView(open,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(target,8);
        }
      }
      if(ready>1)previews.addView(ImportPreview.disclosure(this,"Ältere Entwürfe ("+(ready-1)+")",older));
    }catch(Exception unavailable){connected=false;connection.setText(DevicePlanning.enabled(this)?"Planungsdaten werden am Gerät geprüft …":"Rechner-Helfer nicht verbunden");refreshProgress(new JSONArray());}
  }
  String draftDate(JSONObject row){try{java.time.ZonedDateTime date=row.has("generated_at")?java.time.OffsetDateTime.parse(row.getString("generated_at")).atZoneSameInstant(java.time.ZoneId.of("Europe/Berlin")):java.time.Instant.ofEpochSecond(row.getLong("requested_at_epoch")).atZone(java.time.ZoneId.of("Europe/Berlin"));return date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM., HH:mm"));}catch(Exception absent){return "Datum unbekannt";}}
  void refreshProgress(JSONArray requests){
    if(submit==null)return;
    try{
      String selected=adults.getJSONObject(profile.getSelectedItemPosition()).getString("profile_id");
      if(!selected.equals(progressProfile)){status.setText("");progressProfile=selected;}
      JSONObject selectedReady=null;if(requests!=null)for(int i=0;i<requests.length();i++){JSONObject row=requests.getJSONObject(i);if(!selected.equals(row.optString("profile_id")))continue;if("draft_ready".equals(row.optString("status"))&&row.optJSONObject("preview")!=null)selectedReady=row;break;}
      if(selectedReady!=null){String id=selectedReady.optString("request_id");if(!id.equals(readyRequestId)){readyRequestId=id;editingNew=false;formBaseline=options().toString();}readyPreview=selectedReady.getJSONObject("preview");}else readyPreview=null;
      if(readyPreview!=null&&!formBaseline.equals(options().toString()))editingNew=true;
      JSONObject previous=pendingRequest;pendingRequest=store.pending(selected,requests==null?new JSONArray():requests);progressUnreadable=false;
      if(pendingRequest!=null){
        lastRequestId=pendingRequest.getString("request_id");
        String text=PlanningProgress.label(pendingRequest.optString("status"),connected);
        if(!text.contentEquals(status.getText()))status.setText(text);
        if(connected)store.export();
      }else if(requests!=null){
        for(int i=0;i<requests.length();i++){JSONObject row=requests.getJSONObject(i);if(!selected.equals(row.optString("profile_id")))continue;
          String stage=row.optString("status");
          String message="draft_ready".equals(stage)?"Gespeicherter Entwurf · prüfen, Gewichte bestätigen und im Kalender planen.":PlanningProgress.finished(stage)?"Erstellung nicht abgeschlossen: "+row.optString("message","Bitte Auswahl oder Anmeldung prüfen und bei Bedarf neu anfordern."):"";
          if(!message.contentEquals(status.getText()))status.setText(message);
          break;
        }
      }else if(previous!=null)status.setText("");
    }catch(Exception failure){progressUnreadable=true;status.setText("Anfragestatus nicht lesbar · bitte Ansicht erneut öffnen. Keine weitere Anfrage gesendet.");}
    boolean authorizing=ownerGate!=null&&(ownerGate.busy||(ownerGate.dialog!=null&&ownerGate.dialog.isShowing()));
    boolean waiting=pendingRequest!=null;
    boolean reviewReady=readyPreview!=null&&!editingNew&&!waiting;
    if(newDraft!=null)newDraft.setVisibility(readyPreview==null?View.GONE:View.VISIBLE);
    submit.setEnabled((reviewReady||connected)&&bindingFresh&&!saving&&!waiting&&!authorizing&&!progressUnreadable);
    submit.setAlpha(submit.isEnabled()?1f:.55f);
    submit.setText(waiting?"Entwurf wird erstellt …":authorizing?"Anfrage bestätigen …":reviewReady?"Prüfen & im Kalender planen":"Neuen Entwurf erstellen  →");
    progress.setVisibility(waiting?View.VISIBLE:View.GONE);progress.setContentDescription(waiting?PlanningProgress.label(pendingRequest.optString("status"),connected):"");
    if(waiting&&!connected)connection.setText("Verbindung unterbrochen · Anfrage bleibt erhalten");
  }
  void preview(JSONObject preview){
    try {
      JSONObject model=preview.optJSONObject("import_preview");
      if(model==null)model=ImportPreview.fromPlan(preview,adults.getJSONObject(profile.getSelectedItemPosition()).getString("display_name"),false,false,view.optLong("expires_at_epoch",0));
      ImportPreview.show(this,model);
    }catch(Exception unavailable){status.setText("Entwurf bitte nach dem nächsten Abgleich erneut öffnen.");}
  }
  void save(){
    refreshProgress(store.planningRequests());
    JSONObject active=activeStore.current();
    if(active==null||!active.optString("profile_id").equals(boundProfile)){bindingFresh=false;status.setText("Speediance-Profil muss erneut bestätigt werden. Bitte kurz warten.");refreshProgress(store.planningRequests());return;}
    if(!connected){status.setText(DevicePlanning.enabled(this)?"ChatGPT-Konto und Speediance-Verbindung prüfen.":"Rechner-Helfer ist nicht verbunden. Ein neuer Entwurf kann gerade nicht erstellt werden.");return;}
    if(saving||pendingRequest!=null||progressUnreadable)return;
    try {
      JSONObject target=adults.getJSONObject(profile.getSelectedItemPosition()),options=options();
      if(connected){
        if(ownerGate==null){status.setText("Kontoinhaber-PIN bitte zuerst im Elternmodus einrichten.");return;}
        ownerGate.request("Trainingsentwurf für "+target.getString("display_name")+" erstellen",()->persist(target,options,true));
        refreshProgress(store.planningRequests());
      }else persist(target,options,false);
    }catch(Exception error){status.setText(error instanceof IllegalArgumentException?error.getMessage():"Speichern nicht abgeschlossen. Bitte erneut versuchen.");}
  }
  void persist(JSONObject target,JSONObject options,boolean authorize)throws Exception {
    saving=true;submit.setEnabled(false);
    try {
      JSONObject request=store.enqueue(target,options,authorize?parent:null);lastRequestId=request.getString("request_id");
      try{store.remember(target.getString("profile_id"),options);}catch(Exception defaultsUnavailable){}
      boolean exported=store.export();notes.setText("");
      status.setText(exported?(authorize?"Anfrage bestätigt. Dein Entwurf erscheint hier, sobald der ausgewählte KI-Anbieter ihn erstellt und Companion die Ausschlüsse erneut geprüft hat.":"Trainingswunsch lokal gespeichert. Er löst keinen Modellaufruf aus."):"Lokal gespeichert; Übertragungskopie noch nicht bereit.");
    }finally{saving=false;refreshProgress(store.planningRequests());}
  }
}
