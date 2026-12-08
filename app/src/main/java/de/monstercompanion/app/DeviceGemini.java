package de.monstercompanion.app;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;

final class DeviceGemini {
  static final String MODEL="gemini-3.8-flash";
  private DeviceGemini() {}

  static JSONObject request(String instructions,JSONObject input,JSONObject schema)throws Exception{
    return new JSONObject().put("systemInstruction",text(instructions))
        .put("contents",new JSONArray().put(text(input.toString()).put("role","user")))
        .put("generationConfig",new JSONObject().put("maxOutputTokens",8192)
            .put("responseMimeType","application/json").put("responseJsonSchema",schema));
  }

  private static JSONObject text(String value)throws Exception{
    return new JSONObject().put("parts",new JSONArray().put(new JSONObject().put("text",value)));
  }

  static JSONObject parse(JSONObject response)throws Exception{
    JSONArray candidates=response.optJSONArray("candidates");
    if(candidates==null||candidates.length()!=1)throw new IOException("gemini_draft_missing");
    JSONObject candidate=candidates.getJSONObject(0);
    if(!"STOP".equals(candidate.optString("finishReason")))throw new IOException("gemini_draft_incomplete");
    JSONArray parts=candidate.getJSONObject("content").getJSONArray("parts");
    StringBuilder result=new StringBuilder();
    for(int i=0;i<parts.length();i++){
      JSONObject part=parts.getJSONObject(i);
      if(!part.optBoolean("thought"))result.append(part.getString("text"));
    }
    return new JSONObject(result.toString());
  }

  static JSONObject complete(String apiKey,String instructions,JSONObject input,JSONObject schema)throws Exception{
    return parse(PlanningJsonApi.post("https://generativelanguage.googleapis.com/v1beta/models/"+MODEL+":generateContent",
        "x-goog-api-key",apiKey,null,null,request(instructions,input,schema)));
  }
}
