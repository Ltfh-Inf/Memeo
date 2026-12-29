package cn.biaoqing.pocket;

import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Pocket extends Application {
  final ExecutorService writes = Executors.newSingleThreadExecutor();
  final ExecutorService reads = Executors.newSingleThreadExecutor();
  final ExecutorService images = Executors.newFixedThreadPool(3);
  final Handler main = new Handler(Looper.getMainLooper());
  Catalog catalog;
  OcrSettings ocr;
  java.util.function.Supplier<OcrClient> newOcrClient = () -> new OcrClient(this);
  java.util.function.Supplier<TextScan.Reader> newTextReader = () -> new OfflineText(this);
  java.util.function.Supplier<UpdateClient> newUpdateClient = () -> new UpdateClient(this);
  final java.util.Set<Runnable> changes = new java.util.HashSet<>();

  void changed() {
    main.post(
        () -> {
          for (Runnable r : changes) r.run();
        });
  }

  static Pocket get(Context c) {
    return (Pocket) c.getApplicationContext();
  }

  @Override
  public void onCreate() {
    super.onCreate();
    AppLanguage.migrate(this);
    ocr = new OcrSettings(this);
    catalog = new Catalog(this);
    writes.execute(
        () -> {
          // Drop this release's cached installer once the upgrade has actually taken effect.
          for (String suffix : new String[] {"", "-arm64-v8a", "-armeabi-v7a"}) {
            java.io.File installed =
                new java.io.File(
                    getCacheDir(),
                    "verified-updates/Memeo-" + BuildConfig.VERSION_NAME + suffix + ".apk");
            if (installed.isFile()) installed.delete();
          }
          java.io.File[] files =
              getCacheDir()
                  .listFiles(
                      (dir, name) ->
                          name.startsWith("incoming-")
                              || (name.startsWith("download-") && name.endsWith(".apk")));
          if (files != null)
            for (java.io.File f : files)
              if (f.lastModified() < System.currentTimeMillis() - 3600000L) f.delete();
        });
  }
}
