package de.monstercompanion.app;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import de.monstercompanion.app.CommandParser;
import de.monstercompanion.app.TrainingControls;
import de.monstercompanion.app.WeightWheelGeometry;
import java.util.ArrayList;

/** Explicit diagnostic: one decrease action, only from visible 18 kg with load OFF.
 * No gesture injection, click, load activation, training navigation or retry.
 */
public final class WeightStepProbe extends Instrumentation {
  private boolean confirmed;
  @Override public void onCreate(Bundle args) {
    super.onCreate(args);
    confirmed=args!=null&&"18-to-17-load-off".equals(args.getString("confirmed_probe"));
    start();
  }
  static String label(AccessibilityNodeInfo n) {
    return ((n.getText()==null?"":n.getText().toString())+" "+
        (n.getContentDescription()==null?"":n.getContentDescription().toString())).trim();
  }
  static final class State implements AutoCloseable {
    final ArrayList<AccessibilityNodeInfo> nodes=new ArrayList<>();
    final ArrayList<TrainingControls.Element> elements=new ArrayList<>();
    final StringBuilder page=new StringBuilder();
    AccessibilityNodeInfo wheel,load;
    double current=Double.NaN;
    int matches;
    long deadline=SystemClock.uptimeMillis()+300;
    void walk(AccessibilityNodeInfo n,int depth) {
      if(n==null)return;
      if(depth>30||nodes.size()>=700||SystemClock.uptimeMillis()>deadline){n.recycle();throw new IllegalStateException("Incomplete UI");}
      nodes.add(n);String text=label(n);boolean visible=n.isVisibleToUser(),enabled=n.isEnabled();
      boolean click=n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
      if(visible)page.append(' ').append(text);
      elements.add(new TrainingControls.Element(text,visible,enabled,click,false,Float.NaN,Float.NaN));
      if(visible&&enabled&&n.isScrollable()&&"android.widget.HorizontalScrollView".contentEquals(n.getClassName())){
        int count=n.getChildCount();
        if(count>=5&&count<=64){
          double[] values=new double[count];int[] left=new int[count],right=new int[count];int shown=0;boolean valid=true;Rect b=new Rect();n.getBoundsInScreen(b);
          for(int i=0;i<count;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            try{
              if(child==null||!label(child).replace(',','.').matches("[0-9]+(?:\\.[0-9]+)?")){valid=false;break;}
              Rect c=new Rect();child.getBoundsInScreen(c);
              if(!child.isVisibleToUser()||c.width()<=0||c.height()<=0)continue;
              values[shown]=Double.parseDouble(label(child).replace(',','.'));left[shown]=c.left;right[shown]=c.right;shown++;
            }finally{if(child!=null)child.recycle();}
          }
          if(valid&&WeightWheelGeometry.delta(java.util.Arrays.copyOf(values,shown),java.util.Arrays.copyOf(left,shown),java.util.Arrays.copyOf(right,shown),b.left,b.right,17)!=null){
            matches++;wheel=n;for(int i=0;i<shown;i++)if(left[i]<=b.centerX()&&right[i]>=b.centerX())current=values[i];
          }
        }
      }
      for(int i=0;i<n.getChildCount();i++)walk(n.getChild(i),depth+1);
    }
    @Override public void close(){for(AccessibilityNodeInfo n:nodes)n.recycle();}
  }
  static State read(UiAutomation automation) {
    State s=new State();
    try{
      AccessibilityNodeInfo root=automation.getRootInActiveWindow();
      if(root==null)throw new IllegalStateException("No UI");
      if(!TrainingControls.PACKAGE.contentEquals(root.getPackageName())){root.recycle();throw new IllegalStateException("Speediance not focused");}
      s.walk(root,0);
      TrainingControls.Decision idle=TrainingControls.choose(TrainingControls.PACKAGE,s.page.toString(),s.elements,CommandParser.parse("Gewicht einschalten"));
      if(idle.index<0)throw new IllegalStateException("Load OFF not confirmed: "+idle.message);
      if(s.matches!=1||!Double.isFinite(s.current))throw new IllegalStateException("Numeric wheel not unique: "+s.matches);
      s.load=s.nodes.get(idle.index);return s;
    }catch(RuntimeException error){s.close();throw error;}
  }
  @Override public void onStart(){
    Bundle report=new Bundle();report.putBoolean("training_started",false);report.putBoolean("load_activated",false);boolean issued=false;
    try{
      if(!confirmed)throw new IllegalStateException("Explicit probe confirmation missing");
      UiAutomation automation=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
      try(State before=read(automation)){
        report.putDouble("before_kg",before.current);
        if(before.current!=18)throw new IllegalStateException("Expected exactly 18 kg; no action");
        if(!before.wheel.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD))throw new IllegalStateException("No semantic decrease action");
        if(!before.load.refresh()||!TrainingControls.loadLabel("load_on",label(before.load))||!before.wheel.refresh()||SystemClock.uptimeMillis()>before.deadline)throw new IllegalStateException("State changed; no action");
        issued=true;report.putBoolean("action_accepted",before.wheel.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD));
      }
      SystemClock.sleep(650);
      try(State after=read(automation)){report.putDouble("after_kg",after.current);report.putBoolean("target_confirmed",after.current==17);report.putBoolean("load_still_off",true);}
      report.putBoolean("weight_action_issued",issued);finish(-1,report);
    }catch(Throwable failure){report.putBoolean("weight_action_issued",issued);report.putString("error",failure.toString());finish(0,report);}
  }
}
