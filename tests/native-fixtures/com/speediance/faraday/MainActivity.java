package com.speediance.faraday;
/** Own test activity with only fields required by the inspected bridge. Not vendor code. */
public class MainActivity extends android.app.Activity {
 public boolean focused=true;public final Engine lastEngine=new Engine();
 @Override public boolean hasWindowFocus(){return focused;}
 public static class Engine{public final Jni flutterJNI=new Jni();}
 public static class Jni {
  public final io.flutter.view.AccessibilityBridge bridge=new io.flutter.view.AccessibilityBridge();
  public final Object accessibilityDelegate=bridge.delegate;public int actions;public Runnable beforeAction,afterAction;
  public boolean isAttached(){return true;}
  public void dispatchSemanticsAction(int id,int action,java.nio.ByteBuffer bytes,int length){
   if(beforeAction!=null)beforeAction.run();
   if(id!=4||action!=(1<<23)||length!=16)throw new AssertionError("Non-weight action");
   java.nio.ByteBuffer input=bytes.duplicate();input.flip();bridge.offset(input.getDouble());actions++;
   if(afterAction!=null)afterAction.run();
  }
 }
}
