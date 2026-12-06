package de.monstercompanion.shell;

import android.os.Process;
import android.os.SystemClock;
import android.view.InputEvent;
import android.view.InputDevice;
import android.view.MotionEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

/** Own shell runner: one horizontal drag per request, stationary finish, guaranteed UP.
 * Caller must freshly validate the native weight wheel and OFF state. No root,
 * native hooks, serial writes, load clicks or training actions.
 */
public final class ShellWeightDrag {
  public static final int MAX_DIRECT_DISTANCE_PX=900;
  public static final int EXTENDED_TICK_PX=112;
  public static final int MAX_EXTENDED_DISTANCE_PX=96*EXTENDED_TICK_PX;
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
    if(args.length==1&&args[0].equals("--session")){
      BufferedReader input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.US_ASCII));
      System.out.println("own_drag_ready");
      for(String line;(line=input.readLine())!=null;){
        if(!line.matches("(?:--fast|--direct|--extended|--guided-extended) [0-9]{1,4} [0-9]{1,4} -?[0-9]{1,5} [1-9][0-9]{0,15}"))
          throw new IllegalArgumentException("Invalid bounded drag request");
        String[] parts=line.split(" ");
        drag(java.util.Arrays.copyOf(parts,4),Long.parseLong(parts[4]));
      }
      return;
    }
    drag(args,Long.MAX_VALUE);
  }

  private static void checkDeadline(long latest){
    long now=SystemClock.elapsedRealtime();
    if(latest!=Long.MAX_VALUE&&(latest<=now||latest-now>1000))
      throw new IllegalArgumentException("Input request expired");
  }

  private static void drag(String[] args,long latest)throws Exception{
    boolean fast=args.length==4&&args[0].equals("--fast");
    boolean direct=args.length==4&&args[0].equals("--direct");
    boolean guided=latest!=Long.MAX_VALUE&&args.length==4&&args[0].equals("--guided-extended");
    boolean extended=guided||(latest!=Long.MAX_VALUE&&args.length==4&&args[0].equals("--extended"));
    if(args.length!=3&&!fast&&!direct&&!extended)throw new IllegalArgumentException("Three integer coordinates required");
    int i=fast||direct||extended?1:0;
    int start=Integer.parseInt(args[i]),y=Integer.parseInt(args[i+1]),end=Integer.parseInt(args[i+2]);
    int distance=Math.abs(end-start);
    int maximum=direct?MAX_DIRECT_DISTANCE_PX:fast?150:400;
    int minimum=direct?151:fast?35:1;
    boolean allowedEnd=extended?distance>=EXTENDED_TICK_PX&&distance<=MAX_EXTENDED_DISTANCE_PX&&distance%EXTENDED_TICK_PX==0
        :end>=8&&end<1072&&distance<=maximum&&distance>=minimum;
    if(start<8||start>=1072||y<8||y>=1912||!allowedEnd)
      throw new IllegalArgumentException("Outside bounded drag");
    if(guided&&(start!=540||y<=1450||y>=1780))
      throw new IllegalArgumentException("Unverified guided wheel position");
    // Keep the measured start and stationary release. The guided wheel accepts
    // larger consecutive moves in the middle of the same captured touch.
    int step=guided?96:48;
    int frames=extended?Math.max(guided?24:36,2+(distance-48+step-1)/step):fast?14:36;
    checkDeadline(latest);
    int initialOffset=Integer.signum(end-start)*48;
    long finishBy=SystemClock.elapsedRealtime()+frames*30L+750;
    long down=SystemClock.uptimeMillis();int last=start;boolean pressed=false;
    try {
      pressed=true;send(MotionEvent.ACTION_DOWN,down,start,y);
      for(int frame=1;frame<=frames;frame++){
        SystemClock.sleep(17);
        if(SystemClock.elapsedRealtime()>=finishBy)throw new IllegalStateException("Drag did not finish in time");
        // Start at the same pace as the previously measured short drag.
        int offset=extended?(frame<=2?initialOffset*frame/2:initialOffset+(end-start-initialOffset)*(frame-2)/(frames-2))
            :(end-start)*frame/frames;
        last=start+offset;
        send(MotionEvent.ACTION_MOVE,down,last,y);
      }
      // Avoid fling velocity: finish with the finger still at the target.
      SystemClock.sleep(fast?180:240);send(MotionEvent.ACTION_MOVE,down,end,y);SystemClock.sleep(fast?25:35);
    } finally {if(pressed)send(MotionEvent.ACTION_UP,down,last,y);}
    System.out.println("own_drag_finished requires_native_readback");
  }
}
