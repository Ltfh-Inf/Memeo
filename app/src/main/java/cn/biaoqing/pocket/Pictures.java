package cn.biaoqing.pocket;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.widget.ImageView;
import java.io.*;

final class Pictures {
  private static Drawable load(Context c, File file, Uri uri, int max, boolean animate)
      throws IOException {
    if (Build.VERSION.SDK_INT >= 28) {
      ImageDecoder.Source source =
          file == null
              ? ImageDecoder.createSource(c.getContentResolver(), uri)
              : ImageDecoder.createSource(file);
      ImageDecoder.OnHeaderDecodedListener size =
          (decoder, info, src) -> {
            int m = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            if (m > max) decoder.setTargetSampleSize((m + max - 1) / max);
          };
      if (!animate)
        return new BitmapDrawable(c.getResources(), ImageDecoder.decodeBitmap(source, size));
      return ImageDecoder.decodeDrawable(source, size);
    }
    BitmapFactory.Options opts = new BitmapFactory.Options();
    opts.inJustDecodeBounds = true;
    for (int pass = 0; pass < 2; pass++) {
      try (InputStream in =
          file == null ? c.getContentResolver().openInputStream(uri) : new FileInputStream(file)) {
        Bitmap bitmap = BitmapFactory.decodeStream(in, null, opts);
        if (bitmap != null) return new BitmapDrawable(c.getResources(), bitmap);
      }
      opts.inJustDecodeBounds = false;
      opts.inSampleSize = 1;
      while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > max)
        opts.inSampleSize *= 2;
    }
    throw new IOException("无法解码图片");
  }

  static void stop(ImageView v) {
    v.setTag(null);
    if (v.getDrawable() instanceof Animatable) ((Animatable) v.getDrawable()).stop();
    v.setImageDrawable(null);
  }

  static void show(ImageView v, File file, Uri uri, int max, boolean animate) {
    stop(v);
    String identity = file == null ? uri.toString() : file.getPath();
    v.setTag(identity);
    Pocket p = Pocket.get(v.getContext());
    p.images.execute(
        () -> {
          if (!identity.equals(v.getTag())) return;
          try {
            Drawable d = load(p, file, uri, max, animate);
            p.main.post(
                () -> {
                  if (!identity.equals(v.getTag())) return;
                  v.setImageDrawable(d);
                  if (animate && d instanceof Animatable) ((Animatable) d).start();
                });
          } catch (Exception ignored) {
            p.main.post(
                () -> {
                  if (identity.equals(v.getTag()))
                    v.setImageResource(android.R.drawable.ic_menu_report_image);
                });
          }
        });
  }
}
