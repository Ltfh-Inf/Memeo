package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import cn.biaoqing.pocket.PhotoImport.Policy;

public final class SettingsActivity extends Screen {
  private TextView selector, language, mediaStatus;
  private TextView recognize, model;
  private LinearLayout service;
  private Switch autoCheck;
  private AutoUpdates reminders;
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
    root.addView(ui.pageHeading(this, R.string.settings, R.id.settings_back));

    LinearLayout content = ui.box(true);
    content.setGravity(Gravity.CENTER_HORIZONTAL);
    ui.gap(content, 16);
    selector = addRow(content, R.string.import_settings, R.id.import_dropdown);
    if (mediaAccess.supported()) {
      ui.gap(content, 10);
      addMediaAccess(content);
    }
    ui.gap(content, 10);
    language = addRow(content, R.string.language, R.id.language_dropdown);
    ui.gap(content, 10);
    recognize = addRow(content, R.string.ocr_title, R.id.ocr_setting);
    service = ui.box(true);
    ui.gap(service, 10);
    LinearLayout row = ui.box(false);
    row.setId(R.id.api_settings);
    row.setBackground(ui.round(WHITE, 20));
    row.setPadding(ui.dp(18), ui.dp(14), ui.dp(16), ui.dp(14));
    LinearLayout copy = ui.box(true);
    copy.addView(ui.text(getString(R.string.api_title), 16, INK, true));
    ui.gap(copy, 5);
    model = ui.text("", 14, MUTED, false);
    model.setId(R.id.api_summary);
    model.setSingleLine();
    model.setEllipsize(android.text.TextUtils.TruncateAt.END);
    ui.block(copy, model, WRAP_CONTENT);
    ui.fill(row, copy, WRAP_CONTENT);
    ui.gap(row, 10);
    row.addView(ui.logo(R.drawable.ic_info_next), ui.dp(22), ui.dp(22));
    row.setFocusable(true);
    row.setOnClickListener(v -> startActivity(new android.content.Intent(this, ApiActivity.class)));
    ui.block(service, row, WRAP_CONTENT);
    ui.block(content, service, WRAP_CONTENT);
    ui.gap(content, 10);
    reminders = new AutoUpdates(this);
    autoCheck =
        addSwitch(content, R.string.update_auto, R.string.update_auto_detail, R.id.update_auto);
    autoCheck.setOnCheckedChangeListener((button, checked) -> reminders.setEnabled(checked));
    showCurrent();
    ui.gap(content, 22);
    LinearLayout links = ui.navGroup();
    ui.navLink(
        links,
        R.id.info_disclaimer,
        R.string.disclaimer,
        R.drawable.ic_info_law,
        () -> InfoActivity.open(this, InfoActivity.Page.DISCLAIMER));
    ui.navLink(
        links,
        R.id.info_about,
        R.string.about,
        R.drawable.ic_info_about,
        () -> InfoActivity.open(this, InfoActivity.Page.ABOUT));
    ui.block(content, links, WRAP_CONTENT);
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

  private void addMediaAccess(LinearLayout content) {
    LinearLayout row = ui.box(false);
    row.setId(R.id.media_access);
    row.setBackground(ui.round(WHITE, 20));
    row.setPadding(ui.dp(18), ui.dp(14), ui.dp(12), ui.dp(14));
    LinearLayout copy = ui.box(true);
    copy.addView(ui.text(getString(R.string.media_settings), 16, INK, true));
    ui.gap(copy, 6);
    copy.addView(ui.text(getString(R.string.media_detail), 13, MUTED, false));
    ui.fill(row, copy, WRAP_CONTENT);
    ui.gap(row, 8);
    mediaStatus = ui.text("", 14, MUTED, false);
    mediaStatus.setId(R.id.media_status);
    mediaStatus.setMaxWidth(ui.dp(100));
    row.addView(mediaStatus, WRAP_CONTENT, WRAP_CONTENT);
    row.addView(ui.logo(R.drawable.ic_info_next), ui.dp(22), ui.dp(22));
    row.setFocusable(true);
    row.setOnClickListener(v -> mediaAccess.fromSettings());
    ui.block(content, row, WRAP_CONTENT);
  }

  private Switch addSwitch(LinearLayout content, int label, int detail, int id) {
    LinearLayout row = ui.box(false);
    row.setBackground(ui.round(WHITE, 20));
    row.setPadding(ui.dp(18), ui.dp(14), ui.dp(12), ui.dp(14));
    LinearLayout copy = ui.box(true);
    TextView title = ui.text(getString(label), 16, INK, true);
    title.setLabelFor(id);
    copy.addView(title);
    ui.gap(copy, 6);
    copy.addView(ui.text(getString(detail), 13, MUTED, false));
    ui.fill(row, copy, WRAP_CONTENT);
    ui.gap(row, 10);
    Switch toggle = new Switch(this);
    toggle.setId(id);
    toggle.setMinHeight(ui.dp(48));
    row.addView(toggle, WRAP_CONTENT, WRAP_CONTENT);
    row.setOnClickListener(v -> toggle.toggle());
    ui.block(content, row, WRAP_CONTENT);
    return toggle;
  }

  private TextView addRow(LinearLayout content, int title, int id) {
    LinearLayout row = ui.box(false);
    row.setBackground(ui.round(WHITE, 20));
    row.setPadding(ui.dp(18), ui.dp(12), ui.dp(12), ui.dp(12));
    TextView label = ui.text(getString(title), 16, INK, true);
    ui.fill(row, label, WRAP_CONTENT);
    ui.gap(row, 8);
    TextView button = ui.button("", TINT, VIOLET, v -> openDropdown((TextView) v));
    button.setId(id);
    button.setMinWidth(ui.dp(116));
    int screen = getResources().getConfiguration().screenWidthDp;
    button.setMaxWidth(
        ui.dp(Math.max(118, id == R.id.language_dropdown ? screen - 150 : screen / 2 - 14)));
    button.setMinHeight(ui.dp(48));
    button.setPaddingRelative(ui.dp(14), ui.dp(5), ui.dp(10), ui.dp(5));
    button.setCompoundDrawablePadding(ui.dp(8));
    button.setGravity(Gravity.CENTER);
    row.addView(button, WRAP_CONTENT, WRAP_CONTENT);
    ui.block(content, row, WRAP_CONTENT);
    return button;
  }

  private int labelFor(Policy policy) {
    return switch (policy) {
      case ASK -> R.string.import_ask;
      case COPY -> R.string.import_copy;
      case MOVE -> R.string.import_move;
    };
  }

  private void showCurrent() {
    if (mediaStatus != null) mediaStatus.setText(mediaAccess.status());
    OcrSettings.Mode mode = pocket.ocr.mode();
    recognize.setText(mode.label);
    recognize.setContentDescription(getString(R.string.ocr_title) + " · " + getString(mode.label));
    service.setVisibility(mode == OcrSettings.Mode.ONLINE ? View.VISIBLE : View.GONE);
    model.setText(pocket.ocr.configured() ? pocket.ocr.model() : getString(R.string.api_missing));
    setArrow(recognize, false);
    autoCheck.setChecked(reminders.enabled());
    String value = getString(labelFor(PhotoImport.galleryDefault(this)));
    selector.setText(value);
    selector.setContentDescription(getString(R.string.import_current, value));
    String label = AppLanguage.selected(this).label(this);
    language.setText(label);
    language.setContentDescription(getString(R.string.language_current, label));
    setArrow(selector, false);
    setArrow(language, false);
  }

  private void setArrow(TextView anchor, boolean expanded) {
    anchor.setCompoundDrawablesRelativeWithIntrinsicBounds(
        0, 0, expanded ? R.drawable.ic_dropdown_up : R.drawable.ic_dropdown_down, 0);
  }

  private void openDropdown(TextView anchor) {
    if (dropdown != null || !anchor.isAttachedToWindow()) return;
    LinearLayout list = ui.box(true);
    list.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
    if (anchor == selector) {
      Policy selected = PhotoImport.galleryDefault(this);
      addItem(list, Policy.ASK, selected, R.id.import_ask, R.drawable.ic_import_ask);
      addItem(list, Policy.COPY, selected, R.id.import_copy, R.drawable.ic_import_copy);
      addItem(list, Policy.MOVE, selected, R.id.import_move, R.drawable.ic_import_move);
    } else if (anchor == recognize) {
      for (OcrSettings.Mode option : OcrSettings.Mode.values()) {
        addOption(
            list,
            getString(option.label),
            option == pocket.ocr.mode(),
            option.id,
            0,
            () -> {
              pocket.ocr.setMode(option);
              showCurrent();
            });
      }
    } else {
      AppLanguage selected = AppLanguage.selected(this);
      for (AppLanguage option : AppLanguage.values()) {
        addOption(
            list,
            option.label(this),
            option == selected,
            option.id,
            0,
            () -> {
              if (option == selected) return;
              option.apply(this);
              if (android.os.Build.VERSION.SDK_INT < 33) recreate();
              else showCurrent();
            });
      }
    }
    ScrollView scroll = new ScrollView(this);
    scroll.addView(list, MATCH_PARENT, WRAP_CONTENT);
    int width = Math.max(ui.dp(anchor == language ? 194 : 172), anchor.getWidth() + ui.dp(52));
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
          setArrow(anchor, false);
        });
    dropdown = menu;
    setArrow(anchor, true);
    menu.showAsDropDown(anchor, 0, ui.dp(6), Gravity.END);
  }

  private void addItem(LinearLayout list, Policy mode, Policy selected, int id, int icon) {
    addOption(
        list,
        getString(labelFor(mode)),
        mode == selected,
        id,
        icon,
        () -> {
          PhotoImport.setGalleryDefault(this, mode);
          showCurrent();
        });
  }

  private void addOption(
      LinearLayout list, String label, boolean active, int id, int icon, Runnable select) {
    TextView item =
        ui.button(
            label,
            active ? TINT : WHITE,
            active ? VIOLET : INK,
            v -> {
              if (dropdown == null || !dropdown.isShowing()) return;
              dropdown.dismiss();
              select.run();
            });
    item.setId(id);
    item.setSelected(active);
    item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    item.setMinHeight(ui.dp(49));
    item.setPaddingRelative(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
    item.setCompoundDrawablePadding(ui.dp(10));
    item.setCompoundDrawablesRelativeWithIntrinsicBounds(
        icon, 0, active ? R.drawable.ic_dropdown_tick : 0, 0);
    if (icon != 0) item.getCompoundDrawablesRelative()[0].mutate().setTint(active ? VIOLET : MUTED);
    ui.block(list, item, WRAP_CONTENT);
  }
}
