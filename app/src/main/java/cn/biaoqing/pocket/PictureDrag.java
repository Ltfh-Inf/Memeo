package cn.biaoqing.pocket;

import android.content.ClipData;
import android.graphics.Canvas;
import android.graphics.Point;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** A single drag initiated by the user's active pointer. All callbacks run on the UI thread. */
final class PictureDrag {
  static final int GRANTS = View.DRAG_FLAG_GLOBAL | View.DRAG_FLAG_GLOBAL_URI_READ;

  private enum Phase {
    NEW,
    PREPARING,
    STARTING,
    DRAGGING,
    FINISHED
  }

  interface Feedback {
    void show(String message);
  }

  interface Start {
    boolean launch(ClipData clip, View.DragShadowBuilder shadow, Object state, int flags);
  }

  private final Ui ui;
  private final FrameLayout window;
  private final WindowManager wm;
  private final Runnable accepted;
  private final Feedback rejected;
  private final WindowManager.LayoutParams prior = new WindowManager.LayoutParams();
  private final boolean quick;
  private final Object token = new Object();
  private final Start platform;
  private Phase phase = Phase.NEW;
  private ImageView source;
  private Sticker item;
  private boolean hidden;
  private ViewTreeObserver observer;
  private final Runnable timeout = () -> finish(false, "结果未知，先看聊天记录");
  private final Runnable frameFallback = this::launch;
  private final ViewTreeObserver.OnPreDrawListener beforeDraw =
      () -> {
        launch();
        return true;
      };

  PictureDrag(
      Ui ui,
      FrameLayout window,
      WindowManager wm,
      boolean quick,
      Runnable accepted,
      Feedback rejected) {
    this(ui, window, wm, quick, accepted, rejected, window::startDragAndDrop);
  }

  PictureDrag(
      Ui ui,
      FrameLayout window,
      WindowManager wm,
      boolean quick,
      Runnable accepted,
      Feedback rejected,
      Start platform) {
    this.window = window;
    this.quick = quick;
    this.wm = wm;
    this.accepted = accepted;
    this.rejected = rejected;
    this.platform = platform;
    this.ui = ui;
  }

  boolean active() {
    return phase != Phase.NEW && phase != Phase.FINISHED;
  }

  void start(ImageView image, Sticker sticker, boolean yieldFirst) {
    if (phase != Phase.NEW || !window.isAttachedToWindow()) return;
    prior.copyFrom((WindowManager.LayoutParams) window.getLayoutParams());
    if (quick) {
      // Restoring focus after a rejected drop must not reopen the IME over QQ.
      prior.softInputMode =
          WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
              | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN;
    }
    source = image;
    item = sticker;
    phase = Phase.PREPARING;
    if (!quick || !yieldFirst) {
      launch();
      return;
    }
    // Allow a layout pass to publish the non-touchable window before transferring this
    // same pointer. No event is created. Early release, rotation, or a second finger cancels.
    try {
      observer = window.getViewTreeObserver();
      observer.addOnPreDrawListener(beforeDraw);
      hideSource();
      if (phase == Phase.PREPARING) {
        // Transparent windows don't draw on every OEM. Bound the wait to two 60 Hz frames.
        window.postDelayed(frameFallback, 34);
        window.invalidate();
      }
    } catch (RuntimeException e) {
      finish(false, "窗口未就绪，试试立即启动");
    }
  }

  void touch(MotionEvent event) {
    if (phase != Phase.PREPARING) return;
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_MOVE:
        // Do not wait for a distance threshold or a long press.
        if (event.getPointerCount() == 1) launch();
        else finish(false, "多指操作已取消");
        break;
      case MotionEvent.ACTION_UP:
        finish(false, "松手过早，试试立即启动");
        break;
      case MotionEvent.ACTION_DOWN:
      case MotionEvent.ACTION_CANCEL:
      case MotionEvent.ACTION_POINTER_DOWN:
      case MotionEvent.ACTION_POINTER_UP:
        finish(false, "手势中断，试试立即启动");
        break;
    }
  }

  private void removePreparation() {
    window.removeCallbacks(frameFallback);
    if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(beforeDraw);
    observer = null;
  }

  private void launch() {
    if (phase != Phase.PREPARING) return;
    removePreparation();
    if (!window.isAttachedToWindow()) {
      cancel();
      return;
    }
    if (source.getDrawable() == null
        || source.getWidth() == 0
        || source.getHeight() == 0
        || (quick
            && (!source.isAttachedToWindow()
                || !source.isShown()
                || !item.uri.toString().equals(source.getTag())))) {
      finish(false, "图片已变化，请重新选择");
      return;
    }
    phase = Phase.STARTING;
    window.setOnDragListener(
        (v, event) -> {
          if (event.getLocalState() != token) return false;
          if (event.getAction() == DragEvent.ACTION_DRAG_STARTED) return true;
          if (event.getAction() == DragEvent.ACTION_DRAG_ENDED) {
            boolean result = event.getResult();
            window.post(() -> finish(result, quick ? "未接收，试着轻滑一点" : "目标未接收图片"));
            return true;
          }
          return false;
        });
    int side = ui.dp(quick ? 58 : 92);
    ImageView image = source;
    View.DragShadowBuilder shadow =
        new View.DragShadowBuilder(image) {
          @Override
          public void onProvideShadowMetrics(Point size, Point touch) {
            size.set(side, side);
            touch.set(side / 2, side);
          }

          @Override
          public void onDrawShadow(Canvas canvas) {
            float scale = (float) side / Math.max(image.getWidth(), image.getHeight());
            canvas.save();
            canvas.translate(
                (side - image.getWidth() * scale) / 2f, (side - image.getHeight() * scale) / 2f);
            canvas.scale(scale, scale);
            image.draw(canvas);
            canvas.restore();
          }
        };
    try {
      // Android may cancel the source's touch stream while transferring it. From this
      // point only the drag result can complete this attempt, never a second launch.
      if (platform.launch(Delivery.clip(item), shadow, token, GRANTS)) {
        if (phase != Phase.STARTING) return;
        phase = Phase.DRAGGING;
        if (!hidden) hideSource();
        window.postDelayed(timeout, quick ? 4200L : 20000L);
        return;
      }
    } catch (RuntimeException e) {
      if (phase == Phase.DRAGGING) {
        finish(false, "结果未知，先看聊天记录");
        return;
      }
    }
    finish(false, quick && hidden ? "未能启动，试试立即启动" : "未能启动拖放");
  }

  private void hideSource() {
    WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
    lp.copyFrom(prior);
    lp.alpha = 0f;
    lp.flags |=
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    hidden = true;
    wm.updateViewLayout(window, lp);
  }

  private void finish(boolean success, String message) {
    if (!active()) return;
    cancel();
    if (!window.isAttachedToWindow()) return;
    if (success) accepted.run();
    else {
      if (hidden) {
        try {
          wm.updateViewLayout(window, prior);
        } catch (RuntimeException removed) {
          return;
        }
      }
      rejected.show(message);
    }
  }

  void cancel() {
    phase = Phase.FINISHED;
    removePreparation();
    window.removeCallbacks(timeout);
    window.setOnDragListener(null);
    source = null;
    item = null;
  }
}
