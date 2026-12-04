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
  static void accountCheck(boolean hidden){OverlayService service=running;if(service!=null)service.main.post(()->{service.accountChecking=hidden;if(service.panel!=null)service.panel.setVisibility(hidden||!visibleDialogs.isEmpty()?View.GONE:View.VISIBLE);service.main.removeCallbacks(service.accountTimeout);if(hidden)service.main.postDelayed(service.accountTimeout,60000);});}
  boolean accountChecking;final Runnable accountTimeout=()->accountCheck(false);String lastSpotifyResult="";
  final Runnable spotifyUpdates=new Runnable(){public void run(){if(destroyed)return;try{org.json.JSONObject profile=new ActiveProfileStore(OverlayService.this).current();if(profile!=null){SpotifyControlStore wrapper=new SpotifyControlStore(OverlayService.this);String action=wrapper.deferred(profile.optString("profile_id"));if(!action.isEmpty())showStatus(MusicCommands.dispatchSpotify(OverlayService.this,action),true);org.json.JSONObject row=wrapper.latest();if(row!=null&&profile.optString("profile_id").equals(row.optString("profile_id"))){String key=row.optString("request_id")+row.optString("status");if(!key.equals(lastSpotifyResult)){lastSpotifyResult=key;if("blocked".equals(row.optString("status")))showStatus("Spotify-Kontoprüfung abgebrochen · bitte Spotify-Steuerung öffnen",true);else if("completed".equals(row.optString("status"))&&!"prepare".equals(row.optString("action","prepare")))showStatus("Spotify-Konto bestätigt · Medienbefehl angefordert",true);}}}}catch(Exception ignored){}main.postDelayed(this,1000);}};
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
  boolean destroyed, expanded, minimized, modelReady, busy,reconnectPending;
  LocalDeviceControl deviceControl;
  int appliedX=Integer.MIN_VALUE,appliedY=Integer.MIN_VALUE,appliedWidth=Integer.MIN_VALUE;
  String lastStatus = "Bereit";boolean stopAfterAction;String stopHeard="";
  private final Runnable updateDialogVisibility = () -> {
    if (destroyed || panel == null) return;
    boolean hidden = accountChecking||!visibleDialogs.isEmpty();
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

  SharedPreferences prefs() {
    return getSharedPreferences("overlay", MODE_PRIVATE);
  }

  @Override
  public void onCreate() {
    super.onCreate();
    running = this;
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
            .setContentText("Lokale Sprachsteuerung · Mikrofonsymbol schaltet ein/aus")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "Beenden", close).build())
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
    engine.prepare(
        new SpeechEngine.Listener() {
          public void status(String s) {
            ui(() -> showStatus(s, false));
          }

          public void partial(String s) {}

          public void result(String s) {}

          public void done() {
            ui(
                () -> {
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
    panel.setBackground(background(0xc51b2425, minimized ? 26 : 20, 0x25d1e4df));
    panel.setElevation(dp(4));
    LinearLayout dock = new LinearLayout(this);
    dock.setGravity(Gravity.CENTER_VERTICAL);
    panel.addView(dock);
    if (minimized) {
      miniMic = icon(dock, "mic", "Mikrofon starten oder Aufnahme beenden", 40, () -> listen());
      ControlIcon expand =
          icon(
              dock,
              "expand",
              "Spotify-Steuerung ausklappen",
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
      ControlIcon grip = icon(dock, "grip", "Overlay verschieben", 12, () -> {});
      drag(grip, () -> {});
      mic = icon(dock, "mic", "Mikrofon starten oder Aufnahme beenden", 40, () -> listen());
      icon(dock, "home", "Zurück zu Speediance", 36, () -> showStatus(SpeedianceNavigation.open(this),true));
      icon(dock, "play_pause", "Spotify Wiedergabe oder Pause", 44, () -> media("play_pause"));
      icon(dock, "next", "Nächster Titel", 36, () -> media("next"));
      ControlIcon more =
          icon(
              dock,
              "more",
              expanded ? "Details einklappen" : "Details öffnen",
              40,
              () -> {
                expanded = !expanded;
                render();
              });
      status = text(lastStatus, 12, 0xffd5e0dc);
      status.setPadding(dp(10), dp(3), dp(8), dp(6));
      status.setMaxLines(expanded ? 6 : 4);
      status.setVisibility(expanded || engine.isListening() ? View.VISIBLE : View.GONE);
      panel.addView(status, new LinearLayout.LayoutParams(-1, -2));
      details = new LinearLayout(this);
      details.setOrientation(LinearLayout.VERTICAL);
      details.setPadding(dp(6), dp(4), dp(6), dp(5));
      details.setVisibility(expanded ? View.VISIBLE : View.GONE);
      panel.addView(details);
      LinearLayout heading = new LinearLayout(this);
      heading.setGravity(Gravity.CENTER_VERTICAL);
      TextView title = text("MONSTER COMPANION", 10, 0xff9cb7ad);
      title.setLetterSpacing(0.1f);
      title.setTypeface(null, Typeface.BOLD);
      heading.addView(title, new LinearLayout.LayoutParams(0, dp(36), 1));
      title.setGravity(Gravity.CENTER_VERTICAL);
      icon(
          heading,
          "collapse",
          "Zur kleinen Mikrofonleiste minimieren",
          32,
          () -> {
            minimized = true;
            expanded = false;
            render();
          });
      icon(heading, "close", "Overlay beenden", 32, () -> stopSelf());
      details.addView(heading);
      source = new Spinner(this);
      source.setAdapter(
          new ArrayAdapter<String>(
              this,
              android.R.layout.simple_spinner_dropdown_item,
              new String[] {"USB-Mikrofon", "Gerätemikrofon", "Bluetooth-Headset"}) {
            @Override
            public View getView(int position, View convert, ViewGroup parent) {
              TextView t = (TextView) super.getView(position, convert, parent);
              t.setTextColor(0xffe6eceb);
              t.setTextSize(12);
              return t;
            }

            @Override
            public View getDropDownView(int position, View convert, ViewGroup parent) {
              TextView t = (TextView) super.getDropDownView(position, convert, parent);
              t.setTextColor(Color.BLACK);
              t.setBackgroundColor(Color.WHITE);
              t.setTextSize(14);
              return t;
            }
          });
      source.setContentDescription("Mikrofonquelle");
      source.setSelection(prefs().getInt("input", 0));
      source.setEnabled(!engine.isListening());
      source.setOnItemSelectedListener(
          new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int position, long id) {
              prefs().edit().putInt("input", position).apply();
              updateMic();ensureListening();
            }

            public void onNothingSelected(AdapterView<?> p) {}
          });
      details.addView(source, new LinearLayout.LayoutParams(-1, dp(42)));
      microphoneStatus = text("", 11, 0xff9cb7ad);
      microphoneStatus.setPadding(dp(7), dp(2), dp(7), dp(6));
      details.addView(microphoneStatus);
      LinearLayout links = new LinearLayout(this);
      details.addView(links);
      smallButton(links, "Spotify-Steuerung", () -> media("open"));
      smallButton(
          links, "Bildschirm drehen", () -> execute(CommandParser.parse("Bildschirm drehen"), ""));
      TextView workout = text("Training zusammenstellen", 12, 0xffb6ccc2);
      workout.setPadding(dp(7), dp(12), dp(7), dp(8));
      workout.setOnClickListener(v -> {SpeedianceNavigation.open(this);startActivity(new android.content.Intent(this, WorkoutRequestActivity.class)
          .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));});
      details.addView(workout);
      TextView family = text("Familientraining öffnen", 12, 0xffb6ccc2);
      family.setPadding(dp(7), dp(12), dp(7), dp(8));
      family.setOnClickListener(v -> startActivity(new android.content.Intent(this, FamilyActivity.class)
          .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
      details.addView(family);
      TextView parent = text("Elternmodus öffnen", 12, 0xffb6ccc2);
      parent.setPadding(dp(7), dp(12), dp(7), dp(8));
      parent.setOnClickListener(v -> startActivity(new android.content.Intent(this, FamilyActivity.class)
          .putExtra("open_parent_mode", true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
      details.addView(parent);
      TextView hint =
          text("„Pausiere bitte die Musik“\n„Überspringe die Trainingspause“", 11, 0xff9eafa9);
      hint.setPadding(dp(7), dp(10), dp(7), dp(2));
      details.addView(hint);
      TextView connection = text(TrainingAccessibilityService.available()?"Trainingszustand prüfen":"Gerätesteuerung aktivieren", 11, 0xffb6ccc2);
      connection.setPadding(dp(7), dp(12), dp(7), dp(8));
      connection.setContentDescription("Trainingszustand prüfen");
      connection.setOnClickListener(
          v -> {
            connection.setText("Verbindung wird geprüft …");
            commands.execute(
                () -> {
                  if(!TrainingAccessibilityService.available()){startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));return;}
                  String result = TrainingAccessibilityService.describeContext();
                  ui(() -> connection.setText(result));
                });
          });
      details.addView(connection);
      params.width = dp(220);
      miniMic = null;
    }
    panel.setVisibility(visibleDialogs.isEmpty()&&!accountChecking ? View.VISIBLE : View.GONE);
    updateMic();
    if (attached) windows.addView(panel, params);
    clampSoon();
  }

  void smallButton(LinearLayout row, String label, Runnable action) {
    TextView b = text(label, 11, 0xffc7ded4);
    b.setGravity(Gravity.CENTER);
    b.setBackground(background(0x16a8d7c0, 10, 0));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1);
    lp.setMargins(dp(2), dp(6), dp(2), 0);
    row.addView(b, lp);
    b.setOnClickListener(v -> action.run());
  }

  void updateMic() {
    if (microphones == null) return;
    int input = prefs().getInt("input", 0);
    boolean available = microphones.permitted() && microphones.find(input) != null;
    String description = microphones.describe(input);
    for (ControlIcon button : new ControlIcon[] {mic, miniMic})
      if (button != null) {
        button.setEnabled(modelReady);
        button.active(engine.isListening());
        button.unavailable(!available);
        button.setContentDescription(
            engine.isListening() ? "Dauerhaftes Zuhören ausschalten" : "Dauerhaftes Zuhören einschalten · " + description);
      }
    if (microphoneStatus != null) {
      microphoneStatus.setText(
          (engine.isListening() ? "Dauerhaftes Zuhören aktiv · " + description : description)+"\nGerätesteuerung: "+(TrainingAccessibilityService.available()?"aktiv":"nicht aktiviert"));
      microphoneStatus.setTextColor(available ? 0xff9cb7ad : 0xffffce8c);
    }
    if (source != null) source.setEnabled(!engine.isListening() && !busy);
  }

  void inputsChanged() {
    if (destroyed) return;
    int input = prefs().getInt("input", 0);
    if (engine.isListening() && microphones.find(input) == null){reconnectPending=true;engine.cancel("Mikrofon getrennt · Aufnahme verworfen");}
    updateMic();
    ensureListening();
  }

  void showStatus(String s, boolean transientMessage) {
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
    else if (!expanded && modelReady && !engine.isListening()) main.postDelayed(hideStatus, 1800);
    clampSoon();
  }

  static void musicResult(String action,String result){OverlayService service=running;if(service!=null)service.main.post(()->{if(!service.destroyed){service.commandStatus(new CommandParser.Command(action,null,null),result);service.showStatus(result,true);}});}

  void media(String action) {
    if(busy){showStatus("Gerätesteuerung läuft · bitte kurz warten",true);return;}
    String result=VoiceCommands.run(this,action);commandStatus(new CommandParser.Command(action,null,null),result);showStatus(result,true);
  }

  void recognitionStatus(String stage,CommandParser.Command command){try{
    org.json.JSONObject value=new org.json.JSONObject().put("stage",stage).put("action",command.action).put("at_epoch",System.currentTimeMillis()/1000);
    if(command.kilograms!=null)value.put("target_kg",command.kilograms);
    ParentStore.write(new java.io.File(getExternalFilesDir(null),"voice-recognition-status.json"),value.toString());
  }catch(Exception ignored){}}
  void commandStatus(CommandParser.Command command,String outcome){commandStatus(command,outcome,0);}
  void commandStatus(CommandParser.Command command,String outcome,long recognizedAt){try{org.json.JSONObject value=new org.json.JSONObject().put("event_id",java.util.UUID.randomUUID().toString()).put("action",command.action).put("result",outcome).put("at_epoch",System.currentTimeMillis()/1000);if(recognizedAt>0)value.put("command_latency_ms",android.os.SystemClock.elapsedRealtime()-recognizedAt);if(command.kilograms!=null)value.put("target_kg",command.kilograms);ParentStore.write(new java.io.File(getExternalFilesDir(null),"voice-command-status.json"),value.toString());}catch(Exception ignored){}}
  void execute(CommandParser.Command command,String heard){execute(command,heard,android.os.SystemClock.elapsedRealtime());}
  void execute(CommandParser.Command command, String heard,long recognizedAt) {
    if(busy){
      if(command.action.equals("load_off")){stopAfterAction=true;stopHeard=heard;showStatus("Ausschalten angefordert · vorherige Bedienaktion wird abgeschlossen",true);}
      else showStatus("Vorheriger Trainingsbefehl wird noch verarbeitet · bitte kurz warten",true);
      return;
    }
    if (command.action.equals("none")) {
      showStatus(CommandFeedback.format(heard, command.prompt), true);
      return;
    }
    if(command.action.equals("weight_set")||command.action.equals("rotate")){
      if(busy){showStatus("Vorheriger Steuerbefehl wird noch verarbeitet · bitte kurz warten",true);return;}
      if(deviceControl==null){showStatus("Lokale Steuerung nicht eingerichtet · keine Änderung",true);return;}
      busy=true;updateMic();showStatus(CommandFeedback.format(heard,"Gerätezustand wird geprüft …"),false);
      commands.execute(()->{
        String message;
        try{message=deviceControl.execute(command);}catch(Exception unavailable){message="Steuerverbindung oder Trainingszustand nicht bestätigt · keine Änderung";}
        final String result=message;ui(()->{busy=false;updateMic();commandStatus(command,result,recognizedAt);showStatus(CommandFeedback.format(heard,result),true);if(stopAfterAction){stopAfterAction=false;execute(CommandParser.parse("Gewicht ausschalten"),stopHeard);}});
      });return;
    }
    if (CommandParser.trainingAction(command.action)) {
      busy = true;
      updateMic();
      showStatus(
          CommandFeedback.format(
              heard,
              command.kilograms != null
                  ? "Gewicht auf " + command.kilograms + " kg · wird geprüft …"
                  : command.action.equals("load_on")?"Vorhandene Last einschalten · Zustand wird geprüft …":command.action.equals("load_off")?"Last ausschalten · Zustand wird geprüft …":"Trainingspause · Zustand wird geprüft …"),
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
    if(destroyed||!modelReady||engine.isListening()||!prefs().getBoolean("voice_enabled",true))return;
    int input=prefs().getInt("input",0);if(!microphones.permitted()||microphones.find(input)==null)return;
    reconnectPending=false;beginListening();
  }
  void listen() {
    if (!modelReady) return;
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
      showStatus(microphones.describe(input), true);
      return;
    }
    engine.start(input,recognitionListener());
    updateMic();
  }
  SpeechEngine.Listener recognitionListener(){
    return new SpeechEngine.Listener() {
          public void status(String s) {
            ui(
                () -> {
                  showStatus(s, false);
                  updateMic();
                });
          }

          public void partial(String s) {
            ui(() -> {CommandParser.Command command=CommandParser.parse(s);if(!command.action.equals("none"))recognitionStatus("partial_only",command);showStatus("Höre: " + s, false);main.postDelayed(hideStatus,2500);});
          }

          public void decision(String stage,CommandParser.Command command){ui(()->recognitionStatus(stage,command));}

          public void result(String s){result(s,android.os.SystemClock.elapsedRealtime());}
          public void result(String s,long recognizedAt){ui(()->execute(CommandParser.parse(s),s,recognizedAt));}

          public void done() {
            ui(
                () -> {
                  updateMic();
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
    clampSoon();
  }

  @Override
  public int onStartCommand(Intent i, int flags, int id) {
    if(i!=null&&i.getBooleanExtra("boot_start",false))BootStart.status(this,"overlay_started",null);
    if (i != null && "close".equals(i.getAction())) stopSelf();
    return START_NOT_STICKY;
  }

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public void onDestroy() {
    destroyed = true;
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
