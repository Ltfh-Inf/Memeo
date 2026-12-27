package cn.biaoqing.pocket;

import android.content.Context;
import android.os.*;
import java.io.*;
import java.util.function.Supplier;
import org.json.JSONException;

/** Retained across rotation. The only reference to a screen is detached in onPause. */
final class UpdateSession {
  enum State {
    IDLE,
    CHECKING,
    CURRENT,
    AVAILABLE,
    DOWNLOADING,
    READY,
    PERMISSION,
    INSTALL,
    CHECK_ERROR,
    DOWNLOAD_ERROR,
    INVALID,
    INSTALL_ERROR
  }

  private final Handler main = new Handler(Looper.getMainLooper());
  private final Supplier<UpdateClient> clientFactory;
  private UpdateClient job;
  private Runnable listener;
  State state = State.IDLE;
  MemeoRelease release;
  File file;
  long bytes;

  UpdateSession(Context context) {
    this(() -> new UpdateClient(context));
  }

  UpdateSession(Supplier<UpdateClient> factory) {
    clientFactory = factory;
  }

  void observe(Runnable observer) {
    listener = observer;
    if (listener != null) listener.run();
  }

  void show(State next) {
    state = next;
    if (listener != null) listener.run();
  }

  void cancel() {
    if (job != null) job.cancel();
    job = null;
    release = null;
    file = null;
    show(State.IDLE);
  }

  void check() {
    if (job != null) return;
    UpdateClient task = clientFactory.get();
    job = task;
    release = null;
    file = null;
    show(State.CHECKING);
    new Thread(
            () -> {
              try {
                MemeoRelease newest = task.latest();
                boolean newer = MemeoRelease.compare(newest.version, BuildConfig.VERSION_NAME) > 0;
                finish(
                    task,
                    () -> {
                      release = newest;
                      show(newer ? State.AVAILABLE : State.CURRENT);
                    });
              } catch (IOException | JSONException | RuntimeException error) {
                finish(task, () -> show(State.CHECK_ERROR));
              }
            },
            "Memeo check release")
        .start();
  }

  void download() {
    if (job != null || release == null || release.sha256 == null) return;
    MemeoRelease target = release;
    UpdateClient task = clientFactory.get();
    job = task;
    file = null;
    bytes = 0;
    show(State.DOWNLOADING);
    new Thread(
            () -> {
              try {
                File verified =
                    task.download(
                        target,
                        received ->
                            main.post(
                                () -> {
                                  if (job != task) return;
                                  bytes = received;
                                  if (listener != null) listener.run();
                                }));
                finish(
                    task,
                    () -> {
                      file = verified;
                      show(State.READY);
                    });
              } catch (UpdateClient.InvalidApk invalid) {
                finish(task, () -> show(State.INVALID));
              } catch (IOException | RuntimeException error) {
                finish(task, () -> show(State.DOWNLOAD_ERROR));
              }
            },
            "Memeo download update")
        .start();
  }

  private void finish(UpdateClient task, Runnable result) {
    main.post(
        () -> {
          if (job != task) return;
          job = null;
          result.run();
        });
  }
}
