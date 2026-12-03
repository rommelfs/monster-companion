package de.monstercompanion.app;
import org.json.*;

/** Pure constraints shared by the local adapter and its regression checks. */
final class LocalControlRules {
  static double kg(double n){if(!Double.isFinite(n)||n<=0||n>110||n*2!=Math.rint(n*2))throw new IllegalArgumentException("Zielgewicht nicht eindeutig");return n;}
  static int[] box(JSONArray a)throws Exception{
    if(a.length()!=4)throw new IllegalArgumentException("Gewichtsbereich ungültig");int[] b=new int[4];for(int i=0;i<4;i++){double n=a.getDouble(i);if(n!=Math.rint(n))throw new IllegalArgumentException("Gewichtsbereich ungültig");b[i]=(int)n;}
    if(b[0]<0||b[1]<0||b[2]>1080||b[3]>1920||b[0]>=b[2]||b[1]>=b[3])throw new IllegalArgumentException("Gewichtsbereich ungültig");return b;
  }
  static final class Plan{final int x,y,end;final double target;Plan(int x,int y,int end,double target){this.x=x;this.y=y;this.end=end;this.target=target;}}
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
