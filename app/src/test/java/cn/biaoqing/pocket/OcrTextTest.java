package cn.biaoqing.pocket;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class OcrTextTest {
  private static String automatic(String raw) {
    return new TextScan.Result("image", raw).text;
  }

  @Test
  public void keepsCaptionLettersAndNumbers() {
    assertEquals("贴贴", automatic("贴贴～"));
    assertEquals("好不好喵", automatic("好不好喵？"));
    assertEquals("哈哈哈", automatic("哈哈哈！！！"));
    assertEquals("爱你", automatic("爱你❤️"));
    assertEquals("666", automatic("666！！！"));
  }

  @Test
  public void symbolsAndEmojiDoNotLeaveInvisibleTextOrKeycapDigits() {
    assertEquals("", automatic(" ！？\n~#©️💖 🇨🇳\t👩🏽‍💻 1️⃣ #️⃣ *️⃣  \n"));
    assertEquals("我爱你", automatic("我❤️爱～你❣️"));
  }

  @Test
  public void preservesWordsLinesAndLettersOutsideBasicChinese() {
    assertEquals("Hello 2026\n猫猫", automatic(" Hello,   🎉 2026!\r\n✦\n 猫猫！ "));
    assertEquals("𠮷野家 １２３\nコーヒー", automatic("『𠮷野家』 １２３…\nコーヒー☕"));
    assertEquals("cafe\u0301", automatic("cafe\u0301!"));
  }
}
