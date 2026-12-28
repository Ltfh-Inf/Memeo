package cn.biaoqing.pocket;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.widget.ImageView;
import java.io.*;
import java.nio.ByteBuffer;

final class Pictures {
  static Bitmap still(Context context, File file, int max) throws IOException {
    return ((BitmapDrawable) load(context, file, null, max, false)).getBitmap();
  }

  private static Drawable load(Context c, File file, Uri uri, int max, boolean animate)
      throws IOException {
    if (Build.VERSION.SDK_INT >= 28) {
      ImageDecoder.Source source =
          file == null
              ? ImageDecoder.createSource(c.getContentResolver(), uri)
              : ImageDecoder.createSource(file);
      ImageDecoder.OnHeaderDecodedListener size =
          (decoder, info, src) -> {
            // The drag shadow can be drawn on a software canvas.
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int m = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            if (m > max) {
              if (animate) {
                float scale = max / (float) m;
                decoder.setTargetSize(
                    Math.max(1, Math.round(info.getSize().getWidth() * scale)),
                    Math.max(1, Math.round(info.getSize().getHeight() * scale)));
              } else decoder.setTargetSampleSize((m + max - 1) / max);
            }
          };
      try {
        if (!animate)
          return new BitmapDrawable(c.getResources(), ImageDecoder.decodeBitmap(source, size));
        return ImageDecoder.decodeDrawable(source, size);
      } catch (IOException | RuntimeException unsupported) {
        // Some providers expose only a sequential stream. Retry without a file descriptor
        // before falling back to a still image. Bound the extra allocation for quick swipes.
        if (animate) {
          try (InputStream in =
              file == null
                  ? c.getContentResolver().openInputStream(uri)
                  : new FileInputStream(file)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            for (int n; (n = in.read(chunk)) != -1; ) {
              if (bytes.size() + n > 8 * 1024 * 1024) throw new IOException("图片过大");
              bytes.write(chunk, 0, n);
            }
            return ImageDecoder.decodeDrawable(
                ImageDecoder.createSource(ByteBuffer.wrap(bytes.toByteArray())), size);
          } catch (IOException | RuntimeException ignored) {
            // Still thumbnails can use the sampled BitmapFactory path below.
          }
        }
      }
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
      if (pass == 0
          && animate
          && Build.VERSION.SDK_INT < 28
          && "image/gif".equals(opts.outMimeType)
          && (long) opts.outWidth * opts.outHeight <= 4000000L) {
        try (InputStream in =
            file == null
                ? c.getContentResolver().openInputStream(uri)
                : new FileInputStream(file)) {
          Movie movie = Movie.decodeStream(in);
          if (movie != null && movie.duration() > 0) return new LegacyGif(movie);
        } catch (IOException | RuntimeException ignored) {
          // Fall back to a static image on older devices.
        }
      }
      opts.inSampleSize = 1;
      while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > max)
        opts.inSampleSize *= 2;
    }
    throw new IOException("无法解码图片");
  }

  /** Android 8 does not have AnimatedImageDrawable. Draw only while a preview is visible. */
  private static final class LegacyGif extends Drawable implements Animatable {
    private final Movie movie;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Runnable next = this::invalidateSelf;
    private long startTime;
    private boolean running;

    LegacyGif(Movie movie) {
      this.movie = movie;
    }

    @Override
    public int getIntrinsicWidth() {
      return movie.width();
    }

    @Override
    public int getIntrinsicHeight() {
      return movie.height();
    }

    @Override
    public int getOpacity() {
      return PixelFormat.TRANSLUCENT;
    }

    @Override
    public void setAlpha(int alpha) {
      paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
      paint.setColorFilter(filter);
    }

    @Override
    public void start() {
      running = true;
      startTime = SystemClock.uptimeMillis();
      invalidateSelf();
    }

    @Override
    public void stop() {
      running = false;
      unscheduleSelf(next);
    }

    @Override
    public boolean isRunning() {
      return running;
    }

    @Override
    public void draw(Canvas canvas) {
      long now = SystemClock.uptimeMillis();
      movie.setTime((int) ((now - startTime) % movie.duration()));
      Rect b = getBounds();
      canvas.save();
      canvas.translate(b.left, b.top);
      canvas.scale(b.width() / (float) movie.width(), b.height() / (float) movie.height());
      movie.draw(canvas, 0, 0, paint);
      canvas.restore();
      if (running) scheduleSelf(next, now + 32);
    }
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
                  if (v.getDrawable() instanceof Animatable) ((Animatable) v.getDrawable()).stop();
                  if (d instanceof LegacyGif)
                    v.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null);
                  v.setImageDrawable(d);
                  if (animate && d instanceof Animatable) {
                    if (Build.VERSION.SDK_INT >= 28 && d instanceof AnimatedImageDrawable)
                      ((AnimatedImageDrawable) d)
                          .setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    ((Animatable) d).start();
                  }
                });
          } catch (Exception ignored) {
            p.main.post(
                () -> {
                  if (identity.equals(v.getTag())) {
                    v.setTag(null);
                    v.setImageResource(android.R.drawable.ic_menu_report_image);
                  }
                });
          }
        });
  }
}
