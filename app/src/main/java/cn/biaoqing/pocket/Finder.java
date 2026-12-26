package cn.biaoqing.pocket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Short phrases people remember, with alternatives for common chat reactions. */
final class Finder {
    private static final String[] PHRASES = {
        "无语 翻白眼 无语了 白眼 呵呵 无话可说 无言 服了 服气 无奈 省略号 栓q 无语但礼貌",
        "收到 好的收到 明白 遵命 知道了 好嘞 欧了 ok 没问题 敬礼 了解 好哒 好的 得令",
        "开心 高兴 好耶 耶耶 太棒了 快乐 激动 欢呼 撒花 兴奋 happy",
        "好笑 哈哈 大笑 笑死 笑哭 乐死 绷不住 笑喷 笑疯 hhh 笑嘻嘻 搞笑 爆笑 笑脸",
        "伤心 难过 哭泣 眼泪 流泪 委屈 大哭 呜呜 想哭 泪目 可怜 哭哭 心碎 悲伤 难受 破防 哭",
        "生气 愤怒 发火 气死 气鼓鼓 气愤 恼火 暴躁 发疯 火大 怒了 抓狂",
        "惊讶 惊呆 吃惊 震惊 震撼 天哪 目瞪口呆 震撼 瞪眼 不敢相信",
        "疑惑 困惑 问号 真的假的 不懂 什么情况 迷惑 懵逼 不理解 怀疑 啥 迷茫",
        "吃瓜 围观 看戏 看热闹 八卦 偷看 西瓜",
        "疲惫 摆烂 累了 好累 困了 睡觉 躺平 躺下 趴着 没力气 摸鱼 躺着 睡眠 困死",
        "感谢 谢谢 多谢 蟹蟹 感恩 谢啦 辛苦了",
        "抱歉 对不起 我错了 认错 不好意思 道歉 跪了 求原谅",
        "喜欢 爱你 爱心 亲亲 么么 比心 想你 表白 心动 贴贴 抱抱 爱了",
        "鼓励 加油 打气 冲鸭 冲冲冲 努力 你可以的",
        "点赞 牛逼 牛啊 厉害 佩服 大佬 真棒 优秀 666 牛哇 赞",
        "害怕 紧张 惊恐 吓人 救命 慌张 瑟瑟发抖 吓死",
        "拒绝 不行 不可以 不要 不干 不同意 不好 拒绝了 达咩",
        "再见 拜拜 溜了 告辞 走了 逃跑 回见 撤退",
        "尴尬 汗颜 无地自容 社死 尴尬而不失礼貌 礼貌微笑",
        "害羞 脸红 羞涩 羞羞 捂脸", "打招呼 你好 早安 早上好 早呀 hello 嗨",
        "猫 猫咪 小猫 喵星人 喵喵 猫猫 cat kitten", "狗 狗子 小狗 汪星人 狗狗 dog puppy",
        "兔 兔子 小兔 rabbit bunny", "鸭 鸭子 duck", "青蛙 蛙 frog", "熊猫 panda",
        "仓鼠 hamster", "小熊 bear", "熊 bear", "松鼠 squirrel", "猴子 monkey",
        "卡通 漫画 动漫 cartoon anime", "画 插画 drawing", "人物 人像 person", "动物 animal",
        "宝宝 小孩 婴儿 baby", "眼镜 glasses", "水 sea", "花朵 flower", "小鸟 bird",
        "眼睛 eye", "食物 food", "吃饭 吃东西 干饭", "上班 打工 工作 打工人 加班",
        "笑脸 smile smiling", "可爱 萌萌 cute", "粉色 粉红", "红色 大红", "蓝色 蓝底",
        "黑白 灰度", "动图 gif 动态图", "静图 静态图", "摸头 摸摸头 摸摸 安慰 摸头杀 摸脑袋",
        "粉发 粉毛 粉头发 粉色头发 粉红头发", "蓝发 蓝毛 蓝头发 蓝色头发", "金发 金毛 黄毛 金色头发",
        "紫发 紫毛 紫色头发", "白发 白毛 白头发", "绿发 绿毛 绿色头发", "灰发 灰毛 灰色头发",
        "送花 玫瑰 玫瑰花 献花 鲜花", "点头 赞同 肯定 同意 答应 yes", "冒爱心 飘心 冒心心",
        "打头 拍头 敲头 挨打 拍打", "喂饭 投喂 饿了", "看书 读书 学习", "静音 禁言 闭嘴 关麦 消音",
        "回血 加血 恢复 治疗", "转圈 旋转 打滚 翻滚", "瞪眼 大眼睛 大眼", "女仆 女佣",
        "尖叫 大叫 大喊 呐喊", "眨眼 wink", "盯着 凝视 注视 盯", "傲娇", "戴眼镜 推眼镜"
    };
    private static final List<String[]> GROUPS = new ArrayList<>();
    private static final List<String> WORDS = new ArrayList<>();
    static {
        for (String line : PHRASES) {
            String[] group = line.split(" ");
            GROUPS.add(group);
            WORDS.addAll(Arrays.asList(group));
        }
        WORDS.sort(Comparator.comparingInt(String::length).reversed());
    }
    private static final Pattern BREAKS = Pattern.compile("[\\p{P}\\p{Z}\\s]+");
    static String clean(String s) {
        return BREAKS.matcher(s.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    private final String raw;
    private final List<String[]> terms = new ArrayList<>();
    Finder(String q) {
        raw = clean(q);
        for (String part : BREAKS.split(q.toLowerCase(Locale.ROOT))) {
            String p = part.replaceAll("一只|一个|那张|表情包|的|在|那个", "");
            int start = 0;
            for (int i=0; i<p.length();) {
                String match = null;
                for (String w : WORDS) {
                    if (p.startsWith(w, i)) { match=w; break; }
                }
                if (match == null) { i++; continue; }
                if (i>start) terms.add(new String[]{p.substring(start, i)});
                addTerm(match);
                i += match.length();
                start = i;
            }
            if (start<p.length()) terms.add(new String[]{p.substring(start)});
        }
    }
    private void addTerm(String word) {
        ArrayList<String> choices = new ArrayList<>();
        choices.add(word);
        for (String[] group : GROUPS)
            if (Arrays.asList(group).contains(word)) choices.addAll(Arrays.asList(group));
        terms.add(choices.toArray(new String[0]));
    }
    int score(String haystack) {
        if (raw.isEmpty()) return 1;
        if (haystack.contains(raw)) return 1000;
        if (terms.isEmpty()) return 0;
        int exact = 0;
        for (String[] term : terms) {
            boolean found=false;
            for (int j=0; j<term.length; j++) {
                if (haystack.contains(term[j])) {
                    if (j==0) exact++;
                    found=true;
                    break;
                }
            }
            if (!found) return 0;
        }
        return 10 + exact;
    }
}
