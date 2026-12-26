package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Recycle thumbnails in both the editor and the floating picker. */
final class StickerGrid extends GridView {
  static final int COLUMNS = 3, MAX_ROWS = 4, FAVORITES = 6;
  static final int PAGER_HEIGHT = 48;
  private static final int PAGE_SIZE = COLUMNS * MAX_ROWS;
  private static final int GAP = 7;
  static final int MIN_CELL = 40;
  final LinearLayout pager;
  private final TextView previous, next, number;
  private int start, capacity = PAGE_SIZE;
  private final Ui ui;
  private final BubbleService host;
  private final Adapter adapter = new Adapter();
  private List<Sticker> results = Collections.emptyList();
  private int rowHeight;
  private boolean stale;

  StickerGrid(Context c) {
    super(c);
    ui = new Ui(c);
    host = c instanceof BubbleService ? (BubbleService) c : null;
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
    previous = ui.chip("上一页", false, v -> showPage(start - capacity));
    next = ui.chip("下一页", false, v -> showPage(start + capacity));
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

  private void showPage(int first) {
    int last = Math.max(0, results.size() - 1) / capacity;
    int page = Math.max(0, Math.min(last, first / capacity));
    start = page * capacity;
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
  }

  private int preferredRows() {
    return Math.min(MAX_ROWS, Math.max(1, (results.size() + COLUMNS - 1) / COLUMNS));
  }

  int preferredHeight(int side) {
    int rows = preferredRows();
    return ui.dp(rows * side + (rows - 1) * GAP + (results.size() > PAGE_SIZE ? PAGER_HEIGHT : 0));
  }

  // In very short windows reserve room for the buttons and keep every result reachable.
  void fitPages(int space) {
    int gap = ui.dp(GAP);
    int stride = ui.dp(MIN_CELL) + gap;
    int rows = MAX_ROWS;
    if (space < preferredHeight(MIN_CELL)) {
      rows = Math.max(1, Math.min(MAX_ROWS, (space - ui.dp(PAGER_HEIGHT) + gap) / stride));
    }
    if (capacity != rows * COLUMNS) {
      capacity = rows * COLUMNS;
      showPage(start);
    }
  }

  @Override
  protected void onMeasure(int width, int height) {
    if (host != null && MeasureSpec.getMode(height) == MeasureSpec.EXACTLY) {
      // Keep the buttons in place even on a partial last page.
      int rows = Math.min(preferredRows(), capacity / COLUMNS);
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
    // Only the buttons change pages. Hand the original pointer to Android immediately.
    if (event.getActionMasked() != MotionEvent.ACTION_DOWN
        || event.getPointerCount() != 1
        || stale
        || !hasWindowFocus()) return true;
    int position = pointToPosition((int) event.getX(), (int) event.getY());
    if (position < 0 || position >= adapter.getCount()) return true;
    Tile tile = (Tile) getChildAt(position - getFirstVisiblePosition());
    Sticker item = adapter.getItem(position);
    if (tile == null || !tile.shows(item)) {
      ui.toast("等缩略图载入后再点");
      return true;
    }
    requestUnbufferedDispatch(event);
    host.tap(tile.image, item, event.getRawY());
    return true;
  }

  private final class Tile extends FrameLayout {
    final ImageView image;
    final TextView gif;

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
      return image.getDrawable() != null && item.uri.toString().equals(image.getTag());
    }

    @Override
    protected void onMeasure(int w, int h) {
      super.onMeasure(
          w, host == null ? w : MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
    }
  }

  private final class Adapter extends BaseAdapter {
    public int getCount() {
      return host == null ? results.size() : Math.min(capacity, results.size() - start);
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
      cell.setContentDescription(host == null ? item.tags : "发送 " + item.tags);
      cell.gif.setVisibility("image/gif".equals(item.mime) ? VISIBLE : GONE);
      if (!item.uri.toString().equals(cell.image.getTag()))
        Pictures.show(cell.image, null, item.uri, 340, false);
      return cell;
    }
  }
}
