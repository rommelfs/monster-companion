package de.monstercompanion.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.util.ArrayList;

public class MainActivity extends Activity {
  TextView state;

  int dp(int n) {
    return (int) (n * getResources().getDisplayMetrics().density);
  }

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    if(handleMediaProxy(getIntent()))return;
    if(getIntent().getBooleanExtra("open_music_controls",false)){if(getIntent().hasExtra("spotify_verified_label"))new SpotifyControlStore(this).observe(getIntent().getStringExtra("spotify_verified_label"));SpotifyControlStore.checking(this,false);OverlayService.accountCheck(false);startActivity(new Intent(this,MusicActivity.class));finish();return;}
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(dp(24), dp(32), dp(24), dp(24));
    body.setBackgroundColor(Color.rgb(17, 23, 29));
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(Color.rgb(17, 23, 29));
    scroll.setFillViewport(true);
    scroll.addView(body);
    setContentView(scroll);
    TextView title = new TextView(this);
    title.setText("MONSTER\nCOMPANION");
    title.setTextSize(32);
    title.setTextColor(Color.WHITE);
    LinearLayout header = new LinearLayout(this);
    header.setGravity(android.view.Gravity.TOP);
    header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    Button close = new Button(this);
    close.setText("×");
    close.setTextSize(26);
    close.setContentDescription("Einrichtung schließen");
    close.setOnClickListener(v -> finish());
    header.addView(close, new LinearLayout.LayoutParams(dp(56), dp(56)));
    body.addView(header);
    TextView intro = new TextView(this);
    intro.setText(
        "Dein Musik- und Sprachbegleiter\n\nDeutsche Spracheingabe läuft lokal auf diesem Gerät. Natürliche Varianten wie „Pausiere bitte die Musik“ funktionieren ebenfalls. Das ausgewählte Mikrofon bleibt nach dem Overlay-Start aktiv und erkennt mehrere Befehle nacheinander. Das Mikrofonsymbol schaltet dauerhaftes Zuhören aus oder wieder ein. Es werden keine Aufnahmen gespeichert oder übertragen.");
    intro.setTextSize(17);
    intro.setTextColor(Color.LTGRAY);
    body.addView(intro);
    state = new TextView(this);
    state.setTextColor(Color.rgb(100, 230, 180));
    state.setPadding(0, dp(20), 0, dp(12));
    body.addView(state);
    Switch autostart=new Switch(this);autostart.setText("Nach Neustart automatisch starten");autostart.setTextColor(Color.LTGRAY);
    autostart.setChecked(BootStart.enabled(this));autostart.setOnCheckedChangeListener((v,checked)->getSharedPreferences("overlay",0).edit().putBoolean("autostart",checked).apply());body.addView(autostart);
    button(body, "1 · Mikrofon erlauben", () -> permissions());
    button(
        body,
        "2 · Über anderen Apps einblenden",
        () ->
            startActivity(
                new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()))));
    button(
        body,
        "3 · Lokale Dreheinstellungen erlauben (optional)",
        () ->
            startActivity(
                new Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName()))));
    button(
        body,
        "4 · Trainingssteuerung einrichten",
        () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    button(
        body,
        "Overlay starten",
        () -> {
          if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
              != PackageManager.PERMISSION_GRANTED) {
            permissions();
            return;
          }
          if (!Settings.canDrawOverlays(this)) {
            state.setText("Bitte zuerst das Einblenden erlauben.");
            return;
          }
          startForegroundService(new Intent(this, OverlayService.class));
          // The service owns the small dock. This setup activity must leave the foreground.
          finish();
        });
    button(body, "Spotify öffnen", () -> state.setText(MusicCommands.run(this, "open")));
    button(body, "Training zusammenstellen", () -> {SpeedianceNavigation.open(this);startActivity(new Intent(this, WorkoutRequestActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));finish();});
    button(body, "Familientraining", () -> startActivity(new Intent(this, FamilyActivity.class)));
    button(
        body,
        "Overlay beenden",
        () -> {
          stopService(new Intent(this, OverlayService.class));
          state.setText("Overlay beendet");
        });
    TextView help = new TextView(this);
    help.setText(
        "\nBefehle\n„Spotify öffnen“ · „Musik abspielen“ · „Musik pausieren“ · „Weiter“ · „Zurück“ · „Lauter“ · „Leiser“ · „Bildschirm drehen“ · „Pause überspringen“ · „Gewicht einschalten“ · „Gewicht ausschalten“ · „Gewicht auf zehn Kilo“\n\nTrainingsbefehle benötigen die Monster-Companion-Bedienungshilfe und passende sichtbare Speediance-Bedienelemente. Gewichte als eindeutiges Ziel in Kilo nennen; unklare Zahlen werden nicht geraten. Gewichte lassen sich nur bei ausgeschalteter Last und sichtbarem Ziel ändern. „Weiter mit dem Training“ überspringt nur eine eindeutig erkennbare Trainingspause.\n\nGewichtsbefehle und Bildschirmdrehung laufen direkt auf dem Gym Monster. Dafür müssen die lokale Profileinrichtung und der lokale Debug-Zugang verfügbar sein. Gewichte werden nur bei bestätigtem angemeldeten Benutzer und ausgeschalteter Last geändert. Erneutes Drehen stellt die vorherigen Dreheinstellungen wieder her.\n\nMusiktasten steuern Spotify. Spotify muss zunächst angemeldet sein und einmal Musik abspielen. Mikrofon und Details findest du unter den drei Punkten. Der kleine Griff verschiebt die Leiste; das Minus minimiert sie.\n\nMikrofonquelle im Overlay: USB-Mikrofon, Gerätemikrofon oder Bluetooth-Headset. Für Stereo während der Eingabe ein separates USB-Mikrofon verwenden. Das AirPods-Mikrofon schaltet die Musik vorübergehend in Telefoniequalität. Ein nicht erkanntes USB-Mikrofon führt zu einer Fehlermeldung; die App wechselt nicht unbemerkt auf einen anderen Eingang.");
    help.setTextSize(16);
    help.setTextColor(Color.LTGRAY);
    body.addView(help);
  }

  void button(LinearLayout p, String text, Runnable r) {
    Button b = new Button(this);
    b.setText(text);
    p.addView(b, new LinearLayout.LayoutParams(-1, dp(58)));
    b.setOnClickListener(v -> r.run());
  }

  void permissions() {
    ArrayList<String> p = new ArrayList<>();
    p.add(Manifest.permission.RECORD_AUDIO);
    if (android.os.Build.VERSION.SDK_INT >= 33) p.add("android.permission.POST_NOTIFICATIONS");
    if (android.os.Build.VERSION.SDK_INT >= 31) p.add("android.permission.BLUETOOTH_CONNECT");
    requestPermissions(p.toArray(new String[0]), 1);
  }

  boolean handleMediaProxy(Intent intent){
    if(intent.getBooleanExtra("spotify_account_check",false)){SpotifyControlStore.checking(this,true);OverlayService.accountCheck(true);finish();return true;}
    if(intent.getBooleanExtra("finish_spotify_account_check",false)){
      if(intent.hasExtra("spotify_verified_label"))new SpotifyControlStore(this).observe(intent.getStringExtra("spotify_verified_label"));
      SpotifyControlStore.checking(this,false);OverlayService.accountCheck(false);SpeedianceNavigation.open(this);finish();return true;
    }
    String action=intent.getStringExtra("spotify_media_action");if(action==null)return false;
    String result=MusicCommands.dispatchSpotify(this,action);try{org.json.JSONObject receipt=new org.json.JSONObject().put("request_id",intent.getStringExtra("media_request_id")).put("accepted",result.equals("Spotify-Befehl angefordert")).put("message",result);ParentStore.write(new java.io.File(getExternalFilesDir(null),"spotify-dispatch-status.json"),receipt.toString());}catch(Exception ignored){}finish();return true;
  }
  @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(handleMediaProxy(intent))return;if(intent.getBooleanExtra("open_music_controls",false)){if(getIntent().hasExtra("spotify_verified_label"))new SpotifyControlStore(this).observe(getIntent().getStringExtra("spotify_verified_label"));SpotifyControlStore.checking(this,false);OverlayService.accountCheck(false);startActivity(new Intent(this,MusicActivity.class));finish();}}

  @Override
  public void onResume() {
    super.onResume();
    if (state != null)
      state.setText(
          "Mikrofon: "
              + (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0
                  ? "erlaubt"
                  : "noch nicht erlaubt")
              + " · Overlay: "
              + (Settings.canDrawOverlays(this) ? "erlaubt" : "noch nicht erlaubt")
              + " · Lokale Dreheinstellung: "
              + (Settings.System.canWrite(this) ? "erlaubt" : "noch nicht erlaubt"));
  }
}
