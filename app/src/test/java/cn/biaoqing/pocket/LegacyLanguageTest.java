package cn.biaoqing.pocket;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.os.Looper;
import android.widget.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32, qualifiers = "zh-rCN-w393dp-h850dp-xhdpi")
public class LegacyLanguageTest {
  @Test
  public void legacySelectionRecreatesPagesAndRefreshesTheRunningOverlay() throws Exception {
    Pocket app = Pocket.get(RuntimeEnvironment.getApplication());
    EntryActivity.accept(app);
    // Android grants AndroidX's merged signature permission at install time.
    Shadows.shadowOf((Application) app)
        .grantPermissions(app.getPackageName() + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
    new AlbumDouble().install(app);
    ShadowSettings.setCanDrawOverlays(true);
    var service = Robolectric.buildService(BubbleService.class).create();
    BubbleService bubble = service.get();
    bubble.onStartCommand(new Intent(), 0, 0);
    try {
      assertEquals(AppLanguage.SYSTEM, AppLanguage.selected(app));
      String[] titles = {"Settings", "設定", "設定", "设置"};
      String[] hints = {"Tags or description", "搜尋標籤或描述", "タグや説明を検索", "搜索标签或描述"};
      AppLanguage[] langs = {AppLanguage.EN, AppLanguage.HANT, AppLanguage.JA, AppLanguage.SYSTEM};
      for (int i = 0; i < langs.length; i++) {
        try (var page = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
          SettingsActivity a = page.get();
          Shadows.shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS);
          assertTrue(a.findViewById(R.id.language_dropdown).performClick());
          PopupWindow menu = ReflectionHelpers.getField(a, "dropdown");
          assertNotNull(menu);
          menu.getContentView().findViewById(langs[i].id).performClick();
          Shadows.shadowOf(Looper.getMainLooper()).idleFor(180, TimeUnit.MILLISECONDS);
          assertEquals(langs[i], AppLanguage.selected(app));
          assertEquals(titles[i], page.get().getString(R.string.settings));
        }
        try (var reopened = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
          assertEquals(titles[i], reopened.get().getString(R.string.settings));
          assertEquals(
              langs[i].label(reopened.get()),
              ((TextView) reopened.get().findViewById(R.id.language_dropdown))
                  .getText()
                  .toString());
        }
        bubble.expand();
        SearchPanel panel = ReflectionHelpers.getField(bubble, "panel");
        assertNotNull(panel);
        assertEquals(hints[i], panel.query.getHint().toString());
        assertNotNull(panel.grid.pager);
        Notification notice = Shadows.shadowOf((Service) bubble).getLastForegroundNotification();
        assertEquals(
            AppLanguage.localized(app).getString(R.string.bubble_stop),
            notice.actions[0].title.toString());
      }
      assertEquals("搜索标签或描述", app.getString(R.string.search_hint));
      assertEquals(PhotoImport.Policy.ASK, PhotoImport.galleryDefault(app));
    } finally {
      service.destroy();
      app.reads.shutdown();
      app.writes.shutdown();
      app.images.shutdown();
      app.reads.awaitTermination(2, TimeUnit.SECONDS);
      app.writes.awaitTermination(2, TimeUnit.SECONDS);
      app.images.awaitTermination(2, TimeUnit.SECONDS);
      app.catalog.close();
    }
  }
}
