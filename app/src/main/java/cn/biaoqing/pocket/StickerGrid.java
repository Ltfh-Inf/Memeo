package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Recycle thumbnails in both the editor and the floating picker. */
final class StickerGrid extends GridView {
  private static final int COLUMNS = 3, ROWS = 3;
  private static final int REVIEW_ROWS = 2;
  static final int PAGER_HEIGHT = 48;
  static final int PAGE_SIZE = COLUMNS * ROWS;
  private static final int GAP = 7;
  final LinearLayout pager;
  private final TextView previous, next, number;
  private int start;
  private final Ui ui;
  private final BubbleService host;
  private final Adapter adapter = new Adapter();
  private List<Sticker> results = Collections.emptyList();
  private Set<Uri> checked = Collections.emptySet();
  private int reviewColumns;
  private int rowHeight;
  private boolean stale;

  private final int slop;
  private float downX, downY;
  private long previewAt;
  private Tile held;
  private Sticker selected;
  private boolean previewing;
  private final Runnable longPress = this::beginPreview;

  StickerGrid(Context c) {
    this(c, null);
  }

  StickerGrid(Context c, BubbleService bubble) {
    super(c);
    ui = new Ui(c);
    slop = ViewConfiguration.get(c).getScaledTouchSlop();
    host = bubble;
    setNumColumns(
        host == null
            ? Math.max(3, getResources().getConfiguration().screenWidthDp / 123)
            : COLUMNS);
    setHorizontalSpacing(ui.dp(GAP));
    setVerticalSpacing(ui.dp(GAP));
    setVerticalScrollBarEnabled(false);
    setAdapter(adapter);
    if (host == null) {
      pager = null;
      previous = next = number = null;
      return;
    }
    setOverScrollMode(OVER_SCROLL_NEVER);
    setSelector(new ColorDrawable(Color.TRANSPARENT));
    pager = ui.box(false);
    previous =
        ui.chip(ui.c.getString(R.string.previous_page), false, v -> showPage(start - PAGE_SIZE));
    next = ui.chip(ui.c.getString(R.string.next_page), false, v -> showPage(start + PAGE_SIZE));
    number = ui.text("", 13, MUTED, false);
    number.setGravity(Gravity.CENTER);
    pager.addView(previous, WRAP_CONTENT, ui.dp(38));
    ui.fill(pager, number, MATCH_PARENT);
    pager.addView(next, WRAP_CONTENT, ui.dp(38));
    pager.setVisibility(GONE);
  }

  void setItems(List<Sticker> list, boolean reset) {
    results = list;
    if (host != null) showPage(reset ? 0 : start);
    else {
      adapter.notifyDataSetChanged();
      if (reset) setSelection(0);
    }
  }

  // This read-only grid reuses the thumbnail loader and recycles even a very large selection.
  void review(List<Sticker> items) {
    reviewColumns = Math.min(items.size(), COLUMNS);
    setNumColumns(reviewColumns);
    setVerticalScrollBarEnabled(true);
    setNestedScrollingEnabled(true);
    setItems(items, true);
  }

  boolean selecting() {
    return !checked.isEmpty();
  }

  boolean canScrollReview() {
    return reviewColumns > 0 && results.size() > reviewColumns * REVIEW_ROWS;
  }

  void showSelection(Set<Uri> selectedUris) {
    checked = selectedUris;
    for (int i = 0; i < getChildCount(); i++) ((Tile) getChildAt(i)).updateMark();
  }

  private void showPage(int first) {
    endGesture();
    int last = Math.max(0, results.size() - 1) / PAGE_SIZE;
    int page = Math.max(0, Math.min(last, first / PAGE_SIZE));
    start = page * PAGE_SIZE;
    pager.setVisibility(last > 0 ? VISIBLE : GONE);
    previous.setEnabled(page > 0);
    next.setEnabled(page < last);
    previous.setAlpha(previous.isEnabled() ? 1f : .38f);
    next.setAlpha(next.isEnabled() ? 1f : .38f);
    number.setText(getResources().getString(R.string.page_number, page + 1, last + 1));
    adapter.notifyDataSetChanged();
    setSelection(0);
  }

  void setStale(boolean value) {
    stale = value;
    if (value) endGesture();
  }

  boolean showsItem(View child, int position, long id) {
    return !stale
        && child instanceof Tile tile
        && position >= 0
        && position < adapter.getCount()
        && adapter.getItemId(position) == id
        && tile.shows(adapter.getItem(position));
  }

  private int visibleRows() {
    // Keep the pager still on a partial last page. A single page only needs occupied rows.
    return Math.min(ROWS, Math.max(1, (results.size() + COLUMNS - 1) / COLUMNS));
  }

  int preferredHeight(int width, int maxHeight, boolean loading) {
    // GridView's measured spacing can be zero before the first thumbnails load.
    int side = (width - (COLUMNS - 1) * ui.dp(GAP)) / COLUMNS;
    // Compute the cell size from a full page, independent of filtering and the IME.
    int limit = (maxHeight - ui.dp(PAGER_HEIGHT) - (ROWS - 1) * getVerticalSpacing()) / ROWS;
    // A tap before the album query completes must anchor to the initial full-page layout.
    int rows = loading ? ROWS : visibleRows();
    int content = rows * Math.max(1, Math.min(side, limit)) + (rows - 1) * getVerticalSpacing();
    if (results.isEmpty()) return Math.max(ui.dp(84), content);
    return content + (results.size() > PAGE_SIZE ? ui.dp(PAGER_HEIGHT) : 0);
  }

  @Override
  protected void onMeasure(int width, int height) {
    if (reviewColumns > 0) {
      int rows = Math.min(REVIEW_ROWS, (results.size() + reviewColumns - 1) / reviewColumns);
      int gap = ui.dp(GAP);
      int side =
          Math.max(1, (MeasureSpec.getSize(width) - gap * (reviewColumns - 1)) / reviewColumns);
      height = MeasureSpec.makeMeasureSpec(rows * side + gap * (rows - 1), MeasureSpec.EXACTLY);
    }
    if (host != null && MeasureSpec.getMode(height) == MeasureSpec.EXACTLY) {
      int rows = visibleRows();
      int gaps = (rows - 1) * getVerticalSpacing();
      int available = MeasureSpec.getSize(height);
      int cell = Math.max(1, (available - gaps) / rows);
      if (rowHeight != cell) {
        rowHeight = cell;
        for (int i = 0; i < getChildCount(); ++i) getChildAt(i).forceLayout();
      }
      height =
          MeasureSpec.makeMeasureSpec(Math.min(available, cell * rows + gaps), MeasureSpec.EXACTLY);
    }
    super.onMeasure(width, height);
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    if (host == null) return super.dispatchTouchEvent(event);
    if (event.getPointerCount() != 1 || stale || !hasWindowFocus()) {
      endGesture();
      return true;
    }
    float x = event.getX(), y = event.getY();
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        endGesture();
        if (!select(x, y)) return true;
        downX = x;
        downY = y;
        requestUnbufferedDispatch(event);
        previewAt = event.getDownTime() + ViewConfiguration.getLongPressTimeout();
        getHandler().postAtTime(longPress, previewAt);
        break;
      case MotionEvent.ACTION_MOVE:
        // If rendering delayed the timer, the event timestamp still protects a held finger.
        if (!previewing && held != null && event.getEventTime() >= previewAt) beginPreview();
        if (previewing) {
          select(x, y);
        } else if (held != null) {
          float dx = x - downX, dy = y - downY;
          if (dx * dx + dy * dy > slop * slop) {
            Tile source = held;
            Sticker item = selected;
            endGesture();
            if (source.getParent() == this && source.shows(item))
              host.tap(source.image, item, event.getRawY());
          }
        }
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
      case MotionEvent.ACTION_POINTER_DOWN:
      case MotionEvent.ACTION_POINTER_UP:
        endGesture();
        break;
    }
    return true;
  }

  private boolean select(float x, float y) {
    int position = pointToPosition((int) x, (int) y);
    if (position < 0 || position >= adapter.getCount()) {
      if (previewing && (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()))
        clearSelectionPreview();
      return false;
    }
    Tile tile = (Tile) getChildAt(position - getFirstVisiblePosition());
    Sticker item = adapter.getItem(position);
    if (tile == null || !tile.shows(item)) {
      if (!previewing) ui.toast(ui.c.getString(R.string.thumbnail_wait));
      return false;
    }
    if (tile == held && item == selected) return true;
    if (held != null) held.setForeground(null);
    held = tile;
    selected = item;
    if (previewing) showSelection();
    return true;
  }

  private void beginPreview() {
    removeCallbacks(longPress);
    if (previewing || held == null) return;
    if (stale || !hasWindowFocus() || held.getParent() != this || !held.shows(selected)) {
      endGesture();
      return;
    }
    // Once previewing, this entire touch stream can only browse, never initiate a drag.
    previewing = true;
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    showSelection();
  }

  private void showSelection() {
    GradientDrawable ring = ui.round(Color.TRANSPARENT, 14);
    ring.setStroke(ui.dp(2), VIOLET);
    held.setForeground(ring);
    host.showPreview(held.image, selected);
  }

  private void clearSelectionPreview() {
    if (held != null) held.setForeground(null);
    if (previewing) host.hidePreview();
    held = null;
    selected = null;
  }

  private void endGesture() {
    removeCallbacks(longPress);
    clearSelectionPreview();
    previewing = false;
  }

  @Override
  public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if (!focused) endGesture();
  }

  @Override
  protected void onDetachedFromWindow() {
    endGesture();
    super.onDetachedFromWindow();
  }

  private final class Tile extends FrameLayout {
    final ImageView image;
    final TextView gif;
    ImageView mark;
    Sticker bound;

    Tile(Context c) {
      super(c);
      setBackground(ui.round(host == null ? WHITE : BG, 14));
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

    boolean shows(Sticker item) {
      return bound == item
          && image.getDrawable() != null
          && item.uri.toString().equals(image.getTag());
    }

    void updateMark() {
      String label = bound.tags.isEmpty() ? bound.description : bound.tags;
      if (host != null) {
        setContentDescription(getContext().getString(R.string.send_image, label));
        return;
      }
      if (!selecting()) {
        if (mark != null) mark.setVisibility(GONE);
        setForeground(null);
        setContentDescription(label);
        return;
      }
      if (mark == null) {
        mark = new ImageView(getContext());
        mark.setId(R.id.selection_mark);
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams pos =
            new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.TOP | Gravity.END);
        pos.setMarginEnd(ui.dp(6));
        pos.topMargin = ui.dp(6);
        addView(mark, pos);
      }
      boolean chosen = checked.contains(bound.uri);
      mark.setVisibility(VISIBLE);
      mark.setImageResource(chosen ? R.drawable.ic_selected : R.drawable.ic_unselected);
      setContentDescription(
          getContext()
              .getString(chosen ? R.string.selected_image : R.string.unselected_image, label));
      if (chosen) {
        GradientDrawable border = ui.round(0x155745cd, 14);
        border.setStroke(ui.dp(3), VIOLET);
        setForeground(border);
      } else setForeground(null);
    }

    @Override
    protected void onMeasure(int w, int h) {
      super.onMeasure(
          w, host == null ? w : MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
    }
  }

  private final class Adapter extends BaseAdapter {
    public int getCount() {
      return host == null ? results.size() : Math.min(PAGE_SIZE, results.size() - start);
    }

    public Sticker getItem(int n) {
      return results.get(start + n);
    }

    public long getItemId(int n) {
      return ContentUris.parseId(getItem(n).uri);
    }

    @Override
    public View getView(int i, View old, ViewGroup parent) {
      Tile cell = old == null ? new Tile(getContext()) : (Tile) old;
      Sticker item = getItem(i);
      cell.bound = item;
      cell.updateMark();
      cell.gif.setVisibility("image/gif".equals(item.mime) ? VISIBLE : GONE);
      if (!item.uri.toString().equals(cell.image.getTag()))
        Pictures.show(cell.image, null, item.uri, 340, false);
      return cell;
    }
  }
}
