package de.monstercompanion.app;

import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;

/** A bounded, nonmodal window owned and removed by the existing foreground service. */
final class SpotifyMiniPlayer {
  final Context context;
  final WindowManager windows;
  final Handler main = new Handler(Looper.getMainLooper());
  final SpotifyControlStore accounts;
  final Runnable onClose;
  LinearLayout root;
  LinearLayout options;
  WindowManager.LayoutParams layout;
  TextView profile, account, feedback, check;
  ControlIcon previous, playback, next;
  String profileId = "";
  boolean attached, suppressed, disposed;
  final Runnable poll = new Runnable() {
    public void run() { if (disposed || !attached) return; refresh(); main.postDelayed(this, 2000); }
  };

  SpotifyMiniPlayer(Context context, WindowManager windows, Runnable onClose) {
    this.context = context; this.windows = windows; this.onClose = onClose;
    accounts = new SpotifyControlStore(context);
  }
  String localized(String de,String en){return CompanionLanguage.english(context)?en:de;}
  void showFeedback(String result){
    feedback.setText(CompanionLanguage.english(context)?CompanionFeedback.english(result):result);
  }
  int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
  SharedPreferences prefs() { return context.getSharedPreferences("spotify-mini-player", 0); }
  TextView text(String value, int size, int color) {
    TextView view = new TextView(context); view.setText(value); view.setTextSize(size); view.setTextColor(color); return view;
  }
  ControlIcon icon(LinearLayout row, String glyph, String label, Runnable action) {
    ControlIcon view = new ControlIcon(context, glyph, label);
    row.addView(view, new LinearLayout.LayoutParams(dp(48), dp(48)));
    view.setOnClickListener(v -> action.run()); return view;
  }
  static int windowFlags() {
    return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
  }
  void show() {
    if (disposed) return;
    if (attached) { refresh(); return; }
    root = new LinearLayout(context); root.setOrientation(LinearLayout.VERTICAL);
    root.setContentDescription("Spotify-Mini-Player"); root.setClickable(true);
    root.setPadding(dp(12), dp(4), dp(12), dp(10));
    root.setBackground(CompanionStyle.surface(context,0xf121242b,20,0x354e5462)); root.setElevation(dp(6));
    LinearLayout header = new LinearLayout(context); header.setGravity(Gravity.CENTER_VERTICAL); root.addView(header);
    ControlIcon grip = icon(header, "grip", localized("Spotify-Player verschieben","Move Spotify player"), () -> {});
    TextView title = text("Spotify", 18, 0xffeff5f2); title.setTypeface(null, Typeface.BOLD);
    title.setGravity(Gravity.CENTER_VERTICAL); title.setContentDescription(localized("Spotify-Player verschieben","Move Spotify player"));
    header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
    icon(header, "more", localized("Spotify-Kontooptionen","Spotify account options"), () -> { options.setVisibility(options.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE); clampSoon(); });
    icon(header, "close", localized("Spotify-Player schließen","Close Spotify player"), this::close);
    profile = text(localized("Profil wird geprüft …","Checking profile …"), 12, 0xffd5e0dc); profile.setSingleLine(true); root.addView(profile);
    account = text("", 12, 0xffa3c6b7); account.setMaxLines(2); root.addView(account);
    LinearLayout controls = new LinearLayout(context); controls.setGravity(Gravity.CENTER); root.addView(controls);
    previous = icon(controls, "previous", localized("Vorheriger Spotify-Titel","Previous Spotify track"), () -> command("previous"));
    playback = icon(controls, "play_pause", localized("Spotify Wiedergabe oder Pause","Play or pause Spotify"), () -> command("play_pause"));
    next = icon(controls, "next", localized("Nächster Spotify-Titel","Next Spotify track"), () -> command("next"));
    feedback = text("", 11, 0xffffce8c); feedback.setMaxLines(3); root.addView(feedback);
    check = text(localized("Konto prüfen / verbinden","Verify or connect account"), 12, 0xffb6ddce); check.setGravity(Gravity.CENTER_VERTICAL);
    check.setPadding(dp(4), 0, dp(4), 0); check.setMinHeight(dp(44)); check.setOnClickListener(v -> prepare());
    root.addView(check);
    options = new LinearLayout(context); options.setOrientation(LinearLayout.VERTICAL); options.setVisibility(View.GONE); root.addView(options);
    TextView recheck = text(localized("Spotify-Konto erneut prüfen","Verify Spotify account again"), 12, 0xffb6ddce); recheck.setMinHeight(dp(44)); recheck.setGravity(Gravity.CENTER_VERTICAL); recheck.setOnClickListener(v -> prepare()); options.addView(recheck);
    TextView binding = text(localized("Kontozuordnung auf diesem Gerät","Account mapping on this device"), 12, 0xffb6ddce); binding.setMinHeight(dp(44)); binding.setGravity(Gravity.CENTER_VERTICAL);
    binding.setOnClickListener(v -> context.startActivity(new Intent(context,SpotifyBindingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))); options.addView(binding);
    TextView login = text(localized("Spotify-App zur Anmeldung öffnen","Open Spotify to sign in"), 12, 0xffb6ddce); login.setMinHeight(dp(44)); login.setGravity(Gravity.CENTER_VERTICAL);
    login.setOnClickListener(v -> { feedback.setText(SpotifyWrapper.fullScreen(context)); close(); }); options.addView(login);
    layout = new WindowManager.LayoutParams(dp(300), WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, windowFlags(), PixelFormat.TRANSLUCENT);
    layout.gravity = Gravity.TOP | Gravity.LEFT;
    layout.x = prefs().getInt("x", dp(18)); layout.y = prefs().getInt("y", dp(150));
    drag(grip); drag(title);
    root.setVisibility(suppressed ? View.GONE : View.VISIBLE);
    windows.addView(root, layout); attached = true;
    clampSoon(); main.post(poll);
  }
  void command(String action) {
    // Re-read the UI binding at the tap, then independently read the native identity in the worker.
    refresh();
    if (profileId.isEmpty() || accounts.label(profileId).isEmpty()) {
      feedback.setText(localized("Bitte zuerst ein Spotify-Konto zuordnen.","Link a Spotify account first.")); return;
    }
    showFeedback(LocalMusicControl.submit(context, action, profileId)); clampSoon();
  }
  void prepare() {
    refresh();
    if (profileId.isEmpty()) { feedback.setText(localized("Angemeldeter Speediance-Benutzer noch nicht bestätigt.","Speediance profile is still being verified.")); return; }
    try { accounts.request(profileId, "prepare", true); showFeedback("Spotify-Konto wird lokal geprüft …"); }
    catch (Exception missing) { feedback.setText(localized("Spotify-Konto für diesen Benutzer zuerst zuordnen und anmelden.","Link and sign in to Spotify for this profile first.")); }
    clampSoon();
  }
  void refresh() {
    if (root == null) return;
    LocalSpotifyController.refreshProfile(context);
    JSONObject active = accounts.currentProfile();
    String id = active == null ? "" : active.optString("profile_id");
    if (!id.equals(profileId)) { profileId = id; feedback.setText(""); }
    profile.setText(active == null ? localized("Speediance-Benutzer wird geprüft …","Checking the Speediance profile …") : "Speediance · " + active.optString("display_name"));
    boolean ready = !id.isEmpty() && accounts.ready(id);
    String label = id.isEmpty() ? "" : accounts.label(id);
    account.setText(id.isEmpty() ? localized("Keine bestätigte Profilzuordnung","No confirmed profile mapping") : ready ? "Spotify · " + label
        : accounts.pending(id) ? localized("Spotify-Konto wird geprüft …","Checking Spotify account …") : label.isEmpty() ? localized("Spotify-Konto noch nicht verbunden","Spotify account is not connected") : localized("Spotify-Konto bitte bestätigen · ","Verify Spotify account · ") + label);
    for (ControlIcon button : new ControlIcon[] {previous, playback, next}) button.setEnabled(!label.isEmpty()&&!LocalSpotifyController.busy());
    check.setVisibility(ready ? View.GONE : View.VISIBLE);
    JSONObject latest=accounts.latest();
    if (latest!=null && !id.isEmpty() && id.equals(latest.optString("profile_id")) && "blocked".equals(latest.optString("status")))
      showFeedback(latest.optString("message","Spotify-Konto nicht bestätigt · bitte Anmeldung prüfen und erneut verbinden."));
    else if (ready && localized("Spotify-Konto wird lokal geprüft …","Checking the Spotify account on this device …").contentEquals(feedback.getText())) feedback.setText("");
    try {
      JSONObject receipt = new JSONObject(ParentStore.read(new java.io.File(context.getExternalFilesDir(null), "music-command-status.json")));
      if (!id.isEmpty() && id.equals(receipt.optString("profile_id")) && System.currentTimeMillis()/1000-receipt.optLong("at_epoch", 0)<15)
        showFeedback(receipt.optString("result"));
    } catch (Exception ignored) {}
    clampSoon();
  }
  void setSuppressed(boolean value) {
    suppressed = value;
    if (root != null) { root.setVisibility(value ? View.GONE : View.VISIBLE); if (!value) clampSoon(); }
  }
  void drag(View grip) {
    grip.setOnTouchListener(new View.OnTouchListener() {
      int x, y; float startX, startY; boolean moved;
      public boolean onTouch(View view, android.view.MotionEvent event) {
        switch (event.getActionMasked()) {
          case MotionEvent.ACTION_DOWN: x=layout.x; y=layout.y; startX=event.getRawX(); startY=event.getRawY(); moved=false; return true;
          case MotionEvent.ACTION_MOVE:
            if (Math.abs(event.getRawX()-startX)+Math.abs(event.getRawY()-startY)>ViewConfiguration.get(context).getScaledTouchSlop()) moved=true;
            if (moved) { layout.x=x+Math.round(event.getRawX()-startX); layout.y=y+Math.round(event.getRawY()-startY); clamp(); }
            return true;
          case MotionEvent.ACTION_UP:
            if (moved) prefs().edit().putInt("x",layout.x).putInt("y",layout.y).apply(); else view.performClick(); return true;
          case MotionEvent.ACTION_CANCEL: clampSoon(); return true;
          default: return true;
        }
      }
    });
  }
  void clampSoon() { if (root != null) root.post(() -> { if (attached && !disposed) clamp(); }); }
  void clamp() {
    android.graphics.Point size = new android.graphics.Point(); windows.getDefaultDisplay().getSize(size);
    int width=Math.min(dp(300), Math.max(dp(160),size.x-dp(16)));
    layout.width=width;
    layout.x=Math.max(0,Math.min(layout.x,Math.max(0,size.x-width)));
    layout.y=Math.max(dp(24),Math.min(layout.y,Math.max(dp(24),size.y-root.getHeight()-dp(20))));
    if (attached) windows.updateViewLayout(root,layout);
  }
  void close() {
    dispose(); onClose.run();
  }
  void dispose() {
    disposed=true; main.removeCallbacksAndMessages(null);
    if (attached) { windows.removeView(root); attached=false; }
  }
}
