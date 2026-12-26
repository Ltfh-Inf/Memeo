package cn.biaoqing.pocket;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;

import androidx.core.content.FileProvider;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serial writes keep import, duplicate detection and deletion consistent across rotations. */
final class Library extends SQLiteOpenHelper {
    private static Library current;
    static synchronized Library get(Context c) {
        if (current==null) current=new Library(c.getApplicationContext());
        return current;
    }
    private final Context app;
    private final File originals, thumbnails;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final ExecutorService analysis = Executors.newSingleThreadExecutor();
    final ExecutorService reads = Executors.newSingleThreadExecutor();
    volatile boolean busy;
    volatile String progress="";
    volatile String notice="";
    Runnable listener;

    private Library(Context context) {
        super(context, "pocket.db", null, 1);
        app=context;
        originals=new File(app.getFilesDir(),"originals");
        thumbnails=new File(app.getFilesDir(),"thumbs");
        work.execute(() -> {
            originals.mkdirs();
            thumbnails.mkdirs();
            try { seed(); } catch (Exception e) { notice="示例载入失败，仍可导入自己的表情"; }
            refresh();
            scan();
        });
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE stickers (key TEXT PRIMARY KEY,name TEXT NOT NULL,caption TEXT DEFAULT '',"+
                "labels TEXT DEFAULT '',tags TEXT DEFAULT '',star INTEGER DEFAULT 0,status INTEGER DEFAULT 0,"+
                "used INTEGER DEFAULT 0,demo INTEGER DEFAULT 0)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int from,int to) { }
    private final java.util.concurrent.atomic.AtomicBoolean scheduled=new java.util.concurrent.atomic.AtomicBoolean();
    private final Runnable update=() -> { scheduled.set(false); if (listener!=null) listener.run(); };
    private void refresh() {
        if (scheduled.compareAndSet(false,true)) main.postDelayed(update, 110);
    }

    List<Sticker> load() {
        ArrayList<Sticker> list=new ArrayList<>();
        try (Cursor cur=getReadableDatabase().rawQuery(
                "SELECT key,name,caption,labels,tags,star,status,used FROM stickers "+
                "WHERE demo=(NOT EXISTS(SELECT 1 FROM stickers WHERE demo=0)) ORDER BY rowid DESC",null)) {
            while (cur.moveToNext()) {
                list.add(new Sticker(cur.getString(0),cur.getString(1),cur.getString(2),cur.getString(3),
                        cur.getString(4), cur.getInt(5)!=0,cur.getInt(6),cur.getLong(7)));
            }
        }
        return list;
    }
    File original(String key) { return new File(originals,key); }
    File thumb(String key) { return new File(thumbnails,key+".jpg"); }
    Uri uri(String key) { return FileProvider.getUriForFile(app,app.getPackageName()+".files",original(key)); }

    private void seed() throws IOException {
        if (countWhere("demo=1") == 9) return;
        String[] captions={"无语了","收到","爱你呀","哈哈哈哈","委屈","吃瓜","真的假的","累了","好耶"};
        String[] tags={"橘猫 翻白眼 无语 叹气 黄色","小狗 敬礼 好的 礼貌 蓝色","兔子 爱心 抱抱 粉色",
                "青蛙 大笑 笑哭 躺着 绿色","海豹 大哭 流泪 可怜 紫色","黑猫 西瓜 围观 偷看 粉色",
                "猫头鹰 问号 怀疑 蓝色","鸭子 睡觉 趴着 摆烂 橙色","仓鼠 开心 撒花 欢呼 黄色"};
        Bitmap sheet;
        try(InputStream in=app.getAssets().open("demo.png")) { sheet=BitmapFactory.decodeStream(in); }
        int w=sheet.getWidth()/3, h=sheet.getHeight()/3;
        for (int i=8; i>=0; i--) {
            String key="demo"+i+".png";
            Bitmap frame=Bitmap.createBitmap(sheet,i%3*w+1,i/3*h+1,w-2,h-2);
            save(frame,original(key),Bitmap.CompressFormat.PNG);
            makeThumb(frame,key);
            frame.recycle();
            ContentValues row=new ContentValues();
            row.put("key",key); row.put("name","示例"); row.put("caption",captions[i]);
            row.put("tags",tags[i]); row.put("demo",1); row.put("status",1);
            getWritableDatabase().insertWithOnConflict("stickers",null,row,SQLiteDatabase.CONFLICT_IGNORE);
        }
        sheet.recycle();
    }
    private long countWhere(String where) {
        return android.database.DatabaseUtils.queryNumEntries(getReadableDatabase(),"stickers",where);
    }
    private static void save(Bitmap b,File file,Bitmap.CompressFormat format) throws IOException {
        try (OutputStream out=new BufferedOutputStream(new FileOutputStream(file))) {
            if (!b.compress(format,90,out)) throw new IOException("图片写入失败");
        }
    }
    private void makeThumb(Bitmap b,String key) throws IOException {
        float factor=Math.min(1f,344f/Math.max(b.getWidth(),b.getHeight()));
        int w=Math.max(1,Math.round(b.getWidth()*factor)), h=Math.max(1,Math.round(b.getHeight()*factor));
        Bitmap t=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(t);
        c.drawColor(Color.WHITE);
        c.drawBitmap(b,null,new Rect(0,0,w,h),new Paint(Paint.FILTER_BITMAP_FLAG));
        save(t,thumb(key),Bitmap.CompressFormat.JPEG); t.recycle();
    }
    static Bitmap decode(File f,int cap) {
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inJustDecodeBounds=false;
        o.inSampleSize=1;
        while (Math.max(o.outWidth,o.outHeight)/o.inSampleSize>cap) o.inSampleSize*=2;
        return BitmapFactory.decodeFile(f.getPath(),o);
    }
    private String filename(Uri uri) {
        try (Cursor c=app.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if (c!=null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (RuntimeException ignored) { }
        return "";
    }
    private boolean add(Uri uri) throws Exception {
        if (!"content".equals(uri.getScheme())) throw new IOException("无效图片");
        try (InputStream in=app.getContentResolver().openInputStream(uri)) {
            return add(in,filename(uri),"",null);
        }
    }
    boolean add(InputStream in,String name,String tags,String expected) throws Exception {
        File tmp=new File(app.getCacheDir(),"importing.tmp");
        try {
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            try (OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))) {
                if (in==null) throw new IOException("无法打开图片");
                byte[] buf=new byte[65536];
                int n;
                long total=0;
                while ((n=in.read(buf))!=-1) {
                    total+=n;
                    if (total>64L*1024*1024) throw new IOException("文件超过 64 MB");
                    out.write(buf,0,n); hash.update(buf,0,n);
                }
            }
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(tmp.getPath(),o);
            if (o.outWidth<=0 || o.outHeight<=0 || o.outMimeType==null) throw new IOException("未知格式");
            String ext=PhotoTypes.extension(o.outMimeType);
            StringBuilder hex=new StringBuilder();
            for (byte b:hash.digest()) hex.append(Integer.toHexString(256+(b&255)).substring(1));
            if(expected!=null && !expected.equals(hex.toString())) throw new IOException("文件校验失败");
            String key=hex+"."+ext;
            if (android.database.DatabaseUtils.queryNumEntries(getReadableDatabase(),
                    "stickers","key=?",new String[]{key})>0) {
                if (!tags.isEmpty()) getWritableDatabase().execSQL(
                        "UPDATE stickers SET tags=? WHERE key=? AND tags=''",new Object[]{tags,key});
                return false;
            }
            Bitmap b=decode(tmp,1024);
            if (b==null) throw new IOException("无法解码");
            try { makeThumb(b,key); } finally { b.recycle(); }
            if (!tmp.renameTo(original(key))) throw new IOException("写入失败");
            ContentValues row=new ContentValues();
            row.put("key",key); row.put("name",name); row.put("tags",tags);
            try { getWritableDatabase().insertOrThrow("stickers",null,row); }
            catch (RuntimeException e) { original(key).delete(); thumb(key).delete(); throw e; }
            return true;
        } finally { tmp.delete(); }
    }
    void importPack(Uri uri) {
        if (busy || !"content".equals(uri.getScheme())) return;
        busy=true;
        work.execute(() -> {
            int[] added={0}, processed={0};
            try(InputStream in=app.getContentResolver().openInputStream(uri)) {
                PocketArchive.read(in,(stream,file,tags,hash,index,total)->{
                    progress="导入带标签的表情 "+index+" / "+total;
                    if(add(stream,file,tags,hash)) added[0]++;
                    processed[0]++;
                    refresh();
                });
                notice="已处理 "+processed[0]+" 张，新增 "+added[0]+" 张，保留已有标签";
            } catch(Exception e) {
                notice="已导入 "+added[0]+" 张后停止，请检查表情口袋 ZIP 文件和可用空间";
            } finally {
                busy=false; progress=""; refresh(); scan();
            }
        });
    }
    void importAll(List<Uri> uris) {
        if (busy || uris.isEmpty()) return;
        busy=true;
        work.execute(() -> {
            int count=0,duplicate=0,error=0;
            for (Uri uri:uris) {
                progress="正在导入 "+(count+duplicate+error+1)+" / "+uris.size();
                try { if (add(uri)) count++; else duplicate++; }
                catch (Exception e) { error++; }
                refresh();
                if(count==1 || (count>0 && count%20==0)) scan();
            }
            notice="新增 "+count+" 张"+(duplicate>0?"，跳过 "+duplicate+" 张重复图":"")+
                    (error>0?"，"+error+" 张失败，请检查格式、大小和剩余空间":"");
            busy=false; progress="";
            scan(); refresh();
        });
    }
    void change(Collection<String> keys, String field, Object value) {
        List<String> ids=new ArrayList<>(keys);
        work.execute(() -> {
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try {
                for (String id:ids) {
                    if ("remove".equals(field)) db.delete("stickers","key=? AND demo=0",new String[]{id});
                    else if ("append".equals(field))
                        db.execSQL("UPDATE stickers SET tags=trim(tags||' '||?) WHERE key=?",new Object[]{value,id});
                    else if (Arrays.asList("used","tags","star","status").contains(field))
                        db.execSQL("UPDATE stickers SET "+field+"=? WHERE key=?",new Object[]{value,id});
                }
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
            if ("remove".equals(field)) for (String id:ids) if (!id.startsWith("demo")) {
                original(id).delete(); thumb(id).delete();
            }
            if ("status".equals(field)) scan();
            refresh();
        });
    }
    private void scan() {
        analysis.execute(() -> {
            if (countWhere("status=0")==0) return;
            try (Recognizer r=new Recognizer()) {
                for (;;) {
                    String key;
                    try(Cursor c=getReadableDatabase().rawQuery("SELECT key FROM stickers WHERE status=0 LIMIT 1",null)) {
                        if (!c.moveToFirst()) break;
                        key=c.getString(0);
                    }
                    ContentValues v=new ContentValues();
                    try { r.analyze(original(key),v); }
                    catch(Exception e) { v.put("status",-1); }
                    getWritableDatabase().update("stickers",v,"key=?",new String[]{key});
                    refresh();
                }
            } catch (Exception e) {
                getWritableDatabase().execSQL("UPDATE stickers SET status=-1 WHERE status=0");
                refresh();
            }
        });
    }
}
