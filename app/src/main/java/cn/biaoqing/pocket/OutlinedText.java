package cn.biaoqing.pocket;

import android.graphics.Bitmap;
import android.graphics.Color;

/** One optional second pass for short, light-on-dark outlined captions. */
final class OutlinedText {
  private static final int BORDER = 24;
  private static final int MAX_COMPONENT = 128;
  private static final int MAX_PIXELS = 2 * 1024 * 1024;

  static final class Reading {
    final String text;
    final float confidence;
    final int letters;

    Reading(String text, float confidence) {
      this.text = text;
      this.confidence = confidence;
      letters = countLetters(text);
    }

    private static int countLetters(String text) {
      int count = 0;
      for (int i = 0; i < text.length(); ) {
        int cp = text.codePointAt(i);
        if (Character.isLetterOrDigit(cp)) count++;
        i += Character.charCount(cp);
      }
      return count;
    }

    boolean retry() {
      // Don't rescan a full screenshot or a confident first reading.
      return letters <= 64 && confidence < .52f;
    }

    boolean prefer(Reading other) {
      // Bright detail in artwork can look like letters. Require a clear improvement
      // and don't trade a longer reading for a more confident fragment.
      if (letters == 0) return other.letters >= 2 && other.confidence >= .60f;
      return other.letters >= Math.max(2, letters)
          && other.confidence >= .45f
          && other.confidence >= confidence + .12f;
    }
  }

  // Plain white areas and the interior of outlined strokes have similar colors.
  // Keep compact, bright connected regions and remove broad background regions.
  static Bitmap mask(Bitmap source) {
    int w = source.getWidth(), h = source.getHeight();
    // Two int arrays plus a bitmap. Bound this optional allocation on large photos.
    if ((long) w * h > MAX_PIXELS) return null;
    int[] pixels = new int[w * h];
    source.getPixels(pixels, 0, w, 0, 0, w, h);
    for (int i = 0; i < pixels.length; i++) {
      int c = pixels[i];
      int light = (Color.red(c) + 2 * Color.green(c) + Color.blue(c)) / 4;
      pixels[i] = Color.alpha(c) >= 128 && light >= 160 ? light : Color.WHITE;
    }

    // Positive = unvisited pixel. Negative = already queued or final ARGB value.
    int[] queue = new int[pixels.length];
    int strokes = 0, ink = 0;
    for (int first = 0; first < pixels.length; first++) {
      if (pixels[first] <= 0) continue;
      int left = w, right = 0, top = first / w, bottom = top, bright = 0;
      int size = add(pixels, queue, 0, first);
      for (int k = 0; k < size; k++) {
        int i = queue[k], x = i % w, y = i / w;
        if (-pixels[i] >= 200) bright++;
        left = Math.min(left, x);
        right = Math.max(right, x);
        bottom = Math.max(bottom, y);
        if (x > 0) size = add(pixels, queue, size, i - 1);
        if (x + 1 < w) size = add(pixels, queue, size, i + 1);
        if (y > 0) size = add(pixels, queue, size, i - w);
        if (y + 1 < h) size = add(pixels, queue, size, i + w);
      }
      int width = right - left + 1, height = bottom - top + 1;
      boolean keep =
          size >= 3
              && bright * 2 >= size
              && width <= MAX_COMPONENT
              && height <= MAX_COMPONENT
              && !(left == 0 && top == 0);
      if (keep) {
        ink += size;
        if (height >= 8 && width >= 3 && size * 4 < width * height * 3) strokes++;
      }
      int color = keep ? Color.BLACK : Color.WHITE;
      for (int k = 0; k < size; k++) pixels[queue[k]] = color;
    }
    if (strokes < 3 || ink > pixels.length / 4) return null;
    Bitmap clean = Bitmap.createBitmap(w + 2 * BORDER, h + 2 * BORDER, Bitmap.Config.ARGB_8888);
    clean.eraseColor(Color.WHITE);
    clean.setPixels(pixels, 0, w, BORDER, BORDER, w, h);
    return clean;
  }

  private static int add(int[] pixels, int[] queue, int size, int i) {
    if (pixels[i] > 0) {
      pixels[i] = -pixels[i];
      queue[size++] = i;
    }
    return size;
  }
}
