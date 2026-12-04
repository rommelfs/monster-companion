package de.monstercompanion.nativebridge;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONObject;
import org.json.JSONArray;

/** Exact-build bridge loaded by the bundled local native agent.
 * One fixed Flutter scroll action; no load, training, tap or gesture action. */
public final class NativeWeightBridge {
  private static final int SCROLL_TO_OFFSET = 1 << 23;
  private static final LinkedHashSet<String> seen = new LinkedHashSet<>();
  private static boolean busy;

  // Cache reflection metadata only; every value, identity and UI state is read fresh.
  private static final Map<Class<?>,Map<String,Field>> fields=new java.util.HashMap<>();
  private static final Map<Class<?>,Method> rectangles=new java.util.HashMap<>();
  private static Object field(Object o, String name) throws Exception {
    Class<?> type=o.getClass();Map<String,Field> known=fields.get(type);
    if(known==null){known=new java.util.HashMap<>();fields.put(type,known);}
    Field saved=known.get(name);if(saved!=null)return saved.get(o);
    for (Class<?> c=type;c!=null;c=c.getSuperclass()) {
      try {Field f=c.getDeclaredField(name);f.setAccessible(true);known.put(name,f);return f.get(o);}
      catch(NoSuchFieldException ignored){}
    }
    throw new IllegalStateException("missing_field");
  }
  private static int integer(Object o, String n) throws Exception { return ((Number)field(o,n)).intValue(); }
  private static double number(Object o, String n) throws Exception { return ((Number)field(o,n)).doubleValue(); }
  private static String text(Object o, String n) throws Exception { Object x=field(o,n); return x==null?"":(String)x; }
  private static Rect rect(Object node) throws Exception {
    Class<?> type=node.getClass();Method m=rectangles.get(type);
    if(m==null){m=type.getDeclaredMethod("getGlobalRect");m.setAccessible(true);rectangles.put(type,m);}
    return new Rect((Rect)m.invoke(node));
  }
  private static void require(boolean value, String reason) {
    if (!value) throw new IllegalStateException(reason);
  }
  private static boolean near(double a,double b,double tolerance) { return Math.abs(a-b)<=tolerance; }

  private static final class State {
    Object jni; int node; double kg,position,extent,step,min,max,minScroll,maxScroll;
    NativeWeightGeometry grid;
    double offset(double target) {
      double result=minScroll+grid.index(target)*extent;
      require(result>=minScroll-0.1&&result<=maxScroll+0.1,"offset_outside_native_range");
      return Math.max(minScroll,Math.min(maxScroll,result));
    }
  }
  private static long[] identity(Activity activity) throws Exception {
    String raw=activity.getSharedPreferences("FlutterSharedPreferences",0)
        .getString("flutter.HealthUserInfo",null);
    require(raw!=null&&raw.length()<262144,"profile_unavailable");
    long id=new JSONObject(raw).getLong("appUserId");
    require(id>0,"profile_invalid");
    String users=activity.getSharedPreferences("FlutterSharedPreferences",0).getString("flutter.users",null);
    require(users!=null&&users.length()<262144,"profile_mapping_unavailable");
    JSONArray list=new JSONArray(users);require(list.length()>0&&list.length()<=16,"profile_mapping_invalid");int matches=0,region=0;
    for(int n=0;n<list.length();n++)if(list.getJSONObject(n).getLong("appUserId")==id) {
      region=list.getJSONObject(n).getInt("serverType");require(region>0,"profile_region_invalid");matches++;
    }
    require(matches==1,"profile_mapping_not_unique");return new long[]{id,region};
  }
  private static long profile(Activity activity,int region) throws Exception {
    long[] current=identity(activity);require(current[1]==region,"profile_region_changed");return current[0];
  }
  private static State state(Activity activity,long user,int region) throws Exception {
    require(Looper.myLooper()==Looper.getMainLooper(),"wrong_thread");
    require(activity.getClass().getName().equals("com.speediance.faraday.MainActivity")&&
        !activity.isFinishing()&&!activity.isDestroyed()&&activity.hasWindowFocus(),"native_focus_missing");
    require(((android.os.PowerManager)activity.getSystemService(android.content.Context.POWER_SERVICE)).isInteractive(),"display_not_interactive");
    require(activity.getWindow().getDecorView().isShown(),"native_window_not_visible");
    require(profile(activity,region)==user,"profile_changed");
    Object jni=field(field(activity,"lastEngine"),"flutterJNI");
    require((Boolean)jni.getClass().getMethod("isAttached").invoke(jni),"engine_detached");
    Object delegate=field(jni,"accessibilityDelegate");
    require(delegate.getClass().getName().equals("io.flutter.view.AccessibilityBridge$1"),"unknown_delegate");
    Object bridge=field(delegate,"this$0");
    Map<?,?> tree=(Map<?,?>)field(bridge,"flutterSemanticsTree");
    require(!tree.isEmpty()&&tree.size()<=512,"invalid_semantics_tree");
    List<Object> nodes=new ArrayList<>(tree.values());
    int on=0,off=0;boolean free=false,kg=false,otherUnit=false;
    List<Object> wheels=new ArrayList<>();
    for(Object node:nodes) {
      String label=text(node,"label").trim();String all=label+" "+text(node,"value");
      require(!NativeWeightChecks.motorFault(all),"motor_fault_visible");
      if(label.equalsIgnoreCase("FREIES TRAINING")||label.equalsIgnoreCase("FREE LIFT"))free=true;
      if(all.toLowerCase(java.util.Locale.ROOT).matches("(?s).*\\bkg\\b.*"))kg=true;
      if(all.toLowerCase(java.util.Locale.ROOT).matches("(?s).*\\b(lb|lbs|pounds|pfund)\\b.*"))otherUnit=true;
      if(label.equalsIgnoreCase("AUSSCHALTEN")||label.equalsIgnoreCase("TURN OFF"))off++;
      if(label.equalsIgnoreCase("EINSCHALTEN")||label.equalsIgnoreCase("TURN ON")) {
        require((integer(node,"actions")&1)!=0&&!rect(node).isEmpty(),"load_off_control_disabled");on++;
      }
      if((integer(node,"actions")&SCROLL_TO_OFFSET)!=0&&integer(node,"scrollChildren")>=5)wheels.add(node);
    }
    NativeWeightChecks.scene(free,kg,otherUnit,on,off);
    require(wheels.size()==1,"weight_wheel_not_unique");
    Object wheel=wheels.get(0);Rect box=rect(wheel);
    require(box.width()>box.height()*3&&box.left>=0&&box.top>=0,"wheel_geometry_invalid");
    double density=activity.getResources().getDisplayMetrics().density;
    require(Double.isFinite(density)&&density>0,"density_invalid");
    List<?> children=(List<?>)field(wheel,"childrenInTraversalOrder");
    require(children.size()>=5&&children.size()<=128,"wheel_children_invalid");
    TreeMap<Double,Rect> values=new TreeMap<>();
    for(Object child:children) {
      String label=text(child,"label").trim();
      if(!label.matches("[0-9]{1,3}(?:[.,][05])?"))continue;
      Rect b=rect(child);
      if(b.width()<=0||b.left<box.left||b.right>box.right||b.top<box.top||b.bottom>box.bottom)continue;
      double v=Double.parseDouble(label.replace(',','.'));
      require(v>0&&v<=110&&values.put(v,b)==null,"wheel_value_invalid");
    }
    require(values.size()>=5,"wheel_values_missing");
    State s=new State();s.jni=jni;s.node=integer(wheel,"id");
    s.position=number(wheel,"scrollPosition");s.minScroll=number(wheel,"scrollExtentMin");s.maxScroll=number(wheel,"scrollExtentMax");
    require(Double.isFinite(s.position)&&Double.isFinite(s.minScroll)&&Double.isFinite(s.maxScroll)&&
        s.minScroll==0&&s.position>=0&&s.position<=s.maxScroll&&s.maxScroll>0,"wheel_range_invalid");
    Double previous=null;Rect previousBox=null;int selected=0;
    for(Map.Entry<Double,Rect> e:values.entrySet()) {
      Rect b=e.getValue();
      if(previous!=null) {
        double step=e.getKey()-previous;
        require(step==0.5||step==1,"wheel_step_invalid");
        require(Math.abs(b.left-previousBox.right)<=1&&Math.abs(b.width()-previousBox.width())<=1,"wheel_spacing_invalid");
      }
      if(b.left<box.exactCenterX()&&box.exactCenterX()<b.right) {
        s.kg=e.getKey();s.extent=b.width()/density;selected++;
      }
      previous=e.getKey();previousBox=b;
    }
    require(selected==1&&s.extent>0,"selected_weight_not_unique");
    double index=(s.position-s.minScroll)/s.extent;
    double count=(s.maxScroll-s.minScroll)/s.extent;
    require(near(index,Math.rint(index),0.02)&&near(count,Math.rint(count),0.02)&&
        Math.round(count)+1==integer(wheel,"scrollChildren"),"wheel_mapping_unverified");
    TreeMap<Integer,Double> landmarks=new TreeMap<>();
    for(Map.Entry<Double,Rect> e:values.entrySet()) {
      double location=index+(e.getValue().exactCenterX()-box.exactCenterX())/(density*s.extent);
      require(near(location,Math.rint(location),0.02),"landmark_not_aligned");
      int at=(int)Math.round(location);
      require(landmarks.put(at,e.getKey())==null,"landmark_duplicated");
    }
    s.grid=new NativeWeightGeometry(integer(wheel,"scrollChildren"),landmarks);
    s.min=s.grid.min;s.max=s.grid.max;
    require(s.grid.index(s.kg)==Math.round(index),"selected_index_unverified");
    require(s.min>0&&s.max<=110&&s.min<=s.kg&&s.kg<=s.max,"weight_range_unverified");
    return s;
  }

  public static void run(Activity activity,String options) {
    String nonce="invalid",knownProfile="";boolean reserved=false,dispatched=false;
    double knownBefore=Double.NaN,knownTarget=Double.NaN;State knownState=null;long acceptedAt=SystemClock.elapsedRealtime();
    try {
      String[] parts=options.split("\\|",-1);
      boolean mapped=parts.length==6&&(parts[0].equals("set-mapped31502")||parts[0].equals("probe-mapped31502"));
      require(mapped||(parts.length==7&&(parts[0].equals("probe-semantic31502")||parts[0].equals("set-semantic31502"))),"invalid_request");
      nonce=parts[1];require(nonce.matches("[0-9a-f]{24}"),"invalid_nonce");
      require(!seen.contains(nonce)&&!busy,"duplicate_or_busy");seen.add(nonce);
      while(seen.size()>32)seen.remove(seen.iterator().next());
      busy=true;reserved=true;
      long user;int region,base;
      if(mapped){
        NativeWeightProfiles candidates=new NativeWeightProfiles(parts[2]);long[] current=identity(activity);
        NativeWeightProfiles.Entry selected=candidates.resolve(current[0],(int)current[1]);
        user=selected.user;region=selected.region;knownProfile=selected.id;base=3;
      }else{user=Long.parseLong(parts[2]);region=Integer.parseInt(parts[3]);base=4;}
      double expected=Double.parseDouble(parts[base]),target=Double.parseDouble(parts[base+1]);knownTarget=target;
      long deadline=Long.parseLong(parts[base+2]),start=acceptedAt;
      require(user>0&&region>0&&Double.isFinite(expected)&&expected>0&&expected<=110&&
          deadline>=start&&deadline<=start+5000,"expired_or_invalid_request");
      State before=state(activity,user,region);knownBefore=before.kg;knownState=before;
      require(before.kg==expected,"expected_weight_changed");
      double offset=before.offset(target);
      if(parts[0].equals("probe-semantic31502")||parts[0].equals("probe-mapped31502")||target==expected) {
        emit(nonce,"preview",before.kg,target,before.kg,true,false,start,"",before,offset,knownProfile);busy=false;return;
      }
      ClassLoader loader=before.jni.getClass().getClassLoader();
      Class<?> codecType=Class.forName("io.flutter.plugin.common.StandardMessageCodec",false,loader);
      Object codec=codecType.getField("INSTANCE").get(null);
      ByteBuffer args=(ByteBuffer)codecType.getMethod("encodeMessage",Object.class)
          .invoke(codec,(Object)new double[]{offset,0});
      require(args!=null&&args.isDirect()&&args.position()>0,"invalid_encoded_action");
      // Re-read guards immediately before the single fixed action on the same main thread.
      State fresh=state(activity,user,region);
      require(fresh.node==before.node&&fresh.kg==expected&&near(fresh.position,before.position,0.01)&&
          near(fresh.offset(target),offset,0.01)&&SystemClock.elapsedRealtime()<=deadline,"state_changed_before_action");
      long issued=SystemClock.elapsedRealtime();
      dispatched=true;
      before.jni.getClass().getMethod("dispatchSemanticsAction",int.class,int.class,ByteBuffer.class,int.class)
          .invoke(before.jni,before.node,SCROLL_TO_OFFSET,args,args.position());
      final String id=nonce,binding=knownProfile;final State original=before;final double goal=target,position=offset;
      final long who=user,accepted=start,actionAt=issued;final int where=region;
      final Handler handler=new Handler(Looper.getMainLooper());
      handler.postDelayed(new Runnable() {
        public void run() {
          try {
            State after=state(activity,who,where);require(after.node==original.node,"wheel_replaced_after_action");
            if(after.kg==goal&&near(after.position,position,0.2)) {
              emit(id,"confirmed",original.kg,goal,after.kg,true,true,accepted,"",original,position,binding);busy=false;
            } else if(SystemClock.elapsedRealtime()-actionAt<650)handler.postDelayed(this,16);
            else { emit(id,"unconfirmed",original.kg,goal,after.kg,true,true,accepted,"no_retry",original,position,binding);busy=false; }
          } catch(Exception e) {
            emit(id,"unconfirmed",original.kg,goal,Double.NaN,false,true,accepted,e.getMessage(),original,position,binding);busy=false;
          }
        }
      },16);
    } catch(Exception e) {
      emit(nonce,dispatched?"unconfirmed":"rejected",knownBefore,knownTarget,Double.NaN,false,dispatched,
          acceptedAt,e.getMessage(),knownState,Double.NaN,knownProfile);
      if(reserved)busy=false;
    }
  }
  private static void emit(String id,String phase,double before,double target,double after,boolean off,
      boolean issued,long start,String error,State s,double offset,String profileId) {
    try {
      JSONObject j=new JSONObject();j.put("request_id",id);j.put("phase",phase);if(!profileId.isEmpty())j.put("profile_id",profileId);
      if(Double.isFinite(before))j.put("before_kg",before);
      if(Double.isFinite(target))j.put("target_kg",target);
      if(Double.isFinite(after))j.put("after_kg",after);
      j.put("load_off",off);j.put("action_issued",issued);j.put("elapsed_ms",SystemClock.elapsedRealtime()-start);
      if(error!=null&&!error.isEmpty())j.put("reason",error.matches("[a-z_]+")?error:"bridge_exception");
      if(s!=null){j.put("native_min_kg",s.min);j.put("native_max_kg",s.max);if(Double.isFinite(offset))j.put("target_scroll_offset",offset);}
      Log.i("MCNativeWeight",j.toString());
    } catch(Exception ignored) { Log.e("MCNativeWeight","result_encoding_failed"); }
  }
}
