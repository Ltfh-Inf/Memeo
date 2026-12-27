package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import cn.biaoqing.pocket.BatchEdit.Mode;
import java.util.*;

/** A full-screen editor in the existing task. The hidden gallery keeps its search and scroll. */
@android.annotation.SuppressLint(
    "ViewConstructor") // Only created programmatically with a live selection.
final class BatchEditor extends LinearLayout {
  private static final int TAG_PAGE = 12, NOTE_LIMIT = 160, TAG_LIMIT = 72;
  private static final int WARN = 0xff884412, RED = 0xffb43249;
  private final MainActivity host;
  private final Ui ui;
  private final BatchEdit draft;
  private final Pocket app;
  private final TextView save, effect;
  private final LinearLayout form;
  private final ScrollView scroll;
  private final ImageView thumbnail;
  private final Map<Mode, TextView> buttons = new EnumMap<>(Mode.class);
  private final Map<String, TextView> chips = new LinkedHashMap<>();
  private List<Map.Entry<String, Integer>> stats = Collections.emptyList();
  private EditText input;
  private TextView hint, limit, warning, page, before, after, clear;
  private LinearLayout previewSection;
  private List<BatchEdit.Change> previews = Collections.emptyList();
  private int previewIndex;
  private ImageButton prev, next;
  private BatchEdit.Plan plan;
  private AlertDialog dialog;
  private boolean busy;
  private int generation;
  private final Runnable compute = this::calculate;

  BatchEditor(MainActivity host, BatchEdit draft) {
    super(host);
    this.host = host;
    this.draft = draft;
    ui = host.ui;
    app = host.pocket;
    setOrientation(VERTICAL);
    setFocusableInTouchMode(true);
    LinearLayout header = ui.box(false);
    TextView back = ui.button(s(R.string.cancel), 0, MUTED, v -> host.closeEditor());
    back.setId(R.id.multi_back);
    back.setPadding(0, 0, 0, 0);
    back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    TextView title =
        ui.text(s(draft.tags ? R.string.multi_tags : R.string.multi_notes), 19, INK, true);
    title.setGravity(Gravity.CENTER);
    save = ui.button(s(R.string.save), VIOLET, WHITE, v -> submit());
    save.setId(R.id.multi_save);
    back.setMinWidth((int) save.getPaint().measureText(save.getText().toString()) + ui.dp(28));
    header.addView(back);
    ui.fill(header, title, WRAP_CONTENT);
    header.addView(save);
    ui.block(this, header, WRAP_CONTENT);
    ui.gap(this, 14);
    scroll = new ScrollView(host);
    scroll.setVerticalScrollBarEnabled(false);
    ui.weight(this, scroll);
    LinearLayout body = ui.box(true);
    scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
    LinearLayout scope = ui.box(false);
    scope.addView(thumbs(draft.items), WRAP_CONTENT, WRAP_CONTENT);
    LinearLayout counts = ui.box(true);
    counts.setGravity(Gravity.END);
    TextView selected = ui.text(s(R.string.selection_count, draft.items.size()), 14, INK, true);
    selected.setGravity(Gravity.END);
    counts.addView(selected);
    ui.gap(counts, 3);
    effect = ui.text("", 12, VIOLET, false);
    effect.setId(R.id.multi_effect);
    effect.setGravity(Gravity.END);
    effect.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    counts.addView(effect);
    ui.fill(scope, counts, WRAP_CONTENT);
    body.addView(scope);
    ui.gap(body, 18);
    LinearLayout modes = ui.box(false);
    modes.setBackground(ui.round(0xffebeaf3, 15));
    int pad = ui.dp(4);
    modes.setPadding(pad, pad, pad, pad);
    body.addView(modes);
    for (Mode mode :
        draft.tags
            ? new Mode[] {Mode.ADD, Mode.REMOVE, Mode.REPLACE, Mode.OVERWRITE}
            : new Mode[] {Mode.ADD, Mode.OVERWRITE, Mode.CLEAR}) {
      TextView button =
          ui.button(
              s(mode.label),
              0,
              MUTED,
              v -> {
                if (busy || mode == draft.mode) return;
                host.getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(getWindowToken(), 0);
                draft.mode = mode;
                draft.previewUri = null;
                fields();
                scroll.scrollTo(0, 0);
              });
      button.setTextSize(14);
      button.setPadding(0, ui.dp(5), 0, ui.dp(5));
      button.setMinHeight(ui.dp(39));
      buttons.put(mode, button);
      ui.fill(modes, button, WRAP_CONTENT);
    }
    form = ui.box(true);
    body.addView(form);
    thumbnail = photo();
    fields();
    if (draft.tags) {
      if (draft.items.size() <= 80) loadTags(Tags.frequencies(draft.items, false));
      else
        app.reads.execute(
            () -> {
              Map<String, Integer> tags = Tags.frequencies(draft.items, false);
              app.main.post(
                  () -> {
                    if (isAttachedToWindow() && !busy) loadTags(tags);
                  });
            });
    }
  }

  private String s(int id, Object... args) {
    return host.getString(id, args);
  }

  private void loadTags(Map<String, Integer> tags) {
    stats = new ArrayList<>(tags.entrySet());
    showTags();
  }

  private ImageView photo() {
    ImageView image = new ImageView(host);
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    image.setBackground(ui.round(SOFT, 12));
    image.setClipToOutline(true);
    return image;
  }

  private LinearLayout thumbs(List<Sticker> items) {
    LinearLayout row = ui.box(false);
    int width = host.getResources().getConfiguration().screenWidthDp;
    int max = width < 360 || getResources().getConfiguration().fontScale > 1.15f ? 3 : 5;
    int side = ui.dp(Math.max(30, Math.min(48, (width - 175) / max)));
    for (int i = 0; i < Math.min(items.size(), max); i++) {
      FrameLayout tile = new FrameLayout(host);
      ImageView image = photo();
      tile.addView(image, MATCH_PARENT, MATCH_PARENT);
      Pictures.show(image, null, items.get(i).uri, side * 2, false);
      if (i == max - 1 && items.size() > max) {
        TextView more = ui.text(s(R.string.multi_more, items.size() - i), 15, WHITE, true);
        more.setBackground(ui.round(0xaf222039, 12));
        more.setGravity(Gravity.CENTER);
        tile.addView(more, MATCH_PARENT, MATCH_PARENT);
      }
      if (i > 0) ui.gap(row, 5);
      row.addView(tile, side, side);
    }
    return row;
  }

  private LinearLayout line(int title) {
    LinearLayout row = ui.box(false);
    ui.fill(row, ui.text(s(title), 16, INK, true), WRAP_CONTENT);
    return row;
  }

  private LinearLayout tagArea;

  private void fields() {
    requestFocus();
    form.removeAllViews();
    input = null;
    chips.clear();
    Mode mode = draft.mode;
    for (Map.Entry<Mode, TextView> entry : buttons.entrySet()) {
      TextView v = entry.getValue();
      boolean active = entry.getKey() == mode;
      v.setSelected(active);
      v.setTextColor(active ? WHITE : MUTED);
      v.setBackground(ui.round(active ? VIOLET : 0, 12));
    }
    if (draft.tags) {
      tagArea = ui.box(true);
      form.addView(tagArea);
      showTags();
    }
    ui.gap(form, 18);
    if (mode != Mode.REMOVE && mode != Mode.CLEAR) inputField();
    hint = ui.text("", 13, mode == Mode.OVERWRITE || mode == Mode.CLEAR ? WARN : MUTED, false);
    form.addView(hint);
    explain();
    warning = ui.text("", 13, RED, true);
    warning.setPadding(0, ui.dp(7), 0, 0);
    warning.setId(R.id.multi_warning);
    form.addView(warning);
    previewSection = ui.box(true);
    form.addView(previewSection);
    ui.gap(previewSection, 14);
    LinearLayout review = line(R.string.multi_preview);
    review.setMinimumHeight(ui.dp(36));
    prev = arrow(-1);
    next = arrow(1);
    review.addView(prev, ui.dp(44), ui.dp(44));
    page = ui.text("", 13, MUTED, false);
    page.setId(R.id.multi_page);
    page.setGravity(Gravity.CENTER);
    page.setMinWidth(ui.dp(54));
    review.addView(page);
    review.addView(next, ui.dp(44), ui.dp(44));
    previewSection.addView(review);
    ui.gap(previewSection, 6);
    LinearLayout card = ui.box(false);
    int inset = ui.dp(13);
    card.setPadding(inset, inset, inset, inset);
    card.setBackground(ui.round(WHITE, 18));
    int side = ui.dp(getResources().getConfiguration().screenWidthDp < 355 ? 70 : 88);
    if (thumbnail.getParent() instanceof ViewGroup old) old.removeView(thumbnail);
    card.addView(thumbnail, side, side);
    ui.gap(card, 13);
    LinearLayout comparison = ui.box(true);
    ui.fill(card, comparison, WRAP_CONTENT);
    comparison.addView(ui.text(s(R.string.multi_before), 12, MUTED, false));
    ui.gap(comparison, 4);
    before = ui.text("", 14, INK, false);
    before.setId(R.id.multi_before);
    comparison.addView(before);
    ui.gap(comparison, 10);
    comparison.addView(ui.text(s(R.string.multi_after), 12, VIOLET, false));
    ui.gap(comparison, 4);
    after = ui.text("", 14, INK, true);
    after.setId(R.id.multi_after);
    comparison.addView(after);
    previewSection.addView(card);
    ui.gap(previewSection, 12);
    changed();
  }

  private void inputField() {
    Mode mode = draft.mode;
    int label =
        draft.tags
            ? (mode == Mode.REPLACE
                ? R.string.multi_new_tag
                : mode == Mode.ADD ? R.string.multi_add_tags : R.string.multi_same_tags)
            : (mode == Mode.ADD ? R.string.multi_add_note : R.string.multi_same_note);
    LinearLayout heading = line(label);
    limit = ui.text(draft.tags ? s(R.string.multi_sep) : "", 12, MUTED, false);
    heading.addView(limit);
    form.addView(heading);
    ui.gap(form, 10);
    input = ui.input(s(draft.tags ? R.string.tags_hint : R.string.description_hint));
    input.setId(R.id.multi_input);
    input.setContentDescription(s(label));
    input.setSaveEnabled(false);
    input.setFilters(
        new InputFilter[] {new InputFilter.LengthFilter(draft.tags ? TAG_LIMIT : NOTE_LIMIT)});
    input.setSingleLine(false);
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    input.setMaxLines(6);
    input.setMinLines(draft.tags ? 1 : 4);
    input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    input.setGravity(Gravity.TOP | Gravity.START);
    input.setPadding(ui.dp(14), ui.dp(13), ui.dp(10), ui.dp(13));
    input.setText(draft.inputs.getOrDefault(mode, ""));
    input.setSelection(input.length());
    LinearLayout field = ui.box(false);
    field.setBackground(ui.round(WHITE, 16));
    ui.fill(field, input, WRAP_CONTENT);
    if (draft.tags) {
      clear = ui.button("×", 0, MUTED, v -> input.setText(""));
      clear.setContentDescription(s(R.string.multi_clear));
      clear.setTextSize(21);
      clear.setPadding(0, 0, 0, 0);
      field.addView(clear, ui.dp(44), ui.dp(48));
    }
    form.addView(field);
    ui.gap(form, 10);
    ui.change(
        input,
        () -> {
          draft.inputs.put(mode, input.getText().toString());
          changed();
        });
  }

  private void explain() {
    if (draft.tags && draft.mode == Mode.REPLACE) {
      hint.setText(
          draft.source == null
              ? s(R.string.multi_pick_one)
              : s(R.string.multi_replace_hint, draft.source));
      return;
    }
    hint.setText(
        switch (draft.mode) {
          case ADD -> draft.tags ? R.string.multi_add_hint : R.string.multi_note_hint;
          case REMOVE -> R.string.multi_remove_hint;
          case OVERWRITE ->
              draft.tags ? R.string.multi_overwrite_hint : R.string.multi_note_overwrite;
          case CLEAR -> R.string.multi_clear_hint;
          default -> throw new IllegalStateException();
        });
  }

  private void showTags() {
    tagArea.removeAllViews();
    chips.clear();
    ui.gap(tagArea, 18);
    LinearLayout title = line(R.string.multi_existing);
    int help =
        switch (draft.mode) {
          case REMOVE -> R.string.multi_pick_remove;
          case REPLACE -> R.string.multi_pick_one;
          default -> R.string.multi_numbers;
        };
    title.addView(ui.text(s(help), 12, MUTED, false));
    tagArea.addView(title);
    ui.gap(tagArea, 10);
    if (stats.isEmpty()) {
      tagArea.addView(ui.text(s(R.string.multi_no_tags), 14, MUTED, false));
      return;
    }
    TagRows rows = new TagRows();
    for (int i = draft.tagOffset; i < Math.min(stats.size(), draft.tagOffset + TAG_PAGE); i++) {
      Map.Entry<String, Integer> pair = stats.get(i);
      String word = pair.getKey();
      TextView chip =
          ui.chip(s(R.string.multi_chip, word, pair.getValue()), false, v -> choose(word));
      chip.setContentDescription(s(R.string.multi_chip, word, pair.getValue()));
      chip.setPadding(ui.dp(11), ui.dp(6), ui.dp(11), ui.dp(6));
      chip.setMinHeight(ui.dp(35));
      chips.put(Tags.key(word), chip);
      rows.addView(chip, WRAP_CONTENT, WRAP_CONTENT);
    }
    tagArea.addView(rows, MATCH_PARENT, WRAP_CONTENT);
    if (stats.size() > TAG_PAGE) {
      LinearLayout paging = ui.box(false);
      TextView left =
          ui.button(
              s(R.string.previous_page),
              0,
              VIOLET,
              v -> {
                draft.tagOffset -= TAG_PAGE;
                showTags();
              });
      TextView right =
          ui.button(
              s(R.string.next_page),
              0,
              VIOLET,
              v -> {
                draft.tagOffset += TAG_PAGE;
                showTags();
              });
      enabled(left, draft.tagOffset > 0);
      enabled(right, draft.tagOffset + TAG_PAGE < stats.size());
      paging.addView(left);
      TextView number =
          ui.text(
              s(
                  R.string.page_number,
                  1 + draft.tagOffset / TAG_PAGE,
                  (stats.size() + TAG_PAGE - 1) / TAG_PAGE),
              13,
              MUTED,
              false);
      number.setGravity(Gravity.CENTER);
      ui.fill(paging, number, WRAP_CONTENT);
      paging.addView(right);
      tagArea.addView(paging);
    }
    paintChips();
  }

  private void choose(String word) {
    if (busy) return;
    String key = Tags.key(word);
    if (draft.mode == Mode.REMOVE) {
      if (!draft.removing.remove(key)) draft.removing.add(key);
    } else if (draft.mode == Mode.REPLACE) {
      draft.source = word;
      draft.previewUri = null;
      explain();
    } else {
      List<String> words = Tags.split(input.getText().toString());
      if (!words.removeIf(t -> Tags.key(t).equals(key))) words.add(word);
      String value = String.join(" ", words);
      if (value.length() > TAG_LIMIT) {
        ui.toast(s(R.string.multi_tag_limit, TAG_LIMIT));
        return;
      }
      input.setText(value);
      input.setSelection(input.length());
      return;
    }
    changed();
  }

  private void paintChips() {
    if (!draft.tags) return;
    Set<String> selected =
        switch (draft.mode) {
          case REMOVE -> draft.removing;
          case REPLACE ->
              draft.source == null
                  ? Collections.emptySet()
                  : Collections.singleton(Tags.key(draft.source));
          default -> new HashSet<>(Tags.split(Tags.key(draft.inputs.getOrDefault(draft.mode, ""))));
        };
    boolean removing = draft.mode == Mode.REMOVE;
    for (Map.Entry<String, TextView> entry : chips.entrySet()) {
      boolean active = selected.contains(entry.getKey());
      TextView chip = entry.getValue();
      chip.setSelected(active);
      chip.setBackground(ui.round(active ? removing ? RED : VIOLET : TINT, 13));
      chip.setTextColor(active ? WHITE : VIOLET);
    }
  }

  private final class TagRows extends ViewGroup {
    TagRows() {
      super(host);
    }

    @Override
    protected void onMeasure(int w, int h) {
      int width = MeasureSpec.getSize(w);
      for (int i = 0; i < getChildCount(); i++) measureChild(getChildAt(i), w, h);
      setMeasuredDimension(width, arrange(width, false));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
      arrange(right - left, true);
    }

    private int arrange(int width, boolean layout) {
      int x = 0, y = 0, rowHeight = 0, gap = ui.dp(7);
      for (int i = 0; i < getChildCount(); i++) {
        View v = getChildAt(i);
        int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
        if (x > 0 && x + w > width) {
          x = 0;
          y += rowHeight + gap;
          rowHeight = 0;
        }
        if (layout) v.layout(x, y, x + w, y + h);
        x += w + gap;
        rowHeight = Math.max(rowHeight, h);
      }
      return y + rowHeight;
    }
  }

  private ImageButton arrow(int direction) {
    boolean back = direction < 0;
    ImageButton v =
        ui.iconButton(
            back ? R.drawable.ic_back : R.drawable.ic_info_next,
            back ? R.string.multi_prev : R.string.multi_next,
            view -> {
              preview(previewIndex + direction);
            });
    v.setId(back ? R.id.multi_prev : R.id.multi_next);
    v.setColorFilter(VIOLET);
    v.setBackground(ui.round(WHITE, 13));
    return v;
  }

  private void enabled(View view, boolean value) {
    view.setEnabled(value);
    view.setAlpha(value ? 1f : .36f);
  }

  private void changed() {
    if (busy) return;
    if (input != null) {
      if (draft.tags) clear.setVisibility(input.length() > 0 ? VISIBLE : GONE);
      else limit.setText(s(R.string.page_number, input.length(), NOTE_LIMIT));
    }
    paintChips();
    generation++;
    removeCallbacks(compute);
    plan = null;
    enabled(save, false);
    warning.setVisibility(GONE);
    if (draft.items.size() <= 80 || !draft.plan().ready) calculate();
    else {
      effect.setText(R.string.multi_computing);
      hidePreview();
      postDelayed(compute, 100);
    }
  }

  private void calculate() {
    int request = generation;
    BatchEdit.Plan snapshot = draft.plan();
    if (draft.items.size() <= 80 || !snapshot.ready) display(snapshot.calculate(draft.items));
    else
      app.reads.execute(
          () -> {
            snapshot.calculate(draft.items);
            app.main.post(
                () -> {
                  if (request == generation && isAttachedToWindow() && !busy) display(snapshot);
                });
          });
  }

  private void display(BatchEdit.Plan snapshot) {
    plan = snapshot;
    int n = plan.changes.size();
    effect.setText(
        n > 0
            ? s(R.string.multi_affected, n)
            : s(plan.ready ? R.string.multi_unchanged : R.string.multi_pending));
    enabled(save, n > 0);
    if (!plan.skipped.isEmpty()) {
      warning.setTextColor(RED);
      warning.setText(s(R.string.multi_skip, plan.skipped.size()));
      warning.setVisibility(VISIBLE);
    } else if (n == 0 && plan.ready) {
      warning.setTextColor(MUTED);
      warning.setText(
          draft.tags ? R.string.multi_same_tag_values : R.string.multi_same_note_values);
      warning.setVisibility(VISIBLE);
    }
    if (n == 0) {
      draft.previewUri = null;
      hidePreview();
      return;
    }
    // This ordered map is the exact write set. Keep the displayed image if it still changes.
    previews = new ArrayList<>(plan.changes.values());
    BatchEdit.Change current = plan.changes.get(draft.previewUri);
    preview(current == null ? 0 : previews.indexOf(current));
  }

  private void hidePreview() {
    previews = Collections.emptyList();
    previewSection.setVisibility(GONE);
    Pictures.stop(thumbnail);
    before.setText("");
    after.setText("");
    page.setText("");
  }

  private void preview(int index) {
    if (index < 0 || index >= previews.size()) return;
    previewIndex = index;
    BatchEdit.Change change = previews.get(index);
    Sticker item = change.before, result = change.after;
    draft.previewUri = item.uri;
    previewSection.setVisibility(VISIBLE);
    if (!item.uri.toString().equals(thumbnail.getTag()))
      Pictures.show(thumbnail, null, item.uri, ui.dp(180), false);
    int pager = previews.size() > 1 ? VISIBLE : GONE;
    prev.setVisibility(pager);
    page.setVisibility(pager);
    next.setVisibility(pager);
    page.setText(s(R.string.page_number, index + 1, previews.size()));
    enabled(prev, index > 0);
    enabled(next, index + 1 < previews.size());
    if (draft.tags) {
      before.setText(diff(item.tags, result.tags, false));
      after.setText(diff(result.tags, item.tags, true));
    } else {
      before.setText(item.description.isEmpty() ? s(R.string.multi_no_note) : item.description);
      after.setText(result.description.isEmpty() ? s(R.string.multi_no_note) : result.description);
    }
  }

  private CharSequence diff(String words, String other, boolean added) {
    if (words.isEmpty()) return s(R.string.multi_no_tags);
    Set<String> keep = new HashSet<>(Tags.split(Tags.key(other)));
    SpannableStringBuilder out = new SpannableStringBuilder();
    for (String word : Tags.split(words)) {
      if (out.length() > 0) out.append("  ");
      int start = out.length();
      out.append(word);
      if (!keep.contains(Tags.key(word))) {
        out.setSpan(
            new ForegroundColorSpan(added ? VIOLET : RED),
            start,
            out.length(),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(
            added ? new StyleSpan(Typeface.BOLD) : new StrikethroughSpan(),
            start,
            out.length(),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      }
    }
    return out;
  }

  private void submit() {
    if (busy || plan == null || plan.changes.isEmpty() || dialog != null) return;
    BatchEdit.Plan confirmed = plan;
    if (draft.mode != Mode.OVERWRITE && draft.mode != Mode.CLEAR) {
      host.saveBatch(confirmed, false);
      return;
    }
    boolean erase = draft.mode == Mode.CLEAR;
    int title =
        erase
            ? R.plurals.multi_confirm_clear
            : draft.tags ? R.plurals.multi_confirm_tags : R.plurals.multi_confirm_notes;
    LinearLayout body = ui.box(true);
    body.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), ui.dp(6));
    List<Sticker> first = new ArrayList<>();
    for (BatchEdit.Change c : confirmed.changes.values()) first.add(c.before);
    body.addView(thumbs(first));
    ui.gap(body, 14);
    body.addView(ui.text(hint.getText().toString(), 15, INK, false));
    if (!confirmed.skipped.isEmpty()) {
      ui.gap(body, 8);
      body.addView(ui.text(warning.getText().toString(), 13, WARN, false));
    }
    ScrollView content = new ScrollView(host);
    content.addView(body);
    dialog =
        new AlertDialog.Builder(host)
            .setTitle(
                getResources()
                    .getQuantityString(title, confirmed.changes.size(), confirmed.changes.size()))
            .setView(content)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(
                erase ? R.string.multi_ok_clear : R.string.multi_ok_overwrite,
                (d, i) -> {
                  if (isAttachedToWindow() && !busy) host.saveBatch(confirmed, false);
                })
            .create();
    dialog.setOnDismissListener(d -> dialog = null);
    dialog.show();
  }

  void saving() {
    busy = true;
    ++generation;
    removeCallbacks(compute);
    save.setText(R.string.saving);
    enabled(save, false);
    if (input != null) input.setEnabled(false);
    host.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
  }

  @Override
  protected void onDetachedFromWindow() {
    ++generation;
    removeCallbacks(compute);
    if (dialog != null) dialog.dismiss();
    Pictures.stop(thumbnail);
    super.onDetachedFromWindow();
  }
}
