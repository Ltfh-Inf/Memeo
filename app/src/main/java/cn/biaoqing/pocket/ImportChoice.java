package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import cn.biaoqing.pocket.PhotoImport.Policy;
import java.util.EnumMap;

/** Explicit copy or move decision for one import. */
final class ImportChoice extends LinearLayout {
  private final Ui ui;
  private final EnumMap<Policy, LinearLayout> rows = new EnumMap<>(Policy.class);
  private final EnumMap<Policy, ImageView> marks = new EnumMap<>(Policy.class);
  private Policy selected;

  public ImportChoice(Context c) {
    super(c);
    ui = new Ui(c);
    setOrientation(VERTICAL);
    option(
        Policy.COPY,
        R.id.import_copy,
        R.drawable.ic_import_copy,
        R.string.import_copy,
        R.string.import_copy_hint);
    option(
        Policy.MOVE,
        R.id.import_move,
        R.drawable.ic_import_move,
        R.string.import_move,
        R.string.import_move_hint);
    select(Policy.COPY);
  }

  Policy selected() {
    return selected;
  }

  void select(Policy choice) {
    if (!rows.containsKey(choice)) throw new IllegalArgumentException();
    selected = choice;
    for (Policy mode : rows.keySet()) {
      boolean checked = mode == selected;
      GradientDrawable surface = ui.round(checked ? 0xfff5f3ff : 0xfff8f8fc, 17);
      if (checked) surface.setStroke(ui.dp(2), VIOLET);
      LinearLayout row = rows.get(mode);
      row.setSelected(checked);
      row.setBackground(
          new RippleDrawable(
              android.content.res.ColorStateList.valueOf(0x185745cd), surface, null));
      ImageView mark = marks.get(mode);
      if (checked) mark.setImageResource(R.drawable.ic_selected);
      else {
        GradientDrawable ring = ui.round(Color.TRANSPARENT, 13);
        ring.setStroke(ui.dp(2), 0xffc4c3d3);
        mark.setImageDrawable(new InsetDrawable(ring, ui.dp(1)));
      }
    }
  }

  private void option(Policy mode, int id, int drawable, int title, int detail) {
    if (!rows.isEmpty()) ui.gap(this, 10);
    LinearLayout row = ui.box(false);
    rows.put(mode, row);
    row.setId(id);
    android.content.res.Configuration config = getResources().getConfiguration();
    boolean narrow = config.screenWidthDp < 370;
    row.setPadding(ui.dp(narrow ? 10 : 14), ui.dp(13), ui.dp(narrow ? 8 : 12), ui.dp(13));
    // Leave the available line width for the file consequences at large text sizes.
    if (config.fontScale <= 1.15f && config.screenWidthDp >= 320) {
      boolean move = mode == Policy.MOVE;
      ImageView icon = ui.logo(drawable);
      icon.setColorFilter(move ? 0xffa25912 : VIOLET);
      int pad = ui.dp(narrow ? 7 : 9), size = ui.dp(narrow ? 34 : 40);
      icon.setPadding(pad, pad, pad, pad);
      icon.setBackground(ui.round(move ? 0xffffefd6 : 0xffe7e2ff, 13));
      row.addView(icon, size, size);
      ui.gap(row, narrow ? 8 : 12);
    }
    LinearLayout words = ui.box(true);
    words.addView(ui.text(getContext().getString(title), 17, INK, true));
    ui.gap(words, 4);
    words.addView(ui.text(getContext().getString(detail), 13, 0xff615e76, false));
    ui.fill(row, words, WRAP_CONTENT);
    ui.gap(row, 8);
    ImageView mark = new ImageView(getContext());
    marks.put(mode, mark);
    row.addView(mark, ui.dp(22), ui.dp(22));
    row.setFocusable(true);
    row.setContentDescription(getContext().getString(title) + "。" + getContext().getString(detail));
    row.setAccessibilityDelegate(
        new AccessibilityDelegate() {
          @Override
          public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            info.setClassName(RadioButton.class.getName());
            info.setCheckable(true);
            info.setChecked(host.isSelected());
          }
        });
    row.setOnClickListener(v -> select(mode));
    ui.block(this, row, WRAP_CONTENT);
  }
}
