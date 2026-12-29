package cn.biaoqing.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.TimeUnit;

/** Main-thread policy for home-screen reminders. Manual checks never consult it. */
final class AutoUpdates {
  private final SharedPreferences settings;

  AutoUpdates(Context context) {
    settings = context.getSharedPreferences("auto_updates", Context.MODE_PRIVATE);
  }

  boolean enabled() {
    return settings.getBoolean("enabled", true);
  }

  void setEnabled(boolean enabled) {
    settings.edit().putBoolean("enabled", enabled).apply();
  }

  // Reserve before starting the request. Offline launches and rotations also count.
  boolean reserve(long now) {
    if (!enabled()) return false;
    long later = settings.getLong("remind_after", 0);
    // If the device clock has moved back, don't silence updates indefinitely.
    if (now < later && later - now <= TimeUnit.DAYS.toMillis(3)) return false;
    long day = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();
    if (settings.getLong("last_day", Long.MIN_VALUE) == day) return false;
    settings.edit().putLong("last_day", day).remove("remind_after").apply();
    return true;
  }

  boolean shouldShow(MemeoRelease release) {
    return enabled() && release.versionCode > settings.getInt("skip_through", 0);
  }

  void skip(MemeoRelease release) {
    settings.edit().putInt("skip_through", release.versionCode).apply();
  }

  void remindLater(long now) {
    settings.edit().putLong("remind_after", now + TimeUnit.DAYS.toMillis(3)).apply();
  }
}
