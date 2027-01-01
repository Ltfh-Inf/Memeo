package cn.biaoqing.pocket;

import static android.Manifest.permission.*;
import static android.content.pm.PackageManager.*;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.widget.*;

/** Optional Android 12+ media management. Saving still requests writes for exact items. */
final class MediaAccess {
  private static final int PHOTOS = 101, MANAGE = 102;
  private static final String HIDE = "hide_media_guide";
  private final Screen screen;
  private int waiting;
  private boolean handled, checked;
  private AlertDialog dialog;
  private CheckBox skip;
  private Runnable editor;

  MediaAccess(Screen screen, Bundle state) {
    this.screen = screen;
    if (state != null) {
      waiting = state.getInt("mediaWaiting");
      handled = state.getBoolean("mediaHandled");
      checked = state.getBoolean("mediaChecked");
    }
  }

  void save(Bundle state) {
    state.putInt("mediaWaiting", waiting);
    state.putBoolean("mediaHandled", handled);
    if (skip != null) state.putBoolean("mediaChecked", skip.isChecked());
  }

  void close() {
    editor = null;
    if (dialog != null) dialog.dismiss();
  }

  // Some devices expose only the media management list, others also accept package:.
  private Intent settings() {
    if (Build.VERSION.SDK_INT < 31) return null;
    Intent intent =
        new Intent(
            Settings.ACTION_REQUEST_MANAGE_MEDIA,
            Uri.fromParts("package", screen.getPackageName(), null));
    try {
      for (int i = 0; i < 2; i++) {
        ResolveInfo target =
            screen
                .getPackageManager()
                .resolveActivity(intent, MATCH_DEFAULT_ONLY | MATCH_SYSTEM_ONLY);
        if (target != null && target.activityInfo != null && target.activityInfo.exported)
          return intent.setPackage(target.activityInfo.packageName);
        intent.setData(null);
      }
    } catch (RuntimeException unavailable) {
      // A vendor may not provide public access to this setting.
    }
    return null;
  }

  boolean supported() {
    return settings() != null;
  }

  private boolean managed() {
    try {
      return Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(screen);
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  private String readPermission() {
    return Build.VERSION.SDK_INT >= 33 ? READ_MEDIA_IMAGES : READ_EXTERNAL_STORAGE;
  }

  private boolean photoAccess() {
    return Build.VERSION.SDK_INT >= 31
        && screen.checkSelfPermission(readPermission()) == PERMISSION_GRANTED
        && screen.checkSelfPermission(ACCESS_MEDIA_LOCATION) == PERMISSION_GRANTED;
  }

  int status() {
    if (!managed()) return R.string.media_off;
    return photoAccess() ? R.string.media_on : R.string.media_partial;
  }

  private SharedPreferences preferences() {
    return screen.getSharedPreferences("photo_import", Context.MODE_PRIVATE);
  }

  void beforeMove(Runnable next) {
    // Results can arrive before or after the selected files reload on rotation.
    if (waiting != 0) {
      editor = next;
    } else if (handled || preferences().getBoolean(HIDE, false) || !supported() || managed()) {
      next.run();
    } else {
      editor = next;
      explain(true);
    }
  }

  void fromSettings() {
    if (waiting != 0 || dialog != null) return;
    if (managed() && photoAccess()) openSettings();
    else explain(false);
  }

  private void explain(boolean importing) {
    Ui ui = screen.ui;
    LinearLayout body = ui.box(true);
    body.setPadding(ui.dp(24), ui.dp(14), ui.dp(24), ui.dp(6));
    TextView detail = ui.text(screen.getString(R.string.media_explanation), 15, Ui.INK, false);
    detail.setLineSpacing(ui.dp(4), 1);
    body.addView(detail);
    if (importing) {
      ui.gap(body, 8);
      skip = new CheckBox(screen);
      skip.setId(R.id.media_skip);
      skip.setChecked(checked);
      skip.setText(R.string.media_skip);
      skip.setTextSize(14);
      skip.setTextColor(Ui.INK);
      skip.setMinHeight(ui.dp(48));
      body.addView(skip);
    }
    ScrollView content = new ScrollView(screen);
    content.addView(body);
    AlertDialog.Builder prompt =
        new AlertDialog.Builder(screen)
            .setTitle(R.string.media_title)
            .setView(content)
            .setNegativeButton(
                importing ? R.string.media_later : R.string.cancel, (d, which) -> decide(false))
            .setPositiveButton(R.string.media_allow, (d, which) -> decide(true))
            .setOnCancelListener(d -> decide(false));
    if (!importing && managed())
      prompt.setNeutralButton(R.string.media_settings, (d, which) -> openSettings());
    dialog = prompt.create();
    dialog.setOnDismissListener(d -> dialog = null);
    dialog.show();
  }

  private void decide(boolean proceed) {
    if (screen.isFinishing() || screen.isDestroyed()) return;
    handled = true;
    if (skip != null && skip.isChecked()) preferences().edit().putBoolean(HIDE, true).apply();
    if (!proceed || Build.VERSION.SDK_INT < 31) {
      finish();
    } else if (photoAccess()) {
      if (managed()) finish();
      else openSettings();
    } else {
      String[] permissions =
          Build.VERSION.SDK_INT >= 34
              ? new String[] {
                readPermission(), READ_MEDIA_VISUAL_USER_SELECTED, ACCESS_MEDIA_LOCATION
              }
              : new String[] {readPermission(), ACCESS_MEDIA_LOCATION};
      waiting = PHOTOS;
      try {
        screen.requestPermissions(permissions, PHOTOS);
      } catch (RuntimeException unavailable) {
        failed();
      }
    }
  }

  void onPermissionsResult(int code) {
    if (code != PHOTOS || waiting != PHOTOS) return;
    // "Selected photos only" is sufficient for some imports, not for the shortcut.
    if (!photoAccess()) {
      if (screen instanceof SettingsActivity)
        screen.ui.toast(screen.getString(R.string.media_need_photos));
      finish();
    } else if (managed()) finish();
    else openSettings();
  }

  private void openSettings() {
    Intent intent = settings();
    if (intent != null) {
      waiting = MANAGE;
      try {
        screen.startActivityForResult(intent, MANAGE);
        return;
      } catch (RuntimeException unavailable) {
        // Continue with the standard per-item system flow.
      }
    }
    failed();
  }

  void onActivityResult(int code) {
    // Settings may return RESULT_CANCELED even when the user granted access.
    if (code == MANAGE && waiting == MANAGE) finish();
  }

  private void failed() {
    screen.ui.toast(screen.getString(R.string.media_unavailable));
    finish();
  }

  private void finish() {
    waiting = 0;
    Runnable next = editor;
    editor = null;
    if (next != null && !screen.isFinishing() && !screen.isDestroyed()) next.run();
  }
}
