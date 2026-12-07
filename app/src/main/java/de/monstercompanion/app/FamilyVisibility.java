package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import org.json.JSONArray;
import org.json.JSONObject;

/** Local display preference for shortcuts to the family library. */
final class FamilyVisibility {
  static final String PREFERENCE="family_visibility";
  static final String[] OPTIONS={"auto","show","hide"};

  static int selection(Context context){
    String value=context.getSharedPreferences("overlay",Context.MODE_PRIVATE).getString(PREFERENCE,"auto");
    return "show".equals(value)?1:"hide".equals(value)?2:0;
  }

  static boolean shown(Context context){
    int setting=selection(context);
    if(setting!=0)return setting==1;
    File directory=context.getExternalFilesDir(null);
    if(directory==null)return false;
    File file=DevicePlanning.file(context,"family-profiles.json");
    if(!file.isFile()||file.length()>2000000)return false;
    try{
      JSONObject bundle=new JSONObject(ParentStore.read(file));
      JSONArray profiles=bundle.getJSONArray("profiles");
      if(bundle.getInt("schema_version")!=1||profiles.length()>16)return false;
      String firstAdult=null;
      for(int i=0;i<profiles.length();i++){
        JSONObject profile=profiles.getJSONObject(i);
        String id=profile.getString("profile_id");
        if(id.trim().isEmpty())continue;
        String role=profile.getString("role");
        if("child".equals(role))return true;
        if(!"adult".equals(role))continue;
        if(firstAdult!=null&&!firstAdult.equals(id))return true;
        firstAdult=id;
      }
    }catch(Exception unavailable){return false;}
    return false;
  }
}
