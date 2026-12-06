package de.monstercompanion.app;
import android.app.Activity;
import android.os.Bundle;
/** Compatibility entry for existing shortcuts; the service owns the actual music window. */
public class MusicActivity extends Activity {
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    SpeedianceNavigation.open(this);
    android.widget.Toast.makeText(this,SpotifyWrapper.controls(this),android.widget.Toast.LENGTH_SHORT).show();
    finish();
  }
}
