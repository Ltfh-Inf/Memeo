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
