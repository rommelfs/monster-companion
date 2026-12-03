package de.monstercompanion.app;
import android.content.*;
/** Own control window and explicit native-app escape. Never claims to switch Spotify identities. */
final class SpotifyWrapper {
 static String controls(Context context){
  SpeedianceNavigation.open(context);
  context.startActivity(new Intent(context,MusicActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  return "Spotify-Steuerung geöffnet";
 }
 static String fullScreen(Context context){
  new SpotifyControlStore(context).invalidate();
  Intent i=context.getPackageManager().getLaunchIntentForPackage("com.spotify.music");
  if(i==null)return "Spotify ist noch nicht installiert";
  try{context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return "Spotify-App geöffnet · Haussymbol führt zu Speediance";}catch(RuntimeException error){return "Spotify lässt sich gerade nicht öffnen";}
 }
}
