package de.monstercompanion.app;
import android.os.*;
import android.widget.*;
import org.json.JSONObject;

/** Local account-name setup for the currently authenticated native user only. Never asks for a PIN. */
public final class SpotifyBindingActivity extends CompanionDialogActivity {
 String profileId="";EditText name;TextView caption,feedback;Button save;
 final Handler main=new Handler(Looper.getMainLooper());
 @Override public void onCreate(Bundle state){super.onCreate(state);
  LinearLayout body=NativeFlow.column(this);body.setPadding(units(20),units(8),units(20),units(20));
  caption=NativeFlow.text(this,"Angemeldeter Speediance-Benutzer wird geprüft …",15,NativeFlow.TEXT);body.addView(caption);
  body.addView(NativeFlow.text(this,"Spotify-Kontoname wie im Spotify-Kontenmenü angezeigt. Kein Passwort und keine PIN.",13,NativeFlow.MUTED));
  name=new EditText(this);name.setSingleLine(true);name.setTextColor(NativeFlow.TEXT);name.setHint("Spotify-Kontoname");body.addView(name);
  feedback=NativeFlow.text(this,"",13,NativeFlow.MUTED);body.addView(feedback);
  save=NativeFlow.button(this,"Zuordnung auf diesem Gerät speichern",true,this::save);save.setEnabled(false);body.addView(save);
  ScrollView scroll=new ScrollView(this);scroll.addView(body);dialogContent("Spotify-Konto zuordnen",scroll);
  LocalSpotifyController.worker.execute(()->{try{
   JSONObject profile=LocalSpotifyController.readProfile(this);String id=profile.getString("profile_id"),label=new SpotifyControlStore(this).label(id);
   main.post(()->{if(isFinishing()||isDestroyed())return;profileId=id;caption.setText("Speediance · "+profile.optString("display_name"));name.setText(label);save.setEnabled(true);});
  }catch(Exception error){main.post(()->feedback.setText("Speediance-Benutzer nicht bestätigt · Zuordnung bleibt unverändert"));}});
 }
 void save(){
  if(profileId.isEmpty()||LocalSpotifyController.busy()){feedback.setText("Benutzerprüfung oder Spotify-Kontoprüfung läuft noch …");return;}
  String expected=profileId,label=name.getText().toString().trim();save.setEnabled(false);
  LocalSpotifyController.worker.execute(()->{String message;boolean ok=false;
   try{synchronized(LocalDeviceControl.LOCK){JSONObject current=LocalSpotifyController.readProfile(this);if(!expected.equals(current.getString("profile_id")))throw new SecurityException("Speediance-Benutzer hat gewechselt");new SpotifyControlStore(this).saveMapping(expected,label);}message="Zuordnung gespeichert · danach Konto prüfen / verbinden";ok=true;}
   catch(Exception failure){message=failure.getMessage()==null?"Zuordnung nicht gespeichert":failure.getMessage();}
   final String text=message;final boolean saved=ok;main.post(()->{if(isFinishing()||isDestroyed())return;if(saved){Toast.makeText(this,text,Toast.LENGTH_LONG).show();finish();}else{feedback.setText(text);save.setEnabled(true);}});
  });
 }
 @Override protected void onDestroy(){main.removeCallbacksAndMessages(null);super.onDestroy();}
}
