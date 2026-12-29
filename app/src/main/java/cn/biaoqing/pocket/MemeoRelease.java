package cn.biaoqing.pocket;

import android.os.Build;
import java.util.Locale;
import java.util.regex.*;
import org.json.*;

/** Only stable releases from this repository. The manifest never supplies download URLs. */
final class MemeoRelease {
  static final String PROJECT = "https://github.com/Ltfh-Inf/Memeo";
  static final String SITE = PROJECT + "/releases";
  static final String MANIFEST = SITE + "/latest/download/version.json";
  private static final Pattern VERSION =
      Pattern.compile("([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})");
  final String version, name, page, url;
  final String abi;
  final boolean noCompatibleApk;
  final int versionCode;
  final long size;
  final String sha256;
  private final JSONObject changelog;

  private MemeoRelease(JSONObject json) throws JSONException {
    if (json.optBoolean("draft") || json.optBoolean("prerelease"))
      throw new JSONException("Not a stable release");
    version = json.getString("version");
    long code = positiveInteger(json.opt("versionCode"));
    if (!VERSION.matcher(version).matches() || code == 0 || code > Integer.MAX_VALUE)
      throw new JSONException("Invalid release version");
    versionCode = (int) code;
    page = SITE + "/tag/v" + version;
    changelog = json.optJSONObject("changelog");

    // Only manifests without "apks" use the original single-APK format.
    // Never combine metadata from one APK with another APK's filename.
    JSONObject asset = json;
    JSONObject apks = json.optJSONObject("apks");
    abi = preferredAbi(apks);
    noCompatibleApk = apks != null && apks.length() > 0 && abi == null;
    if (json.has("apks")) asset = abi == null ? null : apks.optJSONObject(abi);

    // Keep the release page accessible if the APK metadata cannot be verified.
    long length = asset == null ? 0 : positiveInteger(asset.opt("size"));
    Object hash = asset == null ? null : asset.opt("sha256");
    if (length > 0
        && length <= 128L * 1024 * 1024
        && hash instanceof String digest
        && digest.matches("[0-9a-fA-F]{64}")) {
      name = "Memeo-" + version + (abi == null ? "" : "-" + abi) + ".apk";
      url = SITE + "/download/v" + version + "/" + name;
      sha256 = digest.toLowerCase(Locale.ROOT);
      size = length;
    } else {
      name = null;
      url = null;
      sha256 = null;
      size = 0;
    }
  }

  // Android lists the ABIs this OS can actually run, in preference order.
  private static String preferredAbi(JSONObject apks) {
    if (apks == null) return null;
    for (String abi : Build.SUPPORTED_ABIS) {
      if (("arm64-v8a".equals(abi) || "armeabi-v7a".equals(abi)) && apks.has(abi)) return abi;
    }
    return null;
  }

  private static long positiveInteger(Object value) {
    if (!(value instanceof Integer || value instanceof Long)) return 0;
    return Math.max(0, ((Number) value).longValue());
  }

  static int compare(String a, String b) throws JSONException {
    Matcher left = VERSION.matcher(a), right = VERSION.matcher(b);
    if (!left.matches() || !right.matches()) throw new JSONException("Invalid stable version");
    for (int i = 1; i <= 3; i++) {
      int diff = Integer.compare(Integer.parseInt(left.group(i)), Integer.parseInt(right.group(i)));
      if (diff != 0) return diff;
    }
    return 0;
  }

  boolean isNewer() throws JSONException {
    int order = compare(version, BuildConfig.VERSION_NAME);
    if (order != Integer.compare(versionCode, BuildConfig.VERSION_CODE))
      throw new JSONException("Inconsistent release version");
    return order > 0;
  }

  static MemeoRelease parse(String json) throws JSONException {
    return new MemeoRelease(new JSONObject(json));
  }

  String notes(Locale locale) {
    if (changelog == null) return "";
    String key =
        switch (AppLanguage.from(locale)) {
          case HANS -> "zh-CN";
          case HANT -> "zh-TW";
          case JA -> "ja";
          default -> "en";
        };
    String text = note(key);
    if (text.isEmpty() && key.equals("zh-TW")) text = note("zh-CN");
    if (text.isEmpty()) text = note("en");
    return text.isEmpty() ? note("zh-CN") : text;
  }

  private String note(String key) {
    if (!(changelog.opt(key) instanceof String value)) return "";
    String text = value.trim();
    return text.length() > 5000 ? text.substring(0, 5000) + "…" : text;
  }
}
