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
  private static final long DRAG_TIMEOUT_MS = 4200L;
  private static final long CANCEL_HOVER_TIMEOUT_MS = 30000L;

  static ClipData clipFor(android.content.Context context, Sticker item) {
    // Use the original MediaStore URI for every format. Do not query the album mid-gesture.
    String label = context.getString(R.string.meme_label);
    if ("image/gif".equals(item.mime)) {
      String name = item.displayName;
      label =
          name != null && name.toLowerCase(java.util.Locale.ROOT).endsWith(".gif")
              ? name
              : label + ".gif";
    }
    return new ClipData(label, new String[] {item.mime}, new ClipData.Item(item.uri));
  }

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
  private final Feedback restored;
  private final WindowManager.LayoutParams prior = new WindowManager.LayoutParams();

  private final Object token = new Object();
  private final Start platform;
  private Phase phase = Phase.NEW;
  private CancelBar cancelBar;
  private boolean droppedHere, ended;
  private ImageView source;
  private Sticker item;
  private boolean hidden;
  private ViewTreeObserver observer;
  private final Runnable timeout = () -> finish(false, R.string.drag_unknown);
  private final Runnable frameFallback = this::launch;
  private final ViewTreeObserver.OnPreDrawListener beforeDraw =
      () -> {
        launch();
        return true;
      };

  PictureDrag(Ui ui, FrameLayout window, WindowManager wm, Runnable accepted, Feedback restored) {
    this(ui, window, wm, accepted, restored, window::startDragAndDrop);
  }

  PictureDrag(
      Ui ui,
      FrameLayout window,
      WindowManager wm,
      Runnable accepted,
      Feedback restored,
      Start platform) {
    this.window = window;

    this.wm = wm;
    this.accepted = accepted;
    this.restored = restored;
    this.platform = platform;
    this.ui = ui;
  }

  boolean active() {
    return phase != Phase.NEW && phase != Phase.FINISHED;
  }

  void start(ImageView image, Sticker sticker) {
    if (phase != Phase.NEW || !window.isAttachedToWindow()) return;
    // Keep the picker's fixed size and hidden keyboard policy when restoring focus.
    prior.copyFrom((WindowManager.LayoutParams) window.getLayoutParams());
    source = image;
    item = sticker;
    phase = Phase.PREPARING;
    // Allow a layout pass to publish the non-touchable window before transferring this
    // same pointer. No event is created. Early release, rotation, or a second finger cancels.
    try {
      // The source becomes non-touchable. Give the bottom strip its own window before
      // starting the global drag so it can participate alongside the chat window.
      CancelBar bar = new CancelBar(ui.c);
      bar.setOnDragListener(this::onBarDrag);
      wm.addView(bar, bar.params());
      cancelBar = bar;
      observer = window.getViewTreeObserver();
      observer.addOnPreDrawListener(beforeDraw);
      hideSource();
      if (phase == Phase.PREPARING) {
        // Transparent windows don't draw on every OEM. Bound the wait to two 60 Hz frames.
        window.postDelayed(frameFallback, 34);
        window.invalidate();
      }
    } catch (RuntimeException e) {
      finish(false, R.string.drag_not_ready);
    }
  }

  void touch(MotionEvent event) {
    if (phase != Phase.PREPARING) return;
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_MOVE:
        // Do not wait for a distance threshold or a long press.
        if (event.getPointerCount() == 1) launch();
        else finish(false, R.string.drag_multitouch);
        break;
      case MotionEvent.ACTION_UP:
        finish(false, R.string.drag_early);
        break;
      case MotionEvent.ACTION_DOWN:
      case MotionEvent.ACTION_CANCEL:
      case MotionEvent.ACTION_POINTER_DOWN:
      case MotionEvent.ACTION_POINTER_UP:
        finish(false, R.string.drag_interrupted);
        break;
    }
  }

  private void removePreparation() {
    window.removeCallbacks(frameFallback);
    if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(beforeDraw);
    observer = null;
  }

  private boolean onBarDrag(View view, DragEvent event) {
    if (view != cancelBar || (phase != Phase.STARTING && phase != Phase.DRAGGING)) return false;
    // The second window does not share the source ViewRoot's local-state token.
    switch (event.getAction()) {
      case DragEvent.ACTION_DRAG_STARTED:
        return event.getClipDescription() != null
            && event.getClipDescription().hasMimeType(item.mime);
      case DragEvent.ACTION_DRAG_ENTERED:
      case DragEvent.ACTION_DRAG_LOCATION:
        if (!cancelBar.hovering()) {
          window.removeCallbacks(timeout);
          window.postDelayed(timeout, CANCEL_HOVER_TIMEOUT_MS);
        }
        cancelBar.hover(true);
        return true;
      case DragEvent.ACTION_DRAG_EXITED:
        cancelBar.hover(false);
        window.removeCallbacks(timeout);
        window.postDelayed(timeout, DRAG_TIMEOUT_MS);
        return true;
      case DragEvent.ACTION_DROP:
        ClipData data = event.getClipData();
        if (data == null
            || data.getItemCount() != 1
            || !item.uri.equals(data.getItemAt(0).getUri())) return false;
        // Consume the drop without reading or forwarding the URI. Returning true also
        // reports success to the source, so mark cancellation before the end event.
        droppedHere = true;
        window.removeCallbacks(timeout);
        window.post(() -> finish(false, 0));
        return true;
      case DragEvent.ACTION_DRAG_ENDED:
        return true;
      default:
        return false;
    }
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
        || !source.isAttachedToWindow()
        || !source.isShown()
        || !item.uri.toString().equals(source.getTag())) {
      finish(false, R.string.drag_changed);
      return;
    }
    phase = Phase.STARTING;
    window.setOnDragListener(
        (v, event) -> {
          if (event.getLocalState() != token) return false;
          if (event.getAction() == DragEvent.ACTION_DRAG_STARTED) return true;
          if (event.getAction() == DragEvent.ACTION_DRAG_ENDED) {
            ended = true;
            window.removeCallbacks(timeout);
            boolean result = event.getResult();
            window.post(() -> finish(result, R.string.drag_unaccepted));
            return true;
          }
          return false;
        });
    int side = ui.dp(58);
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
      ClipData content = clipFor(ui.c, item);
      if (platform.launch(content, shadow, token, GRANTS)) {
        if (phase != Phase.STARTING) return;
        phase = Phase.DRAGGING;
        window.postDelayed(timeout, DRAG_TIMEOUT_MS);
        return;
      }
    } catch (RuntimeException e) {
      if (phase == Phase.DRAGGING) {
        finish(false, R.string.drag_unknown);
        return;
      }
    }
    finish(false, R.string.drag_error);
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

  private void finish(boolean success, int message) {
    if (!active()) return;
    cancel();
    if (!window.isAttachedToWindow()) return;
    if (success && !droppedHere) accepted.run();
    else {
      if (hidden) {
        try {
          wm.updateViewLayout(window, prior);
        } catch (RuntimeException removed) {
          return;
        }
      }
      if (droppedHere) {
        restored.show(null);
        ui.toast(ui.c.getString(R.string.send_cancelled));
      } else restored.show(message == 0 ? null : ui.c.getString(message));
    }
  }

  void cancel() {
    boolean abort = phase == Phase.DRAGGING && !ended && !droppedHere;
    phase = Phase.FINISHED;
    removePreparation();
    window.removeCallbacks(timeout);
    window.setOnDragListener(null);
    if (abort && window.isAttachedToWindow()) {
      try {
        window.cancelDragAndDrop();
      } catch (RuntimeException alreadyEnded) {
        // The platform can have already released the drag token.
      }
    }
    if (cancelBar != null) {
      cancelBar.setOnDragListener(null);
      try {
        wm.removeViewImmediate(cancelBar);
      } catch (IllegalArgumentException alreadyRemoved) {
        // The window manager may have detached it on display removal.
      }
      cancelBar = null;
    }
    source = null;
    item = null;
  }
}
