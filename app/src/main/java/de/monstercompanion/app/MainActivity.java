package de.monstercompanion.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.util.ArrayList;

public class MainActivity extends Activity {
  TextView state;
  Button familyShortcut,familyDisplay;

  int dp(int n) {
    return CompanionStyle.dp(this,n);
  }

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    if (getIntent().getBooleanExtra("start_voice_test", false)
        && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        && Settings.canDrawOverlays(this)) {
      startForegroundService(new Intent(this, OverlayService.class).setAction("start_voice_test"));
      finish();
      return;
    }
    if(handleMediaProxy(getIntent()))return;
    if(getIntent().getBooleanExtra("open_music_controls",false)){if(getIntent().hasExtra("spotify_verified_label"))new SpotifyControlStore(this).observe(getIntent().getStringExtra("spotify_verified_label"));SpotifyControlStore.checking(this,false);OverlayService.accountCheck(false);SpeedianceNavigation.open(this);SpotifyWrapper.controls(this);finish();return;}
    renderSettings();
  }

  private boolean english;

  private String localized(String de,String en){return english?en:de;}

  private void renderSettings(){
    english=CompanionLanguage.english(this);
    getWindow().setStatusBarColor(CompanionStyle.PAGE);
    getWindow().setNavigationBarColor(CompanionStyle.PAGE);
    LinearLayout page=column(0);
    page.setBackgroundColor(CompanionStyle.PAGE);
    LinearLayout header=new LinearLayout(this);
    header.setPadding(dp(20),dp(10),dp(16),dp(8));
    header.setGravity(android.view.Gravity.CENTER_VERTICAL);
    TextView title=CompanionStyle.label(this,"Monster Companion",24,CompanionStyle.TEXT);
    title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
    header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
    ControlIcon close=new ControlIcon(this,"close",localized("Einstellungen schließen","Close settings"));
    close.setOnClickListener(v->finish());
    header.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));
    page.addView(header);
    ScrollView scroll=new ScrollView(this);
    scroll.setFillViewport(true);
    page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    android.widget.FrameLayout bodyFrame=new android.widget.FrameLayout(this);
    scroll.addView(bodyFrame,new ScrollView.LayoutParams(-1,-2));
    LinearLayout body=column(18);
    int columnWidth=Math.min(dp(560),getResources().getDisplayMetrics().widthPixels);
    bodyFrame.addView(body,new android.widget.FrameLayout.LayoutParams(columnWidth,-2,android.view.Gravity.TOP|android.view.Gravity.CENTER_HORIZONTAL));
    setContentView(page);

    LinearLayout controls=card(body,localized("Overlay","Overlay"));
    state=CompanionStyle.label(this,"",13,CompanionStyle.MUTED);
    controls.addView(state);
    addButton(controls,localized("Overlay starten","Start overlay"),true,()->{
      if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
        permissions();
        return;
      }
      if(!Settings.canDrawOverlays(this)){
        state.setText(localized("Bitte zuerst das Einblenden erlauben.","Allow display over other apps first."));
        return;
      }
      startForegroundService(new Intent(this,OverlayService.class));
      finish();
    });
    addButton(controls,localized("Overlay beenden","Stop overlay"),false,()->{
      stopService(new Intent(this,OverlayService.class));
      state.setText(localized("Overlay beendet","Overlay stopped"));
    });
    Switch autostart=new Switch(this);
    autostart.setText(localized("Nach Neustart automatisch starten","Start automatically after restart"));
    autostart.setTextColor(CompanionStyle.TEXT);
    autostart.setMinHeight(dp(48));
    autostart.setChecked(BootStart.enabled(this));
    autostart.setOnCheckedChangeListener((v,checked)->getSharedPreferences("overlay",0).edit().putBoolean("autostart",checked).apply());
    controls.addView(autostart);

    LinearLayout voice=card(body,localized("Sprache","Language"));
    Button language=addButton(voice,languageLabel(),false,this::chooseLanguage);
    voice.addView(CompanionStyle.label(this,localized(
        "Automatisch folgt der erkannten Speediance-Sprache. Die Erkennung läuft lokal.",
        "Automatic follows the language detected in Speediance. Speech recognition runs on this device."),13,CompanionStyle.MUTED));
    language.setContentDescription(localized("Sprache wählen · ","Choose language · ")+languageLabel());

    LinearLayout shortcuts=card(body,localized("Schnellzugriff","Shortcuts"));
    addButton(shortcuts,localized("Spotify öffnen","Open Spotify"),false,()->{SpeedianceNavigation.open(this);SpotifyWrapper.controls(this);finish();});
    addButton(shortcuts,localized("Training zusammenstellen","Plan a workout"),false,()->{
      SpeedianceNavigation.open(this);
      startActivity(new Intent(this,WorkoutRequestActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      finish();
    });
    addButton(shortcuts,localized("ChatGPT-Konto","ChatGPT account"),false,()->startActivity(new Intent(this,ChatGptAccountActivity.class)));
    familyShortcut=addButton(shortcuts,localized("Familientraining","Family workouts"),false,()->startActivity(new Intent(this,FamilyActivity.class)));
    familyDisplay=addButton(shortcuts,"",false,this::chooseFamilyDisplay);
    refreshFamilyDisplay();

    expandable(body,localized("Berechtigungen","Permissions"),section->{
      addButton(section,localized("Mikrofon erlauben","Allow microphone"),false,this::permissions);
      addButton(section,localized("Über anderen Apps einblenden","Display over other apps"),false,()->openPermission(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
      addButton(section,localized("Dreheinstellungen erlauben","Allow display rotation settings"),false,()->openPermission(Settings.ACTION_MANAGE_WRITE_SETTINGS));
      addButton(section,localized("Trainingssteuerung einrichten","Set up workout controls"),false,()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
      addButton(section,localized("Kontoinhaber-PIN verwalten","Manage owner PIN"),false,()->
          startActivity(new Intent(this,FamilyActivity.class).putExtra("open_parent_mode",true)));
    });
    expandable(body,localized("Sprachbefehle","Voice commands"),section->{
      addHelp(section,localized("Musik & Display","Music & display"),localized(
          "Spotify öffnen · Musik abspielen · Musik pausieren · Nächster Titel · Vorheriger Titel · Lauter · Leiser · Bildschirm drehen",
          "Open Spotify · Play music · Pause the music · Next track · Previous track · Volume up · Volume down · Flip screen"));
      addHelp(section,localized("Training","Workout"),localized(
          "Training pausieren · Training fortsetzen · Nächste Übung · Vorherige Übung · Nächster Satz · Vorheriger Satz · Übungsliste öffnen · Training beenden · Pause überspringen · Pause verlängern",
          "Pause workout · Resume workout · Next exercise · Previous exercise · Next set · Previous set · Show exercise list · End workout · Skip rest · Extend rest"));
      addHelp(section,localized("Gewicht","Weight"),localized(
          "Gewicht auf 34 Kilo · Gewicht in Ziffern drei vier Kilo · Gewicht um fünf Kilo erhöhen · Satzgewicht lesen · Gewicht anschalten · Gewicht abschalten",
          "Set weight to 34 kilos · Increase weight by five kilos · Read set weight · Turn on the weight · Turn off the weight"));
      addHelp(section,localized("Mikrofon","Microphone"),localized(
          "Mikrofonquelle im Overlay wählen. Mit einem USB-Mikrofon können Bluetooth-Kopfhörer bei der Spracheingabe in Stereo bleiben.",
          "Choose the input in the overlay. With a USB microphone, Bluetooth headphones can stay in stereo while you speak."));
    });
    refreshStatus();
  }

  private void openPermission(String action){
    startActivity(new Intent(action,Uri.parse("package:"+getPackageName())));
  }

  private LinearLayout column(int padding){
    LinearLayout layout=new LinearLayout(this);
    layout.setOrientation(LinearLayout.VERTICAL);
    layout.setPadding(dp(padding),dp(padding),dp(padding),dp(padding));
    return layout;
  }

  private LinearLayout card(LinearLayout body,String heading){
    LinearLayout section=column(14);
    section.setBackground(CompanionStyle.surface(this,CompanionStyle.CARD,18,CompanionStyle.LINE));
    LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
    params.bottomMargin=dp(12);
    body.addView(section,params);
    if(heading!=null){
      TextView title=CompanionStyle.label(this,heading,17,CompanionStyle.TEXT);
      title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
      title.setPadding(0,0,0,dp(6));
      section.addView(title);
    }
    return section;
  }

  private Button addButton(LinearLayout section,String title,boolean primary,Runnable action){
    Button button=CompanionStyle.button(this,title,primary,action);
    LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
    params.bottomMargin=dp(6);
    section.addView(button,params);
    return button;
  }

  private void expandable(LinearLayout body,String heading,java.util.function.Consumer<LinearLayout> populate){
    LinearLayout section=card(body,null);
    LinearLayout content=column(0);
    content.setVisibility(android.view.View.GONE);
    Button toggle=addButton(section,heading+"  ＋",false,()->{});
    toggle.setOnClickListener(v->{
      boolean open=content.getVisibility()==android.view.View.GONE;
      content.setVisibility(open?android.view.View.VISIBLE:android.view.View.GONE);
      toggle.setText(heading+(open?"  −":"  ＋"));
    });
    populate.accept(content);
    section.addView(content);
  }

  private void addHelp(LinearLayout section,String heading,String content){
    TextView title=CompanionStyle.label(this,heading,14,CompanionStyle.TEXT);
    title.setPadding(0,dp(8),0,dp(4));
    section.addView(title);
    section.addView(CompanionStyle.label(this,content,14,CompanionStyle.MUTED));
  }

  private int languageSelection(){
    String current=getSharedPreferences("overlay",0).getString(CompanionLanguage.PREFERENCE,"auto");
    return current.equals("de")?1:current.equals("en")?2:0;
  }

  private String[] languageNames(){
    return new String[]{localized("Automatisch aus Speediance","Automatic from Speediance"),"Deutsch","English"};
  }

  private String languageLabel(){return languageNames()[languageSelection()];}

  private void refreshFamilyDisplay(){
    if(familyShortcut==null)return;
    familyShortcut.setVisibility(FamilyVisibility.shown(this)?android.view.View.VISIBLE:android.view.View.GONE);
    String[] labels={localized("Automatisch","Automatic"),localized("Anzeigen","Show"),localized("Ausblenden","Hide")};
    familyDisplay.setText(localized("Familienbereich · ","Family section · ")+labels[FamilyVisibility.selection(this)]);
  }

  private void chooseFamilyDisplay(){
    String[] labels={localized("Automatisch bei mehreren Profilen oder Kinderprofil","Automatic with multiple profiles or a child profile"),
        localized("Immer anzeigen","Always show"),localized("Ausblenden","Hide")};
    new android.app.AlertDialog.Builder(this).setTitle(localized("Familienbereich anzeigen","Show family section"))
        .setSingleChoiceItems(labels,FamilyVisibility.selection(this),(dialog,index)->{
          getSharedPreferences("overlay",0).edit().putString(FamilyVisibility.PREFERENCE,FamilyVisibility.OPTIONS[index]).apply();
          refreshFamilyDisplay();
          dialog.dismiss();
        }).setNegativeButton(localized("Schließen","Close"),null).show();
  }

  private void chooseLanguage(){
    new android.app.AlertDialog.Builder(this).setTitle(localized("Sprache","Language"))
        .setSingleChoiceItems(languageNames(),languageSelection(),(dialog,index)->{
          getSharedPreferences("overlay",0).edit().putString(CompanionLanguage.PREFERENCE,CompanionLanguage.OPTIONS[index]).apply();
          dialog.dismiss();
          renderSettings();
        }).setNegativeButton(localized("Schließen","Close"),null).show();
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
  @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(handleMediaProxy(intent))return;if(intent.getBooleanExtra("open_music_controls",false)){if(getIntent().hasExtra("spotify_verified_label"))new SpotifyControlStore(this).observe(getIntent().getStringExtra("spotify_verified_label"));SpotifyControlStore.checking(this,false);OverlayService.accountCheck(false);SpeedianceNavigation.open(this);SpotifyWrapper.controls(this);finish();}}

  @Override
  protected void onStart(){
    super.onStart();
    if(state!=null)OverlayService.dialogVisibility(this,true);
  }

  @Override
  protected void onStop(){
    if(state!=null)OverlayService.dialogVisibility(this,false);
    super.onStop();
  }

  @Override
  public void onResume() {
    super.onResume();
    if(state!=null&&english!=CompanionLanguage.english(this))renderSettings();
    else {refreshStatus();refreshFamilyDisplay();}
  }

  private void refreshStatus(){
    if(state==null)return;
    boolean mic=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    boolean overlay=Settings.canDrawOverlays(this);
    state.setText(mic&&overlay?localized("Mikrofon und Einblendung bereit","Microphone and overlay ready")
        :localized("Mikrofon und Einblendung unter Berechtigungen prüfen","Check microphone and overlay under Permissions"));
    state.setTextColor(mic&&overlay?CompanionStyle.MINT:CompanionStyle.MUTED);
  }
}
