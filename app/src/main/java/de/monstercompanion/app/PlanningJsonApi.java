package de.monstercompanion.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class PlanningJsonApi {
  private PlanningJsonApi() {}

  static JSONObject post(String endpoint,String keyHeader,String apiKey,String versionHeader,
      String version,JSONObject body)throws Exception {
    HttpURLConnection connection=(HttpURLConnection)new URL(endpoint).openConnection();
    try {
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(10000);
      connection.setReadTimeout(60000);
      connection.setRequestMethod("POST");
      connection.setRequestProperty(keyHeader,apiKey);
      if(versionHeader!=null)connection.setRequestProperty(versionHeader,version);
      connection.setRequestProperty("Content-Type","application/json");
      connection.setDoOutput(true);
      byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);
      connection.setFixedLengthStreamingMode(payload.length);
      try(OutputStream stream=connection.getOutputStream()){stream.write(payload);}
      int status=connection.getResponseCode();
      if(status!=200)throw new IOException("planning_provider_http_"+status);
      try(InputStream stream=connection.getInputStream()){
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        for(int count;(count=stream.read(buffer))!=-1;){
          if(output.size()+count>1_000_000)throw new IOException("planning_response_too_large");
          output.write(buffer,0,count);
        }
        return new JSONObject(new String(output.toByteArray(),StandardCharsets.UTF_8));
      }
    }finally{connection.disconnect();}
  }
}
