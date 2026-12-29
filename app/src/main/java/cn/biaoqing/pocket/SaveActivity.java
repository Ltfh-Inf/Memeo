package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.Manifest;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import cn.biaoqing.pocket.PhotoImport.Policy;
import java.util.*;

public final class SaveActivity extends EntryActivity {
  private ImportGrid grid;
  private BatchWriter writer;
  private Policy batchPolicy;
  private String batchKey;
  private TextView title;
  private LinearLayout actions;
  private Incoming image;
  private Sticker editing;
  private TextView save, status, requirement, delete;
  private EditText tags, description;
  private TextScan scan;
  private TextView scanStatus, scanMessage, review;
  private Switch batchScan;
  private LinearLayout scanRow, scanIndicator;
  private TextReview textReview;
  private boolean descriptionTouched, waitingForText, singleStarted;
  private ImageView preview;
  private LinearLayout common, chosen;
  private HorizontalScrollView chosenStrip;
  private boolean writing;
  private static final int READ_ITEM = 96;
  private PhotoImport source = PhotoImport.COPY;
  private boolean askedRead, askedWrite, awaitingPermission;
  private String confirmedPhoto, copyInstead;
  private Dialog importDialog;
  private Dialog onlineDialog;
  private ImportChoice choices;
  private CheckBox remember;
  private String pendingPhoto;
  private boolean pendingMove, pendingRemember;

  static Intent editIntent(android.content.Context context, Sticker s) {
    // The editor only accepts a registered item, never an arbitrary write destination.
    return new Intent(context, SaveActivity.class)
        .setAction("cn.biaoqing.pocket.EDIT")
        .setData(s.uri);
  }

  @Override
  void createContent(Bundle state) {
    Intent intent = getIntent();
    boolean edit = "cn.biaoqing.pocket.EDIT".equals(intent.getAction());
    List<Uri> selected;
    try {
      selected =
          edit && intent.getData() != null
              ? Collections.singletonList(intent.getData())
              : Incoming.sources(intent, false);
    } catch (RuntimeException invalid) {
      selected = Collections.emptyList();
    }
    if (selected.isEmpty()) {
      ui.toast(getString(R.string.no_image));
      finish();
      return;
    }
    if (state != null) {
      confirmedPhoto = state.getString("confirmedPhoto");
      copyInstead = state.getString("copyInstead");
      pendingPhoto = state.getString("pendingPhoto");
      pendingMove = state.getBoolean("pendingMove");
      pendingRemember = state.getBoolean("pendingRemember");
    }
    if (selected.size() > 1) grid = new ImportGrid(this, this::selectionChanged);
    scan =
        getLastNonConfigurationInstance() instanceof TextScan retained
            ? retained
            : new TextScan(pocket);
    descriptionTouched = state != null && state.getBoolean("descriptionTouched");
    waitingForText = state != null && state.getBoolean("waitingForText");
    setup(edit);
    if (batchScan != null) {
      batchScan.setChecked(
          state == null
              ? pocket.ocr.mode() != OcrSettings.Mode.OFF
              : state.getBoolean("batchScan"));
      batchScan.setOnCheckedChangeListener((button, checked) -> selectionChanged());
    }
    if (grid != null && getLastNonConfigurationInstance() instanceof BatchWriter retained) {
      writer = retained;
      batchPolicy = writer.policy;
      grid.set(writer.items, null);
      tags.setText(writer.tags);
      description.setText(writer.note);
      disableEditor();
      if (writer.awaitingWrite) writeResult = writer::permissionResult;
      writer.attach(this);
      return;
    }
    // Both inputs have stable IDs so Android can restore an unfinished draft.
    load(selected, edit, state);
  }

  private void setup(boolean edit) {
    LinearLayout root = ui.box(true);
    LinearLayout header = ui.box(false);
    TextView back =
        ui.button(
            getString(R.string.cancel),
            Color.TRANSPARENT,
            MUTED,
            v -> {
              if (!writing) finish();
            });
    back.setPadding(0, 0, ui.dp(12), 0);
    header.addView(back);
    title = ui.text(getString(edit ? R.string.edit_title : R.string.add_sticker), 19, INK, true);
    title.setGravity(Gravity.CENTER);
    ui.fill(header, title, ui.dp(46));
    save = ui.button(getString(R.string.save), VIOLET, WHITE, v -> withAlbum(this::save));
    save.setId(R.id.import_save);
    save.setEnabled(false);
    save.setAlpha(.45f);
    back.setMinWidth(
        Math.round(save.getPaint().measureText(save.getText().toString()))
            + save.getPaddingLeft()
            + save.getPaddingRight());
    header.addView(save);
    ui.block(root, header, ui.dp(50));
    ui.gap(root, 12);
    ScrollView scroll = new ScrollView(this);
    LinearLayout form = ui.box(true);
    scroll.addView(form);
    if (grid != null) ui.block(form, grid.view, WRAP_CONTENT);
    else {
      preview = new ImageView(this);
      preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
      preview.setBackground(ui.round(WHITE, 22));
      preview.setClipToOutline(true);
      preview.setContentDescription(getString(R.string.preview));
      ui.block(
          form,
          preview,
          ui.dp(
              Math.min(
                  280,
                  Math.max(145, getResources().getConfiguration().screenHeightDp * 29 / 100))));
      ui.gap(form, 10);
    }
    status = ui.text(getString(R.string.loading_image), 13, MUTED, false);
    status.setId(R.id.import_action);
    actions = ui.box(false);
    ui.fill(actions, status, WRAP_CONTENT);
    status.setGravity(Gravity.CENTER);
    form.addView(actions);
    if (edit) showEditActions();
    ui.gap(form, 18);
    LinearLayout heading = ui.box(false);
    TextView tagsLabel = ui.text(getString(R.string.tags), 18, INK, true);
    tagsLabel.setLabelFor(R.id.sticker_tags);
    heading.addView(tagsLabel);
    requirement = ui.text(getString(R.string.required), 13, MUTED, false);
    requirement.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    ui.fill(heading, requirement, WRAP_CONTENT);
    form.addView(heading);
    ui.gap(form, 9);
    tags = field(R.id.sticker_tags, getString(R.string.tags_hint));
    tags.setImeOptions(EditorInfo.IME_ACTION_NEXT);
    tags.setNextFocusForwardId(R.id.sticker_description);
    ui.block(form, tags, WRAP_CONTENT);
    ui.gap(form, 10);
    chosen = ui.box(false);
    chosenStrip = ui.strip(chosen);
    ui.block(form, chosenStrip, ui.dp(45));
    ui.change(
        tags,
        () -> {
          requirement.setTextColor(MUTED);
          paintSelected();
        });
    paintSelected();
    common = ui.box(true);
    form.addView(common);
    ui.gap(form, 16);
    addDescriptionHeading(form);
    ui.gap(form, 9);
    description = field(R.id.sticker_description, getString(R.string.description_hint));
    description.setGravity(Gravity.TOP | Gravity.START);
    description.setMinLines(3);
    description.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    ui.block(form, description, WRAP_CONTENT);
    ui.change(
        description,
        () -> {
          requirement.setTextColor(MUTED);
          if (writing || !description.isEnabled()) return;
          if (grid != null) selectionChanged();
          else {
            descriptionTouched = true;
            stopScan();
          }
        });
    if (grid != null) {
      ui.gap(form, 8);
      batchScan = new Switch(this);
      batchScan.setId(R.id.ocr_batch);
      batchScan.setText(R.string.ocr_batch);
      batchScan.setTextColor(INK);
      batchScan.setTextSize(15);
      batchScan.setSwitchPadding(ui.dp(8));
      batchScan.setMinHeight(ui.dp(46));
      batchScan.setSaveEnabled(false);
      ui.block(form, batchScan, WRAP_CONTENT);
    }
    scanRow = ui.box(false);
    scanRow.setVisibility(View.GONE);
    scanStatus = ui.text("", 13, MUTED, false);
    scanStatus.setId(R.id.ocr_status);
    scanStatus.setPadding(0, ui.dp(8), 0, ui.dp(8));
    ui.fill(scanRow, scanStatus, WRAP_CONTENT);
    review =
        ui.button(
            getString(R.string.ocr_review),
            TINT,
            VIOLET,
            v -> {
              textReview = new TextReview(this, grid.selected(), scan.results);
              textReview.show();
            });
    review.setId(R.id.ocr_results);
    review.setVisibility(View.GONE);
    scanRow.addView(review);
    ui.block(form, scanRow, WRAP_CONTENT);
    ui.gap(form, 12);
    ui.weight(root, scroll);
    ui.root(this, root);
  }

  private void addDescriptionHeading(LinearLayout form) {
    LinearLayout heading = ui.box(false);
    heading.setBaselineAligned(false);
    TextView label = ui.text(getString(R.string.description), 18, INK, true);
    label.setLabelFor(R.id.sticker_description);
    heading.addView(label);
    ui.gap(heading, 8);
    scanIndicator = ui.box(false);
    scanIndicator.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    scanIndicator.setVisibility(View.GONE);
    ProgressBar spinner = new ProgressBar(this, null, 0, R.style.OcrSpinner);
    spinner.setId(R.id.ocr_spinner);
    spinner.setIndeterminate(true);
    spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(VIOLET));
    spinner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    scanIndicator.addView(spinner, ui.dp(16), ui.dp(16));
    ui.gap(scanIndicator, 6);
    scanMessage = ui.text("", 13, VIOLET, false);
    scanMessage.setId(R.id.ocr_busy);
    scanMessage.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    scanMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    scanIndicator.addView(scanMessage, WRAP_CONTENT, WRAP_CONTENT);
    ui.fill(heading, scanIndicator, WRAP_CONTENT);
    ui.block(form, heading, WRAP_CONTENT);
  }

  private EditText field(int id, String hint) {
    EditText input = ui.input(hint);
    input.setId(id);
    input.setEnabled(false);
    input.setBackground(ui.round(WHITE, 16));
    input.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
    input.setSingleLine(false);
    input.setMaxLines(6);
    input.setMinHeight(ui.dp(54));
    return input;
  }

  private void showEditActions() {
    title.setText(R.string.edit_title);
    if (delete != null) return;
    status.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    delete =
        ui.button(
            getString(R.string.delete_sticker),
            0xffffedf0,
            0xffba3044,
            v -> {
              if (!writing && editing != null) confirmDelete(editing, this::finish);
            });
    delete.setId(R.id.delete_sticker);
    delete.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_trash, 0, 0, 0);
    delete.setCompoundDrawablePadding(ui.dp(5));
    delete.setEnabled(false);
    delete.setAlpha(.45f);
    actions.addView(delete);
  }

  private void load(List<Uri> selected, boolean edit, Bundle state) {
    boolean gallery = !edit && PhotoImport.fromGallery(this);
    boolean initial = state == null || !state.getBoolean("loadedEdit");
    int[] excluded = state == null ? null : state.getIntArray("excluded");
    pocket.reads.execute(
        () -> {
          try {
            List<Sticker> list = pocket.catalog.list();
            List<String> words = Tags.common(list);
            List<ImportItem> items = ImportItem.resolve(pocket, selected, gallery, list);
            if (grid != null) {
              pocket.main.post(
                  () -> {
                    if (isFinishing() || isDestroyed()) return;
                    showCommon(words);
                    // Remember the choice for this set of movable MediaStore files only.
                    StringBuilder key = new StringBuilder();
                    for (ImportItem item : items)
                      if (item.existing == null && item.plan.mode == PhotoImport.Mode.MOVE)
                        key.append(android.content.ContentUris.parseId(item.plan.item)).append(',');
                    batchKey = key.toString();
                    grid.set(items, excluded);
                    if (!batchKey.isEmpty())
                      chooseImport(getString(R.string.batch_selected, items.size()));
                    else {
                      batchPolicy = Policy.COPY;
                      selectionChanged();
                    }
                  });
              return;
            }
            ImportItem entry = items.get(0);
            Sticker item = entry.existing;
            if (edit && (item == null || !item.uri.equals(entry.uri)))
              throw new IllegalStateException();
            Incoming incoming = item == null ? Incoming.open(this, entry.uri) : null;
            pocket.main.post(
                () -> {
                  if (isDestroyed() || isFinishing()) {
                    if (incoming != null) incoming.close();
                    return;
                  }
                  image = incoming;
                  editing = item;
                  source = entry.plan;
                  if (item != null) {
                    showEditActions();
                    if (initial) {
                      tags.setText(item.tags);
                      tags.setSelection(tags.length());
                      description.setText(item.description);
                    }
                    delete.setEnabled(true);
                    delete.setAlpha(1f);
                  }
                  Pictures.show(
                      preview,
                      item != null ? null : image.file,
                      item != null ? item.uri : entry.uri,
                      1160,
                      true);
                  String format =
                      (item != null ? item.mime : image.mime).substring(6).toUpperCase(Locale.ROOT);
                  if (item == null && source.mode == PhotoImport.Mode.MOVE) chooseImport(format);
                  else {
                    int label =
                        item != null
                            ? R.string.stored_image
                            : source.mode == PhotoImport.Mode.REGISTER
                                ? R.string.register_image
                                : R.string.new_image;
                    status.setText(getString(label, format));
                    enableEditor();
                  }
                  showCommon(words);
                });
          } catch (Exception e) {
            pocket.main.post(
                () -> {
                  if (!isDestroyed())
                    status.setText(
                        edit
                            ? getString(R.string.not_in_gallery)
                            : getString(R.string.load_failed));
                });
          }
        });
  }

  private void showCommon(List<String> words) {
    if (!words.isEmpty()) {
      common.addView(ui.text(getString(R.string.common_tags), 15, INK, true));
      ui.gap(common, 6);
      LinearLayout row = ui.box(false);
      for (String word : words.subList(0, Math.min(words.size(), 24))) {
        TextView chip = ui.chip(word, false, v -> toggle(word));
        row.addView(chip, WRAP_CONTENT, ui.dp(38));
        ui.gap(row, 7);
      }
      ui.block(common, ui.strip(row), ui.dp(46));
      ui.change(tags, this::paintChips);
      paintChips();
    }
  }

  private void selectionChanged() {
    if (batchPolicy == null || writing || writer != null) return;
    int remaining = grid.eligible();
    boolean hasMove =
        grid.selected().stream().anyMatch(it -> it.plan.mode == PhotoImport.Mode.MOVE);
    boolean shared = !Tags.cleanDescription(description.getText().toString()).isEmpty();
    batchScan.setEnabled(remaining > 0 && !shared);
    batchScan.setAlpha(batchScan.isEnabled() ? 1f : .5f);
    boolean recognize = batchScan.isEnabled() && batchScan.isChecked();
    description.setHint(recognize ? R.string.ocr_batch_hint : R.string.description_hint);
    boolean moving = hasMove && batchPolicy == Policy.MOVE;
    status.setText(
        remaining == 0
            ? R.string.batch_nothing
            : recognize
                ? (moving ? R.string.ocr_move : R.string.ocr_shared)
                : moving ? R.string.batch_move : R.string.batch_shared);
    enableEditor();
    if (recognize) {
      if (scan.needsChoice()) {
        confirmOnline(remaining);
        return;
      }
      scan.select(grid.selected(), this::scanChanged);
      if (waitingForText) waitForScan();
      scanChanged();
    } else {
      waitingForText = false;
      stopScan();
    }
    if (remaining == 0) {
      save.setEnabled(false);
      save.setAlpha(.45f);
      tags.setEnabled(false);
      description.setEnabled(false);
    }
  }

  private void confirmOnline(int count) {
    if (onlineDialog != null || isFinishing() || isDestroyed()) return;
    String provider = pocket.ocr.address();
    String model = pocket.ocr.model();
    onlineDialog =
        new android.app.AlertDialog.Builder(this)
            .setTitle(R.string.ocr_online)
            .setMessage(getString(R.string.ocr_confirm_batch, count, Uri.parse(provider).getHost()))
            .setPositiveButton(
                R.string.ocr_online,
                (dialog, which) -> {
                  onlineDialog = null;
                  if (provider.equals(pocket.ocr.address()) && model.equals(pocket.ocr.model()))
                    scan.choose(true);
                  selectionChanged();
                })
            .setNegativeButton(
                R.string.ocr_offline,
                (dialog, which) -> {
                  onlineDialog = null;
                  scan.choose(false);
                  selectionChanged();
                })
            .setOnCancelListener(
                dialog -> {
                  onlineDialog = null;
                  batchScan.setChecked(false);
                })
            .show();
  }

  private void paintSelected() {
    List<String> words = Tags.split(tags.getText().toString());
    chosenStrip.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE);
    chosen.removeAllViews();
    for (String word : words) {
      TextView chip = ui.chip(getString(R.string.tag_chip, word), true, v -> toggle(word));
      chip.setContentDescription(getString(R.string.remove_tag, word));
      chosen.addView(chip, WRAP_CONTENT, ui.dp(33));
      ui.gap(chosen, 6);
    }
  }

  private void toggle(String tag) {
    if (writing || !tags.isEnabled()) return;
    List<String> values = Tags.split(tags.getText().toString());
    if (!values.removeIf(s -> Tags.key(s).equals(Tags.key(tag)))) values.add(tag);
    if (!values.isEmpty()) values.add(""); // Leave space for the next tag.
    tags.setText(String.join(" ", values));
    tags.setSelection(tags.length());
  }

  private void paintChips() {
    Set<String> keys = new HashSet<>(Tags.split(Tags.key(tags.getText().toString())));
    LinearLayout row = (LinearLayout) ((HorizontalScrollView) common.getChildAt(2)).getChildAt(0);
    for (int i = 0; i < row.getChildCount(); i += 2) {
      TextView chip = (TextView) row.getChildAt(i);
      boolean selected = keys.contains(Tags.key(chip.getText().toString()));
      chip.setBackground(ui.round(selected ? VIOLET : TINT, 15));
      chip.setTextColor(selected ? WHITE : VIOLET);
    }
  }

  // Retain a pending choice across rotation only for the same move candidates.
  private String photoKey() {
    if (grid != null) return batchKey;
    return source.item.toString() + "#" + image.digest;
  }

  private void enableEditor() {
    tags.setEnabled(true);
    description.setEnabled(true);
    save.setEnabled(true);
    save.setAlpha(1f);
    if (grid == null
        && editing == null
        && !singleStarted
        && !descriptionTouched
        && description.length() == 0
        && pocket.ocr.mode() != OcrSettings.Mode.OFF) {
      // A share provider can return different bytes when reopened after rotation.
      if (!scan.matches(image)) {
        scan.stop();
        scan = new TextScan(pocket);
      }
      singleStarted = true;
      scan.single(image, this::scanChanged);
      scanChanged();
    }
    if (grid == null && waitingForText) {
      if (singleStarted && scan.remaining() > 0) waitForScan();
      else waitingForText = false;
    }
  }

  private void stopScan() {
    scan.stop();
    scanIndicator.setVisibility(View.GONE);
    scanRow.setVisibility(View.GONE);
  }

  private void scanChanged() {
    if (isDestroyed() || isFinishing() || writing) return;
    int left = scan.remaining();
    if (left > 0) {
      scanRow.setVisibility(View.GONE);
      if (grid == null) {
        scanMessage.setText(scan.fellBack() ? R.string.ocr_reading : R.string.ocr_recognizing);
      } else {
        int total = grid.eligible();
        int current = Math.max(1, total - left + 1);
        int label = scan.fellBack() ? R.string.ocr_batch_offline : R.string.ocr_batch_reading;
        scanMessage.setText(getString(label, current, total));
        if (waitingForText) status.setText(scanMessage.getText());
      }
      scanIndicator.setVisibility(View.VISIBLE);
      return;
    }
    scanIndicator.setVisibility(View.GONE);
    scanRow.setVisibility(View.VISIBLE);
    if (grid == null) {
      if (descriptionTouched || description.length() > 0) return;
      TextScan.Result answer = scan.results.get(Uri.EMPTY);
      if (!answer.text.isEmpty()) {
        description.setText(answer.text);
        scanRow.setVisibility(View.GONE);
      } else {
        scanStatus.setText(answer.digest == null ? R.string.ocr_failed : R.string.ocr_empty);
      }
      if (scan.fellBack() && answer.digest != null) {
        scanRow.setVisibility(View.VISIBLE);
        scanStatus.setText(
            answer.text.isEmpty()
                ? getString(
                    R.string.ocr_fallback_detail,
                    getString(R.string.ocr_fallback),
                    getString(R.string.ocr_empty))
                : getString(R.string.ocr_fallback));
      }
    } else {
      int total = grid.eligible();
      String progress =
          scan.unavailable()
              ? getString(R.string.ocr_failed)
              : getString(R.string.ocr_progress, total, total);
      if (scan.fellBack())
        progress =
            getString(R.string.ocr_fallback_detail, getString(R.string.ocr_fallback), progress);
      scanStatus.setText(progress);
      if (waitingForText) status.setText(progress);
      review.setVisibility(!waitingForText ? View.VISIBLE : View.GONE);
    }
    if (waitingForText) {
      waitingForText = false;
      save.setEnabled(true);
      save.setText(R.string.save);
      tags.setEnabled(true);
      description.setEnabled(true);
      save();
    }
  }

  private void waitForScan() {
    waitingForText = true;
    save.setEnabled(false);
    save.setText(R.string.saving);
    tags.setEnabled(false);
    description.setEnabled(false);
    if (grid != null) {
      grid.lock();
      batchScan.setEnabled(false);
      status.setText(scanMessage.getText());
    }
  }

  // Only a verified, movable gallery original reaches this step. Chat shares
  // and existing album entries never consult or modify the user's gallery default.
  private void chooseImport(String format) {
    String key = photoKey();
    Policy action =
        key.equals(copyInstead)
            ? Policy.COPY
            : key.equals(confirmedPhoto) ? Policy.MOVE : PhotoImport.galleryDefault(this);
    if (action != Policy.ASK) {
      applyChoice(action, format);
      return;
    }
    status.setText(getString(R.string.import_pending, format));
    boolean restoring = key.equals(pendingPhoto);
    Dialog dialog = new Dialog(this);
    importDialog = dialog;
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setOnCancelListener(d -> finish());
    LinearLayout body = ui.box(true);
    int widthDp = getResources().getConfiguration().screenWidthDp;
    int inset = ui.dp(widthDp < 370 ? 12 : 18);
    body.setPadding(inset, ui.dp(20), inset, ui.dp(18));
    LinearLayout header = ui.box(false);
    header.setPadding(ui.dp(2), 0, 0, 0);
    header.addView(ui.logo(R.drawable.ic_meme_cat), ui.dp(36), ui.dp(36));
    ui.gap(header, 10);
    ui.fill(header, ui.text(getString(R.string.import_title), 20, INK, true), WRAP_CONTENT);
    body.addView(header);
    ui.gap(body, 14);
    TextView cue =
        ui.text(
            getString(grid == null ? R.string.import_cue : R.string.batch_cue), 14, MUTED, false);
    cue.setPadding(ui.dp(4), 0, 0, 0);
    body.addView(cue);
    ui.gap(body, 16);
    choices = new ImportChoice(this);
    if (restoring && pendingMove) choices.select(Policy.MOVE);
    ui.block(body, choices, WRAP_CONTENT);
    ui.gap(body, 5);
    LinearLayout row = ui.box(false);
    remember = new CheckBox(this);
    remember.setId(R.id.import_remember);
    remember.setText(R.string.import_remember);
    remember.setTextSize(14);
    remember.setTextColor(INK);
    remember.setChecked(restoring && pendingRemember);
    remember.setMinHeight(ui.dp(48));
    ui.fill(row, remember, WRAP_CONTENT);
    TextView hint = ui.text(getString(R.string.import_remember_hint), 12, MUTED, false);
    hint.setPadding(ui.dp(4), 0, ui.dp(4), 0);
    row.addView(hint);
    row.setOnClickListener(v -> remember.toggle());
    ui.block(body, row, WRAP_CONTENT);
    ui.gap(body, 5);
    LinearLayout actions = ui.box(false);
    TextView cancel = ui.button(getString(R.string.cancel), SOFT, INK, v -> dialog.cancel());
    cancel.setId(R.id.import_cancel);
    ui.fill(actions, cancel, ui.dp(48));
    ui.gap(actions, 12);
    TextView ok =
        ui.button(
            getString(R.string.import_accept),
            VIOLET,
            WHITE,
            v -> {
              if (!dialog.isShowing() || isFinishing() || isDestroyed()) return;
              Policy choice = choices.selected();
              if (remember.isChecked()) PhotoImport.setGalleryDefault(this, choice);
              applyChoice(choice, format);
              dialog.dismiss();
            });
    ok.setId(R.id.import_confirm);
    ui.fill(actions, ok, ui.dp(48));
    body.addView(actions);
    ScrollView content = new ScrollView(this);
    content.setBackground(ui.round(WHITE, 26));
    content.setClipToOutline(true);
    content.addView(body, MATCH_PARENT, WRAP_CONTENT);
    dialog.setContentView(content);
    Window window = dialog.getWindow();
    window.setBackgroundDrawableResource(android.R.color.transparent);
    int margin = widthDp < 370 ? 12 : 20;
    window.setLayout(ui.dp(Math.min(380, widthDp - 2 * margin)), WRAP_CONTENT);
    dialog.show();
  }

  private void applyChoice(Policy choice, String format) {
    if (grid != null) {
      batchPolicy = choice;
      if (choice == Policy.MOVE) confirmedPhoto = batchKey;
      else copyInstead = batchKey;
      selectionChanged();
      return;
    }
    if (choice == Policy.COPY) {
      copyInstead = photoKey();
      source = PhotoImport.COPY;
      status.setText(getString(R.string.new_image, format));
    } else if (choice == Policy.MOVE) {
      confirmedPhoto = photoKey();
      status.setText(getString(R.string.move_image, format));
    } else throw new IllegalArgumentException();
    enableEditor();
  }

  private void save() {
    if (!save.isEnabled() || writing || isFinishing() || isDestroyed()) return;
    String words = Tags.join(tags.getText().toString());
    String note = Tags.cleanDescription(description.getText().toString());
    boolean useScan =
        grid == null
            ? singleStarted && !descriptionTouched
            : batchScan.isChecked() && note.isEmpty();
    if (useScan && scan.remaining() > 0 && (grid == null || !words.isEmpty())) {
      waitForScan();
      return;
    }
    if (words.isEmpty() && note.isEmpty()) {
      requirement.setTextColor(0xffb13033);
      ui.toast(getString(R.string.enter_details));
      return;
    }
    askedRead = askedWrite = false;
    disableEditor();
    if (grid != null) {
      writer =
          new BatchWriter(
              pocket,
              grid.selected(),
              batchPolicy,
              words,
              note,
              useScan ? scan.results : Collections.emptyMap());
      writer.attach(this);
      writer.start();
    } else write();
  }

  private void disableEditor() {
    writing = true;
    if (grid != null) {
      grid.lock();
      progress(0, grid.selected().size());
    }
    if (batchScan != null) batchScan.setEnabled(false);
    stopScan();
    if (delete != null) delete.setEnabled(false);
    save.setEnabled(false);
    save.setText(getString(R.string.saving));
    tags.setEnabled(false);
    description.setEnabled(false);
  }

  void progress(int current, int total) {
    if (!isFinishing() && !isDestroyed())
      status.setText(getString(R.string.batch_progress, current, total));
  }

  void finishBatch(int added, int skipped, int failed) {
    if (isFinishing() || isDestroyed()) return;
    String msg = getString(R.string.batch_result, added, skipped);
    if (failed > 0) msg = getString(R.string.batch_failed, added, skipped, failed);
    ui.toast(msg);
    finish();
  }

  private void write() {
    awaitingPermission = false;
    String words = Tags.join(tags.getText().toString());
    String note = Tags.cleanDescription(description.getText().toString());
    pocket.writes.execute(
        () -> {
          try {
            boolean inserted = false;
            if (editing != null) pocket.catalog.edit(editing, words, note);
            else inserted = pocket.catalog.save(image, words, note, source);
            if (image != null) image.close();
            pocket.changed();
            String msg =
                editing != null
                    ? getString(R.string.details_updated)
                    : !inserted
                        ? getString(R.string.already_registered)
                        : switch (source.mode) {
                          case MOVE -> getString(R.string.moved);
                          case REGISTER -> getString(R.string.registered);
                          case COPY -> getString(R.string.saved);
                        };
            pocket.main.post(
                () -> {
                  if (!isDestroyed() && !isFinishing()) {
                    ui.toast(msg);
                    finish();
                  }
                });
          } catch (Exception e) {
            pocket.main.post(() -> failed(e));
          }
        });
  }

  private void failed(Exception error) {
    if (isDestroyed() || isFinishing()) {
      if (image != null) image.close();
      return;
    }
    if (error instanceof PhotoImport.ReadRequired && !askedRead && Build.VERSION.SDK_INT >= 29) {
      askedRead = awaitingPermission = true;
      if (requestPhotoRead()) return;
      awaitingPermission = false;
    }
    if (error instanceof SecurityException denied
        && source.mode == PhotoImport.Mode.MOVE
        && !askedWrite) {
      askedWrite = awaitingPermission = true;
      requestWrite(Collections.singletonList(source.item), denied, this::permissionResult);
      return;
    }
    writing = awaitingPermission = false;
    tags.setEnabled(true);
    description.setEnabled(true);
    save.setEnabled(true);
    if (delete != null) delete.setEnabled(true);
    if (error instanceof PhotoImport.Changed) {
      status.setText(getString(R.string.source_changed));
      save.setEnabled(false);
    } else if (source.mode == PhotoImport.Mode.MOVE
        && (error instanceof SecurityException
            || error instanceof PhotoImport.ReadRequired
            || error instanceof IllegalArgumentException)) {
      // Do not silently copy when the user cancels a system permission dialog.
      copyInstead = photoKey();
      source = PhotoImport.COPY;
      status.setText(getString(R.string.copy_retry));
    } else if (source.mode == PhotoImport.Mode.REGISTER) {
      status.setText(getString(R.string.read_retry));
    } else status.setText(getString(R.string.save_failed));
    status.setTextColor(0xff94430b);
    save.setText(getString(R.string.save));
  }

  boolean requestPhotoRead() {
    String permission =
        Build.VERSION.SDK_INT >= 33
            ? Manifest.permission.READ_MEDIA_IMAGES
            : Manifest.permission.READ_EXTERNAL_STORAGE;
    if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return false;
    status.setText(R.string.read_explanation);
    String[] permissions =
        Build.VERSION.SDK_INT >= 34
            ? new String[] {permission, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
            : new String[] {permission};
    requestPermissions(permissions, READ_ITEM);
    return true;
  }

  private void permissionResult(boolean allowed) {
    if (!awaitingPermission || isFinishing() || isDestroyed()) return;
    if (allowed) write();
    else if (askedWrite) failed(new SecurityException());
    else failed(new PhotoImport.ReadRequired());
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(code, permissions, grants);
    if (code == READ_ITEM && (writer != null ? writer.awaitingRead : askedRead)) {
      boolean granted = false;
      for (int value : grants) if (value == PackageManager.PERMISSION_GRANTED) granted = true;
      if (writer != null) writer.permissionResult(granted);
      else permissionResult(granted);
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    out.putBoolean("descriptionTouched", descriptionTouched);
    out.putBoolean("waitingForText", waitingForText);
    if (batchScan != null) out.putBoolean("batchScan", batchScan.isChecked());
    out.putBoolean("loadedEdit", editing != null);
    if (grid != null) out.putIntArray("excluded", grid.excluded());
    out.putString("confirmedPhoto", confirmedPhoto);
    out.putString("copyInstead", copyInstead);
    if (importDialog != null && importDialog.isShowing()) {
      out.putString("pendingPhoto", photoKey());
      out.putBoolean("pendingMove", choices.selected() == Policy.MOVE);
      out.putBoolean("pendingRemember", remember.isChecked());
    }
    super.onSaveInstanceState(out);
  }

  @Override
  public Object onRetainNonConfigurationInstance() {
    if (writer != null) writer.attach(null);
    return writer != null ? writer : scan;
  }

  @Override
  protected void onDestroy() {
    if (scan != null) {
      if (isChangingConfigurations()) scan.detach();
      else scan.stop();
    }
    if (onlineDialog != null) onlineDialog.dismiss();
    if (textReview != null) textReview.close();
    if (grid != null) grid.close();
    if (writer != null) writer.detach(this);
    if (preview != null) Pictures.stop(preview);
    if (importDialog != null) importDialog.dismiss();
    if (image != null && (!writing || awaitingPermission)) scan.closeWhenDone(image);
    super.onDestroy();
  }
}
