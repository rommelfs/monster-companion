package de.monstercompanion.app;

import android.app.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

/** Explicit weight/plan review; submission never starts training. */
final class ImportReview {
  final CompanionDialogActivity activity;final JSONObject preview,source;final ImportRequestStore store;final ParentStore parent;final OwnerGate gate;
  final LinkedHashMap<String,EditText> weights=new LinkedHashMap<>();final LinkedHashMap<String,CheckBox> checks=new LinkedHashMap<>();
  final Handler handler=new Handler();final ArrayList<View> controls=new ArrayList<>();
  CheckBox reviewed;Button submit,day,closeButton;TextView status,calendarCaption;ProgressBar progress;String date,errorText;boolean closed,submitting,paused;AlertDialog dialog;
  final Runnable poll=()->{if(!closed&&!paused){refresh();handler.postDelayed(this.poll,2000);}};
  ImportReview(CompanionDialogActivity a,JSONObject p)throws Exception {this(a,p,new ImportRequestStore(a),new ParentStore(a));}
  ImportReview(CompanionDialogActivity a,JSONObject p,ImportRequestStore s,ParentStore owner)throws Exception {activity=a;preview=p;source=p.getJSONObject("import_review");store=s;parent=owner;parent.importInputs();gate=new OwnerGate(a,parent);date=java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin")).toString();JSONObject local=store.local(source),remote=store.remote(source);if(local!=null)date=local.getString("date");else {String savedDate=draft().optString("_calendar_date",date);try{java.time.LocalDate d=java.time.LocalDate.parse(savedDate);if(!d.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin"))))date=savedDate;}catch(Exception ignored){}}if(remote!=null&&remote.optJSONObject("result")!=null)date=remote.getJSONObject("result").optString("date",date);if(preview.optJSONObject("calendar_delivery")!=null)preview.getJSONObject("calendar_delivery").put("date",date);}
  String key(){return source.optString("profile_id")+source.optString("plan_id")+source.optInt("version")+source.optString("content_hash")+source.optString("constraints_hash")+source.optString("configuration_hash");}
  JSONObject draft(){try{return new JSONObject(activity.getSharedPreferences("import-inputs",0).getString(key(),"{}"));}catch(Exception e){return new JSONObject();}}
  void remember(){try{JSONObject values=new JSONObject().put("_calendar_date",date);for(String pos:weights.keySet())values.put(pos,new JSONObject().put("value",weights.get(pos).getText().toString()).put("checked",checks.get(pos).isChecked()));activity.getSharedPreferences("import-inputs",0).edit().putString(key(),values.toString()).apply();}catch(Exception ignored){}}
  void input(LinearLayout card,int position,JSONObject row)throws Exception {
    JSONObject load=row.optJSONObject("load");if(load==null||"not_required".equals(load.optString("status")))return;
    String pos=String.valueOf(position);LinearLayout line=new LinearLayout(activity);line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(NativeFlow.dp(activity,32),0,0,NativeFlow.dp(activity,10));
    EditText input=new EditText(activity);input.setSingleLine(true);input.setTextSize(16);input.setTextColor(NativeFlow.TEXT);input.setHintTextColor(NativeFlow.MUTED);input.setHint("kg offen");input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});input.setBackground(NativeFlow.background(activity,NativeFlow.FIELD,10));input.setPadding(NativeFlow.dp(activity,10),0,NativeFlow.dp(activity,10),0);input.setContentDescription(row.optString("title")+" · Gewicht in kg");
    JSONObject saved=draft().optJSONObject(pos);if(saved!=null)input.setText(saved.optString("value"));else if(!load.isNull("weight_kg")&&("history_reference".equals(load.optString("status"))||"confirmed".equals(load.optString("status"))))input.setText(String.valueOf(load.getDouble("weight_kg")).replace('.',','));
    CheckBox check=new CheckBox(activity);check.setText("kg geprüft");check.setVisibility(View.GONE);check.setTextColor(NativeFlow.TEXT);check.setContentDescription(row.optString("title")+" · Gewicht ausdrücklich bestätigen");check.setChecked(saved!=null?saved.optBoolean("checked"):"confirmed".equals(load.optString("status")));
    weights.put(pos,input);checks.put(pos,check);controls.add(input);controls.add(check);
    line.addView(input,new LinearLayout.LayoutParams(NativeFlow.dp(activity,100),NativeFlow.dp(activity,48)));line.addView(check,new LinearLayout.LayoutParams(0,-2,1));card.addView(line);
    if(load.optInt("side_count")==2)card.addView(ImportPreview.line(activity,"Je Seite: gleiche kg und Wiederholungen. Zeitvorgaben gelten für beide Seiten zusammen.",12,NativeFlow.MUTED));
    input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){check.setChecked(false);if(reviewed!=null)reviewed.setChecked(false);remember();refresh();}public void afterTextChanged(Editable e){}});
    check.setOnCheckedChangeListener((b,on)->{remember();refresh();});
  }
  LinearLayout footer(){
    LinearLayout box=NativeFlow.column(activity);box.setPadding(NativeFlow.dp(activity,20),NativeFlow.dp(activity,8),NativeFlow.dp(activity,20),NativeFlow.dp(activity,8));NativeFlow.rule(box);
    day=NativeFlow.button(activity,"Kalender: "+date,false,()->chooseDate());box.addView(day,new LinearLayout.LayoutParams(-1,NativeFlow.dp(activity,44)));controls.add(day);
    reviewed=new CheckBox(activity);reviewed.setText("Alle angezeigten Übungen, Sätze und Gewichte übernehmen.");reviewed.setTextColor(NativeFlow.TEXT);reviewed.setTextSize(13);box.addView(reviewed);controls.add(reviewed);reviewed.setOnCheckedChangeListener((b,on)->refresh());
    status=ImportPreview.line(activity,"Gewichte in kg wie am Gym Monster · Standardmodus · 0,5-kg-Schritte",12,NativeFlow.MUTED);status.setMaxLines(3);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);box.addView(status);
    progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.GONE);box.addView(progress,new LinearLayout.LayoutParams(-1,NativeFlow.dp(activity,4)));
    submit=NativeFlow.button(activity,"Übernehmen & im Kalender planen",true,()->send());submit.setEnabled(false);submit.setAlpha(.55f);box.addView(submit,new LinearLayout.LayoutParams(-1,NativeFlow.dp(activity,52)));return box;
  }
  void chooseDate(){java.time.LocalDate current=java.time.LocalDate.parse(date);DatePickerDialog picker=new DatePickerDialog(activity,(v,y,m,d)->{date=java.time.LocalDate.of(y,m+1,d).toString();day.setText("Kalender: "+date);remember();if(calendarCaption!=null)calendarCaption.setText("Kalenderziel: "+preview.optString("profile_label")+" · "+date);reviewed.setChecked(false);refresh();},current.getYear(),current.getMonthValue()-1,current.getDayOfMonth());picker.getDatePicker().setMinDate(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin")).atStartOfDay(java.time.ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli());picker.getDatePicker().setMaxDate(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin")).plusDays(365).atStartOfDay(java.time.ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli());picker.show();}
  boolean valid(){if(!source.optBoolean("eligible"))return false;if(reviewed==null||!reviewed.isChecked())return false;try{java.time.LocalDate d=java.time.LocalDate.parse(date),today=java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin"));if(d.isBefore(today)||d.isAfter(today.plusDays(365)))return false;for(String p:weights.keySet()){ImportRequestStore.weight(weights.get(p).getText().toString());}return preview.optLong("expires_at_epoch",0)>System.currentTimeMillis()/1000;}catch(Exception invalid){return false;}}
  void refresh(){
    if(submit==null||closed)return;
    try{
      if(submitting&&gate.dialog!=null&&!gate.dialog.isShowing()&&!gate.busy)submitting=false;
      JSONObject active=new ActiveProfileStore(store.context).current();boolean accountMatches=active!=null&&source.optString("profile_id").equals(active.optString("profile_id"));
      JSONObject remote=store.remote(source),local=store.local(source);if(remote==null)remote=preview.optJSONObject("transfer");
      String state=remote==null?(local==null?"idle":"queued"):remote.optString("status");
      JSONObject result=remote==null?null:remote.optJSONObject("result");
      boolean busy=submitting||state.equals("queued")||state.equals("importing")||state.equals("booking");boolean complete=state.equals("completed")&&result!=null&&result.optBoolean("reservation_verified"),reconcile=state.equals("needs_reconciliation")||(state.equals("completed")&&!complete);
      boolean locked=busy||complete||reconcile;
      for(View v:controls)v.setEnabled(!locked);
      boolean enabled=accountMatches&&!submitting&&(complete||reconcile||(!busy&&valid()));submit.setEnabled(enabled);submit.setAlpha(enabled?1f:.55f);progress.setVisibility(busy?View.VISIBLE:View.GONE);
      submit.setText(complete?"Zum Training":reconcile?"Übernahme erneut prüfen":busy?"Wird übernommen …":"Übernehmen & im Kalender planen");
      String text=complete?"Vorlage und Kalendereintrag wurden zurückgelesen. Kein Training gestartet.":reconcile?"Die Übernahme ist noch nicht bestätigt. Bitte prüfen; es wird nicht blind erneut gespeichert.":state.equals("booking")?"Vorlage geprüft · Kalendereintrag wird gespeichert und kontrolliert …":busy?"Bestätigung gespeichert · Vorlage wird übertragen und kontrolliert …":state.equals("rejected")?"Die Profil- oder Gewichtsdaten passen nicht mehr. Bitte Vorschau neu öffnen.":"Gewichte in kg wie am Gym Monster · Standardmodus · 0,5-kg-Schritte";
      if(complete)text="Im Kalender: "+result.optString("date")+" · Speediance: "+result.optInt("native_duration_minutes")+" Min · Version "+result.optInt("confirmed_version")+". Kein Training gestartet.";
      if(busy&&!store.connected())text="Verbindung unterbrochen · Bestätigung bleibt gespeichert. Keine zweite Übernahme senden.";
      if(state.equals("rejected")&&remote!=null&&"import_date_expired".equals(remote.optString("error")))text="Das Kalenderdatum ist vergangen. Bitte ein aktuelles Datum wählen und erneut bestätigen.";
      if(!busy&&!complete&&!reconcile){int missing=0;for(EditText field:weights.values())try{ImportRequestStore.weight(field.getText().toString());}catch(Exception invalid){missing++;}
        if(!source.optBoolean("eligible"))text="Entwurf nicht importbereit · Profilhinweise oder Übungsdaten bitte erneut abgleichen.";
        else if(missing>0)text=missing+" Gewicht"+(missing==1?" fehlt":"e fehlen")+" · bitte kg eintragen. Danach einmal gemeinsam bestätigen.";
        else text=reviewed.isChecked()?"Bereit · Vorlage und Kalendereintrag speichern. Kein Trainingsstart.":"Historische Gewichte sind eingetragen · einmal gemeinsam bestätigen.";
      }
      if(!busy&&!complete&&!reconcile&&errorText!=null)text=errorText;
      if(!complete&&!busy&&!accountMatches)text=DevicePlanning.enabled(activity)?"Angemeldetes Speediance-Profil wird am Gerät geprüft.":"Angemeldetes Speediance-Profil wird geprüft. Rechner-Helfer muss erreichbar sein.";
      if(!text.contentEquals(status.getText()))status.setText(text);if(local!=null&&!complete)store.export();
    }catch(Exception error){submit.setEnabled(false);status.setText("Übernahmestatus nicht lesbar. Bitte Ansicht erneut öffnen.");}
  }
  void send(){if(submitting||closed)return;errorText=null;try{
    JSONObject completed=store.remote(source);JSONObject receipt=completed==null?null:completed.optJSONObject("result");
    if(completed!=null&&"completed".equals(completed.optString("status"))&&receipt!=null&&receipt.optBoolean("reservation_verified")){
      JSONObject active=new ActiveProfileStore(store.context).current();if(active==null||!source.optString("profile_id").equals(active.optString("profile_id")))return;
      SpeedianceNavigation.openTraining(activity,source.optString("profile_id"),receipt.optString("template_name"));close();if(dialog!=null)dialog.dismiss();activity.finish();return;
    }
JSONObject active=new ActiveProfileStore(store.context).current();if(active==null||!source.optString("profile_id").equals(active.optString("profile_id"))){errorText="Speediance-Profil hat gewechselt oder ist nicht bestätigt.";refresh();return;}
    JSONObject remote=store.remote(source);boolean retry=remote!=null&&"needs_reconciliation".equals(remote.optString("status"));if(!retry&&!valid())return;
    JSONObject values=new JSONObject();if(!retry)for(String p:weights.keySet())values.put(p,ImportRequestStore.weight(weights.get(p).getText().toString()));submitting=true;refresh();
    gate.requestImport(()->{try{if(retry)store.reconcile(source,parent);else store.enqueue(source,values,date,parent);}finally{submitting=false;refresh();}});
    if(gate.dialog==null||!gate.dialog.isShowing()){submitting=false;refresh();}
  }catch(Exception error){submitting=false;errorText=error instanceof IllegalArgumentException?error.getMessage():"Bestätigung konnte nicht gespeichert werden. Bitte erneut versuchen.";refresh();}}
  final Application.ActivityLifecycleCallbacks lifecycle=new Application.ActivityLifecycleCallbacks(){public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityResumed(Activity a){if(a==activity){paused=false;gate.resume();submitting=false;handler.removeCallbacks(poll);handler.post(poll);}}public void onActivityPaused(Activity a){if(a==activity){paused=true;handler.removeCallbacks(poll);gate.pause();submitting=false;}}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}public void onActivityDestroyed(Activity a){if(a==activity&&dialog!=null)dialog.dismiss();}};
  void close(){if(closed)return;closed=true;handler.removeCallbacks(poll);gate.pause();activity.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);}
  void attach(AlertDialog d){dialog=d;activity.getApplication().registerActivityLifecycleCallbacks(lifecycle);d.setOnDismissListener(v->close());if(d.getButton(-1)!=null)d.getButton(-1).setOnClickListener(v->{close();d.dismiss();});handler.post(poll);}
}
