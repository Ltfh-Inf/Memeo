package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.*;
import android.database.ContentObserver;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;

final class SearchPanel extends LinearLayout {
  private final Ui ui;
  private final Pocket pocket;
  final EditText query;
  final StickerGrid grid;
  final TextView count, empty;
  final LinearLayout chips;
  private final HorizontalScrollView strip;

  private List<Sticker> all = Collections.emptyList();
  private final Set<String> selected = new LinkedHashSet<>();
  private final boolean compact;
  private boolean loaded, observing;
  private int version;
  private final ContentObserver observer;
  private final Runnable changed = this::schedule;
  private final Runnable reload = this::refresh;
  private boolean failed;
  private final Runnable clearHint = () -> tapHint(null);

  void tapHint(String hint) {
    removeCallbacks(clearHint);
    count.setText(hint);
    count.setVisibility(hint == null ? GONE : VISIBLE);
    if (hint != null) postDelayed(clearHint, 3200L);
  }

  int headerHeight() {
    return getPaddingTop() + ui.dp(49) + ui.dp(51);
  }

  int preferredHeight(int width, int maxHeight) {
    int fixed = headerHeight() + getPaddingBottom();
    return fixed
        + grid.preferredHeight(
            width - getPaddingLeft() - getPaddingRight(), maxHeight - fixed, !loaded);
  }

  void dismissTyping() {
    if (!isAttachedToWindow()) return;
    query.clearFocus();
    requestFocus();
    getContext()
        .getSystemService(InputMethodManager.class)
        .hideSoftInputFromWindow(getWindowToken(), 0);
  }

  SearchPanel(MainActivity activity) {
    this(activity, null, null);
  }

  SearchPanel(Context c, BubbleService host, Runnable close) {
    super(c);
    ui = new Ui(c);
    pocket = Pocket.get(c);
    compact = host != null;
    setFocusableInTouchMode(true);
    setOrientation(VERTICAL);
    observer =
        new ContentObserver(pocket.main) {
          @Override
          public void onChange(boolean self) {
            schedule();
          }
        };
    if (compact) {
      setBackground(ui.round(WHITE, 23));
      setClipToOutline(true);
      setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(9));
    }
    LinearLayout bar = ui.box(false);
    bar.setPadding(ui.dp(11), 0, 0, 0);
    bar.setBackground(ui.round(compact ? SOFT : WHITE, 17));
    bar.addView(ui.logo(R.drawable.ic_meme_search), ui.dp(21), ui.dp(21));
    query = ui.input(ui.c.getString(R.string.search_hint));
    query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    query.setOnEditorActionListener(
        (v, code, e) -> {
          if (compact) dismissTyping();
          else
            c.getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(v.getWindowToken(), 0);
          return true;
        });
    ui.fill(bar, query, ui.dp(49));
    TextView clear =
        ui.button(
            "×",
            Color.TRANSPARENT,
            MUTED,
            v -> {
              query.setText("");
              beginTyping();
            });
    clear.setContentDescription(ui.c.getString(R.string.clear_search));
    clear.setTextSize(22);
    clear.setVisibility(GONE);
    bar.addView(clear, ui.dp(44), ui.dp(44));
    LinearLayout head = ui.box(false);
    ui.fill(head, bar, WRAP_CONTENT);
    if (compact) {
      TextView dismiss =
          ui.button(ui.c.getString(R.string.collapse), Color.TRANSPARENT, VIOLET, v -> close.run());
      dismiss.setPadding(ui.dp(10), 0, ui.dp(2), 0);
      head.addView(dismiss);
      query.setFocusable(false);
      query.setOnFocusChangeListener((v, focused) -> requestLayout());
      OnClickListener type = v -> beginTyping();
      query.setOnClickListener(type);
      bar.setOnClickListener(type);
      setClickable(true);
    }
    addView(head);
    chips = ui.box(false);
    strip = ui.strip(chips);
    count = ui.text("", 13, MUTED, false);
    empty = ui.text(ui.c.getString(R.string.loading_album), 15, MUTED, false);
    empty.setGravity(Gravity.CENTER);
    empty.setLineSpacing(ui.dp(6), 1);
    if (compact) {
      FrameLayout tags = new FrameLayout(c);
      tags.addView(strip);
      count.setBackgroundColor(WHITE);
      count.setTextColor(0xff94430b);
      count.setGravity(Gravity.CENTER);
      count.setVisibility(GONE);
      count.setClickable(true);
      tags.addView(count);
      ui.block(this, tags, ui.dp(51));
    } else {
      ui.block(this, strip, ui.dp(51));
      ui.block(this, count, ui.dp(33));
    }
    grid = new StickerGrid(c, host);
    if (c instanceof MainActivity home) {
      grid.setOnItemClickListener(
          (p, v, i, id) -> {
            if (!home.selecting()) edit((Sticker) grid.getItemAtPosition(i));
            else if (grid.showsItem(v, i, id))
              home.toggleSelection((Sticker) grid.getItemAtPosition(i));
          });
      grid.setOnItemLongClickListener(
          (p, v, i, id) -> {
            if (grid.showsItem(v, i, id)) home.toggleSelection((Sticker) grid.getItemAtPosition(i));
            return true;
          });
    }
    FrameLayout body = new FrameLayout(c);
    body.addView(grid);
    body.addView(empty);
    grid.setEmptyView(empty);
    ui.weight(this, body);
    if (compact) ui.block(this, grid.pager, ui.dp(StickerGrid.PAGER_HEIGHT));
    ui.change(
        query,
        () -> {
          clear.setVisibility(query.length() > 0 ? VISIBLE : GONE);
          filter(true);
          tint();
        });
  }

  private void beginTyping() {
    query.setFocusableInTouchMode(true);
    query.requestFocus();
    query.post(
        () -> {
          if (query.isAttachedToWindow() && query.hasFocus())
            getContext()
                .getSystemService(InputMethodManager.class)
                .showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
        });
  }

  private void edit(Sticker s) {
    pocket.reads.execute(
        () -> {
          boolean ok = pocket.catalog.exists(s);
          pocket.main.post(
              () -> {
                if (!isAttachedToWindow() || grid.selecting()) return;
                if (ok) getContext().startActivity(SaveActivity.editIntent(getContext(), s));
                else {
                  ui.toast(ui.c.getString(R.string.removed_image));
                  refresh();
                }
              });
        });
  }

  private void schedule() {
    ++version;
    grid.setStale(true);
    removeCallbacks(reload);
    postDelayed(reload, 160);
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    pocket.changes.add(changed);
    try {
      pocket
          .getContentResolver()
          .registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer);
      observing = true;
      if (!Catalog.ALBUM.equals(MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
        pocket.getContentResolver().registerContentObserver(Catalog.ALBUM, true, observer);
    } catch (SecurityException ignored) {
    }
    refresh();
  }

  @Override
  protected void onDetachedFromWindow() {
    removeCallbacks(clearHint);
    ++version;
    removeCallbacks(reload);
    pocket.changes.remove(changed);
    if (observing) pocket.getContentResolver().unregisterContentObserver(observer);
    observing = false;
    super.onDetachedFromWindow();
  }

  void refresh() {
    int request = ++version;
    pocket.reads.execute(
        () -> {
          try {
            List<Sticker> list = compact ? pocket.catalog.byUsage() : pocket.catalog.list();
            List<String> common = Tags.common(list, compact);
            pocket.main.post(
                () -> {
                  if (request != version) return;
                  grid.setStale(false);
                  all = list;
                  loaded = true;
                  failed = false;
                  if (getContext() instanceof MainActivity home) home.reconcileSelection(list);
                  buildTags(common);
                  filter(false);
                });
          } catch (RuntimeException e) {
            pocket.main.post(
                () -> {
                  if (request != version) return;
                  failed = true;
                  all = Collections.emptyList();
                  loaded = true;
                  buildTags(Collections.emptyList());
                  filter(false);
                });
          }
        });
  }

  void applyEdits(BatchEdit.Plan plan, boolean reverse) {
    ++version;
    List<Sticker> updated = new ArrayList<>(all.size());
    for (Sticker item : all) {
      BatchEdit.Change change = plan.changes.get(item.uri);
      updated.add(change == null ? item : reverse ? change.before : change.after);
    }
    all = updated;
    filter(false);
  }

  private void buildTags(List<String> words) {
    chips.removeAllViews();
    strip.setVisibility(words.isEmpty() ? GONE : VISIBLE);
    int tagLimit = compact ? 9 : 18;
    for (String word : words.subList(0, Math.min(words.size(), tagLimit))) {
      TextView chip =
          ui.chip(
              word,
              false,
              v -> {
                List<String> parts = Tags.split(query.getText().toString());
                if (!parts.removeIf(s -> Tags.key(s).equals(Tags.key(word)))) parts.add(word);
                query.setText(String.join(" ", parts));
                query.setSelection(query.length());
              });
      chips.addView(chip, WRAP_CONTENT, ui.dp(34));
      ui.gap(chips, 7);
    }
    tint();
  }

  private void tint() {
    selected.clear();
    selected.addAll(Tags.split(Tags.key(query.getText().toString())));
    for (int n = 0; n < chips.getChildCount(); n += 2) {
      TextView chip = (TextView) chips.getChildAt(n);
      boolean active = selected.contains(Tags.key(chip.getText().toString()));
      chip.setTextColor(active ? WHITE : VIOLET);
      chip.setBackground(ui.round(active ? VIOLET : TINT, 15));
    }
  }

  void showSelection(Set<Uri> checked) {
    grid.showSelection(checked);
    if (loaded) updateCount(grid.getCount());
  }

  private void updateCount(int size) {
    if (failed) {
      count.setText(R.string.album_unavailable);
      return;
    }
    boolean filtered = query.length() > 0;
    String total = ui.c.getString(filtered ? R.string.search_results : R.string.all_count, size);
    int hint =
        grid.selecting()
            ? (filtered ? R.string.keeps_selection : R.string.toggle_selection)
            : size == 0 ? 0 : R.string.edit_hint;
    count.setText(
        hint == 0 ? total : ui.c.getString(R.string.count_hint, total, ui.c.getString(hint)));
  }

  private void filter(boolean top) {
    if (!loaded) return;
    String words = query.getText().toString();
    List<Sticker> results = Tags.filter(all, words);
    if (!compact) updateCount(results.size());
    else if (top) tapHint(null);
    empty.setText(
        failed
            ? ui.c.getString(R.string.check_access)
            : all.isEmpty()
                ? ui.c.getString(R.string.empty_library, ui.c.getString(R.string.save_to_app))
                : ui.c.getString(R.string.no_matches));
    grid.setItems(results, top);
    if (getContext() instanceof MainActivity home) home.updateSelectAll();
    if (compact) requestLayout();
  }
}
