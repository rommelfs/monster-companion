package de.monstercompanion.nativebridge;
import java.util.Map;
import java.util.TreeMap;

public final class NativeWeightGeometryTest {
  static int checks;
  static void equal(double actual,double expected){checks++;if(actual!=expected)throw new AssertionError(actual+" != "+expected);}
  static void rejects(Runnable action){checks++;try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("unsafe mapping accepted");}
  static Map<Integer,Double> middle(){Map<Integer,Double> v=new TreeMap<>();for(int n=12;n<=20;n++)v.put(n,(double)n+4);return v;}
  static Map<Integer,Double> edge(){Map<Integer,Double> v=new TreeMap<>();for(int n=0;n<=6;n++)v.put(n,7+n*.5);v.put(7,11.0);return v;}
  public static void main(String[] args) {
    NativeWeightGeometry m=new NativeWeightGeometry(97,middle());
    equal(m.index(34),30);equal(m.index(19),15);equal(m.min,7);equal(m.max,100);
    // Regression: a uniform extrapolation wrongly requested index 2 for 6 kg;
    // the real device showed 8 kg. This must now reject before dispatch.
    rejects(()->m.index(6));rejects(()->m.index(8));
    NativeWeightGeometry e=new NativeWeightGeometry(97,edge());
    equal(e.index(7),0);equal(e.index(8),2);equal(e.index(9.5),5);equal(e.index(10),6);equal(e.index(34),30);
    rejects(()->e.index(6));rejects(()->e.index(34.5));rejects(()->e.index(111));rejects(()->e.index(Double.NaN));
    Map<Integer,Double> broken=edge();broken.put(4,9.25);rejects(()->new NativeWeightGeometry(97,broken));
    Map<Integer,Double> outside=edge();outside.put(-1,6.5);rejects(()->new NativeWeightGeometry(97,outside));
    rejects(()->new NativeWeightGeometry(500,edge()));
    // A genuinely uniform low range remains supported, including 6 -> 34.
    Map<Integer,Double> low=new TreeMap<>();for(int n=0;n<=8;n++)low.put(n,(double)n+4);
    NativeWeightGeometry uniform=new NativeWeightGeometry(97,low);equal(uniform.index(6),2);equal(uniform.index(34),30);
    NativeWeightChecks.scene(true,true,false,1,0);checks++;
    rejects(()->NativeWeightChecks.scene(true,true,false,1,1));
    rejects(()->NativeWeightChecks.scene(true,true,false,0,1));
    rejects(()->NativeWeightChecks.scene(true,true,false,2,0));
    rejects(()->NativeWeightChecks.scene(true,true,true,1,0));
    rejects(()->NativeWeightChecks.scene(true,false,false,1,0));
    rejects(()->NativeWeightChecks.scene(false,true,false,1,0));
    System.out.println("Native weight geometry: "+checks+" checks passed");
  }
}
