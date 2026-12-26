package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;

public final class SettingsActivity extends Screen {
  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = ui.box(true);
    LinearLayout header = ui.box(false);
    ImageButton back = ui.iconButton(R.drawable.ic_back, R.string.back, v -> finish());
    back.setId(R.id.settings_back);
    header.addView(back, ui.dp(44), ui.dp(44));
    ui.gap(header, 14);
    ui.fill(header, ui.text(getString(R.string.settings), 22, INK, true), ui.dp(50));
    root.addView(header);

    LinearLayout empty = ui.box(true);
    empty.setGravity(Gravity.CENTER);
    empty.setPadding(0, ui.dp(14), 0, ui.dp(64));
    empty.addView(ui.logo(R.drawable.ic_meme_cat), ui.dp(80), ui.dp(80));
    ui.gap(empty, 12);
    empty.addView(
        ui.text(getString(R.string.settings_empty), 17, INK, true), WRAP_CONTENT, WRAP_CONTENT);
    ui.gap(empty, 7);
    empty.addView(
        ui.text(
            getString(R.string.app_name)
                + "  ·  "
                + getString(R.string.version_label, BuildConfig.VERSION_NAME),
            13,
            MUTED,
            false),
        WRAP_CONTENT,
        WRAP_CONTENT);
    ScrollView body = new ScrollView(this);
    body.setFillViewport(true);
    body.addView(empty, MATCH_PARENT, WRAP_CONTENT);
    ui.weight(root, body);
    ui.root(this, root);
  }
}
