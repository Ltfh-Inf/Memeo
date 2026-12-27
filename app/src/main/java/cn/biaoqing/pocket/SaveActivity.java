package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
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
      ui.toast("未收到图片，请用「分享」或「其他应用打开」");
      finish();
      return;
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
            "取消",
            Color.TRANSPARENT,
            MUTED,
            v -> {
              if (!writing) finish();
            });
    back.setPadding(0, 0, ui.dp(12), 0);
    header.addView(back);
    TextView title = ui.text(edit ? "编辑表情" : "保存表情", 19, INK, true);
    title.setGravity(Gravity.CENTER);
    ui.fill(header, title, ui.dp(46));
    save = ui.button("保存", VIOLET, WHITE, v -> withAlbum(this::save));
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
    preview.setContentDescription("表情预览");
    ui.block(
        form,
        preview,
        ui.dp(
            Math.min(
                280, Math.max(145, getResources().getConfiguration().screenHeightDp * 29 / 100))));
    ui.gap(form, 10);
    status = ui.text("正在读取图片…", 13, MUTED, false);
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
    TextView tagsLabel = ui.text("表情标签", 18, INK, true);
    tagsLabel.setLabelFor(R.id.sticker_tags);
    heading.addView(tagsLabel);
    requirement = ui.text("标签和描述至少填一项", 13, MUTED, false);
    requirement.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    ui.fill(heading, requirement, WRAP_CONTENT);
    form.addView(heading);
    ui.gap(form, 9);
    tags = field(R.id.sticker_tags, "用空格或逗号分隔标签", edit);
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
    TextView descriptionLabel = ui.text("图片描述", 18, INK, true);
    descriptionLabel.setLabelFor(R.id.sticker_description);
    form.addView(descriptionLabel);
    ui.gap(form, 9);
    description = field(R.id.sticker_description, "写下画面、动作或图里的文字", edit);
    description.setGravity(Gravity.TOP | Gravity.START);
    description.setMinLines(3);
    description.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    ui.block(form, description, WRAP_CONTENT);
    ui.change(description, () -> requirement.setTextColor(MUTED));
    ui.gap(form, 12);
    ui.weight(root, scroll);
    ui.root(this, root);
  }

  private EditText field(int id, String hint, boolean edit) {
    EditText input = ui.input(hint);
    input.setId(id);
    input.setEnabled(!edit);
    input.setBackground(ui.round(WHITE, 16));
    input.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
    input.setSingleLine(false);
    input.setMaxLines(6);
    input.setMinHeight(ui.dp(54));
    return input;
  }

  private void load(Uri uri, boolean edit, boolean initial) {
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
                  if (initial && edit) {
                    tags.setText(item.tags);
                    tags.setSelection(tags.length());
                    description.setText(item.description);
                  }
                  tags.setEnabled(true);
                  description.setEnabled(true);
                  Pictures.show(preview, edit ? null : image.file, uri, 1160, true);
                  String format =
                      (edit ? item.mime : image.mime).substring(6).toUpperCase(Locale.ROOT);
                  if (duplicate) {
                    status.setText("图片已存在，保存会覆盖原有标签和描述");
                    status.setTextColor(0xff94430b);
                  } else {
                    status.setText(
                        getString(edit ? R.string.stored_image : R.string.new_image, format));
                  }
                  if (delete != null) {
                    delete.setEnabled(true);
                    delete.setAlpha(1f);
                  }
                  save.setEnabled(true);
                  save.setAlpha(1f);
                  if (!words.isEmpty()) {
                    common.addView(ui.text("常用标签", 15, INK, true));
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
                  if (!isDestroyed()) status.setText(edit ? "这张图已不在相册中" : "图片读取失败，请检查格式、大小或来源应用授权");
                });
          }
        });
  }

  private void paintSelected() {
    List<String> words = Tags.split(tags.getText().toString());
    chosenStrip.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE);
    chosen.removeAllViews();
    for (String word : words) {
      TextView chip = ui.chip(word + "  ×", true, v -> toggle(word));
      chip.setContentDescription("移除标签 " + word);
      chosen.addView(chip, WRAP_CONTENT, ui.dp(33));
      ui.gap(chosen, 6);
    }
  }

  private void toggle(String tag) {
    if (writing) return;
    List<String> values = Tags.split(tags.getText().toString());
    if (!values.removeIf(s -> Tags.key(s).equals(Tags.key(tag)))) values.add(tag);
    tags.setText(String.join(" ", values) + (values.isEmpty() ? "" : " "));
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

  private void save() {
    if (writing || image == null && editing == null) return;
    String words = Tags.join(tags.getText().toString());
    String note = Tags.cleanDescription(description.getText().toString());
    if (words.isEmpty() && note.isEmpty()) {
      requirement.setTextColor(0xffb13033);
      ui.toast("请填写标签或描述");
      return;
    }
    writing = true;
    if (delete != null) delete.setEnabled(false);
    save.setEnabled(false);
    save.setText("保存中");
    tags.setEnabled(false);
    description.setEnabled(false);
    pocket.writes.execute(
        () -> {
          try {
            boolean inserted = false;
            if (editing != null) pocket.catalog.edit(editing, words, note);
            else inserted = pocket.catalog.save(image, words, note);
            if (image != null) image.close();
            pocket.changed();
            String msg =
                editing != null ? "表情信息已更新" : inserted ? "已保存到「memeo」相册" : "图片已存在，已覆盖标签和描述";
            pocket.main.post(
                () -> {
                  if (!isDestroyed()) {
                    ui.toast(msg);
                    finish();
                  }
                });
          } catch (Exception e) {
            pocket.main.post(
                () -> {
                  writing = false;
                  if (isDestroyed()) {
                    if (image != null) image.close();
                    return;
                  }
                  tags.setEnabled(true);
                  description.setEnabled(true);
                  save.setEnabled(true);
                  save.setText("保存");
                  if (delete != null) delete.setEnabled(true);
                  status.setText("保存失败，请检查图片是否存在和相册可用空间");
                });
          }
        });
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    out.putBoolean("loadedEdit", editing != null);
    super.onSaveInstanceState(out);
  }

  @Override
  protected void onDestroy() {
    if (preview != null) Pictures.stop(preview);
    if (image != null && !writing) image.close();
    super.onDestroy();
  }
}
