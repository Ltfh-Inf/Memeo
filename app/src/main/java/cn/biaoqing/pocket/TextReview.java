package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.AlertDialog;
import android.app.Dialog;
import android.net.Uri;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Edit the per-photo descriptions in the import draft without touching the gallery. */
final class TextReview {
  private final SaveActivity host;
  private final Ui ui;
  private final List<ImportItem> items;
  private final Map<Uri, TextScan.Result> results;
  private Dialog list, editor;

  TextReview(SaveActivity host, List<ImportItem> items, Map<Uri, TextScan.Result> results) {
    this.host = host;
    ui = host.ui;
    items.removeIf(item -> item.existing != null);
    this.items = items;
    this.results = results;
  }

  void show() {
    list = new Dialog(host);
    list.requestWindowFeature(Window.FEATURE_NO_TITLE);
    LinearLayout panel = ui.box(true);
    panel.setBackground(ui.round(WHITE, 24));
    panel.setPadding(ui.dp(16), ui.dp(18), ui.dp(16), ui.dp(12));
    panel.addView(ui.text(host.getString(R.string.ocr_results), 18, INK, true));
    ui.gap(panel, 5);
    panel.addView(ui.text(host.getString(R.string.ocr_edit_hint), 13, MUTED, false));
    ui.gap(panel, 10);
    ListView rows = new ListView(host);
    rows.setId(R.id.ocr_results_list);
    BaseAdapter adapter =
        new BaseAdapter() {
          public int getCount() {
            return items.size();
          }

          public ImportItem getItem(int index) {
            return items.get(index);
          }

          public long getItemId(int index) {
            return index;
          }

          public View getView(int index, View old, ViewGroup parent) {
            LinearLayout row = old instanceof LinearLayout reuse ? reuse : ui.box(false);
            if (old == null) {
              row.setPadding(0, ui.dp(8), 0, ui.dp(8));
              ImageView photo = new ImageView(host);
              photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
              photo.setBackground(ui.round(BG, 10));
              photo.setClipToOutline(true);
              row.addView(photo, ui.dp(54), ui.dp(54));
              ui.gap(row, 12);
              TextView label = ui.text("", 15, INK, false);
              label.setMaxLines(3);
              label.setEllipsize(TextUtils.TruncateAt.END);
              ui.fill(row, label, WRAP_CONTENT);
              ui.gap(row, 8);
              row.addView(ui.text("›", 22, VIOLET, false));
            }
            Uri source = getItem(index).uri;
            Pictures.show((ImageView) row.getChildAt(0), null, source, 256, false);
            TextView label = (TextView) row.getChildAt(2);
            TextScan.Result result = results.get(source);
            String text = result == null ? "" : result.text;
            label.setTextColor(text.isEmpty() ? MUTED : INK);
            if (!text.isEmpty()) label.setText(text);
            else
              label.setText(
                  result == null || result.digest == null
                      ? R.string.ocr_failed
                      : R.string.ocr_empty);
            return row;
          }
        };
    rows.setAdapter(adapter);
    rows.setOnItemClickListener((p, row, index, id) -> edit(items.get(index), adapter));
    int height = host.getResources().getConfiguration().screenHeightDp;
    int width = host.getResources().getConfiguration().screenWidthDp;
    panel.addView(
        rows,
        new LinearLayout.LayoutParams(
            MATCH_PARENT, ui.dp(Math.min(74 * items.size(), Math.max(96, height * 55 / 100))), 1));
    ui.gap(panel, 10);
    ui.block(
        panel,
        ui.button(host.getString(R.string.batch_done), TINT, VIOLET, v -> list.dismiss()),
        WRAP_CONTENT);
    list.setContentView(panel);
    list.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    list.getWindow().setLayout(ui.dp(Math.min(width - 24, 420)), WRAP_CONTENT);
    list.show();
  }

  private void edit(ImportItem item, BaseAdapter adapter) {
    TextScan.Result result =
        results.computeIfAbsent(item.uri, key -> new TextScan.Result(null, ""));
    EditText input = ui.input(host.getString(R.string.description_hint));
    input.setId(R.id.ocr_edit);
    input.setSingleLine(false);
    input.setMinLines(2);
    input.setMaxLines(6);
    input.setGravity(Gravity.START | Gravity.TOP);
    input.setText(result.text);
    input.setSelection(input.length());
    LinearLayout body = ui.box(true);
    body.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);
    ui.block(body, input, WRAP_CONTENT);
    editor =
        new AlertDialog.Builder(host)
            .setTitle(R.string.description)
            .setView(body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(
                R.string.batch_done,
                (d, which) -> {
                  result.text = Tags.cleanDescription(input.getText().toString());
                  adapter.notifyDataSetChanged();
                })
            .show();
  }

  void close() {
    if (editor != null) editor.dismiss();
    if (list != null) list.dismiss();
  }
}
