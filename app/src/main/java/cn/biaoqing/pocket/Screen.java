package cn.biaoqing.pocket;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

abstract class Screen extends Activity {
  Ui ui;
  Pocket pocket;
  Runnable afterGrant;
  private AlertDialog deleteDialog;

  void confirmDelete(Sticker item, Runnable onDeleted) {
    confirmDelete(Collections.singletonList(item), removed -> onDeleted.run());
  }

  void confirmDelete(List<Sticker> items, Consumer<List<Sticker>> onDeleted) {
    if (items.isEmpty() || deleteDialog != null || isFinishing() || isDestroyed()) return;
    int count = items.size();
    LinearLayout body = ui.box(true);
    body.setPadding(ui.dp(24), ui.dp(14), ui.dp(24), ui.dp(6));
    ImageView preview;
    if (count == 1) {
      Sticker item = items.get(0);
      preview = new ImageView(this);
      preview.setId(R.id.delete_preview);
      preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
      preview.setClipToOutline(true);
      preview.setBackground(ui.round(Ui.BG, 16));
      preview.setContentDescription(item.tags.isEmpty() ? item.description : item.tags);
      ui.block(body, preview, ui.dp(118));
    } else {
      preview = null;
      StickerGrid review = new StickerGrid(this);
      review.setId(R.id.delete_preview);
      review.review(items);
      ui.block(body, review, ViewGroup.LayoutParams.WRAP_CONTENT);
      if (review.canScrollReview()) {
        ui.gap(body, 8);
        body.addView(ui.text(getString(R.string.review_more), 13, Ui.MUTED, false));
      }
    }
    ui.gap(body, 14);
    String notice =
        count == 1
            ? getString(R.string.delete_notice)
            : getString(R.string.delete_many_notice, count);
    body.addView(ui.text(notice, 15, Ui.INK, false));
    ScrollView content = new ScrollView(this);
    content.addView(body);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(
                count == 1
                    ? getString(R.string.delete_title)
                    : getString(R.string.delete_many_title, count))
            .setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.confirm_delete, null)
            .create();
    deleteDialog = dialog;
    dialog.setOnDismissListener(
        d -> {
          if (preview != null) Pictures.stop(preview);
          deleteDialog = null;
        });
    dialog.show();
    if (preview != null) Pictures.show(preview, null, items.get(0).uri, 360, false);
    Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
    confirm.setTextColor(0xffba3044);
    confirm.setOnClickListener(v -> withAlbum(() -> delete(dialog, items, onDeleted)));
  }

  private void delete(AlertDialog dialog, List<Sticker> items, Consumer<List<Sticker>> onDeleted) {
    Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
    if (!dialog.isShowing() || !confirm.isEnabled() || isFinishing() || isDestroyed()) return;
    confirm.setEnabled(false);
    confirm.setText(R.string.deleting);
    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
    dialog.setCancelable(false);
    pocket.writes.execute(
        () -> {
          List<Sticker> removed = new ArrayList<>();
          Catalog.DeleteResult result = Catalog.DeleteResult.FAILED;
          long nextProgress = SystemClock.uptimeMillis() + 250;
          for (int i = 0; i < items.size(); i++) {
            Sticker item = items.get(i);
            try {
              result = pocket.catalog.delete(item);
            } catch (java.io.IOException | RuntimeException e) {
              result = Catalog.DeleteResult.FAILED;
            }
            if (result == Catalog.DeleteResult.DELETED) removed.add(item);
            if (i + 1 < items.size() && SystemClock.uptimeMillis() >= nextProgress) {
              int current = i + 2;
              pocket.main.post(
                  () -> {
                    if (dialog.isShowing())
                      confirm.setText(getString(R.string.delete_progress, current, items.size()));
                  });
              nextProgress = SystemClock.uptimeMillis() + 250;
            }
          }
          Catalog.DeleteResult outcome = result;
          pocket.changed();
          pocket.main.post(
              () -> {
                if (isFinishing() || isDestroyed()) return;
                dialog.dismiss();
                ui.toast(deleteMessage(items.size(), removed.size(), outcome));
                if (!removed.isEmpty()) onDeleted.accept(removed);
              });
        });
  }

  private String deleteMessage(int total, int removed, Catalog.DeleteResult outcome) {
    if (total > 1) {
      return removed == total
          ? getString(R.string.deleted_many, removed)
          : getString(R.string.delete_partial, removed, total - removed);
    }
    int message =
        switch (outcome) {
          case DELETED -> R.string.deleted;
          case CHANGED -> R.string.delete_changed;
          case OUTSIDE_ALBUM -> R.string.delete_outside;
          case FAILED -> R.string.delete_failed;
        };
    return getString(message);
  }

  @Override
  protected void onDestroy() {
    if (deleteDialog != null) deleteDialog.dismiss();
    super.onDestroy();
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    ui = new Ui(this);
    pocket = Pocket.get(this);
  }

  void withAlbum(Runnable next) {
    if (Build.VERSION.SDK_INT >= 29
        || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            == PackageManager.PERMISSION_GRANTED) next.run();
    else {
      afterGrant = next;
      requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, 98);
    }
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(code, permissions, grants);
    if (code == 98 && afterGrant != null) {
      Runnable job = afterGrant;
      afterGrant = null;
      if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) job.run();
      else ui.toast(getString(R.string.album_permission));
    }
  }
}
