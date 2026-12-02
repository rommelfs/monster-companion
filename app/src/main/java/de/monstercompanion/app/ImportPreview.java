package de.monstercompanion.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.*;
import java.util.LinkedHashSet;
import org.json.*;

/** Read-only review, no transfer, approval, training or manufacturer action. */
final class ImportPreview {
  static int dp(Activity a,int value){return (int)(value*a.getResources().getDisplayMetrics().density);}
  static TextView text(Activity a,String value,int size,int color){
    TextView t=new TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(a,6),0,dp(a,6));return t;
  }
  static Integer number(JSONObject row,String field){return row.isNull(field)?null:row.opt(field) instanceof Number?row.optInt(field):null;}
  static LinearLayout content(Activity a,JSONObject preview)throws Exception {
    if(preview.getInt("schema_version")!=1)throw new JSONException("preview schema");
    ScrollView scroll=new ScrollView(a);LinearLayout body=new LinearLayout(a);body.setOrientation(1);body.setPadding(dp(a,20),dp(a,8),dp(a,20),dp(a,16));scroll.addView(body);
    body.addView(text(a,"Nur Vorschau · noch nicht in Speediance",17,0xff37644e));
    body.addView(text(a,preview.optString("profile_label","")+" · Version "+preview.getInt("version")+" · "+preview.getInt("duration_minutes")+" Minuten",15,0xff4c5a52));
    boolean fresh=preview.optLong("expires_at_epoch",0)>System.currentTimeMillis()/1000;
    body.addView(text(a,ImportPreviewText.approval(preview.optBoolean("parent_approval_required"),preview.optBoolean("approved"),fresh&&preview.optBoolean("approval_current")),16,0xff333d39));
    if(!fresh)body.addView(text(a,"Gespeicherte Vorschau. Die aktuellen Profilhinweise müssen vor einer Übernahme erneut abgeglichen werden.",16,0xff80552a));
    body.addView(text(a,"Gewicht, Einheit, Seitenzuordnung und Widerstandsmodus sind noch nicht bestätigt. Es werden keine Standardgewichte übernommen.",16,0xff80552a));
    JSONArray rows=preview.getJSONArray("exercises");
    if(rows.length()==0)body.addView(text(a,"Für diesen Plan sind noch keine Übungsdaten zur Importprüfung verfügbar.",17,0xff333d39));
    for(int i=0;i<rows.length()&&i<100;i++){
      JSONObject row=rows.getJSONObject(i);LinearLayout card=new LinearLayout(a);card.setOrientation(1);card.setPadding(dp(a,12),dp(a,8),dp(a,12),dp(a,10));
      GradientDrawable bg=new GradientDrawable();bg.setColor(0xffedf2ef);bg.setCornerRadius(dp(a,10));card.setBackground(bg);
      LinearLayout.LayoutParams margin=new LinearLayout.LayoutParams(-1,-2);margin.setMargins(0,dp(a,8),0,dp(a,4));body.addView(card,margin);
      card.addView(text(a,(i+1)+". "+row.optString("title","Übungstitel nicht verfügbar"),19,0xff243c30));
      card.addView(text(a,ImportPreviewText.phase(row.optString("phase","")),15,0xff526759));
      JSONArray sets=row.getJSONArray("sets");StringBuilder details=new StringBuilder();
      if(sets.length()==0)details.append("Satzanzahl und Satzvorgaben noch offen.");
      for(int n=0;n<sets.length()&&n<100;n++){
        JSONObject set=sets.getJSONObject(n);
        if(n>0)details.append("\n\n");details.append(ImportPreviewText.set(n+1,number(set,"repetitions"),number(set,"duration_seconds"),number(set,"rest_seconds")));
      }
      if(sets.length()>100)details.append("\nWeitere Sätze können hier nicht vollständig angezeigt werden. Bitte Plan prüfen.");
      card.addView(text(a,details.toString(),17,0xff333d39));
    }
    if(rows.length()>100)body.addView(text(a,"Die Übungsliste ist zu lang für eine vollständige Vorschau. Bitte Plan prüfen.",16,0xff80552a));
    LinkedHashSet<String> notices=new LinkedHashSet<>();JSONArray issues=preview.optJSONArray("blockers");
    if(issues!=null)for(int i=0;i<issues.length();i++){
      JSONObject issue=issues.getJSONObject(i);String code=issue.optString("code");
      if(code.equals("movement_excluded")||code.equals("muscle_excluded"))notices.add("Dieser Plan enthält eine ausgeschlossene Übung oder Muskelregion. Vor Verwendung überarbeiten.");
      else if(code.equals("muscle_metadata_unknown"))notices.add("Bei mindestens einer Übung sind die Muskelangaben unvollständig.");
      else if(code.equals("exercise_field_unresolved"))notices.add("Einzelne Satz-, Phasen- oder Zubehörangaben müssen noch ergänzt bzw. bestätigt werden.");
      else if(code.equals("approval_constraints_changed"))notices.add("Die Profilhinweise haben sich seit der Freigabe geändert. Bitte erneut prüfen.");
      else if(code.equals("complaint_review_required")||code.equals("complaint_processing_state_unknown")||code.equals("restriction_source_unavailable")||code.equals("sync_required"))notices.add("Die Profilhinweise müssen aktualisiert bzw. geprüft werden.");
    }
    for(String notice:notices)body.addView(text(a,notice,16,0xff80552a));
    body.addView(text(a,"Der Import ist noch nicht verfügbar. Speichern und vollständiges Rücklesen testen wir später am Gym Monster. Diese Ansicht erteilt keine Freigabe und startet kein Training.",16,0xff4c5a52));
    // Leave room for title and persistent close button, even with many exercises.
    LinearLayout frame=new LinearLayout(a);frame.setOrientation(1);
    frame.addView(scroll,new LinearLayout.LayoutParams(-1,Math.min(dp(a,520),(int)(a.getResources().getDisplayMetrics().heightPixels*.55))));
    return frame;
  }
  static void show(Activity a,JSONObject preview){
    try {new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("Importvorschau · "+preview.getString("name")).setView(content(a,preview)).setPositiveButton("Schließen",null).show();}
    catch(Exception unavailable){new AlertDialog.Builder(a).setMessage("Importvorschau nach dem nächsten Abgleich erneut öffnen.").setPositiveButton("Schließen",null).show();}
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
