package cn.biaoqing.pocket;

import ai.onnxruntime.OrtException;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.Build;
import android.os.SystemClock;
import androidx.exifinterface.media.ExifInterface;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeoutException;

/** The model files stay in the APK and are opened only when a new image needs OCR. */
final class OfflineText implements TextScan.Reader {
  private final Pocket app;
  private PaddleOcr engine;

  OfflineText(Pocket app) {
    this.app = app;
  }

  static boolean enabled(Context context) {
    return context
        .getSharedPreferences("photo_import", Context.MODE_PRIVATE)
        .getBoolean("recognize_text", true);
  }

  static void setEnabled(Context context, boolean enabled) {
    context
        .getSharedPreferences("photo_import", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("recognize_text", enabled)
        .apply();
  }

  @Override
  public String read(File file) throws Exception {
    Bitmap frame = Pictures.still(app, file, 2048);
    try {
      if (frame.getWidth() < 32 || frame.getHeight() < 32) return "";
      if (Build.VERSION.SDK_INT < 28) frame = orient(frame, file);
      if (engine == null) {
        try {
          engine = new PaddleOcr(app.getAssets());
        } catch (OrtException | IOException init) {
          throw new IllegalStateException("Could not initialize offline text recognition", init);
        }
      }
      OutlinedText.Reading first = engine.recognize(frame, SystemClock.elapsedRealtime() + 12000);
      if (!first.retry()) return first.text;
      try {
        Bitmap mask = OutlinedText.mask(frame);
        if (mask != null) {
          try {
            OutlinedText.Reading second =
                engine.recognize(mask, SystemClock.elapsedRealtime() + 2000);
            if (first.prefer(second)) return second.text;
          } finally {
            mask.recycle();
          }
        }
      } catch (TimeoutException | OrtException | RuntimeException | OutOfMemoryError ignored) {
        // A failed optional retry must not discard the original text.
      }
      return first.text;
    } finally {
      frame.recycle();
    }
  }

  // ImageDecoder already honors EXIF. BitmapFactory on Android 8 needs a rotation.
  private static Bitmap orient(Bitmap src, File file) {
    try {
      int rotation = new ExifInterface(file).getRotationDegrees();
      if (rotation == 0) return src;
      Matrix m = new Matrix();
      m.setRotate(rotation);
      Bitmap oriented = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
      if (oriented != src) src.recycle();
      return oriented;
    } catch (IOException ignored) {
      return src;
    }
  }

  @Override
  public void close() {
    if (engine != null) {
      PaddleOcr done = engine;
      engine = null;
      // TextScan finishes on the UI thread. Release native sessions on an image worker.
      app.images.execute(done::close);
    }
  }
}
