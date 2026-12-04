package io.flutter.view;
import android.graphics.Rect;
import java.util.*;
/** Own minimal test double for the inspected Flutter semantics interface. Not shipped. */
public class AccessibilityBridge {
 public final Map<Integer,Node> flutterSemanticsTree=new HashMap<>();
 public final Object delegate=new Object(){public Object owner(){return AccessibilityBridge.this;}};
 public double current=16;public boolean loadOn,fault;
 public static class Node {
  public int id,actions,scrollChildren;public String label="",value="";
  public double scrollPosition,scrollExtentMin,scrollExtentMax;
  public java.util.List<Node> childrenInTraversalOrder=new ArrayList<>();
  Rect bounds;public Rect getGlobalRect(){return bounds;}
  Node(int id,String label,Rect box){this.id=id;this.label=label;bounds=box;}
 }
 public AccessibilityBridge(){render();}
 public void render(){
  flutterSemanticsTree.clear();
  if(fault)flutterSemanticsTree.put(5,new Node(5,"Motor im gesperrten Zustand (Fehlercode 6)",new Rect(100,300,800,600)));
  flutterSemanticsTree.put(1,new Node(1,"FREIES TRAINING",new Rect(10,30,600,100)));
  flutterSemanticsTree.put(2,new Node(2,"kg",new Rect(10,100,100,140)));
  Node on=new Node(3,loadOn?"AUSSCHALTEN":"EINSCHALTEN",new Rect(100,1720,700,1830));on.actions=1;flutterSemanticsTree.put(3,on);
  Node wheel=new Node(4,"",new Rect(40,1500,1040,1700));wheel.actions=1<<23;wheel.scrollChildren=97;wheel.scrollExtentMax=9600;
  double[] grid=new double[97];grid[0]=7;int index=-1;
  for(int n=0;n<97;n++){if(n>0)grid[n]=grid[n-1]+(grid[n-1]<10?.5:1);if(grid[n]==current)index=n;}
  if(index<0)throw new IllegalArgumentException();wheel.scrollPosition=index*100;
  for(int k=-4;k<=4;k++)if(index+k>=0&&index+k<97){Node child=new Node(20+k,Double.toString(grid[index+k]),new Rect(490+k*100,1520,590+k*100,1680));wheel.childrenInTraversalOrder.add(child);flutterSemanticsTree.put(20+k,child);}
  flutterSemanticsTree.put(4,wheel);
 }
 public void offset(double offset){int index=(int)Math.round(offset/100);double value=7;for(int n=0;n<index;n++)value+=value<10?.5:1;current=value;render();}
}
