package de.monstercompanion.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import org.json.*;

/** Family library and protected parent review. Never starts training or writes to Speediance. */
public class FamilyActivity extends CompanionDialogActivity {
  LinearLayout body;
  JSONObject bundle;
  boolean current;
  ParentStore parents;
  ParentMode parentMode;
  int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density); }
  @Override public void onCreate(Bundle state) { super.onCreate(state); }
  @Override public void onResume() {
    super.onResume();
    try {if(parents==null){parents=new ParentStore(this);parentMode=new ParentMode(this,parents);}parents.importInputs();}catch(Exception ignored){}
    if(parentMode!=null)parentMode.resume();DevicePlanning.maintain(this);render();
    if(getIntent().getBooleanExtra("open_parent_mode",false)) {
      getIntent().removeExtra("open_parent_mode");body.post(()->{if(parentMode!=null&&!isFinishing())parentMode.open();});
    }
  }
  @Override public void onPause(){if(parentMode!=null)parentMode.pause();super.onPause();}
  @Override public void onUserInteraction(){super.onUserInteraction();if(parentMode!=null)parentMode.interaction();}

  TextView text(String value, int size, int color) {
    TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
    view.setPadding(0,dp(8),0,dp(8)); return view;
  }
  void button(LinearLayout parent, String title, Runnable action) {
    Button view = new Button(this); view.setText(title); view.setAllCaps(false);
    parent.addView(view,new LinearLayout.LayoutParams(-1,dp(58))); view.setOnClickListener(v -> action.run());
  }
  void render() {
    ScrollView scroll = new ScrollView(this);body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(24),dp(20),dp(24),dp(24));
    body.setBackgroundColor(Color.rgb(17,23,29));scroll.setBackgroundColor(Color.rgb(17,23,29));
    scroll.addView(body);dialogContent("Familientraining",scroll);

    button(body,"Elternmodus öffnen",() -> {if(parentMode!=null)parentMode.open();});
    button(body,"PIN-Schutz einstellen",() -> {if(parentMode!=null)parentMode.settings();});
    try {
      File root = getExternalFilesDir(null);
      if(root == null) throw new IOException();
      File file = DevicePlanning.file(this,"family-profiles.json");
      if(!file.isFile() || file.length()>2000000) throw new IOException();
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      try(InputStream input = new FileInputStream(file)) {
        byte[] buffer = new byte[8192];int count;
        while((count=input.read(buffer))!=-1) {
          if(data.size()+count>2000000) throw new IOException();
          data.write(buffer,0,count);
        }
      }
      bundle = new JSONObject(new String(data.toByteArray(),StandardCharsets.UTF_8));
      JSONArray profiles = bundle.getJSONArray("profiles");
      if(bundle.getInt("schema_version")!=1 || profiles.length()<1 || profiles.length()>16) throw new JSONException("schema");
      long expiry = bundle.getLong("expires_at_epoch"), stamp = bundle.getLong("exported_at_epoch");
      current = expiry>System.currentTimeMillis()/1000 && stamp<=System.currentTimeMillis()/1000+300;
      String time = android.text.format.DateFormat.format("dd.MM. HH:mm",new Date(stamp*1000)).toString();
      body.addView(text("Companion-Profil wählen · Stand "+time,15,0xffaebeb8));
      body.addView(text(current ? "Speediance-Hinweise werden bei der Auswahl berücksichtigt." :
          "Die Profilhinweise müssen am verbundenen Rechner aktualisiert werden.",16,current?0xff8fe0bc:0xffe6c982));
      for(int i=0;i<profiles.length();i++) {
        JSONObject profile = profiles.getJSONObject(i);
        String role=profile.getString("role");if(!role.equals("adult")&&!role.equals("child")) throw new JSONException("role");
        button(body,profile.getString("display_name")+" · Trainingsauswahl",() -> showProfile(profile));
      }
      body.addView(text("Das Companion-Profil wird hier ausdrücklich gewählt. Die Auswahl wechselt das Speediance-Konto nicht.",14,0xffaebeb8));
    } catch(Exception error) {
      body.addView(text("Familienprofile einmal vom verbundenen Rechner übernehmen und danach diese Ansicht erneut öffnen.",18,0xffe6c982));
    }
  }
  boolean isCurrent() {
    long now=System.currentTimeMillis()/1000;
    return bundle!=null && bundle.optLong("expires_at_epoch",0)>now && bundle.optLong("exported_at_epoch",Long.MAX_VALUE)<=now+300;
  }
  void showProfile(JSONObject profile) {
    try {
      LinearLayout card = new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(20),dp(12),dp(20),dp(16));
      ScrollView scroll = new ScrollView(this);scroll.addView(card);
      boolean child=profile.getString("role").equals("child");
      boolean approvalRequired=parents==null||parents.childApprovalRequired();
      card.addView(text(child ? (approvalRequired?"Neue Trainings benötigen die Freigabe von "+bundle.optString("owner_display_name","einem Elternteil")+".":"Elternfreigabe ausgeschaltet · passende Entwürfe sind nach dem Abgleich auswählbar.") :
          "Neue Pläne werden zunächst als Entwurf geprüft.",17,0xff333d39));
      if(!child) button(card,"Neues Training zusammenstellen",()->startActivity(new android.content.Intent(this,WorkoutRequestActivity.class).putExtra("profile_id",profile.optString("profile_id",""))));
      if(!isCurrent() || !profile.optBoolean("context_ready",false)) {
        card.addView(text("Bitte die aktuellen Profilhinweise am verbundenen Rechner prüfen. Gespeicherte Pläne bleiben erhalten.",17,0xff675121));
      } else {
        JSONArray plans=new JSONArray(profile.getJSONArray("approved_plans").toString());
        JSONArray optional=profile.optJSONArray("optional_plans");
        if(child&&parents!=null&&optional!=null)for(int i=0;i<optional.length();i++){
          JSONObject plan=optional.getJSONObject(i);if(parents.optionalPlanAllowed(bundle,profile,plan))plans.put(plan);
        }
        if(child && parents!=null) {
          JSONArray local=new JSONArray();
          try {local=parents.localPlans(profile.getString("profile_id"),profile.optString("constraints_hash",""));}
          catch(Exception unavailable){card.addView(text("Lokale Gerätefreigaben bitte im Elternmodus prüfen.",16,0xff675121));}
          for(int i=0;i<local.length();i++) {
            JSONObject addition=local.getJSONObject(i);boolean present=false;
            for(int j=0;j<plans.length();j++)if(plans.getJSONObject(j).getString("plan_id").equals(addition.getString("plan_id"))) {
              if(plans.getJSONObject(j).getInt("version")<addition.getInt("version"))plans.put(j,addition);present=true;break;
            }
            if(!present)plans.put(addition);
          }
        }
        if(plans.length()==0) card.addView(text("Noch kein auswählbares Training vorhanden.",18,0xff333d39));
        for(int i=0;i<plans.length();i++) {
          JSONObject plan=plans.getJSONObject(i);
          if(!plan.optBoolean("approved",false)&&(parents==null||!parents.optionalPlanAllowed(bundle,profile,plan))) continue;
          button(card,plan.getJSONObject("content").getString("name")+(plan.optBoolean("approved")?"":" · ohne Elternfreigabe"),() -> showPlan(plan,profile));
        }
        if(!child) {
          JSONArray ideas=profile.getJSONArray("exercise_ideas");
          if(ideas.length()>0) card.addView(text("Übungsideen für einen neuen Entwurf",19,0xff333d39));
          for(int i=0;i<ideas.length();i++) card.addView(text("• "+ideas.getJSONObject(i).getString("title"),16,0xff333d39));
        }
      }
      new AlertDialog.Builder(this,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(profile.getString("display_name")).setView(scroll).setPositiveButton("Schließen",null).show();
    } catch(Exception error) { render(); }
  }
  void showPlan(JSONObject plan,JSONObject profile) {
    try {
      boolean optional=parents!=null&&parents.optionalPlanAllowed(bundle,profile,plan);
      if(!isCurrent()||(!plan.optBoolean("approved",false)&&!optional)){render();return;}
      JSONObject model=plan.optJSONObject("import_preview");
      if(model==null)model=ImportPreview.fromPlan(plan,profile.getString("display_name"),profile.getString("role").equals("child"),plan.optBoolean("approved"),bundle.optLong("expires_at_epoch",0));
      if(optional)model=new JSONObject(model.toString()).put("parent_approval_required",false).put("approval_optional",true);
      ImportPreview.show(this,model);
    } catch(Exception error) { render(); }
  }
}
