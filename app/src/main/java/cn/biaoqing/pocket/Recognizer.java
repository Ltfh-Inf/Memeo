package cn.biaoqing.pocket;

import android.content.ContentValues;
import android.graphics.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.*;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import java.io.File;
import java.util.*;
import java.util.concurrent.TimeUnit;

final class Recognizer implements AutoCloseable {
    private final TextRecognizer reader=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
    private final ImageLabeler labeler=ImageLabeling.getClient(
            new ImageLabelerOptions.Builder().setConfidenceThreshold(0.56f).build());

    void analyze(File file,ContentValues values) {
        Bitmap b=Library.decode(file,1600);
        if (b==null) throw new IllegalArgumentException("解码失败");
        InputImage image=InputImage.fromBitmap(b,0);
        boolean success=true;
        try {
            Text t=Tasks.await(reader.process(image),35,TimeUnit.SECONDS);
            values.put("caption",t.getText().trim());
        } catch (Exception e) { success=false; }
        Set<String> labels=new LinkedHashSet<>();
        labels.add(color(b));
        try {
            for (ImageLabel l:Tasks.await(labeler.process(image),30,TimeUnit.SECONDS)) {
                String label=l.getText();
                labels.add(translate(label));
                if (labels.size()>=9) break;
            }
        } catch (Exception e) { success=false; }
        values.put("labels",String.join(" ",labels).trim());
        values.put("status",success ? 1 : -1);
        if (success) b.recycle();
    }
    static String translate(String s) {
        switch (s.toLowerCase(Locale.ROOT)) {
            case "cat": case "kitten": case "felidae": return "猫咪";
            case "dog": case "puppy": case "pet": return s.equalsIgnoreCase("pet")?"宠物":"狗狗";
            case "animal": return "动物";
            case "rabbit": return "兔子";
            case "bear": return "熊";
            case "giant panda": case "panda": return "熊猫";
            case "duck": return "鸭子";
            case "cartoon": return "卡通";
            case "comics": return "漫画";
            case "anime": return "动漫";
            case "art": return "艺术";
            case "drawing": case "illustration": return "插画";
            case "smile": case "smiling": return "微笑";
            case "laughter": case "laugh": return "大笑";
            case "fun": case "happy": return "开心";
            case "human": case "person": return "人物";
            case "face": return "脸";
            case "toy": return "玩具";
            case "hand": return "手";
            case "heart": return "爱心";
            case "sunglasses": return "墨镜";
            case "glasses": return "眼镜";
            case "baby": return "宝宝";
            case "child": return "小孩";
            case "crowd": return "人群";
            case "bird": return "鸟";
            case "flower": return "花朵";
            case "food": return "食物";
            case "fish": return "鱼";
            case "sleep": return "睡觉";
            case "screenshot": return "截图";
            case "font": case "text": return "文字";
            case "gesture": return "手势";
            case "poster": return "海报";
            case "monkey": return "猴子";
            case "frog": return "青蛙";
            default: return s;
        }
    }
    private static String color(Bitmap b) {
        int[] bins=new int[8];
        String[] names={"红色","橙色","黄色","绿色","青色","蓝色","紫色","粉色"};
        float[] hsv=new float[3];
        int n=0;
        for(int y=0;y<b.getHeight();y+=Math.max(1,b.getHeight()/36)) {
            for(int x=0;x<b.getWidth();x+=Math.max(1,b.getWidth()/36)) {
                int pixel=b.getPixel(x,y);
                if(Color.alpha(pixel)<150) continue;
                n++;
                Color.colorToHSV(pixel,hsv);
                if(hsv[1]<0.12 || hsv[2]<0.2) continue;
                float h=hsv[0];
                int bin=h<14||h>=348?0:h<42?1:h<70?2:h<165?3:h<195?4:h<255?5:h<302?6:7;
                if(bin==0 && hsv[1]<.46 && hsv[2]>.86) bin=7;
                bins[bin]++;
            }
        }
        int best=0;
        for(int i=1;i<bins.length;i++) if(bins[i]>bins[best]) best=i;
        return bins[best]<n*.045?"黑白":names[best];
    }
    @Override public void close() { reader.close(); labeler.close(); }
}
