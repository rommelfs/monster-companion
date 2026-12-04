package de.monstercompanion.app;

import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.util.UUID;
import java.security.MessageDigest;
import org.json.*;

/** Bundled exact-build agent, one absolute Flutter scroll; no host or gesture fallback. */
final class LocalNativeWeight {
  static String nonce(){return UUID.randomUUID().toString().replace("-","").substring(0,24);}
  static String request(String id,JSONObject profile,double expected,double target,long deadline)throws Exception{
    LocalControlRules.kg(expected);LocalControlRules.kg(target);
    if(!id.matches("[0-9a-f]{24}")||profile.getLong("app_user_id")<=0||profile.getInt("server_type")<=0||deadline<=0)
      throw new SecurityException("Nativer Steuerauftrag ungültig");
    return "set-semantic31502|"+id+"|"+profile.getLong("app_user_id")+"|"+profile.getInt("server_type")+"|"+expected+"|"+target+"|"+deadline;
  }
  static String mappedRequest(String id,JSONArray rows,double expected,double target,long deadline)throws Exception{
    LocalControlRules.kg(expected);LocalControlRules.kg(target);
    if(!id.matches("[0-9a-f]{24}")||rows.length()<1||rows.length()>16||deadline<=0)throw new SecurityException("Nativer Steuerauftrag ungültig");
    StringBuilder candidates=new StringBuilder();java.util.Set<String> ids=new java.util.HashSet<>(),keys=new java.util.HashSet<>();
    for(int i=0;i<rows.length();i++){
      JSONObject r=rows.getJSONObject(i);String profile=r.getString("profile_id");int region=r.getInt("server_type");long user=r.getLong("app_user_id");
      if(!profile.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")||region<=0||region>999999999||user<=0||user>999999999999999999L||!ids.add(profile)||!keys.add(region+":"+user))throw new SecurityException("Lokale Profilzuordnung nicht eindeutig");
      if(i>0)candidates.append(',');candidates.append(region).append(':').append(user).append(':').append(profile);
    }
    String result="set-mapped31502|"+id+"|"+candidates+"|"+expected+"|"+target+"|"+deadline;
    if(result.length()>2048)throw new SecurityException("Lokale Profilzuordnung zu groß");return result;
  }
  static void confirmedMapped(JSONObject reply,JSONArray rows,double expected,double target)throws Exception{
    confirmed(reply,expected,target);String binding=reply.optString("profile_id");int matches=0;
    for(int i=0;i<rows.length();i++)if(!binding.isEmpty()&&binding.equals(rows.getJSONObject(i).getString("profile_id")))matches++;
    if(matches!=1)throw new SecurityException("Native Profilbestätigung fehlt · Anzeige prüfen");
  }
  static String agent(Context c)throws Exception{
    File dir=new File(c.getApplicationInfo().nativeLibraryDir).getCanonicalFile();
    File file=new File(dir,"libmonster_weight_bridge.so").getCanonicalFile();
    if(!file.getParentFile().equals(dir)||!file.isFile()||!file.canRead()||
        !file.getPath().matches("/data/app/[A-Za-z0-9_~./+=-]+/lib/arm64/libmonster_weight_bridge\\.so"))
      throw new IOException("Mitgelieferter Gewichtsadapter nicht verfügbar · keine Änderung");
    // ART splits the agent argument at its first '='. Android installation paths
    // contain base64 padding, so they cannot be used directly with options.
    // Stage our own verified bytes locally; no download or computer is involved.
    MessageDigest digest=MessageDigest.getInstance("SHA-256");
    try(InputStream in=new FileInputStream(file)){byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1)digest.update(bytes,0,n);}
    StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
    String destination="/data/local/tmp/monster-companion-weight-"+hex+".so";
    String verified=LocalAdb.shell("if test -f '"+destination+"'; then sha256sum '"+destination+"'; fi");
    if(verified.equals(hex+"  "+destination))return destination;
    String temporary=destination+"-"+nonce()+".tmp";
    String result=LocalAdb.shell("umask 077; cp '"+file.getPath()+"' '"+temporary+"' && chmod 644 '"+temporary+"' && mv -f '"+temporary+"' '"+destination+"' && sha256sum '"+destination+"'");
    if(!result.equals(hex+"  "+destination))throw new IOException("Mitgelieferter Gewichtsadapter nicht verifiziert · keine Änderung");
    return destination;
  }
  static String pid()throws Exception{
    String pid=LocalAdb.read("pidof com.speediance.faraday");
    if(!pid.matches("[1-9][0-9]{0,6}"))throw new IOException("Speediance-Prozess nicht eindeutig · keine Änderung");return pid;
  }
  static JSONObject find(String raw,String id)throws Exception{
    JSONObject found=null;
    for(String line:raw.split("\n")){
      int begin=line.indexOf("{\"request_id\"");if(begin<0)continue;
      JSONObject value=new JSONObject(line.substring(begin));
      if(!id.equals(value.optString("request_id")))continue;
      if(found!=null)throw new IOException("Mehrdeutige native Rückmeldung");found=value;
    }return found;
  }
  static boolean rejected(JSONObject reply){return "rejected".equals(reply.optString("phase"))&&reply.has("action_issued")&&!reply.optBoolean("action_issued",true);}
  static void confirmed(JSONObject reply,double expected,double target)throws Exception{
    String phase=reply.optString("phase");
    if(!(phase.equals("confirmed")&&reply.optBoolean("action_issued")||phase.equals("preview")&&expected==target&&!reply.optBoolean("action_issued",true))||
        !reply.optBoolean("load_off")||reply.optDouble("before_kg",-1)!=expected||reply.optDouble("target_kg",-1)!=target||reply.optDouble("after_kg",-1)!=target)
      throw new IOException("Nativer Zielwert nicht sicher bestätigt");
  }
  static String rejection(JSONObject reply){
    String reason=reply.optString("reason");
    if(reason.equals("target_index_ambiguous")||reason.equals("native_grid_unverified")||reason.equals("wheel_mapping_unverified"))return "Gewichtsraster nicht eindeutig · keine Änderung";
    if(reason.equals("target_not_on_native_grid")||reason.equals("target_outside_native_range"))return "Zielgewicht liegt nicht im bestätigten Gewichtsraster · keine Änderung";
    if(reason.startsWith("profile"))return "Speediance-Profil nicht bestätigt oder gewechselt · keine Änderung";
    if(reason.equals("load_off_unverified"))return "Last aus nicht bestätigt · keine Änderung";
    return "Gewichtsänderung abgelehnt · aktuelle Trainingsansicht prüfen";
  }
  static JSONObject dispatch(String library,String pid,String options,String id)throws Exception{
    // Both values are closed protocol fields; pipes MUST remain inside shell quotes.
    if(!library.matches("/data/local/tmp/monster-companion-weight-[0-9a-f]{64}\\.so")||
        !pid.matches("[1-9][0-9]{0,6}")||!(options.length()<=2048&&(options.matches("(?:set|probe)-mapped31502\\|[0-9a-f]{24}\\|[0-9a-f,:-]+\\|[0-9.]+\\|[0-9.]+\\|[0-9]+")||options.matches("set-semantic31502\\|[0-9a-f]{24}\\|[0-9]+\\|[0-9]+\\|[0-9.]+\\|[0-9.]+\\|[0-9]+"))))throw new SecurityException("Nativer Steuerauftrag ungültig");
    long began=SystemClock.elapsedRealtime();
    LocalAdb.shell("am attach-agent com.speediance.faraday '"+library+"="+options+"'");
    long until=SystemClock.elapsedRealtime()+1500;
    do{
      JSONObject reply=find(LocalAdb.shell("logcat -d -t 1500 --pid="+pid+" -s MCNativeWeight:I '*:S'"),id);
      if(reply!=null){reply.put("dispatch_to_result_ms",SystemClock.elapsedRealtime()-began);return reply;}
      SystemClock.sleep(25);
    }while(SystemClock.elapsedRealtime()<until);
    throw new IOException("Keine eindeutige native Rückmeldung · keine Wiederholung");
  }
}
