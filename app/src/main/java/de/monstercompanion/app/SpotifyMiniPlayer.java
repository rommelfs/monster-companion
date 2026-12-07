package de.monstercompanion.app;

import android.content.*;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.*;
import android.text.TextUtils;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
  TextView profile, account, feedback, check, trackTitle, artist;
  ImageView artwork;
  final ExecutorService trackWorker = Executors.newSingleThreadExecutor();
  boolean readingTrack;
  long nextTrackRead;
  String shownCover = "", lastReceipt = "";
  ControlIcon previous, playback, next;
  String profileId = "";
  String preparedProfile = "";
  boolean attached, suppressed, disposed;
  boolean familyRemote;
  final Runnable poll = new Runnable() {
    public void run() { if (disposed || !attached) return; refresh(); main.postDelayed(this, 2000); }
  };

  SpotifyMiniPlayer(Context context, WindowManager windows, Runnable onClose) {
    this.context = context; this.windows = windows; this.onClose = onClose;
    accounts = new SpotifyControlStore(context);
  }
  String localized(String de,String en){return CompanionLanguage.english(context)?en:de;}
  void showFeedback(String result){
    if (result.equals("Spotify spielt") || result.equals("Spotify pausiert")) {
      setPlaying(result.equals("Spotify spielt"));
      result = "";
    }
    feedback.setText(CompanionLanguage.english(context)?CompanionFeedback.english(result):result);
    feedback.setVisibility(result.isEmpty() ? View.GONE : View.VISIBLE);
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
    root.setPadding(dp(10), dp(8), dp(8), dp(5));
    root.setBackground(CompanionStyle.surface(context,0xf518201e,18,0x59607c70)); root.setElevation(dp(6));

    LinearLayout header = new LinearLayout(context);
    header.setGravity(Gravity.CENTER_VERTICAL);
    root.addView(header);
    artwork = new ImageView(context);
    artwork.setBackground(CompanionStyle.surface(context,0xff293a34,8,0));
    artwork.setClipToOutline(true);
    artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
    artwork.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    LinearLayout.LayoutParams artSize = new LinearLayout.LayoutParams(dp(46), dp(46));
    artSize.setMarginEnd(dp(10));
    header.addView(artwork, artSize);

    LinearLayout trackLabels = new LinearLayout(context);
    trackLabels.setOrientation(LinearLayout.VERTICAL);
    trackLabels.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(trackLabels, new LinearLayout.LayoutParams(0, dp(46), 1));
    trackTitle = text("Spotify", 15, 0xfff0f8f2);
    trackTitle.setTypeface(null, Typeface.BOLD);
    trackTitle.setSingleLine(true);
    trackTitle.setEllipsize(TextUtils.TruncateAt.END);
    trackLabels.addView(trackTitle);
    artist = text("", 12, 0xffadc3b6);
    artist.setSingleLine(true);
    artist.setEllipsize(TextUtils.TruncateAt.END);
    artist.setVisibility(View.GONE);
    trackLabels.addView(artist);

    icon(header, "more", localized("Spotify-Kontooptionen","Spotify account options"), () -> {
      options.setVisibility(options.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
      refresh();
    });
    icon(header, "close", localized("Spotify-Player schließen","Close Spotify player"), this::close);

    LinearLayout controls = new LinearLayout(context);
    controls.setGravity(Gravity.CENTER);
    root.addView(controls);
    previous = icon(controls, "previous", localized("Vorheriger Spotify-Titel","Previous Spotify track"), () -> command("previous"));
    playback = icon(controls, "spotify_playback", localized("Spotify abspielen", "Play Spotify"), () -> command("play_pause"));
    next = icon(controls, "next", localized("Nächster Spotify-Titel","Next Spotify track"), () -> command("next"));
    profile = text("", 12, 0xffd5e0dc);
    profile.setSingleLine(true);
    root.addView(profile);
    account = text("", 12, 0xffadc3b6);
    account.setMaxLines(2);
    root.addView(account);
    feedback = text("", 11, 0xffffce8c);
    feedback.setMaxLines(3);
    feedback.setVisibility(View.GONE);
    root.addView(feedback);
    check = text(localized("Konto prüfen / verbinden","Verify or connect account"), 12, 0xffb6ddce); check.setGravity(Gravity.CENTER_VERTICAL);
    check.setPadding(dp(4), 0, dp(4), 0); check.setMinHeight(dp(44)); check.setOnClickListener(v -> prepare());
    root.addView(check);
    options = new LinearLayout(context); options.setOrientation(LinearLayout.VERTICAL); options.setVisibility(View.GONE); root.addView(options);
    TextView recheck = text(localized("Spotify-Konto erneut prüfen","Verify Spotify account again"), 12, 0xffb6ddce); recheck.setMinHeight(dp(44)); recheck.setGravity(Gravity.CENTER_VERTICAL); recheck.setOnClickListener(v -> prepare()); options.addView(recheck);
    TextView binding = text(localized("Kontozuordnung auf diesem Gerät","Account mapping on this device"), 12, 0xffb6ddce); binding.setMinHeight(dp(44)); binding.setGravity(Gravity.CENTER_VERTICAL);
    binding.setOnClickListener(v -> context.startActivity(new Intent(context,SpotifyBindingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))); options.addView(binding);
    TextView login = text(localized("Spotify-App zur Anmeldung öffnen","Open Spotify to sign in"), 12, 0xffb6ddce); login.setMinHeight(dp(44)); login.setGravity(Gravity.CENTER_VERTICAL);
    login.setOnClickListener(v -> showFeedback(SpotifyWrapper.fullScreen(context))); options.addView(login);
    TextView back = text(localized("Zurück zu Speediance", "Back to Speediance"), 12, 0xffb6ddce);
    back.setMinHeight(dp(44)); back.setGravity(Gravity.CENTER_VERTICAL);
    back.setOnClickListener(v -> showFeedback(SpeedianceNavigation.open(context))); options.addView(back);
    layout = new WindowManager.LayoutParams(dp(300), WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, windowFlags(), PixelFormat.TRANSLUCENT);
    layout.gravity = Gravity.TOP | Gravity.LEFT;
    layout.x = prefs().getInt("x", dp(18)); layout.y = prefs().getInt("y", dp(150));
    drag(artwork);
    drag(trackLabels);
    root.setVisibility(suppressed ? View.GONE : View.VISIBLE);
    windows.addView(root, layout); attached = true;
    clampSoon(); main.post(poll);
  }
  void command(String action) {
    // Re-read the UI binding at the tap, then independently read the native identity in the worker.
    refresh();
    if (profileId.isEmpty() || LocalSpotifyController.profileCheckPending() || LocalSpotifyController.busy()) return;
    if (accounts.label(profileId).isEmpty()) return;
    if (action.equals("play_pause")) action = "mini_play_pause";
    else if (!accounts.ready(profileId)) return;
    showFeedback(LocalMusicControl.submit(context, action, profileId));
    clampSoon();
  }
  void prepare() {
    refresh();
    if (profileId.isEmpty() || LocalSpotifyController.profileCheckPending() || LocalSpotifyController.busy()) return;
    String action = accounts.label(profileId).isEmpty() ? "link" : "prepare";
    showFeedback(LocalSpotifyController.submit(context, action, profileId));
    clampSoon();
  }
  void refresh() {
    if (root == null) return;
    LocalSpotifyController.refreshProfile(context);
    JSONObject active = LocalSpotifyController.profileCheckPending() ? null : accounts.currentProfile();
    String id = active == null ? "" : active.optString("profile_id");
    familyRemote = active != null && active.optBoolean("spotify_app_remote");
    if (!id.equals(profileId)) {
      profileId = id;
      preparedProfile = "";
      lastReceipt = "";
      showFeedback("");
      showTrack(new JSONObject());
      nextTrackRead = 0;
    }
    profile.setText(active == null ? localized("Speediance-Benutzer wird geprüft …","Checking the Speediance profile …") : "Speediance · " + active.optString("display_name"));
    boolean ready = !id.isEmpty() && accounts.ready(id);
    String label = id.isEmpty() ? "" : accounts.label(id);
    if (!suppressed && familyRemote && ready && !preparedProfile.equals(id)
        && !LocalSpotifyController.busy()) {
      preparedProfile = id;
      LocalSpotifyController.preconnectMini(context, id);
    }
    JSONObject latest=accounts.latest();
    boolean checkFailed=latest!=null && !id.isEmpty() && id.equals(latest.optString("profile_id"))
        && ("blocked".equals(latest.optString("status")) || "needs_account".equals(latest.optString("status")));
    account.setText(id.isEmpty() ? localized("Keine bestätigte Profilzuordnung","No confirmed profile mapping") : ready ? "Spotify · " + label
        : accounts.pending(id) ? localized("Spotify-Konto wird geprüft …","Checking Spotify account …") : label.isEmpty() ? localized("Spotify-Konto noch nicht verbunden","Spotify account is not connected") : localized("Spotify · Prüfung bei Play · ","Spotify · verified on Play · ") + label);
    boolean idle = !LocalSpotifyController.busy();
    playback.setEnabled(!label.isEmpty() && idle);
    previous.setEnabled(ready && idle);
    next.setEnabled(ready && idle);
    boolean showingOptions = options.getVisibility() == View.VISIBLE;
    profile.setVisibility(showingOptions ? View.VISIBLE : View.GONE);
    account.setVisibility(!ready || showingOptions ? View.VISIBLE : View.GONE);
    if (ready) refreshTrack(id); else showTrack(new JSONObject());
    check.setVisibility(!id.isEmpty() && (label.isEmpty() || !ready && checkFailed) ? View.VISIBLE : View.GONE);
    check.setEnabled(!LocalSpotifyController.busy());
    check.setText(label.isEmpty()
        ? localized("Aktives Spotify-Konto verknüpfen", "Link the active Spotify account")
        : localized("Spotify-Konto bestätigen", "Verify Spotify account"));
    if (checkFailed && !LocalSpotifyController.busy())
      showFeedback(latest.optString("message","Spotify-Konto nicht bestätigt · bitte Anmeldung prüfen und erneut verbinden."));

    try {
      JSONObject receipt = new JSONObject(ParentStore.read(new java.io.File(context.getExternalFilesDir(null), "music-command-status.json")));
      String receiptKey = receipt.toString();
      if (!id.isEmpty() && id.equals(receipt.optString("profile_id"))
          && System.currentTimeMillis()/1000-receipt.optLong("at_epoch", 0)<15
          && !receiptKey.equals(lastReceipt)) {
        lastReceipt = receiptKey;
        String result = receipt.optString("result");
        if (ready || (!result.equals("Spotify spielt") && !result.equals("Spotify pausiert")))
          showFeedback(result.equals("Spotify-Konto direkt am Gerät bestätigt") ? "" : result);
      }
    } catch (Exception ignored) {}
    clampSoon();
  }
  private void refreshTrack(String profile) {
    long now = SystemClock.elapsedRealtime();
    if (suppressed || readingTrack || LocalSpotifyController.busy() || now < nextTrackRead) return;
    long generation = accounts.generation();
    readingTrack = true;
    nextTrackRead = now + 4500;
    trackWorker.execute(() -> {
      JSONObject observed;
      try {
        observed = SpotifyTrackReader.read(context, profile);
      } catch (Exception unavailable) {
        observed = new JSONObject();
      }
      JSONObject current = observed;
      main.post(() -> {
        readingTrack = false;
        if (disposed || !attached || suppressed || LocalSpotifyController.profileCheckPending()
            || generation != accounts.generation() || !profile.equals(profileId) || !accounts.ready(profile)) return;
        showTrack(current);
      });
    });
  }

  private void setPlaying(boolean playing) {
    playback.active(playing);
    playback.setContentDescription(playing ? localized("Spotify pausieren", "Pause Spotify")
        : localized("Spotify abspielen", "Play Spotify"));
  }

  void showTrack(JSONObject track) {
    String title = track.optString("title");
    String performer = track.optString("artist");
    String cover = track.optString("cover");
    trackTitle.setText(title.isEmpty() ? "Spotify" : title);
    artist.setText(performer);
    artist.setVisibility(performer.isEmpty() ? View.GONE : View.VISIBLE);
    setPlaying(track.optBoolean("playing"));
    if (!shownCover.equals(cover)) {
      shownCover = cover;
      artwork.setImageDrawable(null);
      if (!cover.isEmpty() && cover.length() <= 65536) {
        try {
          byte[] bytes = Base64.decode(cover, Base64.NO_WRAP);
          artwork.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.length));
        } catch (IllegalArgumentException ignored) {}
      }
    }
  }

  void operationFinished() {
    nextTrackRead = 0;
    refresh();
  }

  void setSuppressed(boolean value) {
    suppressed = value;
    if (root != null) { root.setVisibility(value ? View.GONE : View.VISIBLE); if (!value) refresh(); }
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
    trackWorker.shutdownNow();
    if (attached) { windows.removeView(root); attached=false; }
  }
}
