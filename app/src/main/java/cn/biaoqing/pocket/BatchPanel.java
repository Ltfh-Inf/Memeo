package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.Dialog;
import android.view.*;
import android.widget.*;
import androidx.core.view.*;
import java.util.*;
import java.util.function.Consumer;

/** Header and inset handling shared by the photo picker and per-photo review screens. */
final class BatchPanel extends Dialog {
  final LinearLayout content;
  final TextView title, done;

  BatchPanel(SaveActivity host, String text, boolean cancel) {
    super(host, android.R.style.Theme_Material_Light_NoActionBar);
    Ui ui = host.ui;
    Window w = getWindow();
    WindowCompat.setDecorFitsSystemWindows(w, false);
    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    WindowCompat.getInsetsController(w, w.getDecorView()).setAppearanceLightStatusBars(true);
    WindowCompat.getInsetsController(w, w.getDecorView()).setAppearanceLightNavigationBars(true);
    content = ui.box(true);
    content.setBackgroundColor(BG);
    ViewCompat.setOnApplyWindowInsetsListener(
        content,
        (v, insets) -> {
          var pad =
              insets.getInsets(
                  WindowInsetsCompat.Type.systemBars()
                      | WindowInsetsCompat.Type.displayCutout()
                      | WindowInsetsCompat.Type.ime());
          v.setPadding(
              ui.dp(14) + pad.left,
              ui.dp(10) + pad.top,
              ui.dp(14) + pad.right,
              ui.dp(12) + pad.bottom);
          return insets;
        });
    LinearLayout header = ui.box(false);
    TextView back =
        ui.button(
            host.getString(cancel ? R.string.cancel : R.string.back), 0, MUTED, v -> dismiss());
    back.setPadding(0, 0, ui.dp(8), 0);
    header.addView(back);
    title = ui.text(text, 18, INK, true);
    title.setGravity(Gravity.CENTER);
    title.setMaxLines(2);
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    ui.fill(header, title, WRAP_CONTENT);
    done = ui.button(host.getString(R.string.batch_done), VIOLET, WHITE, v -> dismiss());
    done.setId(R.id.batch_done);
    header.addView(done);
    back.setMinWidth(
        Math.round(done.getPaint().measureText(done.getText().toString())) + ui.dp(28));
    ui.block(content, header, WRAP_CONTENT);
    ui.gap(content, 10);
    setContentView(content);
    w.setLayout(MATCH_PARENT, MATCH_PARENT);
  }

  static void addTags(SaveActivity host, int count, List<String> common, Consumer<String> apply) {
    if (count == 0) return;
    Ui ui = host.ui;
    LinearLayout box = ui.box(true);
    int gap = ui.dp(18);
    box.setPadding(gap, gap, gap, 0);
    EditText input = ui.input(host.getString(R.string.tags_hint));
    input.setId(R.id.batch_group_input);
    input.setBackground(ui.round(BG, 14));
    input.setMinHeight(ui.dp(48));
    ui.block(box, input, WRAP_CONTENT);
    if (!common.isEmpty()) {
      ui.gap(box, 10);
      LinearLayout chips = ui.box(false);
      for (String word : common) {
        chips.addView(
            ui.chip(
                word,
                false,
                v -> {
                  input.setText(Tags.join(input.getText() + " " + word));
                  input.append(" ");
                  input.setSelection(input.length());
                }));
        ui.gap(chips, 6);
      }
      ui.block(box, ui.strip(chips), ui.dp(44));
    }
    android.app.AlertDialog dialog =
        new android.app.AlertDialog.Builder(host)
            .setTitle(host.getString(R.string.batch_add_n, count))
            .setView(box)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(
                R.string.batch_add, (d, i) -> apply.accept(Tags.join(input.getText().toString())))
            .show();
    Button add = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
    add.setEnabled(false);
    ui.change(input, () -> add.setEnabled(!Tags.join(input.getText().toString()).isEmpty()));
    host.trackBatchDialog(dialog);
  }
}
