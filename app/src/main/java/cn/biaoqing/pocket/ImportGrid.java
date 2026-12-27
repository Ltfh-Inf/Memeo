package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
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

  ImportGrid(SaveActivity activity, Runnable changed) {
    host = activity;
    this.changed = changed;
    ui = activity.ui;
    view = ui.box(true);
    view.setId(R.id.batch_preview);
    count = ui.button("", Color.TRANSPARENT, MUTED, v -> review());
    count.setId(R.id.batch_count);
    count.setPadding(0, 0, 0, 0);
    count.setTextSize(14);
  }

  void set(List<ImportItem> items, int[] excluded) {
    all = items;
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

  void lock() {
    locked = true;
    count.setEnabled(false);
  }

  private void paint() {
    for (ImageView v : images) Pictures.stop(v);
    images.clear();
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
              if (extra > 0) review();
              else preview(item);
            });
        if (extra == 0 && picked.size() > 1) {
          TextView cross = ui.text("×", 17, WHITE, true);
          cross.setGravity(Gravity.CENTER);
          cross.setBackground(ui.round(0x990e0c22, 16));
          FrameLayout remove = new FrameLayout(host);
          remove.setContentDescription(host.getString(R.string.batch_remove_at, idx + 1));
          FrameLayout.LayoutParams icon =
              new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.TOP | Gravity.END);
          icon.topMargin = icon.rightMargin = ui.dp(5);
          remove.addView(cross, icon);
          remove.setOnClickListener(v -> remove(item));
          tile.addView(
              remove,
              new FrameLayout.LayoutParams(ui.dp(42), ui.dp(42), Gravity.TOP | Gravity.END));
        }
        ui.fill(row, tile, WRAP_CONTENT);
      }
      ui.block(view, row, WRAP_CONTENT);
    }
    int skip = selected.size() - eligible();
    count.setText(
        skip == 0
            ? host.getString(R.string.batch_selected, selected.size())
            : host.getString(R.string.batch_selected_skip, selected.size(), skip));
    ui.block(view, count, WRAP_CONTENT);
    changed.run();
  }

  private void remove(ImportItem item) {
    if (locked || selected.size() <= 1) return;
    selected.remove(item);
    paint();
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
    d.setOnDismissListener(
        v -> {
          if (dialog == d) dialog = null;
        });
    dialog = d;
    return d;
  }

  private void preview(ImportItem item) {
    if (locked || dialog != null) return;
    LinearLayout panel = ui.box(true);
    int width = Math.min(host.getResources().getConfiguration().screenWidthDp - 24, 392);
    Dialog d = popup(panel, width);
    ImageView image = new ImageView(host);
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    image.setContentDescription(host.getString(R.string.preview));
    int height = host.getResources().getConfiguration().screenHeightDp;
    ui.block(panel, image, ui.dp(Math.max(90, Math.min(width - 28, height - 160))));
    ui.gap(panel, 12);
    LinearLayout row = ui.box(false);
    ui.fill(
        row, ui.button(host.getString(R.string.back), SOFT, INK, v -> d.dismiss()), WRAP_CONTENT);
    if (selected.size() > 1) {
      ui.gap(row, 10);
      ui.fill(
          row,
          ui.button(
              host.getString(R.string.batch_remove),
              TINT,
              VIOLET,
              v -> {
                d.dismiss();
                remove(item);
              }),
          WRAP_CONTENT);
    }
    panel.addView(row);
    d.setOnDismissListener(
        v -> {
          Pictures.stop(image);
          if (dialog == d) dialog = null;
        });
    d.show();
    Pictures.show(image, null, item.uri, 1100, true);
  }

  private void review() {
    if (locked || dialog != null || all.isEmpty()) return;
    int width = Math.min(host.getResources().getConfiguration().screenWidthDp - 24, 440);
    int height = host.getResources().getConfiguration().screenHeightDp;
    int cols = width < 320 ? 3 : 4;
    LinearLayout panel = ui.box(true);
    Dialog d = popup(panel, width);
    Set<ImportItem> draft = new HashSet<>(selected);
    TextView title = ui.text(host.getString(R.string.batch_selected, draft.size()), 17, INK, true);
    title.setGravity(Gravity.CENTER);
    ui.block(panel, title, WRAP_CONTENT);
    ui.gap(panel, 14);
    GridView grid = new GridView(host);
    grid.setId(R.id.batch_all);
    grid.setNumColumns(cols);
    grid.setHorizontalSpacing(ui.dp(6));
    grid.setVerticalSpacing(ui.dp(6));
    grid.setSelector(android.R.color.transparent);
    BaseAdapter adapter =
        new BaseAdapter() {
          public int getCount() {
            return all.size();
          }

          public ImportItem getItem(int position) {
            return all.get(position);
          }

          public long getItemId(int position) {
            return position;
          }

          public View getView(int position, View convertView, ViewGroup parent) {
            Tile tile = convertView instanceof Tile recycled ? recycled : new Tile();
            ImportItem item = getItem(position);
            tile.bind(item, position, 0);
            boolean active = draft.contains(item);
            tile.photo.setAlpha(active ? 1f : .4f);
            tile.setSelected(active);
            TextView check = ui.text(active ? "✓" : "", 13, WHITE, true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(ui.round(active ? VIOLET : 0x663b3551, 16));
            tile.addView(check, tile.corner(Gravity.TOP | Gravity.END, ui.dp(20), ui.dp(20)));
            return tile;
          }
        };
    grid.setAdapter(adapter);
    int rows = (all.size() + cols - 1) / cols;
    int wanted = rows * ((width - 28) / cols + 6);
    ui.block(panel, grid, ui.dp(Math.min(wanted, Math.max(90, height - 210))));
    ui.gap(panel, 14);
    LinearLayout actions = ui.box(false);
    ui.fill(
        actions,
        ui.button(host.getString(R.string.cancel), SOFT, INK, v -> d.dismiss()),
        WRAP_CONTENT);
    ui.gap(actions, 10);
    TextView done =
        ui.button(
            host.getString(R.string.batch_done),
            VIOLET,
            WHITE,
            v -> {
              if (draft.isEmpty() || locked) return;
              selected.clear();
              for (ImportItem item : all) if (draft.contains(item)) selected.add(item);
              d.dismiss();
              paint();
            });
    done.setId(R.id.batch_done);
    ui.fill(actions, done, WRAP_CONTENT);
    panel.addView(actions);
    grid.setOnItemClickListener(
        (parent, v, index, id) -> {
          ImportItem item = all.get(index);
          if (!draft.remove(item)) draft.add(item);
          title.setText(host.getString(R.string.batch_selected, draft.size()));
          done.setEnabled(!draft.isEmpty());
          done.setAlpha(draft.isEmpty() ? .45f : 1f);
          adapter.notifyDataSetChanged();
        });
    d.show();
  }

  void close() {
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

    void bind(ImportItem item, int position, int extra) {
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
        if (item.gif) badge("GIF", false);
        if (item.existing != null) {
          badge(host.getString(R.string.batch_badge), true);
          setContentDescription(
              getContentDescription() + " · " + host.getString(R.string.batch_badge));
        }
      }
    }
  }
}
