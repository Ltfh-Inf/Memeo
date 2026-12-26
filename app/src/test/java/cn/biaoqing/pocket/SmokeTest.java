package cn.biaoqing.pocket;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=33,qualifiers="zh-rCN-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SmokeTest {
    private static void waitFor(BooleanSupplier expected) throws Exception {
        for(int n=0;n<150;n++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS);
            if(expected.getAsBoolean()) return;
            Thread.sleep(35);
        }
        fail("UI did not reach expected state");
    }
    private static <T extends View> T find(View view,Class<T> type,String label) {
        if(type.isInstance(view) && (label==null || view instanceof TextView &&
                label.contentEquals(((TextView)view).getText()))) return type.cast(view);
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) {
                T child=find(group.getChildAt(i),type,label);
                if(child!=null) return child;
            }
        }
        return null;
    }
    private void shot(View root,String filename) throws IOException {
        Bitmap image=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(image));
        File target=new File("build/screens/"+filename+".png");
        target.getParentFile().mkdirs();
        try(FileOutputStream out=new FileOutputStream(target)) {
            image.compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }
    @Test public void libraryFlow() throws Exception {
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            MainActivity a=controller.get();
            View root=a.findViewById(android.R.id.content);
            GridView grid=find(root,GridView.class,null);
            waitFor(()->grid.getCount()==9 && grid.getChildCount()>0);
            waitFor(()->((ImageView)((ViewGroup)grid.getChildAt(8)).getChildAt(0)).getDrawable()!=null);
            shot(root,"home");
            EditText query=find(root,EditText.class,null);
            query.setText("一只猫翻白眼");
            waitFor(()->grid.getCount()==1);
            assertEquals("无语了",((Sticker)grid.getItemAtPosition(0)).text);
            grid.performItemClick(grid.getChildAt(0),0,0);
            Dialog d=ShadowDialog.getLatestDialog();
            assertTrue(d.isShowing());
            View dialog=d.getWindow().getDecorView();
            find(dialog,TextView.class,"☆ 收藏").performClick();
            find(dialog,TextView.class,"复制图片").performClick();
            assertEquals("content",a.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getUri().getScheme());
            query.setText("");
            find(root,TextView.class,"收藏").performClick();
            waitFor(()->grid.getCount()==1 && ((Sticker)grid.getItemAtPosition(0)).star);
            find(root,TextView.class,"最近用过").performClick();
            waitFor(()->grid.getCount()==1 && ((Sticker)grid.getItemAtPosition(0)).used>0);
            grid.performItemClick(grid.getChildAt(0),0,0);
            find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),TextView.class,"分享原图").performClick();
            Intent chooser=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals(Intent.ACTION_CHOOSER,chooser.getAction());
            Intent share=chooser.getParcelableExtra(Intent.EXTRA_INTENT);
            assertEquals("image/png",share.getType());
            assertTrue((share.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
            find(root,TextView.class,"＋ 导入").performClick();
            AlertDialog menu=(AlertDialog)ShadowDialog.getLatestDialog();
            menu.getListView().performItemClick(null,0,0);
            assertEquals(android.provider.MediaStore.ACTION_PICK_IMAGES,Shadows.shadowOf(a).getNextStartedActivity().getAction());
            File pack=new File("../../表情口袋/我的36张表情.zip");
            if(pack.isFile()) checkLocalPack(a,root,grid,query,pack);
        }
    }

    private void checkLocalPack(MainActivity a,View root,GridView grid,EditText query,File pack) throws Exception {
        Library library=a.library;
        try(InputStream input=new FileInputStream(pack)) {
            PocketArchive.read(input,(stream,name,tags,digest,i,total)->{
                assertTrue(library.add(stream,name,tags,digest));
                assertEquals(36,total);
            });
        }
        try(InputStream input=new FileInputStream(pack)) {
            PocketArchive.read(input,(stream,name,tags,digest,i,total)->
                    assertFalse(library.add(stream,name,tags,digest)));
        }
        List<Sticker> all=library.load();
        assertEquals(36,all.size());
        assertEquals(15,all.stream().filter(s->s.key.endsWith(".gif")).count());
        for (Sticker s:all) {
            assertFalse(s.tags.isEmpty());
            assertTrue(library.thumb(s.key).isFile());
            assertArrayEquals(java.nio.file.Files.readAllBytes(new File("../../表情",s.name).toPath()),
                    java.nio.file.Files.readAllBytes(library.original(s.key).toPath()));
        }
        library.getWritableDatabase().execSQL("UPDATE stickers SET status=1");
        a.reload();
        waitFor(()->grid.getCount()==36);
        waitFor(()->((ImageView)((ViewGroup)grid.getChildAt(8)).getChildAt(0)).getDrawable()!=null);
        shot(root,"personal");
        for(String[] sample:new String[][]{{"蓝发摸头","Image_1793669958708_854.gif"},
                {"猫回血","1781756604252.gif"},{"一鸣惊人","bili_poster-1797493138287.png"},
                {"说我笨","bili_poster-1797673743638.jpg"},{"粉色头发冒爱心","bili_poster-1797698371822.gif"},
                {"粉发点头","bili_poster-1797698369532.gif"}}) {
            query.setText(sample[0]);
            waitFor(()->grid.getCount()>0 && sample[1].equals(((Sticker)grid.getItemAtPosition(0)).name));
        }
        grid.performItemClick(grid.getChildAt(0),0,0);
        find(ShadowDialog.getLatestDialog().getWindow().getDecorView(),TextView.class,"分享原图").performClick();
        Intent chooser=Shadows.shadowOf(a).getNextStartedActivity();
        Intent share=chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals("image/gif",share.getType());
        assertTrue((share.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
    }
}
