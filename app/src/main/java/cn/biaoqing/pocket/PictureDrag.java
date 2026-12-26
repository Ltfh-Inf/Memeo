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
  private final Runnable accepted;
  private final WindowManager.LayoutParams prior = new WindowManager.LayoutParams();
  private final Runnable timeout = () -> end(false);
  private boolean dragging;
  private final Object token = new Object();

  PictureDrag(Ui ui, FrameLayout window, WindowManager wm, Runnable accepted) {
    this.window = window;
    this.wm = wm;
    this.accepted = accepted;
    this.ui = ui;
  }

  void start(ImageView image, Sticker item) {
    if (dragging
        || image.getDrawable() == null
        || !image.isAttachedToWindow()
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
      if (image.startDragAndDrop(Delivery.clip(item), shadow, token, GRANTS)) {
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
    ui.toast("无法启动拖放，可点 QQ 选择联系人");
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
    window.postDelayed(timeout, 20000L);
  }

  private void end(boolean result) {
    if (!dragging) return;
    cancel();
    if (!window.isAttachedToWindow()) return;
    if (result) accepted.run();
    else {
      wm.updateViewLayout(window, prior);
      ui.toast("没有接收到图片的窗口，可点 QQ 选择联系人");
    }
  }

  void cancel() {
    dragging = false;
    window.removeCallbacks(timeout);
    window.setOnDragListener(null);
  }
}
