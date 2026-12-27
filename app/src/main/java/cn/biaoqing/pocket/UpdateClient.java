package cn.biaoqing.pocket;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;

/** A single, cancellable, user-initiated transfer. Never runs on the UI thread. */
class UpdateClient {
  static final class InvalidApk extends IOException {}

  private final Context app;
  private volatile boolean cancelled;
  private volatile HttpsURLConnection active;

  UpdateClient(Context context) {
    app = context.getApplicationContext();
  }

  void cancel() {
    cancelled = true;
    HttpsURLConnection connection = active;
    if (connection != null) new Thread(connection::disconnect, "Memeo disconnect").start();
  }

  private void requireActive() throws InterruptedIOException {
    if (cancelled) throw new InterruptedIOException("Cancelled");
  }

  static boolean allowed(URL url) {
    if (!"https".equals(url.getProtocol())
        || url.getUserInfo() != null
        || (url.getPort() != -1 && url.getPort() != 443)) return false;
    return switch (url.getHost().toLowerCase(Locale.ROOT)) {
      case "github.com",
              "release-assets.githubusercontent.com",
              "objects.githubusercontent.com",
              "github-releases.githubusercontent.com" ->
          true;
      default -> false;
    };
  }

  InputStream connect(String address) throws IOException {
    URL url = new URL(address);
    for (int hop = 0; hop <= 5; hop++) {
      requireActive();
      if (!allowed(url)) throw new IOException("Unexpected release host");
      HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
      active = c;
      requireActive();
      c.setInstanceFollowRedirects(false);
      c.setUseCaches(false);
      c.setRequestProperty("User-Agent", "Memeo-Android/" + BuildConfig.VERSION_NAME);
      c.setRequestProperty("Accept-Encoding", "identity");
      c.setConnectTimeout(12000);
      c.setReadTimeout(20000);
      int status = c.getResponseCode();
      if (status == 200) return c.getInputStream();
      if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
        String location = c.getHeaderField("Location");
        if (location == null) throw new IOException("Missing redirect");
        url = new URL(url, location);
        closeConnection();
        continue;
      }
      throw new IOException("GitHub HTTP " + status);
    }
    throw new IOException("Too many redirects");
  }

  private void closeConnection() {
    HttpsURLConnection c = active;
    active = null;
    if (c != null) c.disconnect();
  }

  MemeoRelease latest() throws IOException, JSONException {
    try (InputStream in = connect(MemeoRelease.MANIFEST)) {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      byte[] block = new byte[8192];
      int n;
      while ((n = in.read(block)) != -1) {
        requireActive();
        if (bytes.size() + n > 128 * 1024) throw new IOException("Response too large");
        bytes.write(block, 0, n);
      }
      return MemeoRelease.parse(bytes.toString(StandardCharsets.UTF_8.name()));
    } finally {
      closeConnection();
    }
  }

  File download(MemeoRelease release, LongConsumer progress) throws IOException {
    if (release.sha256 == null) throw new InvalidApk();
    File folder = new File(app.getCacheDir(), "verified-updates");
    if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory())
      throw new IOException("Cache unavailable");
    File apk = new File(folder, release.name);
    if (apk.isFile() && apk.length() == release.size) {
      try (InputStream input = new FileInputStream(apk)) {
        transfer(input, null, release, progress);
        verify(apk, release);
        requireActive();
        return apk;
      } catch (InvalidApk badCache) {
        apk.delete();
      }
    }
    File temp = File.createTempFile("download-", ".apk", app.getCacheDir());
    try {
      try (InputStream in = connect(release.url);
          OutputStream out = new BufferedOutputStream(new FileOutputStream(temp))) {
        transfer(in, out, release, progress);
      } finally {
        closeConnection();
      }
      requireActive();
      verify(temp, release);
      requireActive();
      // Only a complete, verified package is ever visible to the update FileProvider.
      if (!temp.renameTo(apk)) throw new IOException("Cannot save APK");
      File[] old = folder.listFiles();
      if (old != null)
        for (File f : old) if (!f.equals(apk) && f.getName().endsWith(".apk")) f.delete();
      return apk;
    } finally {
      temp.delete();
    }
  }

  void transfer(InputStream input, OutputStream output, MemeoRelease release, LongConsumer progress)
      throws IOException {
    MessageDigest sha;
    try {
      sha = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException impossible) {
      throw new AssertionError(impossible);
    }
    byte[] block = new byte[32768];
    long total = 0;
    int count, last = -1;
    while ((count = input.read(block)) != -1) {
      requireActive();
      total += count;
      if (total > release.size) throw new InvalidApk();
      sha.update(block, 0, count);
      if (output != null) output.write(block, 0, count);
      int percent = (int) (100 * total / release.size);
      if (percent != last) {
        last = percent;
        progress.accept(total);
      }
    }
    requireActive();
    if (total != release.size || !hex(sha.digest()).equals(release.sha256)) throw new InvalidApk();
  }

  private static String hex(byte[] bytes) {
    char[] digits = "0123456789abcdef".toCharArray();
    StringBuilder result = new StringBuilder();
    for (byte b : bytes) result.append(digits[(b & 255) >>> 4]).append(digits[b & 15]);
    return result.toString();
  }

  @SuppressWarnings("deprecation")
  void verify(File apk, MemeoRelease release) throws InvalidApk {
    PackageManager pm = app.getPackageManager();
    boolean modern = Build.VERSION.SDK_INT >= 28;
    int flags = modern ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    try {
      PackageInfo installed = pm.getPackageInfo(app.getPackageName(), flags);
      PackageInfo candidate = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
      if (candidate == null
          || !app.getPackageName().equals(candidate.packageName)
          || !release.version.equals(candidate.versionName)
          || (modern ? candidate.getLongVersionCode() : candidate.versionCode)
              != release.versionCode
          || release.versionCode
              <= (modern ? installed.getLongVersionCode() : installed.versionCode)
          || !sameSigners(signers(installed), signers(candidate))) throw new InvalidApk();
    } catch (PackageManager.NameNotFoundException | RuntimeException invalid) {
      throw new InvalidApk();
    }
  }

  @SuppressWarnings("deprecation")
  private static Signature[] signers(PackageInfo info) {
    if (Build.VERSION.SDK_INT >= 28)
      return info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
    return info.signatures;
  }

  static boolean sameSigners(Signature[] installed, Signature[] downloaded) {
    return installed != null
        && installed.length > 0
        && downloaded != null
        && installed.length == downloaded.length
        && new HashSet<>(Arrays.asList(installed)).equals(new HashSet<>(Arrays.asList(downloaded)));
  }
}
