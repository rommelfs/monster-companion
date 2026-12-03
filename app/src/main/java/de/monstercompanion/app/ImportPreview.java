package de.monstercompanion.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.LinkedHashSet;
import org.json.*;

/** Native Flow preview with optional authenticated adult weight/calendar review. */
final class ImportPreview {
  static Integer number(JSONObject row,String field){
    Object value=row.opt(field);
    if(!(value instanceof Integer)&&!(value instanceof Long))return null;
    long n=((Number)value).longValue();return n>=0&&n<=Integer.MAX_VALUE?(int)n:null;
  }
  static boolean uniform(JSONArray sets)throws Exception {
    if(sets.length()<2)return true;
    JSONObject first=sets.getJSONObject(0);
    for(int i=1;i<sets.length();i++)for(String key:new String[]{"repetitions","duration_seconds","rest_seconds"}){
      Object left=first.opt(key),right=sets.getJSONObject(i).opt(key);
      if(left==null)left=JSONObject.NULL;if(right==null)right=JSONObject.NULL;
      if(!left.equals(right))return false;
    }
    return true;
  }
  static TextView line(Activity a,String value,int size,int color){TextView t=NativeFlow.text(a,value,size,color);t.setPadding(0,NativeFlow.dp(a,6),0,NativeFlow.dp(a,6));return t;}
  static LinearLayout disclosure(Activity a,String label,View details){
    LinearLayout block=NativeFlow.column(a);Button open=NativeFlow.button(a,label+"  ⌄",false,()->{});open.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);open.setContentDescription(label+" aufklappen");
    details.setVisibility(View.GONE);open.setOnClickListener(v->{boolean show=details.getVisibility()!=View.VISIBLE;details.setVisibility(show?View.VISIBLE:View.GONE);open.setText(label+(show?"  ⌃":"  ⌄"));open.setSelected(show);open.setContentDescription(label+(show?" zuklappen":" aufklappen"));});
    block.addView(open,new LinearLayout.LayoutParams(-1,-2));block.addView(details,new LinearLayout.LayoutParams(-1,-2));return block;
  }
  static LinearLayout content(Activity a,JSONObject preview)throws Exception {
    return content(a,preview,null);
  }
  static LinearLayout content(Activity a,JSONObject preview,ImportReview editor)throws Exception {
    if(preview.getInt("schema_version")!=1)throw new JSONException("preview schema");
    ScrollView scroll=new ScrollView(a);LinearLayout body=NativeFlow.column(a);body.setPadding(NativeFlow.dp(a,24),NativeFlow.dp(a,8),NativeFlow.dp(a,24),NativeFlow.dp(a,18));scroll.addView(body);
    body.addView(line(a,preview.optString("profile_label","")+" · IMPORTVORSCHAU",12,NativeFlow.MUTED));
    body.addView(NativeFlow.heading(a,preview.getString("name"),28));
    JSONArray rows=preview.getJSONArray("exercises");
    body.addView(line(a,preview.getInt("duration_minutes")+" Minuten · "+rows.length()+" Übungen · Version "+preview.getInt("version"),14,NativeFlow.MUTED));
    if(preview.optBoolean("avoid_core"))body.addView(line(a,"Ohne Bauch-/Core-Übungen",14,NativeFlow.TEXT));
    JSONObject calendar=preview.optJSONObject("calendar_delivery");
    if(calendar!=null){
      TextView caption=line(a,"Kalenderziel: "+calendar.optString("profile_label",preview.optString("profile_label"))+" · "+calendar.optString("date"),14,NativeFlow.TEXT);body.addView(caption);if(editor!=null)editor.calendarCaption=caption;
      boolean verified="verified_after_transfer".equals(calendar.optString("status"))&&calendar.optBoolean("reservation_verified");
      String notice="cancelled_by_owner".equals(calendar.optString("status"))?"Kalendereintrag auf deinen Wunsch entfernt.":verified?"Kalendereintrag nach Übernahme durch Rücklesen geprüft.":"Kalenderübernahme ausstehend · erst nach bestätigten Gewichten und geprüfter Vorlagenübernahme.";
      if(verified&&calendar.optLong("verified_at_epoch",0)>0)notice+=" Stand: "+java.time.Instant.ofEpochSecond(calendar.getLong("verified_at_epoch")).atZone(java.time.ZoneId.of("Europe/Berlin")).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM. HH:mm"));
      body.addView(line(a,notice,13,verified?NativeFlow.MUTED:NativeFlow.WARNING));
    }
    boolean fresh=preview.optLong("expires_at_epoch",0)>System.currentTimeMillis()/1000;
    boolean approved=fresh&&preview.optBoolean("approval_current");
    body.addView(line(a,preview.optBoolean("approval_optional")&&!approved?"Elternfreigabe ausgeschaltet · Entwurf ohne Freigabevermerk.":ImportPreviewText.approval(preview.optBoolean("parent_approval_required"),preview.optBoolean("approved"),approved),14,approved?NativeFlow.MUTED:NativeFlow.WARNING));
    if(!fresh)body.addView(line(a,"Gespeicherte Vorschau · Profilhinweise vor einer Übernahme erneut abgleichen.",14,NativeFlow.WARNING));
    LinkedHashSet<String> notices=new LinkedHashSet<>();JSONArray issues=preview.optJSONArray("blockers");
    if(issues!=null)for(int i=0;i<issues.length();i++){
      JSONObject issue=issues.getJSONObject(i);String code=issue.optString("code");
      if(code.equals("core_excluded"))notices.add("Nicht übernehmen: Dieser Plan verletzt deinen Bauch-/Core-Ausschluss. Bitte einen neuen Entwurf erstellen.");
      else if(code.equals("movement_excluded")||code.equals("muscle_excluded"))notices.add("Dieser Plan enthält eine ausgeschlossene Übung oder Muskelregion. Vor Verwendung überarbeiten.");
      else if(code.equals("muscle_metadata_unknown"))notices.add("Bei mindestens einer Übung sind die Muskelangaben unvollständig.");
      else if(code.equals("restriction_coverage_unknown"))notices.add("Die Muskelangaben einer Übung sind zu ungenau, um deine Ausschlüsse zu prüfen. Plan vor Verwendung überarbeiten.");
      else if(code.equals("weight_confirmation_required"))notices.add("Historische Gewichte prüfen; fehlende Gewichte vor einer Übernahme bestätigen.");
      else if(code.equals("exercise_field_unresolved"))notices.add("Einzelne Satz-, Phasen- oder Zubehörangaben müssen noch ergänzt bzw. bestätigt werden.");
      else if(code.equals("approval_constraints_changed"))notices.add("Die Profilhinweise haben sich seit der Freigabe geändert. Bitte erneut prüfen.");
      else if(code.equals("complaint_review_required")||code.equals("complaint_processing_state_unknown")||code.equals("restriction_source_unavailable")||code.equals("sync_required"))notices.add("Die Profilhinweise müssen aktualisiert bzw. geprüft werden.");
    }
    // Exclusions and parent status are never hidden behind disclosure controls.
    for(String notice:notices)body.addView(line(a,notice,14,NativeFlow.WARNING));
    if(rows.length()==0)body.addView(line(a,"Für diesen Plan sind noch keine Übungsdaten zur Importprüfung verfügbar.",16,NativeFlow.TEXT));
    String previous=null;
    for(int i=0;i<rows.length()&&i<100;i++){
      JSONObject row=rows.getJSONObject(i);String phase=row.optString("phase","");
      if(!phase.equals(previous)){
        NativeFlow.gap(body,16);TextView group=line(a,ImportPreviewText.phase(phase).toUpperCase(java.util.Locale.GERMAN),12,NativeFlow.MUTED);group.setLetterSpacing(.12f);body.addView(group);previous=phase;
      }
      JSONArray sets=row.getJSONArray("sets");JSONObject first=sets.optJSONObject(0);if(first==null)first=new JSONObject();
      String summary=ImportPreviewText.summary(sets.length(),number(first,"repetitions"),number(first,"duration_seconds"),number(first,"rest_seconds"),uniform(sets))+ImportPreviewText.sides(number(first,"duration_seconds"),number(first,"repetitions"),row.optJSONObject("load")==null?0:row.getJSONObject("load").optInt("side_count"));
      String title=row.optString("title","Übungstitel nicht verfügbar");
      LinearLayout exercise=NativeFlow.column(a),header=new LinearLayout(a);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(0,NativeFlow.dp(a,10),0,NativeFlow.dp(a,10));header.setMinimumHeight(NativeFlow.dp(a,60));
      TextView index=line(a,String.format(java.util.Locale.ROOT,"%02d",i+1),12,NativeFlow.MUTED);header.addView(index,new LinearLayout.LayoutParams(NativeFlow.dp(a,32),-2));
      LinearLayout labels=NativeFlow.column(a);labels.addView(line(a,title,16,NativeFlow.TEXT));labels.addView(line(a,summary,13,NativeFlow.MUTED));header.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
      JSONObject load=row.optJSONObject("load");
      String loadText=ImportPreviewText.load(load==null?"":load.optString("status"),load==null||load.isNull("weight_kg")?null:load.optDouble("weight_kg",Double.NaN),load==null?null:load.optString("source_date",null));
      labels.addView(line(a,loadText,13,load!=null&&"not_required".equals(load.optString("status"))?NativeFlow.MUTED:NativeFlow.WARNING));
      TextView chevron=line(a,"⌄",22,NativeFlow.MUTED);chevron.setGravity(Gravity.CENTER);header.addView(chevron,new LinearLayout.LayoutParams(NativeFlow.dp(a,32),-2));
      LinearLayout details=NativeFlow.column(a);details.setPadding(NativeFlow.dp(a,32),0,0,NativeFlow.dp(a,12));details.setVisibility(View.GONE);
      StringBuilder full=new StringBuilder();
      if(sets.length()==0)full.append("Satzanzahl und Satzvorgaben noch offen.");
      for(int n=0;n<sets.length()&&n<100;n++){
        JSONObject set=sets.getJSONObject(n);if(n>0)full.append("\n\n");
        full.append(ImportPreviewText.set(n+1,number(set,"repetitions"),number(set,"duration_seconds"),number(set,"rest_seconds")));
      }
      full.append("\n\n").append(loadText);
      if(load!=null&&load.optInt("side_count")==2&&number(first,"duration_seconds")!=null)full.append("\nDie Satzzeit gilt für beide Seiten zusammen").append(ImportPreviewText.sides(number(first,"duration_seconds"),null,2)).append(".");
      if(load!=null&&"history_reference".equals(load.optString("status"))){full.append("\nQuelle: letzter passender, vollständig absolvierter Satz");if(load.optBoolean("target_dosage_changed"))full.append("\nSatzvorgabe weicht vom Verlauf ab · Gewicht ist eine Referenz, keine neue Lastfreigabe.");}
      if(sets.length()>100)full.append("\nWeitere Sätze können hier nicht vollständig angezeigt werden. Bitte Plan prüfen.");
      details.addView(line(a,full.toString(),15,NativeFlow.TEXT));
      header.setClickable(true);header.setFocusable(true);header.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x20ffffff),null,null));
      header.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View v,AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(v,info);info.setClassName("android.widget.Button");}});
      header.setContentDescription(title+" · "+summary+" · Satzdetails anzeigen");
      header.setOnClickListener(v->{boolean expanded=details.getVisibility()!=View.VISIBLE;details.setVisibility(expanded?View.VISIBLE:View.GONE);header.setSelected(expanded);chevron.setText(expanded?"⌃":"⌄");header.setContentDescription(title+" · "+summary+(expanded?" · Satzdetails ausblenden":" · Satzdetails anzeigen"));});
      exercise.addView(header);if(editor!=null)editor.input(exercise,i+1,row);exercise.addView(details);NativeFlow.rule(exercise);body.addView(exercise);
    }
    if(rows.length()>100)body.addView(line(a,"Die Übungsliste ist zu lang für eine vollständige Vorschau. Bitte Plan prüfen.",14,NativeFlow.WARNING));
    NativeFlow.gap(body,20);
    TextView caveats=line(a,"Gewichtsreferenzen stammen aus vollständig absolvierten Speediance-Sätzen derselben Übung und Konfiguration. Datum und geänderte Satzvorgaben prüfen. Fehlende Werte bleiben offen; es werden keine Standardgewichte ergänzt. Die Vorschau aktiviert keine Last.",14,NativeFlow.WARNING);
    body.addView(disclosure(a,"Vor dem Import noch zu klären",caveats));
    NativeFlow.gap(body,10);body.addView(line(a,editor==null?"Nur Vorschau · noch kein Import":"Historische Gewichte sind vorausgefüllt. Offene kg ergänzen und unten einmal gemeinsam bestätigen.",14,NativeFlow.MUTED));body.addView(line(a,"Es wird kein Training gestartet.",13,NativeFlow.MUTED));
    LinearLayout frame=NativeFlow.column(a);frame.setBackground(NativeFlow.background(a,NativeFlow.PANEL,24));
    if(editor!=null){LinearLayout header=new LinearLayout(a);header.setPadding(NativeFlow.dp(a,20),NativeFlow.dp(a,8),NativeFlow.dp(a,12),0);header.setGravity(Gravity.CENTER_VERTICAL);header.addView(NativeFlow.heading(a,"Importvorschau",18),new LinearLayout.LayoutParams(0,-2,1));editor.closeButton=NativeFlow.button(a,"×",false,()->{editor.close();if(editor.dialog!=null)editor.dialog.dismiss();});editor.closeButton.setContentDescription("Importvorschau schließen");editor.closeButton.setTextSize(25);header.addView(editor.closeButton,new LinearLayout.LayoutParams(NativeFlow.dp(a,48),NativeFlow.dp(a,48)));frame.addView(header);}
    int height=Math.min(NativeFlow.dp(a,720),(int)(a.getResources().getDisplayMetrics().heightPixels*.70));
    frame.addView(scroll,new LinearLayout.LayoutParams(-1,editor==null?Math.min(NativeFlow.dp(a,560),(int)(a.getResources().getDisplayMetrics().heightPixels*.58)):Math.max(NativeFlow.dp(a,160),height-NativeFlow.dp(a,230))));
    if(editor!=null)frame.addView(editor.footer());return frame;
  }
  static AlertDialog.Builder builder(Activity a,JSONObject preview)throws Exception {
    return NativeFlow.builder(a).setView(content(a,preview)).setPositiveButton("Prüfung schließen",null);
  }
  static void show(Activity a,JSONObject preview){
    try {JSONObject review=preview.optJSONObject("import_review");ImportReview editor=a instanceof CompanionDialogActivity&&review!=null&&review.optBoolean("eligible")&&"adult".equals(review.optString("role"))?new ImportReview((CompanionDialogActivity)a,preview):null;
      AlertDialog d=editor==null?builder(a,preview).create():NativeFlow.builder(a).setView(content(a,preview,editor)).create();d.show();NativeFlow.decorate(d);if(editor!=null)editor.attach(d);}
    catch(Exception unavailable){NativeFlow.builder(a).setMessage("Importvorschau nach dem nächsten Abgleich erneut öffnen.").setPositiveButton("Schließen",null).show();}
  }
  /** Fallback for older bundles and locally approved plans; incomplete fields stay visible. */
  static JSONObject fromPlan(JSONObject plan,String profile,boolean child,boolean approved,long expires)throws Exception {
    JSONObject c=plan.getJSONObject("content");JSONArray rows=c.getJSONArray("exercises"),out=new JSONArray();
    for(int i=0;i<rows.length();i++){
      JSONObject row=rows.getJSONObject(i);JSONArray sets=new JSONArray();int count=row.optInt("sets",0);
      for(int n=1;n<=Math.min(count,100);n++)sets.put(new JSONObject().put("number",n).put("repetitions",row.opt("repetitions")).put("duration_seconds",row.opt("duration_seconds")).put("rest_seconds",row.opt("rest_seconds")));
      out.put(new JSONObject().put("title",row.optString("title","Übungstitel nicht verfügbar")).put("phase",row.opt("phase")).put("sets",sets));
    }
    return new JSONObject().put("schema_version",1).put("name",c.getString("name")).put("version",plan.getInt("version")).put("duration_minutes",c.getInt("duration_minutes"))
        .put("profile_label",profile).put("parent_approval_required",child).put("approved",approved).put("approval_current",approved).put("expires_at_epoch",expires).put("exercises",out).put("blockers",new JSONArray().put(new JSONObject().put("code","exercise_field_unresolved")));
  }
}
