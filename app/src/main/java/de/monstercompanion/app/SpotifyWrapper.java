package de.monstercompanion.app;
import android.content.*;
/** Own control window and explicit native-app escape. Never claims to switch Spotify identities. */
final class SpotifyWrapper {
 static String controls(Context context){
  if(!android.provider.Settings.canDrawOverlays(context))return "Bitte zuerst Einblenden über anderen Apps erlauben";
  context.startForegroundService(new Intent(context,OverlayService.class).setAction("show_spotify_player"));
  return "Spotify-Steuerung geöffnet";
 }
 static String fullScreen(Context context){
  new SpotifyControlStore(context).invalidate();
  Intent i=context.getPackageManager().getLaunchIntentForPackage("com.spotify.music");
  if(i==null)return "Spotify ist noch nicht installiert";
  try{context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return "Spotify-App geöffnet · Haussymbol führt zu Speediance";}catch(RuntimeException error){return "Spotify lässt sich gerade nicht öffnen";}
 }
}
