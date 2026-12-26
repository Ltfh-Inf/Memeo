package cn.biaoqing.pocket;
import org.junit.Test;
import static org.junit.Assert.*;

public class FinderTest {
    private int score(String query,String tags) {
        return new Finder(query).score(Finder.clean(tags));
    }
    @Test public void pictureAndMood() {
        assertTrue(score("一只猫在翻白眼","橘猫 无语了")>0);
        assertEquals(0,score("猫 翻白眼","小狗 无语"));
        assertTrue(score("猫咪 无奈","喵星人 翻白眼")>0);
        assertTrue(score("无语但礼貌","翻白眼")>0);
    }
    @Test public void captionAndRank() {
        assertTrue(score("好的收到","好 的\n收 到!")>score("好的收到","遵命"));
        assertTrue(score("OK","ok！")>0);
        assertEquals(0,score("无语","好耶"));
        assertTrue(score("委屈","流泪")>0);
        assertTrue(score("猫","橘猫")>score("猫","喵星人"));
        assertTrue(score("收到","狗狗敬礼")>0);
    }
    @Test public void newTagsAndExactText() {
        assertTrue(score("小李 加班","小李 工作")>0);
        assertTrue(score("瓜子", "瓜子")>0);
        assertTrue(score("","")>0);
        assertEquals(0,score("猫狗","黑猫"));
    }
}
