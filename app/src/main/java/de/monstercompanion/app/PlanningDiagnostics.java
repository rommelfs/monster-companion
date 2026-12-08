package de.monstercompanion.app;

import android.content.Context;
import android.os.Build;
import java.io.File;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

final class PlanningDiagnostics {
  private static final int LIMIT=20;
  private static final long RETENTION_SECONDS=TimeUnit.DAYS.toSeconds(7);

  private PlanningDiagnostics() {}

  private static File file(Context context){
    return new File(context.getFilesDir(),"planning-diagnostics.json");
  }

  static String outcome(Throwable error){
    if(error instanceof java.net.SocketTimeoutException)return "timeout";
    if(error instanceof java.net.UnknownHostException)return "dns_failure";
    if(error instanceof javax.net.ssl.SSLException)return "tls_failure";
    String message=error.getMessage();
    if(message!=null&&message.matches("(planning_provider|openai)_http_[45][0-9]{2}"))
      return "http_"+message.substring(message.length()-3);
    if(message!=null&&message.matches("(claude|gemini)_draft_(incomplete|missing|ambiguous)|inference_(incomplete|refused|failed)|planning_provider_changed"))
      return message;
    return "failed";
  }

  static synchronized void record(Context context,PlanningApiAccount.Provider provider,String stage,
      String outcome,long elapsedMs){
    try{
      long now=System.currentTimeMillis()/1000;
      JSONArray events=recent(context,now,LIMIT-1);
      events.put(new JSONObject().put("utc_epoch",now).put("provider",provider.name())
          .put("stage",stage).put("result",outcome).put("elapsed_ms",Math.max(0,elapsedMs)));
      ParentStore.write(file(context),events.toString());
    }catch(Exception ignored){}
  }

  private static JSONArray recent(Context context,long now,int limit)throws Exception{
    JSONArray events=new JSONArray();
    File file=file(context);
    if(!file.isFile())return events;
    JSONArray stored=new JSONArray(ParentStore.read(file));
    for(int i=Math.max(0,stored.length()-limit);i<stored.length();i++){
      JSONObject event=stored.getJSONObject(i);
      long time=event.getLong("utc_epoch");
      if(time<=now&&now-time<=RETENTION_SECONDS)events.put(event);
    }
    return events;
  }

  static synchronized String report(Context context)throws Exception{
    String version=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;
    return new JSONObject().put("report","Monster Companion planning diagnostics")
        .put("app_version",version).put("android_api",Build.VERSION.SDK_INT)
        .put("events",recent(context,System.currentTimeMillis()/1000,LIMIT)).toString(2);
  }

  static synchronized void clear(Context context){file(context).delete();}
}
