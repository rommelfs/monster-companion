package de.monstercompanion.app;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** A translucent media dock. The window occupies only its visible controls. */
public class OverlayService extends Service {
  private static OverlayService running;
  private static final Set<Activity> visibleDialogs = Collections.newSetFromMap(new WeakHashMap<Activity, Boolean>());
  static void dialogVisibility(Activity activity, boolean visible) {
    if (visible) visibleDialogs.add(activity); else visibleDialogs.remove(activity);
    OverlayService service = running;
    if (service != null && !service.destroyed) {
      service.main.removeCallbacks(service.updateDialogVisibility);
      if (visible) service.updateDialogVisibility.run();
      else service.main.postDelayed(service.updateDialogVisibility, 150);
    }
  }
  static void accessibilityChanged(){OverlayService service=running;if(service!=null)service.main.post(service::updateMic);}
  static boolean followsSpeedianceLanguage(){
    OverlayService service=running;
    return service!=null&&!service.busy&&"auto".equals(service.prefs().getString(CompanionLanguage.PREFERENCE,"auto"));
  }
  static void refreshLanguage(){OverlayService service=running;if(service!=null)service.ui(service::applyLanguage);}
  static void accountCheck(boolean hidden){OverlayService service=running;if(service!=null)service.main.post(()->{service.accountChecking=hidden;service.updateDialogVisibility.run();service.main.removeCallbacks(service.accountTimeout);if(hidden)service.main.postDelayed(service.accountTimeout,60000);});}
  boolean accountChecking;final Runnable accountTimeout=()->accountCheck(false);String lastSpotifyResult="";
  final Runnable spotifyUpdates=new Runnable(){public void run(){
    if(destroyed)return;
    try{SpotifyControlStore wrapper=new SpotifyControlStore(OverlayService.this);org.json.JSONObject row=wrapper.latest();
      if(row!=null){String key=row.toString();if(!key.equals(lastSpotifyResult)){lastSpotifyResult=key;if("blocked".equals(row.optString("status")))showStatus(row.optString("message","Spotify-Konto nicht bestätigt"),true);}}
    }catch(Exception ignored){}
    main.postDelayed(this,2000);
  }};
  WindowManager windows;
  WindowManager.LayoutParams params;
  LinearLayout panel, details;
  TextView status, microphoneStatus;
  ControlIcon mic, miniMic;
  Spinner source;
  SpeechEngine engine;
  MicrophoneMonitor microphones;
  final Handler main = new Handler(Looper.getMainLooper());
  final ExecutorService commands = Executors.newSingleThreadExecutor();
  volatile boolean destroyed, stopAfterAction;
  boolean expanded, minimized, modelReady, busy,reconnectPending;
  boolean english, voiceInitialized;
  int voiceRevision;
  boolean voiceTest, voiceTestExpired;
  boolean inputBlocked;
  int microphoneRetries;
  final Runnable retryMicrophone = this::ensureListening;
  final Runnable voiceTestTimeout = () -> {
    if (!voiceTest) return;
    main.removeCallbacks(retryMicrophone);
    voiceTestExpired = true;
    engine.stop();
    showStatus(localized("Sprachtest abgelaufen · Mikrofon aus", "Voice test expired · microphone off"), true);
  };
  final SharedPreferences.OnSharedPreferenceChangeListener settingsPreference=(p,key)->{
    if(CompanionLanguage.PREFERENCE.equals(key))ui(()->{applyLanguage();TrainingAccessibilityService.observeSpeedianceLanguage();});
    if(FamilyVisibility.PREFERENCE.equals(key))ui(()->{if(expanded)render();});
  };
  LocalDeviceControl deviceControl;
  SpotifyMiniPlayer musicPlayer;
  int appliedX=Integer.MIN_VALUE,appliedY=Integer.MIN_VALUE,appliedWidth=Integer.MIN_VALUE;
  String lastStatus = "Bereit";String stopHeard="";
  private final Runnable updateDialogVisibility = () -> {
    if (destroyed || panel == null) return;
    boolean hidden = accountChecking||!visibleDialogs.isEmpty();
    if (musicPlayer != null) musicPlayer.setSuppressed(hidden);
    if (hidden && expanded) { expanded = false; render(); }
    else panel.setVisibility(hidden ? View.GONE : View.VISIBLE);
    if (!hidden) clampSoon();
  };
  final Runnable hideStatus =
      () -> {
        if (!expanded && status != null) {
          status.setVisibility(View.GONE);
          clampSoon();
        }
      };

  int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  String localized(String de,String en){return english?en:de;}

  SharedPreferences prefs() {
    return getSharedPreferences("overlay", MODE_PRIVATE);
  }

  @Override
  public void onCreate() {
    super.onCreate();
    running = this;
    english=CompanionLanguage.english(this);
    prefs().registerOnSharedPreferenceChangeListener(settingsPreference);
    lastStatus=localized("Bereit","Ready");
    NotificationManager nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(
        new NotificationChannel(
            "companion", "Monster Companion", NotificationManager.IMPORTANCE_LOW));
    PendingIntent open =
        PendingIntent.getActivity(
            this,
            0,
            new Intent(this, MainActivity.class),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    PendingIntent close =
        PendingIntent.getService(
            this,
            1,
            new Intent(this, OverlayService.class).setAction("close"),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    startForeground(
        1,
        new Notification.Builder(this, "companion")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Monster Companion")
            .setContentText(localized("Lokale Sprachsteuerung","Local voice control"))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(null, localized("Beenden","Close"), close).build())
            .build());
    engine = new SpeechEngine(this);
    try{deviceControl=new LocalDeviceControl(this);}catch(Exception unavailable){deviceControl=null;}
    microphones = new MicrophoneMonitor(this, () -> inputsChanged());
    windows = (WindowManager) getSystemService(WINDOW_SERVICE);
    params =
        new WindowManager.LayoutParams(
            dp(220),
            -2,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    params.gravity = Gravity.TOP | Gravity.LEFT;
    params.x = prefs().getInt("x", windows.getDefaultDisplay().getWidth() - dp(232));
    params.y = prefs().getInt("y", dp(110));
    render();
    windows.addView(panel, params);
    microphones.start();
    clampSoon();main.post(spotifyUpdates);
    TrainingAccessibilityService.observeSpeedianceLanguage();
  }

  private void applyLanguage(){
    boolean next=CompanionLanguage.english(this);
    if(next==english)return;
    english=next;
    engine.stop();
    modelReady=false;
    lastStatus=localized("Spracherkennung wird geladen …","Loading voice recognition …");
    render();
    prepareVoice();
  }

  private void prepareVoice(){
    int revision=++voiceRevision;
    engine.prepare(english,
        new SpeechEngine.Listener() {
          public void status(String s) {
            ui(() -> {if(revision==voiceRevision)showStatus(s,false);});
          }

          public void partial(String s) {}

          public void result(String s) {}

          public void done() {
            ui(
                () -> {
                  if(revision!=voiceRevision)return;
                  modelReady = engine.isReady();
                  updateMic();
                  showStatus(lastStatus, false);
                  ensureListening();
                });
          }
        });
  }

  GradientDrawable background(int color, int radius, int stroke) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    if (stroke != 0) d.setStroke(dp(1), stroke);
    return d;
  }

  TextView text(String value, int size, int color) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    return t;
  }

  ControlIcon icon(LinearLayout row, String name, String description, int width, Runnable action) {
    ControlIcon icon = new ControlIcon(this, name, description);
    row.addView(icon, new LinearLayout.LayoutParams(dp(width), dp(44)));
    icon.setOnClickListener(v -> action.run());
    return icon;
  }

  void render() {
    boolean attached = panel != null && panel.getParent() != null;
    if (attached) windows.removeView(panel);
    panel = new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(dp(6), dp(4), dp(6), dp(4));
    // Alpha belongs to the surface, so symbols remain fully legible.
    panel.setBackground(background(expanded?0xf521242b:0xe51b1e25,minimized?25:18,0x354e5462));
    panel.setElevation(dp(4));
    LinearLayout dock = new LinearLayout(this);
    dock.setGravity(Gravity.CENTER_VERTICAL);
    panel.addView(dock);
    if (minimized) {
      miniMic = icon(dock, "mic", localized("Mikrofon starten oder Aufnahme beenden","Start or stop microphone"), 40, () -> listen());
      ControlIcon expand =
          icon(
              dock,
              "expand",
              localized("Spotify-Steuerung ausklappen","Expand music controls"),
              24,
              () -> {
                minimized = false;
                render();
              });
      drag(
          expand,
          () -> {
            minimized = false;
            render();
          });
      params.width = dp(76);
      status = null;
      mic = null;
      source = null;
      microphoneStatus = null;
    } else {
      ControlIcon grip = icon(dock, "grip", localized("Overlay verschieben","Move overlay"), 12, () -> {});
      drag(grip, () -> {});
      mic = icon(dock, "mic", localized("Mikrofon starten oder Aufnahme beenden","Start or stop microphone"), 40, () -> listen());
      icon(dock, "home", localized("Zurück zu Speediance","Back to Speediance"), 36, () -> showStatus(SpeedianceNavigation.open(this),true));
      icon(dock, "play_pause", localized("Spotify Wiedergabe oder Pause","Play or pause Spotify"), 44, () -> media("play_pause"));
      icon(dock, "next", localized("Nächster Titel","Next track"), 36, () -> media("next"));
      icon(
              dock,
              "more",
              expanded ? localized("Details einklappen","Collapse controls") : localized("Details öffnen","More controls"),
              40,
              () -> {
                expanded = !expanded;
                render();
              });
      status = text(lastStatus, 12, CompanionStyle.MUTED);
      status.setPadding(dp(10), dp(3), dp(8), dp(6));
      status.setMaxLines(expanded ? 6 : 4);
      status.setVisibility(expanded ? View.VISIBLE : View.GONE);
      panel.addView(status, new LinearLayout.LayoutParams(-1, -2));
      details=null;
      source=null;
      microphoneStatus=null;
      if(expanded)renderExpanded();
      params.width = dp(expanded?252:220);
      miniMic = null;
    }
    panel.setVisibility(visibleDialogs.isEmpty()&&!accountChecking ? View.VISIBLE : View.GONE);
    updateMic();
    if (attached) windows.addView(panel, params);
    clampSoon();
  }

  private void renderExpanded(){
    LinearLayout heading=new LinearLayout(this);
    heading.setGravity(Gravity.CENTER_VERTICAL);
    TextView title=text(localized("Schnellzugriff","Quick controls"),14,CompanionStyle.TEXT);
    title.setPadding(dp(8),0,0,0);
    title.setTypeface(null,Typeface.BOLD);
    heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
    icon(heading,"settings",localized("Einstellungen","Settings"),40,()->{
      expanded=false;
      render();
      openActivity(new Intent(this,MainActivity.class));
    });
    icon(heading,"collapse",localized("Zur Mikrofonleiste minimieren","Minimize to microphone"),
        40,()->{minimized=true;expanded=false;render();});
    icon(heading,"close",localized("Overlay beenden","Stop overlay"),40,this::stopSelf);
    panel.addView(heading);

    Button workout=CompanionStyle.button(this,localized("Training zusammenstellen","Plan a workout"),true,()->{
      SpeedianceNavigation.open(this);
      openActivity(new Intent(this,WorkoutRequestActivity.class));
    });
    workout.setTextSize(13);
    LinearLayout.LayoutParams workoutLayout=new LinearLayout.LayoutParams(-1,-2);
    workoutLayout.setMargins(dp(4),0,dp(4),dp(6));
    panel.addView(workout,workoutLayout);

    ScrollView scroll=new ScrollView(this){
      @Override protected void onMeasure(int widthSpec,int heightSpec){
        int limit=Math.min(dp(380),windows.getDefaultDisplay().getHeight()/2);
        super.onMeasure(widthSpec,View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST));
      }
    };
    scroll.setVerticalScrollBarEnabled(false);
    details=new LinearLayout(this);
    details.setOrientation(LinearLayout.VERTICAL);
    details.setPadding(dp(4),0,dp(4),dp(4));
    scroll.addView(details,new ScrollView.LayoutParams(-1,-2));
    panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
    source=new Spinner(this);
    source.setBackground(background(CompanionStyle.ROW,11,0));
    source.setPadding(dp(8),0,dp(8),0);
    source.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,
        new String[]{localized("USB-Mikrofon","USB microphone"),localized("Gerätemikrofon","Device microphone"),"Bluetooth headset"}){
      @Override public View getView(int position,View convert,ViewGroup parent){
        TextView item=(TextView)super.getView(position,convert,parent);
        item.setTextColor(CompanionStyle.TEXT);
        item.setTextSize(13);
        item.setCompoundDrawablesWithIntrinsicBounds(0,0,android.R.drawable.arrow_down_float,0);
        return item;
      }
    });
    source.setContentDescription(localized("Mikrofonquelle","Microphone input"));
    source.setSelection(prefs().getInt("input",0));
    source.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
      public void onItemSelected(AdapterView<?> parent,View view,int position,long id){
        if(prefs().getInt("input",0)==position)return;
        prefs().edit().putInt("input",position).apply();
        updateMic();
        ensureListening();
      }
      public void onNothingSelected(AdapterView<?> parent){}
    });
    details.addView(source,new LinearLayout.LayoutParams(-1,dp(48)));
    microphoneStatus=text("",12,CompanionStyle.MUTED);
    microphoneStatus.setPadding(dp(8),dp(6),dp(8),dp(8));
    details.addView(microphoneStatus);
    details.addView(overlayButton(voiceTest
        ? localized("Sprachtest beenden", "End voice test")
        : localized("Sprachtest ohne Ausführung", "Voice test without actions"),
        () -> setVoiceTest(!voiceTest)));

    overlayPair(
        overlayButton("Spotify",()->media("open")),
        overlayButton(localized("Bildschirm drehen","Flip screen"),()->execute(CommandParser.parse("Bildschirm drehen"),"")));
    if(FamilyVisibility.shown(this))overlayPair(
        overlayButton(localized("Familientraining","Family workouts"),()->openActivity(new Intent(this,FamilyActivity.class))),
        overlayButton(localized("Elternmodus","Parent mode"),()->openActivity(new Intent(this,FamilyActivity.class).putExtra("open_parent_mode",true))));
    Button connection=overlayButton(TrainingAccessibilityService.available()
        ?localized("Trainingszustand prüfen","Check workout status")
        :localized("Gerätesteuerung aktivieren","Set up workout controls"),()->{});
    details.addView(connection,new LinearLayout.LayoutParams(-1,-2));
    connection.setOnClickListener(v->{
      if(!TrainingAccessibilityService.available()){
        openActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
        return;
      }
      connection.setText(localized("Verbindung wird geprüft …","Checking connection …"));
      commands.execute(()->{
        String result=TrainingAccessibilityService.describeContext();
        ui(()->connection.setText(english?CompanionFeedback.english(result):result));
      });
    });

    Button courseWeight = overlayButton(localized("Satzgewicht lesen", "Read set weight"), () -> {});
    TextView courseWeightResult = text("", 12, CompanionStyle.MUTED);
    courseWeightResult.setPadding(dp(8), dp(4), dp(8), dp(8));
    courseWeightResult.setVisibility(View.GONE);
    details.addView(courseWeight);
    details.addView(courseWeightResult);
    courseWeight.setOnClickListener(view -> {
      courseWeight.setEnabled(false);
      courseWeightResult.setText(localized("Satzgewicht wird gelesen …", "Reading set weight …"));
      courseWeightResult.setVisibility(View.VISIBLE);
      boolean resultEnglish = english;
      commands.execute(() -> {
        String result = GuidedCourseReadback.read(this, resultEnglish);
        ui(() -> {
          courseWeightResult.setText(result);
          courseWeight.setEnabled(true);
        });
      });
    });
  }

  private void openActivity(Intent intent){
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  }

  private Button overlayButton(String title,Runnable run){
    Button button=CompanionStyle.button(this,title,false,run);
    button.setTextSize(13);
    button.setPadding(dp(8),dp(6),dp(8),dp(6));
    return button;
  }

  private void overlayPair(Button left,Button right){
    LinearLayout row=new LinearLayout(this);
    row.setBaselineAligned(false);
    LinearLayout.LayoutParams leftLayout=new LinearLayout.LayoutParams(0,-2,1);
    leftLayout.rightMargin=dp(4);
    row.addView(left,leftLayout);
    row.addView(right,new LinearLayout.LayoutParams(0,-2,1));
    LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,-2);
    layout.bottomMargin=dp(4);
    details.addView(row,layout);
  }

  private void setVoiceTest(boolean enabled) {
    if (voiceTest == enabled) return;
    voiceRevision++;
    voiceTest = enabled;
    voiceTestExpired = false;
    main.removeCallbacks(voiceTestTimeout);
    if (enabled) main.postDelayed(voiceTestTimeout, 5 * 60 * 1000L);
    reconnectPending = true;
    engine.cancel(null);
    if (enabled) {
      java.io.File file = new java.io.File(getExternalFilesDir(null), "speech-test.jsonl");
      if (file.isFile()) file.delete();
    }
    lastStatus = enabled
        ? localized("Sprachtest · keine Befehlsausführung", "Voice test · no actions")
        : localized("Sprachtest beendet", "Voice test ended");
    render();
    prepareVoice();
  }

  private void speechTestReceipt(String model, String text, CommandParser.Command command,
      long decodingMs, boolean musicActive) {
    if (!voiceTest) return;
    try {
      org.json.JSONObject receipt = new org.json.JSONObject()
          .put("model", model)
          .put("transcript", text)
          .put("action", command.action)
          .put("kg", command.kilograms == null ? org.json.JSONObject.NULL : command.kilograms)
          .put("delta_kg", command.deltaKilograms == null ? org.json.JSONObject.NULL : command.deltaKilograms)
          .put("decoder_final_ms", decodingMs)
          .put("music_active", musicActive)
          .put("executed", false);
      try (java.io.FileOutputStream out = new java.io.FileOutputStream(
          new java.io.File(getExternalFilesDir(null), "speech-test.jsonl"), true)) {
        out.write((receipt + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
      }
    } catch (Exception error) {
      android.util.Log.w("CompanionSpeech", "Sprachtestbericht konnte nicht gespeichert werden");
    }
    showStatus(localized("Sprachtest · ", "Voice test · ") + (text.isEmpty()
        ? localized("Kein Text erkannt", "No text recognized") : text), true);
  }

  void updateMic() {
    if (microphones == null) return;
    int input = prefs().getInt("input", 0);
    boolean available = microphones.permitted() && microphones.find(input) != null;
    String description = microphones.describe(input,english);
    for (ControlIcon button : new ControlIcon[] {mic, miniMic})
      if (button != null) {
        button.setEnabled(modelReady);
        button.active(engine.isCapturing());
        button.unavailable(!available || inputBlocked);
        button.setContentDescription(
            engine.isListening() ? localized("Dauerhaftes Zuhören ausschalten","Stop listening") : localized("Dauerhaftes Zuhören einschalten · ","Start listening · ") + description);
      }
    if (microphoneStatus != null) {
      microphoneStatus.setText(
          (inputBlocked ? localized("Mikrofon belegt · ", "Microphone busy · ") + description
          : engine.isCapturing() ? localized("Hört zu · ","Listening · ") + description : description));
      microphoneStatus.setTextColor(available && !inputBlocked ? 0xff9cb7ad : 0xffffce8c);
    }
    if (source != null) source.setEnabled(!engine.isListening() && !busy);
  }

  void inputsChanged() {
    if (destroyed) return;
    int input = prefs().getInt("input", 0);
    microphoneRetries = 0;
    if (engine.isListening() && microphones.find(input) == null){reconnectPending=true;engine.cancel("Mikrofon getrennt · Aufnahme verworfen");}
    updateMic();
    ensureListening();
  }

  void showStatus(String s, boolean transientMessage) {
    if(english)s=CompanionFeedback.english(s);
    lastStatus = s;
    main.removeCallbacks(hideStatus);
    if (minimized && transientMessage) {
      minimized = false;
      render();
    }
    if (status != null) {
      status.setText(s);
      status.setVisibility(View.VISIBLE);
    }
    if (transientMessage) main.postDelayed(hideStatus, 6500);
    else if (!expanded && modelReady) main.postDelayed(hideStatus, 2500);
    clampSoon();
  }

  static void spotifyProfileWindowChanged() {
    OverlayService service=running;
    if(service==null||service.musicPlayer==null||service.musicPlayer.suppressed)return;
    LocalSpotifyController.profileWindowChanged();
    spotifyProfileRefreshed();
  }

  static void spotifyProfileRefreshed() {
    OverlayService service=running;
    if(service!=null)service.ui(()->{if(service.musicPlayer!=null)service.musicPlayer.refresh();});
  }

  static void spotifyOperationFinished() {
    OverlayService service = running;
    if (service != null) service.ui(() -> {
      if (service.musicPlayer != null) service.musicPlayer.operationFinished();
    });
  }

  static void musicResult(String action,String result){OverlayService service=running;if(service!=null)service.main.post(()->{if(!service.destroyed){service.commandStatus(new CommandParser.Command(action,null,null),result);service.showStatus(result,true);}});}

  void media(String action) {
    if(busy){showStatus("Gerätesteuerung läuft · bitte kurz warten",true);return;}
    String result=VoiceCommands.run(this,action);commandStatus(new CommandParser.Command(action,null,null),result);showStatus(result,true);
  }

  void recognitionStatus(String stage,CommandParser.Command command){try{
    org.json.JSONObject value=new org.json.JSONObject().put("stage",stage).put("action",command.action).put("at_epoch",System.currentTimeMillis()/1000);
    if(command.kilograms!=null)value.put("target_kg",command.kilograms);
    if(command.deltaKilograms!=null)value.put("delta_kg",command.deltaKilograms);
    ParentStore.write(new java.io.File(getExternalFilesDir(null),"voice-recognition-status.json"),value.toString());
  }catch(Exception ignored){}}
  void commandStatus(CommandParser.Command command,String outcome){commandStatus(command,outcome,0);}
  void commandStatus(CommandParser.Command command,String outcome,long recognizedAt){try{
    org.json.JSONObject value=new org.json.JSONObject().put("event_id",java.util.UUID.randomUUID().toString()).put("action",command.action).put("result",outcome).put("at_epoch",System.currentTimeMillis()/1000);
    if(recognizedAt>0)value.put("command_latency_ms",android.os.SystemClock.elapsedRealtime()-recognizedAt);
    if(command.kilograms!=null)value.put("target_kg",command.kilograms);
    if(command.deltaKilograms!=null)value.put("delta_kg",command.deltaKilograms);
    ParentStore.write(new java.io.File(getExternalFilesDir(null),"voice-command-status.json"),value.toString());
  }catch(Exception ignored){}}
  void execute(CommandParser.Command command,String heard){execute(command,heard,android.os.SystemClock.elapsedRealtime());}
  void execute(CommandParser.Command command, String heard,long recognizedAt) {
    if(destroyed || voiceTest)return;
    boolean adjustWeight=CommandParser.weightChange(command.action);
    boolean activateLoad=command.action.equals("load_on");
    if(busy){
      if(command.action.equals("load_off")){stopAfterAction=true;stopHeard=heard;showStatus("Ausschalten angefordert · vorherige Bedienaktion wird abgeschlossen",true);}
      else showStatus("Vorheriger Trainingsbefehl wird noch verarbeitet · bitte kurz warten",true);
      return;
    }
    if (command.action.equals("none")) {
      showStatus(CommandFeedback.format(heard, command.prompt), true);
      return;
    }
    if(adjustWeight||activateLoad||CommandParser.guidedAction(command.action)||command.action.equals("rotate")){
      if(deviceControl==null){showStatus("Lokale Steuerung nicht eingerichtet · keine Änderung",true);return;}
      busy=true;updateMic();showStatus(CommandFeedback.format(heard,"Gerätezustand wird geprüft …"),false);
      commands.execute(()->{
        String message;
        try{
          java.util.function.BooleanSupplier permitted=()->!destroyed&&!stopAfterAction;
          if(adjustWeight)message=deviceControl.adjustWeight(command,permitted);
          else if(activateLoad)message=deviceControl.activateLoad(permitted);
          else if(command.action.equals("query_weight"))message=GuidedCourseReadback.read(this,english);
          else if(CommandParser.guidedAction(command.action))message=deviceControl.guidedCommand(command.action,permitted);
          else message=deviceControl.execute(command);
        }
        catch(Exception unavailable){message="Steuerverbindung oder Trainingszustand nicht bestätigt";}
        final String result=message;ui(()->{busy=false;updateMic();commandStatus(command,result,recognizedAt);showStatus(CommandFeedback.format(heard,result),true);if(stopAfterAction){stopAfterAction=false;execute(CommandParser.parse("Gewicht ausschalten"),stopHeard);}});
      });return;
    }
    if (CommandParser.trainingAction(command.action)) {
      busy = true;
      updateMic();
      showStatus(
          CommandFeedback.format(
              heard,
              command.action.equals("load_off")?"Last ausschalten · Zustand wird geprüft …":"Trainingsbefehl · Zustand wird geprüft …"),
          false);
      commands.execute(
          () -> {
            String result = TrainingAccessibilityService.execute(command);
            ui(
                () -> {
                  busy = false;
                  updateMic();
                  commandStatus(command,result);showStatus(CommandFeedback.format(heard, result), true);
                  if(stopAfterAction){stopAfterAction=false;execute(CommandParser.parse("Gewicht ausschalten"),stopHeard);}
                });
          });
    } else {String result=VoiceCommands.run(this,command.action);commandStatus(command,result);showStatus(CommandFeedback.format(heard,result),true);}
  }

  void ensureListening(){
    if(destroyed||voiceTestExpired||!modelReady||engine.isListening()||!prefs().getBoolean("voice_enabled",true))return;
    int input=prefs().getInt("input",0);if(!microphones.permitted()||microphones.find(input)==null)return;
    reconnectPending=false;beginListening();
  }
  void listen() {
    if (!modelReady) return;
    main.removeCallbacks(retryMicrophone);
    if (voiceTestExpired) {
      voiceTestExpired = false;
      main.postDelayed(voiceTestTimeout, 5 * 60 * 1000L);
    }
    microphoneRetries = 0;
    inputBlocked = false;
    if (engine.isListening()) {
      prefs().edit().putBoolean("voice_enabled",false).apply();engine.stop();
      return;
    }
    prefs().edit().putBoolean("voice_enabled",true).apply();
    beginListening();
  }
  void beginListening(){
    int input = prefs().getInt("input", 0);
    if (!microphones.permitted() || microphones.find(input) == null) {
      showStatus(microphones.describe(input,english), true);
      return;
    }
    engine.start(input, english, voiceTest, recognitionListener());
    updateMic();
  }
  SpeechEngine.Listener recognitionListener(){
    int revision=voiceRevision;
    boolean sessionEnglish=english;
    boolean sessionTest=voiceTest;
    return new SpeechEngine.Listener() {
          public void status(String s) {
            ui(
                () -> {
                  if(revision!=voiceRevision)return;
                  if (engine.isCapturing()) { inputBlocked = false; microphoneRetries = 0; }
                  showStatus(sessionTest ? localized("Sprachtest · ", "Voice test · ") + s : s, false);
                  updateMic();
                });
          }

          public void partial(String s) {
            ui(() -> {
              if(revision!=voiceRevision)return;
              CommandParser.Command command=CommandParser.parse(s,sessionEnglish);
              if(!sessionTest && !command.action.equals("none"))recognitionStatus("partial_only",command);
              showStatus(localized("Höre: ","Hearing: ")+s,false);
              main.postDelayed(hideStatus,2500);
            });
          }

          public void decision(String stage,CommandParser.Command command){ui(()->{if(revision==voiceRevision)recognitionStatus(stage,command);});}

          public void result(String s){result(s,android.os.SystemClock.elapsedRealtime());}
          public void result(String s,long recognizedAt){ui(()->{if(!sessionTest && !voiceTest && revision==voiceRevision)execute(CommandParser.parse(s,sessionEnglish),s,recognizedAt);});}

          @Override public void inputBlocked() {
            ui(() -> { if (revision == voiceRevision) inputBlocked = true; });
          }

          @Override public void diagnostic(String backend, String text, CommandParser.Command command,
              long decodingMs, boolean musicActive) {
            ui(() -> {
              if (sessionTest && revision == voiceRevision)
                speechTestReceipt(backend, text, command, decodingMs, musicActive);
            });
          }

          public void done() {
            ui(
                () -> {
                  if(revision!=voiceRevision)return;
                  updateMic();
                  if (inputBlocked && microphoneRetries < 2 && prefs().getBoolean("voice_enabled", true))
                    main.postDelayed(retryMicrophone, 1500L << microphoneRetries++);
                  main.postDelayed(hideStatus, 6500);
                  if(reconnectPending)ensureListening();
                });
          }
        };
  }

  void drag(View grip, Runnable tap) {
    grip.setOnTouchListener(
        new View.OnTouchListener() {
          int x, y;
          float downX, downY;
          boolean moved;

          public boolean onTouch(View v, MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
              x = params.x;
              y = params.y;
              downX = e.getRawX();
              downY = e.getRawY();
              moved = false;
              return true;
            }
            if (e.getAction() == MotionEvent.ACTION_MOVE) {
              if (Math.abs(e.getRawX() - downX) + Math.abs(e.getRawY() - downY) > dp(5))
                moved = true;
              if (moved) {
                params.x = x + (int) (e.getRawX() - downX);
                params.y = y + (int) (e.getRawY() - downY);
                clamp();
              }
              return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP) {
              if (!moved) tap.run();
              else prefs().edit().putInt("x", params.x).putInt("y", params.y).apply();
              return true;
            }
            return true;
          }
        });
  }

  void clampSoon() {
    if (panel != null)
      panel.post(
          () -> {
            if (!destroyed) clamp();
          });
  }

  void clamp() {
    params.x =
        Math.max(0, Math.min(windows.getDefaultDisplay().getWidth() - panel.getWidth(), params.x));
    params.y =
        Math.max(
            dp(24),
            Math.min(
                windows.getDefaultDisplay().getHeight() - panel.getHeight() - dp(20), params.y));
    if (panel.getParent() != null && (params.x!=appliedX || params.y!=appliedY || params.width!=appliedWidth)) {
      windows.updateViewLayout(panel, params);
      appliedX=params.x;appliedY=params.y;appliedWidth=params.width;
    }
  }

  void ui(Runnable r) {
    main.post(
        () -> {
          if (!destroyed) r.run();
        });
  }

  @Override
  public void onConfigurationChanged(Configuration config) {
    super.onConfigurationChanged(config);
    applyLanguage();
    clampSoon();
    if (musicPlayer != null) musicPlayer.clampSoon();
  }

  @Override
  public int onStartCommand(Intent i, int flags, int id) {
    if (i != null && "start_voice_test".equals(i.getAction())) setVoiceTest(true);
    if (!voiceInitialized) {
      voiceInitialized = true;
      if (!voiceTest) prepareVoice();
    }
    if(i!=null&&i.getBooleanExtra("boot_start",false))BootStart.status(this,"overlay_started",null);
    if (i != null && "close".equals(i.getAction())) stopSelf();
    if (i != null && "show_spotify_player".equals(i.getAction())) {
      if (expanded) { expanded=false; render(); }
      if (musicPlayer == null) musicPlayer = new SpotifyMiniPlayer(this, windows, () -> musicPlayer=null);
      musicPlayer.setSuppressed(accountChecking || !visibleDialogs.isEmpty());
      musicPlayer.show();
    }
    return START_NOT_STICKY;
  }

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public void onDestroy() {
    destroyed = true;
    prefs().unregisterOnSharedPreferenceChangeListener(settingsPreference);
    if (musicPlayer != null) { musicPlayer.dispose(); musicPlayer=null; }
    if (running == this) running = null;
    if (engine != null) engine.close();
    if (microphones != null) microphones.close();
    commands.shutdownNow();
    if (panel != null && panel.getParent() != null) windows.removeView(panel);
    main.removeCallbacksAndMessages(null);
    stopForeground(true);
    super.onDestroy();
  }
}
