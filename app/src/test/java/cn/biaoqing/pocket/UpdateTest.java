package cn.biaoqing.pocket;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w393dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UpdateTest {
  private Pocket app;
  private static final String HASH =
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
  private static final String PREVIEW = "• 优化多个关键词的匹配顺序。\n• 改善动图预览的流畅度。";
  private static final int CURRENT_CODE = BuildConfig.VERSION_CODE;
  private static final String NEXT = nextVersion();

  private static String nextVersion() {
    String current = BuildConfig.VERSION_NAME;
    int start = current.lastIndexOf('.') + 1;
    return current.substring(0, start) + (Integer.parseInt(current.substring(start)) + 1);
  }

  @Before
  public void init() {
    app = Pocket.get(RuntimeEnvironment.getApplication());
  }

  @After
  public void close() {
    app.reads.shutdownNow();
    app.writes.shutdownNow();
    app.images.shutdownNow();
    app.catalog.close();
  }

  private JSONObject metadata(String version, String body, long size) throws JSONException {
    int order = MemeoRelease.compare(version, BuildConfig.VERSION_NAME);
    JSONObject notes = new JSONObject().put("zh-CN", body);
    if (!body.isEmpty()) {
      notes
          .put("zh-TW", "• 改善關鍵字搜尋。")
          .put("en", "• Improve keyword search.\n• Smooth out GIF previews.")
          .put("ja", "• 検索とプレビューの改善");
    }
    return new JSONObject()
        .put("version", version)
        .put("versionCode", CURRENT_CODE + order)
        .put("size", size)
        .put("sha256", HASH)
        .put("changelog", notes);
  }

  private MemeoRelease release(String version, String text, long size) throws JSONException {
    return MemeoRelease.parse(metadata(version, text, size).toString());
  }

  @Test
  public void versionsAndReleaseValidation() throws Exception {
    assertTrue(MemeoRelease.compare("0.2.10", "0.2.9") > 0);
    assertTrue(MemeoRelease.compare("0.10.0", "0.9.99") > 0);
    assertEquals(0, MemeoRelease.compare("0.2.40", "0.2.40"));
    assertTrue(MemeoRelease.compare("0.2.39", "0.2.40") < 0);
    for (String tag : new String[] {"1.0", "1.0.0-rc.1", "v2.3.4/other", "1.2.1234567890", "1..2"})
      assertThrows(JSONException.class, () -> MemeoRelease.compare(tag, "0.2.40"));
    for (String field : new String[] {"draft", "prerelease"})
      assertThrows(
          JSONException.class,
          () -> MemeoRelease.parse(metadata(NEXT, "", 3).put(field, true).toString()));
    assertThrows(JSONException.class, () -> MemeoRelease.parse("{}"));
    for (Object value : new Object[] {0, -1, 1.5, "45", 4294967297L, JSONObject.NULL}) {
      JSONObject json = metadata(NEXT, "", 3).put("versionCode", value);
      assertThrows(JSONException.class, () -> MemeoRelease.parse(json.toString()));
    }
    for (String value : new String[] {"v1.0.0", "1.2.3/other", "1.0.0-beta", "1.2"}) {
      JSONObject json = metadata(NEXT, "", 3).put("version", value);
      assertThrows(JSONException.class, () -> MemeoRelease.parse(json.toString()));
    }
    assertTrue(release(NEXT, "", 3).isNewer());
    assertFalse(release(BuildConfig.VERSION_NAME, "", 3).isNewer());
    for (String version : new String[] {NEXT, "0.1.0"}) {
      JSONObject json = metadata(version, "", 3).put("versionCode", CURRENT_CODE);
      assertThrows(JSONException.class, () -> MemeoRelease.parse(json.toString()).isNewer());
    }
  }

  @Test
  public void versionFileIsTheOnlyLookupAndHasABoundedSize() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    byte[] valid = metadata(NEXT, PREVIEW, 3).toString().getBytes(StandardCharsets.UTF_8);
    AtomicReference<byte[]> response = new AtomicReference<>(valid);
    UpdateClient client =
        new UpdateClient(app) {
          @Override
          InputStream connect(String address) {
            calls.incrementAndGet();
            assertEquals(
                "https://github.com/Ltfh-Inf/Memeo/releases/latest/download/version.json", address);
            return new ByteArrayInputStream(response.get());
          }
        };
    assertEquals(PREVIEW, client.latest().notes(Locale.CHINA));
    response.set(new byte[128 * 1024 + 1]);
    assertThrows(IOException.class, client::latest);
    response.set("<html>not found</html>".getBytes(StandardCharsets.UTF_8));
    assertThrows(JSONException.class, client::latest);
    assertEquals(3, calls.get());
  }

  @Test
  public void armDownloadsUseTheSelectedFilenameSizeAndDigest() throws Exception {
    JSONObject json = armRelease();
    byte[] manifest = json.toString().getBytes(StandardCharsets.UTF_8);
    List<String> requests = new ArrayList<>();
    UpdateClient client =
        new UpdateClient(app) {
          @Override
          InputStream connect(String address) {
            requests.add(address);
            if (address.equals(MemeoRelease.MANIFEST)) return new ByteArrayInputStream(manifest);
            String payload = address.endsWith("-arm64-v8a.apk") ? "abcd" : "abc";
            return new ByteArrayInputStream(payload.getBytes(StandardCharsets.UTF_8));
          }

          @Override
          void verify(File apk, MemeoRelease release) {
            // The signer check has its own test. Exercise the real download and digest checks here.
            assertEquals(release.size, apk.length());
          }
        };
    for (String[] abis : new String[][] {{"arm64-v8a", "armeabi-v7a"}, {"armeabi-v7a"}}) {
      ShadowBuild.setSupportedAbis(abis);
      MemeoRelease target = client.latest();
      assertTrue(target.isNewer());
      assertEquals(PREVIEW, target.notes(Locale.CHINA));
      assertEquals(abis[0], target.abi);
      assertEquals("arm64-v8a".equals(abis[0]) ? 4 : 3, target.size);
      String name = "Memeo-" + NEXT + "-" + abis[0] + ".apk";
      File file = client.download(target, ignored -> {});
      assertEquals(name, file.getName());
      assertEquals(
          Arrays.asList(
              MemeoRelease.MANIFEST, MemeoRelease.SITE + "/download/v" + NEXT + "/" + name),
          requests);
      requests.clear();
    }
  }

  private JSONObject armRelease() throws JSONException {
    JSONObject json = metadata(NEXT, PREVIEW, 3);
    json.remove("sha256");
    json.remove("size");
    JSONObject apks =
        new JSONObject()
            .put("armeabi-v7a", new JSONObject().put("size", 3).put("sha256", HASH))
            .put(
                "arm64-v8a",
                new JSONObject()
                    .put("size", 4)
                    .put(
                        "sha256",
                        "88d4266fd4e6338d13b845fcf289579d209c897823b9217da3e161936f031589")
                    .put("url", "https://example.org/bad")
                    .put("name", "../bad.apk"));
    return json.put("apks", apks);
  }

  @Test
  public void onlyAndroidSupportedAbisAreEligibleAndSingleApksStillWork() throws Exception {
    JSONObject json = armRelease();
    json.getJSONObject("apks").remove("arm64-v8a");
    ShadowBuild.setSupportedAbis(new String[] {"arm64-v8a", "armeabi-v7a"});
    assertEquals("armeabi-v7a", MemeoRelease.parse(json.toString()).abi);
    for (String[] abis : new String[][] {{"arm64-v8a"}, {"x86_64", "x86"}, {}}) {
      ShadowBuild.setSupportedAbis(abis);
      MemeoRelease mismatch = MemeoRelease.parse(json.toString());
      assertTrue(mismatch.noCompatibleApk);
      assertNull(mismatch.sha256);
      assertNull(mismatch.url);
      MemeoRelease legacy = release(NEXT, PREVIEW, 3);
      assertNull(legacy.abi);
      assertEquals("Memeo-" + NEXT + ".apk", legacy.name);
      assertEquals(HASH, legacy.sha256);
    }
  }

  @Test
  public void invalidSplitMetadataNeverFallsBackToAnotherHashOrApk() throws Exception {
    ShadowBuild.setSupportedAbis(new String[] {"arm64-v8a", "armeabi-v7a"});
    JSONObject json = armRelease().put("size", 3).put("sha256", HASH);
    JSONObject apks = json.getJSONObject("apks");
    for (Object invalid :
        new Object[] {
          JSONObject.NULL,
          "bad",
          new JSONObject(),
          new JSONObject().put("size", 3).put("sha256", "bad"),
          new JSONObject().put("size", 129L * 1024 * 1024).put("sha256", HASH)
        }) {
      apks.put("arm64-v8a", invalid);
      MemeoRelease bad = MemeoRelease.parse(json.toString());
      assertNull(bad.sha256);
      assertNull(bad.url);
      assertEquals(0, bad.size);
      assertEquals(MemeoRelease.SITE + "/tag/v" + NEXT, bad.page);
    }
    for (Object invalid : new Object[] {JSONObject.NULL, "bad", new JSONObject()}) {
      assertNull(MemeoRelease.parse(json.put("apks", invalid).toString()).sha256);
    }
  }

  @Test
  public void malformedAssetKeepsOnlyTheCanonicalWebPage() throws Exception {
    JSONObject json =
        metadata(NEXT, "", 3)
            .put("url", "https://example.org/bad")
            .put("page", "https://example.org/bad")
            .put("name", "../bad.apk");
    MemeoRelease safe = MemeoRelease.parse(json.toString());
    assertEquals("https://github.com/Ltfh-Inf/Memeo/releases/tag/v" + NEXT, safe.page);
    assertEquals("Memeo-" + NEXT + ".apk", safe.name);
    assertEquals(MemeoRelease.SITE + "/download/v" + NEXT + "/" + safe.name, safe.url);
    for (Object bad : new Object[] {JSONObject.NULL, "3", 3.5, 0, -1, 129L * 1024 * 1024}) {
      assertNull(MemeoRelease.parse(json.put("size", bad).toString()).sha256);
    }
    json.put("size", 3);
    for (Object bad :
        new Object[] {JSONObject.NULL, HASH + "0", HASH.substring(1), "sha256:" + HASH}) {
      assertNull(MemeoRelease.parse(json.put("sha256", bad).toString()).sha256);
    }
    assertEquals(
        HASH,
        MemeoRelease.parse(json.put("sha256", HASH.toUpperCase(Locale.ROOT)).toString()).sha256);
    assertFalse(UpdateClient.allowed(new URL("https://api.github.com/repos/test")));
    assertTrue(UpdateClient.allowed(new URL("https://release-assets.githubusercontent.com/file")));
    for (String bad :
        new String[] {
          "http://github.com/test",
          "https://github.com.evil.example/test",
          "https://evil.example@github.com/test",
          "https://github.com:44/test"
        }) assertFalse(UpdateClient.allowed(new URL(bad)));
  }

  @Test
  public void localizedPlainTextNotesAndFallbacks() throws Exception {
    MemeoRelease r = release(NEXT, PREVIEW, 3);
    assertEquals(PREVIEW, r.notes(Locale.CHINA));
    assertEquals("• 改善關鍵字搜尋。", r.notes(Locale.forLanguageTag("zh-Hant")));
    assertEquals(r.notes(Locale.TAIWAN), r.notes(Locale.forLanguageTag("zh-HK")));
    assertEquals("• 検索とプレビューの改善", r.notes(Locale.JAPAN));
    assertTrue(r.notes(Locale.ENGLISH).startsWith("• Improve"));
    assertEquals(r.notes(Locale.ENGLISH), r.notes(Locale.FRANCE));
    JSONObject json = metadata(NEXT, PREVIEW, 3);
    json.getJSONObject("changelog").put("zh-TW", "  ").put("ja", JSONObject.NULL);
    MemeoRelease partial = MemeoRelease.parse(json.toString());
    assertEquals(PREVIEW, partial.notes(Locale.TAIWAN));
    assertEquals(r.notes(Locale.ENGLISH), partial.notes(Locale.JAPANESE));
    json.remove("changelog");
    assertEquals("", MemeoRelease.parse(json.toString()).notes(Locale.CHINA));
  }

  @Test
  public void transferChecksByteCountDigestAndCancellation() throws Exception {
    UpdateClient task = new UpdateClient(app);
    MemeoRelease r = release(NEXT, "", 3);
    AtomicLong bytes = new AtomicLong();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    task.transfer(new ByteArrayInputStream("abc".getBytes()), out, r, bytes::set);
    assertEquals("abc", out.toString());
    assertEquals(3, bytes.get());
    for (String bad : new String[] {"ab", "abcd", "def"})
      assertThrows(
          UpdateClient.InvalidApk.class,
          () -> task.transfer(new ByteArrayInputStream(bad.getBytes()), null, r, bytes::set));
    task.cancel();
    assertThrows(
        InterruptedIOException.class,
        () -> task.transfer(new ByteArrayInputStream("abc".getBytes()), null, r, bytes::set));
  }

  private PackageInfo info(String name, int version, int key) {
    PackageInfo p = new PackageInfo();
    p.packageName = name;
    p.versionName = NEXT;
    p.versionCode = version;
    p.signatures = new Signature[] {new Signature(new byte[] {(byte) key})};
    if (Build.VERSION.SDK_INT >= 28) {
      p.signingInfo = new SigningInfo();
      Shadows.shadowOf(p.signingInfo).setSignatures(p.signatures);
    }
    return p;
  }

  @Test
  public void candidateMustUpgradeTheSameAppAndSigner() throws Exception {
    UpdateClient task = new UpdateClient(app);
    File apk = new File(app.getCacheDir(), "candidate.apk");
    String pkg = app.getPackageName();
    var pm = Shadows.shadowOf(app.getPackageManager());
    PackageInfo current = pm.getInternalMutablePackageInfo(pkg);
    PackageInfo orig = info(pkg, CURRENT_CODE, 1);
    current.signatures = orig.signatures;
    current.versionCode = CURRENT_CODE;
    if (Build.VERSION.SDK_INT >= 28) current.signingInfo = orig.signingInfo;
    MemeoRelease target = release(NEXT, "", 3);
    for (PackageInfo bad :
        new PackageInfo[] {
          info("other.package", CURRENT_CODE + 1, 1),
          info(pkg, CURRENT_CODE, 1),
          info(pkg, CURRENT_CODE - 1, 1),
          info(pkg, CURRENT_CODE + 1, 2),
          info(pkg, CURRENT_CODE + 2, 1)
        }) {
      pm.setPackageArchiveInfo(apk.getAbsolutePath(), bad);
      assertThrows(UpdateClient.InvalidApk.class, () -> task.verify(apk, target));
    }
    pm.setPackageArchiveInfo(apk.getAbsolutePath(), info(pkg, CURRENT_CODE + 1, 1));
    assertThrows(UpdateClient.InvalidApk.class, () -> task.verify(apk, release("9.9.9", "", 3)));
    task.verify(apk, target);
    assertFalse(UpdateClient.sameSigners(null, orig.signatures));
  }

  @Test
  @Config(sdk = 26)
  public void oreoUsesLegacySignatures() throws Exception {
    candidateMustUpgradeTheSameAppAndSigner();
  }

  @Test
  public void automaticCheckLimitsApplyAcrossRestartsAndOfflineDays() throws Exception {
    AutoUpdates prefs = new AutoUpdates(app);
    long now =
        java.time.LocalDate.of(2026, 1, 1)
            .atTime(23, 59)
            .atZone(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli();
    assertTrue(prefs.enabled());
    assertTrue(prefs.reserve(now));
    assertFalse(new AutoUpdates(app).reserve(now + 5000));
    assertTrue(prefs.reserve(now + 60000));
    long later = now + 65000;
    prefs.remindLater(later);
    assertFalse(new AutoUpdates(app).reserve(later + TimeUnit.HOURS.toMillis(72) - 1));
    assertTrue(prefs.reserve(later + TimeUnit.HOURS.toMillis(72)));
    prefs.setEnabled(false);
    assertFalse(new AutoUpdates(app).reserve(later + TimeUnit.DAYS.toMillis(5)));
    prefs.setEnabled(true);
    assertTrue(prefs.reserve(later + TimeUnit.DAYS.toMillis(5)));
  }

  private ActivityController<MainActivity> home() {
    EntryActivity.accept(app);
    new AlbumDouble().install(app);
    return Robolectric.buildActivity(MainActivity.class).setup().visible().windowFocusChanged(true);
  }

  private UpdateSession homeSession(MainActivity home) {
    return ReflectionHelpers.getField(home, "updates");
  }

  @Test
  public void automaticReminderSkipsOnlyThisReleaseAndManualChecksStillWork() throws Exception {
    AtomicInteger count = new AtomicInteger();
    ShadowBuild.setSupportedAbis(new String[] {"arm64-v8a"});
    JSONObject data = armRelease();
    data.getJSONObject("apks").getJSONObject("arm64-v8a").put("size", 18962133);
    MemeoRelease next = MemeoRelease.parse(data.toString());
    app.newUpdateClient =
        () -> {
          count.incrementAndGet();
          return new Fixture(next);
        };
    try (var page = home()) {
      Dialog d = dialog(R.id.update_skip);
      assertEquals(1, count.get());
      assertEquals(PREVIEW, ((TextView) d.findViewById(R.id.update_notes)).getText().toString());
      assertEquals("稍后提醒", ((TextView) d.findViewById(R.id.update_cancel)).getText().toString());
      screenshot(d.getWindow().getDecorView(), "automatic");
      d.findViewById(R.id.update_skip).performClick();
      page.recreate().windowFocusChanged(true);
      Dialog recreated = dialog(R.id.update_skip);
      assertFalse(d.isShowing());
      assertTrue(((CheckBox) recreated.findViewById(R.id.update_skip)).isChecked());
      assertEquals(
          "确认跳过", ((TextView) recreated.findViewById(R.id.update_cancel)).getText().toString());
      recreated.findViewById(R.id.update_cancel).performClick();
      assertFalse(recreated.isShowing());
      assertEquals(1, count.get());
    }
    AutoUpdates prefs = new AutoUpdates(app);
    assertFalse(prefs.shouldShow(next));
    MemeoRelease following =
        MemeoRelease.parse(
            metadata("9.0.0", "", 3).put("versionCode", CURRENT_CODE + 2).toString());
    assertTrue(prefs.shouldShow(following));
    try (var page = home()) {
      assertEquals(1, count.get());
      assertEquals(UpdateSession.State.IDLE, homeSession(page.get()).state);
    }
    prefs.setEnabled(false);
    try (var page = about()) {
      page.get().findViewById(R.id.info_update).performClick();
      Dialog manual = dialog(R.id.update_now);
      assertNull(manual.findViewById(R.id.update_skip));
      assertEquals(2, count.get());
      manual.findViewById(R.id.update_web).performClick();
      assertEquals(
          next.page, Shadows.shadowOf(page.get()).getNextStartedActivity().getDataString());
    }
  }

  @Test
  @Config(qualifiers = "en-rUS-w320dp-h568dp-port-mdpi")
  public void laterPausesAutomaticChecksOnNarrowScreens() throws Exception {
    Fixture fixture = new Fixture(release(NEXT, PREVIEW, 1765795));
    app.newUpdateClient = () -> fixture;
    try (var page = home()) {
      Dialog d = dialog(R.id.update_skip);
      View window = d.getWindow().getDecorView();
      View later = d.findViewById(R.id.update_cancel);
      int[] position = new int[2];
      later.getLocationInWindow(position);
      assertTrue(position[1] + later.getHeight() <= window.getHeight());
      assertTrue(d.findViewById(R.id.update_notes).getHeight() > 0);
      screenshot(window, "automatic-en");
      later.performClick();
      assertFalse(d.isShowing());
      AutoUpdates prefs = new AutoUpdates(app);
      assertFalse(prefs.reserve(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(2)));
      assertTrue(prefs.reserve(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(3)));
      assertTrue(prefs.shouldShow(fixture.target));
    }
  }

  @Test
  public void noAutomaticNetworkBeforeAgreementOrWithSettingOff() throws Exception {
    AtomicInteger count = new AtomicInteger();
    app.newUpdateClient =
        () -> {
          count.incrementAndGet();
          return new Fixture(null);
        };
    try (var page = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      dialog(R.id.notice_agree);
      assertEquals(0, count.get());
    }
    EntryActivity.accept(app);
    try (var page = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      Switch option = page.get().findViewById(R.id.update_auto);
      assertTrue(option.isChecked());
      screenshot(page.get().getWindow().getDecorView(), "settings");
      option.performClick();
      page.recreate();
      assertFalse(((Switch) page.get().findViewById(R.id.update_auto)).isChecked());
    }
    try (var page = home()) {
      assertEquals(0, count.get());
      assertEquals(UpdateSession.State.IDLE, homeSession(page.get()).state);
    }
  }

  @Test
  public void offlineCurrentAndSkippedChecksStaySilent() throws Exception {
    MemeoRelease next = release(NEXT, PREVIEW, 3);
    new AutoUpdates(app).skip(next);
    for (MemeoRelease target :
        new MemeoRelease[] {null, release(BuildConfig.VERSION_NAME, "", 3), next}) {
      app.getSharedPreferences("auto_updates", Context.MODE_PRIVATE)
          .edit()
          .remove("last_day")
          .apply();
      AtomicInteger starts = new AtomicInteger();
      app.newUpdateClient =
          () -> {
            starts.incrementAndGet();
            return new Fixture(target);
          };
      try (var page = home()) {
        UpdateSession session = homeSession(page.get());
        waitFor(() -> session.state == UpdateSession.State.IDLE);
        page.pause().stop().restart().resume().windowFocusChanged(true);
        assertEquals(1, starts.get());
        assertNull(ShadowToast.getTextOfLatestToast());
        assertNull(ShadowDialog.getLatestDialog());
      }
    }
  }

  @Test
  public void backgroundCheckCannotInterruptAnotherScreenOrIgnoreOptOut() throws Exception {
    CountDownLatch allow = new CountDownLatch(1);
    Fixture delayed =
        new Fixture(release(NEXT, PREVIEW, 3)) {
          @Override
          MemeoRelease latest() throws IOException {
            try {
              if (!allow.await(5, TimeUnit.SECONDS)) throw new IOException();
              return target;
            } catch (InterruptedException interrupted) {
              throw new IOException(interrupted);
            }
          }
        };
    app.newUpdateClient = () -> delayed;
    try (var page = home()) {
      UpdateSession session = homeSession(page.get());
      assertEquals(UpdateSession.State.CHECKING, session.state);
      assertNull(ShadowDialog.getLatestDialog());
      page.pause().stop();
      allow.countDown();
      waitFor(() -> session.state == UpdateSession.State.AVAILABLE);
      assertNull(ShadowDialog.getLatestDialog());
      new AutoUpdates(app).setEnabled(false);
      page.restart().resume().windowFocusChanged(true);
      assertEquals(UpdateSession.State.IDLE, session.state);
      assertNull(ShadowDialog.getLatestDialog());
    } finally {
      allow.countDown();
    }
  }

  @Test
  @Config(qualifiers = "zh-rCN-w700dp-h320dp-land-mdpi")
  public void homeReminderOnlyDownloadsOnRequest() throws Exception {
    AtomicInteger downloads = new AtomicInteger();
    Fixture fixture =
        new Fixture(release(NEXT, PREVIEW, 18962133)) {
          @Override
          File download(MemeoRelease release, LongConsumer progress) throws IOException {
            downloads.incrementAndGet();
            throw new IOException("offline");
          }
        };
    app.newUpdateClient = () -> fixture;
    try (var page = home()) {
      Dialog d = dialog(R.id.update_skip);
      assertEquals(0, downloads.get());
      assertTrue(d.findViewById(R.id.update_scroll).getHeight() > 0);
      screenshot(d.getWindow().getDecorView(), "automatic-landscape");
      d.findViewById(R.id.update_now).performClick();
      Dialog error = dialog(R.id.update_retry);
      assertNull(error.findViewById(R.id.update_skip));
      assertEquals(1, downloads.get());
      assertNull(Shadows.shadowOf(page.get()).getNextStartedActivity());
    }
  }

  private ActivityController<InfoActivity> about() {
    return Robolectric.buildActivity(InfoActivity.class).setup().visible();
  }

  private static void waitFor(BooleanSupplier condition) throws Exception {
    for (int i = 0; i < 140; i++) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(45, TimeUnit.MILLISECONDS);
      if (condition.getAsBoolean()) return;
      Thread.sleep(15);
    }
    fail("Timed out");
  }

  private static Dialog dialog(int id) throws Exception {
    waitFor(
        () -> {
          Dialog d = ShadowDialog.getLatestDialog();
          return d != null
              && d.isShowing()
              && d.findViewById(id) != null
              && d.findViewById(id).getWidth() > 0;
        });
    return ShadowDialog.getLatestDialog();
  }

  private static void screenshot(View view, String name) throws Exception {
    Bitmap b = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
    view.draw(new Canvas(b));
    File file = new File("build/screens/update-" + name + ".png");
    file.getParentFile().mkdirs();
    try (OutputStream out = new FileOutputStream(file)) {
      assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, out));
    }
  }

  private UpdateSession configure(InfoActivity a, Supplier<UpdateClient> factory) {
    UpdateSession session = ReflectionHelpers.getField(a, "updates");
    ReflectionHelpers.setField(session, "clientFactory", factory);
    return session;
  }

  private class Fixture extends UpdateClient {
    final MemeoRelease target;

    Fixture(MemeoRelease target) {
      super(app);
      this.target = target;
    }

    @Override
    MemeoRelease latest() throws IOException {
      if (target == null) throw new IOException();
      return target;
    }

    @Override
    File download(MemeoRelease release, LongConsumer progress) throws IOException {
      throw new AssertionError("Unexpected download");
    }
  }

  private Dialog open(InfoActivity a, Fixture fixture) throws Exception {
    configure(a, () -> fixture);
    a.findViewById(R.id.info_update).performClick();
    return dialog(R.id.update_web);
  }

  @Test
  public void latestAndOlderAreNotUpdates() throws Exception {
    for (String v : new String[] {BuildConfig.VERSION_NAME, "0.2.39"}) {
      try (var page = about()) {
        InfoActivity a = page.get();
        Fixture source = new Fixture(release(v, "", 3));
        UpdateSession session = configure(a, () -> source);
        assertEquals(UpdateSession.State.IDLE, session.state);
        a.findViewById(R.id.info_update).performClick();
        waitFor(() -> session.state == UpdateSession.State.IDLE);
        assertEquals(a.getString(R.string.update_current), ShadowToast.getTextOfLatestToast());
        assertNull(Shadows.shadowOf(a).getNextStartedActivity());
      }
    }
  }

  private void preview(String lang, String content) throws Exception {
    try (var page = about()) {
      InfoActivity a = page.get();
      Dialog d = open(a, new Fixture(release(NEXT, content, 1765795)));
      View view = d.getWindow().getDecorView();
      View now = d.findViewById(R.id.update_now);
      assertTrue(now.isShown());
      assertTrue(d.findViewById(R.id.update_notes).getHeight() > 0);
      assertTrue(d.findViewById(R.id.update_scroll).getHeight() > 0);
      int[] loc = new int[2];
      d.findViewById(R.id.update_cancel).getLocationInWindow(loc);
      assertTrue(loc[1] + d.findViewById(R.id.update_cancel).getHeight() <= view.getHeight());
      screenshot(view, lang);
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
      d.findViewById(R.id.update_web).performClick();
      Intent link = Shadows.shadowOf(a).getNextStartedActivity();
      assertEquals(Intent.ACTION_VIEW, link.getAction());
      assertEquals(MemeoRelease.SITE + "/tag/v" + NEXT, link.getDataString());
      assertFalse(d.isShowing());
    }
  }

  @Test
  public void webOpensSelectedVersion() throws Exception {
    preview("zh", PREVIEW);
  }

  @Test
  @Config(qualifiers = "en-rUS-w320dp-h568dp-port-mdpi")
  public void narrowEnglish() throws Exception {
    preview("en", PREVIEW);
  }

  @Test
  @Config(qualifiers = "zh-rTW-w393dp-h850dp-xhdpi")
  public void traditionalChinese() throws Exception {
    preview("hant", PREVIEW);
  }

  @Test
  @Config(qualifiers = "ja-rJP-w360dp-h720dp-xhdpi")
  public void japanese() throws Exception {
    preview("ja", PREVIEW);
  }

  @Test
  @Config(qualifiers = "zh-rCN-w700dp-h320dp-land-mdpi")
  public void smallLandscape() throws Exception {
    preview("landscape", PREVIEW);
  }

  @Test
  public void longNotesScrollAndSurviveRotation() throws Exception {
    try (var page = about()) {
      StringBuilder notes = new StringBuilder();
      for (int i = 0; i < 100; i++) notes.append("- 修复部分机型上的显示问题。\n");
      Dialog d = open(page.get(), new Fixture(release(NEXT, notes.toString(), 3)));
      assertTrue(d.findViewById(R.id.update_scroll).canScrollVertically(1));
      page.recreate();
      d = dialog(R.id.update_now);
      assertTrue(d.findViewById(R.id.update_scroll).canScrollVertically(1));
      d.findViewById(R.id.update_cancel).performClick();
      assertFalse(d.isShowing());
    }
  }

  @Test
  public void releaseDialogShowsMatchingPackageOrExplainsWhyItCannotUpdate() throws Exception {
    JSONObject json = armRelease();
    json.getJSONObject("apks").getJSONObject("arm64-v8a").put("size", 7L * 1024 * 1024);
    try (var page = about()) {
      InfoActivity a = page.get();
      ShadowBuild.setSupportedAbis(new String[] {"arm64-v8a", "armeabi-v7a"});
      Dialog d = open(a, new Fixture(MemeoRelease.parse(json.toString())));
      ArrayList<View> labels = new ArrayList<>();
      d.getWindow().getDecorView().findViewsWithText(labels, "ARM64", View.FIND_VIEWS_WITH_TEXT);
      assertEquals(1, labels.size());
      assertTrue(((TextView) labels.get(0)).getText().toString().contains("7.00 MiB"));
      assertTrue(d.findViewById(R.id.update_now).isShown());
      d.findViewById(R.id.update_cancel).performClick();

      ShadowBuild.setSupportedAbis(new String[] {"x86_64"});
      d = open(a, new Fixture(MemeoRelease.parse(json.toString())));
      assertNull(d.findViewById(R.id.update_now));
      labels.clear();
      d.getWindow()
          .getDecorView()
          .findViewsWithText(
              labels, a.getString(R.string.update_no_abi), View.FIND_VIEWS_WITH_TEXT);
      assertEquals(1, labels.size());
      d.findViewById(R.id.update_web).performClick();
      assertEquals(
          MemeoRelease.SITE + "/tag/v" + NEXT,
          Shadows.shadowOf(a).getNextStartedActivity().getDataString());
    }
  }

  @Test
  public void checkErrorsAndMissingAssetHaveSafeFallbacks() throws Exception {
    try (var page = about()) {
      InfoActivity a = page.get();
      Dialog d = open(a, new Fixture(null));
      assertNotNull(d.findViewById(R.id.update_retry));
      assertNull(d.findViewById(R.id.update_now));
      d.findViewById(R.id.update_cancel).performClick();
      d = open(a, new Fixture(release(NEXT, "", 0)));
      assertNull(d.findViewById(R.id.update_now));
      d.findViewById(R.id.update_web).performClick();
      assertEquals(
          MemeoRelease.SITE + "/tag/v" + NEXT,
          Shadows.shadowOf(a).getNextStartedActivity().getDataString());
    }
  }

  @Test
  public void cancelDuringDownloadDiscardsLateResults() throws Exception {
    CountDownLatch latch = new CountDownLatch(1), done = new CountDownLatch(1);
    try (var page = about()) {
      InfoActivity a = page.get();
      Dialog d =
          open(
              a,
              new Fixture(release(NEXT, PREVIEW, 2097152)) {
                @Override
                File download(MemeoRelease release, LongConsumer progress) throws IOException {
                  progress.accept(1310720);
                  try {
                    latch.await(12, TimeUnit.SECONDS);
                  } catch (InterruptedException e) {
                    throw new IOException(e);
                  } finally {
                    done.countDown();
                  }
                  return new File(app.getCacheDir(), "ignored.apk");
                }
              });
      d.findViewById(R.id.update_now).performClick();
      Dialog progress = dialog(R.id.update_progress);
      ProgressBar bar = progress.findViewById(R.id.update_progress);
      waitFor(() -> bar.getProgress() == 62);
      screenshot(progress.getWindow().getDecorView(), "download");
      progress.findViewById(R.id.update_cancel).performClick();
      latch.countDown();
      assertTrue(done.await(3, TimeUnit.SECONDS));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
      assertFalse(progress.isShowing());
    } finally {
      latch.countDown();
    }
  }

  @Test
  public void invalidPackageNeverStartsInstaller() throws Exception {
    try (var page = about()) {
      InfoActivity a = page.get();
      Dialog d =
          open(
              a,
              new Fixture(release(NEXT, PREVIEW, 3)) {
                @Override
                File download(MemeoRelease release, LongConsumer progress) throws IOException {
                  throw new InvalidApk();
                }
              });
      d.findViewById(R.id.update_now).performClick();
      Dialog error = dialog(R.id.update_web);
      assertTrue(error != d);
      assertNull(error.findViewById(R.id.update_install));
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    }
  }

  @Test
  public void downloadFailureOffersRetryAndNeverTriggersAnInstall() throws Exception {
    try (var page = about()) {
      InfoActivity a = page.get();
      AtomicInteger starts = new AtomicInteger();
      Dialog found =
          open(
              a,
              new Fixture(release(NEXT, PREVIEW, 1765795)) {
                @Override
                File download(MemeoRelease release, LongConsumer progress) throws IOException {
                  starts.incrementAndGet();
                  throw new IOException("offline");
                }
              });
      found.findViewById(R.id.update_now).performClick();
      Dialog err = dialog(R.id.update_retry);
      assertEquals(1, starts.get());
      err.findViewById(R.id.update_retry).performClick();
      waitFor(() -> starts.get() == 2);
      dialog(R.id.update_retry).findViewById(R.id.update_web).performClick();
      assertEquals(
          MemeoRelease.SITE + "/tag/v" + NEXT,
          Shadows.shadowOf(a).getNextStartedActivity().getDataString());
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    }
  }

  @Test
  public void checkWhileStoppedWaitsUntilTheAboutPageIsVisible() throws Exception {
    CountDownLatch allow = new CountDownLatch(1);
    try (var page = about()) {
      InfoActivity a = page.get();
      MemeoRelease r = release(NEXT, PREVIEW, 1765795);
      AtomicInteger checks = new AtomicInteger();
      UpdateSession session =
          configure(
              a,
              () ->
                  new Fixture(r) {
                    @Override
                    MemeoRelease latest() throws IOException {
                      checks.incrementAndGet();
                      try {
                        allow.await(6, TimeUnit.SECONDS);
                      } catch (InterruptedException e) {
                        throw new IOException(e);
                      }
                      return target;
                    }
                  });
      a.findViewById(R.id.info_update).performClick();
      Dialog busy = dialog(R.id.update_progress);
      session.check();
      page.pause().stop();
      allow.countDown();
      waitFor(() -> session.state == UpdateSession.State.AVAILABLE);
      assertSame(busy, ShadowDialog.getLatestDialog());
      assertEquals(1, checks.get());
      page.restart().resume();
      dialog(R.id.update_now).cancel();
      waitFor(() -> session.state == UpdateSession.State.IDLE);
    } finally {
      allow.countDown();
    }
  }

  @Test
  public void permissionReturnInstallsOnlyTheVerifiedReadOnlyApk() throws Exception {
    var pm = Shadows.shadowOf(app.getPackageManager());
    pm.setCanRequestPackageInstalls(false);
    try (var page = about()) {
      InfoActivity a = page.get();
      Dialog d =
          open(
              a,
              new Fixture(release(NEXT, PREVIEW, 3)) {
                @Override
                File download(MemeoRelease r, LongConsumer progress) throws IOException {
                  File folder = new File(app.getCacheDir(), "verified-updates");
                  folder.mkdirs();
                  File file = new File(folder, r.name);
                  try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write("abc".getBytes());
                  }
                  return file;
                }
              });
      d.findViewById(R.id.update_now).performClick();
      Dialog ask = dialog(R.id.update_allow);
      screenshot(ask.getWindow().getDecorView(), "permission");
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
      ask.findViewById(R.id.update_allow).performClick();
      Intent settings = Shadows.shadowOf(a).getNextStartedActivity();
      assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, settings.getAction());
      assertEquals("package:" + app.getPackageName(), settings.getDataString());
      page.pause().stop().restart().resume();
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
      page.pause().stop();
      pm.setCanRequestPackageInstalls(true);
      page.restart().resume();
      Intent install = Shadows.shadowOf(a).getNextStartedActivity();
      assertEquals(Intent.ACTION_VIEW, install.getAction());
      assertEquals("application/vnd.android.package-archive", install.getType());
      assertEquals("content", install.getData().getScheme());
      assertEquals(app.getPackageName() + ".updates", install.getData().getAuthority());
      assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, install.getFlags());
      try (InputStream in = a.getContentResolver().openInputStream(install.getData())) {
        assertArrayEquals("abc".getBytes(), in.readAllBytes());
      }
      assertThrows(
          IllegalArgumentException.class,
          () ->
              UpdateProvider.getUriForFile(
                  a,
                  app.getPackageName() + ".updates",
                  new File(app.getCacheDir(), "not-an-update.apk")));
      page.pause().stop().restart().resume();
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    }
  }
}
