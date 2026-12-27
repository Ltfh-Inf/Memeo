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

public final class SaveActivity extends Screen {
  private Incoming image;
  private Sticker editing;
  private TextView save, status, requirement, delete;
  private EditText tags, description;
  private ImageView preview;
  private LinearLayout common, chosen;
  private HorizontalScrollView chosenStrip;
  private boolean writing;
  private static final int READ_ITEM = 96;
  private PhotoImport source = PhotoImport.COPY;
  private boolean askedRead, askedWrite, awaitingPermission;
  private String confirmedPhoto, copyInstead;
  private Dialog importDialog;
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
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    Intent intent = getIntent();
    boolean edit = "cn.biaoqing.pocket.EDIT".equals(intent.getAction());
    Uri source;
    try {
      source = edit ? intent.getData() : Incoming.source(intent);
    } catch (RuntimeException e) {
      source = null;
    }
    if (source == null) {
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
    setup(edit);
    // Both inputs have stable IDs so Android can restore an unfinished draft.
    load(source, edit, state == null || !state.getBoolean("loadedEdit"));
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
    TextView title =
        ui.text(
            edit ? getString(R.string.edit_title) : getString(R.string.save_title), 19, INK, true);
    title.setGravity(Gravity.CENTER);
    ui.fill(header, title, ui.dp(46));
    save = ui.button(getString(R.string.save), VIOLET, WHITE, v -> withAlbum(this::save));
    save.setId(R.id.import_save);
    save.setEnabled(false);
    save.setAlpha(.45f);
    header.addView(save);
    ui.block(root, header, ui.dp(50));
    ui.gap(root, 12);
    ScrollView scroll = new ScrollView(this);
    LinearLayout form = ui.box(true);
    scroll.addView(form);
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
                280, Math.max(145, getResources().getConfiguration().screenHeightDp * 29 / 100))));
    ui.gap(form, 10);
    status = ui.text(getString(R.string.loading_image), 13, MUTED, false);
    status.setId(R.id.import_action);
    if (edit) {
      LinearLayout actions = ui.box(false);
      ui.fill(actions, status, WRAP_CONTENT);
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
      form.addView(actions);
    } else {
      status.setGravity(Gravity.CENTER);
      form.addView(status);
    }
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
    TextView descriptionLabel = ui.text(getString(R.string.description), 18, INK, true);
    descriptionLabel.setLabelFor(R.id.sticker_description);
    form.addView(descriptionLabel);
    ui.gap(form, 9);
    description = field(R.id.sticker_description, getString(R.string.description_hint));
    description.setGravity(Gravity.TOP | Gravity.START);
    description.setMinLines(3);
    description.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    ui.block(form, description, WRAP_CONTENT);
    ui.change(description, () -> requirement.setTextColor(MUTED));
    ui.gap(form, 12);
    ui.weight(root, scroll);
    ui.root(this, root);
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

  private void load(Uri uri, boolean edit, boolean initial) {
    boolean gallery = !edit && PhotoImport.fromGallery(this);
    pocket.reads.execute(
        () -> {
          try {
            List<Sticker> list = pocket.catalog.list();
            Sticker match = null;
            if (edit)
              for (Sticker s : list)
                if (s.uri.equals(uri)) {
                  match = s;
                  break;
                }
            if (edit && match == null) throw new IllegalStateException();
            Incoming incoming = edit ? null : Incoming.open(this, uri);
            boolean duplicate =
                !edit && list.stream().anyMatch(s -> s.digest.equals(incoming.digest));
            PhotoImport plan =
                edit || duplicate ? PhotoImport.COPY : PhotoImport.inspect(this, uri, gallery);
            Sticker item = match;
            List<String> words = Tags.common(list);
            pocket.main.post(
                () -> {
                  if (isDestroyed() || isFinishing()) {
                    if (incoming != null) incoming.close();
                    return;
                  }
                  image = incoming;
                  editing = item;
                  source = plan;
                  if (initial && edit) {
                    tags.setText(item.tags);
                    tags.setSelection(tags.length());
                    description.setText(item.description);
                  }
                  Pictures.show(preview, edit ? null : image.file, uri, 1160, true);
                  String format =
                      (edit ? item.mime : image.mime).substring(6).toUpperCase(Locale.ROOT);
                  if (plan.mode == PhotoImport.Mode.MOVE) {
                    chooseImport(format);
                  } else {
                    if (duplicate) {
                      status.setText(getString(R.string.duplicate));
                      status.setTextColor(0xff94430b);
                    } else {
                      int label =
                          edit
                              ? R.string.stored_image
                              : plan.mode == PhotoImport.Mode.REGISTER
                                  ? R.string.register_image
                                  : R.string.new_image;
                      status.setText(getString(label, format));
                    }
                    enableEditor();
                  }
                  if (delete != null) {
                    delete.setEnabled(true);
                    delete.setAlpha(1f);
                  }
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
    if (writing) return;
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

  // On recreation, restore an in-progress choice only for the same MediaStore item and bytes.
  private String photoKey() {
    return source.item.toString() + "#" + image.digest;
  }

  private void enableEditor() {
    tags.setEnabled(true);
    description.setEnabled(true);
    save.setEnabled(true);
    save.setAlpha(1f);
  }

  // Only a verified, movable gallery original reaches this step. Chat shares, duplicates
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
    TextView cue = ui.text(getString(R.string.import_cue), 14, MUTED, false);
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
    if (words.isEmpty() && note.isEmpty()) {
      requirement.setTextColor(0xffb13033);
      ui.toast(getString(R.string.enter_details));
      return;
    }
    askedRead = askedWrite = false;
    writing = true;
    if (delete != null) delete.setEnabled(false);
    save.setEnabled(false);
    save.setText(getString(R.string.saving));
    tags.setEnabled(false);
    description.setEnabled(false);
    write();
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
                        ? getString(R.string.duplicate_updated)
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
      String permission =
          Build.VERSION.SDK_INT >= 33
              ? Manifest.permission.READ_MEDIA_IMAGES
              : Manifest.permission.READ_EXTERNAL_STORAGE;
      if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
        askedRead = awaitingPermission = true;
        status.setText(R.string.read_explanation);
        String[] permissions =
            Build.VERSION.SDK_INT >= 34
                ? new String[] {permission, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
                : new String[] {permission};
        requestPermissions(permissions, READ_ITEM);
        return;
      }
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

  private void permissionResult(boolean allowed) {
    if (!awaitingPermission || isFinishing() || isDestroyed()) return;
    if (allowed) write();
    else if (askedWrite) failed(new SecurityException());
    else failed(new PhotoImport.ReadRequired());
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(code, permissions, grants);
    if (code == READ_ITEM && askedRead) {
      boolean granted = false;
      for (int value : grants) if (value == PackageManager.PERMISSION_GRANTED) granted = true;
      permissionResult(granted);
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    out.putBoolean("loadedEdit", editing != null);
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
  protected void onDestroy() {
    if (preview != null) Pictures.stop(preview);
    if (importDialog != null) importDialog.dismiss();
    if (image != null && (!writing || awaitingPermission)) image.close();
    super.onDestroy();
  }
}
