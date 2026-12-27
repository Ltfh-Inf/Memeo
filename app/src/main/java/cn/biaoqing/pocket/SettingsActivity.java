package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import cn.biaoqing.pocket.PhotoImport.Policy;

public final class SettingsActivity extends Screen {
  private TextView selector;
  private PopupWindow dropdown;

  @Override
  protected void onResume() {
    super.onResume();
    showCurrent();
  }

  @Override
  protected void onStop() {
    if (dropdown != null) dropdown.dismiss();
    super.onStop();
  }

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

    LinearLayout content = ui.box(true);
    content.setGravity(Gravity.CENTER_HORIZONTAL);
    ui.gap(content, 16);
    LinearLayout row = ui.box(false);
    row.setBackground(ui.round(WHITE, 20));
    row.setPadding(ui.dp(18), ui.dp(12), ui.dp(12), ui.dp(12));
    TextView label = ui.text(getString(R.string.import_settings), 16, INK, true);
    ui.fill(row, label, WRAP_CONTENT);
    ui.gap(row, 8);
    selector = ui.button("", TINT, VIOLET, v -> openDropdown());
    selector.setId(R.id.import_dropdown);
    selector.setMinWidth(ui.dp(116));
    selector.setMinHeight(ui.dp(48));
    selector.setPaddingRelative(ui.dp(14), 0, ui.dp(10), 0);
    selector.setCompoundDrawablePadding(ui.dp(8));
    selector.setGravity(Gravity.CENTER);
    showCurrent();
    row.addView(selector, WRAP_CONTENT, WRAP_CONTENT);
    ui.block(content, row, WRAP_CONTENT);
    ui.weight(content, new Space(this));
    ui.gap(content, 32);
    content.addView(ui.logo(R.drawable.ic_meme_cat), ui.dp(48), ui.dp(48));
    ui.gap(content, 8);
    content.addView(
        ui.text(
            getString(R.string.app_name)
                + "  ·  "
                + getString(R.string.version_label, BuildConfig.VERSION_NAME),
            13,
            MUTED,
            false),
        WRAP_CONTENT,
        WRAP_CONTENT);
    ui.gap(content, 22);
    ScrollView body = new ScrollView(this);
    body.setFillViewport(true);
    body.addView(content, MATCH_PARENT, WRAP_CONTENT);
    ui.weight(root, body);
    ui.root(this, root);
  }

  private int labelFor(Policy policy) {
    return switch (policy) {
      case ASK -> R.string.import_ask;
      case COPY -> R.string.import_copy;
      case MOVE -> R.string.import_move;
    };
  }

  private void showCurrent() {
    String value = getString(labelFor(PhotoImport.galleryDefault(this)));
    selector.setText(value);
    selector.setContentDescription(getString(R.string.import_current, value));
    setArrow(false);
  }

  private void setArrow(boolean expanded) {
    selector.setCompoundDrawablesRelativeWithIntrinsicBounds(
        0, 0, expanded ? R.drawable.ic_dropdown_up : R.drawable.ic_dropdown_down, 0);
  }

  private void openDropdown() {
    if (dropdown != null || !selector.isAttachedToWindow()) return;
    Policy selected = PhotoImport.galleryDefault(this);
    LinearLayout list = ui.box(true);
    list.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
    addItem(list, Policy.ASK, selected, R.id.import_ask, R.drawable.ic_import_ask);
    addItem(list, Policy.COPY, selected, R.id.import_copy, R.drawable.ic_import_copy);
    addItem(list, Policy.MOVE, selected, R.id.import_move, R.drawable.ic_import_move);
    ScrollView scroll = new ScrollView(this);
    scroll.addView(list, MATCH_PARENT, WRAP_CONTENT);
    int width = Math.max(ui.dp(172), selector.getWidth() + ui.dp(52));
    int available = getResources().getConfiguration().screenWidthDp - 32;
    PopupWindow menu =
        new PopupWindow(scroll, Math.min(width, ui.dp(available)), WRAP_CONTENT, true);
    menu.setBackgroundDrawable(ui.round(WHITE, 18));
    menu.setElevation(ui.dp(9));
    menu.setOutsideTouchable(true);
    menu.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
    menu.setOnDismissListener(
        () -> {
          dropdown = null;
          setArrow(false);
        });
    dropdown = menu;
    setArrow(true);
    menu.showAsDropDown(selector, 0, ui.dp(6), Gravity.END);
  }

  private void addItem(LinearLayout list, Policy mode, Policy selected, int id, int icon) {
    boolean active = mode == selected;
    TextView item =
        ui.button(
            getString(labelFor(mode)),
            active ? TINT : WHITE,
            active ? VIOLET : INK,
            v -> {
              if (dropdown == null || !dropdown.isShowing()) return;
              PhotoImport.setGalleryDefault(this, mode);
              showCurrent();
              dropdown.dismiss();
            });
    item.setId(id);
    item.setSelected(active);
    item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    item.setMinHeight(ui.dp(49));
    item.setPaddingRelative(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
    item.setCompoundDrawablePadding(ui.dp(10));
    item.setCompoundDrawablesRelativeWithIntrinsicBounds(
        icon, 0, active ? R.drawable.ic_dropdown_tick : 0, 0);
    item.getCompoundDrawablesRelative()[0].mutate().setTint(active ? VIOLET : MUTED);
    ui.block(list, item, WRAP_CONTENT);
  }
}
