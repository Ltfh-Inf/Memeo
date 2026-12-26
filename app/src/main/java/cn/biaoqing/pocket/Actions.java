package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.*;
import android.content.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;

final class Actions {
  static LinearLayout preview(Ui ui, Sticker s, Runnable cancel, Runnable finish, boolean refused) {
    LinearLayout sheet = ui.box(true);
    sheet.setPadding(ui.dp(15), ui.dp(12), ui.dp(15), ui.dp(15));
    sheet.setBackground(ui.round(WHITE, 22));
    LinearLayout header = ui.box(false);
    TextView t = ui.text(s.tags, 15, INK, true);
    t.setMaxLines(2);
    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    ui.fill(header, t, WRAP_CONTENT);
    header.addView(ui.button("关闭", SOFT, INK, v -> cancel.run()));
    ui.block(sheet, header, ui.dp(48));
    ui.gap(sheet, 10);
    ImageView image = new ImageView(ui.c);
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    image.setContentDescription(s.tags);
    image.setBackground(ui.round(BG, 15));
    image.setClipToOutline(true);
    ui.weight(sheet, image);
    Pictures.show(image, null, s.uri, 850, true);
    image.addOnAttachStateChangeListener(
        new View.OnAttachStateChangeListener() {
          public void onViewAttachedToWindow(View v) {}

          public void onViewDetachedFromWindow(View v) {
            Pictures.stop(image);
          }
        });
    ui.gap(sheet, 9);
    if (refused) sheet.addView(ui.text("QQ 未接收这张图，可点「QQ」选联系人。", 13, INK, true));
    if (ui.c instanceof BubbleService) {
      BubbleService host = (BubbleService) ui.c;
      image.setOnLongClickListener(v -> host.drag(image, s));
      sheet.addView(ui.text("按住大图拖到聊天窗口试试，或在下方分享。", 13, MUTED, false));
    } else if (!refused) sheet.addView(ui.text("分享到 QQ 或微信后，需选择联系人。", 13, MUTED, false));
    ui.gap(sheet, 10);
    LinearLayout actions = ui.box(false);
    ui.fill(
        actions,
        ui.button(
            "复制",
            TINT,
            VIOLET,
            v -> {
              if (Delivery.copy(ui, s)) finish.run();
            }),
        ui.dp(45));
    ui.gap(actions, 6);
    ui.fill(
        actions,
        ui.button(
            "QQ",
            VIOLET,
            WHITE,
            v -> {
              if (Delivery.share(ui, s, Delivery.QQ)) finish.run();
            }),
        ui.dp(45));
    ui.gap(actions, 6);
    ui.fill(
        actions,
        ui.button(
            "微信",
            VIOLET,
            WHITE,
            v -> {
              if (Delivery.share(ui, s, Delivery.WECHAT)) finish.run();
            }),
        ui.dp(45));
    sheet.addView(actions);
    if (ui.c instanceof BubbleService && StickerKeyboard.active() == null) {
      android.view.inputmethod.InputMethodManager ime =
          ui.c.getSystemService(android.view.inputmethod.InputMethodManager.class);
      boolean enabled =
          ime.getEnabledInputMethodList().stream()
              .anyMatch(i -> i.getPackageName().equals(ui.c.getPackageName()));
      if (enabled) {
        ui.gap(sheet, 7);
        ui.block(
            sheet,
            ui.button(
                "用图片键盘插入当前对话",
                INK,
                WHITE,
                v -> {
                  Pocket.get(ui.c).offerToKeyboard(s);
                  finish.run();
                  Pocket.get(ui.c).main.postDelayed(ime::showInputMethodPicker, 220);
                }),
            ui.dp(43));
      }
    }
    return sheet;
  }

  static void open(Activity a, Sticker s) {
    Ui ui = new Ui(a);
    Dialog d = new Dialog(a);
    d.requestWindowFeature(Window.FEATURE_NO_TITLE);
    d.setContentView(preview(ui, s, d::dismiss, d::dismiss, false));
    d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
    d.show();
    d.getWindow()
        .setLayout(
            Math.min(ui.dp(420), a.getResources().getDisplayMetrics().widthPixels - ui.dp(24)),
            Math.min(ui.dp(462), a.getResources().getDisplayMetrics().heightPixels - ui.dp(75)));
  }
}
