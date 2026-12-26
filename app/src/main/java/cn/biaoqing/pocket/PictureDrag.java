package cn.biaoqing.pocket;

import android.graphics.Canvas;
import android.graphics.Point;
import android.view.DragEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** One user-initiated cross-window drag. No writing to the clipboard or replay on rejection. */
final class PictureDrag {
  static final int GRANTS = View.DRAG_FLAG_GLOBAL | View.DRAG_FLAG_GLOBAL_URI_READ;
  private final Ui ui;
  private final FrameLayout window;
  private final WindowManager wm;
  private final Runnable accepted, rejected;
  private final WindowManager.LayoutParams prior = new WindowManager.LayoutParams();
  private final boolean quick;
  private final Runnable timeout = () -> end(false, true);
  private boolean dragging;
  private final Object token = new Object();

  PictureDrag(
      Ui ui,
      FrameLayout window,
      WindowManager wm,
      boolean quick,
      Runnable accepted,
      Runnable rejected) {
    this.quick = quick;
    this.window = window;
    this.wm = wm;
    this.accepted = accepted;
    this.rejected = rejected;
    this.ui = ui;
  }

  boolean active() {
    return dragging;
  }

  void start(ImageView image, Sticker item) {
    if (dragging
        || image.getDrawable() == null
        || !window.isAttachedToWindow()
        || image.getWidth() == 0
        || image.getHeight() == 0) return;
    prior.copyFrom((WindowManager.LayoutParams) window.getLayoutParams());
    window.setOnDragListener(
        (v, event) -> {
          if (event.getLocalState() != token) return false;
          if (event.getAction() == DragEvent.ACTION_DRAG_STARTED) return true;
          if (event.getAction() == DragEvent.ACTION_DRAG_ENDED) {
            boolean result = event.getResult();
            window.post(() -> end(result));
            return true;
          }
          return false;
        });
    int side = ui.dp(92);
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
      // Anchor to the overlay's stable view root. A scrolling grid recycles its ImageViews.
      if (window.startDragAndDrop(Delivery.clip(item), shadow, token, GRANTS)) {
        suspend();
        return;
      }
    } catch (RuntimeException unavailable) {
      if (dragging) {
        end(false);
        return;
      }
    }
    cancel();
    ui.toast("未能启动拖放");
    rejected.run();
  }

  private void suspend() {
    dragging = true;
    // Keep the source attached for ACTION_DRAG_ENDED, without covering the target chat.
    WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
    lp.copyFrom(prior);
    lp.alpha = 0f;
    lp.flags |=
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    wm.updateViewLayout(window, lp);
    window.postDelayed(timeout, quick ? 4200L : 20000L);
  }

  private void end(boolean result) {
    end(result, false);
  }

  private void end(boolean result, boolean timedOut) {
    if (!dragging) return;
    cancel();
    if (!window.isAttachedToWindow()) return;
    if (result) accepted.run();
    else {
      wm.updateViewLayout(window, prior);
      ui.toast(timedOut ? "未收到拖放结果，请先检查聊天记录" : quick ? "未接收，请按到面板消失再松手" : "目标未接收图片");
      rejected.run();
    }
  }

  void cancel() {
    dragging = false;
    window.removeCallbacks(timeout);
    window.setOnDragListener(null);
  }
}
