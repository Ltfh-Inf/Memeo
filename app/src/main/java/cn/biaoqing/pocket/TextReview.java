package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.net.Uri;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

/** A filtered view of this import. Manual text, including an intentional clear, wins over OCR. */
final class TextReview extends BaseAdapter {
  private final SaveActivity host;
  private final Ui ui;
  private final List<ImportItem> items;
  private final List<ImportItem> visible = new ArrayList<>();
  private final Map<Uri, Integer> numbers = new HashMap<>();
  private final BatchDraft draft;
  private final List<String> common;
  private final boolean missingOnly;
  private final BatchPanel list;
  private BatchPanel editor;
  private final List<TextView> filters = new ArrayList<>();
  private int filter;
  private final TextView bulk, empty;
  private final ListView rows;
  private final Runnable changed;

  TextReview(
      SaveActivity host,
      List<ImportItem> items,
      BatchDraft draft,
      List<String> common,
      boolean missingOnly,
      Runnable changed) {
    this.host = host;
    ui = host.ui;
    this.items = items;
    this.draft = draft;
    this.common = common;
    this.missingOnly = missingOnly;
    this.changed = changed;
    for (int i = 0; i < items.size(); i++) numbers.put(items.get(i).uri, i + 1);
    items.removeIf(item -> item.existing != null);
    list =
        new BatchPanel(
            host,
            host.getString(
                missingOnly
                    ? R.string.batch_fill
                    : draft.recognize ? R.string.ocr_results : R.string.description),
            false);
    rows = new ListView(host);
    empty = ui.text("", 15, MUTED, false);
    bulk =
        ui.button(
            "",
            VIOLET,
            WHITE,
            v -> {
              Set<Uri> target = BatchDraft.eligible(visible);
              BatchPanel.addTags(
                  host,
                  target.size(),
                  common,
                  words -> {
                    draft.labels.add(words, target);
                    refresh();
                  });
            });
    bulk.setId(R.id.batch_fill_tags);
  }

  void show() {
    LinearLayout panel = list.content;
    if (missingOnly) {
      TextView hint = ui.text(host.getString(R.string.batch_missing_message), 14, MUTED, false);
      ui.block(panel, hint, WRAP_CONTENT);
    } else {
      LinearLayout tabs = ui.box(false);
      int[] ids = {R.id.batch_filter_all, R.id.batch_filter_empty, R.id.batch_filter_edited};
      for (int id : ids) {
        int index = filters.size();
        TextView tab =
            ui.button(
                "",
                TINT,
                VIOLET,
                v -> {
                  filter = index;
                  refresh();
                  rows.setSelection(0);
                });
        tab.setTextSize(13);
        tab.setPadding(ui.dp(3), ui.dp(5), ui.dp(3), ui.dp(5));
        tab.setId(id);
        if (index != 0) ui.gap(tabs, 6);
        ui.fill(tabs, tab, WRAP_CONTENT);
        filters.add(tab);
      }
      ui.block(panel, tabs, WRAP_CONTENT);
    }
    ui.gap(panel, 10);
    rows.setId(R.id.ocr_results_list);
    rows.setAdapter(this);
    rows.setBackground(ui.round(WHITE, 16));
    rows.setClipToOutline(true);
    rows.setDivider(new android.graphics.drawable.ColorDrawable(SOFT));
    rows.setDividerHeight(ui.dp(1));
    rows.setOnItemClickListener((parent, row, index, id) -> edit(index));
    ui.weight(panel, rows);
    empty.setGravity(Gravity.CENTER);
    ui.weight(panel, empty);
    rows.setEmptyView(empty);
    if (missingOnly) {
      ui.gap(panel, 10);
      ui.block(panel, bulk, WRAP_CONTENT);
    }
    list.setOnDismissListener(d -> changed.run());
    refresh();
    list.show();
  }

  private void refresh() {
    visible.clear();
    if (missingOnly) {
      visible.addAll(draft.missing(items));
      if (visible.isEmpty()) {
        list.dismiss();
        return;
      }
      bulk.setText(host.getString(R.string.batch_add_n, visible.size()));
    } else {
      int blank = 0, manual = 0;
      for (ImportItem item : items) {
        boolean absent = draft.description(item.uri).isEmpty(),
            modified = draft.edits.containsKey(item.uri);
        if (absent) blank++;
        if (modified) manual++;
        if (filter == 0 || (filter == 1 && absent) || (filter == 2 && modified)) visible.add(item);
      }
      int[] counts = {items.size(), blank, manual};
      int[] labels = {
        R.string.batch_filter_all,
        draft.recognize ? R.string.batch_filter_empty : R.string.batch_filter_manual,
        R.string.batch_filter_edited
      };
      for (int i = 0; i < filters.size(); i++) {
        TextView t = filters.get(i);
        t.setText(host.getString(labels[i], counts[i]));
        t.setSelected(filter == i);
        t.setTextColor(filter == i ? WHITE : VIOLET);
        t.setBackground(ui.round(filter == i ? VIOLET : TINT, 14));
      }
      empty.setText(filter == 2 ? R.string.batch_no_edits : R.string.batch_all_filled);
    }
    notifyDataSetChanged();
  }

  public int getCount() {
    return visible.size();
  }

  public ImportItem getItem(int index) {
    return visible.get(index);
  }

  public long getItemId(int index) {
    return numbers.get(getItem(index).uri);
  }

  public View getView(int index, View old, ViewGroup parent) {
    LinearLayout row = old instanceof LinearLayout reuse ? reuse : ui.box(false);
    if (old == null) {
      row.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
      ImageView photo = new ImageView(host);
      photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
      photo.setBackground(ui.round(BG, 10));
      photo.setClipToOutline(true);
      row.addView(photo, ui.dp(60), ui.dp(60));
      ui.gap(row, 12);
      LinearLayout info = ui.box(true);
      TextView text = ui.text("", 15, INK, false);
      text.setMaxLines(2);
      text.setEllipsize(TextUtils.TruncateAt.END);
      info.addView(text);
      ui.gap(info, 4);
      TextView detail = ui.text("", 12, MUTED, false);
      detail.setSingleLine();
      detail.setEllipsize(TextUtils.TruncateAt.END);
      info.addView(detail);
      ui.fill(row, info, WRAP_CONTENT);
      ui.gap(row, 6);
      row.addView(ui.text("›", 22, VIOLET, false));
    }
    Uri uri = getItem(index).uri;
    ImageView thumb = (ImageView) row.getChildAt(0);
    if (!uri.toString().equals(thumb.getTag())) Pictures.show(thumb, null, uri, 240, false);
    LinearLayout info = (LinearLayout) row.getChildAt(2);
    TextView label = (TextView) info.getChildAt(0), detail = (TextView) info.getChildAt(2);
    String note = draft.description(uri), tags = draft.labels.forImage(uri);
    boolean manual = draft.edits.containsKey(uri);
    label.setTextColor(note.isEmpty() ? 0xff976118 : INK);
    if (!note.isEmpty()) label.setText(note);
    else {
      TextScan.Result r = draft.scan.results.get(uri);
      label.setText(
          manual || !draft.recognize
              ? R.string.batch_enter_note
              : r == null || r.digest == null ? R.string.ocr_failed : R.string.ocr_empty);
    }
    StringJoiner hints = new StringJoiner(" · ");
    hints.add(host.getString(R.string.batch_number, numbers.get(uri)));
    if (manual) hints.add(host.getString(R.string.batch_modified));
    if (!tags.isEmpty()) hints.add(tags);
    else if (note.isEmpty()) hints.add(host.getString(R.string.batch_need));
    detail.setText(hints.toString());
    detail.setTextColor(manual ? VIOLET : MUTED);
    return row;
  }

  // Hold the current list stable while editing so changes to a filter never skip a photo.
  private void edit(int index) {
    BatchPanel d = new BatchPanel(host, "", false);
    editor = d;
    LinearLayout body = ui.box(true);
    ScrollView scroll = new ScrollView(host);
    scroll.addView(body);
    ui.weight(d.content, scroll);
    ImageView photo = new ImageView(host);
    photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
    photo.setBackground(ui.round(WHITE, 18));
    photo.setClipToOutline(true);
    photo.setContentDescription(host.getString(R.string.preview));
    var cfg = host.getResources().getConfiguration();
    int side =
        Math.max(
            114, Math.min(cfg.screenWidthDp - 28, Math.min(360, cfg.screenHeightDp * 42 / 100)));
    ui.block(body, photo, ui.dp(side));
    ui.gap(body, 12);
    LinearLayout card = ui.box(true);
    card.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
    card.setBackground(ui.round(WHITE, 16));
    ui.block(body, card, WRAP_CONTENT);
    EditText input = ui.input(host.getString(R.string.description_hint));
    input.setId(R.id.ocr_edit);
    input.setSingleLine(false);
    input.setMinLines(3);
    input.setMaxLines(7);
    input.setGravity(Gravity.START | Gravity.TOP);
    input.setBackground(ui.round(BG, 12));
    input.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
    LinearLayout heading = ui.box(false);
    TextView title = ui.text(host.getString(R.string.description), 16, INK, true);
    title.setLabelFor(R.id.ocr_edit);
    ui.fill(heading, title, WRAP_CONTENT);
    TextView reset = ui.button(host.getString(R.string.batch_reset_text), 0, VIOLET, null);
    reset.setId(R.id.batch_reset_text);
    reset.setTextSize(13);

    ui.block(card, heading, WRAP_CONTENT);
    ui.gap(card, 6);
    ui.block(card, input, WRAP_CONTENT);
    TextView hint = ui.text("", 13, MUTED, false);
    ui.gap(card, 7);
    OcrRetry retry = new OcrRetry(host, input, heading, card);
    LinearLayout extra = ui.box(false);
    ui.fill(extra, hint, WRAP_CONTENT);
    extra.addView(reset);
    ui.block(card, extra, WRAP_CONTENT);
    LinearLayout nav = ui.box(false);
    TextView prev = ui.button(host.getString(R.string.batch_prev), TINT, VIOLET, null);
    TextView next = ui.button(host.getString(R.string.batch_next), VIOLET, WHITE, null);
    prev.setId(R.id.batch_prev);
    next.setId(R.id.batch_next);
    ui.fill(nav, prev, WRAP_CONTENT);
    ui.gap(nav, 10);
    ui.fill(nav, next, WRAP_CONTENT);
    ui.gap(d.content, 10);
    ui.block(d.content, nav, WRAP_CONTENT);
    class Pager {
      int position;
      Uri current;

      void update() {
        reset.setVisibility(
            draft.edits.containsKey(current) && !draft.original(current).isEmpty()
                ? View.VISIBLE
                : View.GONE);
        String words = draft.labels.forImage(current);
        hint.setText(words);
        extra.setVisibility(
            words.isEmpty() && reset.getVisibility() != View.VISIBLE ? View.GONE : View.VISIBLE);
      }

      void move(int i) {
        if (i < 0 || i >= visible.size()) return;
        retry.detach();
        position = i;
        current = null;
        Uri uri = visible.get(i).uri;
        d.title.setText(host.getString(R.string.batch_position, i + 1, visible.size()));
        Pictures.show(photo, null, uri, 1100, true);
        input.setText(draft.description(uri));
        input.setSelection(input.length());
        current = uri;
        retry.bind(
            uri,
            draft.expectedDigest(uri),
            draft.recognize && draft.useOnline && draft.scan.sameOnlineService(),
            draft.retries.computeIfAbsent(uri, key -> new OcrRetry.State()));
        prev.setEnabled(i > 0);
        next.setEnabled(i + 1 < visible.size());
        prev.setAlpha(prev.isEnabled() ? 1 : .45f);
        next.setAlpha(next.isEnabled() ? 1 : .45f);
        update();
        if (input.hasFocus())
          input.post(
              () ->
                  input.requestRectangleOnScreen(
                      new android.graphics.Rect(0, 0, input.getWidth(), input.getHeight()), true));
        else scroll.scrollTo(0, 0);
      }
    }
    Pager pager = new Pager();
    photo.setOnClickListener(v -> host.previewBatchImage(visible.get(pager.position)));
    ui.change(
        input,
        () -> {
          if (pager.current == null) return;
          String note = Tags.cleanDescription(input.getText().toString());
          if (note.equals(draft.original(pager.current))) draft.edits.remove(pager.current);
          else draft.edits.put(pager.current, note);
          pager.update();
        });
    reset.setOnClickListener(v -> input.setText(draft.original(pager.current)));
    prev.setOnClickListener(v -> pager.move(pager.position - 1));
    next.setOnClickListener(v -> pager.move(pager.position + 1));
    d.setOnDismissListener(
        v -> {
          retry.detach();
          Pictures.stop(photo);
          editor = null;
          if (list.isShowing()) refresh();
        });
    d.show();
    pager.move(index);
  }

  void close() {
    if (editor != null) editor.dismiss();
    list.dismiss();
  }
}
