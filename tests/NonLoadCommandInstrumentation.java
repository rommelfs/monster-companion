package de.monstercompanion.app;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.WindowManager;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.util.Map;
import java.util.regex.*;
import org.json.*;

/** Fixed non-load test list. No training dispatcher or load action is invoked. */
public final class NonLoadCommandInstrumentation extends Instrumentation {
  JSONArray cases=new JSONArray();UiAutomation automation;Context context;
  @Override public void onCreate(Bundle args){super.onCreate(args);start();}
  void record(String name,String status,String detail)throws Exception{cases.put(new JSONObject().put("name",name).put("status",status).put("detail",detail));}
  int rotation(){return ((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();}
  int actualRotation()throws Exception{
    ParcelFileDescriptor fd=automation.executeShellCommand("dumpsys window displays");
    try(FileInputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd);ByteArrayOutputStream out=new ByteArrayOutputStream()){
      byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))>0){if(out.size()+n>1000000)throw new IllegalStateException("Window report limit");out.write(buffer,0,n);}
      Matcher match=Pattern.compile("mRotation=(\\d+)").matcher(out.toString("UTF-8"));return match.find()?Integer.parseInt(match.group(1)):-1;
    }
  }
  String media()throws Exception{
    ParcelFileDescriptor fd=automation.executeShellCommand("dumpsys media_session");
    try(FileInputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd);ByteArrayOutputStream out=new ByteArrayOutputStream()){
      byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))>0){if(out.size()+n>1000000)throw new IllegalStateException("Media report limit");out.write(buffer,0,n);}return out.toString("UTF-8");
    }
  }
  static final class Player {int state=-1;long position=-1;String track="";}
  Player player()throws Exception{
    String raw=media();int index=raw.indexOf("package=com.spotify.music");Player value=new Player();if(index<0)return value;
    String section=raw.substring(index);int next=section.indexOf("package=",8);if(next>=0)section=section.substring(0,next);
    Matcher state=Pattern.compile("PlaybackState \\{state=(\\d+), position=(-?\\d+)").matcher(section);if(state.find()){value.state=Integer.parseInt(state.group(1));value.position=Long.parseLong(state.group(2));}
    Matcher track=Pattern.compile("description=([^\\r\\n]+)").matcher(section);if(track.find())value.track=track.group(1);return value;
  }
  Player waitState(int expected)throws Exception{Player state=player();long deadline=SystemClock.uptimeMillis()+15000;while(state.state!=expected&&SystemClock.uptimeMillis()<deadline){SystemClock.sleep(200);state=player();}return state;}
  void music()throws Exception{
    Player baseline=player();JSONObject profile=LocalSpotifyController.readProfile(context);
    boolean ready=profile!=null&&new SpotifyControlStore(context).ready(profile.optString("profile_id"));
    if(!ready){record("spotify_play_next_previous","not_run","Current profile/account not verified; no playback request queued");String result=VoiceCommands.run(context,"pause");record("spotify_pause",waitState(2).state==2?"passed":"failed",result);return;}
    try{
      String result=VoiceCommands.run(context,VoiceCommands.classify("Spiele bitte die Musik ab"));Player playing=waitState(3);record("spotify_play",playing.state==3?"passed":"failed",result);
      if(playing.state!=3)return;
      for(String phrase:new String[]{"Nächster Titel","Vorheriger Titel"}){
        String action=VoiceCommands.classify(phrase);Player before=player();String message=VoiceCommands.run(context,action);Player after=before;long deadline=SystemClock.uptimeMillis()+3500;
        while(after.track.equals(before.track)&&after.position>=before.position-1000&&SystemClock.uptimeMillis()<deadline){SystemClock.sleep(250);after=player();}
        record("spotify_"+action,!after.track.equals(before.track)||after.position<before.position-1000?"passed":"unconfirmed",message+"; actual track/position change="+(!after.track.equals(before.track)||after.position<before.position-1000));
      }
      String pause=VoiceCommands.run(context,VoiceCommands.classify("Pausiere bitte die Musik"));record("spotify_pause",waitState(2).state==2?"passed":"failed",pause);
    }finally{
      // Restore initial playing/paused state, without forcing a new account request.
      if(baseline.state==3){MusicCommands.dispatchSpotify(context,"play");waitState(3);}
      else {MusicCommands.dispatchSpotify(context,"pause");waitState(2);}
    }
  }
  void volume()throws Exception{
    AudioManager audio=context.getSystemService(AudioManager.class);int before=audio.getStreamVolume(AudioManager.STREAM_MUSIC),max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
    try{
      String first=before<max?"up":"down",second=first.equals("up")?"down":"up";
      String one=VoiceCommands.run(context,first);int changed=audio.getStreamVolume(AudioManager.STREAM_MUSIC);String two=VoiceCommands.run(context,second);int restored=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
      record("volume_up_down_restore",changed!=before&&restored==before?"passed":"unconfirmed",one+"; "+two+"; original="+before+" changed="+changed+" restored="+restored);
    }finally{audio.setStreamVolume(AudioManager.STREAM_MUSIC,before,0);}
  }
  void screen()throws Exception{
    int before=rotation(),auto=Settings.System.getInt(context.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,1),user=Settings.System.getInt(context.getContentResolver(),Settings.System.USER_ROTATION,0);
    if(!Settings.System.canWrite(context)){record("screen_rotate_restore","not_run","Write settings permission absent");return;}
    SharedPreferences prefs=context.getSharedPreferences("screen_rotation",0);Map<String,?> original=prefs.getAll();
    try{
      String first=VoiceCommands.run(context,VoiceCommands.classify("Bildschirm drehen"));SystemClock.sleep(1500);int changed=rotation(),global=actualRotation(),firstAuto=Settings.System.getInt(context.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,-1),firstUser=Settings.System.getInt(context.getContentResolver(),Settings.System.USER_ROTATION,-1);
      String second=VoiceCommands.run(context,VoiceCommands.classify("Flip screen"));SystemClock.sleep(1500);
      boolean restored=rotation()==before&&Settings.System.getInt(context.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,-1)==auto&&Settings.System.getInt(context.getContentResolver(),Settings.System.USER_ROTATION,-1)==user;
      record("screen_rotate_restore",changed!=before&&restored?"passed":"failed",first+"; "+second+"; original="+before+" changed="+changed+" global="+global+" firstAuto="+firstAuto+" firstUser="+firstUser+" restored="+rotation());
    }finally{
      Settings.System.putInt(context.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,0);
      Settings.System.putInt(context.getContentResolver(),Settings.System.USER_ROTATION,user);
      Settings.System.putInt(context.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,auto);
      SharedPreferences.Editor edit=prefs.edit().clear();for(Map.Entry<String,?> e:original.entrySet()){if(e.getValue() instanceof Boolean)edit.putBoolean(e.getKey(),(Boolean)e.getValue());else if(e.getValue() instanceof Integer)edit.putInt(e.getKey(),(Integer)e.getValue());}edit.commit();
    }
  }
  @Override public void onStart(){Bundle result=new Bundle();context=getTargetContext();automation=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
    try{
      record("load_on","excluded","Never executed by this suite");
      try{volume();}catch(Throwable e){record("volume_up_down_restore","failed",e.getClass().getSimpleName());}
      try{music();}catch(Throwable e){record("spotify","failed",e.getClass().getSimpleName());}
      record("screen_settings_only","excluded","Legacy settings-only path; actual rotation is tested through paired OverlayService control");
      result.putString("cases",cases.toString());result.putBoolean("training_started",false);result.putBoolean("load_activated",false);finish(-1,result);
    }catch(Throwable failure){result.putString("error",failure.toString());finish(0,result);}
  }
}
