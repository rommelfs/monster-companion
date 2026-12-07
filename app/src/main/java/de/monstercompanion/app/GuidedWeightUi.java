package de.monstercompanion.app;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Visible slot identity and weight-wheel geometry for the guided workout. */
final class GuidedWeightUi {
  static final String PER_SIDE="per_side", COMBINED="combined";
  private static final Pattern ACTIVE_SET=Pattern.compile("(?iu)^([^\\r\\n]+)\\s*\\R\\s*([1-9]\\d?)\\s*/\\s*([1-9]\\d?)\\s+(?:Sätze|sets?)$");
  private static final Pattern ROW=Pattern.compile("(?iu)^([1-9]\\d?)\\.\\s*\\R\\s*(\\d{1,3}(?:[.,]\\d)?)\\s*kg\\s*\\R\\s*[×x]\\s*\\d{1,3}/\\d{1,3}\\s*(?:wiederholung\\(en\\)|reps?|repetitions?)$");
  private static final Pattern EXERCISE_CARD=Pattern.compile(
      "(?iu)^([^\\r\\n]+)\\R(?:[^\\r\\n]+\\R){1,3}\\s*\\d{1,2}\\s*\\R\\s*/\\s*([1-9]\\d?)\\s*\\R\\s*(?:Sätze|sets?)$");

  static JSONObject active(List<TrainingControls.Element> elements) throws Exception {
    JSONObject slot=activeSet(elements);
    if(slot==null)return null;
    String side=null;
    for(TrainingControls.Element element:elements){
      if(!element.visible)continue;
      for(String line:element.label.split("\\R")){
        String normalized=CommandParser.normalize(line);
        String observed=null;
        if(normalized.equals("einseitiges gewicht (kg)")||normalized.equals("unilateral weight (kg)")||normalized.equals("single-sided weight (kg)"))
          observed=PER_SIDE;
        else if(normalized.equals("beidseitiges gewicht (kg)")||normalized.equals("bilateral weight (kg)"))
          observed=COMBINED;
        else if(normalized.contains("gewicht (lb")||normalized.contains("weight (lb"))return null;
        if(observed!=null){
          if(side!=null)return null;
          side=observed;
        }
      }
    }
    return side==null?null:slot.put("side",side);
  }

  static JSONObject activeSet(List<TrainingControls.Element> elements) throws Exception {
    JSONObject slot=null;
    for(TrainingControls.Element element:elements){
      if(!element.visible)continue;
      Matcher set=ACTIVE_SET.matcher(element.label);
      if(!set.matches())continue;
      int index=Integer.parseInt(set.group(2)),count=Integer.parseInt(set.group(3));
      if(slot!=null||index>count)return null;
      slot=new JSONObject().put("exercise",set.group(1).trim()).put("set",index).put("set_count",count);
    }
    return slot;
  }

  static boolean sameSet(JSONObject a,JSONObject b){
    return a!=null&&b!=null&&a.optString("exercise").equals(b.optString("exercise"))
        &&a.optInt("set",0)==b.optInt("set",-1)&&a.optInt("set_count",0)==b.optInt("set_count",-1);
  }

  static boolean sameSlot(JSONObject a,JSONObject b){
    return sameSet(a,b)&&a.optString("side").equals(b.optString("side"))
        &&a.optInt("window_id",0)==b.optInt("window_id",-1);
  }

  static boolean hasSetRows(List<TrainingControls.Element> elements) {
    return elements.stream().anyMatch(element -> element.visible && ROW.matcher(element.label).matches());
  }

  static Matcher exerciseCard(String label) {
    return EXERCISE_CARD.matcher(label);
  }

  static boolean firstSetRow(String label) {
    Matcher match=ROW.matcher(label);
    return match.matches()&&match.group(1).equals("1");
  }

  static double maximumKg(String side) {
    if(PER_SIDE.equals(side))return 50;
    if(COMBINED.equals(side))return 100;
    throw new IllegalArgumentException("Seitenbezug des Satzgewichts nicht bestätigt");
  }

  static void requireLoadActivation(JSONObject state,JSONObject slot,double storedKg) throws Exception{
    if(!state.optBoolean("load_off")||!sameSlot(slot,state.optJSONObject("guided"))
        ||storedKg!=state.getDouble("current_kg"))
      throw new IllegalArgumentException("Riverpod-Satzgewicht, Übung oder Last aus nicht bestätigt");
    String side=slot.getString("side");
    if(storedKg<(PER_SIDE.equals(side)?3.5:7)||storedKg>maximumKg(side))
      throw new IllegalArgumentException("Satzgewicht außerhalb des bekannten Wählerrasters");
    LocalControlRules.tickIndex(storedKg);
  }

  static LocalControlRules.Plan gesture(JSONObject state,double kg,double target) throws Exception {
    if(state.getDouble("current_kg")!=kg)throw new IllegalArgumentException("Geführtes Gewichtsraster nicht bestätigt");
    String side=state.getJSONObject("guided").getString("side");
    double maximum=maximumKg(side), minimum=PER_SIDE.equals(side)?3.5:7;
    if(target<minimum||target>maximum||kg<minimum||kg>maximum)
      throw new IllegalArgumentException("Gewicht liegt außerhalb des geführten Wählerrasters");
    JSONArray bounds=state.getJSONArray("bounds"),values=state.getJSONArray("values");
    int left=bounds.getInt(0),top=bounds.getInt(1),right=bounds.getInt(2),bottom=bounds.getInt(3);
    if(left!=36||right!=1044||top<1450||bottom>1780||top>=bottom)
      throw new IllegalArgumentException("Geführter Gewichtswähler hat ein unbekanntes Layout");
    int center=(left+right)/2,y=(top+bottom)/2,pitch=112,currentIndex=-1;
    for(int i=0;i<values.length();i++){
      JSONArray row=values.getJSONArray(i);
      if(row.getDouble(0)!=kg)continue;
      if(currentIndex>=0||!fullTick(row.getJSONArray(1),center,pitch,top,bottom))
        throw new IllegalArgumentException("Aktuelles Gewicht liegt nicht eindeutig mittig");
      currentIndex=i;
    }
    if(currentIndex<0)throw new IllegalArgumentException("Aktuelles Gewicht fehlt im geführten Wähler");
    int currentTick=LocalControlRules.tickIndex(kg),targetTick=LocalControlRules.tickIndex(target);
    int direction=Integer.signum(targetTick-currentTick);
    LocalControlRules.Plan plan=null;
    for(int count=1;count<=Math.abs(targetTick-currentTick);count++){
      int ticks=direction*count,index=currentIndex+ticks,end=center-ticks*pitch;
      if(index<0||index>=values.length()||end<=left||end>=right)break;
      JSONArray row=values.getJSONArray(index);
      double weight=row.getDouble(0);
      if(!fullTick(row.getJSONArray(1),center+ticks*pitch,pitch,top,bottom)
          ||LocalControlRules.tickIndex(weight)!=currentTick+ticks)break;
      plan=new LocalControlRules.Plan(center,y,end,weight,false);
    }
    if(plan==null)throw new IllegalArgumentException("Der nächste Gewichtsschritt ist im geführten Wähler nicht eindeutig sichtbar");
    if(plan.target==target)return plan;
    return LocalControlRules.extendWeightGesture(values,right-left,pitch,center,y,minimum,maximum,kg,target,plan);
  }

  private static boolean fullTick(JSONArray box,int center,int pitch,int top,int bottom)throws Exception{
    return box.getInt(0)==center-pitch/2&&box.getInt(2)==center+pitch/2
        &&box.getInt(1)>=top&&box.getInt(3)<=bottom&&box.getInt(1)<box.getInt(3);
  }
}
