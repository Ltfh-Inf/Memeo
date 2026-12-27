package cn.biaoqing.pocket;

import static android.view.WindowManager.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.core.content.ContextCompat;

public final class BubbleService extends Service {
  static final String STOP = "cn.biaoqing.pocket.STOP";
  static boolean running;
  private boolean foregroundReady;
  private WindowManager wm;
  private Ui ui;
  private String languageTag;
  private final SharedPreferences.OnSharedPreferenceChangeListener languageChange =
      (prefs, key) -> refreshLanguage();
  private ImageView bubble;
  private WindowManager.LayoutParams icon;
  private final ValueAnimator snap = new ValueAnimator();
  private boolean dockRight, trackingIcon;
  private FrameLayout shield;
  private SearchPanel panel;
  private StickerPreview preview;
  private int topInset, bottomInset;
  private boolean imeVisible;

  static boolean startIfAllowed(Context context) {
    if (!EntryActivity.accepted(context) || !Settings.canDrawOverlays(context)) return false;
    if (running) return true;
    try {
      return context.startForegroundService(new Intent(context, BubbleService.class)) != null;
    } catch (IllegalStateException | SecurityException denied) {
      // Background launches can be restricted. The next foreground visit can try again.
      return false;
    }
  }

  private TapArea chatBounds(int screenHeight, int visibleBottom) {
    return new TapArea(
        screenHeight,
        topInset,
        bottomInset,
        visibleBottom,
        getResources().getDisplayMetrics().density);
  }

  private static final String CHANNEL = "bubble";
  private final BroadcastReceiver dismissPicker =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
          String action = intent.getAction();
          if (Intent.ACTION_SCREEN_OFF.equals(action)
              || Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(action)) collapse();
        }
      };

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public void onCreate() {
    super.onCreate();
    wm = getSystemService(WindowManager.class);
    ui = new Ui(AppLanguage.localized(this));
    languageTag = ui.c.getResources().getConfiguration().getLocales().toLanguageTags();
    if (!EntryActivity.accepted(this) || !showNotification()) {
      stopSelf();
      return;
    }
    if (Build.VERSION.SDK_INT < 33)
      AppLanguage.legacyPrefs(this).registerOnSharedPreferenceChangeListener(languageChange);
    IntentFilter dismiss = new IntentFilter(Intent.ACTION_SCREEN_OFF);
    // Listen for system navigation (Home, Recents, etc.). Never request dismissal of other apps.
    dismiss.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
    ContextCompat.registerReceiver(
        this, dismissPicker, dismiss, ContextCompat.RECEIVER_NOT_EXPORTED);
    foregroundReady = true;
  }

  private boolean showNotification() {
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel(
            CHANNEL, ui.c.getString(R.string.bubble_channel), NotificationManager.IMPORTANCE_LOW));
    PendingIntent home =
        PendingIntent.getActivity(
            this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    PendingIntent stop =
        PendingIntent.getService(
            this,
            1,
            new Intent(this, BubbleService.class).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE);
    Notification notification =
        new Notification.Builder(ui.c, CHANNEL)
            .setSmallIcon(R.drawable.ic_meme_silhouette)
            .setContentTitle(
                ui.c.getString(R.string.bubble_notification, ui.c.getString(R.string.app_name)))
            .setContentText(ui.c.getString(R.string.notification_hint))
            .setContentIntent(home)
            .setOngoing(true)
            .addAction(
                new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(
                            this, R.drawable.cancel_drop),
                        ui.c.getString(R.string.bubble_stop),
                        stop)
                    .build())
            .build();
    try {
      if (Build.VERSION.SDK_INT >= 34)
        startForeground(9, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
      else startForeground(9, notification);
    } catch (IllegalStateException | SecurityException denied) {
      return false;
    }
    return true;
  }

  private void refreshLanguage() {
    Context localized = AppLanguage.localized(this);
    String now = localized.getResources().getConfiguration().getLocales().toLanguageTags();
    if (!foregroundReady || now.equals(languageTag)) return;
    collapse();
    ui = new Ui(localized);
    languageTag = now;
    if (bubble != null) bubble.setContentDescription(localized.getString(R.string.search_memes));
    showNotification();
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int id) {
    if (!foregroundReady
        || (intent != null && STOP.equals(intent.getAction()))
        || !Settings.canDrawOverlays(this)) {
      stopSelf();
      return START_NOT_STICKY;
    }
    if (bubble == null) addIcon();
    return START_STICKY;
  }

  private Point size() {
    if (Build.VERSION.SDK_INT >= 30) {
      Rect r = wm.getCurrentWindowMetrics().getBounds();
      return new Point(r.width(), r.height());
    }
    Point p = new Point();
    wm.getDefaultDisplay().getSize(p);
    return p;
  }

  private Point iconLimits() {
    Point p = size();
    return new Point(Math.max(0, p.x - icon.width), Math.max(0, p.y - icon.height - ui.dp(45)));
  }

  private void moveIcon(int x, int y) {
    icon.x = x;
    icon.y = y;
    if (bubble.isAttachedToWindow()) wm.updateViewLayout(bubble, icon);
  }

  private void dockIcon(boolean animate) {
    snap.cancel();
    Point limits = iconLimits();
    int target = dockRight ? limits.x : 0;
    int y = Math.max(0, Math.min(icon.y, limits.y));
    if (animate && icon.x != target && ValueAnimator.areAnimatorsEnabled()) {
      icon.y = y;
      snap.setIntValues(icon.x, target);
      snap.start();
    } else {
      moveIcon(target, y);
    }
  }

  private void addIcon() {
    bubble = ui.logo(R.drawable.ic_meme_cat);
    bubble.setContentDescription(ui.c.getString(R.string.search_memes));
    bubble.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
    icon =
        new WindowManager.LayoutParams(
            ui.dp(54),
            ui.dp(54),
            TYPE_APPLICATION_OVERLAY,
            FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    icon.gravity = Gravity.TOP | Gravity.START;
    SharedPreferences prefs = getSharedPreferences("bubble", 0);
    // Older versions saved an absolute x. Keep the side across display width changes.
    int right = iconLimits().x;
    dockRight = prefs.getBoolean("right", prefs.getInt("x", right) * 2 >= right);
    icon.y = prefs.getInt("y", size().y / 3);
    snap.setDuration(180);
    snap.setInterpolator(new DecelerateInterpolator());
    snap.addUpdateListener(a -> moveIcon((int) a.getAnimatedValue(), icon.y));
    dockIcon(false);
    if (!prefs.contains("right")) prefs.edit().putBoolean("right", dockRight).apply();
    int slop = ViewConfiguration.get(this).getScaledTouchSlop();
    bubble.setOnClickListener(v -> expand());
    bubble.setOnTouchListener(
        new View.OnTouchListener() {
          float x, y;
          int left, top;
          boolean moved;

          @Override
          public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
              case MotionEvent.ACTION_DOWN:
                snap.cancel();
                trackingIcon = true;
                left = icon.x;
                top = icon.y;
                x = e.getRawX();
                y = e.getRawY();
                moved = false;
                return true;
              case MotionEvent.ACTION_MOVE:
              case MotionEvent.ACTION_UP:
                if (!trackingIcon) return true;
                int dx = Math.round(e.getRawX() - x), dy = Math.round(e.getRawY() - y);
                if (Math.abs(dx) + Math.abs(dy) > slop) moved = true;
                if (moved) {
                  Point limit = iconLimits();
                  moveIcon(
                      Math.max(0, Math.min(left + dx, limit.x)),
                      Math.max(0, Math.min(top + dy, limit.y)));
                  if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    dockRight = icon.x * 2 >= limit.x;
                    prefs.edit().putBoolean("right", dockRight).putInt("y", icon.y).apply();
                  }
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                  trackingIcon = false;
                  dockIcon(moved);
                  if (!moved) v.performClick();
                }
                return true;
              case MotionEvent.ACTION_CANCEL:
              case MotionEvent.ACTION_POINTER_DOWN:
                if (trackingIcon) {
                  trackingIcon = false;
                  icon.y = top;
                  dockIcon(true);
                }
                return true;
              default:
                return true;
            }
          }
        });
    try {
      wm.addView(bubble, icon);
      running = true;
    } catch (RuntimeException e) {
      ui.toast(ui.c.getString(R.string.bubble_unavailable));
      stopSelf();
    }
    Pocket.get(this).changed();
  }

  void expand() {
    if (shield != null || getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
    topInset = 0;
    bottomInset = 0;
    imeVisible = false;
    Point screen = size();
    int width = Math.min(screen.x - ui.dp(24), ui.dp(440));
    int maxHeight = Math.max(ui.dp(268), screen.y - ui.dp(96));
    shield =
        new FrameLayout(ui.c) {
          private final int[] origin = new int[2];
          private int fullHeight, typingTop = -1;
          private boolean hadFocus;
          private final Rect panelBounds = new Rect();
          private final Runnable dismissIfInactive =
              () -> {
                if (shield == this
                    && !dragging()
                    && (!hasWindowFocus() || getWindowVisibility() != VISIBLE)) collapse();
              };

          @Override
          public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            removeCallbacks(dismissIfInactive);
            if (focused) hadFocus = true;
            // A drag deliberately gives up focus. Brief IME transitions can also take it.
            else if (hadFocus && !dragging()) postDelayed(dismissIfInactive, 180);
          }

          @Override
          protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (hadFocus && visibility != VISIBLE && !dragging()) post(dismissIfInactive);
          }

          @Override
          protected void onDetachedFromWindow() {
            removeCallbacks(dismissIfInactive);
            super.onDetachedFromWindow();
          }

          @Override
          protected void onMeasure(int w, int h) {
            if (panel != null && panel.getParent() == this) {
              // Some phones shorten the overlay even with ADJUST_NOTHING. Center within
              // its original bounds and let the IME cover the bottom, never the header.
              int viewport = MeasureSpec.getSize(h);
              fullHeight = Math.max(fullHeight, viewport);
              FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
              lp.height = panel.preferredHeight(width, maxHeight);
              int center = Math.max(0, (fullHeight - lp.height) / 2);
              if (panel.query.hasFocus() || imeVisible) {
                if (typingTop < 0) typingTop = panel.isLaidOut() ? panel.getTop() : center;
                getLocationOnScreen(origin);
                int visibleBottom = Math.min(viewport, screen.y - bottomInset - origin[1]);
                int minTop = Math.max(0, topInset - origin[1]);
                int maxTop = visibleBottom - panel.headerHeight() - ui.dp(8);
                lp.topMargin = Math.max(minTop, Math.min(typingTop, maxTop));
              } else {
                typingTop = -1;
                lp.topMargin = center;
              }
            }
            super.onMeasure(w, h);
          }

          @Override
          public boolean dispatchTouchEvent(MotionEvent e) {
            if (dragging()) {
              dragSession.touch(e);
              if (e.getActionMasked() != MotionEvent.ACTION_CANCEL) return true;
            }
            if (shield == this && panel != null && e.getActionMasked() == MotionEvent.ACTION_DOWN) {
              panel.getHitRect(panelBounds);
              if (!panelBounds.contains((int) e.getX(), (int) e.getY())) {
                // Home gestures can cancel the stream before an ordinary click reaches us.
                post(
                    () -> {
                      if (shield == this) collapse();
                    });
                return true;
              }
            }
            return super.dispatchTouchEvent(e);
          }

          @Override
          public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
              if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
                if (panel != null && (imeVisible || panel.query.hasFocus())) panel.dismissTyping();
                else collapse();
              }
              return true;
            }
            return super.dispatchKeyEvent(e);
          }
        };
    shield.setMotionEventSplittingEnabled(false);
    shield.setOnClickListener(v -> collapse());
    panel = new SearchPanel(ui.c, this, this::collapse);
    shield.addView(
        panel,
        new FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    preview = new StickerPreview(ui.c);
    shield.addView(preview);
    WindowManager.LayoutParams w =
        new WindowManager.LayoutParams(
            MATCH_PARENT, MATCH_PARENT, TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT);
    w.gravity = Gravity.TOP | Gravity.START;
    w.softInputMode = SOFT_INPUT_ADJUST_NOTHING | SOFT_INPUT_STATE_ALWAYS_HIDDEN;
    shield.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          if (v != shield) return insets;
          boolean wasVisible = imeVisible;
          int oldTop = topInset, oldBottom = bottomInset;
          if (Build.VERSION.SDK_INT >= 30) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
            topInset = bars.top;
            bottomInset = Math.max(ime, bars.bottom);
            imeVisible = insets.isVisible(WindowInsets.Type.ime());
          } else {
            topInset = insets.getSystemWindowInsetTop();
            bottomInset = insets.getSystemWindowInsetBottom();
            imeVisible = bottomInset > insets.getStableInsetBottom();
          }
          if (wasVisible && !imeVisible && panel != null && panel.query.hasFocus()) {
            panel.query.clearFocus();
            panel.requestFocus();
          }
          if (wasVisible != imeVisible || oldTop != topInset || oldBottom != bottomInset)
            v.requestLayout();
          return insets;
        });
    try {
      wm.addView(shield, w);
      bubble.setVisibility(View.GONE);
    } catch (RuntimeException e) {
      collapse();
      ui.toast(ui.c.getString(R.string.bubble_grant_again));
    }
  }

  private PictureDrag dragSession;

  private boolean dragging() {
    return dragSession != null && dragSession.active();
  }

  void showPreview(ImageView source, Sticker item) {
    if (preview == null || dragging() || source.getRootView() != shield) return;
    int[] origin = new int[2];
    shield.getLocationOnScreen(origin);
    int edge = ui.dp(9);
    Rect room =
        new Rect(
            edge,
            Math.max(0, topInset - origin[1]) + edge,
            shield.getWidth() - edge,
            Math.min(shield.getHeight(), size().y - bottomInset - origin[1]) - edge);
    preview.show(source, item, room);
  }

  void hidePreview() {
    if (preview != null) preview.hide();
  }

  void tap(ImageView source, Sticker s, float y) {
    if (shield == null
        || panel == null
        || !panel.isShown()
        || !source.isAttachedToWindow()
        || !source.hasWindowFocus()
        || !s.uri.toString().equals(source.getTag())) return;
    Rect visible = new Rect();
    shield.getWindowVisibleDisplayFrame(visible);
    int height = size().y;
    int[] origin = new int[2];
    shield.getLocationOnScreen(origin);
    int limit = origin[1] + shield.getHeight();
    if (!visible.isEmpty()) limit = Math.min(limit, visible.bottom);
    TapArea area = chatBounds(height, limit);
    if (!area.contains(y)) {
      getSystemService(InputMethodManager.class)
          .hideSoftInputFromWindow(shield.getWindowToken(), 0);
      panel.tapHint(ui.c.getString(R.string.keyboard_retry));
      return;
    }
    panel.tapHint(null);
    if (dragging()) return;
    dragSession =
        new PictureDrag(
            ui,
            shield,
            wm,
            () -> accepted(s),
            reason -> {
              if (shield != null && panel != null) {
                panel.dismissTyping();
                panel.tapHint(reason);
              }
            });
    dragSession.start(source, s);
  }

  // A successful system drop is the only feedback we have from the receiving app.
  private void accepted(Sticker sticker) {
    Pocket pocket = Pocket.get(this);
    pocket.writes.execute(
        () -> {
          try {
            pocket.catalog.recordUse(sticker);
          } catch (android.database.sqlite.SQLiteException ignored) {
            // A local statistics write must never trigger another send.
          }
        });
    collapse();
  }

  private void collapse() {
    if (dragSession != null) {
      dragSession.cancel();
      dragSession = null;
    }
    if (shield != null && shield.isAttachedToWindow()) {
      getSystemService(InputMethodManager.class)
          .hideSoftInputFromWindow(shield.getWindowToken(), 0);
      wm.removeViewImmediate(shield);
    }
    shield = null;
    panel = null;
    preview = null;
    if (bubble != null) bubble.setVisibility(View.VISIBLE);
  }

  @Override
  public void onConfigurationChanged(Configuration c) {
    super.onConfigurationChanged(c);
    refreshLanguage();
    collapse();
    trackingIcon = false;
    if (bubble != null && bubble.isAttachedToWindow()) {
      dockIcon(false);
    }
  }

  @Override
  public void onDestroy() {
    running = false;
    if (Build.VERSION.SDK_INT < 33)
      AppLanguage.legacyPrefs(this).unregisterOnSharedPreferenceChangeListener(languageChange);
    snap.cancel();
    if (foregroundReady) unregisterReceiver(dismissPicker);
    collapse();
    if (bubble != null && bubble.isAttachedToWindow()) wm.removeViewImmediate(bubble);
    stopForeground(STOP_FOREGROUND_REMOVE);
    Pocket.get(this).changed();
    super.onDestroy();
  }
}
