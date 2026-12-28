package cn.biaoqing.pocket;

import android.net.Uri;
import java.io.File;
import java.util.*;
import java.util.concurrent.TimeoutException;

/** One photo at a time. Only text and the identity of the scanned bytes survive between photos. */
final class TextScan {
  interface Reader {
    String read(File file) throws Exception;

    default void close() {}
  }

  static final class Result {
    final String digest;
    String text;

    Result(String digest, String text) {
      this.digest = digest;
      this.text = Tags.cleanDescription(text);
    }
  }

  private final Pocket app;
  private final ArrayDeque<Uri> queue = new ArrayDeque<>();
  final Map<Uri, Result> results = new HashMap<>();
  private Reader reader;
  private Runnable listener;
  private Uri current;
  private boolean unavailable;

  TextScan(Pocket app) {
    this.app = app;
  }

  void single(Incoming image, Runnable changed) {
    listener = changed;
    start(Uri.EMPTY, image);
  }

  // Called on the main thread whenever selection, shared description or import mode changes.
  void select(List<ImportItem> items, Runnable changed) {
    listener = changed;
    queue.clear();
    for (ImportItem item : items) {
      if (item.existing == null && !results.containsKey(item.uri) && !item.uri.equals(current))
        queue.add(item.uri);
    }
    advance();
  }

  int remaining() {
    return queue.size() + (current == null ? 0 : 1);
  }

  boolean unavailable() {
    return unavailable;
  }

  void stop() {
    listener = null;
    queue.clear();
    if (current == null) release();
  }

  private void release() {
    if (reader != null) {
      reader.close();
      reader = null;
    }
  }

  private void advance() {
    if (current != null) return;
    if (!unavailable && !queue.isEmpty()) start(queue.remove(), null);
    else {
      queue.clear();
      release();
    }
  }

  private void start(Uri uri, Incoming single) {
    current = uri;
    if (reader == null) reader = app.newTextReader.get();
    app.images.execute(
        () -> {
          Result result = null;
          boolean abort = false;
          try {
            if (single != null) result = read(single);
            else
              try (Incoming file = Incoming.open(app, uri)) {
                result = read(file);
              }
          } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            abort = true;
          } catch (TimeoutException
              | LinkageError
              | OutOfMemoryError
              | IllegalStateException broken) {
            // Don't repeat an initialization failure or timeout for every photo in a large import.
            abort = true;
          } catch (Exception ignored) {
            // A single unreadable image must not prevent saving the others.
          }
          Result answer = result == null ? new Result(null, "") : result;
          boolean failed = abort;
          app.main.post(
              () -> {
                results.put(uri, answer);
                current = null;
                unavailable = failed;
                advance();
                if (listener != null) listener.run();
              });
        });
  }

  private Result read(Incoming image) throws Exception {
    return new Result(image.digest, reader.read(image.file));
  }
}
