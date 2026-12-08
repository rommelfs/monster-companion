package de.monstercompanion.app;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;

/** Anthropic Messages API adapter for the existing adult draft pipeline. */
final class DeviceClaude {
  static final String MODEL = "claude-haiku-5-5";
  private DeviceClaude() {}

  static JSONObject request(String instructions, JSONObject input, JSONObject schema) throws Exception {
    return new JSONObject().put("model", MODEL).put("max_tokens", 4096)
        .put("system", instructions)
        .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", input.toString())))
        .put("output_config", new JSONObject().put("format",
            new JSONObject().put("type", "json_schema").put("schema", schema)));
  }

  static JSONObject parse(JSONObject response) throws Exception {
    if (!"end_turn".equals(response.optString("stop_reason")))
      throw new IOException("claude_draft_incomplete");
    JSONArray content = response.getJSONArray("content");
    String text = null;
    for (int i = 0; i < content.length(); i++) {
      JSONObject block = content.getJSONObject(i);
      if ("text".equals(block.optString("type"))) {
        if (text != null) throw new IOException("claude_draft_ambiguous");
        text = block.getString("text");
      }
    }
    if (text == null) throw new IOException("claude_draft_missing");
    return new JSONObject(text);
  }

  static JSONObject complete(String apiKey, String instructions, JSONObject input, JSONObject schema)throws Exception {
    return parse(PlanningJsonApi.post("https://api.anthropic.com/v1/messages", "x-api-key",
        apiKey, "anthropic-version", "2023-06-01", request(instructions,input,schema)));
  }
}
