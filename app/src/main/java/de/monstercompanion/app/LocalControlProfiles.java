package de.monstercompanion.app;
import android.content.Context;
import java.io.*;
import java.util.*;
import org.json.*;

/** Paired one-time identity mapping; no tokens, credentials or profile fallback. */
final class LocalControlProfiles {
  final Context context;final ParentStore parent;final File saved;
  LocalControlProfiles(Context c)throws Exception{context=c;parent=new ParentStore(c);saved=new File(c.getFilesDir(),"local-control-profiles.json");}
  JSONArray validate(JSONObject envelope,boolean incoming)throws Exception{
    JSONObject p=parent.verify(envelope);long now=System.currentTimeMillis()/1000;
    if(p.optInt("schema_version")!=1||!"local_control_profiles".equals(p.optString("purpose"))||!parent.state().getString("device_id").equals(p.optString("device_id")))throw new SecurityException("Lokale Profilzuordnung nicht bestätigt");
    long issued=p.getLong("issued_at_epoch");if(issued<1||issued>now+5||(incoming&&(p.getLong("expires_at_epoch")<=now||p.getLong("expires_at_epoch")>issued+600)))throw new SecurityException("Lokale Profileinrichtung abgelaufen");
    JSONArray rows=p.getJSONObject("data").getJSONArray("profiles");if(rows.length()<1||rows.length()>16)throw new SecurityException("Lokale Profilzuordnung ungültig");
    Set<String> ids=new HashSet<>(),nativeIds=new HashSet<>(),spotifyLabels=new HashSet<>();
    for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);String id=r.getString("profile_id");UUID.fromString(id);int region=r.getInt("server_type");long uid=r.getLong("app_user_id");if(region<=0||uid<=0||!ids.add(id)||!nativeIds.add(region+":"+uid))throw new SecurityException("Lokale Profilzuordnung mehrdeutig");
      String label=r.optString("spotify_label","");if(label.length()>200||!label.equals(label.trim())||label.indexOf('\n')>=0||(!label.isEmpty()&&!spotifyLabels.add(label)))throw new SecurityException("Spotify-Zuordnung mehrdeutig");
    }
    return rows;
  }
  synchronized JSONArray mappings()throws Exception{
    File input=new File(context.getExternalFilesDir(null),"local-control-profiles.json");
    if(input.isFile()){
      JSONObject candidate=new JSONObject(ParentStore.read(input));validate(candidate,true);
      if(saved.isFile()){
        JSONObject old=new JSONObject(ParentStore.read(saved));validate(old,false);
        long oldTime=parent.verify(old).getLong("issued_at_epoch"),newTime=parent.verify(candidate).getLong("issued_at_epoch");
        if(newTime<oldTime||(newTime==oldTime&&!candidate.getString("payload").equals(old.getString("payload"))))throw new SecurityException("Ältere Profilzuordnung abgelehnt");
      }
      ParentStore.write(saved,candidate.toString());if(!input.delete())throw new IOException("Profileinrichtung nicht abgeschlossen");
    }
    if(!saved.isFile())throw new SecurityException("Lokale Profilzuordnung fehlt · Einrichtung am Rechner erforderlich");
    return validate(new JSONObject(ParentStore.read(saved)),false);
  }
  synchronized JSONArray spotifyMappings()throws Exception{
    File incoming=new File(context.getExternalFilesDir(null),"local-control-profiles.json");
    return saved.isFile()||incoming.isFile()?mappings():new JSONArray();
  }
  JSONObject spotifyCurrent()throws Exception{
    return spotifyProfile(spotifyMappings(),LocalNativeProfile.read());
  }
  static String spotifyNativeId(JSONObject nativeId)throws Exception{
    int region=nativeId.getInt("server_type");long user=nativeId.getLong("app_user_id");
    if(region<=0||user<=0)throw new SecurityException("Speediance-Profil nicht bestätigt");
    return "spotify-native-"+UUID.nameUUIDFromBytes((region+":"+user).getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }
  static JSONObject spotifyProfile(JSONArray rows,JSONObject nativeId)throws Exception{
    String fallbackId=spotifyNativeId(nativeId);
    for(int i=0;i<rows.length();i++){
      JSONObject row=rows.getJSONObject(i);
      if(row.getInt("server_type")==nativeId.getInt("server_type")&&row.getLong("app_user_id")==nativeId.getLong("app_user_id"))
        return match(rows,nativeId);
    }
    return new JSONObject().put("profile_id",fallbackId).put("display_name","Speediance");
  }
  JSONObject current()throws Exception{
    return match(mappings(),LocalNativeProfile.read());
  }
  JSONObject current(LocalNativeProfile reader)throws Exception{
    return match(mappings(),reader.identity());
  }
  private static JSONObject match(JSONArray rows,JSONObject nativeId)throws Exception{
    JSONObject match=null;
    for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(r.getInt("server_type")==nativeId.getInt("server_type")&&r.getLong("app_user_id")==nativeId.getLong("app_user_id")){if(match!=null)throw new SecurityException("Speediance-Profil mehrdeutig");match=r;}}
    if(match==null)throw new SecurityException("Angemeldetes Speediance-Profil nicht zugeordnet · keine Änderung");
    return new JSONObject().put("profile_id",match.getString("profile_id")).put("display_name",match.optString("display_name","Speediance-Benutzer")).put("server_type",nativeId.getInt("server_type")).put("app_user_id",nativeId.getLong("app_user_id"));
  }
}
