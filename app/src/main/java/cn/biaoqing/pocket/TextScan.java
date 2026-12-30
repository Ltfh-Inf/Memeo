package cn.biaoqing.pocket;

import android.net.Uri;
import java.io.File;
import java.util.*;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/** One photo at a time. Only text and the identity of the scanned bytes survive between photos. */
final class TextScan {
  interface Reader {
    String read(File file) throws Exception;

    default void close() {}
  }

  static final class Result {
    final String digest;
    final String text;

    Result(String digest, String text) {
      this.digest = digest;
      this.text = recognizedText(text);
    }
  }

  // Filter once when creating an OCR result. Later edits are the user's own text.
  private static final Pattern KEYCAP = Pattern.compile("[0-9]\uFE0F?\u20E3");

  private static String recognizedText(String raw) {
    String text = KEYCAP.matcher(raw).replaceAll("");
    StringBuilder out = new StringBuilder(text.length());
    char separator = 0;
    boolean afterLetter = false;
    for (int i = 0; i < text.length(); ) {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      int type = Character.getType(cp);
      if (Character.isLetterOrDigit(cp)) {
        if (separator != 0 && out.length() > 0) out.append(separator);
        separator = 0;
        out.appendCodePoint(cp);
        afterLetter = Character.isLetter(cp);
      } else if (afterLetter
          && (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK)
          && !(cp >= 0xFE00 && cp <= 0xFE0F)
          && !(cp >= 0xE0100 && cp <= 0xE01EF)) {
        // Preserve diacritics and vowel signs belonging to a letter.
        out.appendCodePoint(cp);
      } else {
        afterLetter = false;
        if (cp == '\n'
            || cp == '\r'
            || type == Character.LINE_SEPARATOR
            || type == Character.PARAGRAPH_SEPARATOR) separator = '\n';
        else if (separator == 0 && (Character.isWhitespace(cp) || Character.isSpaceChar(cp)))
          separator = ' ';
      }
    }
    return out.toString();
  }

  private final Pocket app;
  private final ArrayDeque<Uri> queue = new ArrayDeque<>();
  final Map<Uri, Result> results = new HashMap<>();
  private Reader reader;
  private String provider, model, singleDigest;
  private boolean decided;
  private volatile boolean fallback;
  private volatile OcrClient request;
  private Incoming closeAfterRead;
  private Runnable listener;
  private Uri current;
  private boolean unavailable;
  private boolean manual;
  private String expectedDigest;

  TextScan(Pocket app) {
    this.app = app;
  }

  // Pin the provider and model for this import. No batch may send before the user chooses.
  boolean needsChoice() {
    return !decided && app.ocr.online();
  }

  void choose(boolean online) {
    if (decided) return;
    decided = true;
    if (online && app.ocr.online()) {
      provider = app.ocr.address();
      model = app.ocr.model();
    } else if (app.ocr.mode() == OcrSettings.Mode.ONLINE && !app.ocr.configured()) fallback = true;
  }

  private boolean online() {
    return provider != null && !fallback;
  }

  boolean sameOnlineService() {
    return provider != null
        && app.ocr.online()
        && provider.equals(app.ocr.address())
        && model.equals(app.ocr.model());
  }

  // A user-requested retry runs on a fresh scanner and never consumes or replaces the batch queue.
  void retry(Uri uri, String digest, boolean allowOnline, Runnable changed) {
    manual = true;
    expectedDigest = digest;
    choose(allowOnline);
    listener = changed;
    start(uri, null);
  }

  boolean fellBack() {
    return fallback;
  }

  boolean matches(Incoming image) {
    return singleDigest == null || singleDigest.equals(image.digest);
  }

  void single(Incoming image, Runnable changed) {
    listener = changed;
    if (image.digest.equals(singleDigest)) return;
    singleDigest = image.digest;
    choose(true);
    start(Uri.EMPTY, image);
  }

  // Refresh only the queue. Never resubmit a completed or in-flight photo.
  void select(List<ImportItem> items, Runnable changed) {
    if (!decided) choose(false);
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

  void detach() {
    listener = null;
    queue.clear();
    if (current == null) release();
  }

  void stop() {
    detach();
    OcrClient active = request;
    if (active != null) active.cancel();
  }

  void closeWhenDone(Incoming image) {
    if (current != null && closeAfterRead == null) closeAfterRead = image;
    else image.close();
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
    request = online() ? app.newOcrClient.get() : null;
    app.images.execute(
        () -> {
          Result result = null;
          boolean abort = false;
          try {
            if (single != null) result = read(single);
            else
              try (Incoming file = Incoming.open(app, uri)) {
                if (expectedDigest != null && !expectedDigest.equals(file.digest))
                  throw new java.io.IOException();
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
                request = null;
                if (closeAfterRead != null) {
                  closeAfterRead.close();
                  closeAfterRead = null;
                }
                current = null;
                unavailable = failed;
                advance();
                if (listener != null) listener.run();
              });
        });
  }

  private Result read(Incoming image) throws Exception {
    if (request != null) {
      try {
        byte[] jpeg = OcrClient.image(app, image.file);
        if (sameOnlineService())
          return new Result(
              image.digest, request.recognize(provider, model, "", "image/jpeg", jpeg));
      } catch (Exception failure) {
        if (manual) throw failure;
        // Do not retry a potentially billable request. Use the local model for the remainder.
      }
      if (manual) throw new java.io.IOException();
      fallback = true;
      // Notify the currently attached editor before the offline model starts its work.
      app.main.post(
          () -> {
            if (listener != null) listener.run();
          });
    }
    if (reader == null) reader = app.newTextReader.get();
    return new Result(image.digest, reader.read(image.file));
  }
}
