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
    int key =
        action.equals("play_pause")
            ? KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            : action.equals("play")
                ? KeyEvent.KEYCODE_MEDIA_PLAY
                : action.equals("pause")
                    ? KeyEvent.KEYCODE_MEDIA_PAUSE
                    : action.equals("next")
                        ? KeyEvent.KEYCODE_MEDIA_NEXT
                        : action.equals("previous") ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : 0;
    if (key == 0) return "Kein Musikbefehl erkannt";
    if (action.equals("pause") && !audio.isMusicActive())
      return "Keine laufende Musikwiedergabe erkannt · keine Aktion";
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    String label =
        action.equals("play")
            ? "Wiedergabe"
            : action.equals("pause")
                ? "Musikpause"
                : action.equals("next")
                    ? "Nächster Titel"
                    : action.equals("previous") ? "Vorheriger Titel" : "Wiedergabe/Pause";
    return label + " angefordert · aktiver Player";
  }
}
