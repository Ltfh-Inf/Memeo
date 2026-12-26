package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Recycle thumbnails in both the editor and the floating picker. */
final class StickerGrid extends GridView {
  static final int COLUMNS = 3, MAX_ROWS = 4, FAVORITES = 6;
  static final int HOLD_MS = 190;
  private final Ui ui;
  private final BubbleService host;
  private final Adapter adapter = new Adapter();
  private List<Sticker> results = Collections.emptyList();
  private int rowHeight;
  private final int slop;
  private final BooleanSupplier canSend;
  private boolean scrolling, stale;
  private float downX, downY, rawY;
  private Tile pressed;
  private Sticker pending;
  private final Runnable send = this::sendPressed;

  StickerGrid(Context c, BooleanSupplier canSend) {
    super(c);
    this.canSend = canSend;
    ui = new Ui(c);
    host = c instanceof BubbleService ? (BubbleService) c : null;
    slop = ViewConfiguration.get(c).getScaledTouchSlop();
    setNumColumns(
        host == null
            ? Math.max(3, getResources().getConfiguration().screenWidthDp / 123)
            : COLUMNS);
    setHorizontalSpacing(ui.dp(7));
    setVerticalSpacing(ui.dp(7));
    setVerticalScrollBarEnabled(host != null);
    setAdapter(adapter);
    if (host != null) {
      setSelector(new ColorDrawable(Color.TRANSPARENT));
      setOnScrollListener(
          new OnScrollListener() {
            public void onScroll(AbsListView view, int first, int visible, int count) {}

            public void onScrollStateChanged(AbsListView view, int state) {
              scrolling = state != SCROLL_STATE_IDLE;
              if (scrolling) cancelPress();
            }
          });
    }
  }

  void setItems(List<Sticker> list, boolean reset) {
    cancelPress();
    results = list;
    adapter.notifyDataSetChanged();
    if (reset) setSelection(0);
  }

  void setStale(boolean value) {
    stale = value;
    if (value) cancelPress();
  }

  int rows() {
    return Math.min(MAX_ROWS, Math.max(1, (results.size() + COLUMNS - 1) / COLUMNS));
  }

  @Override
  protected void onMeasure(int width, int height) {
    if (host != null && MeasureSpec.getMode(height) == MeasureSpec.EXACTLY) {
      int rows = rows();
      int gaps = (rows - 1) * getVerticalSpacing();
      int available = MeasureSpec.getSize(height);
      int cell = Math.max(ui.dp(40), (available - gaps) / rows);
      if (rowHeight != cell) {
        cancelPress();
        rowHeight = cell;
        for (int i = 0; i < getChildCount(); ++i) getChildAt(i).forceLayout();
      }
      // Leave any rounding remainder outside the viewport so a fifth row cannot peek through.
      height =
          MeasureSpec.makeMeasureSpec(Math.min(available, cell * rows + gaps), MeasureSpec.EXACTLY);
    }
    super.onMeasure(width, height);
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    if (host != null) {
      switch (event.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          cancelPress();
          if (!scrolling && !stale && canSend.getAsBoolean() && event.getPointerCount() == 1) {
            downX = event.getX();
            downY = event.getY();
            rawY = event.getRawY();
            int position = pointToPosition((int) downX, (int) downY);
            if (position >= 0 && position < results.size()) {
              Tile tile = (Tile) getChildAt(position - getFirstVisiblePosition());
              Sticker item = results.get(position);
              boolean scroll = canScrollVertically(1) || canScrollVertically(-1);
              if (tile == null || !tile.shows(item)) {
                if (!scroll) ui.toast("等缩略图载入后再点");
                break;
              }
              pressed = tile;
              pending = item;
              // System drag requires the original finger to still be down. Only defer
              // when the user can actually scroll, and let GridView own every swipe.
              if (scroll) postDelayed(send, HOLD_MS);
              else {
                requestUnbufferedDispatch(event);
                sendPressed();
              }
            }
          }
          break;
        case MotionEvent.ACTION_MOVE:
          if (pending != null
              && (Math.abs(event.getX() - downX) > slop || Math.abs(event.getY() - downY) > slop))
            cancelPress();
          break;
        default:
          cancelPress();
      }
    }
    return super.onTouchEvent(event);
  }

  private void sendPressed() {
    Tile tile = pressed;
    Sticker item = pending;
    cancelPress();
    if (stale
        || scrolling
        || item == null
        || tile == null
        || !tile.isShown()
        || tile.getParent() != this
        || !hasWindowFocus()) return;
    if (tile.shows(item)) host.tap(tile.image, item, rawY);
  }

  private void cancelPress() {
    removeCallbacks(send);
    pressed = null;
    pending = null;
  }

  @Override
  protected void onDetachedFromWindow() {
    cancelPress();
    super.onDetachedFromWindow();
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
      cell.setContentDescription(host == null ? item.tags : "发送 " + item.tags);
      cell.gif.setVisibility("image/gif".equals(item.mime) ? VISIBLE : GONE);
      if (!item.uri.toString().equals(cell.image.getTag()))
        Pictures.show(cell.image, null, item.uri, 340, false);
      return cell;
    }
  }
}
