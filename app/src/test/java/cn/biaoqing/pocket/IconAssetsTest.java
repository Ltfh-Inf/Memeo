package cn.biaoqing.pocket;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import java.io.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Check and export the actual Android resources. Nothing here ships in the APK. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w393dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IconAssetsTest {
  private final Context context = RuntimeEnvironment.getApplication();

  private Drawable art(int id) {
    return context.getDrawable(id).mutate();
  }

  private static void draw(Canvas c, Drawable d, int x, int y, int size) {
    d.setBounds(x, y, x + size, y + size);
    d.draw(c);
  }

  private Bitmap render(int id, int size) {
    Bitmap image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    draw(new Canvas(image), art(id), 0, 0, size);
    return image;
  }

  private void save(Bitmap b, String name) throws IOException {
    File dir = new File("build/icon-assets");
    dir.mkdirs();
    try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
      assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, out));
    }
  }

  @Test
  public void launcherHasTwoLayersAndThemedMask() {
    AdaptiveIconDrawable icon =
        (AdaptiveIconDrawable) context.getApplicationInfo().loadIcon(context.getPackageManager());
    assertNotNull(icon.getForeground());
    assertNotNull(icon.getMonochrome());
    assertNotNull(icon.getBackground());
    // The sticker should fit inside the centered 66 dp safe circle of a 108 dp layer.
    for (int id : new int[] {R.drawable.ic_meme_front, R.drawable.ic_meme_themed}) {
      Bitmap face = render(id, 432);
      // The lens is a cutout in the themed version. Measure the whole silhouette.
      int filled = 0;
      for (int y = 0; y < 432; y++)
        for (int x = 0; x < 432; x++) {
          if (Color.alpha(face.getPixel(x, y)) <= 128) continue;
          filled++;
          if (Math.hypot(x - 215.5, y - 215.5) > 132) {
            fail("Outside adaptive icon safe area: " + x + "," + y);
          }
        }
      assertTrue("Expected a full-size silhouette: " + filled, filled > 20000);
    }
    Bitmap bubble = render(R.drawable.ic_meme_cat, 48);
    assertEquals(0, Color.alpha(bubble.getPixel(0, 0)));
    assertEquals(255, Color.alpha(bubble.getPixel(24, 24)));
    Bitmap notification = render(R.drawable.ic_meme_silhouette, 24);
    int white = 0;
    for (int y = 0; y < 24; y++)
      for (int x = 0; x < 24; x++) {
        int p = notification.getPixel(x, y);
        if (Color.alpha(p) > 180) {
          assertEquals(0xffffff, p & 0xffffff);
          white++;
        }
      }
    assertTrue(white > 120 && white < 370);
  }

  // Adaptive layers extend an extra quarter of the final width on every side.
  private void launcher(Canvas canvas, int x, int y, int size, float round, boolean theme) {
    canvas.save();
    Path path = new Path();
    path.addRoundRect(
        new RectF(x, y, x + size, y + size), size * round, size * round, Path.Direction.CW);
    canvas.clipPath(path);
    AdaptiveIconDrawable layers = (AdaptiveIconDrawable) art(R.mipmap.ic_pocket);
    int margin = size / 4;
    if (theme) {
      canvas.drawColor(0xffe4ddff);
      Drawable mono = layers.getMonochrome();
      mono.setTint(0xff4b328b);
      draw(canvas, mono, x - margin, y - margin, size + margin * 2);
    } else {
      draw(canvas, layers.getBackground(), x - margin, y - margin, size + margin * 2);
      draw(canvas, layers.getForeground(), x - margin, y - margin, size + margin * 2);
    }
    canvas.restore();
  }

  private Bitmap tile(int size, float radius, boolean theme) {
    Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    launcher(new Canvas(b), 0, 0, size, radius, theme);
    return b;
  }

  @Test
  public void exportBrandAssets() throws Exception {
    save(tile(1024, 0, false), "launcher");
    save(tile(512, 0, false), "launcher-512");
    save(tile(1024, .255f, false), "launcher-rounded");
    save(tile(1024, .5f, false), "launcher-round");
    save(tile(1024, .5f, true), "launcher-themed");
    save(render(R.drawable.ic_meme_cat, 1024), "sticker");
    save(render(R.drawable.ic_meme_cat, 192), "bubble");
    save(render(R.drawable.ic_meme_cat, 48), "bubble-48");
    save(render(R.drawable.ic_meme_search, 192), "search");
    save(render(R.drawable.ic_meme_silhouette, 192), "notification");
    save(render(R.drawable.ic_meme_silhouette, 24), "notification-24");
    save(render(R.drawable.cancel_drop, 192), "close");
    save(render(R.drawable.ic_meme_header, 78), "header");
    save(board(), "overview");
  }

  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

  private void box(Canvas c, int x, int y, int w, int h, float r, int color) {
    p.setColor(color);
    c.drawRoundRect(x, y, x + w, y + h, r, r, p);
  }

  private void text(Canvas c, String label, int x, int y, float size, int color, boolean center) {
    p.setTextAlign(center ? Paint.Align.CENTER : Paint.Align.LEFT);
    p.setColor(color);
    p.setTextSize(size);
    p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    p.setFakeBoldText(size > 40);
    c.drawText(label, x, y, p);
    p.setFakeBoldText(false);
  }

  private Bitmap board() {
    Bitmap b = Bitmap.createBitmap(1440, 1000, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(b);
    int ink = 0xff272046, muted = 0xff635d7a, white = Color.WHITE;
    c.drawColor(0xfff6f5fb);
    text(c, context.getString(R.string.app_name), 62, 89, 54, ink, false);
    box(c, 284, 52, 3, 39, 1, 0xffdcd8ee);
    text(c, "星眸猫  /  图标设计", 320, 84, 29, muted, false);
    int[] palette = {0xff2b104b, 0xff6242df, 0xffffde32, 0xffff6863};
    for (int i = 0; i < 4; i++) box(c, 1140 + i * 63, 46, 49, 49, 25, palette[i]);
    box(c, 60, 144, 604, 465, 46, 0xffe8e4fb);
    box(c, 688, 144, 334, 465, 46, white);
    box(c, 1046, 144, 334, 465, 46, 0xff27233f);
    p.setShadowLayer(30, 0, 16, 0x3d4836a8);
    box(c, 214, 194, 296, 296, 77, 0xff6344de);
    p.clearShadowLayer();
    launcher(c, 210, 190, 304, .255f, false);
    text(c, "桌面图标", 362, 556, 31, ink, true);
    for (int i = 0; i < 2; i++) {
      int start = 688 + 358 * i;
      int gray = i == 0 ? 0xfff2f1f8 : 0xff383450;
      box(c, start + 28, 202, 176, 53, 24, gray);
      box(c, start + 28, 272, 131, 53, 24, gray);
      box(c, start + 90, 412, 216, 53, 24, i == 0 ? 0xffe7e3ff : 0xff514288);
      draw(c, art(R.drawable.ic_meme_cat), start + 138, 263, 173);
      text(c, i == 0 ? "浅色背景" : "深色背景", start + 167, 574, 24, i == 0 ? muted : 0xffc4bfe1, true);
      text(c, "悬浮球", start + 167, 535, 31, i == 0 ? ink : white, true);
    }
    box(c, 60, 635, 1320, 309, 46, white);
    String[] names = {"圆形桌面", "主题图标", "通知栏", "搜索", "取消发送"};
    for (int i = 0; i < 5; i++) {
      int cx = 192 + i * 264;
      if (i > 0) box(c, cx - 133, 704, 2, 166, 1, 0xffefedf6);
      text(c, names[i], cx, 886, 28, ink, true);
    }
    launcher(c, 116, 689, 152, .5f, false);
    launcher(c, 380, 689, 152, .5f, true);
    box(c, 625, 703, 190, 124, 62, ink);
    draw(c, art(R.drawable.ic_meme_silhouette), 675, 720, 90);
    box(c, 889, 703, 190, 124, 62, 0xfff1effa);
    draw(c, art(R.drawable.ic_meme_search), 941, 722, 86);
    box(c, 1153, 703, 190, 124, 62, 0xffcf3249);
    draw(c, art(R.drawable.cancel_drop), 1205, 722, 86);
    return b;
  }
}
