package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Two compact rows in the form. The selection dialog only decodes visible thumbnails. */
final class ImportGrid {
  private final SaveActivity host;
  private final Ui ui;
  final LinearLayout view;
  private final TextView count;
  private final Runnable changed;
  private List<ImportItem> all = Collections.emptyList();
  private final Set<ImportItem> selected = new LinkedHashSet<>();
  private final List<ImageView> images = new ArrayList<>();
  private Dialog dialog;
  private boolean locked;
  private final BatchDraft draft;
  private Dialog large;
  private final List<Tile> tiles = new ArrayList<>();
  private final TextView markAll, clear;
  private List<String> common = Collections.emptyList();

  ImportGrid(SaveActivity activity, BatchDraft draft, Runnable changed) {
    host = activity;
    this.draft = draft;
    this.changed = changed;
    ui = activity.ui;
    view = ui.box(true);
    view.setId(R.id.batch_preview);
    count = ui.button("", Color.TRANSPARENT, MUTED, v -> review(null));
    count.setId(R.id.batch_count);
    count.setPadding(0, 0, 0, 0);
    count.setTextSize(13);
    markAll = action(R.string.multi_all, v -> mark(true));
    clear = action(R.string.batch_unmark, v -> mark(false));
    markAll.setId(R.id.batch_mark_all);
    clear.setId(R.id.batch_unmark);
  }

  private TextView action(int label, View.OnClickListener click) {
    TextView button = ui.button(host.getString(label), 0, VIOLET, click);
    button.setTextSize(13);
    button.setPadding(ui.dp(6), 0, ui.dp(6), 0);
    return button;
  }

  void setCommon(List<String> words) {
    common = words;
  }

  private void mark(boolean yes) {
    if (locked) return;
    draft.labels.marked.clear();
    if (yes) draft.labels.marked.addAll(BatchDraft.eligible(selected));
    refreshMarks();
  }

  void refreshMarks() {
    int total = eligible(), n = draft.labels.marked.size();
    clear.setEnabled(!locked && n > 0);
    clear.setAlpha(clear.isEnabled() ? 1 : .45f);
    markAll.setEnabled(!locked && n < total);
    markAll.setAlpha(markAll.isEnabled() ? 1 : .45f);
    for (Tile tile : tiles) tile.paintMark(draft.labels);
    int skip = selected.size() - total;
    count.setText(
        n > 0
            ? host.getString(R.string.batch_marked, n, total)
            : skip == 0
                ? host.getString(R.string.batch_selected, selected.size())
                : host.getString(R.string.batch_selected_skip, selected.size(), skip));
    host.labelsChanged();
  }

  void set(List<ImportItem> items, int[] excluded) {
    all = items;
    selected.clear();
    selected.addAll(items);
    if (excluded != null)
      for (int i : excluded) if (i >= 0 && i < all.size()) selected.remove(all.get(i));
    if (selected.isEmpty()) selected.addAll(items);
    paint();
  }

  int[] excluded() {
    return java.util.stream.IntStream.range(0, all.size())
        .filter(i -> !selected.contains(all.get(i)))
        .toArray();
  }

  List<ImportItem> selected() {
    return new ArrayList<>(selected);
  }

  int eligible() {
    int n = 0;
    for (ImportItem item : selected) if (item.existing == null) n++;
    return n;
  }

  void setLocked(boolean value) {
    locked = value;
    count.setEnabled(!locked);
    refreshMarks();
  }

  private void paint() {
    for (ImageView v : images) Pictures.stop(v);
    images.clear();
    tiles.clear();
    draft.labels.retain(BatchDraft.eligible(selected));
    if (count.getParent() instanceof LinearLayout old) old.removeAllViews();
    view.removeAllViews();
    List<ImportItem> picked = selected();
    int slots = Math.min(6, picked.size());
    for (int first = 0; first < slots; first += 3) {
      if (first > 0) ui.gap(view, 8);
      LinearLayout row = ui.box(false);
      for (int col = 0; col < 3; col++) {
        int idx = first + col;
        if (col > 0) ui.gap(row, 8);
        if (idx >= slots) {
          ui.fill(row, new Space(host), 0);
          continue;
        }
        ImportItem item = picked.get(idx);
        Tile tile = new Tile();
        int extra = idx == 5 && picked.size() > 6 ? picked.size() - 5 : 0;
        tile.bind(item, idx, extra);
        images.add(tile.photo);
        tile.setOnClickListener(
            v -> {
              if (locked) return;
              if (extra > 0) review(null);
              else if (item.existing == null) {
                draft.labels.toggle(item.uri);
                refreshMarks();
              } else preview(item);
            });
        if (extra == 0) {
          tiles.add(tile);
          tile.setOnLongClickListener(
              v -> {
                preview(item);
                return true;
              });
          if (picked.size() > 1) tile.cross(idx, () -> remove(item));
        }
        ui.fill(row, tile, WRAP_CONTENT);
      }
      ui.block(view, row, WRAP_CONTENT);
    }
    LinearLayout line = ui.box(false);
    ui.fill(line, count, WRAP_CONTENT);
    line.addView(markAll);
    line.addView(clear);
    ui.block(view, line, WRAP_CONTENT);
    refreshMarks();
    changed.run();
  }

  private void remove(ImportItem item) {
    if (locked || selected.size() <= 1) return;
    List<ImportItem> old = selected();
    BatchDraft.Labels previous = draft.labels.copy();
    selected.remove(item);
    paint();
    host.offerUndo(
        () -> {
          if (locked) return;
          selected.clear();
          selected.addAll(old);
          // Undo the removal only. Keep any later changes to the tag selection.
          boolean wasMarked = previous.marked.contains(item.uri);
          previous.marked.clear();
          previous.marked.addAll(draft.labels.marked);
          if (wasMarked) previous.marked.add(item.uri);
          draft.labels = previous;
          paint();
        });
  }

  private Dialog popup(LinearLayout root, int width) {
    Dialog d = new Dialog(host);
    d.requestWindowFeature(Window.FEATURE_NO_TITLE);
    root.setBackground(ui.round(WHITE, 24));
    int pad = ui.dp(14);
    root.setPadding(pad, pad, pad, pad);
    d.setContentView(root);
    d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    d.getWindow().setLayout(ui.dp(width), WRAP_CONTENT);
    return d;
  }

  void preview(ImportItem item) {
    if (locked || large != null) return;
    LinearLayout panel = ui.box(true);
    int width = Math.min(host.getResources().getConfiguration().screenWidthDp - 24, 392);
    Dialog d = popup(panel, width);
    large = d;
    ImageView image = new ImageView(host);
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    image.setContentDescription(host.getString(R.string.preview));
    int height = host.getResources().getConfiguration().screenHeightDp;
    ui.block(panel, image, ui.dp(Math.max(90, Math.min(width - 28, height - 160))));
    image.setOnClickListener(v -> d.dismiss());
    d.setOnDismissListener(
        v -> {
          Pictures.stop(image);
          large = null;
        });
    d.show();
    Pictures.show(image, null, item.uri, 1100, true);
  }

  void review(String tag) {
    if (locked || dialog != null || selected.isEmpty()) return;
    host.clearUndo();
    new Album(tag).show();
  }

  private final class Album extends BaseAdapter {
    final String tag;
    final BatchPanel panel;
    final GridView grid = new GridView(host);
    final List<ImportItem> items = selected();
    final BatchDraft.Labels labels = draft.labels.copy();
    final TextView progress, apply, undo, allButton, none;
    final LinearLayout rail = ui.box(false);
    final Map<ImageView, Boolean> shown = new WeakHashMap<>();

    Album(String tag) {
      this.tag = tag;
      if (tag != null) {
        labels.marked.clear();
        labels.marked.addAll(labels.groups.get(tag));
      }
      panel = new BatchPanel(host, tag == null ? host.getString(R.string.batch_album) : tag, true);
      LinearLayout owner = panel.content;
      LinearLayout controls = ui.box(false);
      progress = ui.text("", 14, MUTED, false);
      ui.fill(controls, progress, WRAP_CONTENT);
      allButton =
          action(
              R.string.multi_all,
              v -> {
                labels.marked.addAll(BatchDraft.eligible(items));
                refresh();
              });
      none =
          action(
              R.string.batch_unmark,
              v -> {
                labels.marked.clear();
                refresh();
              });
      controls.addView(allButton);
      controls.addView(none);
      ui.block(owner, controls, WRAP_CONTENT);
      grid.setId(R.id.batch_all);
      grid.setNumColumns(3);
      grid.setHorizontalSpacing(ui.dp(8));
      grid.setVerticalSpacing(ui.dp(8));
      grid.setSelector(android.R.color.transparent);
      grid.setAdapter(this);
      grid.setOnItemClickListener(
          (p, v, pos, id) -> {
            ImportItem current = items.get(pos);
            if (current.existing == null) {
              labels.toggle(current.uri);
              refresh();
            } else preview(current);
          });
      grid.setOnItemLongClickListener(
          (p, v, pos, id) -> {
            preview(items.get(pos));
            return true;
          });
      ui.weight(owner, grid);
      ui.gap(owner, 10);
      undo = action(R.string.multi_undo, null);
      undo.setVisibility(View.GONE);
      ui.block(owner, undo, WRAP_CONTENT);
      LinearLayout footer = ui.box(false);
      ui.fill(footer, rail, WRAP_CONTENT);
      apply =
          ui.button(
              "",
              VIOLET,
              WHITE,
              v -> {
                if (tag != null) {
                  labels.groups.remove(tag);
                  commit();
                  return;
                }
                Set<Uri> target =
                    labels.marked.isEmpty()
                        ? BatchDraft.eligible(items)
                        : new LinkedHashSet<>(labels.marked);
                BatchPanel.addTags(
                    host,
                    target.size(),
                    common,
                    words -> {
                      labels.add(words, target);
                      labels.marked.clear();
                      refresh();
                    });
              });
      apply.setId(R.id.batch_group_add);
      footer.addView(apply);
      ui.block(owner, footer, WRAP_CONTENT);
      panel.done.setOnClickListener(
          v -> {
            if (tag != null) {
              if (labels.marked.isEmpty()) return;
              labels.groups.put(tag, new LinkedHashSet<>(labels.marked));
            }
            commit();
          });
    }

    void commit() {
      if (locked) return;
      if (tag != null) {
        labels.marked.clear();
        labels.marked.addAll(draft.labels.marked);
      }
      selected.clear();
      selected.addAll(items);
      draft.labels = labels;
      panel.dismiss();
      paint();
    }

    void refresh() {
      Set<Uri> targets = BatchDraft.eligible(items);
      int n = labels.marked.size();
      progress.setText(host.getString(R.string.batch_marked, n, targets.size()));
      none.setEnabled(n > 0);
      allButton.setEnabled(n < targets.size());
      panel.done.setEnabled(tag == null || n > 0);
      panel.done.setAlpha(panel.done.isEnabled() ? 1 : .5f);
      apply.setText(
          tag != null
              ? host.getString(R.string.batch_remove_label)
              : host.getString(R.string.batch_add_n, n == 0 ? targets.size() : n));
      apply.setEnabled(!targets.isEmpty());
      for (int i = 0; i < rail.getChildCount(); i++)
        if (rail.getChildAt(i) instanceof ImageView pic) Pictures.stop(pic);
      rail.removeAllViews();
      int k = 0;
      for (Uri uri : labels.marked) {
        if (++k > 3) break;
        ImageView pic = new ImageView(host);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setBackground(ui.round(WHITE, 8));
        pic.setClipToOutline(true);
        rail.addView(pic, ui.dp(32), ui.dp(32));
        ui.gap(rail, 4);
        Pictures.show(pic, null, uri, 120, false);
      }
      if (n > 3) rail.addView(ui.text("+" + (n - 3), 12, VIOLET, true));
      notifyDataSetChanged();
    }

    void show() {
      dialog = panel;
      panel.setOnDismissListener(
          d -> {
            for (ImageView v : shown.keySet()) Pictures.stop(v);
            for (int i = 0; i < rail.getChildCount(); i++)
              if (rail.getChildAt(i) instanceof ImageView pic) Pictures.stop(pic);
            if (dialog == panel) dialog = null;
          });
      refresh();
      panel.show();
    }

    public int getCount() {
      return items.size();
    }

    public ImportItem getItem(int i) {
      return items.get(i);
    }

    public long getItemId(int i) {
      return i;
    }

    public View getView(int i, View old, ViewGroup parent) {
      Tile tile = old instanceof Tile recycled ? recycled : new Tile();
      ImportItem item = getItem(i);
      tile.bind(item, i, 0);
      tile.paintMark(labels);
      shown.put(tile.photo, true);
      if (tag == null && items.size() > 1)
        tile.cross(
            i,
            () -> {
              int index = items.indexOf(item);
              if (index < 0 || items.size() <= 1) return;
              items.remove(index);
              boolean marked = labels.marked.remove(item.uri);
              undo.setVisibility(View.VISIBLE);
              undo.setText(host.getString(R.string.batch_undo_remove, index + 1));
              undo.setOnClickListener(
                  v -> {
                    items.add(index, item);
                    if (marked) labels.marked.add(item.uri);
                    undo.setVisibility(View.GONE);
                    refresh();
                  });
              refresh();
            });
      return tile;
    }
  }

  void close() {
    if (large != null) large.dismiss();
    if (dialog != null) dialog.dismiss();
    for (ImageView v : images) Pictures.stop(v);
  }

  private final class Tile extends FrameLayout {
    final ImageView photo;
    private final Path bounds = new Path();

    Tile() {
      super(host);
      setBackground(ui.round(WHITE, 15));
      setClipToOutline(true);
      photo = new ImageView(host);
      photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
      addView(photo, MATCH_PARENT, MATCH_PARENT);
    }

    @Override
    protected void onMeasure(int width, int height) {
      super.onMeasure(
          width, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(width), MeasureSpec.EXACTLY));
    }

    // Software canvases do not honor clipToOutline.
    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
      super.onSizeChanged(w, h, oldW, oldH);
      bounds.reset();
      bounds.addRoundRect(0, 0, w, h, ui.dp(15), ui.dp(15), Path.Direction.CW);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
      if (canvas.isHardwareAccelerated()) {
        super.dispatchDraw(canvas);
        return;
      }
      int saved = canvas.save();
      canvas.clipPath(bounds);
      super.dispatchDraw(canvas);
      canvas.restoreToCount(saved);
    }

    LayoutParams corner(int gravity, int w, int h) {
      LayoutParams p = new LayoutParams(w, h, gravity);
      int edge = ui.dp(5);
      p.setMargins(edge, edge, edge, edge);
      return p;
    }

    void badge(String s, boolean top) {
      TextView label = ui.text(s, 10, top ? 0xff795115 : WHITE, true);
      label.setBackground(ui.round(top ? 0xffffedbf : 0xab222039, 6));
      label.setPadding(ui.dp(5), ui.dp(2), ui.dp(5), ui.dp(2));
      addView(
          label,
          corner((top ? Gravity.TOP : Gravity.BOTTOM) | Gravity.START, WRAP_CONTENT, WRAP_CONTENT));
    }

    ImportItem item;
    TextView check, caption;

    void cross(int position, Runnable action) {
      TextView x = ui.text("×", 17, WHITE, true);
      x.setGravity(Gravity.CENTER);
      x.setBackground(ui.round(0x990e0c22, 16));
      FrameLayout area = new FrameLayout(host);
      area.setContentDescription(host.getString(R.string.batch_remove_at, position + 1));
      area.addView(x, corner(Gravity.TOP | Gravity.END, ui.dp(21), ui.dp(21)));
      area.setOnClickListener(
          v -> {
            if (!locked) action.run();
          });
      area.setFocusable(false);
      addView(area, new LayoutParams(ui.dp(42), ui.dp(42), Gravity.TOP | Gravity.END));
    }

    void paintMark(BatchDraft.Labels labels) {
      if (item == null || item.existing != null) return;
      boolean marked = labels.marked.contains(item.uri);
      setSelected(marked);
      var badge = ui.round(marked ? VIOLET : 0x40222039, 12);
      badge.setStroke(ui.dp(2), marked ? VIOLET : WHITE);
      check.setBackground(badge);
      check.setText(marked ? "✓" : "");
      var edge = ui.round(0x105745cd, 15);
      edge.setStroke(ui.dp(3), VIOLET);
      setForeground(marked ? edge : null);
      String value = labels.forImage(item.uri);
      caption.setText(value.isEmpty() && item.gif ? "GIF" : value);
      caption.setVisibility(caption.length() == 0 ? GONE : VISIBLE);
    }

    void bind(ImportItem item, int position, int extra) {
      this.item = item;
      setForeground(null);
      setSelected(false);
      if (getChildCount() > 1) removeViews(1, getChildCount() - 1);
      setContentDescription(host.getString(R.string.batch_at, position + 1));
      if (!item.uri.toString().equals(photo.getTag()))
        Pictures.show(photo, null, item.uri, 360, false);
      if (extra > 0) {
        TextView more = ui.text("+" + extra, 26, WHITE, true);
        more.setGravity(Gravity.CENTER);
        more.setBackgroundColor(0x99222039);
        addView(more, MATCH_PARENT, MATCH_PARENT);
        setContentDescription(host.getString(R.string.batch_more, extra));
      } else {
        if (item.existing == null) {
          check = ui.text("", 13, WHITE, true);
          check.setGravity(Gravity.CENTER);
          addView(check, corner(Gravity.TOP | Gravity.START, ui.dp(22), ui.dp(22)));
          caption = ui.text("", 11, WHITE, true);
          caption.setSingleLine();
          caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
          caption.setBackground(ui.round(0xb5222039, 6));
          caption.setPadding(ui.dp(5), ui.dp(2), ui.dp(5), ui.dp(2));
          addView(caption, corner(Gravity.BOTTOM | Gravity.START, WRAP_CONTENT, WRAP_CONTENT));
        } else if (item.gif) badge("GIF", false);
        if (item.existing != null) {
          badge(host.getString(R.string.batch_badge), true);
          setContentDescription(
              getContentDescription() + " · " + host.getString(R.string.batch_badge));
        }
      }
    }
  }
}
