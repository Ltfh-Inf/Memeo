package cn.biaoqing.pocket;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

abstract class Screen extends Activity {
  private AppLanguage attachedLanguage;

  @Override
  protected void attachBaseContext(Context base) {
    if (Build.VERSION.SDK_INT < 33) {
      attachedLanguage = AppLanguage.selected(base);
      base = attachedLanguage.wrap(base);
    }
    super.attachBaseContext(base);
  }

  @Override
  protected void onStart() {
    super.onStart();
    // Parent activities can be stopped while Settings changes the language.
    if (Build.VERSION.SDK_INT < 33 && attachedLanguage != AppLanguage.selected(this)) recreate();
  }

  Ui ui;
  MediaAccess mediaAccess;
  Pocket pocket;
  Runnable afterGrant;
  private AlertDialog deleteDialog;
  private static final int WRITE_ITEM = 95;
  Consumer<Boolean> writeResult;

  // A moved photo can still belong to its original app. Only ask to modify these
  // exact items; the caller rechecks each file before retrying the operation.
  void requestWrite(List<Uri> items, SecurityException error, Consumer<Boolean> callback) {
    if (isFinishing() || isDestroyed()) return;
    try {
      PendingIntent action;
      if (Build.VERSION.SDK_INT >= 30) {
        action = MediaStore.createWriteRequest(getContentResolver(), items);
      } else if (Build.VERSION.SDK_INT == 29
          && error instanceof RecoverableSecurityException recoverable) {
        action = recoverable.getUserAction().getActionIntent();
      } else {
        callback.accept(false);
        return;
      }
      writeResult = callback;
      startIntentSenderForResult(action.getIntentSender(), WRITE_ITEM, null, 0, 0, 0);
    } catch (RuntimeException | IntentSender.SendIntentException unavailable) {
      writeResult = null;
      callback.accept(false);
    }
  }

  @Override
  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    mediaAccess.onActivityResult(code);
    if (code == WRITE_ITEM && writeResult != null) {
      Consumer<Boolean> done = writeResult;
      writeResult = null;
      done.accept(result == RESULT_OK);
    }
  }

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
            : getResources().getQuantityString(R.plurals.delete_many_notice, count, count);
    body.addView(ui.text(notice, 15, Ui.INK, false));
    ScrollView content = new ScrollView(this);
    content.addView(body);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(
                count == 1
                    ? getString(R.string.delete_title)
                    : getResources().getQuantityString(R.plurals.delete_many_title, count, count))
            .setView(content)
            .setNegativeButton(R.string.cancel, null)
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
    removeItems(dialog, items, onDeleted, items.size(), new ArrayList<>(), true);
  }

  private void removeItems(
      AlertDialog dialog,
      List<Sticker> items,
      Consumer<List<Sticker>> onDeleted,
      int total,
      List<Sticker> removed,
      boolean canAsk) {
    pocket.writes.execute(
        () -> {
          List<Sticker> blocked = new ArrayList<>();
          SecurityException denial = null;
          Catalog.DeleteResult result = Catalog.DeleteResult.FAILED;
          long nextProgress = SystemClock.uptimeMillis() + 250;
          for (int i = 0; i < items.size(); i++) {
            Sticker item = items.get(i);
            try {
              result = pocket.catalog.delete(item);
            } catch (SecurityException e) {
              if (canAsk) {
                blocked.add(item);
                if (denial == null) denial = e;
              }
              result = Catalog.DeleteResult.FAILED;
            } catch (java.io.IOException | RuntimeException e) {
              result = Catalog.DeleteResult.FAILED;
            }
            if (result == Catalog.DeleteResult.DELETED) removed.add(item);
            if (i + 1 < items.size() && SystemClock.uptimeMillis() >= nextProgress) {
              int current = i + 2;
              pocket.main.post(
                  () -> {
                    if (dialog.isShowing())
                      dialog
                          .getButton(AlertDialog.BUTTON_POSITIVE)
                          .setText(getString(R.string.delete_progress, current, items.size()));
                  });
              nextProgress = SystemClock.uptimeMillis() + 250;
            }
          }
          SecurityException error = denial;
          Catalog.DeleteResult outcome = result;
          pocket.main.post(
              () -> {
                if (isFinishing() || isDestroyed()) {
                  pocket.changed();
                  return;
                }
                Runnable done =
                    () -> {
                      pocket.changed();
                      dialog.dismiss();
                      ui.toast(deleteMessage(total, removed.size(), outcome));
                      if (!removed.isEmpty()) onDeleted.accept(removed);
                    };
                if (blocked.isEmpty()) done.run();
                else {
                  List<Uri> ids = new ArrayList<>();
                  for (Sticker item : blocked) ids.add(item.uri);
                  requestWrite(
                      ids,
                      error,
                      allowed -> {
                        if (allowed) removeItems(dialog, blocked, onDeleted, total, removed, false);
                        else done.run();
                      });
                }
              });
        });
  }

  private String deleteMessage(int total, int removed, Catalog.DeleteResult outcome) {
    if (total > 1) {
      return removed == total
          ? getResources().getQuantityString(R.plurals.deleted_many, removed, removed)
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
  protected void onSaveInstanceState(Bundle state) {
    mediaAccess.save(state);
    super.onSaveInstanceState(state);
  }

  @Override
  protected void onDestroy() {
    mediaAccess.close();
    if (deleteDialog != null) deleteDialog.dismiss();
    super.onDestroy();
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    ui = new Ui(this);
    mediaAccess = new MediaAccess(this, state);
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
    mediaAccess.onPermissionsResult(code);
    if (code == 98 && afterGrant != null) {
      Runnable job = afterGrant;
      afterGrant = null;
      if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) job.run();
      else ui.toast(getString(R.string.album_permission));
    }
  }

  final void instructions() {
    new AlertDialog.Builder(this)
        .setTitle(R.string.app_name)
        .setMessage(
            getString(R.string.help_text, getString(R.string.save_to_app), StickerGrid.PAGE_SIZE))
        .setPositiveButton(getString(R.string.got_it), null)
        .show();
  }
}
