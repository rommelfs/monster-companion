package de.monstercompanion.localprobe;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;
import org.json.*;

/** Finite feasibility probe, separate ordinary app UID. No UiAutomation privileges,
 * input events, weights, load controls, tokens or native method invocation.
 * Optional rotation is always restored in finally. No arbitrary command argument.
 */
public final class LocalAdapterProbe extends Instrumentation {
  Bundle args;
  public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
  static int word(String s){return ByteBuffer.wrap(s.getBytes(StandardCharsets.US_ASCII)).order(ByteOrder.LITTLE_ENDIAN).getInt();}
  static final class Packet {
    int command,a,b;byte[] data;
  }
  static final class Adb implements Closeable {
    final Socket socket=new Socket();final DataInputStream in;final OutputStream out;
    int remote;
    Adb()throws Exception {
      socket.connect(new InetSocketAddress("127.0.0.1",5555),2000);socket.setSoTimeout(3000);socket.setTcpNoDelay(true);
      in=new DataInputStream(socket.getInputStream());out=socket.getOutputStream();
      send("CNXN",0x01000000,4096,"host::monster-local-probe\0".getBytes(StandardCharsets.UTF_8));
      Packet p=read();if(p.command!=word("CNXN")){close();throw new IOException(p.command==word("AUTH")?"local_adb_requires_authorization":"unexpected_adb_handshake");}
    }
    void send(String name,int a,int b,byte[] data)throws Exception {
      int c=word(name),sum=0;for(byte v:data)sum+=v&255;
      out.write(ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putInt(c).putInt(a).putInt(b).putInt(data.length).putInt(sum).putInt(c^0xffffffff).array());out.write(data);out.flush();
    }
    Packet read()throws Exception {
      byte[] header=new byte[24];in.readFully(header);ByteBuffer b=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
      Packet p=new Packet();p.command=b.getInt();p.a=b.getInt();p.b=b.getInt();int n=b.getInt(),checksum=b.getInt(),magic=b.getInt();
      if(n<0||n>65536||magic!=(p.command^0xffffffff))throw new IOException("invalid_adb_frame");
      p.data=new byte[n];in.readFully(p.data);int sum=0;for(byte v:p.data)sum+=v&255;
      if(checksum!=0&&checksum!=sum)throw new IOException("invalid_adb_checksum");return p;
    }
    void open(String service)throws Exception {
      send("OPEN",1,0,(service+"\0").getBytes(StandardCharsets.UTF_8));Packet p=read();
      if(p.command!=word("OKAY")||p.b!=1||p.a==0)throw new IOException("adb_service_rejected");remote=p.a;
    }
    byte[] receive()throws Exception {
      Packet p=read();if(p.a!=remote||p.b!=1)throw new IOException("adb_stream_mismatch");
      if(p.command==word("CLSE")){send("CLSE",1,remote,new byte[0]);return null;}
      if(p.command!=word("WRTE"))throw new IOException("unexpected_adb_packet");
      send("OKAY",1,remote,new byte[0]);return p.data;
    }
    byte[] exchange(byte[] bytes,int expected)throws Exception {
      send("WRTE",1,remote,bytes);Packet ack=read();
      if(ack.command!=word("OKAY")||ack.a!=remote||ack.b!=1)throw new IOException("adb_write_unacknowledged");
      ByteArrayOutputStream data=new ByteArrayOutputStream();
      while(data.size()<expected){byte[] part=receive();if(part==null)throw new EOFException();data.write(part);if(data.size()>4096)throw new IOException("bounded_jdwp_reply_exceeded");}
      return data.toByteArray();
    }
    public void close()throws IOException{socket.close();}
  }
  static String shell(String command)throws Exception {
    // Closed allowlist; never accepts UI input, weight or training commands.
    boolean allowed=command.equals("id")||command.equals("pidof com.speediance.faraday")||command.equals("wm user-rotation")||command.equals("wm fixed-to-user-rotation")||command.equals("dumpsys window displays")||command.equals("settings get system user_rotation")||command.equals("settings get system accelerometer_rotation")||command.equals("env CLASSPATH=/data/local/tmp/monster-companion-weight-drag.jar app_process /system/bin de.monstercompanion.shell.ShellWeightDrag --check")||command.matches("wm user-rotation (free|lock [02])")||command.matches("wm fixed-to-user-rotation (default|enabled|disabled)")||command.matches("settings put system (user_rotation [0-3]|accelerometer_rotation [01])");
    if(!allowed)throw new SecurityException("probe_command_not_allowed");
    try(Adb adb=new Adb()){
      adb.open("shell:"+command);ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] part;
      while((part=adb.receive())!=null){bytes.write(part);if(bytes.size()>200000)throw new IOException("bounded_shell_output_exceeded");}
      return bytes.toString("UTF-8").trim();
    }
  }
  static int rotation()throws Exception {
    Matcher m=Pattern.compile("mRotation=(\\d+)").matcher(shell("dumpsys window displays"));if(!m.find())throw new IOException("rotation_unknown");return Integer.parseInt(m.group(1));
  }
  static JSONObject display()throws Exception {
    return new JSONObject().put("user",shell("wm user-rotation")).put("fixed",shell("wm fixed-to-user-rotation")).put("rotation",rotation()).put("auto_setting",Integer.parseInt(shell("settings get system accelerometer_rotation"))).put("user_setting",Integer.parseInt(shell("settings get system user_rotation")));
  }
  static void restore(JSONObject state)throws Exception {
    shell("wm user-rotation "+state.getString("user"));shell("wm fixed-to-user-rotation "+state.getString("fixed"));
    shell("settings put system user_rotation "+state.getInt("user_setting"));shell("settings put system accelerometer_rotation "+state.getInt("auto_setting"));
  }
  static boolean same(JSONObject a,JSONObject b)throws Exception {
    for(String key:new String[]{"user","fixed","rotation","auto_setting","user_setting"})if(!a.get(key).equals(b.get(key)))return false;return true;
  }
  static boolean nativeDebugger()throws Exception {
    String pid=shell("pidof com.speediance.faraday");if(!pid.matches("[1-9][0-9]{0,6}"))throw new IOException("native_pid_not_unique");
    try(Adb adb=new Adb()){
      adb.open("jdwp:"+pid);byte[] handshake="JDWP-Handshake".getBytes(StandardCharsets.US_ASCII);
      if(!java.util.Arrays.equals(handshake,adb.exchange(handshake,14)))throw new IOException("jdwp_handshake_failed");
      // VirtualMachine.IDSizes only: no suspension, invocation, data strings or writes.
      byte[] request=ByteBuffer.allocate(11).putInt(11).putInt(1).put((byte)0).put((byte)1).put((byte)7).array();
      byte[] response=adb.exchange(request,31);ByteBuffer b=ByteBuffer.wrap(response);
      if(b.getInt()!=31||b.getInt()!=1||b.get()!=(byte)0x80||b.getShort()!=0)throw new IOException("jdwp_metadata_failed");
      for(int i=0;i<5;i++){int n=b.getInt();if(n<1||n>8)throw new IOException("invalid_jdwp_id_size");}return true;
    }
  }
  public void onStart(){
    JSONObject report=new JSONObject();Bundle result=new Bundle();
    try {
      String mode=args.getString("mode","read");if(!mode.equals("read")&&!mode.equals("rotation"))throw new SecurityException("unknown_probe_mode");
      report.put("app_uid",Process.myUid()).put("mode",mode).put("input_events_sent",0).put("weight_changes",0).put("training_started",false).put("load_enabled",false);
      // Gives the host time to disconnect; all subsequent work runs on-device.
      SystemClock.sleep(8000);report.put("started_at_epoch",System.currentTimeMillis()/1000);
      String identity=shell("id");if(!identity.startsWith("uid=2000(shell)"))throw new SecurityException("unexpected_local_shell_uid");
      report.put("local_shell_uid",2000).put("local_adb_without_credentials",true);
      report.put("own_drag_runner_ready",shell("env CLASSPATH=/data/local/tmp/monster-companion-weight-drag.jar app_process /system/bin de.monstercompanion.shell.ShellWeightDrag --check").equals("own_runner_ready uid=2000 no_input_sent"));
      report.put("native_read_only_jdwp",nativeDebugger());
      JSONObject original=display();report.put("display_before",original);
      if(mode.equals("rotation")){
        if(original.getInt("rotation")!=0||!original.getString("user").equals("free")||!original.getString("fixed").equals("default"))throw new IOException("rotation_probe_requires_default_portrait");
        try {
          shell("wm user-rotation lock 2");shell("wm fixed-to-user-rotation enabled");SystemClock.sleep(1200);
          report.put("display_rotated",display());if(report.getJSONObject("display_rotated").getInt("rotation")!=2)throw new IOException("local_rotation_not_confirmed");
        }finally{restore(original);SystemClock.sleep(700);report.put("display_after",display());}
        if(!same(original,report.getJSONObject("display_after")))throw new IOException("display_restore_not_confirmed");
      }
      report.put("ok",true);
    }catch(Exception e){try{report.put("ok",false).put("error",e.getClass().getSimpleName()+":"+e.getMessage());}catch(Exception ignored){}}
    try {report.put("finished_at_epoch",System.currentTimeMillis()/1000);try(FileOutputStream file=getTargetContext().openFileOutput("report.json",0)){file.write(report.toString().getBytes(StandardCharsets.UTF_8));}}catch(Exception ignored){}
    result.putString("report",report.toString());finish(report.optBoolean("ok")?-1:0,result);
  }
}
