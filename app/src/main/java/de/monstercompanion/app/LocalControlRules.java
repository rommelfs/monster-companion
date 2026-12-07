package de.monstercompanion.app;
import de.monstercompanion.shell.ShellWeightDrag;
import org.json.*;

/** Pure constraints shared by the local adapter and its regression checks. */
final class LocalControlRules {
  static void requireWeightWindow(JSONObject state,int window){
    if(!state.optBoolean("standard_main_ready")||!state.optBoolean("load_off")
        ||state.optInt("window_id",-1)!=window||window<0)
      throw new IllegalArgumentException("Standardmodus oder Last aus nicht bestätigt · keine Änderung");
  }

  static void requireLoadActivationWeight(JSONObject state,int window,double storedKg)throws Exception{
    requireWeightWindow(state,window);
    if(storedKg<7||storedKg>100)throw new IllegalArgumentException("Hauptgewicht außerhalb des geprüften Bereichs");
    tickIndex(storedKg);
    plan(state,storedKg,storedKg);
  }

  static int tickIndex(double weight){
    kg(weight);
    if(weight>10&&weight!=Math.rint(weight))
      throw new IllegalArgumentException("Ziel oder Ausgangswert liegt außerhalb des Gewichtsrasters");
    return (int)(weight<=10?2*weight:weight+10);
  }

  private static double weightAtTick(int tick){
    return tick<=20?tick/2.0:tick-10;
  }

  static Plan nextGesture(JSONObject state,int window,double current,double target)throws Exception{
    Plan stationary=directGesture(state,window,current,current);
    int currentTick=tickIndex(current);
    int remaining=tickIndex(target)-currentTick;
    if(remaining==0)return stationary;

    JSONArray rows=state.getJSONArray("values");
    JSONArray first=rows.getJSONArray(0), last=rows.getJSONArray(rows.length()-1);
    int[] area=box(state.getJSONArray("bounds"));
    if((target<first.getDouble(0)&&box(first.getJSONArray(1))[0]>area[0])
        ||(target>last.getDouble(0)&&box(last.getJSONArray(1))[2]<area[2]))
      throw new IllegalArgumentException("Zielgewicht liegt außerhalb des sichtbaren Wählerbereichs");
    int pitch=selectedPitch(rows,current);
    int direction=Integer.signum(remaining);
    for(int count=Math.min(Math.abs(remaining),ShellWeightDrag.MAX_DIRECT_DISTANCE_PX/pitch);count>0;count--){
      double next=weightAtTick(currentTick+direction*count);
      try{
        return directGesture(state,window,current,next);
      }catch(IllegalArgumentException unclear){
        if(count==1)throw unclear;
      }
    }
    throw new IllegalArgumentException("Nächste Wischgeste passt nicht in den Gewichtswähler");
  }

  private static int selectedPitch(JSONArray rows,double current)throws Exception{
    for(int i=0;i<rows.length();i++){
      JSONArray row=rows.getJSONArray(i);
      if(row.getDouble(0)==current){
        int[] selected=box(row.getJSONArray(1));
        return selected[2]-selected[0];
      }
    }
    throw new IllegalArgumentException("Ausgewählter Gewichtsschritt nicht eindeutig");
  }

  static Plan weightGesture(JSONObject state,int window,double current,double target)throws Exception{
    Plan next=nextGesture(state,window,current,target);
    if(next.target==target)return next;
    Plan stationary=directGesture(state,window,current,current);
    JSONArray rows=state.getJSONArray("values");
    int pitch=selectedPitch(rows,current);
    int[] area=box(state.getJSONArray("bounds"));
    return extendWeightGesture(rows,area[2]-area[0],pitch,stationary.x,stationary.y,7,100,current,target,next);
  }

  static Plan extendWeightGesture(JSONArray rows,int width,int pitch,int center,int y,
      double minimum,double maximum,double current,double target,Plan next)throws Exception{
    // The full-scroll model is tied to the measured layout and mixed raster.
    // Other layouts keep the verified, bounded step path.
    if(pitch!=ShellWeightDrag.EXTENDED_TICK_PX||width!=9*pitch||rows.length()<5||current<minimum||current>maximum)return next;
    int currentTick=tickIndex(current);
    for(int i=0;i<rows.length();i++){
      JSONArray row=rows.getJSONArray(i);
      double weight=row.getDouble(0);
      int[] bounds=box(row.getJSONArray(1));
      if(weight<minimum||weight>maximum||bounds[2]-bounds[0]!=pitch
          ||(bounds[0]+bounds[2])/2!=center+(tickIndex(weight)-currentTick)*pitch)return next;
    }
    if(target<minimum||target>maximum)throw new IllegalArgumentException("Zielgewicht liegt außerhalb des bekannten Wählerrasters");
    int distance=(tickIndex(target)-currentTick)*pitch;
    if(Math.abs(distance)>ShellWeightDrag.MAX_EXTENDED_DISTANCE_PX)return next;
    return new Plan(center,y,center-distance,target,true);
  }

  static Plan directGesture(JSONObject state,int window,double current,double target)throws Exception{
    requireWeightWindow(state,window);
    int currentTick=tickIndex(current);
    int ticks=tickIndex(target)-currentTick;
    Plan stationary=plan(state,current,current);
    if(stationary.x!=stationary.end)throw new IllegalArgumentException("Gewichtswähler steht nicht mittig");
    if(ticks==0)return stationary;
    JSONArray rows=state.getJSONArray("values");
    int[] area=box(state.getJSONArray("bounds"));
    int pitch=selectedPitch(rows,current);
    int distance=ticks*pitch;
    int length=Math.abs(distance);
    int start=length<=150?stationary.x:stationary.x+distance/2;
    int end=start-distance;
    if(length<35||length>ShellWeightDrag.MAX_DIRECT_DISTANCE_PX
        ||Math.min(start,end)<=area[0]+8||Math.max(start,end)>=area[2]-8)
      throw new IllegalArgumentException("Gewichtsänderung passt nicht in eine direkte Wischgeste");

    int matchingTicks=0;
    double furthest=current;
    for(int i=0;i<rows.length();i++){
      JSONArray row=rows.getJSONArray(i);
      double value=row.getDouble(0);
      if(value==current||value<Math.min(current,target)||value>Math.max(current,target))continue;
      int offset=tickIndex(value)-currentTick;
      int[] bounds=box(row.getJSONArray(1));
      if(bounds[2]-bounds[0]!=pitch||(bounds[0]+bounds[2])/2!=stationary.x+offset*pitch)
        throw new IllegalArgumentException("Gewichtsraster nicht eindeutig");
      matchingTicks++;
      if(Math.abs(value-current)>Math.abs(furthest-current))furthest=value;
    }
    int observedDistance=Math.abs(tickIndex(furthest)-currentTick);
    int unseen=Math.abs(ticks)-matchingTicks;
    // Extrapolate farther only when four measured ticks use one spacing
    // throughout the stroke. An unobserved change at 10 kg is never skipped.
    boolean sameGrid=(furthest<10&&target<=10)||(furthest>10&&target>=10);
    boolean oneSpacing=(current<=10&&target<=10)||(current>=10&&target>=10);
    int maxUnseen=matchingTicks>=4&&oneSpacing?4:2;
    if(observedDistance!=matchingTicks||unseen<0||(unseen>0&&(!sameGrid||matchingTicks<3||unseen>maxUnseen)))
      throw new IllegalArgumentException("Ziel im Gewichtsraster nicht eindeutig");
    return new Plan(start,stationary.y,end,target);
  }

  static boolean allowedReadback(double value,double before,double target){
    return Double.isFinite(value)&&Math.min(before,target)<=value&&value<=Math.max(before,target)
        &&value*2==Math.rint(value*2)&&(value<=10||value==Math.rint(value));
  }
  static double kg(double n){if(!Double.isFinite(n)||n<=0||n>110||n*2!=Math.rint(n*2))throw new IllegalArgumentException("Zielgewicht nicht eindeutig");return n;}
  static int[] box(JSONArray a)throws Exception{
    if(a.length()!=4)throw new IllegalArgumentException("Gewichtsbereich ungültig");int[] b=new int[4];for(int i=0;i<4;i++){double n=a.getDouble(i);if(n!=Math.rint(n))throw new IllegalArgumentException("Gewichtsbereich ungültig");b[i]=(int)n;}
    if(b[0]<0||b[1]<0||b[2]>1080||b[3]>1920||b[0]>=b[2]||b[1]>=b[3])throw new IllegalArgumentException("Gewichtsbereich ungültig");return b;
  }
  static final class Plan{
    final int x,y,end;
    final double target;
    final boolean extended;
    Plan(int x,int y,int end,double target){this(x,y,end,target,false);}
    Plan(int x,int y,int end,double target,boolean extended){
      this.x=x;this.y=y;this.end=end;this.target=target;this.extended=extended;
    }
  }
  static Plan plan(JSONObject s,double expected,double target)throws Exception{
    kg(expected);kg(target);
    if(!"com.speediance.faraday".equals(s.optString("package"))||!s.optBoolean("load_off")||!"kg".equals(s.optString("unit"))||s.has("error"))throw new IllegalArgumentException("Last aus und kg-Anzeige nicht bestätigt · keine Änderung");
    if(s.getDouble("current_kg")!=expected)throw new IllegalArgumentException("Gewicht wurde zwischenzeitlich geändert · keine Änderung");
    int[] area=box(s.getJSONArray("bounds"));JSONArray rows=s.getJSONArray("values");if(rows.length()<5||rows.length()>64)throw new IllegalArgumentException("Gewichtswähler nicht eindeutig");
    double previous=-1,selected=-1;int end=-1,matches=0,center=(area[0]+area[2])/2,targetCenter=0;boolean found=false;
    for(int i=0;i<rows.length();i++){
      JSONArray row=rows.getJSONArray(i);if(row.length()!=2)throw new IllegalArgumentException("Gewichtswähler ungültig");double value=kg(row.getDouble(0));int[] b=box(row.getJSONArray(1));
      if(b[0]<area[0]||b[2]>area[2]||b[1]<area[1]||b[3]>area[3]||b[0]<end||(previous>=0&&value-previous!=.5&&value-previous!=1))throw new IllegalArgumentException("Gewichtswähler ungültig");
      if(b[0]<center&&center<b[2]){if(found)throw new IllegalArgumentException("Gewichtswähler nicht eindeutig");found=true;selected=value;}
      if(value==target){matches++;targetCenter=(b[0]+b[2])/2;}previous=value;end=b[2];
    }
    if(!found||selected!=expected||matches!=1)throw new IllegalArgumentException("Zielgewicht nicht eindeutig sichtbar · keine Änderung");
    int stop=center+center-targetCenter;if(!(area[0]+8<stop&&stop<area[2]-8)||Math.abs(stop-center)>400)throw new IllegalArgumentException("Zielgewicht außerhalb des sicheren sichtbaren Bereichs");
    return new Plan(center,(area[1]+area[3])/2,stop,target);
  }
  static boolean sameProfile(JSONObject a,JSONObject b){return a.optInt("server_type",-1)>0&&a.optLong("app_user_id",-1)>0&&a.optString("profile_id").length()>0&&a.optInt("server_type")==b.optInt("server_type",-2)&&a.optLong("app_user_id")==b.optLong("app_user_id",-2)&&a.optString("profile_id").equals(b.optString("profile_id"));}
}
