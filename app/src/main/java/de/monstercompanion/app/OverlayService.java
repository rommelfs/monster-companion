package de.monstercompanion.app;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;

public class OverlayService extends Service {
  WindowManager windows;
  WindowManager.LayoutParams params;
  LinearLayout panel;
  TextView status;
  Button mic;
  Spinner source;
  SpeechEngine engine;
  final Handler main = new Handler(Looper.getMainLooper());
  boolean destroyed = false;

  int dp(int n) {
    return (int) (n * getResources().getDisplayMetrics().density);
  }

  @Override
  public void onCreate() {
    super.onCreate();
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
    Intent end = new Intent(this, OverlayService.class).setAction("close");
    PendingIntent close =
        PendingIntent.getService(
            this, 1, end, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    Notification n =
        new Notification.Builder(this, "companion")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Monster Companion")
            .setContentText("Mikrofon nur nach Tippen · lokal auf dem Gerät")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "Beenden", close).build())
            .build();
    startForeground(1, n);
    engine = new SpeechEngine(this);
    windows = (WindowManager) getSystemService(WINDOW_SERVICE);
    panel = new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(dp(12), dp(8), dp(12), dp(10));
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.rgb(23, 31, 38));
    bg.setCornerRadius(dp(18));
    bg.setStroke(dp(1), Color.rgb(64, 100, 92));
    panel.setBackground(bg);
    panel.setElevation(dp(8));
    LinearLayout header = new LinearLayout(this);
    TextView grip = new TextView(this);
    grip.setText("⠿  MONSTER");
    grip.setTextColor(Color.rgb(108, 235, 184));
    grip.setTextSize(13);
    grip.setTypeface(null, Typeface.BOLD);
    grip.setPadding(0, dp(8), 0, dp(8));
    header.addView(grip, new LinearLayout.LayoutParams(0, dp(40), 1));
    Button x = new Button(this);
    x.setText("×");
    x.setContentDescription("Overlay beenden");
    header.addView(x, new LinearLayout.LayoutParams(dp(48), dp(40)));
    x.setOnClickListener(v -> stopSelf());
    panel.addView(header);
    status = new TextView(this);
    status.setText("Bereit · Tippe auf Mikrofon");
    status.setTextColor(Color.WHITE);
    status.setTextSize(14);
    status.setMinHeight(dp(56));
    status.setMaxLines(4);
    panel.addView(status);
    source = new Spinner(this);
    source.setAdapter(
        new ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            new String[] {"USB-Mikrofon", "Gerätemikrofon", "Bluetooth-Headset"}) {
          @Override
          public View getView(int position, View convert, android.view.ViewGroup parent) {
            TextView t = (TextView) super.getView(position, convert, parent);
            t.setTextColor(Color.WHITE);
            t.setTextSize(14);
            return t;
          }

          @Override
          public View getDropDownView(int position, View convert, android.view.ViewGroup parent) {
            TextView t = (TextView) super.getDropDownView(position, convert, parent);
            t.setTextColor(Color.BLACK);
            t.setBackgroundColor(Color.WHITE);
            t.setPadding(dp(12), dp(14), dp(12), dp(14));
            return t;
          }
        });
    source.setContentDescription("Mikrofonquelle");
    panel.addView(source);
    mic = new Button(this);
    mic.setText("Mikrofon starten");
    panel.addView(mic, new LinearLayout.LayoutParams(-1, dp(48)));
    mic.setOnClickListener(
        v -> {
          if (engine.isListening()) {
            engine.stop();
            mic.setText("Wird beendet …");
          } else listen();
        });
    LinearLayout controls = new LinearLayout(this);
    button(controls, "▶", "play");
    button(controls, "Ⅱ", "pause");
    button(controls, "↠", "next");
    panel.addView(controls);
    Button spotify = new Button(this);
    spotify.setText("Spotify öffnen");
    spotify.setOnClickListener(v -> status.setText(MusicCommands.run(this, "open")));
    panel.addView(spotify, new LinearLayout.LayoutParams(-1, dp(44)));
    params =
        new WindowManager.LayoutParams(
            dp(240),
            -2,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT);
    params.gravity = Gravity.TOP | Gravity.LEFT;
    params.x = dp(12);
    params.y = dp(100);
    grip.setOnTouchListener(
        new View.OnTouchListener() {
          int x, y;
          float downX, downY;

          public boolean onTouch(View v, android.view.MotionEvent e) {
            if (e.getAction() == 0) {
              x = params.x;
              y = params.y;
              downX = e.getRawX();
              downY = e.getRawY();
              return true;
            }
            if (e.getAction() == 2) {
              params.x =
                  Math.max(
                      0,
                      Math.min(
                          windows.getDefaultDisplay().getWidth() - panel.getWidth(),
                          x + (int) (e.getRawX() - downX)));
              params.y =
                  Math.max(
                      0,
                      Math.min(
                          windows.getDefaultDisplay().getHeight() - panel.getHeight(),
                          y + (int) (e.getRawY() - downY)));
              windows.updateViewLayout(panel, params);
              return true;
            }
            return true;
          }
        });
    try {
      windows.addView(panel, params);
      mic.setEnabled(false);
      engine.prepare(
          new SpeechEngine.Listener() {
            public void status(String s) {
              ui(() -> status.setText(s));
            }

            public void partial(String s) {}

            public void result(String s) {}

            public void done() {
              ui(() -> mic.setEnabled(true));
            }
          });
    } catch (Exception e) {
      android.util.Log.e("MonsterCompanion", "Overlay konnte nicht starten", e);
      stopSelf();
    }
  }

  void button(LinearLayout row, String text, String action) {
    Button b = new Button(this);
    b.setText(text);
    b.setContentDescription(action);
    row.addView(b, new LinearLayout.LayoutParams(0, dp(48), 1));
    b.setOnClickListener(v -> status.setText(MusicCommands.run(this, action)));
  }

  void ui(Runnable r) {
    main.post(
        () -> {
          if (!destroyed) r.run();
        });
  }

  void listen() {
    mic.setText("Aufnahme beenden");
    source.setEnabled(false);
    engine.start(
        source.getSelectedItemPosition(),
        new SpeechEngine.Listener() {
          public void status(String s) {
            ui(() -> status.setText(s));
          }

          public void partial(String s) {
            ui(() -> status.setText("„" + s + "“"));
          }

          public void result(String s) {
            ui(
                () ->
                    status.setText(
                        "„"
                            + s
                            + "“\n"
                            + MusicCommands.run(OverlayService.this, MusicCommands.classify(s))));
          }

          public void done() {
            ui(
                () -> {
                  mic.setText("Mikrofon starten");
                  source.setEnabled(true);
                });
          }
        });
  }

  @Override
  public int onStartCommand(Intent i, int flags, int id) {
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
    if (engine != null) engine.close();
    if (panel != null && panel.getParent() != null) windows.removeView(panel);
    main.removeCallbacksAndMessages(null);
    stopForeground(true);
    super.onDestroy();
  }
}
