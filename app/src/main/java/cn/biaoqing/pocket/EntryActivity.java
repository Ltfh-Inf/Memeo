package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

/** Both public entry points must wait before loading the library or the shared URI. */
abstract class EntryActivity extends Screen {
  private Dialog notice;

  static boolean accepted(Context context) {
    return context.getSharedPreferences("disclaimer", MODE_PRIVATE).getBoolean("accepted", false);
  }

  static void accept(Context context) {
    context
        .getSharedPreferences("disclaimer", MODE_PRIVATE)
        .edit()
        .putBoolean("accepted", true)
        .apply();
  }

  @Override
  protected final void onCreate(Bundle state) {
    super.onCreate(state);
    if (accepted(this)) {
      createContent(state);
      return;
    }
    notice = new Dialog(this);
    notice.requestWindowFeature(Window.FEATURE_NO_TITLE);
    notice.setTitle(R.string.disclaimer);
    notice.setCanceledOnTouchOutside(false);
    notice.setOnCancelListener(d -> finish());
    LinearLayout body = ui.box(true);
    int width = getResources().getConfiguration().screenWidthDp;
    int pad = ui.dp(width < 360 ? 18 : 22);
    body.setPadding(pad, ui.dp(22), pad, ui.dp(20));
    LinearLayout heading = ui.box(false);
    heading.addView(ui.logo(R.drawable.ic_meme_cat), ui.dp(36), ui.dp(36));
    ui.gap(heading, 10);
    ui.fill(heading, ui.text(getString(R.string.disclaimer), 20, INK, true), WRAP_CONTENT);
    body.addView(heading);
    ui.gap(body, 14);
    TextView summary = ui.text(getString(R.string.notice_summary), 16, INK, false);
    summary.setLineSpacing(ui.dp(5), 1);
    ui.block(body, summary, WRAP_CONTENT);
    TextView details =
        ui.button(
            getString(R.string.notice_details),
            0,
            VIOLET,
            v -> InfoActivity.open(this, InfoActivity.Page.DISCLAIMER));
    details.setId(R.id.notice_details);
    details.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    details.setPadding(0, 0, 0, 0);
    details.setMinHeight(ui.dp(48));
    body.addView(details);
    ui.gap(body, 10);
    LinearLayout actions = ui.box(false);
    TextView exit = ui.button(getString(R.string.notice_exit), SOFT, INK, v -> finish());
    exit.setId(R.id.notice_exit);
    exit.setMinHeight(ui.dp(48));
    ui.fill(actions, exit, WRAP_CONTENT);
    ui.gap(actions, 12);
    TextView agree =
        ui.button(
            getString(R.string.notice_agree),
            VIOLET,
            WHITE,
            v -> {
              if (isFinishing() || isDestroyed() || notice == null || !notice.isShowing()) return;
              accept(this);
              continueInPlace();
            });
    agree.setId(R.id.notice_agree);
    agree.setMinHeight(ui.dp(48));
    ui.fill(actions, agree, WRAP_CONTENT);
    body.addView(actions);

    ScrollView content = new ScrollView(this);
    content.setBackground(ui.round(WHITE, 26));
    content.setClipToOutline(true);
    content.addView(body, MATCH_PARENT, WRAP_CONTENT);
    notice.setContentView(content);
    Window window = notice.getWindow();
    window.setBackgroundDrawableResource(android.R.color.transparent);
    window.setLayout(ui.dp(Math.min(360, width - (width < 360 ? 32 : 44))), WRAP_CONTENT);
    window.setDimAmount(.32f);
    notice.show();
  }

  abstract void createContent(Bundle state);

  void startContent() {}

  void resumeContent() {}

  // Keep the original caller and its URI permission, including for gallery move/copy detection.
  private void continueInPlace() {
    notice.dismiss();
    notice = null;
    createContent(null);
    if (!isFinishing()) {
      startContent();
      resumeContent();
    }
  }

  @Override
  protected final void onStart() {
    super.onStart();
    if (notice == null) startContent();
  }

  @Override
  protected final void onResume() {
    super.onResume();
    if (notice == null) resumeContent();
    // The other entry point may have received agreement while this one was stopped.
    else if (accepted(this) && !isFinishing()) continueInPlace();
  }

  @Override
  protected void onDestroy() {
    if (notice != null) notice.dismiss();
    super.onDestroy();
  }
}
