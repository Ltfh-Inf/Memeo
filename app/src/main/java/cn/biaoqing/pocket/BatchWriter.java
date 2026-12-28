package cn.biaoqing.pocket;

import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import cn.biaoqing.pocket.PhotoImport.Policy;
import java.util.*;

/** A serial batch. Pause on a system permission request without replaying completed items. */
final class BatchWriter {
  private final Pocket app;
  final List<ImportItem> items;
  final Policy policy;
  final String tags, note;
  private final Map<Uri, TextScan.Result> descriptions;
  private SaveActivity screen;
  private int next, added, skipped, errors;
  private String pendingDigest;
  private boolean readAsked, readDenied, writeDenied;
  private int writeThrough = -1;
  private boolean complete;
  private Runnable pending;
  boolean awaitingRead, awaitingWrite;

  BatchWriter(
      Pocket app,
      List<ImportItem> selected,
      Policy policy,
      String tags,
      String note,
      Map<Uri, TextScan.Result> descriptions) {
    this.app = app;
    this.items = new ArrayList<>(selected);
    this.policy = policy;
    this.tags = tags;
    this.note = note;
    this.descriptions = descriptions;
  }

  void attach(SaveActivity host) {
    screen = host;
    if (host != null && pending != null) {
      Runnable action = pending;
      pending = null;
      action.run();
    }
  }

  private void deliver(Runnable action) {
    app.main.post(
        () -> {
          if (screen == null) pending = action;
          else if (!screen.isFinishing() && !screen.isDestroyed()) action.run();
        });
  }

  void detach(SaveActivity host) {
    if (screen == host) screen = null;
  }

  void start() {
    app.writes.execute(this::saveRemaining);
  }

  private void saveRemaining() {
    long notifyAt = SystemClock.uptimeMillis() + 150;
    while (next < items.size()) {
      ImportItem selection = items.get(next);
      if (selection.existing != null) {
        skipped++;
      } else {
        PhotoImport plan = selection.destination(policy);
        try {
          if ((readDenied && plan != PhotoImport.COPY)
              || (writeDenied && plan.mode == PhotoImport.Mode.MOVE)) {
            errors++;
          } else {
            // Materialize at most one temporary image, even for hundreds of GIFs.
            try (Incoming incoming = Incoming.open(app, selection.uri)) {
              // The user may have changed the source during the permission prompt.
              if (pendingDigest != null && !pendingDigest.equals(incoming.digest))
                throw new PhotoImport.Changed();
              pendingDigest = incoming.digest;
              TextScan.Result result = descriptions.get(selection.uri);
              if (result != null && result.digest != null && !incoming.digest.equals(result.digest))
                throw new PhotoImport.Changed();
              String description = note.isEmpty() && result != null ? result.text : note;
              if (app.catalog.save(incoming, tags, description, plan)) added++;
              else skipped++;
            }
          }
        } catch (PhotoImport.ReadRequired missing) {
          if (!readAsked) {
            readAsked = true;
            deliver(
                () -> {
                  awaitingRead = true;
                  if (!screen.requestPhotoRead()) {
                    // Already granted but this individual item is unavailable.
                    awaitingRead = false;
                    start();
                  }
                });
            return;
          }
          errors++;
        } catch (SecurityException denied) {
          if (plan.mode == PhotoImport.Mode.MOVE && next > writeThrough && !writeDenied) {
            int limit =
                Build.VERSION.SDK_INT >= 30 ? Math.min(next + 2000, items.size()) : next + 1;
            List<Uri> ids = new ArrayList<>();
            for (int n = next; n < limit; n++) {
              ImportItem item = items.get(n);
              if (item.existing == null && item.plan.mode == PhotoImport.Mode.MOVE)
                ids.add(item.plan.item);
            }
            writeThrough = limit - 1;
            deliver(
                () -> {
                  awaitingWrite = true;
                  screen.requestWrite(ids, denied, this::permissionResult);
                });
            return;
          }
          errors++;
        } catch (Exception unavailable) {
          errors++;
        }
      }
      pendingDigest = null;
      next++;
      if (next < items.size() && SystemClock.uptimeMillis() >= notifyAt) {
        int completed = next;
        app.main.post(
            () -> {
              if (screen != null && !complete) screen.progress(completed, items.size());
            });
        notifyAt = SystemClock.uptimeMillis() + 150;
      }
    }
    if (added > 0) app.changed();
    deliver(
        () -> {
          complete = true;
          screen.finishBatch(added, skipped, errors);
        });
  }

  void permissionResult(boolean granted) {
    if (!awaitingRead && !awaitingWrite) return;
    if (awaitingRead) readDenied = !granted;
    if (awaitingWrite) writeDenied = !granted;
    awaitingRead = awaitingWrite = false;
    start();
  }
}
