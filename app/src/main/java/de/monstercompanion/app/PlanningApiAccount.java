package de.monstercompanion.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;

final class PlanningApiAccount {
  enum Provider {
    CHATGPT("ChatGPT-Plan",""), CLAUDE("Claude API",DeviceClaude.MODEL), GEMINI("Gemini API",DeviceGemini.MODEL);
    final String label,model;
    Provider(String label,String model){this.label=label;this.model=model;}
  }

  private final SharedPreferences preferences;
  private final File credential;

  PlanningApiAccount(Context context){
    preferences=context.getSharedPreferences("planning-provider",Context.MODE_PRIVATE);
    credential=new File(context.getFilesDir(),"planning-api-credential.json");
  }

  Provider selected(){
    return Provider.valueOf(preferences.getString("provider",Provider.CHATGPT.name()));
  }

  void configure(Provider provider,String key)throws Exception{
    boolean valid=provider==Provider.CLAUDE?key.matches("sk-ant-[A-Za-z0-9_-]{20,300}"):
        provider==Provider.GEMINI&&key.matches("[A-Za-z0-9_-]{20,300}");
    if(!valid)throw new IOException("invalid_planning_api_key");
    DeviceChatGpt.writeProtected(credential,new JSONObject().put("provider",provider.name()).put("api_key",key));
    if(!preferences.edit().putString("provider",provider.name()).commit())throw new IOException("provider_save_failed");
  }

  void useChatGpt()throws IOException{
    if(credential.exists()&&!credential.delete())throw new IOException("provider_disconnect_failed");
    if(!preferences.edit().putString("provider",Provider.CHATGPT.name()).commit())throw new IOException("provider_save_failed");
  }

  boolean configured(){return credential.isFile();}

  JSONArray models(Provider provider)throws Exception{
    checkedKey(provider);
    return new JSONArray().put(new JSONObject().put("slug",provider.model));
  }

  private String checkedKey(Provider provider)throws Exception{
    JSONObject session=DeviceChatGpt.readProtected(credential);
    if(!provider.name().equals(session.optString("provider")))throw new IOException("planning_provider_changed");
    return session.getString("api_key");
  }

  JSONObject complete(Provider provider,String instructions,JSONObject input,JSONObject schema)throws Exception{
    String key=checkedKey(provider);
    if(provider==Provider.CLAUDE)return DeviceClaude.complete(key,instructions,input,schema);
    if(provider==Provider.GEMINI)return DeviceGemini.complete(key,instructions,input,schema);
    throw new IOException("invalid_planning_provider");
  }
}
