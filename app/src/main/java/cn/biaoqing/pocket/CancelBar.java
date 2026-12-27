package cn.biaoqing.pocket;

import static android.view.WindowManager.LayoutParams.*;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;

/** A touchable drop target limited to the input row. The rest of the chat stays exposed. */
final class CancelBar extends FrameLayout {
  private static final int RED = 0xffcf3249;
  private final Ui ui;
  private final LinearLayout strip;
  private final ImageView icon;
  private final TextView label;
  private boolean hovering;

  CancelBar(Context context) {
    super(context);
    ui = new Ui(context);
    setBackgroundColor(0xfffafafb);
    setPadding(ui.dp(10), ui.dp(7), ui.dp(10), ui.dp(7));
    strip = ui.box(false);
    strip.setGravity(Gravity.CENTER);
    icon = ui.logo(R.drawable.cancel_drop);
    strip.addView(icon, ui.dp(22), ui.dp(22));
    ui.gap(strip, 8);
    label = ui.text("", 16, RED, true);
    strip.addView(label);
    addView(strip, MATCH_PARENT, MATCH_PARENT);
    paint(false);
  }

  WindowManager.LayoutParams params() {
    WindowManager.LayoutParams p =
        new WindowManager.LayoutParams(
            MATCH_PARENT,
            ui.dp(66),
            TYPE_APPLICATION_OVERLAY,
            FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    p.softInputMode = SOFT_INPUT_ADJUST_RESIZE;
    if (Build.VERSION.SDK_INT >= 30) {
      p.setFitInsetsTypes(
          WindowInsets.Type.systemBars()
              | WindowInsets.Type.ime()
              | WindowInsets.Type.displayCutout());
    }
    p.setTitle(ui.c.getString(R.string.cancel_area, ui.c.getString(R.string.app_name)));
    return p;
  }

  boolean hovering() {
    return hovering;
  }

  void hover(boolean inside) {
    if (hovering == inside) return;
    hovering = inside;
    paint(inside);
    if (inside) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
  }

  private void paint(boolean inside) {
    GradientDrawable bg = ui.round(inside ? RED : 0xffffe8ed, 17);
    if (!inside) bg.setStroke(ui.dp(1), 0xffffc8d2);
    strip.setBackground(bg);
    icon.setColorFilter(inside ? Ui.WHITE : RED);
    label.setTextColor(inside ? Ui.WHITE : RED);
    label.setText(
        inside ? ui.c.getString(R.string.drop_cancel) : ui.c.getString(R.string.drag_cancel));
  }
}
