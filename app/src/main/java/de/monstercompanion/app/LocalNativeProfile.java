package de.monstercompanion.app;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Bounded read-only port of the native cache reader. No method invocation,
 * suspension, writes or token export. All object/field IDs are session-local.
 */
final class LocalNativeProfile implements AutoCloseable {
  static final class WeightChangedDuringRead extends IOException {
    WeightChangedDuringRead(){super("Gewichtszustand beim Lesen geändert");}
  }

  final LocalAdb adb;int sequence,fieldSize,objectSize,typeSize;
  final Map<String,Map<String,Field>> fields=new HashMap<>();
  private byte[] identityPreferences;
  static final class Field{byte[] owner,id;String type;int flags;}
  static final class Data{
    final ByteBuffer b;Data(byte[] data){b=ByteBuffer.wrap(data);}
    int u(){return b.getInt();}int tag(){return b.get()&255;}
    byte[] take(int n){if(n<0||n>b.remaining())throw new IllegalArgumentException("Ungültige Metadaten");byte[] value=new byte[n];b.get(value);return value;}
    String string(int limit){int n=u();if(n>limit)throw new IllegalArgumentException("Profilwert zu groß");return new String(take(n),StandardCharsets.UTF_8);}
  }
  static byte[] join(byte[]... parts)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] p:parts)b.write(p);return b.toByteArray();}
  static byte[] integer(int n){return ByteBuffer.allocate(4).putInt(n).array();}
  static boolean nonzero(byte[] value){for(byte b:value)if(b!=0)return true;return false;}
  LocalNativeProfile()throws Exception{
    this(LocalAdb.read("pidof com.speediance.faraday"));
  }
  LocalNativeProfile(String pid)throws Exception{
    if(!pid.matches("[1-9][0-9]{0,6}"))throw new IOException("Speediance nicht eindeutig erreichbar");
    adb=new LocalAdb();try{
      adb.open("jdwp:"+pid);byte[] h="JDWP-Handshake".getBytes(StandardCharsets.US_ASCII);adb.write(h);
      if(!Arrays.equals(h,adb.exact(h.length)))throw new IOException("Profilzugang nicht bestätigt");
      Data d=rpc(1,7,new byte[0]);fieldSize=d.u();int method=d.u();objectSize=d.u();typeSize=d.u();int frame=d.u();
      for(int n:new int[]{fieldSize,method,objectSize,typeSize,frame})if(n<1||n>8)throw new IOException("Profilformat nicht unterstützt");
    }catch(Exception e){adb.close();throw e;}
  }
  Data rpc(int group,int command,byte[] payload)throws Exception{
    if(!((group==1&&(command==7||command==2))||(group==2&&(command==1||command==4||command==6))||(group==3&&command==1)||(group==9&&(command==1||command==2))||(group==10&&command==1)||(group==13&&(command==1||command==2))))throw new SecurityException("Nur lesende Profilabfragen erlaubt");
    int id=++sequence;if(id>3000)throw new IOException("Zu viele Profilabfragen");
    adb.write(join(ByteBuffer.allocate(11).putInt(payload.length+11).putInt(id).put((byte)0).put((byte)group).put((byte)command).array(),payload));
    for(int i=0;i<16;i++){
      Data header=new Data(adb.exact(11));int length=header.u(),reply=header.u(),flags=header.tag(),a=header.tag(),b=header.tag();
      if(length<11||length>550000)throw new IOException("Profilantwort zu groß");byte[] body=adb.exact(length-11);
      if(flags==128){if(reply!=id||a!=0||b!=0)throw new IOException("Profilabfrage nicht bestätigt");return new Data(body);}
      if(a!=64||b!=100||body.length==0||body[0]!=0)throw new IOException("Unerwartetes Debug-Ereignis");
    }throw new IOException("Zu viele Debug-Ereignisse");
  }
  byte[] ref(Data d)throws Exception{int tag=d.tag();if("L[stglc".indexOf(tag)<0)throw new IOException("Objektbezug erwartet");return d.take(objectSize);}
  byte[] objectType(byte[] object)throws Exception{Data d=rpc(9,1,object);d.tag();return d.take(typeSize);}
  String signature(byte[] object)throws Exception{return rpc(2,1,objectType(object)).string(1024);}
  String string(byte[] object,int max)throws Exception{return rpc(10,1,object).string(max);}
  Field fieldInfo(byte[] type,String name)throws Exception{
    for(int depth=0;depth<10&&nonzero(type);depth++){
      String key=Arrays.toString(type);Map<String,Field> map=fields.get(key);
      if(map==null){
        map=new HashMap<>();Data d=rpc(2,4,type);int count=d.u();if(count<0||count>10000)throw new IOException("Zu viele Profilfelder");
        for(int i=0;i<count;i++){Field f=new Field();f.owner=type;f.id=d.take(fieldSize);String n=d.string(1024);f.type=d.string(1024);f.flags=d.u();map.put(n,f);}fields.put(key,map);
      }
      if(map.containsKey(name))return map.get(name);type=rpc(3,1,type).take(typeSize);
    }throw new IOException("Profilfeld fehlt");
  }
  byte[] field(byte[] object,String name)throws Exception{
    Field f=fieldInfo(objectType(object),name);if((f.flags&8)!=0||!f.type.matches("[L\\[].*"))throw new IOException("Kein lesender Instanzbezug");
    Data d=rpc(9,2,join(object,integer(1),f.id));if(d.u()!=1)throw new IOException("Profilfeld nicht eindeutig");return ref(d);
  }
  byte[] cache()throws Exception{
    byte[] name="Landroid/app/ContextImpl;".getBytes(StandardCharsets.UTF_8);Data d=rpc(1,2,join(integer(name.length),name));
    if(d.u()!=1)throw new IOException("Profilklasse nicht eindeutig");d.tag();byte[] type=d.take(typeSize);d.u();Field f=fieldInfo(type,"sSharedPrefsCache");
    if((f.flags&8)==0)throw new IOException("Kein statischer Profilbezug");d=rpc(2,6,join(f.owner,integer(1),f.id));if(d.u()!=1)throw new IOException("Profilcache fehlt");return ref(d);
  }
  List<byte[]> array(byte[] object)throws Exception{
    if(!signature(object).startsWith("[L"))throw new IOException("Keine Objektliste");int n=rpc(13,1,object).u();if(n<0||n>512)throw new IOException("Profilliste zu groß");
    Data d=rpc(13,2,join(object,integer(0),integer(n)));if("L[stglc".indexOf(d.tag())<0||d.u()!=n)throw new IOException("Ungültige Objektliste");
    List<byte[]> result=new ArrayList<>();for(int i=0;i<n;i++)result.add(ref(d));return result;
  }
  List<byte[][]> entries(byte[] map)throws Exception{
    String type=signature(map);List<byte[][]> result=new ArrayList<>();
    if(type.equals("Landroid/util/ArrayMap;")){
      List<byte[]> refs=array(field(map,"mArray"));for(int i=0;i+1<refs.size();i+=2)if(nonzero(refs.get(i)))result.add(new byte[][]{refs.get(i),refs.get(i+1)});return result;
    }
    if(!type.equals("Ljava/util/HashMap;")&&!type.equals("Ljava/util/LinkedHashMap;"))throw new IOException("Profilmap nicht unterstützt");
    byte[] table=field(map,"table");if(!nonzero(table))return result;Set<String> seen=new HashSet<>();
    for(byte[] bucket:array(table))for(byte[] node=bucket;nonzero(node);){
      if(seen.size()>=512||!seen.add(Arrays.toString(node)))throw new IOException("Profilmap zu groß");
      result.add(new byte[][]{field(node,"key"),field(node,"value")});node=field(node,"next");
    }return result;
  }
  byte[] selected(byte[] map,String key)throws Exception{
    if(!key.equals("flutter.users")&&!key.equals("flutter.HealthUserInfo")
        &&!key.equals("flutter.powerValue")&&!key.equals("flutter.isLbs"))throw new SecurityException("Profilwert nicht erlaubt");
    if(signature(map).equals("Landroid/util/ArrayMap;")){for(byte[][] e:entries(map))if(string(e[0],1024).equals(key))return e[1];}
    else return selectedHash(array(field(map,"table")),key);
    throw new IOException("Profilwert fehlt");
  }
  private byte[] selectedHash(List<byte[]> buckets,String key)throws Exception{
    int n=buckets.size();if(n==0||(n&(n-1))!=0)throw new IOException("Profilmap ungültig");
    int hash=key.hashCode();
    byte[] node=buckets.get((hash^(hash>>>16))&(n-1));
    Set<String> seen=new HashSet<>();
    while(nonzero(node)){
      if(seen.size()>=32||!seen.add(Arrays.toString(node)))throw new IOException("Profilwert nicht eindeutig");
      if(string(field(node,"key"),1024).equals(key))return field(node,"value");
      node=field(node,"next");
    }
    throw new IOException("Profilwert fehlt");
  }
  private byte[] preferences()throws Exception{
    byte[] match=null;
    for(byte[][] pack:entries(cache())){
      if(!string(pack[0],1024).equals("com.speediance.faraday"))continue;
      for(byte[][] file:entries(pack[1])){
        if(!string(field(file[0],"path"),4096).endsWith("/FlutterSharedPreferences.xml"))continue;
        if(match!=null)throw new IOException("Speediance-Profilcache mehrdeutig");
        match=file[1];
      }
    }
    if(match==null)throw new IOException("Speediance-Profilcache fehlt");
    return match;
  }
  private JSONObject identity(byte[] usersRef,byte[] healthRef)throws Exception{
    // Raw strings and their embedded credentials stay solely in process memory.
    JSONArray users=new JSONArray(string(usersRef,262144));
    JSONObject health=new JSONObject(string(healthRef,262144));
    long active=health.getLong("appUserId");if(active<=0||users.length()<1||users.length()>16)throw new IOException("Aktives Profil fehlt");
    JSONObject match=null;Set<String> keys=new HashSet<>();
    for(int i=0;i<users.length();i++){
      JSONObject u=users.getJSONObject(i);long id=u.getLong("appUserId");int region=u.getInt("serverType");
      if(id<=0||region<=0||!keys.add(region+":"+id))throw new IOException("Profilzuordnung mehrdeutig");
      if(id==active){if(match!=null)throw new IOException("Aktives Profil mehrdeutig");match=new JSONObject().put("server_type",region).put("app_user_id",id);}
    }
    if(match==null)throw new IOException("Aktives Profil unbekannt");return match;
  }
  JSONObject identity()throws Exception{
    if(identityPreferences==null)identityPreferences=preferences();
    byte[] map=field(identityPreferences,"mMap");
    byte[] users=selected(map,"flutter.users"),health=selected(map,"flutter.HealthUserInfo");
    JSONObject active=identity(users,health);
    if(!Arrays.equals(map,field(identityPreferences,"mMap")))throw new IOException("Speediance-Profil änderte sich beim Lesen");
    return active;
  }

  JSONObject activePlanningSession(JSONObject expected)throws Exception{
    byte[] store=preferences(),map=field(store,"mMap");
    byte[] users=selected(map,"flutter.users"),health=selected(map,"flutter.HealthUserInfo");
    JSONObject active=identity(users,health);
    int region=active.getInt("server_type");
    long id=active.getLong("app_user_id");
    if(region!=10||region!=expected.getInt("server_type")||id!=expected.getLong("app_user_id"))
      throw new SecurityException("active_speediance_profile_changed");
    JSONArray rows=new JSONArray(string(users,262144));
    for(int i=0;i<rows.length();i++){
      JSONObject candidate=rows.getJSONObject(i);
      if(candidate.getLong("appUserId")!=id||candidate.getInt("serverType")!=region)continue;
      String token=candidate.getString("token");
      if(token.isEmpty()||token.length()>8192||token.indexOf('\r')>=0||token.indexOf('\n')>=0
          ||!Arrays.equals(map,field(store,"mMap"))||!Arrays.equals(users,selected(map,"flutter.users"))
          ||!Arrays.equals(health,selected(map,"flutter.HealthUserInfo")))throw new SecurityException("speediance_session_changed");
      return active.put("token",token);
    }
    throw new SecurityException("speediance_session_missing");
  }

  /** One local read-only session bound to the same preference store and active profile. */
  final class MainWeightReader {
    private final byte[] store,users;
    private final long profile;
    private final int region;
    private byte[] health,unit,weight;
    private Field unitField;
    private double lastKg;

    MainWeightReader()throws Exception{
      store=preferences();byte[] map=field(store,"mMap");
      users=selected(map,"flutter.users");health=selected(map,"flutter.HealthUserInfo");
      JSONObject id=identity(users,health);
      profile=id.getLong("app_user_id");region=id.getInt("server_type");
    }

    boolean mappedBy(JSONArray mappings)throws JSONException{
      int matches=0;
      for(int i=0;i<mappings.length();i++){
        JSONObject entry=mappings.getJSONObject(i);
        if(entry.getInt("server_type")==region&&entry.getLong("app_user_id")==profile)matches++;
      }
      return matches==1;
    }

    private byte[][] values(byte[] map)throws Exception{
      String[] keys={"flutter.users","flutter.HealthUserInfo","flutter.isLbs","flutter.powerValue"};
      byte[][] result=new byte[keys.length][];
      String type=signature(map);
      if(type.equals("Ljava/util/HashMap;")||type.equals("Ljava/util/LinkedHashMap;")){
        List<byte[]> buckets=array(field(map,"table"));
        for(int i=0;i<keys.length;i++)result[i]=selectedHash(buckets,keys[i]);
      }else{
        for(int i=0;i<keys.length;i++)result[i]=selected(map,keys[i]);
      }
      return result;
    }

    double kilograms()throws Exception{
      byte[] map=field(store,"mMap");
      byte[][] current=values(map);
      if(!Arrays.equals(users,current[0]))throw new IOException("Profilzuordnung geändert");
      byte[] currentHealth=current[1];
      if(!Arrays.equals(health,currentHealth)){
        if(new JSONObject(string(currentHealth,262144)).getLong("appUserId")!=profile)
          throw new IOException("Aktives Profil geändert");
        health=currentHealth;
      }
      if(!Arrays.equals(unit,current[2])){
        byte[] type=objectType(current[2]);
        if(!rpc(2,1,type).string(1024).equals("Ljava/lang/Boolean;"))throw new IOException("Gewichtseinheit unbekannt");
        unitField=fieldInfo(type,"value");
        unit=current[2];
      }
      Data unitValue=rpc(9,2,join(unit,integer(1),unitField.id));
      if(unitValue.u()!=1||unitValue.tag()!='Z'||unitValue.tag()!=0)throw new IOException("kg-Einheit nicht bestätigt");
      if(!Arrays.equals(weight,current[3])){
        if(!signature(current[3]).equals("Ljava/lang/String;"))throw new IOException("Hauptgewicht nicht lesbar");
        String value=string(current[3],128);
        String prefix="VGhpcyBpcyB0aGUgcHJlZml4IGZvciBEb3VibGUu";
        if(value.startsWith(prefix))value=value.substring(prefix.length());
        if(!value.matches("[0-9]{1,3}(?:\\.[0-9]{1,5})?"))throw new IOException("Format des Hauptgewichts unbekannt");
        double kg=Double.parseDouble(value);
        if(kg<=0||kg>110||kg*2!=Math.rint(kg*2))throw new IOException("Hauptgewicht außerhalb des kg-Rasters");
        lastKg=kg;
        weight=current[3];
      }
      if(!Arrays.equals(map,field(store,"mMap"))||!Arrays.deepEquals(current,values(map))
          ||!Arrays.equals(map,field(store,"mMap")))throw new WeightChangedDuringRead();
      return lastKg;
    }
  }
  static JSONObject read()throws Exception{try(LocalNativeProfile c=new LocalNativeProfile()){return c.identity();}}
  public void close()throws IOException{adb.close();fields.clear();}
}
