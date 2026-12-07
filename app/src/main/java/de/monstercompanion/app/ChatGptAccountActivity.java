package de.monstercompanion.app;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** An explicit owner sign-in using the handset's browser and a temporary loopback callback. */
public final class ChatGptAccountActivity extends CompanionDialogActivity {
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private volatile ServerSocket listener;
  private volatile boolean closed;
  private DeviceChatGpt account;
  private Button connect,replace,check,disconnect;
  private TextView status;

  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    account=new DeviceChatGpt(this);
    LinearLayout body=NativeFlow.column(this);
    body.setPadding(units(20),units(8),units(20),units(12));
    status=NativeFlow.text(this,"ChatGPT-Konto auf diesem Gerät",15,NativeFlow.TEXT);
    status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
    body.addView(status);
    NativeFlow.gap(body,8);
    body.addView(NativeFlow.text(this,"Die Anmeldung verwendet deinen ChatGPT-Plan. Nach Übernahme der bestehenden Profile kann das Gym Monster Entwürfe erstellen und geprüfte Trainings im Speediance-Kalender speichern.",14,NativeFlow.MUTED));
    NativeFlow.gap(body,12);
    connect=action(body,"Continue with ChatGPT",true,()->startLogin(false));
    replace=action(body,"Anderes Konto verbinden",false,()->startLogin(true));
    check=action(body,"Verbindung prüfen",false,this::check);
    disconnect=action(body,"Abmelden",false,this::signOut);
    if(DevicePlanning.canMigrate(this)){
      Button migrate=NativeFlow.button(this,"Planungsdaten aufs Gym Monster übernehmen",false,()->{});
      migrate.setOnClickListener(v->{
        migrate.setEnabled(false);
        status.setText("Die bestehenden Profile und Pläne werden übernommen …");
        DevicePlanning.migrate(this,success->{
          if(closed)return;
          status.setText(success?"Planung und Kalender laufen auf dem Gym Monster. Öffne den Trainingsdialog erneut.":"Planungsdaten konnten nicht übernommen werden.");
          migrate.setEnabled(!success);
          if(success)DevicePlanning.maintain(this);
        });
      });
      body.addView(migrate,new LinearLayout.LayoutParams(-1,-2));
      NativeFlow.gap(body,6);
    }
    action(body,"ChatGPT-Nutzung verwalten",false,()->{
      try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(DeviceChatGpt.USAGE)));}
      catch(ActivityNotFoundException noBrowser){status.setText("ChatGPT-Nutzung in den ChatGPT-Einstellungen öffnen.");}
    });
    controls(false);
    if(account.connected())status.setText("ChatGPT-Konto auf dem Gym Monster gespeichert.");
    ScrollView scroll=new ScrollView(this);
    scroll.addView(body);
    dialogContent("ChatGPT-Konto",scroll);
  }

  private Button action(LinearLayout body,String title,boolean primary,Runnable work){
    Button button=NativeFlow.button(this,title,primary,work);
    body.addView(button,new LinearLayout.LayoutParams(-1,units(48)));
    NativeFlow.gap(body,6);
    return button;
  }

  private void controls(boolean pending){
    boolean connected=account.connected();
    connect.setEnabled(!pending);
    replace.setVisibility(!connected&&account.hasRegistration()?android.view.View.VISIBLE:android.view.View.GONE);
    replace.setEnabled(!pending&&!connected);
    check.setEnabled(!pending&&connected);
    disconnect.setEnabled(!pending&&connected);
  }

  private void finishWork(String message){
    runOnUiThread(()->{
      if(closed)return;
      status.setText(message);
      controls(false);
    });
  }

  private void check(){
    controls(true);
    status.setText("ChatGPT-Verbindung wird geprüft …");
    worker.execute(()->{
      try{
        int models=account.availableModelCount();
        String email=account.savedEmail();
        finishWork("ChatGPT-Plan verbunden"+(email.isEmpty()?"":" · "+email)+" · "+models+" verfügbare Modelle");
      }catch(Exception unavailable){
        finishWork("ChatGPT-Plan gerade nicht bestätigt. Bitte Verbindung prüfen oder erneut anmelden.");
      }
    });
  }

  private void signOut(){
    controls(true);
    worker.execute(()->{
      try{
        boolean revoked=account.signOut();
        finishWork(revoked?"Auf diesem Gerät abgemeldet.":"Auf diesem Gerät abgemeldet. Die Bestätigung von ChatGPT steht aus.");
      }catch(Exception failure){finishWork("Abmeldung konnte nicht abgeschlossen werden.");}
    });
  }

  private void startLogin(boolean newAccount){
    controls(true);
    status.setText("Anmeldung wird geöffnet …");
    worker.execute(()->{
      try(ServerSocket server=new ServerSocket()){
        listener=server;
        if(closed)return;
        server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),2);
        server.setSoTimeout(1000);
        DeviceChatGpt.Attempt attempt=account.begin(server.getLocalPort(),newAccount);
        runOnUiThread(()->{
          if(closed)return;
          try{
            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(attempt.url)).addCategory(Intent.CATEGORY_BROWSABLE));
            status.setText("Anmeldung im Browser abschließen und danach hierher zurückkehren.");
          }catch(ActivityNotFoundException unavailable){
            closeListener();
            finishWork("Auf dem Gym Monster ist kein Browser für die ChatGPT-Anmeldung verfügbar.");
          }
        });
        String outcome=listen(server,attempt);
        if(outcome!=null)finishWork(outcome);
      }catch(Exception failure){
        if(!closed&&listener!=null)finishWork("ChatGPT-Anmeldung konnte nicht abgeschlossen werden.");
      }finally{listener=null;}
    });
  }

  private String listen(ServerSocket server,DeviceChatGpt.Attempt attempt)throws Exception{
    long deadline=SystemClock.elapsedRealtime()+5*60*1000;
    while(!closed&&!server.isClosed()&&SystemClock.elapsedRealtime()<deadline){
      try(Socket socket=server.accept()){
        socket.setSoTimeout(2500);
        Uri callback=null;
        try{callback=readCallback(socket.getInputStream(),server.getLocalPort(),attempt.state);}
        catch(IOException invalid){respond(socket,false,"Diese Rückmeldung gehört zu keiner aktiven Anmeldung.");}
        if(callback==null)continue;
        if(closed||server.isClosed()||SystemClock.elapsedRealtime()>=deadline)return null;
        if(callback.getQueryParameter("error")!=null){
          respond(socket,false,"Die Freigabe wurde nicht erteilt. Kehre zu Monster Companion zurück.");
          return "ChatGPT-Freigabe wurde nicht erteilt.";
        }
        try{
          account.connect(attempt,callback.getQueryParameter("code"),callback.getQueryParameter("client_id"),()->!closed);
        }catch(Exception failed){
          respond(socket,false,"Anmeldung fehlgeschlagen. Kehre zu Monster Companion zurück.");
          return "ChatGPT-Anmeldung konnte nicht bestätigt werden. Bitte erneut versuchen.";
        }
        respond(socket,true,"Anmeldung gespeichert. Kehre zu Monster Companion zurück.");
        try{
          account.availableModelCount();
          return "ChatGPT-Plan auf dem Gym Monster verbunden.";
        }catch(Exception unavailable){return "Konto verbunden. Die Modellverbindung konnte noch nicht bestätigt werden.";}
      }catch(java.net.SocketTimeoutException waiting){
        // Keep the listener available until the single authorization attempt expires.
      }
    }
    return server.isClosed()||closed?null:"Die ChatGPT-Anmeldung ist abgelaufen.";
  }

  static Uri readCallback(InputStream in,int port,String state)throws IOException{
    long deadline=SystemClock.elapsedRealtime()+2500;
    String[] request=line(in,deadline).split(" ",-1);
    if(request.length!=3||!"GET".equals(request[0])||!request[2].matches("HTTP/1\\.[01]")
        ||!request[1].startsWith(DeviceChatGpt.CALLBACK_PATH+"?"))throw new IOException("invalid_callback");
    String host=null;
    for(int count=0;count<32;count++){
      String header=line(in,deadline);
      if(header.isEmpty()){
        if(!("127.0.0.1:"+port).equals(host))throw new IOException("wrong_host");
        Uri target=Uri.parse(request[1]);
        if(!DeviceChatGpt.CALLBACK_PATH.equals(target.getPath())||target.getFragment()!=null
            ||target.getQueryParameters("state").size()!=1
            ||!DeviceChatGpt.sameSecret(state,target.getQueryParameter("state")))throw new IOException("wrong_state");
        for(String key:target.getQueryParameterNames())
          if(target.getQueryParameters(key).size()!=1)throw new IOException("duplicate_parameter");
        if((target.getQueryParameter("code")==null)==(target.getQueryParameter("error")==null))
          throw new IOException("missing_or_ambiguous_callback");
        return target;
      }
      if(header.regionMatches(true,0,"Host:",0,5)){
        if(host!=null)throw new IOException("duplicate_host");
        host=header.substring(5).trim();
      }
    }
    throw new IOException("oversize_callback");
  }

  private static String line(InputStream in,long deadline)throws IOException{
    ByteArrayOutputStream line=new ByteArrayOutputStream();
    for(int i=0;i<8192&&SystemClock.elapsedRealtime()<deadline;i++){
      int value=in.read();
      if(value<0)break;
      if(value=='\n')return new String(line.toByteArray(),StandardCharsets.US_ASCII).trim();
      line.write(value);
    }
    throw new IOException("invalid_request_line");
  }

  private static void respond(Socket socket,boolean ok,String text){
    try{
      byte[] body=text.getBytes(StandardCharsets.UTF_8);
      String headers="HTTP/1.1 "+(ok?"200 OK":"400 Bad Request")+"\r\nContent-Type: text/plain; charset=utf-8\r\n"
          +"Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n";
      try(OutputStream output=socket.getOutputStream()){
        output.write(headers.getBytes(StandardCharsets.US_ASCII));
        output.write(body);
      }
    }catch(IOException ignored){}
  }

  private void closeListener(){
    ServerSocket server=listener;
    if(server!=null)try{server.close();}catch(IOException ignored){}
  }

  @Override protected void onDestroy(){
    closed=true;
    closeListener();
    worker.shutdownNow();
    super.onDestroy();
  }
}
