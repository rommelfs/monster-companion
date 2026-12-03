package de.monstercompanion.app;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

/** Local, reversible graphical focus selection; no generation, import or training actions. */
final class MusclePicker {
  final WorkoutRequestActivity activity;final String account;final JSONArray rows;final Set<Integer> destination;
  final LinkedHashSet<Integer> chosen=new LinkedHashSet<>(),blocked=new LinkedHashSet<>(),available=new LinkedHashSet<>();
  final LinkedHashMap<Integer,Button> alternatives=new LinkedHashMap<>();final HashMap<Integer,JSONObject> byId=new HashMap<>();
  MuscleLoadView graphic;TextView summary,detail;AlertDialog dialog;Button apply;LinearLayout footer;
  MusclePicker(WorkoutRequestActivity a,String profile,JSONArray items,JSONObject freshness,MuscleLoadView.Library library,Set<Integer> result){
    activity=a;account=profile;rows=items==null?new JSONArray():items;destination=result;chosen.addAll(result);
    for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;int id=row.optInt("muscle_config_id");if(id<=0)continue;byId.put(id,row);available.add(id);if(row.optBoolean("excluded"))blocked.add(id);}
    chosen.retainAll(available);chosen.removeAll(blocked);
    graphic=new MuscleLoadView(a);graphic.library=library;graphic.update(freshness);graphic.selection(chosen,blocked,available,this::toggle);graphic.setContentDescription("Muskelgruppen durch Tippen auf Vorderseite und Rückseite auswählen. Alternative Auswahl in der Liste darunter.");
  }
  int dp(int n){return NativeFlow.dp(activity,n);}
  void toggle(int id){JSONObject row=byId.get(id);if(row==null)return;
    if(blocked.contains(id)){detail.setText(row.optString("name")+" · im Profil ausgeschlossen");detail.setTextColor(NativeFlow.WARNING);return;}
    if(!chosen.remove(id))chosen.add(id);
    detail.setText(row.optString("name")+" · "+row.optString("label_de","Nicht verfügbar")+(chosen.contains(id)?" · ausgewählt":" · abgewählt"));detail.setTextColor(statusColor(row));refresh();graphic.announceForAccessibility(detail.getText());
  }
  int statusColor(JSONObject row){String state=row.optString("state");return state.equals("ready")?0xff68c6aa:state.equals("recovering")?0xffe6c45a:state.equals("overload")?0xffe48276:NativeFlow.MUTED;}
  void refresh(){summary.setText(chosen.isEmpty()?"Keine Auswahl · Trainingsart verwenden":chosen.size()+" Muskelgruppen ausgewählt");for(int id:alternatives.keySet())NativeFlow.choice(alternatives.get(id),chosen.contains(id),false);graphic.invalidate();}
  void show(){
    LinearLayout root=NativeFlow.column(activity);root.setPadding(dp(18),dp(10),dp(18),dp(14));root.setBackground(NativeFlow.background(activity,NativeFlow.PANEL,24));root.setClipToOutline(true);
    LinearLayout header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);header.addView(NativeFlow.heading(activity,"Muskelgruppen",22),new LinearLayout.LayoutParams(0,-2,1));
    Button close=NativeFlow.button(activity,"×",false,()->dialog.dismiss());close.setContentDescription("Muskelwahl schließen");close.setTextSize(24);header.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(header);
    LinearLayout body=NativeFlow.column(activity);body.addView(NativeFlow.text(activity,"Tippe die Muskeln vorne oder hinten an.",14,NativeFlow.MUTED));
    LinearLayout sides=new LinearLayout(activity);for(String label:new String[]{"Vorne","Hinten"}){TextView caption=NativeFlow.text(activity,label,12,NativeFlow.MUTED);caption.setGravity(Gravity.CENTER);sides.addView(caption,new LinearLayout.LayoutParams(0,dp(26),1));}body.addView(sides);
    body.addView(graphic,new LinearLayout.LayoutParams(-1,Math.min(dp(420),(int)(activity.getResources().getDisplayMetrics().heightPixels*.36))));
    if(graphic.library==null)body.addView(NativeFlow.text(activity,"Körpergrafik nicht verfügbar · bitte die Liste verwenden.",13,NativeFlow.WARNING));
    LinearLayout legend=new LinearLayout(activity);String[] labels={"Bereit","Erholung","Überlastung"};int[] colors={0xff68c6aa,0xffe6c45a,0xffe48276};for(int i=0;i<3;i++){TextView t=NativeFlow.text(activity,"● "+labels[i],12,colors[i]);t.setGravity(Gravity.CENTER);legend.addView(t,new LinearLayout.LayoutParams(0,dp(30),1));}body.addView(legend);
    body.addView(NativeFlow.text(activity,"Weiß umrandet: ausgewählt · grau gesperrt: ausgeschlossen",12,NativeFlow.MUTED));
    body.addView(NativeFlow.text(activity,"Speediance-Status · Messzeitpunkt unbekannt",12,NativeFlow.MUTED));NativeFlow.gap(body,8);
    LinearLayout list=NativeFlow.column(activity);for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;int id=row.optInt("muscle_config_id");if(!available.contains(id))continue;
      Button item=NativeFlow.button(activity,row.optString("name","Muskel "+id)+" · "+row.optString("label_de","Nicht verfügbar")+(blocked.contains(id)?" · ausgeschlossen":""),false,()->toggle(id));item.setTextSize(13);item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);item.setEnabled(!blocked.contains(id));item.setAlpha(blocked.contains(id)?.45f:1f);alternatives.put(id,item);list.addView(item,new LinearLayout.LayoutParams(-1,-2));NativeFlow.gap(list,4);
    }
    body.addView(ImportPreview.disclosure(activity,"Alle Muskelgruppen · Liste",list));
    ScrollView scroll=new ScrollView(activity);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    footer=NativeFlow.column(activity);footer.setPadding(0,dp(8),0,0);NativeFlow.rule(footer);NativeFlow.gap(footer,6);
    LinearLayout selectionRow=new LinearLayout(activity);selectionRow.setGravity(Gravity.CENTER_VERTICAL);summary=NativeFlow.heading(activity,"",14);selectionRow.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
    Button reset=NativeFlow.button(activity,"Zurücksetzen",false,()->{chosen.clear();detail.setText("Auswahl zurückgesetzt");refresh();});reset.setBackgroundColor(Color.TRANSPARENT);reset.setTextSize(13);selectionRow.addView(reset,new LinearLayout.LayoutParams(-2,-2));footer.addView(selectionRow);
    detail=NativeFlow.text(activity,"Optionaler Fokus · Profilausschlüsse bleiben wirksam",12,NativeFlow.MUTED);detail.setMaxLines(2);detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);footer.addView(detail);NativeFlow.gap(footer,8);
    apply=NativeFlow.button(activity,"Auswahl übernehmen",true,()->{JSONObject active=activity.activeStore.current();if(active==null||!account.equals(active.optString("profile_id"))){detail.setText("Angemeldetes Profil bitte erneut bestätigen lassen.");return;}destination.clear();destination.addAll(chosen);activity.muscleSelectionCaption();dialog.dismiss();});footer.addView(apply,new LinearLayout.LayoutParams(-1,-2));root.addView(footer);
    dialog=NativeFlow.builder(activity).setView(root).create();dialog.show();dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);dialog.getWindow().setDimAmount(.75f);android.util.DisplayMetrics m=activity.getResources().getDisplayMetrics();dialog.getWindow().setLayout(Math.min(dp(640),(int)(m.widthPixels*.90)),Math.min(dp(820),(int)(m.heightPixels*.78)));refresh();
  }
}
