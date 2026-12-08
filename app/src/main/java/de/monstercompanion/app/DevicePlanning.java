package de.monstercompanion.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.json.JSONArray;
import org.json.JSONObject;

/** Private, serialized Android runtime for the existing planning and calendar transactions. */
final class DevicePlanning {
  private static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
  private static final AtomicBoolean MAINTENANCE=new AtomicBoolean();
  private static final java.util.Set<String> DISPATCHED=ConcurrentHashMap.newKeySet();
  private static volatile long nextStatus, nextSync;
  private static boolean initialized;
  private static boolean recovered;
  private final Context app;
  private final DeviceChatGpt account;
  private final PlanningApiAccount apiAccount;

  DevicePlanning(Context context){
    app=context.getApplicationContext();
    account=new DeviceChatGpt(app);
    apiAccount=new PlanningApiAccount(app);
  }

  private static File root(Context context){return new File(context.getFilesDir(),"device-planning");}
  private static File active(Context context){return new File(root(context),"enabled");}
  static boolean enabled(Context context){return active(context).isFile();}
  private static File seed(Context context){return new File(context.getExternalFilesDir(null),"local-planning-seed.json");}
  static boolean canMigrate(Context context){return !enabled(context)&&seed(context).isFile();}

  static File file(Context context,String name){
    return new File(enabled(context)?root(context):context.getExternalFilesDir(null),name);
  }

  static void maintain(Context context){
    long now=SystemClock.elapsedRealtime();
    if(!enabled(context)||now<nextStatus||!MAINTENANCE.compareAndSet(false,true))return;
    Context app=context.getApplicationContext();
    WORKER.execute(()->{
      try{
        DevicePlanning worker=new DevicePlanning(app);
        long timer=SystemClock.elapsedRealtime();
        boolean sync=timer>=nextSync;
        worker.run(sync?"sync":"status",new JSONObject());
        if(sync)nextSync=timer+300000;
      }catch(Exception|LinkageError failure){
        nextSync=SystemClock.elapsedRealtime()+30000;
      }finally{
        nextStatus=SystemClock.elapsedRealtime()+6000;
        MAINTENANCE.set(false);
      }
    });
  }

  static void migrate(Context context,Consumer<Boolean> finished){
    DevicePlanning worker=new DevicePlanning(context);
    WORKER.execute(()->{
      boolean ok=false;
      try{
        if(!canMigrate(worker.app))throw new IOException("local_planner_already_initialized");
        ParentStore parent=new ParentStore(worker.app);
        JSONObject envelope=new JSONObject(ParentStore.read(seed(worker.app)));
        JSONObject claim=parent.verify(envelope);
        long now=System.currentTimeMillis()/1000, issued=claim.getLong("issued_at_epoch");
        if(claim.getInt("schema_version")!=1||!"local_planning_seed".equals(claim.getString("purpose"))
            ||!parent.state().getString("device_id").equals(claim.getString("device_id"))
            ||issued>now+5||claim.getLong("expires_at_epoch")<=now||claim.getLong("expires_at_epoch")>issued+1800)
          throw new SecurityException("invalid_planning_migration");
        worker.run("initialize",claim.getJSONObject("data"));
        ParentStore.write(active(worker.app),"1");
        ok=true;
      }catch(Exception|LinkageError failure){
        // Keep the installed configuration available when adoption fails.
      }
      boolean succeeded=ok;
      new Handler(Looper.getMainLooper()).post(()->finished.accept(succeeded));
    });
  }

  static void submit(Context context,String operation,JSONObject data){
    if(!enabled(context)||!("draft".equals(operation)||"import".equals(operation)))return;
    DevicePlanning worker=new DevicePlanning(context);
    String id=data.optString("request_id","");
    if(!id.isEmpty()&&!DISPATCHED.add(id))return;
    WORKER.execute(()->{
      try{worker.run(operation,data);}
      catch(Exception|LinkageError failure){worker.failed(operation,data);}
      finally{DISPATCHED.remove(id);nextStatus=0;}
    });
  }

  static boolean dispatched(String id){return DISPATCHED.contains(id);}

  private void failed(String operation,JSONObject data){
    try{
      String filename="draft".equals(operation)?"planning-status.json":"import-status.json";
      File target=file(app,filename);
      JSONObject status=target.isFile()?new JSONObject(ParentStore.read(target)):new JSONObject();
      JSONArray rows=status.optJSONArray("requests");
      if(rows==null){rows=new JSONArray();status.put("requests",rows);}
      JSONObject submitted="draft".equals(operation)?data:new JSONObject(data.getString("payload")).getJSONObject("request");
      String id=submitted.getString("request_id");
      for(int i=0;i<rows.length();i++)if(id.equals(rows.getJSONObject(i).optString("request_id")))return;
      JSONObject issue=new JSONObject().put("request_id",id).put("status","blocked")
          .put("message","Keine Bestätigung vom Gym Monster. Bitte Verbindung und Profil prüfen.");
      if("draft".equals(operation))issue.put("profile_id",submitted.getString("profile_id"));
      else{
        JSONObject review=submitted.getJSONObject("review");
        issue.put("profile_id",review.getString("profile_id")).put("plan_id",review.getString("plan_id"))
            .put("source_version",review.getInt("version")).put("status","rejected").put("error","local_planner_unavailable");
      }
      rows.put(issue);
      status.put("updated_at_epoch",System.currentTimeMillis()/1000);
      ParentStore.write(target,status.toString());
    }catch(Exception ignored){}
  }

  private void run(String operation,JSONObject input)throws Exception{
    if(!initialized){
      System.loadLibrary("monster_planner");
      File home=unpack();
      File certificates=new File(home,"android-trust.pem");
      if(!certificates.isFile())trustRoots(certificates);
      if(!initialize(home.getAbsolutePath(),certificates.getAbsolutePath()))throw new IOException("android_planner_init");
      initialized=true;
    }
    boolean recover=enabled(app)&&!recovered;
    JSONObject request=new JSONObject().put("root",root(app).getAbsolutePath()).put("op",operation).put("data",input).put("recover",recover);
    byte[] response=invoke(request.toString().getBytes(StandardCharsets.UTF_8));
    if(response==null||!new JSONObject(new String(response,StandardCharsets.UTF_8)).optBoolean("ok"))
      throw new IOException("local_planning_unavailable");
    if(recover)recovered=true;
  }

  private File unpack()throws Exception{
    int apk=app.getPackageManager().getPackageInfo(app.getPackageName(),0).versionCode;
    File directory=new File(root(app),"runtime-"+apk);
    File ready=new File(directory,"ready");
    if(ready.isFile())return directory;
    if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("runtime_directory");
    long length=0;
    try(ZipInputStream zip=new ZipInputStream(app.getAssets().open("device-planner.zip"))){
      byte[] buffer=new byte[32768];
      for(ZipEntry item;(item=zip.getNextEntry())!=null;){
        File output=new File(directory,item.getName());
        if(item.isDirectory()||!output.getCanonicalPath().startsWith(directory.getCanonicalPath()+File.separator))
          throw new IOException("runtime_path");
        File parent=output.getParentFile();
        if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("runtime_directory");
        if(output.exists()&&!output.delete())throw new IOException("runtime_extract");
        try(FileOutputStream file=new FileOutputStream(output)){
          for(int size;(size=zip.read(buffer))!=-1;){
            length+=size;
            if(length>100_000_000)throw new IOException("runtime_extract_size");
            file.write(buffer,0,size);
          }
        }
        if(item.getName().endsWith(".so")&&!output.setReadOnly())throw new IOException("runtime_permissions");
      }
    }
    ParentStore.write(ready,"1");
    return directory;
  }

  private static void trustRoots(File destination)throws Exception{
    TrustManagerFactory factory=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    factory.init((KeyStore)null);
    StringBuilder pem=new StringBuilder();
    for(TrustManager manager:factory.getTrustManagers())if(manager instanceof X509TrustManager){
      for(X509Certificate certificate:((X509TrustManager)manager).getAcceptedIssuers())
        pem.append("-----BEGIN CERTIFICATE-----\n").append(Base64.getMimeEncoder(64,new byte[]{'\n'}).encodeToString(certificate.getEncoded()))
            .append("\n-----END CERTIFICATE-----\n");
    }
    if(pem.length()==0)throw new IOException("android_trust_roots_missing");
    ParentStore.write(destination,pem.toString());
  }

  private JSONObject identity()throws Exception{
    return new LocalControlProfiles(app).current();
  }

  private byte[] plannerRequest(byte[] raw){
    try{
      JSONObject request=new JSONObject(new String(raw,StandardCharsets.UTF_8));
      JSONObject data=request.getJSONObject("data");
      Object result;
      PlanningApiAccount.Provider provider=apiAccount.selected();
      boolean useChatGpt=provider==PlanningApiAccount.Provider.CHATGPT;
      switch(request.getString("op")){
        case "parent_device":result=new ParentStore(app).localPlanningPair();break;
        case "parent_updates":result=parentUpdates();break;
        case "active_profile":result=identity();break;
        case "speediance_session":
          JSONObject current=identity();
          if(!current.getString("profile_id").equals(data.getString("profile_id")))
            throw new SecurityException("active_speediance_profile_changed");
          try(LocalAdb lease=LocalAdb.lease();LocalNativeProfile reader=new LocalNativeProfile()){
            result=reader.activePlanningSession(current);
          }
          break;
        case "chatgpt_status":result=useChatGpt?account.connected():apiAccount.configured();break;
        case "chatgpt_models":result=useChatGpt?account.planningModels():apiAccount.models(provider);break;
        case "chatgpt_draft":
          String model=data.getString("model");
          if(useChatGpt?(DeviceClaude.MODEL.equals(model)||DeviceGemini.MODEL.equals(model)):!provider.model.equals(model))
            throw new SecurityException("planning_provider_changed");
          String instructions=data.getString("instructions");
          JSONObject input=data.getJSONObject("input"), schema=data.getJSONObject("schema");
          long began=android.os.SystemClock.elapsedRealtime();
          try{
            result=useChatGpt?account.completeDraft(model,data.isNull("effort")?"":data.getString("effort"),instructions,input,schema):
                apiAccount.complete(provider,instructions,input,schema);
            PlanningDiagnostics.record(app,provider,"provider_response","ok",android.os.SystemClock.elapsedRealtime()-began);
          }catch(Exception failure){
            PlanningDiagnostics.record(app,provider,"provider_response",PlanningDiagnostics.outcome(failure),android.os.SystemClock.elapsedRealtime()-began);
            throw failure;
          }
          break;
        case "planning_diagnostic":
          String stage=data.getString("stage"), outcome=data.getString("outcome");
          if(!stage.matches("draft_pipeline|calendar_pipeline")||!outcome.matches("ok|blocked"))
            throw new SecurityException("invalid_diagnostic_event");
          PlanningDiagnostics.record(app,provider,stage,outcome,data.getLong("elapsed_ms"));
          result=true;
          break;
        default:throw new SecurityException("device_planning_operation");
      }
      return new JSONObject().put("ok",true).put("result",result).toString().getBytes(StandardCharsets.UTF_8);
    }catch(Exception|LinkageError failure){
      return "{\"ok\":false,\"error\":\"device_planning_unavailable\"}".getBytes(StandardCharsets.UTF_8);
    }
  }

  private JSONObject parentUpdates()throws Exception{
    File external=app.getExternalFilesDir(null);
    File policy=new File(external,"family-policy.json"),receipts=new File(external,"parent-approvals.json");
    JSONObject updates=new JSONObject();
    if(policy.isFile())updates.put("policy",new JSONObject(ParentStore.read(policy)));
    if(receipts.isFile())updates.put("receipts",new JSONArray(ParentStore.read(receipts)));
    return updates;
  }

  private static native boolean initialize(String home,String certificates);
  private native byte[] invoke(byte[] request);
}
