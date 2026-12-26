package cn.biaoqing.pocket;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "zh-rCN-w393dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PocketTest {
  Pocket app;
  Catalog db;
  AlbumDouble album;
  byte[] png;

  @Before
  public void setup() throws Exception {
    app = (Pocket) RuntimeEnvironment.getApplication();
    db = app.catalog;
    album = new AlbumDouble();
    album.install(app);
    Bitmap b = Bitmap.createBitmap(45, 60, Bitmap.Config.ARGB_8888);
    b.eraseColor(Color.CYAN);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    b.compress(Bitmap.CompressFormat.PNG, 100, bytes);
    png = bytes.toByteArray();
  }

  @After
  public void close() throws Exception {
    app.reads.shutdown();
    app.writes.shutdown();
    app.images.shutdown();
    app.reads.awaitTermination(3, TimeUnit.SECONDS);
    app.writes.awaitTermination(3, TimeUnit.SECONDS);
    app.images.awaitTermination(3, TimeUnit.SECONDS);
    db.close();
  }

  @Test
  public void keyboardOfferIsSingleUse() {
    Sticker s =
        new Sticker(
            Uri.parse("content://media/external_primary/images/media/13"),
            "点头",
            "image/gif",
            "test");
    app.offerToKeyboard(s);
    assertSame(s, app.takeOffer());
    assertNull(app.takeOffer());
    app.offerToKeyboard(s);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(31, TimeUnit.SECONDS);
    assertNull(app.takeOffer());
  }

  @Test
  public void mergeAcrossPages() throws Exception {
    for (int i = 0; i < 603; i++) {
      Uri uri = album.insert(Catalog.ALBUM, new ContentValues());
      db.getWritableDatabase()
          .execSQL(
              "insert into tagged values(?,?,?,?)",
              new Object[] {ContentUris.parseId(uri), "digest" + i, "猫猫 摸头 " + i, "image/png"});
    }
    assertEquals(603, db.list().size());
    album.rows.get(301L).put("is_trashed", 1);
    album.rows.remove(2L);
    assertEquals(601, Tags.filter(db.list(), "摸 猫").size());
  }

  private void waitFor(BooleanSupplier expected) throws Exception {
    for (int i = 0; i < 140; i++) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS);
      if (expected.getAsBoolean()) return;
      Thread.sleep(35);
    }
    fail("Timed out");
  }

  private static <T extends View> T find(View v, Class<T> type, String label) {
    if (type.isInstance(v)
        && (label == null
            || v instanceof TextView && label.contentEquals(((TextView) v).getText())))
      return type.cast(v);
    if (v instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) v;
      for (int i = 0; i < group.getChildCount(); i++) {
        T child = find(group.getChildAt(i), type, label);
        if (child != null) return child;
      }
    }
    return null;
  }

  private void screenshot(View v, String name) throws Exception {
    Bitmap bitmap = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(bitmap));
    File dest = new File("build/screens/" + name + ".png");
    dest.getParentFile().mkdirs();
    try (OutputStream out = new FileOutputStream(dest)) {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
  }

  private Incoming image() throws Exception {
    return Incoming.read(app, new ByteArrayInputStream(png));
  }

  @Test
  public void lifecycle() throws Exception {
    try (Incoming image = image()) {
      assertTrue(db.save(image, "爱莉希雅 猫猫"));
      assertFalse(db.save(image, "猫猫，开心"));
    }
    assertEquals(1, album.rows.size());
    assertEquals("Pictures/表情包/", album.rows.get(1L).getAsString("relative_path"));
    assertEquals("0", album.rows.get(1L).getAsString("is_pending"));
    assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
    assertEquals(1, db.list().size());
    Sticker s = db.list().get(0);
    assertEquals("爱莉希雅 猫猫 开心", s.tags);
    assertEquals(1, Tags.filter(db.list(), "猫 爱莉").size());
    assertTrue(Tags.filter(db.list(), "爱莉 生气").isEmpty());
    db.edit(s, "Hi #hi Hi，猫猫 爱莉希雅");
    assertEquals("Hi 猫猫 爱莉希雅", db.list().get(0).tags);
    assertEquals(1, Tags.filter(db.list(), "hI 猫").size());
    assertEquals(0, Tags.filter(db.list(), "png").size());
    album.insert(Catalog.ALBUM, new ContentValues());
    assertEquals(1, db.list().size());
    album.rows.get(1L).put("is_trashed", 1);
    assertTrue(db.list().isEmpty());
    album.rows.get(1L).put("is_trashed", 0);
    assertEquals(1, db.list().size());
    album.delete(s.uri, null, null);
    assertTrue(db.list().isEmpty());
    assertFalse(db.exists(s));
  }

  @Test
  public void failedPublicationRollsBack() throws Exception {
    album.failPublish = true;
    try (Incoming image = image()) {
      assertThrows(IOException.class, () -> db.save(image, "猫"));
    }
    assertTrue(db.list().isEmpty());
    assertEquals(0, album.rows.size());
    assertThrows(
        IOException.class,
        () -> Incoming.read(app, new ByteArrayInputStream(new byte[] {0, 1, 2})));
  }

  @Test
  public void entryPointsAndSave() throws Exception {
    ContentValues v = new ContentValues();
    v.put("mime_type", "image/png");
    Uri source = album.insert(Catalog.ALBUM, v);
    Files.write(album.file(1).toPath(), png);
    assertEquals(
        source,
        Incoming.source(new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, source)));
    Intent clip = new Intent(Intent.ACTION_SEND);
    clip.setClipData(ClipData.newRawUri("src", source));
    assertEquals(source, Incoming.source(clip));
    assertNull(Incoming.source(new Intent(Intent.ACTION_VIEW, Uri.parse("file:///private.png"))));
    Intent open = new Intent(Intent.ACTION_VIEW).setDataAndType(source, "image/png");
    assertEquals(source, Incoming.source(open));
    try (var controller = Robolectric.buildActivity(SaveActivity.class, open).setup().visible()) {
      SaveActivity activity = controller.get();
      View root = activity.findViewById(android.R.id.content);
      TextView save = find(root, TextView.class, "保存");
      waitFor(save::isEnabled);
      save.performClick();
      assertFalse(activity.isFinishing());
      EditText tags = find(root, EditText.class, null);
      tags.setText("猫猫 摸头");
      save.performClick();
      waitFor(activity::isFinishing);
      assertEquals("猫猫 摸头", db.list().get(0).tags);
    }
  }

  @Test
  public void chatHandoff() {
    Sticker gif =
        new Sticker(
            Uri.parse("content://media/external_primary/images/media/99"), "猫", "image/gif", "id");
    EditorInfo editor = new EditorInfo();
    editor.packageName = Delivery.QQ;
    final int[] calls = {0};
    InputConnection connection =
        new BaseInputConnection(new View(app), false) {
          @Override
          public boolean commitContent(InputContentInfo i, int flags, Bundle opts) {
            assertEquals(gif.uri, i.getContentUri());
            assertTrue(i.getDescription().hasMimeType("image/gif"));
            assertEquals(InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, flags);
            calls[0]++;
            return true;
          }
        };
    assertFalse(Delivery.attach(editor, connection, gif));
    editor.contentMimeTypes = new String[] {"image/png"};
    assertFalse(Delivery.attach(editor, connection, gif));
    editor.contentMimeTypes = new String[] {"image/*"};
    assertTrue(Delivery.attach(editor, connection, gif));
    editor.packageName = Delivery.WECHAT;
    assertTrue(Delivery.attach(editor, connection, gif));
    editor.packageName = "unrelated";
    assertFalse(Delivery.attach(editor, connection, gif));
    assertEquals(2, calls[0]);
    for (String name : new String[] {Delivery.QQ, Delivery.WECHAT}) {
      Intent send = Delivery.intent(gif, name);
      assertEquals("image/gif", send.getType());
      assertEquals(gif.uri, send.getClipData().getItemAt(0).getUri());
      assertTrue((send.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
      assertEquals(name, send.getPackage());
    }
  }

  @Test
  public void keyboardRefusalDoesNotRetryClipboardOnQQ() {
    Sticker sticker =
        new Sticker(
            Uri.parse("content://media/external_primary/images/media/12"),
            "叼花",
            "image/png",
            "abc");
    EditorInfo editor = new EditorInfo();
    editor.packageName = Delivery.QQ;
    final int[] writes = {0};
    InputConnection reject =
        new BaseInputConnection(new View(app), false) {
          @Override
          public boolean commitContent(InputContentInfo i, int flags, Bundle opts) {
            writes[0]++;
            return false;
          }
        };
    assertEquals(
        StickerKeyboard.Outcome.SHOW_OPTIONS, StickerKeyboard.handoff(editor, reject, sticker));
    editor.contentMimeTypes = new String[] {"image/gif"};
    assertEquals(
        StickerKeyboard.Outcome.SHOW_OPTIONS, StickerKeyboard.handoff(editor, reject, sticker));
    assertEquals(0, writes[0]);
    editor.contentMimeTypes = new String[] {"image/*"};
    assertEquals(
        StickerKeyboard.Outcome.SHOW_OPTIONS, StickerKeyboard.handoff(editor, reject, sticker));
    assertEquals(1, writes[0]);
    editor.packageName = Delivery.WECHAT;
    assertEquals(StickerKeyboard.Outcome.COPY, StickerKeyboard.handoff(editor, reject, sticker));
    editor.packageName = "other";
    assertEquals(StickerKeyboard.Outcome.STALE, StickerKeyboard.handoff(editor, reject, sticker));
    assertEquals(View.DRAG_FLAG_GLOBAL | View.DRAG_FLAG_GLOBAL_URI_READ, PictureDrag.GRANTS);
  }

  @Test
  public void qqShareKeepsClipboardAndResetsAfterClose() throws Exception {
    try (Incoming image = image()) {
      db.save(image, "叼花");
    }
    ClipboardManager clipboard = app.getSystemService(ClipboardManager.class);
    clipboard.setPrimaryClip(ClipData.newPlainText("before", "test"));
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    waitFor(() -> panel.grid.getCount() == 1);
    find(panel, TextView.class, "QQ 分享").performClick();
    assertTrue(panel.count.getText().toString().contains("需选联系人"));
    panel.grid.performItemClick(panel.grid.getChildAt(0), 0, 0);
    waitFor(() -> !panel.isAttachedToWindow());
    Intent send = Shadows.shadowOf((Application) app).getNextStartedActivity();
    assertEquals(Intent.ACTION_SEND, send.getAction());
    assertEquals(Delivery.QQ, send.getPackage());
    assertEquals(db.list().get(0).uri, send.getClipData().getItemAt(0).getUri());
    assertEquals("test", clipboard.getPrimaryClip().getItemAt(0).getText());
    service.expand();
    SearchPanel next = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    assertTrue(find(next, TextView.class, "复制").isSelected());
    helper.destroy();
  }

  private boolean thumbnail(View v) {
    ImageView image = find(v, ImageView.class, null);
    return image != null
        && image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable
        && ((android.graphics.drawable.BitmapDrawable) image.getDrawable()).getBitmap() != null;
  }

  private void holdTile(SearchPanel panel, boolean move) {
    View tile = panel.grid.getChildAt(0);
    Rect r = new Rect(0, 0, tile.getWidth(), tile.getHeight());
    panel.offsetDescendantRectToMyCoords(tile, r);
    long start = SystemClock.uptimeMillis();
    MotionEvent down =
        MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY(), 0);
    panel.dispatchTouchEvent(down);
    down.recycle();
    Shadows.shadowOf(Looper.getMainLooper())
        .idleFor(ViewConfiguration.getLongPressTimeout() + 120, TimeUnit.MILLISECONDS);
    assertNotNull(org.robolectric.util.ReflectionHelpers.getField(panel, "armedImage"));
    MotionEvent tiny =
        MotionEvent.obtain(
            start,
            SystemClock.uptimeMillis(),
            MotionEvent.ACTION_MOVE,
            r.centerX() + 1,
            r.centerY() + 1,
            0);
    panel.dispatchTouchEvent(tiny);
    tiny.recycle();
    assertNotNull(org.robolectric.util.ReflectionHelpers.getField(panel, "armedImage"));
    MotionEvent finish =
        MotionEvent.obtain(
            start,
            SystemClock.uptimeMillis() + 20,
            move ? MotionEvent.ACTION_MOVE : MotionEvent.ACTION_UP,
            r.centerX(),
            r.centerY() + (move ? 90 : 0),
            0);
    panel.dispatchTouchEvent(finish);
    finish.recycle();
    assertNull(org.robolectric.util.ReflectionHelpers.getField(panel, "armedImage"));
  }

  @Test
  public void longPressWithoutMovingStillPreviews() throws Exception {
    try (Incoming image = image()) {
      db.save(image, "叼花");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    waitFor(() -> panel.grid.getChildCount() == 1 && thumbnail(panel.grid.getChildAt(0)));
    holdTile(panel, false);
    waitFor(() -> panel.getVisibility() == View.GONE);
    assertNull(org.robolectric.util.ReflectionHelpers.getField(service, "dragSession"));
    assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    helper.destroy();
  }

  @Test
  public void dragGestureNeverStartsShareOrCopies() throws Exception {
    try (Incoming image = image()) {
      db.save(image, "叼花");
    }
    ClipboardManager clipboard = app.getSystemService(ClipboardManager.class);
    clipboard.setPrimaryClip(ClipData.newPlainText("before", "unchanged"));
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    waitFor(() -> panel.grid.getChildCount() == 1 && thumbnail(panel.grid.getChildAt(0)));
    holdTile(panel, true);
    PictureDrag drag = org.robolectric.util.ReflectionHelpers.getField(service, "dragSession");
    assertNotNull(drag);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(21, TimeUnit.SECONDS);
    assertFalse(drag.active());
    assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    assertEquals("unchanged", clipboard.getPrimaryClip().getItemAt(0).getText());
    helper.destroy();
  }

  @Test
  public void conversationAreaExcludesBothBarsAndKeyboard() {
    TapArea full = new TapArea(1920, 76, 48, 1920, 2.25f);
    assertFalse(full.contains(189));
    assertFalse(full.contains(194));
    assertFalse(full.contains(1766));
    assertFalse(full.contains(1900));
    assertTrue(full.contains(700));
    assertTrue(full.contains(1500));
    TapArea ime = new TapArea(1920, 76, 790, 1920, 2.25f);
    assertTrue(ime.contains(710));
    assertFalse(ime.contains(1040));
    assertFalse(ime.contains(1420));
    TapArea resized = new TapArea(1920, 76, 0, 1130, 2.25f);
    assertEquals(ime.bottom, resized.bottom);
  }

  // Robolectric does not focus service overlays on attach as the window manager normally does.
  private void focusOverlay(View v) {
    Object root = org.robolectric.util.ReflectionHelpers.callInstanceMethod(v, "getViewRootImpl");
    org.robolectric.shadows.ShadowViewRootImpl shadow =
        org.robolectric.shadow.api.Shadow.extract(root);
    shadow.callWindowFocusChanged(true);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS);
    assertTrue(v.hasWindowFocus());
  }

  private void touchDownAt(SearchPanel panel, View inside) {
    int[] target = new int[2], parent = new int[2];
    inside.getLocationOnScreen(target);
    panel.getLocationOnScreen(parent);
    long now = SystemClock.uptimeMillis();
    MotionEvent e =
        MotionEvent.obtain(
            now,
            now,
            MotionEvent.ACTION_DOWN,
            target[0] + inside.getWidth() / 2f,
            target[1] + inside.getHeight() / 2f,
            0);
    e.offsetLocation(-parent[0], -parent[1]);
    panel.dispatchTouchEvent(e);
    e.recycle();
  }

  private final class DragCase implements AutoCloseable {
    final org.robolectric.android.controller.ServiceController<BubbleService> helper;
    final BubbleService host;
    final FrameLayout window;
    final SearchPanel panel;
    final ImageView photo;
    final Sticker sticker;
    final PictureDrag drag;
    final int oldFlags;
    int launches;
    boolean transparentAtLaunch;
    String error;
    boolean started;

    DragCase(boolean quick) throws Exception {
      try (Incoming image = image()) {
        db.save(image, "猫");
      }
      sticker = db.list().get(0);
      ShadowSettings.setCanDrawOverlays(true);
      helper = Robolectric.buildService(BubbleService.class).create();
      host = helper.get();
      host.onStartCommand(new Intent(), 0, 0);
      host.expand();
      panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
      window = (FrameLayout) panel.getRootView();
      find(panel, TextView.class, "点发").performClick();
      TapPage page = find(panel, TapPage.class, null);
      waitFor(() -> page.isShown() && page.getHeight() > 0 && thumbnail(page));
      focusOverlay(panel);
      photo = find(page, ImageView.class, null);
      oldFlags = layout().flags;
      drag =
          new PictureDrag(
              new Ui(host),
              window,
              host.getSystemService(WindowManager.class),
              quick,
              () -> fail("No recipient in the test fixture"),
              message -> {
                error = message;
                panel.tapHint(message);
              },
              (clip, shadow, token, flags) -> {
                assertEquals(sticker.uri, clip.getItemAt(0).getUri());
                assertEquals(PictureDrag.GRANTS, flags);
                transparentAtLaunch =
                    layout().alpha == 0f
                        && (layout().flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0;
                launches++;
                return started;
              });
    }

    WindowManager.LayoutParams layout() {
      return (WindowManager.LayoutParams) window.getLayoutParams();
    }

    void input(int action) {
      long now = SystemClock.uptimeMillis();
      MotionEvent e = MotionEvent.obtain(now, now, action, 40.25f, 80.5f, 0);
      drag.touch(e);
      e.recycle();
    }

    void checkRestored() {
      assertFalse(drag.active());
      assertEquals(oldFlags, layout().flags);
      assertEquals(1f, layout().alpha, 0f);
      assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    }

    public void close() {
      drag.cancel();
      helper.destroy();
    }
  }

  @Test
  public void yieldThenStartOnceWhileStationary() throws Exception {
    try (DragCase t = new DragCase(true)) {
      assertTrue(BubbleService.yieldFirst(t.host));
      t.drag.start(t.photo, t.sticker, true);
      assertEquals(0, t.launches);
      assertEquals(0f, t.layout().alpha, 0);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
      assertEquals(1, t.launches);
      assertTrue(t.transparentAtLaunch);
      t.checkRestored();
      assertEquals(
          WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
          t.layout().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE);
      assertEquals(t.error, t.panel.count.getText().toString());
      t.panel.tapHint(null);
      assertFalse(t.panel.count.getText().toString().contains("未能"));
      t.drag.start(t.photo, t.sticker, true);
      assertEquals(1, t.launches);
    }
  }

  @Test
  public void earlyMoveDoesNotWaitForSlopOrLaunchTwice() throws Exception {
    try (DragCase t = new DragCase(true)) {
      t.started = true;
      t.drag.start(t.photo, t.sticker, true);
      t.input(MotionEvent.ACTION_MOVE);
      assertTrue(t.transparentAtLaunch);
      assertEquals(1, t.launches);
      t.input(MotionEvent.ACTION_MOVE);
      t.input(MotionEvent.ACTION_CANCEL);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(120, TimeUnit.MILLISECONDS);
      assertEquals(1, t.launches);
      assertTrue(t.drag.active());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.SECONDS);
      assertTrue(t.error.contains("结果未知"));
      t.checkRestored();
      assertEquals(1, t.launches);
    }
  }

  @Test
  public void releaseBeforeFrameNeverLaunchesLater() throws Exception {
    try (DragCase t = new DragCase(true)) {
      t.drag.start(t.photo, t.sticker, true);
      t.input(MotionEvent.ACTION_UP);
      assertTrue(t.error.contains("松手过早"));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
      assertEquals(0, t.launches);
      t.checkRestored();
    }
  }

  @Test
  public void sourceReboundDuringFrameCancels() throws Exception {
    try (DragCase t = new DragCase(true)) {
      t.drag.start(t.photo, t.sticker, true);
      t.photo.setTag("another image");
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
      assertEquals(0, t.launches);
      t.checkRestored();
    }
  }

  @Test
  public void cancelBeforeTransferNeverStartsAShare() throws Exception {
    try (DragCase t = new DragCase(true)) {
      t.drag.start(t.photo, t.sticker, true);
      t.input(MotionEvent.ACTION_CANCEL);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
      assertEquals(0, t.launches);
      t.checkRestored();
      assertEquals(1, album.rows.size());
    }
  }

  @Test
  public void quickOverlayReopensWithoutAutoFocusAndHonorsChoice() throws Exception {
    try (DragCase t = new DragCase(true)) {
      assertTrue(BubbleService.yieldFirst(t.host));
      t.host
          .getSharedPreferences("bubble", 0)
          .edit()
          .putBoolean(BubbleService.YIELD_FIRST, false)
          .apply();
      find(t.panel, TextView.class, "收起").performClick();
      t.host.expand();
      SearchPanel next = org.robolectric.util.ReflectionHelpers.getField(t.host, "panel");
      waitFor(() -> next.count.getText().toString().contains("立即启动"));
      focusOverlay(next);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
      assertFalse(next.query.hasFocus());
      assertTrue(next.query.requestFocus());
      assertTrue(next.query.hasFocus());
      next.dismissTyping();
      assertFalse(next.query.hasFocus());
      assertTrue(next.isQuick());
    }
  }

  @Test
  public void immediateOrderStillAvailable() throws Exception {
    try (DragCase t = new DragCase(true)) {
      t.drag.start(t.photo, t.sticker, false);
      assertEquals(1, t.launches);
      assertFalse(t.transparentAtLaunch);
      t.checkRestored();
    }
  }

  @Test
  public void manualDragNeverQueuesAFrame() throws Exception {
    try (DragCase t = new DragCase(false)) {
      t.drag.start(t.photo, t.sticker, true);
      assertEquals(1, t.launches);
      assertFalse(t.transparentAtLaunch);
      t.checkRestored();
    }
  }

  @Test
  public void quickStartsDuringDownWithoutShareOrClipboard() throws Exception {
    try (Incoming img = image()) {
      db.save(img, "猫");
    }
    ClipboardManager cm = app.getSystemService(ClipboardManager.class);
    cm.setPrimaryClip(ClipData.newPlainText("before", "unchanged"));
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    waitFor(() -> panel.grid.getCount() == 1);
    assertFalse(panel.isQuick());
    find(panel, TextView.class, "点发").performClick();
    TapPage page = find(panel, TapPage.class, null);
    waitFor(() -> page.isShown() && page.getHeight() > 0 && thumbnail(page));
    focusOverlay(panel);
    ImageView photo = find(page, ImageView.class, null);
    assertTrue(panel.isQuick());
    assertTrue(host.quickMode);
    assertFalse(panel.grid.isShown());
    assertTrue(photo.isAttachedToWindow());
    assertTrue(photo.hasWindowFocus());
    touchDownAt(panel, photo);
    PictureDrag drag = org.robolectric.util.ReflectionHelpers.getField(host, "dragSession");
    assertNotNull(drag);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(21, TimeUnit.SECONDS);
    assertFalse(drag.active());
    assertEquals("unchanged", cm.getPrimaryClip().getItemAt(0).getText());
    assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    assertEquals(1, album.rows.size());
    find(panel, TextView.class, "收起").performClick();
    host.expand();
    SearchPanel next = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    assertTrue(next.isQuick());
    find(next, TextView.class, "复制").performClick();
    assertFalse(host.quickMode);
    helper.destroy();
  }

  @Test
  public void quickCellsAvoidInputAreaOnImeResize() throws Exception {
    try (Incoming img = image()) {
      db.save(img, "猫");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    find(panel, TextView.class, "点发").performClick();
    TapPage page = find(panel, TapPage.class, null);
    waitFor(() -> page.isShown() && page.getHeight() > 0 && thumbnail(page));
    focusOverlay(panel);
    View window = panel.getRootView();
    int height =
        host.getSystemService(WindowManager.class).getCurrentWindowMetrics().getBounds().height();
    float density = app.getResources().getDisplayMetrics().density;
    for (int percent : new int[] {0, 40, 54, 0}) {
      int bottom = height * percent / 100;
      WindowInsets inset =
          new WindowInsets.Builder()
              .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, bottom))
              .setVisible(WindowInsets.Type.ime(), bottom > 0)
              .setInsets(
                  WindowInsets.Type.statusBars(), Insets.of(0, Math.round(30 * density), 0, 0))
              .build();
      window.dispatchApplyWindowInsets(inset);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS);
      TapArea allowed = new TapArea(height, Math.round(30 * density), bottom, height, density);
      for (int row : new int[] {0, 2}) {
        View group = page.getChildAt(row);
        if (!group.isShown()) continue;
        int[] point = new int[2];
        group.getLocationOnScreen(point);
        String details =
            "keyboard="
                + bottom
                + " row="
                + row
                + " y="
                + point[1]
                + " size="
                + group.getHeight()
                + " allowed="
                + allowed.top
                + ".."
                + allowed.bottom;
        assertTrue(details, group.getHeight() >= 40 * density);
        assertTrue(details, allowed.contains(point[1]));
        assertTrue(details, allowed.contains(point[1] + group.getHeight() - 1));
      }
    }
    helper.destroy();
  }

  @Test
  public void quickNeverHandsOffAStaleImage() throws Exception {
    try (Incoming img = image()) {
      db.save(img, "猫");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    find(panel, TextView.class, "点发").performClick();
    TapPage page = find(panel, TapPage.class, null);
    waitFor(() -> page.isShown() && page.getHeight() > 0 && thumbnail(page));
    focusOverlay(panel);
    ImageView photo = find(page, ImageView.class, null);
    host.tap(photo, db.list().get(0), 1);
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    page.markStale();
    touchDownAt(panel, photo);
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    helper.destroy();
  }

  @Test
  public void floatingSearch() throws Exception {
    try (Incoming image = image()) {
      db.save(image, "爱莉希雅 猫猫");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    assertTrue(BubbleService.running);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    assertNotNull(panel);
    waitFor(() -> panel.grid.getCount() == 1);
    panel.query.setText("爱莉 狗");
    assertEquals(0, panel.grid.getCount());
    panel.query.setText("爱莉 猫猫");
    assertEquals(1, panel.grid.getCount());
    panel.grid.performItemClick(panel.grid.getChildAt(0), 0, 0);
    waitFor(() -> app.getSystemService(ClipboardManager.class).hasPrimaryClip());
    assertEquals(
        "image/png",
        app.getSystemService(ClipboardManager.class).getPrimaryClipDescription().getMimeType(0));
    helper.destroy();
    assertFalse(BubbleService.running);
  }

  @Test
  public void personalPack() throws Exception {
    File pack = new File("../../表情口袋/我的36张表情.zip");
    Assume.assumeTrue(pack.exists());
    try (InputStream input = new FileInputStream(pack)) {
      PocketArchive.read(
          input,
          (stream, name, tags, digest, index, total) -> {
            try (Incoming incoming = Incoming.read(app, stream)) {
              assertEquals(digest, incoming.digest);
              assertTrue(db.save(incoming, tags));
              assertArrayEquals(
                  Files.readAllBytes(new File("../../表情", name).toPath()),
                  Files.readAllBytes(album.file(index).toPath()));
            }
          });
    }
    assertEquals(36, db.list().size());
    assertEquals(15, db.list().stream().filter(s -> s.mime.equals("image/gif")).count());
    assertEquals(1, Tags.filter(db.list(), "粉发 冒爱心").size());
    assertEquals(1, Tags.filter(db.list(), "蓝发 摸头").size());
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel overlay = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    waitFor(() -> overlay.grid.getCount() == 36);
    overlay.query.setText("粉发");
    waitFor(() -> overlay.grid.getChildCount() >= 5 && thumbnail(overlay.grid.getChildAt(4)));

    overlay.query.setSelection(overlay.query.length());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS);
    screenshot(overlay, "floating");
    find(overlay, TextView.class, "点发").performClick();
    TapPage quick = find(overlay, TapPage.class, null);
    waitFor(() -> quick.isShown() && quick.getHeight() > 0 && thumbnail(quick));
    waitFor(() -> thumbnail(((ViewGroup) quick.getChildAt(2)).getChildAt(4)));
    screenshot(overlay, "quick");
    ImageView first = find(quick, ImageView.class, null);
    Object original = first.getTag();
    TextView next = find(quick, TextView.class, "下一页");
    TextView prev = find(quick, TextView.class, "上一页");
    assertTrue(next.isEnabled());
    assertFalse(prev.isEnabled());
    next.performClick();
    assertNotEquals(original, first.getTag());
    assertFalse(next.isEnabled());
    assertTrue(prev.isEnabled());
    overlay.query.setText("粉发 点头");
    assertFalse(prev.isEnabled());
    assertFalse(next.isEnabled());
    assertEquals(Tags.filter(db.list(), "粉发 点头").get(0).uri.toString(), first.getTag());
    overlay.query.setText("no-match-here");
    assertFalse(quick.isShown());
    assertTrue(overlay.empty.isShown());
    helper.destroy();
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity a = controller.get();
      View root = a.findViewById(android.R.id.content);
      SearchPanel panel = find(root, SearchPanel.class, null);
      GridView grid = panel.grid;
      waitFor(() -> grid.getCount() == 36 && grid.getChildCount() > 6);
      waitFor(() -> thumbnail(grid.getChildAt(6)));
      screenshot(root, "home");
      panel.query.setText("粉发");
      waitFor(
          () ->
              grid.getCount() >= 4
                  && find(grid.getChildAt(3), ImageView.class, null).getDrawable() != null);
      screenshot(root, "search");
      Sticker s = (Sticker) grid.getItemAtPosition(0);
      try (var edit =
          Robolectric.buildActivity(SaveActivity.class, SaveActivity.editIntent(a, s))
              .setup()
              .visible()) {
        View editRoot = edit.get().findViewById(android.R.id.content);
        waitFor(
            () ->
                find(editRoot, TextView.class, "保存").isEnabled()
                    && find(editRoot, ImageView.class, null).getDrawable() != null);
        screenshot(editRoot, "edit");
      }
    }
  }
}
