package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.view.*;
import android.widget.*;
import java.util.*;

/** Paging keeps scrolling gestures away from the images that start a drag on touch-down. */
final class TapPage extends LinearLayout {
  private final BubbleService host;
  private final Ui ui;
  private final TextView previous, next, number;
  private final LinearLayout second, pager;
  private final Cell[] cells = new Cell[6];
  private final View gutter;
  private List<Sticker> items = Collections.emptyList();
  private int start, capacity = 6;
  private boolean stale;

  TapPage(BubbleService context) {
    super(context);
    host = context;
    ui = new Ui(context);
    setOrientation(VERTICAL);
    ui.weight(this, row(0));
    gutter = new Space(context);
    addView(gutter, MATCH_PARENT, ui.dp(7));
    second = row(3);
    ui.weight(this, second);
    pager = ui.box(false);
    previous = ui.chip("上一页", false, v -> page(-1));
    next = ui.chip("下一页", false, v -> page(1));
    number = ui.text("", 13, MUTED, false);
    number.setGravity(Gravity.CENTER);
    pager.addView(previous, WRAP_CONTENT, ui.dp(36));
    ui.fill(pager, number, MATCH_PARENT);
    pager.addView(next, WRAP_CONTENT, ui.dp(36));
    ui.block(this, pager, ui.dp(47));
  }

  private LinearLayout row(int from) {
    LinearLayout r = ui.box(false);
    for (int j = 0; j < 3; j++) {
      if (j > 0) ui.gap(r, 7);
      cells[from + j] = new Cell();
      ui.fill(r, cells[from + j], MATCH_PARENT);
    }
    return r;
  }

  void setItems(List<Sticker> list, boolean reset) {
    stale = false;
    items = list;
    if (reset) start = 0;
    bind();
  }

  void markStale() {
    stale = true;
  }

  private void page(int delta) {
    start += delta * capacity;
    bind();
  }

  private void bind() {
    start = Math.max(0, Math.min(start, (Math.max(0, items.size() - 1) / capacity) * capacity));
    for (int i = 0; i < cells.length; i++)
      cells[i].bind(i < capacity && start + i < items.size() ? items.get(start + i) : null);
    pager.setVisibility(items.size() > capacity ? VISIBLE : GONE);
    previous.setEnabled(start > 0);
    next.setEnabled(start + capacity < items.size());
    previous.setAlpha(previous.isEnabled() ? 1f : .38f);
    next.setAlpha(next.isEnabled() ? 1f : .38f);
    number.setText(
        (start / capacity + 1) + " / " + Math.max(1, (items.size() + capacity - 1) / capacity));
  }

  @Override
  protected void onMeasure(int width, int height) {
    int size =
        items.size() > 3 && MeasureSpec.getSize(height) >= ui.dp(items.size() > 6 ? 190 : 144)
            ? 6
            : 3;
    if (size != capacity) {
      capacity = size;
      start = (start / capacity) * capacity;
      second.setVisibility(size == 6 ? VISIBLE : GONE);
      gutter.setVisibility(size == 6 ? VISIBLE : GONE);
      bind();
    }
    super.onMeasure(width, height);
  }

  private final class Cell extends FrameLayout {
    final ImageView image;
    final TextView badge;
    Sticker item;

    Cell() {
      super(host);
      setBackground(ui.round(BG, 14));
      setClipToOutline(true);
      image = new ImageView(host);
      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
      addView(image, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
      badge = ui.text("GIF", 10, WHITE, true);
      badge.setPadding(ui.dp(5), ui.dp(2), ui.dp(5), ui.dp(2));
      badge.setBackground(ui.round(0xad201e36, 6));
      FrameLayout.LayoutParams lp =
          new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
      lp.setMargins(ui.dp(5), 0, 0, ui.dp(5));
      addView(badge, lp);
    }

    void bind(Sticker sticker) {
      item = sticker;
      setVisibility(item == null ? INVISIBLE : VISIBLE);
      if (item == null) {
        Pictures.stop(image);
        return;
      }
      setContentDescription("发送 " + item.tags);
      badge.setVisibility("image/gif".equals(item.mime) ? VISIBLE : GONE);
      if (!item.uri.toString().equals(image.getTag()))
        Pictures.show(image, null, item.uri, 340, false);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
      // Calling startDragAndDrop from onClick would be too late: the pointer is already up.
      if (event.getActionMasked() != MotionEvent.ACTION_DOWN
          || event.getPointerCount() != 1
          || item == null) return true;
      if (stale || image.getDrawable() == null || !item.uri.toString().equals(image.getTag())) {
        ui.toast("等缩略图载入后再点");
        return true;
      }
      // Ask Android to deliver any small natural movement promptly for this touch stream only.
      requestUnbufferedDispatch(event);
      host.tap(image, item, event.getRawY());
      return true;
    }
  }
}
