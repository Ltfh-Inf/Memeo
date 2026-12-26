package cn.biaoqing.pocket;

import static android.view.WindowManager.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

public final class BubbleService extends Service {
  static final String STOP = "cn.biaoqing.pocket.STOP";
  static boolean running;
  private WindowManager wm;
  private Ui ui;
  private ImageView bubble;
  private WindowManager.LayoutParams icon;
  private FrameLayout shield;
  private SearchPanel panel;
  // Scoped to this floating-ball session. Do not make quick delivery an installation default.
  boolean quickMode;
  static final String YIELD_FIRST = "yield_first";

  static boolean yieldFirst(Context c) {
    return c.getSharedPreferences("bubble", 0).getBoolean(YIELD_FIRST, true);
  }

  private boolean yieldFirst;
  private int topInset, bottomInset;

  private TapArea chatBounds(int screenHeight, int visibleBottom) {
    return new TapArea(
        screenHeight,
        topInset,
        bottomInset,
        visibleBottom,
        getResources().getDisplayMetrics().density);
  }

  private static final String CHANNEL = "bubble";
  private final BroadcastReceiver screenOff =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
          quickMode = false;
          collapse();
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
    ui = new Ui(this);
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel(CHANNEL, "悬浮搜索", NotificationManager.IMPORTANCE_LOW));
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
        new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.search)
            .setContentTitle("表情口袋 · 悬浮球已开启")
            .setContentText("轻触悬浮球搜标签，拖动可调整位置")
            .setContentIntent(home)
            .setOngoing(true)
            .addAction(
                new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, R.drawable.search),
                        "关闭悬浮球",
                        stop)
                    .build())
            .build();
    if (Build.VERSION.SDK_INT >= 34)
      startForeground(9, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    else startForeground(9, notification);
    registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int id) {
    if ((intent != null && STOP.equals(intent.getAction())) || !Settings.canDrawOverlays(this)) {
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

  private void clamp() {
    Point p = size();
    icon.x = Math.max(0, Math.min(icon.x, p.x - icon.width));
    icon.y = Math.max(0, Math.min(icon.y, p.y - icon.height - ui.dp(45)));
  }

  private void addIcon() {
    bubble = ui.logo(R.drawable.logo);
    bubble.setContentDescription("搜索表情");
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
    icon.x = prefs.getInt("x", size().x - ui.dp(59));
    icon.y = prefs.getInt("y", size().y / 3);
    clamp();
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
                left = icon.x;
                top = icon.y;
                x = e.getRawX();
                y = e.getRawY();
                moved = false;
                return true;
              case MotionEvent.ACTION_MOVE:
                int dx = Math.round(e.getRawX() - x), dy = Math.round(e.getRawY() - y);
                if (Math.abs(dx) + Math.abs(dy) > slop) moved = true;
                if (moved) {
                  icon.x = left + dx;
                  icon.y = top + dy;
                  clamp();
                  if (bubble.isAttachedToWindow()) wm.updateViewLayout(bubble, icon);
                }
                return true;
              case MotionEvent.ACTION_UP:
                if (moved) prefs.edit().putInt("x", icon.x).putInt("y", icon.y).apply();
                else v.performClick();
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
      ui.toast("悬浮球无法显示，请检查悬浮窗权限");
      stopSelf();
    }
    Pocket.get(this).changed();
  }

  void expand() {
    if (shield != null || getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
    yieldFirst = yieldFirst(this);
    topInset = 0;
    bottomInset = 0;
    StickerKeyboard keyboard = StickerKeyboard.active();
    int session = keyboard == null ? -1 : keyboard.session();
    boolean direct = keyboard != null;
    shield =
        new FrameLayout(this) {
          private final int[] origin = new int[2];

          @Override
          public boolean dispatchTouchEvent(MotionEvent e) {
            if (dragSession != null && dragSession.active()) {
              dragSession.touch(e);
              if (e.getActionMasked() != MotionEvent.ACTION_CANCEL) return true;
            }
            return super.dispatchTouchEvent(e);
          }

          @Override
          protected void onMeasure(int w, int h) {
            if (getChildCount() > 0) {
              int bottom = getPaddingBottom();
              int max = MeasureSpec.getSize(h) - bottom - ui.dp(12);
              for (int i = 0; i < getChildCount(); i++) {
                FrameLayout.LayoutParams layout =
                    (FrameLayout.LayoutParams) getChildAt(i).getLayoutParams();
                FrameLayout.LayoutParams usual = panelBounds(direct);
                layout.topMargin = usual.topMargin;
                int limit = max;
                if (getChildAt(i) == panel && panel.isQuick()) {
                  getLocationOnScreen(origin);
                  int screenHeight = size().y;
                  TapArea area =
                      chatBounds(screenHeight, MeasureSpec.getSize(h) - bottom + origin[1]);
                  // Header and mode switch are above the thumbnails. Pager is below them.
                  layout.topMargin = Math.max(ui.dp(10), area.top - origin[1] - ui.dp(104));
                  limit = Math.min(limit, area.bottom - origin[1] + ui.dp(54));
                }
                layout.height =
                    Math.min(usual.height, Math.max(ui.dp(170), limit - layout.topMargin));
              }
            }
            super.onMeasure(w, h);
          }

          @Override
          public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
              if (e.getAction() == KeyEvent.ACTION_UP) collapse();
              return true;
            }
            return super.dispatchKeyEvent(e);
          }
        };
    shield.setMotionEventSplittingEnabled(false);
    shield.setBackgroundColor(0x360d0a19);
    shield.setOnClickListener(v -> collapse());
    panel =
        new SearchPanel(
            this,
            true,
            direct,
            s -> {
              if (direct) {
                switch (keyboard.insert(s, session)) {
                  case INSERTED:
                    collapse();
                    return;
                  case STALE:
                    ui.toast("输入框已切换，请重新选图");
                    collapse();
                    return;
                  case SHOW_OPTIONS:
                    preview(s, true);
                    return;
                  case COPY:
                    break;
                }
              }
              if (Delivery.copy(ui, s)) collapse();
            },
            this::preview,
            this::collapse);
    panel.setClickable(true);
    shield.addView(panel, panelBounds(direct));
    int flags = direct ? FLAG_NOT_FOCUSABLE : 0;
    WindowManager.LayoutParams w =
        new WindowManager.LayoutParams(
            MATCH_PARENT, MATCH_PARENT, TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT);
    w.gravity = Gravity.TOP | Gravity.START;
    w.softInputMode =
        SOFT_INPUT_ADJUST_RESIZE
            | (panel.isQuick() ? SOFT_INPUT_STATE_ALWAYS_HIDDEN : SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    shield.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          int oldTop = topInset, oldBottom = bottomInset;
          int bottom = insets.getSystemWindowInsetBottom();
          topInset = insets.getSystemWindowInsetTop();
          bottomInset = bottom;
          if (Build.VERSION.SDK_INT >= 30) {
            int inset = insets.getInsets(WindowInsets.Type.ime()).bottom;
            bottomInset = Math.max(inset, insets.getInsets(WindowInsets.Type.systemBars()).bottom);
            int already = Math.max(0, size().y - v.getHeight() - insets.getSystemWindowInsetTop());
            bottom = Math.max(0, Math.max(inset, bottom) - already);
          }
          v.setPadding(0, 0, 0, bottom);
          if (panel != null && panel.isQuick() && (oldTop != topInset || oldBottom != bottomInset))
            v.requestLayout();
          return insets;
        });
    try {
      wm.addView(shield, w);
      bubble.setVisibility(View.GONE);
      if (!direct && !panel.isQuick()) panel.type();
    } catch (RuntimeException e) {
      collapse();
      ui.toast("请重新开启悬浮窗权限");
    }
  }

  private FrameLayout.LayoutParams panelBounds(boolean direct) {
    Point p = size();
    int height = Math.min(ui.dp(410), direct ? p.y * 46 / 100 : p.y * 57 / 100);
    FrameLayout.LayoutParams lp =
        new FrameLayout.LayoutParams(
            Math.min(p.x - ui.dp(24), ui.dp(440)), height, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    lp.topMargin = Math.max(ui.dp(12), p.y / 16);
    return lp;
  }

  private void preview(Sticker s) {
    preview(s, false);
  }

  private void preview(Sticker s, boolean refused) {
    if (shield == null || shield.getChildCount() != 1) return;
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(shield.getWindowToken(), 0);
    panel.setVisibility(View.GONE);
    LinearLayout details =
        Actions.preview(
            ui,
            s,
            () -> {
              if (shield != null) {
                shield.removeViewAt(1);
                panel.setVisibility(View.VISIBLE);
              }
            },
            this::collapse,
            refused);
    details.setClickable(true);
    shield.addView(details, panelBounds(false));
  }

  private PictureDrag dragSession;

  void tap(ImageView source, Sticker s, float y) {
    if (shield == null
        || panel == null
        || !panel.isQuick()
        || !panel.isShown()
        || !source.isAttachedToWindow()
        || !source.hasWindowFocus()
        || !s.uri.toString().equals(source.getTag())) return;
    Rect visible = new Rect();
    shield.getWindowVisibleDisplayFrame(visible);
    int height = size().y;
    int[] origin = new int[2];
    shield.getLocationOnScreen(origin);
    int limit = origin[1] + shield.getHeight() - shield.getPaddingBottom();
    if (!visible.isEmpty()) limit = Math.min(limit, visible.bottom);
    TapArea area = chatBounds(height, limit);
    if (!area.contains(y)) {
      getSystemService(InputMethodManager.class)
          .hideSoftInputFromWindow(shield.getWindowToken(), 0);
      panel.tapHint("收起键盘后再试");
      return;
    }
    panel.tapHint(null);
    beginDrag(source, s, true);
  }

  boolean drag(ImageView image, Sticker item) {
    return beginDrag(image, item, false);
  }

  private boolean beginDrag(ImageView image, Sticker item, boolean quick) {
    if (shield != null) {
      if (dragSession != null && dragSession.active()) return true;
      // In quick mode avoid a binder round trip before transferring the live pointer.
      if (!quick)
        getSystemService(InputMethodManager.class)
            .hideSoftInputFromWindow(shield.getWindowToken(), 0);
      dragSession =
          new PictureDrag(
              ui,
              shield,
              wm,
              quick,
              this::collapse,
              reason -> {
                if (shield == null) return;
                if (quick) {
                  // Keep this attempt's status inside the panel. Never queue toasts over QQ.
                  if (panel != null) {
                    panel.dismissTyping();
                    panel.tapHint(reason);
                  }
                } else {
                  ui.toast(reason);
                  if (shield.getChildCount() == 1) preview(item);
                }
              });
      dragSession.start(image, item, quick && yieldFirst);
    }
    return true;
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
    if (bubble != null) bubble.setVisibility(View.VISIBLE);
  }

  @Override
  public void onConfigurationChanged(Configuration c) {
    super.onConfigurationChanged(c);
    collapse();
    if (bubble != null && bubble.isAttachedToWindow()) {
      clamp();
      wm.updateViewLayout(bubble, icon);
    }
  }

  @Override
  public void onDestroy() {
    running = false;
    unregisterReceiver(screenOff);
    collapse();
    if (bubble != null && bubble.isAttachedToWindow()) wm.removeViewImmediate(bubble);
    stopForeground(STOP_FOREGROUND_REMOVE);
    Pocket.get(this).changed();
    super.onDestroy();
  }
}
