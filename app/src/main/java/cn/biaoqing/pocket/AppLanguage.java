package cn.biaoqing.pocket;

import android.app.LocaleManager;
import android.content.*;
import android.content.res.Configuration;
import android.os.*;
import java.util.Locale;

/** Keep names in their own language so the picker is usable after an accidental switch. */
enum AppLanguage {
  SYSTEM("", null, R.id.language_system),
  HANS("zh-Hans", "简体中文", R.id.language_hans),
  HANT("zh-Hant", "繁體中文", R.id.language_hant),
  EN("en", "English", R.id.language_en),
  JA("ja", "日本語", R.id.language_ja);

  final String tag;
  final int id;
  private final String name;
  private static final String KEY = "language_tag";

  AppLanguage(String tag, String name, int id) {
    this.tag = tag;
    this.name = name;
    this.id = id;
  }

  String label(Context context) {
    return this == SYSTEM ? context.getString(R.string.follow_system) : name;
  }

  static SharedPreferences legacyPrefs(Context context) {
    return context.getSharedPreferences("app_locale", Context.MODE_PRIVATE);
  }

  static AppLanguage from(Locale locale) {
    if (locale == null) return SYSTEM;
    return switch (locale.getLanguage()) {
      case "en" -> EN;
      case "ja" -> JA;
      case "zh" -> {
        String script = locale.getScript();
        String region = locale.getCountry();
        yield "Hant".equals(script)
                || (script.isEmpty()
                    && ("TW".equals(region) || "HK".equals(region) || "MO".equals(region)))
            ? HANT
            : HANS;
      }
      default -> SYSTEM;
    };
  }

  static AppLanguage selected(Context context) {
    if (Build.VERSION.SDK_INT >= 33) {
      LocaleList locales = context.getSystemService(LocaleManager.class).getApplicationLocales();
      return locales.isEmpty() ? SYSTEM : from(locales.get(0));
    }
    return legacySelection(context);
  }

  private static AppLanguage legacySelection(Context context) {
    String saved = legacyPrefs(context).getString(KEY, "");
    for (AppLanguage language : values()) if (language.tag.equals(saved)) return language;
    return SYSTEM;
  }

  void apply(Context context) {
    if (Build.VERSION.SDK_INT >= 33) {
      context
          .getSystemService(LocaleManager.class)
          .setApplicationLocales(
              this == SYSTEM ? LocaleList.getEmptyLocaleList() : LocaleList.forLanguageTags(tag));
    } else {
      SharedPreferences.Editor editor = legacyPrefs(context).edit();
      if (this == SYSTEM) editor.remove(KEY);
      else editor.putString(KEY, tag);
      editor.apply();
    }
  }

  // Android 13 and up owns persistence, including changes made in system settings.
  static void migrate(Context app) {
    if (Build.VERSION.SDK_INT < 33 || !legacyPrefs(app).contains(KEY)) return;
    AppLanguage old = legacySelection(app);
    if (old != SYSTEM && selected(app) == SYSTEM) old.apply(app);
    legacyPrefs(app).edit().remove(KEY).apply();
  }

  static Context localized(Context base) {
    if (Build.VERSION.SDK_INT >= 33) return base;
    return legacySelection(base).wrap(base);
  }

  Context wrap(Context base) {
    if (this == SYSTEM) return base;
    Configuration override = new Configuration();
    override.setLocales(LocaleList.forLanguageTags(tag));
    return base.createConfigurationContext(override);
  }
}
