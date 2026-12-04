package de.monstercompanion.app;
import android.os.*;
import android.widget.*;
import org.json.JSONObject;
/** Own compact player with account-verified native Spotify wrapper. No passwords or PINs. */
public class MusicActivity extends CompanionDialogActivity {
 SpotifyControlStore wrapper;TextView account,feedback,profileCaption;String profileId="";final Handler handler=new Handler();boolean foreground;
 final Runnable poll=()->{refresh();if(foreground)handler.postDelayed(this.poll,2000);};
 @Override public void onCreate(Bundle state){super.onCreate(state);wrapper=new SpotifyControlStore(this);LinearLayout body=NativeFlow.column(this);body.setPadding(units(20),units(8),units(20),units(16));
  JSONObject profile=new ActiveProfileStore(this).current();String name=profile==null?"Profil wird geprüft":profile.optString("display_name");if(profile!=null)profileId=profile.optString("profile_id");
  body.addView(NativeFlow.heading(this,"Spotify",26));profileCaption=NativeFlow.text(this,"Speediance: "+name,14,NativeFlow.MUTED);body.addView(profileCaption);NativeFlow.gap(body,8);
  account=NativeFlow.text(this,"Spotify-Konto wird geprüft …",14,NativeFlow.WARNING);body.addView(account);
  feedback=NativeFlow.text(this,"",13,NativeFlow.MUTED);body.addView(feedback);
  LinearLayout row=new LinearLayout(this);String[] actions={"previous","play_pause","next"},labels={"Zurück","Play / Pause","Weiter"};for(int i=0;i<actions.length;i++){final String action=actions[i];Button b=NativeFlow.button(this,labels[i],false,()->feedback.setText(MusicCommands.run(this,action)));row.addView(b,new LinearLayout.LayoutParams(0,units(56),1));}body.addView(row);NativeFlow.gap(body,8);
  LinearLayout volume=new LinearLayout(this);for(String action:new String[]{"down","up"}){Button b=NativeFlow.button(this,action.equals("down")?"Leiser":"Lauter",false,()->feedback.setText(MusicCommands.run(this,action)));volume.addView(b,new LinearLayout.LayoutParams(0,units(48),1));}body.addView(volume);
  body.addView(NativeFlow.button(this,"Spotify-Konto prüfen / wechseln",false,()->prepare(true)));
  body.addView(NativeFlow.button(this,"Spotify-App · Vollbild / Anmeldung",false,()->{feedback.setText(SpotifyWrapper.fullScreen(this));finish();}));
  body.addView(NativeFlow.button(this,"Zurück zu Speediance",true,()->{SpeedianceNavigation.open(this);finish();}));
  ScrollView scroll=new ScrollView(this);scroll.addView(body);dialogContent("Musik",scroll);prepare(false);
 }
 void prepare(boolean retry){if(profileId.isEmpty())return;try{if(retry||!wrapper.ready(profileId))wrapper.request(profileId,"prepare",retry);}catch(Exception setup){feedback.setText("Dieses Spotify-Konto muss noch zugeordnet und auf dem Gerät angemeldet werden.");}refresh();}
 void refresh(){if(account==null)return;JSONObject active=new ActiveProfileStore(this).current();if(active==null){account.setText("Speediance-Profil nicht bestätigt · bitte erneut öffnen");return;}
  if(!profileId.equals(active.optString("profile_id"))){profileId=active.optString("profile_id");profileCaption.setText("Speediance: "+active.optString("display_name"));prepare(false);return;}
  String label=wrapper.label(profileId);JSONObject last=wrapper.latest();
  account.setText(label.isEmpty()?"Spotify-Konto noch nicht verbunden":wrapper.ready(profileId)?"Spotify-Konto: "+label:wrapper.pending(profileId)?"Spotify-Konto wird vorbereitet …":"Spotify-Anmeldung oder Kontowechsel erforderlich");
  if(last!=null&&profileId.equals(last.optString("profile_id"))&&"blocked".equals(last.optString("status")))feedback.setText(last.optString("error").contains("pin")||last.optString("error").contains("login")?"Spotify-Anmeldung oder dortige PIN erforderlich. Danach erneut prüfen.":last.optString("error").contains("media")?"Spotify hat den Medienbefehl nicht bestätigt. Bitte erneut versuchen.":"Spotify-Kontoprüfung unterbrochen · erneut prüfen / wechseln.");
  else {
   try{JSONObject receipt=new JSONObject(ParentStore.read(new java.io.File(getExternalFilesDir(null),"music-command-status.json")));if(System.currentTimeMillis()/1000-receipt.optLong("at_epoch",0)<30)feedback.setText(receipt.optString("result"));else if(wrapper.ready(profileId)&&!wrapper.pending(profileId))feedback.setText("");}catch(Exception ignored){}
  }
 }
 @Override protected void onStart(){super.onStart();getWindow().setLayout(Math.min(units(460),(int)(getResources().getDisplayMetrics().widthPixels*.9)),Math.min(units(560),(int)(getResources().getDisplayMetrics().heightPixels*.75)));}
 @Override protected void onResume(){super.onResume();foreground=true;handler.post(poll);}
 @Override protected void onPause(){foreground=false;handler.removeCallbacks(poll);super.onPause();}
}
