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
  boolean importing;
  private Sticker pending;
  private long selectedAt;

  void offerToKeyboard(Sticker item) {
    pending = item;
    selectedAt = android.os.SystemClock.elapsedRealtime();
    main.postDelayed(
        () -> {
          if (pending == item) pending = null;
        },
        30000L);
  }

  Sticker takeOffer() {
    Sticker result = pending;
    pending = null;
    return android.os.SystemClock.elapsedRealtime() - selectedAt < 30000L ? result : null;
  }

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
    catalog = new Catalog(this);
    writes.execute(
        () -> {
          java.io.File[] files =
              getCacheDir().listFiles((dir, name) -> name.startsWith("incoming-"));
          if (files != null)
            for (java.io.File f : files)
              if (f.lastModified() < System.currentTimeMillis() - 3600000L) f.delete();
        });
  }
}
