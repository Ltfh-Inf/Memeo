package cn.biaoqing.pocket;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import androidx.core.view.*;
import java.io.File;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;

public final class MainActivity extends Panel {
    private static final int PICK=40,PACK=41;
    private static final String[] TABS={"全部","收藏","最近用过","待标记"};
    Library library;
    final Set<String> selected=new LinkedHashSet<>();
    private List<Sticker> data=Collections.emptyList();
    private LinearLayout tabs, selection, hints;
    private EditText search;
    private TextView info,count,empty,importBtn,remove,clear,chosen;
    private GalleryAdapter adapter;
    private GridView gallery;
    private int tab,request;
    private volatile int filterVersion;
    private boolean demo;
    private Dialog preview;
    private final Runnable refresh=this::reload;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        library=Library.get(this);
        if(saved!=null) tab=saved.getInt("tab");
        layout();
        if (saved!=null) search.setText(saved.getString("q",""));
        if (Intent.ACTION_SEARCH.equals(getIntent().getAction())) quickSearch();
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i); setIntent(i);
        if (Intent.ACTION_SEARCH.equals(i.getAction())) quickSearch();
    }
    private void quickSearch() {
        if (preview!=null) preview.dismiss();
        selected.clear(); tab=0; search.setText(""); chooseTab(0);
        search.postDelayed(() -> {
            search.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);
        },240);
        setIntent(new Intent(this,MainActivity.class));
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("tab",tab); state.putString("q",search.getText().toString());
        super.onSaveInstanceState(state);
    }
    @Override protected void onStart() { super.onStart(); library.listener=refresh; reload(); }
    @Override protected void onStop() {
        if(library.listener==refresh) library.listener=null;
        super.onStop();
    }
    @Override protected void onDestroy() {
        if (preview!=null) preview.dismiss();
        adapter.close(); super.onDestroy();
    }
    @Override public void onBackPressed() {
        if(!selected.isEmpty()) { selected.clear(); updateSelection(); }
        else if (search.length()>0) search.setText("");
        else super.onBackPressed();
    }
    private void layout() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        LinearLayout root=box(true); root.setBackgroundColor(MILK);
        root.setFocusableInTouchMode(true);
        ViewCompat.setOnApplyWindowInsetsListener(root,(v,w) -> {
            androidx.core.graphics.Insets i=w.getInsets(WindowInsetsCompat.Type.systemBars()
                    |WindowInsetsCompat.Type.displayCutout()|WindowInsetsCompat.Type.ime());
            v.setPadding(dp(16)+i.left,i.top+dp(10),dp(16)+i.right,i.bottom+dp(6)); return w;
        });
        LinearLayout header=box(false);
        ImageView logo=new ImageView(this); logo.setImageResource(R.drawable.logo);
        header.addView(logo,dp(37),dp(37)); gap(header,8);
        TextView title=text("表情口袋",23,INK,true); title.setSingleLine();
        fill(header,title,dp(46));
        TextView help=button("?",PALE,SOFT,v->help()); help.setContentDescription("快捷搜图和使用帮助");
        header.addView(help,dp(40),dp(40)); gap(header,8);
        importBtn=button("＋ 导入",PURPLE,WHITE,v->importMenu()); header.addView(importBtn);
        root.addView(header); gap(root,16);
        LinearLayout bar=box(false);
        bar.setBackground(rounded(0xffeeedf3,18)); bar.setPadding(dp(14),0,dp(5),0);
        ImageView glass=new ImageView(this); glass.setImageResource(R.drawable.search);
        bar.addView(glass,dp(22),dp(22));
        search=field("搜配字、画面或心情"); search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,id,e)->{ hideKeyboard(); return true; });
        fill(bar,search,dp(51));
        clear=button("×",Color.TRANSPARENT,SOFT,v->search.setText("")); clear.setTextSize(22);
        clear.setVisibility(View.GONE); clear.setContentDescription("清空搜索");
        bar.addView(clear,dp(42),dp(42));
        root.addView(bar);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c,int a,int b,int d) {}
            public void onTextChanged(CharSequence c,int a,int b,int d) {}
            public void afterTextChanged(Editable e) {
                clear.setVisibility(e.length()>0?View.VISIBLE:View.GONE);
                filter(true);
            }
        });
        hints=box(false); hints.setVisibility(View.GONE);
        hints.addView(text("试试搜",13,SOFT,false));
        for(String hint:new String[]{"猫翻白眼","收到","委屈"}) {
            gap(hints,7);
            TextView chip=button(hint,LILAC,PURPLE,v->{ chooseTab(0); search.setText(hint); hideKeyboard(); });
            chip.setTextSize(13); chip.setPadding(dp(10),0,dp(10),0); hints.addView(chip,WRAP_CONTENT,dp(32));
        }
        block(root,hints,dp(52));
        gap(root,6);
        tabs=box(false); block(root,tabs,dp(44)); drawTabs();
        LinearLayout meta=box(false);
        info=text("正在打开图库…",13,SOFT,false); info.setMaxLines(2);
        fill(meta,info,dp(44)); count=text("",13,SOFT,false); meta.addView(count);
        block(root,meta,dp(44));
        FrameLayout content=new FrameLayout(this);
        gallery=new GridView(this);
        gallery.setNumColumns(Math.max(3,getResources().getConfiguration().screenWidthDp/125));
        gallery.setHorizontalSpacing(dp(8)); gallery.setVerticalSpacing(dp(8));
        gallery.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gallery.setVerticalScrollBarEnabled(false); gallery.setClipToPadding(false);
        gallery.setPadding(0,0,0,dp(16));
        adapter=new GalleryAdapter(this); gallery.setAdapter(adapter);
        gallery.setOnItemClickListener((p,v,n,id)->{
            hideKeyboard(); Sticker s=adapter.getItem(n);
            if(selected.isEmpty()) preview(s); else toggle(s);
        });
        gallery.setOnItemLongClickListener((p,v,n,id)->{ hideKeyboard(); toggle(adapter.getItem(n)); return true; });
        empty=text("",16,SOFT,false); empty.setGravity(Gravity.CENTER); empty.setLineSpacing(dp(6),1f);
        content.addView(gallery); content.addView(empty);
        gallery.setEmptyView(empty);
        root.addView(content,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        selection=box(false); selection.setVisibility(View.GONE);
        chosen=button("",PALE,INK,v->{selected.clear(); updateSelection();});
        fill(selection,chosen,dp(44)); gap(selection,6);
        remove=button("移除",0xffffe9e7,0xffad3826,v->removeSelected()); selection.addView(remove);
        gap(selection,6); selection.addView(button("批量贴标签",PURPLE,WHITE,v->edit(null)));
        block(root,selection,dp(60));
        setContentView(root);
    }
    private void drawTabs() {
        tabs.removeAllViews();
        for(int i=0;i<TABS.length;i++) {
            int which=i;
            TextView chip=button(TABS[i],tab==i?INK:Color.TRANSPARENT,tab==i?WHITE:SOFT,v->chooseTab(which));
            chip.setPadding(0,0,0,0); chip.setTextSize(14); chip.setSelected(tab==i);
            fill(tabs,chip,dp(37));
        }
    }
    private void chooseTab(int i) {
        selected.clear(); updateSelection();
        tab=i; drawTabs(); filter(true);
    }
    private void toggle(Sticker s) {
        if (!selected.remove(s.key)) selected.add(s.key);
        updateSelection();
    }
    private void updateSelection() {
        selection.setVisibility(selected.isEmpty()?View.GONE:View.VISIBLE);
        chosen.setText("取消 · "+selected.size());
        remove.setVisibility(demo?View.GONE:View.VISIBLE);
        adapter.notifyDataSetChanged();
    }
    private void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(),0);
        search.clearFocus();
    }
    void reload() {
        int generation=++request;
        library.reads.execute(() -> {
            List<Sticker> items=library.load();
            runOnUiThread(() -> {
                if(isDestroyed() || generation!=request) return;
                data=items;
                boolean isDemo=!items.isEmpty() && items.get(0).demo();
                if (isDemo!=demo) { selected.clear(); demo=isDemo; updateSelection(); }
                int waiting=0, failed=0;
                for (Sticker s:items) { if(s.status==0) waiting++; if(s.status<0) failed++; }
                importBtn.setEnabled(!library.busy);
                importBtn.setAlpha(library.busy?.5f:1f);
                if (library.busy) info.setText(library.progress);
                else if (waiting>0) info.setText("本机识别中 · 剩余 "+waiting+" 张");
                else if (failed>0) info.setText(failed+" 张识别不完整，点此重试");
                else info.setText(demo?"示例图库 · 导入后自动收起":"我的图库 · 长按可批量贴标签");
                info.setOnClickListener(null);
                if(failed>0 && waiting==0 && !library.busy) info.setOnClickListener(v->{
                    ArrayList<String> retry=new ArrayList<>();
                    for(Sticker s:data) if(s.status<0) retry.add(s.key);
                    library.change(retry,"status",0);
                });
                if (!library.notice.isEmpty()) { toast(library.notice); library.notice=""; }
                filter(false);
            });
        });
    }
    private void filter(boolean top) {
        String q=search.getText().toString().trim();
        hints.setVisibility(demo && q.isEmpty() && tab==0?View.VISIBLE:View.GONE);
        int version=++filterVersion,mode=tab;
        List<Sticker> all=data;
        library.reads.execute(() -> {
            if(version!=filterVersion) return;
            Finder finder=new Finder(q);
            List<Sticker> visible=new ArrayList<>();
            Map<Sticker,Integer> scores=new HashMap<>();
            for(Sticker s:all) {
                if (mode==1&&!s.star || mode==2&&s.used==0 || mode==3&&!s.tags.isEmpty()) continue;
                int score=finder.score(s.index);
                if(score>0) { visible.add(s); scores.put(s,score); }
            }
            if (mode==2) visible.sort((a,b)->Long.compare(b.used,a.used));
            if (!q.isEmpty()) visible.sort((a,b)->Integer.compare(scores.get(b),scores.get(a)));
            runOnUiThread(() -> {
                if(isDestroyed() || version!=filterVersion) return;
                adapter.items=visible; adapter.notifyDataSetChanged();
                if(top) gallery.setSelection(0);
                count.setText(visible.size()+" 张");
                String[] prompts={"点右上角「导入」添加表情","打开表情，点星标收藏","复制或分享过的表情会放在这里","所有表情都贴过标签了"};
                empty.setText(q.isEmpty()?prompts[mode]:"这里没搜到\n试试更短的词，或切换到「全部」");
            });
        });
    }
    private void importMenu() {
        new AlertDialog.Builder(this).setTitle("导入表情")
                .setItems(new String[]{"从相册多选图片","导入带标签的表情包（ZIP）"},(d,which)->{
                    if(which==0) { pick(); return; }
                    chooseTab(0); search.setText(""); hideKeyboard();
                    Intent zip=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                            .addCategory(Intent.CATEGORY_OPENABLE);
                    try { startActivityForResult(zip,PACK); }
                    catch(ActivityNotFoundException e) { toast("没有可用的文件选择器"); }
                }).setNegativeButton("取消",null).show();
    }
    private void pick() {
        chooseTab(0); search.setText(""); hideKeyboard();
        if (Build.VERSION.SDK_INT>=33) {
            Intent photos=new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                    .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX,MediaStore.getPickImagesMaxLimit());
            try { startActivityForResult(photos,PICK); return; } catch (ActivityNotFoundException ignored) { }
        }
        Intent documents=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try { startActivityForResult(documents,PICK); }
        catch (ActivityNotFoundException e) { toast("没有可用的系统选图器"); }
    }
    @Override protected void onActivityResult(int code,int result,Intent intent) {
        super.onActivityResult(code,result,intent);
        if(result!=RESULT_OK || intent==null) return;
        if(code==PACK && intent.getData()!=null) {
            library.importPack(intent.getData()); reload(); return;
        }
        if(code!=PICK) return;
        List<Uri> uris=new ArrayList<>();
        ClipData clip=intent.getClipData();
        if (clip!=null) {
            for(int n=0;n<clip.getItemCount();n++) {
                Uri uri=clip.getItemAt(n).getUri();
                if(uri!=null) uris.add(uri);
            }
        } else if(intent.getData()!=null) uris.add(intent.getData());
        library.importAll(uris); reload();
    }
    private void preview(Sticker s) {
        Dialog d=new Dialog(this);
        preview=d;
        LinearLayout sheet=sheet(d);
        LinearLayout header=box(false);
        fill(header,text(s.demo()?"示例表情":"我的表情",19,INK,true),dp(42));
        boolean[] starred={s.star};
        TextView star=button(s.star?"★ 已收藏":"☆ 收藏",SUN,INK,v->{
            starred[0]=!starred[0];
            library.change(Collections.singleton(s.key),"star",starred[0]?1:0);
            ((TextView)v).setText(starred[0]?"★ 已收藏":"☆ 收藏");
        });
        header.addView(star); gap(header,8);
        TextView done=button("×",PALE,INK,v->d.dismiss()); done.setContentDescription("关闭");
        header.addView(done); sheet.addView(header); gap(sheet,14);
        ImageView image=new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(rounded(MILK,18)); image.setClipToOutline(true);
        image.setContentDescription(s.text+" "+s.tags);
        block(sheet,image,Math.min(dp(320),getResources().getDisplayMetrics().heightPixels*38/100));
        d.setOnDismissListener(x->{
            if(image.getDrawable() instanceof Animatable) ((Animatable)image.getDrawable()).stop();
            image.setImageDrawable(null); preview=null;
        });
        d.show();
        library.reads.execute(()->{
            File f=library.original(s.key);
            Drawable decoded;
            try {
                if(Build.VERSION.SDK_INT>=28) {
                    decoded=ImageDecoder.decodeDrawable(ImageDecoder.createSource(f),(decoder,info,src)->{
                        int m=Math.max(info.getSize().getWidth(),info.getSize().getHeight());
                        if(m>1200) decoder.setTargetSampleSize((m+1199)/1200);
                    });
                } else decoded=new BitmapDrawable(getResources(),Library.decode(f,1200));
            } catch (Exception e) { decoded=new BitmapDrawable(getResources(),Library.decode(library.thumb(s.key),500)); }
            Drawable result=decoded;
            runOnUiThread(()->{
                if(!d.isShowing()) return;
                image.setImageDrawable(result);
                if(result instanceof Animatable) ((Animatable)result).start();
            });
        });
        gap(sheet,12);
        if(!s.text.isEmpty()) {
            sheet.addView(line("配字  "+s.text)); gap(sheet,6);
        }
        if(!s.labels.isEmpty() || s.status==0) {
            sheet.addView(line(s.status==0?"正在识别图中文字和画面…":"识别  "+s.labels)); gap(sheet,6);
        }
        LinearLayout tagRow=box(false);
        fill(tagRow,line(s.tags.isEmpty()?"加上你常用的叫法":s.tags),WRAP_CONTENT);
        tagRow.addView(button(s.tags.isEmpty()?"＋ 标签":"编辑标签",LILAC,PURPLE,v->{d.dismiss();edit(s);}));
        sheet.addView(tagRow); gap(sheet,14);
        LinearLayout actions=box(false);
        fill(actions,button("复制图片",PALE,INK,v->send(s,true,d)),dp(50)); gap(actions,10);
        fill(actions,button("分享原图",PURPLE,WHITE,v->send(s,false,d)),dp(50)); sheet.addView(actions);
        sheet.requestLayout();
    }
    private void send(Sticker s,boolean copy,Dialog d) {
        try {
            Uri uri=library.uri(s.key);
            String mime=PhotoTypes.mime(s.key);
            ClipData clip=new ClipData("表情",new String[]{mime},new ClipData.Item(uri));
            if(copy) {
                getSystemService(ClipboardManager.class).setPrimaryClip(clip);
                if(Build.VERSION.SDK_INT<33) toast("已复制，回到聊天框粘贴");
            } else {

                Intent share=new Intent(Intent.ACTION_SEND).setType(mime)
                        .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                share.setClipData(clip);
                startActivity(Intent.createChooser(share,"分享表情"));
            }
            library.change(Collections.singleton(s.key),"used",System.currentTimeMillis());
            d.dismiss();
        } catch (RuntimeException e) { toast("这个方式暂不可用，请试试"+(copy?"分享原图":"复制图片")); }
    }
    private void edit(Sticker s) {
        boolean batch=s==null;
        EditText input=field("例如  橘猫 翻白眼 无奈");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(300)});
        if(!batch) { input.setText(s.tags); input.setSelection(input.length()); }
        LinearLayout box=box(true);
        box.setPadding(dp(20),dp(12),dp(20),0); input.setBackground(rounded(PALE,13));
        block(box,input,dp(52)); gap(box,10);
        box.addView(line(batch?"为选中的图片追加相同标签，原有标签会保留。":"用空格隔开。写下画面、心情，或你们之间的梗。"));
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(batch?"为 "+selected.size()+" 张表情贴标签":"编辑标签")
                .setView(box).setNegativeButton("取消",null).setPositiveButton("保存",(dialog,which)->{
                    String v=input.getText().toString().trim();
                    if(batch && v.isEmpty()) return;
                    library.change(batch?selected:Collections.singleton(s.key),batch?"append":"tags",v);
                    selected.clear(); updateSelection();
                }).create();
        dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dlg.show(); input.requestFocus();
    }
    private void removeSelected() {
        new AlertDialog.Builder(this).setTitle("移除 "+selected.size()+" 张表情？")
                .setMessage("会删除表情口袋中的副本、标签和收藏。手机相册中的原图会保留。")
                .setNegativeButton("取消",null).setPositiveButton("移除",(d,i)->{
                    library.change(selected,"remove",null); selected.clear(); updateSelection();
                }).show();
    }
    private void help() {
        Dialog d=new Dialog(this);
        LinearLayout sheet=sheet(d);
        sheet.addView(text("聊天时，随手搜表情",21,INK,true)); gap(sheet,15);
        TextView tips=line("从屏幕顶部下拉，编辑快捷开关，把「搜表情」拖到常用区。聊天时点它就能打开搜索。\n\n"
                +"点开表情可复制图片，切回聊天窗口粘贴。如果对方应用不支持图片粘贴，试试「分享原图」。动图能否播放由接收应用决定。\n\n"
                +"导入时请保持应用打开。配字、颜色和部分物体会在本机识别，GIF 识别首帧。心情靠配字和近义词匹配。长按可多选、贴标签或移除副本。\n\n"
                +"只保存你选中的图片副本，不联网。清除应用数据或卸载会移除副本和标签。请保留相册原图。");
        tips.setMaxLines(40); sheet.addView(tips); gap(sheet,16);
        if(Build.VERSION.SDK_INT>=33) {
            block(sheet,button("添加「搜表情」快捷开关",PURPLE,WHITE,v->{
                d.dismiss();
                try {
                    getSystemService(StatusBarManager.class).requestAddTileService(
                            new ComponentName(this,SearchTile.class),"搜表情",Icon.createWithResource(this,R.drawable.search),
                            getMainExecutor(),code->{
                                if(code==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) toast("已添加快捷开关");
                                else if(code==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) toast("快捷开关已存在");
                                else toast("也可下拉编辑快捷开关，手动添加「搜表情」");
                            });
                } catch(RuntimeException e) { toast("请下拉手动添加「搜表情」"); }
            }),dp(48)); gap(sheet,8);
        }
        block(sheet,button("知道了",PALE,INK,v->d.dismiss()),dp(46)); d.show();
    }
}
