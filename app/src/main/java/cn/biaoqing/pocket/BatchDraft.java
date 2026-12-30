package cn.biaoqing.pocket;

import android.net.Uri;
import java.util.*;

/** One import, retained across rotations. No Activity or bitmap references. */
final class BatchDraft {
  TextScan scan;
  final Map<Uri, OcrRetry.State> retries = new HashMap<>();
  final Map<Uri, String> edits = new HashMap<>();
  Labels labels = new Labels();
  boolean recognize, useOnline;
  private TextScan other;

  BatchDraft(Pocket app) {
    scan = new TextScan(app);
    recognize = app.ocr.mode() != OcrSettings.Mode.OFF;
    useOnline = app.ocr.online();
  }

  // Keep each engine's results so switching back cannot replay completed billable requests.
  void changeMode(Pocket app, boolean online) {
    if (useOnline == online) return;
    scan.stop();
    TextScan previous = scan;
    scan = other == null ? new TextScan(app) : other;
    other = previous;
    useOnline = online;
  }

  String expectedDigest(Uri uri) {
    TextScan.Result r = scan.results.get(uri);
    if ((r == null || r.digest == null) && other != null) r = other.results.get(uri);
    if (r != null && r.digest != null) return r.digest;
    OcrRetry.State retry = retries.get(uri);
    return retry == null ? null : retry.digest;
  }

  String original(Uri uri) {
    TextScan.Result r = recognize ? scan.results.get(uri) : null;
    return r == null ? "" : r.text;
  }

  String description(Uri uri) {
    return edits.getOrDefault(uri, original(uri));
  }

  List<ImportItem> missing(List<ImportItem> items) {
    List<ImportItem> out = new ArrayList<>();
    for (ImportItem item : items)
      if (item.existing == null
          && description(item.uri).isEmpty()
          && labels.forImage(item.uri).isEmpty()) out.add(item);
    return out;
  }

  record Details(String tags, String note, String digest) {}

  // Freeze everything before the worker starts or requests permission to move originals.
  Map<Uri, Details> ready(List<ImportItem> items) {
    Map<Uri, Details> out = new HashMap<>();
    for (ImportItem item : items) {
      if (item.existing != null) continue;
      Uri uri = item.uri;
      String words = labels.forImage(uri), note = description(uri);
      if (words.isEmpty() && note.isEmpty()) continue;
      String digest = recognize || edits.containsKey(uri) ? expectedDigest(uri) : null;
      out.put(uri, new Details(words, note, digest));
    }
    return out;
  }

  static Set<Uri> eligible(Collection<ImportItem> items) {
    Set<Uri> result = new LinkedHashSet<>();
    for (ImportItem item : items) if (item.existing == null) result.add(item.uri);
    return result;
  }

  static final class Labels {
    final Set<Uri> marked = new LinkedHashSet<>();
    final Map<String, Set<Uri>> groups = new LinkedHashMap<>();

    Labels copy() {
      Labels other = new Labels();
      other.marked.addAll(marked);
      groups.forEach((tag, uris) -> other.groups.put(tag, new LinkedHashSet<>(uris)));
      return other;
    }

    void retain(Set<Uri> remaining) {
      marked.retainAll(remaining);
      groups
          .values()
          .removeIf(
              group -> {
                group.retainAll(remaining);
                return group.isEmpty();
              });
    }

    void toggle(Uri uri) {
      if (!marked.remove(uri)) marked.add(uri);
    }

    void add(String raw, Set<Uri> targets) {
      if (targets.isEmpty()) return;
      for (String word : Tags.split(raw)) {
        String key = Tags.key(word);
        String name =
            groups.keySet().stream().filter(t -> Tags.key(t).equals(key)).findFirst().orElse(word);
        groups.computeIfAbsent(name, k -> new LinkedHashSet<>()).addAll(targets);
      }
    }

    void apply(String raw, Collection<ImportItem> items) {
      if (Tags.join(raw).isEmpty()) return;
      add(raw, marked.isEmpty() ? eligible(items) : marked);
      marked.clear();
    }

    String forImage(Uri uri) {
      StringJoiner words = new StringJoiner(" ");
      groups.forEach(
          (tag, uris) -> {
            if (uris.contains(uri)) words.add(tag);
          });
      return words.toString();
    }
  }
}
