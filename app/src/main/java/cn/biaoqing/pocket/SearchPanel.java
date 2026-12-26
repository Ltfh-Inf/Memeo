package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.animation.ValueAnimator;
import android.content.*;
import android.database.ContentObserver;
import android.graphics.*;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.*;
import android.widget.*;
import androidx.core.view.OneShotPreDrawListener;
import java.util.*;

final class SearchPanel extends LinearLayout {
  private final Ui ui;
  private final Pocket pocket;
  final EditText query;
  final GridView grid;
  final TextView count, empty;
  final LinearLayout chips;
  private final HorizontalScrollView strip;
  private final Adapter adapter = new Adapter();

  private List<Sticker> all = Collections.emptyList(), results = Collections.emptyList();
  private final Set<String> selected = new LinkedHashSet<>();
  private final boolean compact;
  private boolean loaded, observing;
  private int version;
  private final ContentObserver observer;
  private final Runnable changed = this::schedule;
  private final Runnable reload = this::refresh;
  private boolean failed;
  private final TapPage tapPage;
  private final Runnable clearHint = () -> tapHint(null);
  private boolean searchOnly;
  private ValueAnimator reveal;

  void tapHint(String hint) {
    removeCallbacks(clearHint);
    count.setText(hint);
    count.setVisibility(hint == null ? GONE : VISIBLE);
    if (hint != null) postDelayed(clearHint, 3200L);
  }

  boolean searchOnly() {
    return searchOnly;
  }

  boolean canSend() {
    return reveal != null && reveal.getAnimatedFraction() >= 1f;
  }

  int preferredHeight() {
    if (results.isEmpty()) return ui.dp(245);
    int columnsWidth = Math.min(440, getResources().getConfiguration().screenWidthDp - 24);
    int side = Math.min(126, Math.max(85, (columnsWidth - 38) / 3));
    int rows = results.size() > 3 ? 2 : 1;
    return ui.dp(119 + side * rows + (rows - 1) * 7 + (results.size() > 6 ? 47 : 0));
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
    this(activity, null);
  }

  SearchPanel(Context c, Runnable close) {
    super(c);
    ui = new Ui(c);
    pocket = Pocket.get(c);
    compact = c instanceof BubbleService;
    searchOnly = compact;
    if (compact) setFocusableInTouchMode(true);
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
    bar.setBackground(ui.round(WHITE, 17));
    bar.addView(ui.logo(R.drawable.search), ui.dp(21), ui.dp(21));
    query = ui.input("搜标签，如「爱莉 猫猫」");
    query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    query.setOnEditorActionListener(
        (v, code, e) -> {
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
              query.requestFocus();
              c.getSystemService(InputMethodManager.class)
                  .showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
            });
    clear.setContentDescription("清空搜索");
    clear.setTextSize(22);
    clear.setVisibility(GONE);
    bar.addView(clear, ui.dp(44), ui.dp(44));
    LinearLayout head = ui.box(false);
    ui.fill(head, bar, WRAP_CONTENT);
    if (compact) {
      TextView dismiss = ui.button("收起", Color.TRANSPARENT, VIOLET, v -> close.run());
      dismiss.setPadding(ui.dp(10), 0, ui.dp(2), 0);
      dismiss.setVisibility(GONE);
      head.addView(dismiss);
      // Only a deliberate tap can focus the field when the overlay gains window focus.
      query.setFocusable(false);
      OnClickListener open =
          v -> {
            if (!searchOnly) return;
            searchOnly = false;
            dismiss.setVisibility(VISIBLE);
            bar.setBackground(ui.round(SOFT, 17));
            openResults();
          };
      query.setOnClickListener(open);
      setOnClickListener(open);
    }
    addView(head);
    chips = ui.box(false);
    strip = ui.strip(chips);
    count = ui.text("", 13, MUTED, false);
    empty = ui.text("正在读取相册…", 15, MUTED, false);
    empty.setGravity(Gravity.CENTER);
    empty.setLineSpacing(ui.dp(6), 1);
    if (compact) {
      empty.setVisibility(GONE);
      FrameLayout tags = new FrameLayout(c);
      tags.setVisibility(GONE);
      tags.addView(strip);
      count.setBackgroundColor(WHITE);
      count.setTextColor(0xff94430b);
      count.setGravity(Gravity.CENTER);
      count.setVisibility(GONE);
      count.setClickable(true);
      tags.addView(count);
      ui.block(this, tags, ui.dp(51));
      grid = null;
      tapPage = new TapPage((BubbleService) c);
      tapPage.setVisibility(GONE);
      ui.weight(this, tapPage);
      ui.weight(this, empty);
    } else {
      tapPage = null;
      ui.block(this, strip, ui.dp(51));
      ui.block(this, count, ui.dp(33));
      grid = new GridView(c);
      grid.setNumColumns(Math.max(3, getResources().getConfiguration().screenWidthDp / 123));
      grid.setHorizontalSpacing(ui.dp(7));
      grid.setVerticalSpacing(ui.dp(7));
      grid.setVerticalScrollBarEnabled(false);
      grid.setAdapter(adapter);
      grid.setOnItemClickListener((p, v, i, id) -> edit(adapter.getItem(i)));
      FrameLayout body = new FrameLayout(c);
      body.addView(grid);
      body.addView(empty);
      grid.setEmptyView(empty);
      ui.weight(this, body);
    }
    ui.change(
        query,
        () -> {
          clear.setVisibility(query.length() > 0 ? VISIBLE : GONE);
          filter(true);
          tint();
        });
  }

  private void openResults() {
    int startTop = getTop(), startHeight = getHeight();
    if (loaded) filter(true);
    else empty.setVisibility(VISIBLE);
    // Lay out at the final size once. Clipping avoids repaging while the keyboard slides in.
    reveal = ValueAnimator.ofFloat(0f, 1f);
    reveal.setDuration(210);
    reveal.setInterpolator(new DecelerateInterpolator());
    reveal.addUpdateListener(
        a -> {
          float progress = a.getAnimatedFraction();
          setTranslationY((startTop - getTop()) * (1f - progress));
          int bottom = startHeight + Math.round((getHeight() - startHeight) * progress);
          setClipBounds(progress < 1f ? new Rect(0, 0, getWidth(), bottom) : null);
        });
    OneShotPreDrawListener.add(this, reveal::start);
    requestLayout();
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

  @Override
  protected void onMeasure(int width, int height) {
    if (compact && !searchOnly) {
      // Collapse the tag strip on very short layouts. Inline errors replace the strip.
      View row = (View) strip.getParent();
      boolean small = MeasureSpec.getSize(height) < ui.dp(200);
      row.getLayoutParams().height = ui.dp(small ? 29 : 51);
      row.setVisibility(small && count.getVisibility() != VISIBLE ? GONE : VISIBLE);
    }
    super.onMeasure(width, height);
  }

  private void edit(Sticker s) {
    pocket.reads.execute(
        () -> {
          boolean ok = pocket.catalog.exists(s);
          pocket.main.post(
              () -> {
                if (!isAttachedToWindow()) return;
                if (ok) getContext().startActivity(SaveActivity.editIntent(getContext(), s));
                else {
                  ui.toast("这张图片已移除");
                  refresh();
                }
              });
        });
  }

  private void schedule() {
    if (tapPage != null) tapPage.markStale();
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
    if (reveal != null) reveal.cancel();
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
            List<Sticker> list = pocket.catalog.list();
            List<String> common = Tags.common(list);
            pocket.main.post(
                () -> {
                  if (request != version) return;
                  all = list;
                  loaded = true;
                  failed = false;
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

  private void buildTags(List<String> words) {
    chips.removeAllViews();
    strip.setVisibility(words.isEmpty() ? GONE : VISIBLE);
    for (String word : words.subList(0, Math.min(words.size(), 18))) {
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

  private void filter(boolean top) {
    if (!loaded || searchOnly) return;
    results = Tags.filter(all, query.getText().toString());
    String prefix = query.length() > 0 ? "匹配 " : "全部 ";
    if (!compact)
      count.setText(
          failed ? "相册不可用" : prefix + results.size() + " 张" + (all.isEmpty() ? "" : "  ·  点图编辑标签"));
    else if (top) tapHint(null);
    empty.setText(
        failed
            ? "暂时读不到相册，请检查权限"
            : all.isEmpty()
                ? "还没有表情\n在 QQ 或微信打开一张图\n选择「其他应用打开」→「保存到表情口袋」"
                : "没有匹配的表情\n试试更短的标签，或少输一个词");
    if (compact) {
      boolean any = !results.isEmpty();
      empty.setVisibility(any ? GONE : VISIBLE);
      tapPage.setVisibility(any ? VISIBLE : GONE);
      tapPage.setItems(results, top);
      requestLayout();
    } else {
      adapter.notifyDataSetChanged();
      if (top) grid.setSelection(0);
    }
  }

  private final class Tile extends FrameLayout {
    final ImageView image;
    final TextView gif;

    Tile(Context c) {
      super(c);
      setBackground(ui.round(WHITE, 14));
      setClipToOutline(true);
      image = new ImageView(c);
      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
      addView(image, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
      gif = ui.text("GIF", 10, WHITE, true);
      gif.setBackground(ui.round(0xad201e36, 6));
      gif.setPadding(ui.dp(5), ui.dp(2), ui.dp(5), ui.dp(2));
      FrameLayout.LayoutParams pos =
          new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
      pos.setMargins(ui.dp(5), 0, 0, ui.dp(5));
      addView(gif, pos);
    }

    @Override
    protected void onMeasure(int w, int h) {
      super.onMeasure(w, w);
    }
  }

  private final class Adapter extends BaseAdapter {
    public int getCount() {
      return results.size();
    }

    public Sticker getItem(int n) {
      return results.get(n);
    }

    public long getItemId(int n) {
      return ContentUris.parseId(getItem(n).uri);
    }

    @Override
    public View getView(int i, View old, ViewGroup parent) {
      Tile cell = old == null ? new Tile(getContext()) : (Tile) old;
      Sticker item = getItem(i);
      cell.setContentDescription(item.tags);
      cell.gif.setVisibility("image/gif".equals(item.mime) ? VISIBLE : GONE);
      if (!item.uri.toString().equals(cell.image.getTag()))
        Pictures.show(cell.image, null, item.uri, 340, false);
      return cell;
    }
  }
}
