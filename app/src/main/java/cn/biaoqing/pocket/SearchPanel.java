package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.*;
import android.database.ContentObserver;
import android.graphics.*;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;

final class SearchPanel extends LinearLayout {
  interface Pick {
    void select(Sticker item);
  }

  private final Ui ui;
  private final Pocket pocket;
  final EditText query;
  final GridView grid;
  final TextView count, empty;
  final LinearLayout chips;
  private final HorizontalScrollView strip;
  private final Adapter adapter = new Adapter();
  private final Pick select, hold;
  private List<Sticker> all = Collections.emptyList(), results = Collections.emptyList();
  private final Set<String> selected = new LinkedHashSet<>();
  private final boolean compact, direct;
  private boolean loaded, observing;
  private int version;
  private final ContentObserver observer;
  private final Runnable changed = this::schedule;
  private final Runnable reload = this::refresh;
  private boolean failed;
  private boolean qqShare;
  private boolean quick;
  private String lastHint;
  private CharSequence usualCount = "";
  private final Runnable clearHint = () -> tapHint(null);

  void tapHint(String hint) {
    removeCallbacks(clearHint);
    lastHint = hint;
    count.setTextColor(hint == null ? MUTED : 0xff94430b);
    count.setText(hint == null ? usualCount : hint);
    if (hint != null) postDelayed(clearHint, 3200L);
  }

  void dismissTyping() {
    if (!quick || !isAttachedToWindow()) return;
    query.clearFocus();
    requestFocus();
    getContext()
        .getSystemService(InputMethodManager.class)
        .hideSoftInputFromWindow(getWindowToken(), 0);
  }

  private final FrameLayout body;
  private final TapPage tapPage;
  private TextView tapMode;

  boolean isQuick() {
    return quick;
  }

  private ImageView armedImage;
  private Sticker armedSticker;
  private float pointerX, pointerY, startX, startY;
  private boolean touching;
  private final int dragSlop;
  private TextView copyMode, qqMode;

  SearchPanel(Context c, boolean compact, boolean direct, Pick select, Pick hold, Runnable close) {
    super(c);
    ui = new Ui(c);
    pocket = Pocket.get(c);
    dragSlop = ViewConfiguration.get(c).getScaledTouchSlop();
    this.compact = compact;
    this.direct = direct;
    if (compact) setFocusableInTouchMode(true);
    this.select = select;
    this.hold = hold;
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
    bar.addView(ui.logo(R.drawable.search), ui.dp(21), ui.dp(21));
    query = ui.input(direct ? "点下面的标签筛选" : "搜标签，如「爱莉 猫猫」");
    query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    query.setOnEditorActionListener(
        (v, code, e) -> {
          c.getSystemService(InputMethodManager.class)
              .hideSoftInputFromWindow(v.getWindowToken(), 0);
          return true;
        });
    if (direct) {
      query.setFocusable(false);
      query.setCursorVisible(false);
      query.setOnClickListener(v -> query.setText(""));
    }
    ui.fill(bar, query, ui.dp(49));
    TextView clear =
        ui.button(
            "×",
            Color.TRANSPARENT,
            MUTED,
            v -> {
              query.setText("");
              if (!direct) type();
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
      head.addView(dismiss);
    }
    addView(head);
    chips = ui.box(false);
    strip = ui.strip(chips);
    ui.block(this, strip, ui.dp(51));
    strip.setVisibility(GONE);
    count = ui.text("读取相册中…", 13, MUTED, false);
    if (compact && !direct) {
      LinearLayout row = ui.box(false);
      ui.fill(row, count, ui.dp(45));
      copyMode = ui.chip("复制", true, v -> mode(copyMode));
      qqMode = ui.chip("QQ 分享", false, v -> mode(qqMode));
      tapMode = ui.chip("点发", false, v -> mode(tapMode));
      tapMode.setContentDescription("点发，按下图片即开始拖放，在当前聊天原地松手");
      for (TextView chip : new TextView[] {copyMode, tapMode, qqMode})
        chip.setPadding(ui.dp(9), 0, ui.dp(9), 0);
      count.setMaxLines(2);
      copyMode.setContentDescription("点图复制图片");
      qqMode.setContentDescription("点图打开 QQ 分享，需选联系人");
      row.addView(copyMode, WRAP_CONTENT, ui.dp(34));
      ui.gap(row, 5);
      row.addView(tapMode, WRAP_CONTENT, ui.dp(34));
      ui.gap(row, 5);
      row.addView(qqMode, WRAP_CONTENT, ui.dp(34));
      addView(row);
    } else ui.block(this, count, ui.dp(33));
    body = new FrameLayout(c);
    grid = new GridView(c);
    grid.setNumColumns(
        compact ? 3 : Math.max(3, getResources().getConfiguration().screenWidthDp / 123));
    grid.setHorizontalSpacing(ui.dp(7));
    grid.setVerticalSpacing(ui.dp(7));
    grid.setVerticalScrollBarEnabled(false);
    grid.setAdapter(adapter);
    grid.setOnItemClickListener(
        (p, v, i, id) -> {
          if (quick) return;
          // Only an explicit selection in this panel can open the QQ contact picker.
          Pick pick =
              qqShare
                  ? s -> {
                    if (Delivery.share(ui, s, Delivery.QQ)) close.run();
                  }
                  : select;
          runAction(adapter.getItem(i), pick);
        });
    grid.setOnItemLongClickListener(
        (p, v, i, id) -> {
          // Keep a stationary long press for preview. Only a deliberate move starts a drag.
          Sticker s = adapter.getItem(i);
          if (touching && getContext() instanceof BubbleService && v instanceof Tile) {
            ImageView image = ((Tile) v).image;
            if (!s.uri.toString().equals(image.getTag()) || image.getDrawable() == null) {
              ui.toast("图片载入中，请稍后再拖");
              return true;
            }
            armedSticker = s;
            armedImage = image;
            startX = pointerX;
            startY = pointerY;
            image.animate().scaleX(.91f).scaleY(.91f).setDuration(80).start();
            return true;
          }
          runAction(s, hold);
          return true;
        });
    empty = ui.text("", 15, MUTED, false);
    empty.setGravity(Gravity.CENTER);
    empty.setLineSpacing(ui.dp(6), 1);
    body.addView(grid);
    body.addView(empty);
    grid.setEmptyView(empty);
    ui.weight(this, body);
    if (compact && !direct && c instanceof BubbleService) {
      BubbleService host = (BubbleService) c;
      tapPage = new TapPage(host);
      tapPage.setVisibility(GONE);
      ui.weight(this, tapPage);
      mode(host.quickMode ? tapMode : copyMode);
    } else tapPage = null;
    ui.change(
        query,
        () -> {
          clear.setVisibility(query.length() > 0 ? VISIBLE : GONE);
          filter(true);
          tint();
        });
  }

  @Override
  protected void onMeasure(int width, int height) {
    // Make room for a row of images on smaller screens when the keyboard is visible.
    boolean hide =
        chips.getChildCount() == 0 || (quick && MeasureSpec.getSize(height) < ui.dp(295));
    strip.setVisibility(hide ? GONE : VISIBLE);
    super.onMeasure(width, height);
  }

  private void disarm() {
    if (armedImage != null) {
      armedImage.animate().cancel();
      armedImage.setScaleX(1f);
      armedImage.setScaleY(1f);
      armedImage = null;
      armedSticker = null;
    }
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    int action = event.getActionMasked();
    pointerX = event.getX();
    pointerY = event.getY();
    if (action == MotionEvent.ACTION_DOWN
        || action == MotionEvent.ACTION_CANCEL
        || action == MotionEvent.ACTION_POINTER_DOWN) {
      disarm();
      touching = action == MotionEvent.ACTION_DOWN;
    }
    if (action == MotionEvent.ACTION_UP) touching = false;
    if (armedImage != null) {
      if (action == MotionEvent.ACTION_MOVE
          && Math.hypot(pointerX - startX, pointerY - startY) < dragSlop) return true;
      if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
        ImageView source = armedImage;
        Sticker item = armedSticker;
        disarm();
        touching = false;
        // Cancel the grid click so a drag never also copies or starts a share.
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        // A GridView relayout may detach or reuse the tile while the finger is down.
        // Only use an image bound to the original URI and still in these results.
        if (!source.isAttachedToWindow() || !item.uri.toString().equals(source.getTag())) {
          ImageView rebound = grid.findViewWithTag(item.uri.toString());
          if (rebound != null && rebound.getDrawable() != null) source = rebound;
        }
        if (!item.uri.toString().equals(source.getTag())
            || results.stream().noneMatch(s -> s.uri.equals(item.uri))) return true;
        if (action == MotionEvent.ACTION_UP) runAction(item, hold);
        else ((BubbleService) getContext()).drag(source, item);
        return true;
      }
    }
    return super.dispatchTouchEvent(event);
  }

  private void mode(TextView selectedMode) {
    disarm();
    quick = selectedMode == tapMode;
    qqShare = selectedMode == qqMode;
    tapHint(null);
    if (quick) dismissTyping();
    if (getContext() instanceof BubbleService) {
      ((BubbleService) getContext()).quickMode = quick;
    }
    for (TextView mode : new TextView[] {copyMode, tapMode, qqMode}) {
      boolean active = selectedMode == mode;
      mode.setSelected(active);
      mode.setTextColor(active ? WHITE : VIOLET);
      mode.setBackground(ui.round(active ? VIOLET : TINT, 15));
    }
    filter(true);
    requestLayout();
  }

  void type() {
    if (!direct) {
      query.requestFocus();
      query.postDelayed(
          () -> {
            if (isAttachedToWindow() && query.hasFocus() && (!quick || query.length() == 0))
              getContext()
                  .getSystemService(InputMethodManager.class)
                  .showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
          },
          130);
    }
  }

  private void runAction(Sticker s, Pick action) {
    pocket.reads.execute(
        () -> {
          boolean ok = pocket.catalog.exists(s);
          pocket.main.post(
              () -> {
                if (!isAttachedToWindow()) return;
                if (ok) action.select(s);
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
    removeCallbacks(clearHint);
    disarm();
    touching = false;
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
    for (String word : words.subList(0, Math.min(words.size(), direct ? 160 : 18))) {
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
    if (!loaded) return;
    results = Tags.filter(all, query.getText().toString());
    String prefix = query.length() > 0 ? "匹配 " : "全部 ";
    StickerKeyboard keyboard = direct ? StickerKeyboard.active() : null;
    boolean accepts =
        keyboard != null && Delivery.acceptsImages(keyboard.getCurrentInputEditorInfo());
    String suffix = "  ·  点图编辑标签，长按分享";
    if (compact && !direct) suffix = qqShare ? "  ·  需选联系人" : "  ·  按住拖出";
    if (quick) suffix = BubbleService.yieldFirst(getContext()) ? "  ·  先让开" : "  ·  立即启动";
    if (direct && getContext() instanceof BubbleService)
      suffix = accepts ? "  ·  点图插入，按住拖出" : "  ·  按住图片拖到聊天框";
    else if (direct) {
      if (accepts) suffix = "  ·  点图尝试插入，长按分享";
      else if (keyboard != null && keyboard.inQQ()) suffix = "  ·  QQ 未声明接收图片，点图预览";
      else suffix = "  ·  点图复制，长按分享";
    }
    usualCount = failed ? "相册不可用" : prefix + results.size() + " 张" + (all.isEmpty() ? "" : suffix);
    if (top || failed || lastHint == null) tapHint(null);
    empty.setText(
        failed
            ? "暂时读不到相册，请检查权限"
            : all.isEmpty()
                ? "还没有表情\n在 QQ 或微信打开一张图\n选择「其他应用打开」→「保存到表情口袋」"
                : "没有匹配的表情\n试试更短的标签，或少输一个词");
    if (tapPage != null) {
      boolean paged = quick && !results.isEmpty();
      body.setVisibility(paged ? GONE : VISIBLE);
      tapPage.setVisibility(paged ? VISIBLE : GONE);
      tapPage.setItems(paged ? results : Collections.emptyList(), top);
    }
    adapter.notifyDataSetChanged();
    if (top) grid.setSelection(0);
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
