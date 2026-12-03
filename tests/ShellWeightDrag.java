package de.monstercompanion.shell;

import android.os.Process;
import android.os.SystemClock;
import android.view.InputEvent;
import android.view.InputDevice;
import android.view.MotionEvent;
import java.lang.reflect.Method;

/** Own shell runner: one short horizontal drag, stationary finish, guaranteed UP.
 * Caller must freshly validate the native weight wheel and OFF state. No root,
 * native hooks, serial writes, load clicks or training actions.
 */
public final class ShellWeightDrag {
  static Object manager;
  static Method inject;
  static void send(int action,long down,int x,int y)throws Exception {
    MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
    event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
    try {if(!Boolean.TRUE.equals(inject.invoke(manager,event,2)))throw new IllegalStateException("Input rejected");}
    finally {event.recycle();}
  }
  public static void main(String[] args)throws Exception {
    if(Process.myUid()!=2000)throw new SecurityException("Existing ADB shell only");
    if(android.os.Looper.myLooper()==null)android.os.Looper.prepare();
    Class<?> type=Class.forName("android.hardware.input.InputManager");
    manager=type.getMethod("getInstance").invoke(null);
    inject=type.getMethod("injectInputEvent",InputEvent.class,int.class);
    if(args.length==1&&args[0].equals("--check")){System.out.println("own_runner_ready uid=2000 no_input_sent");return;}
    if(args.length!=3)throw new IllegalArgumentException("Three integer coordinates required");
    int start=Integer.parseInt(args[0]),y=Integer.parseInt(args[1]),end=Integer.parseInt(args[2]);
    if(start<8||end<8||start>=1072||end>=1072||y<8||y>=1912||Math.abs(end-start)>400||start==end)throw new IllegalArgumentException("Outside bounded drag");
    long down=SystemClock.uptimeMillis();int last=start;boolean pressed=false;
    try {
      pressed=true;send(MotionEvent.ACTION_DOWN,down,start,y);
      for(int i=1;i<=36;i++){SystemClock.sleep(17);last=start+(end-start)*i/36;send(MotionEvent.ACTION_MOVE,down,last,y);}
      // Avoid fling velocity: finish with the finger still at the target.
      SystemClock.sleep(240);send(MotionEvent.ACTION_MOVE,down,end,y);SystemClock.sleep(35);
    } finally {if(pressed)send(MotionEvent.ACTION_UP,down,last,y);}
    System.out.println("own_drag_finished requires_native_readback");
  }
}
