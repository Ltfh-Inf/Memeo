package cn.biaoqing.pocket;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Turns the detector's probability map into oriented line boxes in source pixels. */
final class TextRegions {
  private static final float PIXEL_THRESHOLD = .2f;
  private static final float BOX_THRESHOLD = .4f;
  private static final double UNCLIP_RATIO = 1.4;
  private static final int MAX_CANDIDATES = 3000;

  static final class Line {
    final float[] corners;
    final float left, top, width, height;
    final float detectionScore;

    Line(float[] corners, float detectionScore) {
      this.corners = corners;
      this.detectionScore = detectionScore;
      left = Math.min(corners[0], corners[6]);
      top = Math.min(corners[1], corners[3]);
      width = Math.max(distance(0, 2), distance(4, 6));
      height = Math.max(distance(0, 6), distance(2, 4));
    }

    private float distance(int a, int b) {
      return (float) Math.hypot(corners[a] - corners[b], corners[a + 1] - corners[b + 1]);
    }
  }

  private final int w, h;
  private final int[] component;
  private final int[] hull;

  TextRegions(int width, int height) {
    w = width;
    h = height;
    component = new int[w * h];
    // Only the left and right extremes of a row can be vertices of a convex hull.
    hull = new int[4 * h + 4];
  }

  List<Line> find(FloatBuffer map, int imageWidth, int imageHeight) {
    if (map.remaining() != w * h)
      throw new IllegalArgumentException("Unexpected detector dimensions");
    float[] scores = new float[w * h];
    map.get(scores);
    List<Line> lines = new ArrayList<>();
    int candidates = 0;
    for (int i = 0; i < scores.length && candidates < MAX_CANDIDATES; i++) {
      if (scores[i] <= PIXEL_THRESHOLD) continue;
      int size = 1;
      component[0] = i;
      float sum = scores[i];
      scores[i] = 0;
      for (int head = 0; head < size; head++) {
        int p = component[head], x = p % w, y = p / w;
        int first = Math.max(0, x - 1), last = Math.min(w - 1, x + 1);
        for (int row = Math.max(0, y - 1); row <= Math.min(h - 1, y + 1); row++) {
          for (int next = row * w + first; next <= row * w + last; next++) {
            if (scores[next] > PIXEL_THRESHOLD) {
              sum += scores[next];
              scores[next] = 0;
              component[size++] = next;
            }
          }
        }
      }
      if (size < 10 || sum < BOX_THRESHOLD * size) continue;
      candidates++;
      Line line = rectangle(size, imageWidth, imageHeight, sum / size);
      if (line != null) lines.add(line);
    }
    lines.sort(Comparator.comparingDouble(line -> line.top));
    // Nearby fragments on the same baseline should read left to right.
    for (int start = 0; start < lines.size(); ) {
      int end = start + 1;
      Line first = lines.get(start);
      while (end < lines.size()
          && lines.get(end).top - first.top < Math.min(first.height, lines.get(end).height) * .4f)
        end++;
      lines.subList(start, end).sort(Comparator.comparingDouble(line -> line.left));
      start = end;
    }
    return lines;
  }

  private int cross(int a, int b, int c) {
    return (b % w - a % w) * (c / w - a / w) - (b / w - a / w) * (c % w - a % w);
  }

  // The row-major indices already sort by y then x. Use a monotone chain to avoid
  // pulling in a second native computer vision library just for rotated rectangles.
  private int convexHull(int size) {
    Arrays.sort(component, 0, size);
    int n = 0;
    for (int i = 0; i < size; i++) {
      int p = component[i];
      while (n >= 2 && cross(hull[n - 2], hull[n - 1], p) <= 0) n--;
      hull[n++] = p;
    }
    int split = n;
    for (int i = size - 2; i >= 0; i--) {
      int p = component[i];
      while (n > split && cross(hull[n - 2], hull[n - 1], p) <= 0) n--;
      hull[n++] = p;
    }
    return n - 1;
  }

  private Line rectangle(int size, int imageWidth, int imageHeight, float detectionScore) {
    int n = convexHull(size);
    if (n < 3) return null;
    double best = Double.POSITIVE_INFINITY;
    double cos = 1, sin = 0, x0 = 0, x1 = 0, y0 = 0, y1 = 0;
    for (int k = 0; k < n; k++) {
      int p = hull[k], q = hull[k + 1];
      double dx = q % w - p % w, dy = q / w - p / w;
      if (Math.abs(dy) > Math.abs(dx)) {
        double tmp = dx;
        dx = dy;
        dy = -tmp;
      }
      double len = Math.copySign(Math.hypot(dx, dy), dx);
      double c = dx / len, s = dy / len;
      double left = Double.POSITIVE_INFINITY, top = left, right = -left, bottom = -left;
      for (int j = 0; j < n; j++) {
        int x = hull[j] % w, y = hull[j] / w;
        double u = x * c + y * s, v = y * c - x * s;
        left = Math.min(left, u);
        right = Math.max(right, u);
        top = Math.min(top, v);
        bottom = Math.max(bottom, v);
      }
      double area = (right - left) * (bottom - top);
      if (area < best) {
        best = area;
        cos = c;
        sin = s;
        x0 = left;
        x1 = right;
        y0 = top;
        y1 = bottom;
      }
    }
    double width = x1 - x0, height = y1 - y0;
    if (Math.min(width, height) < 3 || size < best * .18) return null;
    double pad = best * UNCLIP_RATIO / (2 * (width + height));
    float[] points = new float[8];
    for (int k = 0; k < 4; k++) {
      int corner = height >= width * 1.5 ? (k + 1) % 4 : k;
      double x = corner == 0 || corner == 3 ? x0 - pad : x1 + pad;
      double y = corner < 2 ? y0 - pad : y1 + pad;
      points[2 * k] = clamp((x * cos - y * sin) / w, imageWidth);
      points[2 * k + 1] = clamp((x * sin + y * cos) / h, imageHeight);
    }
    Line result = new Line(points, detectionScore);
    return Math.min(result.width, result.height) < 5 ? null : result;
  }

  private static int clamp(double unit, int side) {
    return Math.max(0, Math.min(side - 1, (int) Math.round(unit * side)));
  }
}
