package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.core.view.*;

final class Ui {
  static final int INK = 0xff222039,
      MUTED = 0xff706e84,
      VIOLET = 0xff5745cd,
      TINT = 0xffefebff,
      BG = 0xfff7f7fc,
      WHITE = Color.WHITE,
      SOFT = 0xfff0eff6,
      GOLD = 0xffffe690;
  final Context c;

  Ui(Context context) {
    c = context;
  }

  int dp(int x) {
    return Math.round(c.getResources().getDisplayMetrics().density * x);
  }

  LinearLayout box(boolean vertical) {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
    if (!vertical) l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  GradientDrawable round(int color, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(r));
    return g;
  }

  TextView text(String label, int size, int color, boolean bold) {
    TextView v = new TextView(c);
    v.setText(label);
    v.setTextColor(color);
    v.setTextSize(size);
    if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setIncludeFontPadding(false);
    v.setLineSpacing(dp(3), 1);
    return v;
  }

  TextView button(String label, int back, int color, View.OnClickListener listener) {
    TextView v = text(label, 15, color, true);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(44));
    v.setPadding(dp(14), 0, dp(14), 0);
    v.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x22000000), round(back, 15), null));
    v.setOnClickListener(listener);
    v.setFocusable(true);
    return v;
  }

  EditText input(String hint) {
    EditText e = new EditText(c);
    e.setTextSize(16);
    e.setTextColor(INK);
    e.setHintTextColor(0xff807f90);
    e.setHint(hint);
    e.setSingleLine();
    e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    e.setBackground(null);
    e.setPadding(dp(8), 0, dp(5), 0);
    return e;
  }

  void change(EditText e, Runnable r) {
    e.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(Editable s) {
            r.run();
          }
        });
  }

  void gap(LinearLayout l, int px) {
    l.addView(new Space(c), dp(px), dp(px));
  }

  void fill(LinearLayout l, View v, int h) {
    l.addView(v, new LinearLayout.LayoutParams(0, h, 1));
  }

  void block(LinearLayout l, View v, int h) {
    l.addView(v, new LinearLayout.LayoutParams(MATCH_PARENT, h));
  }

  void weight(LinearLayout l, View v) {
    l.addView(v, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
  }

  void toast(String msg) {
    Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
  }

  void root(Activity a, View root) {
    WindowCompat.setDecorFitsSystemWindows(a.getWindow(), false);
    WindowCompat.getInsetsController(a.getWindow(), a.getWindow().getDecorView())
        .setAppearanceLightNavigationBars(true);
    ViewCompat.setOnApplyWindowInsetsListener(
        root,
        (v, w) -> {
          androidx.core.graphics.Insets i =
              w.getInsets(
                  WindowInsetsCompat.Type.systemBars()
                      | WindowInsetsCompat.Type.displayCutout()
                      | WindowInsetsCompat.Type.ime());
          v.setPadding(i.left + dp(17), i.top + dp(12), i.right + dp(17), i.bottom + dp(12));
          return w;
        });
    root.setFocusableInTouchMode(true);
    root.setBackgroundColor(BG);
    a.setContentView(root);
  }

  ImageView logo(int id) {
    ImageView img = new ImageView(c);
    img.setImageResource(id);
    return img;
  }

  ImageButton iconButton(int image, int label, View.OnClickListener click) {
    ImageButton button = new ImageButton(c);
    button.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x20000000), round(SOFT, 15), null));
    button.setPadding(0, 0, 0, 0);
    button.setImageResource(image);
    button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    button.setContentDescription(c.getString(label));
    button.setOnClickListener(click);
    return button;
  }

  HorizontalScrollView strip(LinearLayout row) {
    HorizontalScrollView scroll = new HorizontalScrollView(c);
    scroll.setHorizontalScrollBarEnabled(false);
    scroll.addView(row, new HorizontalScrollView.LayoutParams(WRAP_CONTENT, MATCH_PARENT));
    return scroll;
  }

  TextView chip(String s, boolean active, View.OnClickListener click) {
    TextView v = button(s, active ? VIOLET : TINT, active ? WHITE : VIOLET, click);
    v.setPadding(dp(12), 0, dp(12), 0);
    v.setTextSize(14);
    v.setMaxWidth(dp(220));
    v.setSingleLine();
    v.setEllipsize(TextUtils.TruncateAt.END);
    return v;
  }

  LinearLayout navGroup() {
    LinearLayout links = box(true);
    links.setBackground(round(WHITE, 20));
    links.setClipToOutline(true);
    return links;
  }

  void navLink(LinearLayout links, int id, int label, int icon, Runnable open) {
    navLink(links, id, label, icon, R.drawable.ic_info_next, open);
  }

  void navLink(LinearLayout links, int id, int label, int icon, int endIcon, Runnable open) {
    if (links.getChildCount() > 0) {
      View divider = new View(c);
      divider.setBackgroundColor(SOFT);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(1));
      lp.setMarginStart(dp(54));
      lp.setMarginEnd(dp(16));
      links.addView(divider, lp);
    }
    TextView row = button(c.getString(label), Color.TRANSPARENT, INK, v -> open.run());
    row.setId(id);
    row.setTextSize(16);
    row.setMinHeight(dp(62));
    row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    row.setPaddingRelative(dp(18), dp(12), dp(16), dp(12));
    row.setCompoundDrawablePadding(dp(14));
    row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, endIcon, 0);
    block(links, row, WRAP_CONTENT);
  }

  LinearLayout pageHeading(Activity screen, int title, int backId) {
    LinearLayout header = box(false);
    ImageButton back = iconButton(R.drawable.ic_back, R.string.back, v -> screen.finish());
    back.setId(backId);
    header.addView(back, dp(44), dp(44));
    gap(header, 14);
    TextView text = text(c.getString(title), 22, INK, true);
    text.setMinHeight(dp(50));
    fill(header, text, WRAP_CONTENT);
    return header;
  }
}
