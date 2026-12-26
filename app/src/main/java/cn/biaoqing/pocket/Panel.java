package cn.biaoqing.pocket;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;

abstract class Panel extends Activity {
    static final int INK=0xff252338, SOFT=0xff696878, PURPLE=0xff5747ce, LILAC=0xffebe8ff,
            MILK=0xfffafaf7, WHITE=Color.WHITE, PALE=0xffefefec, SUN=0xffffe899;
    int dp(int x) { return Math.round(getResources().getDisplayMetrics().density*x); }
    LinearLayout box(boolean vertical) {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if (!vertical) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    GradientDrawable rounded(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius));
        return d;
    }
    TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL); t.setIncludeFontPadding(false);
        if(bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    TextView button(String s,int back,int color,View.OnClickListener click) {
        TextView b=text(s,15,color,true);
        b.setGravity(Gravity.CENTER); b.setPadding(dp(13),0,dp(13),0); b.setMinHeight(dp(42));
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x23000000),
                rounded(back,15),null));
        b.setFocusable(true); b.setOnClickListener(click);
        return b;
    }
    EditText field(String hint) {
        EditText f=new EditText(this);
        f.setTextSize(16); f.setTextColor(INK); f.setHintTextColor(0xff807f90); f.setHint(hint);
        f.setSingleLine(); f.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        f.setBackground(null);
        f.setPadding(dp(10),0,dp(6),0);
        return f;
    }
    void fill(LinearLayout l,View v,int height) {
        l.addView(v,new LinearLayout.LayoutParams(0,height,1));
    }
    void block(LinearLayout l, View v,int height) {
        l.addView(v,new LinearLayout.LayoutParams(MATCH_PARENT,height));
    }
    void gap(LinearLayout l,int size) {
        l.addView(new Space(this),dp(size),dp(size));
    }
    void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }
    LinearLayout sheet(Dialog dialog) {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView sc=new ScrollView(this);
        LinearLayout inner=box(true);
        inner.setPadding(dp(20),dp(16),dp(20),dp(24));
        inner.setBackground(rounded(WHITE,26));
        sc.addView(inner);
        dialog.setContentView(sc);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.getWindow().setGravity(Gravity.BOTTOM);
        dialog.getWindow().setLayout(Math.min(dp(520),getResources().getDisplayMetrics().widthPixels), WRAP_CONTENT);
        dialog.setCanceledOnTouchOutside(true);
        return inner;
    }
    TextView line(String s) {
        TextView v=text(s,14,SOFT,false);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setMaxLines(3); v.setLineSpacing(dp(3),1f);
        return v;
    }
}
