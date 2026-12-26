package cn.biaoqing.pocket;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

final class GalleryAdapter extends BaseAdapter {
    private final MainActivity a;
    private final LruCache<String,Bitmap> bitmaps=new LruCache<String,Bitmap>(16*1024*1024) {
        @Override protected int sizeOf(String k,Bitmap b) { return b.getByteCount(); }
    };
    private final ExecutorService loader=Executors.newFixedThreadPool(2);
    List<Sticker> items=Collections.emptyList();

    GalleryAdapter(MainActivity owner) { a=owner; }
    void close() { loader.shutdownNow(); }
    @Override public int getCount() { return items.size(); }
    @Override public Sticker getItem(int n) { return items.get(n); }
    @Override public long getItemId(int n) { return n; }

    private final class Cell extends FrameLayout {
        final ImageView image;
        final TextView badge;
        final TextView format;
        volatile String bound;
        Cell() {
            super(a);
            setBackground(a.rounded(Panel.WHITE,16));
            setClipToOutline(true);
            image=new ImageView(a);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(image,new LayoutParams(-1,-1));
            badge=a.text("",14,Panel.INK,true);
            badge.setGravity(Gravity.CENTER);
            LayoutParams lp=new LayoutParams(a.dp(25),a.dp(25),Gravity.TOP|Gravity.END);
            lp.setMargins(0,a.dp(6),a.dp(6),0); addView(badge,lp);
            format=a.text("GIF",10,Panel.WHITE,true);
            format.setBackground(a.rounded(0x99000000,5));
            format.setPadding(a.dp(4),a.dp(2),a.dp(4),a.dp(2));
            LayoutParams gif=new LayoutParams(-2,-2,Gravity.START|Gravity.BOTTOM);
            gif.setMargins(a.dp(6),0,0,a.dp(6)); addView(format,gif);
        }
        @Override protected void onMeasure(int w,int h) { super.onMeasure(w,w); }
    }
    @Override public View getView(int n,View convert,ViewGroup parent) {
        Cell cell=convert==null ? new Cell() : (Cell)convert;
        Sticker s=getItem(n);
        boolean selected=a.selected.contains(s.key);
        if (selected) {
            GradientDrawable border=a.rounded(0x1e5747ce,16);
            border.setStroke(a.dp(3),Panel.PURPLE);
            cell.setForeground(border);
        } else cell.setForeground(null);
        cell.badge.setVisibility(selected||s.star||!a.selected.isEmpty()?View.VISIBLE:View.GONE);
        cell.badge.setText(selected?"✓":s.star?"★":"○");
        cell.badge.setTextColor(selected?Panel.WHITE:Panel.INK);
        cell.badge.setBackground(a.rounded(selected?Panel.PURPLE:s.star?Panel.SUN:0xddffffff,14));
        cell.format.setVisibility(s.key.endsWith(".gif")?View.VISIBLE:View.GONE);
        cell.setContentDescription((selected?"已选 ":"")+(s.star?"已收藏 ":"")+s.text+" "+s.tags+" "+s.labels);
        if (!s.key.equals(cell.bound)) {
            cell.bound=s.key;
            Bitmap b=bitmaps.get(s.key);
            cell.image.setImageBitmap(b);
            if(b==null && !loader.isShutdown()) loader.execute(() -> {
                if (!s.key.equals(cell.bound)) return;
                Bitmap decoded=BitmapFactory.decodeFile(a.library.thumb(s.key).getPath());
                if(decoded!=null) {
                    bitmaps.put(s.key,decoded);
                    a.runOnUiThread(() -> {
                        if (s.key.equals(cell.bound)) cell.image.setImageBitmap(decoded);
                    });
                }
            });
        }
        return cell;
    }
}
