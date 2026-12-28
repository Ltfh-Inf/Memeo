package cn.biaoqing.pocket;

import static org.junit.Assert.*;

import android.graphics.*;
import cn.biaoqing.pocket.OutlinedText.Reading;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OutlinedTextTest {
  @Test
  public void keepsOriginalWhenItIsClearOrLong() {
    assertFalse(new Reading("今天吃点什么？", .81f).retry());
    assertFalse(new Reading("段落".repeat(40), .27f).retry());
    assertTrue(new Reading("可爱", .19f).retry());
  }

  @Test
  public void refusesNoisyOrTruncatedReplacements() {
    Reading first = new Reading("第一个结果!", .31f);
    assertFalse(first.prefer(new Reading("第一", .90f)));
    assertFalse(first.prefer(new Reading("另一个结果", .42f)));
    assertFalse(first.prefer(new Reading("另一个结果", .32f)));
    assertTrue(first.prefer(new Reading("这是另一个结果\n两行文字", .61f)));
    assertFalse(new Reading("什么情况?", .44f).prefer(new Reading("什么婧况況?", .49f)));
  }

  @Test
  public void avoidsAddingSpuriousSymbolsWhenOriginalIsEmpty() {
    Reading empty = new Reading("", 0f);
    assertFalse(empty.prefer(new Reading("?!", .91f)));
    assertFalse(empty.prefer(new Reading("1", .95f)));
    assertFalse(empty.prefer(new Reading("工厂", .51f)));
    assertTrue(empty.prefer(new Reading("收到", .75f)));
  }

  @Test
  public void isolateInteriorStrokesAndLeaveOriginalUnmodified() {
    Bitmap photo = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
    photo.eraseColor(Color.WHITE);
    Canvas c = new Canvas(photo);
    Paint p = new Paint();
    for (int x : new int[] {20, 70, 120}) {
      p.setColor(Color.BLACK);
      c.drawRect(x - 3, 20, x + 27, 61, p);
      p.setColor(Color.WHITE);
      c.drawRect(x, 23, x + 5, 58, p);
      c.drawRect(x, 53, x + 24, 58, p);
    }
    Bitmap original = photo.copy(Bitmap.Config.ARGB_8888, false);
    Bitmap mask = OutlinedText.mask(photo);
    assertNotNull(mask);
    assertTrue(photo.sameAs(original));
    int edge = (mask.getWidth() - photo.getWidth()) / 2;
    assertTrue(edge > 0);
    assertEquals(Color.WHITE, mask.getPixel(0, 0));
    assertEquals(Color.BLACK, mask.getPixel(edge + 21, edge + 27));
    assertEquals(Color.WHITE, mask.getPixel(edge + 30, edge + 27));
    assertEquals(Color.WHITE, mask.getPixel(edge + 80, edge + 16));
  }

  @Test
  public void skipBlankOrVeryLargeFrames() {
    Bitmap flat = Bitmap.createBitmap(200, 160, Bitmap.Config.ARGB_8888);
    for (int color : new int[] {Color.WHITE, Color.BLACK, Color.TRANSPARENT}) {
      flat.eraseColor(color);
      assertNull(OutlinedText.mask(flat));
    }
    Bitmap big = Bitmap.createBitmap(2048, 1100, Bitmap.Config.ALPHA_8);
    assertNull(OutlinedText.mask(big));
    big.recycle();
  }
}
