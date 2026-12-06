package de.monstercompanion.app;

import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** Device loopback only. No listener, credentials, arbitrary destination or UI actions.
 * Transport for the closed local adapter; unavailable/auth-required means fail closed.
 */
final class LocalAdb implements Closeable {
  static int word(String s){return ByteBuffer.wrap(s.getBytes(StandardCharsets.US_ASCII)).order(ByteOrder.LITTLE_ENDIAN).getInt();}
  final Socket socket=new Socket(); final DataInputStream input;
  final OutputStream output; long deadline=SystemClock.elapsedRealtime()+12000;
  int remote;boolean acknowledged,lease;byte[] buffered=new byte[0];int offset;
  static final class Packet{int command,a,b;byte[] data;}
  LocalAdb()throws Exception{
    try{
      socket.connect(new InetSocketAddress("127.0.0.1",5555),1500);socket.setSoTimeout(2500);socket.setTcpNoDelay(true);
      input=new DataInputStream(socket.getInputStream());output=socket.getOutputStream();
      send("CNXN",0x01000000,4096,"host::monster-companion-local\0".getBytes(StandardCharsets.UTF_8));
      Packet p=packet();if(p.command!=word("CNXN"))throw new IOException("Lokaler Debug-Zugang nicht freigegeben · keine Änderung");
    }catch(Exception e){socket.close();throw e;}
  }
  void live()throws IOException{if(Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline)throw new IOException("Lokale Verbindung abgelaufen");}
  void send(String name,int a,int b,byte[] data)throws Exception{
    live();int c=word(name),sum=0;for(byte v:data)sum+=v&255;
    byte[] frame=ByteBuffer.allocate(24+data.length).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(c).putInt(a).putInt(b).putInt(data.length).putInt(sum).putInt(c^0xffffffff).put(data).array();
    output.write(frame);
    output.flush();
  }
  Packet packet()throws Exception{
    live();byte[] raw=new byte[24];input.readFully(raw);ByteBuffer b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
    Packet p=new Packet();p.command=b.getInt();p.a=b.getInt();p.b=b.getInt();int n=b.getInt(),sum=b.getInt(),magic=b.getInt();
    if(n<0||n>65536||magic!=(p.command^0xffffffff))throw new IOException("Ungültiger lokaler Datenrahmen");
    p.data=new byte[n];input.readFully(p.data);int actual=0;for(byte v:p.data)actual+=v&255;
    if(sum!=0&&sum!=actual)throw new IOException("Lokale Prüfsumme falsch");return p;
  }
  void open(String service)throws Exception{
    if(remote!=0||!(service.startsWith("shell:")||service.matches("jdwp:[1-9][0-9]{0,6}")))throw new SecurityException("Lokaler Dienst nicht erlaubt");
    send("OPEN",1,0,(service+"\0").getBytes(StandardCharsets.UTF_8));Packet p=packet();
    if(p.command!=word("OKAY")||p.b!=1||p.a==0)throw new IOException("Lokaler Dienst nicht verfügbar");remote=p.a;
  }
  // ACK and response may arrive in either order; preserve response bytes while writing.
  boolean pump()throws Exception{
    Packet p=packet();if(p.a!=remote||p.b!=1)throw new IOException("Falscher lokaler Kanal");
    if(p.command==word("CLSE"))return false;
    if(p.command==word("OKAY")){acknowledged=true;return true;}
    if(p.command!=word("WRTE"))throw new IOException("Unerwarteter lokaler Datenrahmen");
    if(buffered.length-offset+p.data.length>600000)throw new IOException("Lokale Antwort zu groß");
    byte[] next=new byte[buffered.length-offset+p.data.length];System.arraycopy(buffered,offset,next,0,buffered.length-offset);System.arraycopy(p.data,0,next,buffered.length-offset,p.data.length);buffered=next;offset=0;
    send("OKAY",1,remote,new byte[0]);return true;
  }
  void write(byte[] data)throws Exception{
    if(data.length>4096)throw new IOException("Lokale Anfrage zu groß");acknowledged=false;send("WRTE",1,remote,data);
    for(int i=0;i<256&&!acknowledged;i++)if(!pump())throw new EOFException();
    if(!acknowledged)throw new IOException("Lokale Anfrage nicht bestätigt");
  }
  byte[] exact(int count)throws Exception{
    if(count<0||count>550000)throw new IOException("Ungültige lokale Antwortgröße");
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    while(bytes.size()<count){
      if(offset<buffered.length){int n=Math.min(count-bytes.size(),buffered.length-offset);bytes.write(buffered,offset,n);offset+=n;}
      else if(!pump())throw new EOFException();
    }return bytes.toByteArray();
  }
  String asciiLine()throws Exception{
    StringBuilder line=new StringBuilder();
    for(int i=0;i<96;i++){
      int character=exact(1)[0]&255;
      if(character=='\n')return line.toString();
      if(character=='\r')continue;
      if(character<32||character>126)break;
      line.append((char)character);
    }
    throw new IOException("Ungültige lokale Rückmeldung");
  }
  String text(int limit)throws Exception{
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    while(true){
      if(offset<buffered.length){bytes.write(buffered,offset,buffered.length-offset);offset=buffered.length;if(bytes.size()>limit)throw new IOException("Lokale Antwort zu groß");}
      if(!pump())return bytes.toString("UTF-8").trim();
    }
  }
  public void close()throws IOException{
    if(lease&&!socket.isClosed()){
      try{
        // Release the device lock before reporting completion to the next command.
        socket.setSoTimeout(500);write("MONSTER_RELEASE\n".getBytes(StandardCharsets.US_ASCII));
        for(int i=0;i<4;i++){Packet p=packet();if(p.command==word("CLSE"))break;}
      }catch(Exception ignored){}
    }
    socket.close();
  }
  static String read(String command)throws Exception{
    if(!command.equals("id -u && pidof com.speediance.faraday")&&!command.equals("id")&&!command.equals("pidof com.speediance.faraday")&&!command.equals("pidof com.spotify.music")&&!command.equals("dumpsys window")&&!command.equals("dumpsys window displays")&&!command.equals("wm user-rotation")&&!command.equals("wm fixed-to-user-rotation")&&!command.equals("settings get system user_rotation")&&!command.equals("settings get system accelerometer_rotation"))throw new SecurityException("Lesebefehl nicht erlaubt");
    return shell(command);
  }
  static String shell(String command)throws Exception{try(LocalAdb c=new LocalAdb()){c.open("shell:"+command);return c.text(200000);}}
  static LocalAdb lease()throws Exception{return lease(25);}
  static LocalAdb lease(int seconds)throws Exception{
    if(seconds<25||seconds>135)throw new IllegalArgumentException("Ungültiges Zeitfenster für Gerätebedienung");
    for(int attempt=0;attempt<4;attempt++){
      LocalAdb c=new LocalAdb();try{
      c.open("shell:exec 9>/data/local/tmp/monster-companion-native-ui.lock; flock -n 9 9>&9 || exit 73; echo MONSTER_LOCKED; read -r -t "+seconds+" monster_release");
      byte[] expected="MONSTER_LOCKED".getBytes(StandardCharsets.US_ASCII);
      // shell PTY may produce CRLF; only consume the fixed prefix.
      if(!java.util.Arrays.equals(expected,c.exact(expected.length)))throw new EOFException();c.lease=true;c.deadline=SystemClock.elapsedRealtime()+1000L*(seconds+1);return c;
      }catch(EOFException busy){c.close();if(attempt==3)throw new IOException("Gerätebedienung bereits belegt · keine Änderung");SystemClock.sleep(80);}
      catch(Exception e){c.close();throw e;}
    }throw new IOException("Gerätebedienung bereits belegt · keine Änderung");
  }
}
