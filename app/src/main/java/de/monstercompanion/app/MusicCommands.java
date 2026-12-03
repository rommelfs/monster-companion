package de.monstercompanion.app;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.view.KeyEvent;

public final class MusicCommands {
  private MusicCommands() {}

  public static String run(Context c, String action) {
    AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    if (action.equals("open")) return SpotifyWrapper.controls(c);
    if (action.equals("up") || action.equals("down")) {
      int before = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
      audio.adjustStreamVolume(
          AudioManager.STREAM_MUSIC,
          action.equals("up") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
          AudioManager.FLAG_SHOW_UI);
      int after = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
      return after == before
          ? "Medienlautstärke unverändert · Grenze oder feste Ausgabe"
          : "Medienlautstärke " + after + "/" + audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
    }
    if(!action.equals("pause")){
      org.json.JSONObject profile=new ActiveProfileStore(c).current();
      if(profile==null)return "Speediance-Profil nicht bestätigt · Musik unverändert";
      SpotifyControlStore wrapper=new SpotifyControlStore(c);String pid=profile.optString("profile_id");
      if(!wrapper.ready(pid)){
        try{wrapper.request(pid,action,true);return "Spotify-Konto wird geprüft · kurz warten";}
        catch(Exception missing){return "Spotify-Konto noch nicht verbunden · Spotify-Steuerung öffnen";}
      }
    }
    return dispatchSpotify(c,action);
  }
  static String dispatchSpotify(Context c,String action){
    int key=action.equals("play")?KeyEvent.KEYCODE_MEDIA_PLAY:action.equals("pause")?KeyEvent.KEYCODE_MEDIA_PAUSE:action.equals("play_pause")?KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:action.equals("next")?KeyEvent.KEYCODE_MEDIA_NEXT:action.equals("previous")?KeyEvent.KEYCODE_MEDIA_PREVIOUS:0;
    if(key==0)return "Kein Musikbefehl erkannt";
    android.content.Intent query=new android.content.Intent(android.content.Intent.ACTION_MEDIA_BUTTON).setPackage("com.spotify.music");java.util.List<android.content.pm.ResolveInfo> receivers=c.getPackageManager().queryBroadcastReceivers(query,0);android.content.pm.ActivityInfo receiver=null;
    for(android.content.pm.ResolveInfo item:receivers)if(item.activityInfo!=null&&item.activityInfo.exported&&item.activityInfo.enabled&&"com.spotify.music".equals(item.activityInfo.packageName)){if(receiver!=null)return "Spotify-Medientaste nicht eindeutig";receiver=item.activityInfo;}
    if(receiver==null)return "Spotify-Medientasten nicht verfügbar · Spotify öffnen";
    try{android.content.ComponentName target=new android.content.ComponentName(receiver.packageName,receiver.name);for(int direction:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP})c.sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_MEDIA_BUTTON).setComponent(target).putExtra(android.content.Intent.EXTRA_KEY_EVENT,new KeyEvent(direction,key)));return "Spotify-Befehl angefordert";}catch(SecurityException denied){return "Spotify nimmt die Medientaste nicht an";}
  }
}
