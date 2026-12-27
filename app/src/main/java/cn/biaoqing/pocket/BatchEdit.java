package cn.biaoqing.pocket;

import android.net.Uri;
import java.util.*;

/** The editable draft survives rotation. A Plan freezes exactly what the preview showed. */
final class BatchEdit {
  enum Mode {
    ADD(R.string.multi_append),
    REMOVE(R.string.multi_remove),
    REPLACE(R.string.multi_replace),
    OVERWRITE(R.string.multi_overwrite),
    CLEAR(R.string.multi_clear);
    final int label;

    Mode(int label) {
      this.label = label;
    }
  }

  final List<Sticker> items;
  final boolean tags;
  final Map<Mode, String> inputs = new EnumMap<>(Mode.class);
  final Set<String> removing = new LinkedHashSet<>();
  Mode mode;
  String source;
  Uri previewUri;
  int tagOffset;

  BatchEdit(Collection<Sticker> items, boolean tags) {
    this.items = new ArrayList<>(items);
    this.tags = tags;
    mode = tags ? Mode.ADD : Mode.OVERWRITE;
  }

  Plan plan() {
    return new Plan(tags, mode, inputs.getOrDefault(mode, ""), source, removing);
  }

  static final class Change {
    final Sticker before, after;

    Change(Sticker original, String tags, String note) {
      before = original;
      after = new Sticker(original.uri, tags, note, original.mime, original.digest, original.uses);
      after.displayName = original.displayName;
    }
  }

  static final class Plan {
    final boolean tags, ready;
    final Mode mode;
    final Map<Uri, Change> changes = new LinkedHashMap<>();
    final Set<Uri> skipped = new HashSet<>();
    private final Set<String> removing;
    private final String input, source;

    Plan(boolean tags, Mode mode, String text, String source, Set<String> removing) {
      this.tags = tags;
      this.mode = mode;
      this.source = source == null ? null : Tags.key(source);
      this.removing = new HashSet<>(removing);
      input = tags ? Tags.join(text) : Tags.cleanDescription(text);
      ready =
          switch (mode) {
            case CLEAR -> true;
            case REMOVE -> !removing.isEmpty();
            case REPLACE -> source != null && !input.isEmpty();
            default -> !input.isEmpty();
          };
    }

    private String newTags(String old) {
      if (mode == Mode.OVERWRITE) return input;
      if (mode == Mode.ADD) return Tags.join(old + " " + input);
      List<String> words = Tags.split(old);
      if (mode == Mode.REMOVE) {
        words.removeIf(word -> removing.contains(Tags.key(word)));
        return String.join(" ", words);
      }
      for (int i = 0; i < words.size(); i++) {
        if (Tags.key(words.get(i)).equals(source)) {
          words.set(i, input);
          return Tags.join(String.join(" ", words));
        }
      }
      return old;
    }

    Plan calculate(List<Sticker> items) {
      if (!ready) return this;
      for (Sticker item : items) {
        String words = item.tags, note = item.description;
        if (tags) words = newTags(words);
        else if (mode == Mode.CLEAR) note = "";
        else if (mode == Mode.ADD && !note.isEmpty()) note += "\n" + input;
        else note = input;
        if (words.isEmpty() && note.isEmpty()) skipped.add(item.uri);
        else if (!words.equals(item.tags) || !note.equals(item.description))
          changes.put(item.uri, new Change(item, words, note));
      }
      return this;
    }
  }
}
