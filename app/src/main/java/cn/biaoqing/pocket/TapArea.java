package cn.biaoqing.pocket;

/** Conservative estimate only. The overlay does not inspect the underlying app's UI. */
final class TapArea {
  final int top, bottom;

  TapArea(int height, int topInset, int bottomInset, int visibleBottom, float scale) {
    // The full-screen reference has the conversation between y=190 and 1766 at 1920px.
    // Leave extra space on both edges and reserve the input row above an open IME.
    top = Math.max(Math.round(height * .13f), topInset + Math.round(62 * scale));
    bottom =
        Math.min(
            Math.round(height * .87f),
            Math.min(height - bottomInset, visibleBottom) - Math.round(74 * scale));
  }

  boolean contains(float y) {
    return y >= top && y < bottom;
  }
}
