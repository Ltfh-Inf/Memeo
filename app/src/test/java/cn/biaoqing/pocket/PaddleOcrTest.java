package cn.biaoqing.pocket;

import static org.junit.Assert.*;

import cn.biaoqing.pocket.OutlinedText.Reading;
import java.nio.FloatBuffer;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class PaddleOcrTest {
  private static final int WIDTH = 120, HEIGHT = 90;

  @Test
  public void discardsIllustrationBeforeCaptionAndExcludesItFromScore() {
    // Device regression: a hand in a recompressed sticker formed an extra line.
    PaddleOcr.Caption caption = new PaddleOcr.Caption();
    caption.add(new Reading("卡", .660f), .720f);
    caption.add(new Reading("￥", .271f), .599f);
    caption.add(new Reading("贴贴～", .832f), .968f);
    Reading result = caption.result();
    assertEquals("贴贴～", result.text);
    assertEquals(.832f, result.confidence, .001f);
    assertEquals(2, result.letters);
  }

  @Test
  public void marginalSingleIsKeptOnlyWhenItIsTheSolePlausibleCaption() {
    for (String glyph : new String[] {"好", "滚", "笑", "卡", "6", "A"}) {
      PaddleOcr.Caption caption = new PaddleOcr.Caption();
      caption.add(new Reading(glyph, .73f), .96f);
      caption.add(new Reading("x", .12f), .77f);
      assertEquals(glyph, caption.result().text);
      caption.add(new Reading("晚安", .51f), .62f);
      assertEquals("晚安", caption.result().text);
    }
  }

  @Test
  public void highCharacterConfidenceAloneDoesNotProveThereIsText() {
    PaddleOcr.Caption caption = new PaddleOcr.Caption();
    caption.add(new Reading("C", .949f), .844f);
    caption.add(new Reading("好", .995f), .963f);
    caption.add(new Reading("卡", .99f), .904f);
    caption.add(new Reading("X", .55f), .97f);
    assertEquals("好\n卡", caption.result().text);
  }

  @Test
  public void weakDetectionsDoNotRescueEachOtherOrAlterMultilineText() {
    PaddleOcr.Caption caption = new PaddleOcr.Caption();
    caption.add(new Reading("?", .95f), .94f);
    caption.add(new Reading("V", .71f), .79f);
    caption.add(new Reading("W", .72f), .80f);
    assertEquals("", caption.result().text);
    caption.add(new Reading("你在", .50f), .44f);
    caption.add(new Reading("做什么？", .90f), .90f);
    caption.add(new Reading("噪声", .49f), .98f);
    assertEquals("你在\n做什么？", caption.result().text);
    assertEquals(.74f, caption.result().confidence, .001f);
  }

  @Test
  public void vocabularyMatchesModelAndCtcPreservesRepeatedCharactersAndPunctuation()
      throws Exception {
    String[] dictionary = PaddleOcr.readLabels(RuntimeEnvironment.getApplication().getAssets());
    assertEquals(6625, dictionary.length);
    assertEquals("", dictionary[0]);
    assertEquals(" ", dictionary[6624]);
    assertTrue(java.util.Arrays.asList(dictionary).contains("喵"));
    String[] labels = {"", "好", "喵", "？"};
    int[] path = {0, 1, 1, 0, 1, 2, 2, 3, 0};
    FloatBuffer scores = FloatBuffer.allocate(labels.length * path.length);
    for (int i = 0; i < path.length; i++) scores.put(labels.length * i + path[i], .92f);
    var result = PaddleOcr.decode(scores, labels);
    assertEquals("好好喵？", result.text);
    assertEquals(.92f, result.confidence, .001f);
    assertEquals("", PaddleOcr.decode(FloatBuffer.allocate(16), labels).text);
    assertThrows(
        IllegalArgumentException.class, () -> PaddleOcr.decode(FloatBuffer.allocate(9), labels));
  }

  private void block(float[] map, int x, int y, int w, int h, float value) {
    for (int row = y; row < y + h; row++)
      java.util.Arrays.fill(map, row * WIDTH + x, row * WIDTH + x + w, value);
  }

  @Test
  public void detectsTwoRowsInReadingOrderClampsAtEdgesAndIgnoresNoise() {
    float[] map = new float[WIDTH * HEIGHT];
    block(map, 78, 4, 34, 12, .95f);
    block(map, 0, 6, 54, 12, .87f);
    block(map, 26, 45, 84, 16, .82f);
    block(map, 2, 75, 12, 10, .31f);
    block(map, 80, 80, 2, 2, .9f);
    List<TextRegions.Line> lines =
        new TextRegions(WIDTH, HEIGHT).find(FloatBuffer.wrap(map), 240, 180);
    assertEquals(3, lines.size());
    assertEquals(.87f, lines.get(0).detectionScore, .001f);
    assertEquals(.95f, lines.get(1).detectionScore, .001f);
    assertEquals(.82f, lines.get(2).detectionScore, .001f);
    assertEquals(0, lines.get(0).left, .01f);
    assertTrue(lines.get(1).left > 120);
    assertTrue(lines.get(2).top > 60);
    for (var line : lines) {
      for (int i = 0; i < 8; i++)
        assertTrue(line.corners[i] >= 0 && line.corners[i] < (i % 2 == 0 ? 240 : 180));
    }
  }

  @Test
  public void deskewedLineFollowsItsBaselineAndWorksForVerticalCaptions() {
    float[] map = new float[WIDTH * HEIGHT];
    for (int col = 8; col < 88; col++) block(map, col, 12 + col / 4, 1, 12, .8f);
    block(map, 100, 20, 12, 62, .9f);
    var lines = new TextRegions(WIDTH, HEIGHT).find(FloatBuffer.wrap(map), WIDTH, HEIGHT);
    assertEquals(2, lines.size());
    var tilted = lines.get(0);
    assertTrue(tilted.corners[3] > tilted.corners[1] + 10);
    assertTrue(lines.get(1).width > lines.get(1).height);
  }

  @Test
  public void emptyImageAndIncorrectShapeAreHandled() {
    TextRegions regions = new TextRegions(WIDTH, HEIGHT);
    assertTrue(regions.find(FloatBuffer.allocate(WIDTH * HEIGHT), WIDTH, HEIGHT).isEmpty());
    assertThrows(
        IllegalArgumentException.class,
        () -> regions.find(FloatBuffer.allocate(20), WIDTH, HEIGHT));
  }
}
