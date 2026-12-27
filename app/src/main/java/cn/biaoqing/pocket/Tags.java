package cn.biaoqing.pocket;

import java.text.Normalizer;
import java.util.*;

final class Tags {
  private static final String SEP = "[\\s\\p{Z},，、;；＃#]+";

  static String key(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
  }

  static List<String> split(String s) {
    Map<String, String> unique = new LinkedHashMap<>();
    for (String word : s.split(SEP)) if (!word.isEmpty()) unique.putIfAbsent(key(word), word);
    return new ArrayList<>(unique.values());
  }

  static String join(String s) {
    return String.join(" ", split(s));
  }

  static String cleanDescription(String text) {
    // Preserve punctuation, spacing and line breaks inside the description.
    int from = 0, to = text.length();
    while (from < to && blank(text.charAt(from))) from++;
    while (to > from && blank(text.charAt(to - 1))) to--;
    return text.substring(from, to);
  }

  private static boolean blank(char c) {
    return Character.isWhitespace(c) || Character.isSpaceChar(c);
  }

  static List<Sticker> filter(List<Sticker> all, String query) {
    List<String> terms = split(key(query));
    if (terms.isEmpty()) return all;
    List<Sticker> hits = new ArrayList<>();
    outer:
    for (Sticker s : all) {
      for (String term : terms) if (!s.normalized.contains(term)) continue outer;
      hits.add(s);
    }
    return hits;
  }

  static List<String> common(List<Sticker> all) {
    return common(all, false);
  }

  static List<String> common(List<Sticker> all, boolean byUsage) {
    return new ArrayList<>(frequencies(all, byUsage).keySet());
  }

  static Map<String, Integer> frequencies(List<Sticker> all, boolean byUsage) {
    Map<String, Long> usage = new HashMap<>();
    Map<String, Integer> counts = new LinkedHashMap<>();
    Map<String, String> labels = new LinkedHashMap<>();
    for (Sticker s : all)
      for (String word : split(s.tags)) {
        String key = key(word);
        counts.merge(key, 1, Integer::sum);
        if (byUsage) usage.merge(key, s.uses, Long::sum);
        labels.putIfAbsent(key, word);
      }
    List<String> keys = new ArrayList<>(counts.keySet());
    keys.sort(
        Comparator.<String>comparingLong(k -> usage.getOrDefault(k, 0L))
            .thenComparingInt(counts::get)
            .reversed());
    Map<String, Integer> result = new LinkedHashMap<>();
    for (String k : keys) result.put(labels.get(k), counts.get(k));
    return result;
  }
}
