package cn.biaoqing.pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import androidx.exifinterface.media.ExifInterface;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.MlKit;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** One bundled recognizer per queue. Initialization and decoding run on an image worker. */
final class OfflineText implements TextScan.Reader {
  private static boolean initialized;
  private final Pocket app;
  private TextRecognizer recognizer;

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

  private static synchronized void initialize(Context app) {
    if (!initialized) {
      MlKit.initialize(app);
      initialized = true;
    }
  }

  @Override
  public String read(File file) throws Exception {
    if (recognizer == null) {
      initialize(app);
      recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
    }
    // ImageDecoder applies EXIF orientation on API 28+. The older BitmapFactory does not.
    int rotation = Build.VERSION.SDK_INT >= 28 ? 0 : rotation(file);
    Bitmap frame = Pictures.still(app, file, 2048);
    if (frame.getWidth() < 32 || frame.getHeight() < 32) {
      frame.recycle();
      return "";
    }
    var task = recognizer.process(InputImage.fromBitmap(frame, rotation));
    try {
      return Tasks.await(task, 12, TimeUnit.SECONDS).getText();
    } finally {
      // A timed-out task may still be reading the bitmap.
      if (task.isComplete()) frame.recycle();
    }
  }

  private static int rotation(File file) {
    try {
      return new ExifInterface(file).getRotationDegrees();
    } catch (IOException ignored) {
      return 0;
    }
  }

  @Override
  public void close() {
    if (recognizer != null) recognizer.close();
  }
}
