package cn.biaoqing.pocket;

import java.util.Locale;
import java.util.regex.*;
import org.json.*;

/** Only stable releases from this repository, with URLs derived from the version. */
final class MemeoRelease {
  static final String SITE = "https://github.com/Ltfh-Inf/Memeo/releases";
  static final String API = "https://api.github.com/repos/Ltfh-Inf/Memeo/releases/latest";
  private static final Pattern VERSION =
      Pattern.compile("v?([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})");
  private static final Pattern DETAILS =
      Pattern.compile("(?is)<details\\b[^>]*>\\s*<summary>(.*?)</summary>(.*?)</details>");
  final String tag, version, body, name, page, url;
  final long size;
  final String sha256;

  private MemeoRelease(String tag, String body, JSONArray assets) {
    this.tag = tag;
    this.version = tag.startsWith("v") ? tag.substring(1) : tag;
    this.body = body;
    page = SITE + "/tag/" + tag;
    name = "Memeo-" + version + ".apk";
    url = SITE + "/download/" + tag + "/" + name;
    String digest = null;
    long bytes = 0;
    for (int i = 0; i < assets.length(); i++) {
      JSONObject asset = assets.optJSONObject(i);
      if (asset == null
          || !name.equals(asset.optString("name"))
          || !"uploaded".equals(asset.optString("state"))
          || !url.equals(asset.optString("browser_download_url"))) continue;
      long length = asset.optLong("size", 0);
      String hash = asset.optString("digest", "");
      if (length > 0 && length <= 128L * 1024 * 1024 && hash.matches("sha256:[0-9a-fA-F]{64}")) {
        digest = hash.substring(7).toLowerCase(Locale.ROOT);
        bytes = length;
        break;
      }
    }
    size = bytes;
    sha256 = digest;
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

  static MemeoRelease parse(String json) throws JSONException {
    JSONObject release = new JSONObject(json);
    if (release.getBoolean("draft") || release.getBoolean("prerelease"))
      throw new JSONException("Not a stable release");
    String tag = release.getString("tag_name");
    if (!VERSION.matcher(tag).matches()) throw new JSONException("Invalid release tag");
    String body = release.isNull("body") ? "" : release.getString("body");
    return new MemeoRelease(tag, body, release.getJSONArray("assets"));
  }

  // Release notes are plain text. Keep headings and bullets but omit links, assets and checksums.
  String notes(Locale locale) {
    String text = body.substring(0, Math.min(32768, body.length())).replace("\r", "");
    text = text.replaceAll("(?s)<!--.*?-->", "");
    Matcher m = DETAILS.matcher(text);
    String localized = null, english = null;
    while (m.find()) {
      String label = m.group(1).toLowerCase(Locale.ROOT);
      if (label.contains("english")) english = m.group(2);
      if ("ja".equals(locale.getLanguage()) && label.contains("日本語")) localized = m.group(2);
      if ("zh".equals(locale.getLanguage())) {
        boolean traditional =
            "Hant".equals(locale.getScript())
                || "TW".equals(locale.getCountry())
                || "HK".equals(locale.getCountry());
        if (label.contains(traditional ? "繁體" : "简体")) localized = m.group(2);
      }
    }
    if (localized == null && !"zh".equals(locale.getLanguage())) localized = english;
    text = localized != null ? localized : m.replaceAll("");
    StringBuilder lines = new StringBuilder();
    boolean code = false;
    for (String raw : text.split("\n")) {
      String line = raw.trim();
      if (line.startsWith("```")) {
        code = !code;
        continue;
      }
      if (code
          || line.startsWith("|")
          || line.startsWith("![")
          || line.equals("---")
          || line.startsWith("http")) continue;
      if (line.startsWith("#")
          && line.toLowerCase(Locale.ROOT).matches(".*(download|下载|下載|ダウンロード|sha-256).*")) break;
      if (line.startsWith("安装请选")
          || line.startsWith("**Installation:")
          || line.startsWith("[使用说明]")) continue;
      line =
          line.replaceAll("^#{1,6}\\s*", "")
              .replaceAll("^[*+-]\\s+", "• ")
              .replaceAll("\\[([^\\]\\n]{1,160})\\]\\([^)]{1,1024}\\)", "$1")
              .replaceAll("<[^>\\n]{1,200}>", "")
              .replace("**", "")
              .replace("`", "")
              .trim();
      if (line.isEmpty()) continue;
      if (lines.length() > 0) lines.append('\n');
      lines.append(line);
      if (lines.length() > 5000) break;
    }
    return lines.length() > 5000 ? lines.substring(0, 5000) + "…" : lines.toString();
  }
}
