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
import cn.biaoqing.pocket.PhotoImport.Policy;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "zh-rCN-w393dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PocketTest {
  Pocket app;
  Catalog db;
  AlbumDouble album;
  byte[] png;

  private static File testPhotos() {
    return new File(System.getenv().getOrDefault("MEMEO_TEST_PHOTOS", "../本地资料/测试素材/表情"));
  }

  @Before
  public void setup() throws Exception {
    app = (Pocket) RuntimeEnvironment.getApplication();
    EntryActivity.accept(app);
    new AutoUpdates(app).setEnabled(false);
    app.newTextReader = () -> file -> "";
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

  private Uri addAlbumEntry() {
    ContentValues values = new ContentValues();
    values.put("relative_path", Catalog.DIRECTORY);
    return album.insert(Catalog.ALBUM, values);
  }

  @Test
  public void mergeAcrossPages() throws Exception {
    for (int i = 0; i < 603; i++) {
      Uri uri = addAlbumEntry();
      db.getWritableDatabase()
          .execSQL(
              "insert into tagged(id,digest,tags,mime) values(?,?,?,?)",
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
      assertTrue(db.save(image, "爱莉希雅 猫猫", ""));
      db.edit(db.list().get(0), "猫猫，开心", "");
    }
    assertEquals(1, album.rows.size());
    assertEquals("Pictures/memeo/", album.rows.get(1L).getAsString("relative_path"));
    assertEquals("0", album.rows.get(1L).getAsString("is_pending"));
    assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
    assertEquals(1, db.list().size());
    Sticker s = db.list().get(0);
    assertEquals("猫猫 开心", s.tags);
    assertEquals(1, Tags.filter(db.list(), "猫 开心").size());
    assertTrue(Tags.filter(db.list(), "爱莉").isEmpty());
    db.edit(s, "Hi #hi Hi，猫猫 爱莉希雅", "");
    assertEquals("Hi 猫猫 爱莉希雅", db.list().get(0).tags);
    assertEquals(1, Tags.filter(db.list(), "hI 猫").size());
    assertEquals(0, Tags.filter(db.list(), "png").size());
    addAlbumEntry();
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
  public void deletingTheManagedCopyKeepsOriginalAndUnregisteredFiles() throws Exception {
    ContentValues source = new ContentValues();
    source.put("relative_path", "Pictures/Downloads/");
    source.put("mime_type", "image/png");
    Uri original = album.insert(Catalog.ALBUM, source);
    Files.write(album.file(1).toPath(), png);
    try (Incoming item = Incoming.open(app, original)) {
      db.save(item, "猫", "猫咪打盹");
    }
    Sticker saved = db.list().get(0);
    db.recordUse(saved);
    assertEquals(2, ContentUris.parseId(saved.uri));
    Uri unrelated = album.insert(Catalog.ALBUM, album.rows.get(2L));
    Files.write(album.file(3).toPath(), png);
    Sticker unregistered = new Sticker(unrelated, "", "", saved.mime, saved.digest, 0);
    unregistered.displayName = saved.displayName;
    assertEquals(Catalog.DeleteResult.CHANGED, db.delete(unregistered));
    assertEquals(Catalog.DeleteResult.DELETED, db.delete(saved));
    assertEquals(Catalog.DeleteResult.CHANGED, db.delete(saved));
    assertFalse(album.file(2).exists());
    assertEquals(Set.of(1L, 3L), album.rows.keySet());
    assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
    assertArrayEquals(png, Files.readAllBytes(album.file(3).toPath()));
    assertEquals(
        0, android.database.DatabaseUtils.queryNumEntries(db.getReadableDatabase(), "tagged"));
    assertTrue(db.list().isEmpty());
    assertTrue(db.byUsage().isEmpty());
    try (Incoming item = Incoming.open(app, original)) {
      assertTrue(db.save(item, "", "重新添加"));
    }
    assertEquals(0, db.byUsage().get(0).uses);
  }

  private Sticker savedSticker() throws Exception {
    try (Incoming item = image()) {
      db.save(item, "猫", "打盹");
    }
    return db.list().get(0);
  }

  @Test
  public void deleteRefusesAMovedRenamedOrReplacedPhoto() throws Exception {
    Sticker saved = savedSticker();
    ContentValues row = album.rows.get(1L);
    for (String location :
        new String[] {"Pictures/memeo2/", "Pictures/memeo/sub/", "Pictures/Memeo/", "DCIM/", ""}) {
      row.put("relative_path", location);
      assertTrue(db.list().isEmpty());
      assertTrue(db.byUsage().isEmpty());
      assertFalse(db.exists(saved));
      assertEquals(Catalog.DeleteResult.OUTSIDE_ALBUM, db.delete(saved));
    }
    row.put("relative_path", Catalog.DIRECTORY);
    row.put("_display_name", "other.png");
    assertEquals(Catalog.DeleteResult.CHANGED, db.delete(saved));
    row.put("_display_name", saved.displayName);
    Files.write(album.file(1).toPath(), new byte[] {9, 8, 7});
    assertEquals(Catalog.DeleteResult.CHANGED, db.delete(saved));
    assertArrayEquals(new byte[] {9, 8, 7}, Files.readAllBytes(album.file(1).toPath()));
    assertEquals(1, db.list().size());
  }

  @Test
  public void movingDuringDeleteRollsBackTagsAndUsage() throws Exception {
    Sticker saved = savedSticker();
    db.recordUse(saved);
    album.moveBeforeDelete = true;
    assertEquals(Catalog.DeleteResult.FAILED, db.delete(saved));
    assertTrue(album.file(1).exists());
    assertTrue(db.byUsage().isEmpty());
    album.rows.get(1L).put("relative_path", Catalog.DIRECTORY);
    Sticker kept = db.byUsage().get(0);
    assertEquals("猫", kept.tags);
    assertEquals("打盹", kept.description);
    assertEquals(1, kept.uses);
  }

  @Test
  public void editDeleteCanCancelOrRetryAfterPermissionFailure() throws Exception {
    Intent edit = SaveActivity.editIntent(app, savedSticker());
    try (var controller = Robolectric.buildActivity(SaveActivity.class, edit).setup().visible()) {
      SaveActivity activity = controller.get();
      View delete = activity.findViewById(R.id.delete_sticker);
      waitFor(delete::isEnabled);
      delete.performClick();
      AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
      first.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !first.isShowing());
      assertEquals(1, db.list().size());
      assertFalse(activity.isFinishing());
      album.denyDelete = true;
      delete.performClick();
      AlertDialog retry = ShadowAlertDialog.getLatestAlertDialog();
      assertTrue(retry.isShowing());
      retry.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> !retry.isShowing());
      assertFalse(activity.isFinishing());
      assertEquals("打盹", db.list().get(0).description);
      assertTrue(album.file(1).exists());
      album.denyDelete = false;
      delete.performClick();
      ShadowAlertDialog.getLatestAlertDialog()
          .getButton(AlertDialog.BUTTON_POSITIVE)
          .performClick();
      waitFor(activity::isFinishing);
      assertTrue(db.list().isEmpty());
      assertFalse(album.file(1).exists());
    }
  }

  @Test
  public void longPressFromHomeConfirmsDeletionAndRefreshesResults() throws Exception {
    Sticker saved = savedSticker();
    try (FloatingIcon icon = new FloatingIcon();
        var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      icon.host.expand();
      SearchPanel floating = ReflectionHelpers.getField(icon.host, "panel");
      waitFor(() -> floating.grid.getCount() == 1);
      assertNull(floating.grid.getOnItemLongClickListener());
      assertTrue(tagLabels(floating).contains("猫"));
      View root = controller.get().findViewById(android.R.id.content);
      SearchPanel panel = find(root, SearchPanel.class, null);
      GridView grid = panel.grid;
      panel.query.setText("打盹");
      waitFor(() -> allLoaded(grid, 1));
      assertTrue(grid.isLongClickable());
      beginSelection(grid, 0);
      assertTrue(controller.get().selecting());
      assertFalse(root.findViewById(R.id.add_sticker).isShown());
      assertTrue(root.findViewById(R.id.delete_selection).isShown());
      root.findViewById(R.id.delete_selection).performClick();
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      ImageView preview = dialog.findViewById(R.id.delete_preview);
      waitFor(() -> preview.getDrawable() != null);
      assertEquals(saved.uri.toString(), preview.getTag());
      assertTrue(db.exists(saved));
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> grid.getCount() == 0 && panel.empty.isShown());
      waitFor(() -> floating.grid.getCount() == 0 && floating.empty.isShown());
      assertTrue(root.findViewById(R.id.add_sticker).isShown());
      assertTrue(tagLabels(floating).isEmpty());
      assertEquals("打盹", panel.query.getText().toString());
      assertFalse(album.file(1).exists());
      assertTrue(db.byUsage().isEmpty());
    }
  }

  private void beginSelection(GridView grid, int i) {
    assertTrue(
        grid.getOnItemLongClickListener()
            .onItemLongClick(
                grid,
                grid.getChildAt(i - grid.getFirstVisiblePosition()),
                i,
                grid.getItemIdAtPosition(i)));
  }

  private void tapItem(GridView grid, int i) {
    assertTrue(
        grid.performItemClick(
            grid.getChildAt(i - grid.getFirstVisiblePosition()), i, grid.getItemIdAtPosition(i)));
  }

  private void saveDifferentPictures(int count) throws Exception {
    for (int i = 1; i <= count; i++) {
      Bitmap picture = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
      picture.eraseColor(Color.rgb(i, 100, 230));
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      picture.compress(Bitmap.CompressFormat.PNG, 100, data);
      try (Incoming item = Incoming.read(app, new ByteArrayInputStream(data.toByteArray()))) {
        db.save(item, "图" + i, "小猫");
      }
    }
  }

  @Test
  @Config(qualifiers = "en-w320dp-h568dp-port-mdpi")
  public void multiEditLargeSelectionSurvivesRotationDuringSave() throws Exception {
    addBatch(105);
    try (var page = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = page.get();
      View root = home.findViewById(android.R.id.content);
      GridView grid = find(root, SearchPanel.class, null).grid;
      waitFor(
          () ->
              grid.getCount() == 105 && grid.getChildCount() > 0 && thumbnail(grid.getChildAt(0)));
      beginSelection(grid, 0);
      home.findViewById(R.id.multi_all).performClick();
      home.findViewById(R.id.multi_notes).performClick();
      find(root, TextView.class, home.getString(R.string.multi_append)).performClick();
      EditText note = home.findViewById(R.id.multi_input);
      note.setText("previous");
      note.setText("Hello");
      View save = home.findViewById(R.id.multi_save);
      waitFor(save::isEnabled);
      assertEquals("Hello", ((TextView) home.findViewById(R.id.multi_after)).getText().toString());
      assertTrue(bounds(root).contains(bounds(home.findViewById(R.id.multi_effect))));
      screenshot(root, "multi-small");
      java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
      app.writes.execute(
          () -> {
            try {
              latch.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          });
      save.performClick();
      try {
        page.recreate();
        assertFalse(page.get().findViewById(R.id.multi_save).isEnabled());
      } finally {
        latch.countDown();
      }
      waitFor(() -> page.get().findViewById(R.id.multi_undo).isShown());
      for (Sticker sticker : db.list()) assertEquals("Hello", sticker.description);
      page.get().findViewById(R.id.multi_undo).performClick();
      waitFor(() -> !page.get().findViewById(R.id.multi_undo).isShown());
      for (Sticker sticker : db.list()) assertEquals("", sticker.description);
    }
  }

  @Test
  public void multiEditExactTagsAndProtectLastSearchableField() throws Exception {
    try (Incoming file = image()) {
      db.save(file, "Cat 猫", "第一行");
      db.save(file, "cat 猫猫", "");
      db.save(file, "", "只有描述");
    }
    List<Sticker> items = db.list();
    BatchEdit edit = new BatchEdit(items, true);
    edit.inputs.put(edit.mode, "ＣＡＴ，开心 #开心");
    BatchEdit.Plan add = edit.plan().calculate(items);
    assertEquals("Cat 猫 开心", add.changes.get(items.get(2).uri).after.tags);
    assertEquals("cat 猫猫 开心", add.changes.get(items.get(1).uri).after.tags);
    assertEquals(2, (int) Tags.frequencies(items, false).get("cat"));
    edit.mode = BatchEdit.Mode.REPLACE;
    edit.source = "猫";
    edit.inputs.put(edit.mode, "小猫 Cat");
    BatchEdit.Plan replace = edit.plan().calculate(items);
    assertEquals(1, replace.changes.size());
    assertEquals("Cat 小猫", replace.changes.get(items.get(2).uri).after.tags);
    edit.mode = BatchEdit.Mode.REMOVE;
    edit.removing.addAll(Arrays.asList("cat", "猫猫"));
    BatchEdit.Plan remove = edit.plan().calculate(items);
    assertEquals(1, remove.changes.size());
    assertEquals("猫", remove.changes.get(items.get(2).uri).after.tags);
    assertEquals(Set.of(items.get(1).uri), remove.skipped);
    edit.mode = BatchEdit.Mode.OVERWRITE;
    edit.inputs.put(edit.mode, "新标签");
    assertTrue(db.editBatch(edit.plan().calculate(items), false));
    assertEquals(3, Tags.filter(db.list(), "新标签").size());
    assertEquals("只有描述", db.list().get(0).description);
    assertEquals(3, album.rows.size());
  }

  @Test
  public void multiEditAndUndoAreAtomicAcrossAlbumChunksAndPreserveUsage() throws Exception {
    addBatch(305);
    List<Sticker> original = db.list();
    BatchEdit edit = new BatchEdit(original, false);
    edit.inputs.put(edit.mode, "共同描述");
    BatchEdit.Plan plan = edit.plan().calculate(original);
    db.recordUse(original.get(2));
    assertTrue(db.editBatch(plan, false));
    assertEquals(305, Tags.filter(db.list(), "共同描述").size());
    assertEquals(1, db.byUsage().get(0).uses);
    db.recordUse(original.get(2));
    assertTrue(db.editBatch(plan, true));
    assertEquals(2, db.byUsage().get(0).uses);
    assertEquals(0, Tags.filter(db.list(), "共同描述").size());
    album.rows.get(1L).put("is_trashed", 1);
    assertFalse(db.editBatch(plan, false));
    album.rows.get(1L).put("is_trashed", 0);
    assertTrue(db.editBatch(plan, false));
    db.edit(original.get(304), "其他", "单独修改");
    assertFalse(db.editBatch(plan, true));
    assertEquals(304, Tags.filter(db.list(), "共同描述").size());
    assertEquals(1, Tags.filter(db.list(), "单独修改").size());
    assertFalse(db.editBatch(plan, false));
  }

  @Test
  public void multiEditPreviewPagesContainOnlyChangesAndKeepTheCurrentImage() throws Exception {
    try (Incoming file = image()) {
      db.save(file, "蓝 日常", "保留");
      db.save(file, "红 日常", "同一句");
      db.save(file, "日常", "");
      db.save(file, "红 蓝 日常", "同一句");
    }
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      View root = home.findViewById(android.R.id.content);
      SearchPanel panel = find(root, SearchPanel.class, null);
      waitFor(() -> allLoaded(panel.grid, 4));
      beginSelection(panel.grid, 0);
      home.findViewById(R.id.multi_all).performClick();
      home.findViewById(R.id.multi_tags).performClick();
      EditText tags = home.findViewById(R.id.multi_input);
      TextView page = home.findViewById(R.id.multi_page);
      TextView before = home.findViewById(R.id.multi_before);
      View next = home.findViewById(R.id.multi_next);
      View prev = home.findViewById(R.id.multi_prev);
      assertFalse(before.isShown());
      tags.setText("新");
      for (int i = 0; i < 3; i++) next.performClick();
      assertEquals("4 / 4", page.getText().toString());
      assertEquals("蓝  日常", before.getText().toString());
      tags.setText("红");
      assertEquals("2 / 2", page.getText().toString());
      assertEquals("蓝  日常", before.getText().toString());
      assertFalse(next.isEnabled());
      prev.performClick();
      assertEquals("1 / 2", page.getText().toString());
      assertEquals("日常", before.getText().toString());
      next.performClick();
      tags.setText("蓝");
      assertEquals("1 / 2", page.getText().toString());
      assertEquals("日常", before.getText().toString());
      next.performClick();
      assertEquals("红  日常", before.getText().toString());
      tags.setText("日常");
      assertFalse(before.isShown());
      assertFalse(next.isShown());
      assertFalse(home.findViewById(R.id.multi_save).isEnabled());
      assertTrue(home.findViewById(R.id.multi_warning).isShown());
      home.findViewById(R.id.multi_back).performClick();
      home.findViewById(R.id.multi_notes).performClick();
      ((EditText) home.findViewById(R.id.multi_input)).setText("同一句");
      assertEquals("1 / 2", ((TextView) home.findViewById(R.id.multi_page)).getText().toString());
      assertEquals("无描述", ((TextView) home.findViewById(R.id.multi_before)).getText().toString());
      home.findViewById(R.id.multi_next).performClick();
      assertEquals("保留", ((TextView) home.findViewById(R.id.multi_before)).getText().toString());
      home.findViewById(R.id.multi_save).performClick();
      ShadowAlertDialog.getLatestAlertDialog()
          .getButton(AlertDialog.BUTTON_POSITIVE)
          .performClick();
      waitFor(() -> home.findViewById(R.id.multi_undo).isShown());
      assertEquals(4, Tags.filter(db.list(), "同一句").size());
      assertEquals(
          "已选 4 张", ((TextView) home.findViewById(R.id.selection_count)).getText().toString());
      home.findViewById(R.id.multi_undo).performClick();
      waitFor(() -> !home.findViewById(R.id.multi_undo).isShown());
      assertEquals(2, Tags.filter(db.list(), "同一句").size());
    }
  }

  @Test
  public void multiEditSelectionAcrossSearchesRotationAndUndo() throws Exception {
    saveDifferentPictures(4);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      View root = home.findViewById(android.R.id.content);
      SearchPanel panel = find(root, SearchPanel.class, null);
      waitFor(() -> allLoaded(panel.grid, 4));
      beginSelection(panel.grid, 0);
      panel.query.setText("图2");
      home.findViewById(R.id.multi_all).performClick();
      assertEquals(
          "已选 2 张", ((TextView) home.findViewById(R.id.selection_count)).getText().toString());
      home.findViewById(R.id.multi_all).performClick();
      assertEquals(
          "已选 1 张", ((TextView) home.findViewById(R.id.selection_count)).getText().toString());
      home.findViewById(R.id.multi_all).performClick();
      home.findViewById(R.id.multi_tags).performClick();
      assertFalse(home.findViewById(R.id.multi_save).isEnabled());
      ((EditText) home.findViewById(R.id.multi_input)).setText("可爱，可爱 图2");
      assertEquals(
          "将修改 2 张", ((TextView) home.findViewById(R.id.multi_effect)).getText().toString());
      home.findViewById(R.id.multi_next).performClick();
      assertEquals("图2", ((TextView) home.findViewById(R.id.multi_before)).getText().toString());
      find(root, TextView.class, "替换").performClick();
      find(root, TextView.class, home.getString(R.string.multi_chip, "图2", 1)).performClick();
      ((EditText) home.findViewById(R.id.multi_input)).setText("小鱼");
      assertEquals(
          "将修改 1 张", ((TextView) home.findViewById(R.id.multi_effect)).getText().toString());
      controller.recreate();
      MainActivity next = controller.get();
      SearchPanel restored = find(next.findViewById(android.R.id.content), SearchPanel.class, null);
      assertEquals("小鱼", ((EditText) next.findViewById(R.id.multi_input)).getText().toString());
      assertEquals("图2", ((TextView) next.findViewById(R.id.multi_before)).getText().toString());
      next.findViewById(R.id.multi_save).performClick();
      waitFor(() -> next.findViewById(R.id.multi_undo).isShown() && restored.grid.getCount() == 0);
      assertEquals(1, Tags.filter(db.list(), "小鱼").size());
      assertEquals("图2", restored.query.getText().toString());
      assertTrue(next.selecting());
      next.findViewById(R.id.multi_undo).performClick();
      waitFor(() -> !next.findViewById(R.id.multi_undo).isShown() && restored.grid.getCount() == 1);
      assertEquals(0, Tags.filter(db.list(), "小鱼").size());
      assertEquals(1, Tags.filter(db.list(), "图2").size());
      next.findViewById(R.id.multi_tags).performClick();
      next.onBackPressed();
      assertTrue(next.selecting());
      assertNull(next.findViewById(R.id.multi_input));
    }
  }

  @Test
  public void multiEditNotesAppendClearAndConfirmOnlyChangedItems() throws Exception {
    try (Incoming file = image()) {
      db.save(file, "", "唯一描述");
      db.save(file, "摇摆", "原文");
      db.save(file, "睡觉", "");
    }
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      View root = home.findViewById(android.R.id.content);
      SearchPanel panel = find(root, SearchPanel.class, null);
      waitFor(() -> allLoaded(panel.grid, 3));
      beginSelection(panel.grid, 0);
      home.findViewById(R.id.multi_all).performClick();
      home.findViewById(R.id.multi_notes).performClick();
      ((EditText) home.findViewById(R.id.multi_input)).setText("统一内容");
      home.findViewById(R.id.multi_save).performClick();
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !dialog.isShowing());
      assertEquals(0, Tags.filter(db.list(), "统一内容").size());
      find(root, TextView.class, "追加").performClick();
      ((EditText) home.findViewById(R.id.multi_input)).setText("  追加内容  ");
      home.findViewById(R.id.multi_next).performClick();
      assertEquals(
          "原文\n追加内容", ((TextView) home.findViewById(R.id.multi_after)).getText().toString());
      find(root, TextView.class, "覆盖").performClick();
      assertEquals("统一内容", ((EditText) home.findViewById(R.id.multi_input)).getText().toString());
      find(root, TextView.class, "清空").performClick();
      assertEquals(
          "将修改 1 张", ((TextView) home.findViewById(R.id.multi_effect)).getText().toString());
      assertTrue(home.findViewById(R.id.multi_warning).isShown());
      assertEquals("原文", ((TextView) home.findViewById(R.id.multi_before)).getText().toString());
      assertEquals("无描述", ((TextView) home.findViewById(R.id.multi_after)).getText().toString());
      assertFalse(home.findViewById(R.id.multi_prev).isShown());
      assertFalse(home.findViewById(R.id.multi_next).isShown());
      home.findViewById(R.id.multi_save).performClick();
      AlertDialog clear = ShadowAlertDialog.getLatestAlertDialog();
      clear.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> home.findViewById(R.id.multi_undo).isShown());
      assertEquals("唯一描述", db.list().get(2).description);
      assertEquals("", db.list().get(1).description);
      home.findViewById(R.id.multi_notes).performClick();
      find(root, TextView.class, "追加").performClick();
      ((EditText) home.findViewById(R.id.multi_input)).setText("新内容");
      home.findViewById(R.id.multi_save).performClick();
      waitFor(() -> home.findViewById(R.id.multi_input) == null);
      assertEquals("唯一描述\n新内容", db.list().get(2).description);
      assertEquals("新内容", db.list().get(1).description);
      assertEquals("摇摆", db.list().get(1).tags);
    }
  }

  private void registerGallery(String packageName, String action) {
    Intent intent = new Intent(action).setType("image/*");
    if (Intent.ACTION_GET_CONTENT.equals(action)) intent.addCategory(Intent.CATEGORY_OPENABLE);
    registerSystemHandler(packageName, intent);
  }

  private void registerSystemHandler(String packageName, Intent intent) {
    android.content.pm.ResolveInfo appInfo = new android.content.pm.ResolveInfo();
    appInfo.activityInfo = new android.content.pm.ActivityInfo();
    appInfo.activityInfo.packageName = packageName;
    appInfo.activityInfo.name = packageName + ".Select";
    appInfo.activityInfo.exported = true;
    appInfo.activityInfo.applicationInfo = new android.content.pm.ApplicationInfo();
    appInfo.activityInfo.applicationInfo.packageName = packageName;
    appInfo.activityInfo.applicationInfo.flags |= android.content.pm.ApplicationInfo.FLAG_SYSTEM;
    appInfo.isDefault = true;
    Shadows.shadowOf(app.getPackageManager()).addResolveInfoForIntent(intent, appInfo);
  }

  @Test
  public void photoPickerPrefersInstalledGalleryAndHonorsCancel() {
    registerGallery("com.google.android.apps.photos", Intent.ACTION_PICK);
    registerGallery("com.sec.android.gallery3d", Intent.ACTION_PICK);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      home.findViewById(R.id.add_sticker).performClick();
      var request = Shadows.shadowOf(home).getNextStartedActivityForResult();
      assertEquals("com.sec.android.gallery3d", request.intent.getPackage());
      assertEquals(Intent.ACTION_PICK, request.intent.getAction());
      assertTrue(request.intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
      home.onActivityResult(request.requestCode, Activity.RESULT_CANCELED, null);
      assertNull(Shadows.shadowOf(home).getNextStartedActivityForResult());
    }
  }

  @Test
  public void photoPickerWorksWithGalleryContentEntryAndStreamArray() {
    registerGallery("com.miui.gallery", Intent.ACTION_GET_CONTENT);
    Intent choice = PhotoPicker.gallery(app.getPackageManager());
    assertNotNull(choice);
    assertEquals(Intent.ACTION_GET_CONTENT, choice.getAction());
    assertEquals("com.miui.gallery", choice.getPackage());
    Uri one = addAlbumEntry(), two = addAlbumEntry();
    Intent result =
        new Intent()
            .putParcelableArrayListExtra(
                Intent.EXTRA_STREAM, new ArrayList<>(Arrays.asList(one, two, one)));
    assertEquals(Arrays.asList(one, two), Incoming.sources(result, true));
  }

  public static class PickerHost extends Activity {
    final List<Intent> tried = new ArrayList<>();

    @Override
    public void startActivityForResult(Intent request, int code) {
      tried.add(request);
      if (request.getPackage() != null) throw new SecurityException();
      if (!Intent.ACTION_OPEN_DOCUMENT.equals(request.getAction()))
        throw new ActivityNotFoundException();
    }
  }

  @Test
  public void photoPickerUnavailableFallsBackToMultiSelectDocuments() {
    registerGallery("com.sec.android.gallery3d", Intent.ACTION_PICK);
    try (var c = Robolectric.buildActivity(PickerHost.class).setup()) {
      assertTrue(PhotoPicker.open(c.get(), 20));
      List<Intent> tried = c.get().tried;
      assertEquals("com.sec.android.gallery3d", tried.get(0).getPackage());
      assertEquals(android.provider.MediaStore.ACTION_PICK_IMAGES, tried.get(1).getAction());
      Intent last = tried.get(tried.size() - 1);
      assertEquals(Intent.ACTION_OPEN_DOCUMENT, last.getAction());
      assertTrue(last.hasCategory(Intent.CATEGORY_OPENABLE));
      assertTrue(last.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
    }
  }

  @Test
  public void batchDeleteAcrossSearchesKeepsUncheckedPicturesAndCancelKeepsSelection()
      throws Exception {
    saveDifferentPictures(4);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      View root = home.findViewById(android.R.id.content);
      SearchPanel panel = find(root, SearchPanel.class, null);
      GridView grid = panel.grid;
      TextView count = home.findViewById(R.id.selection_count);
      waitFor(() -> allLoaded(grid, 4));
      beginSelection(grid, 0);
      assertEquals("已选 1 张", count.getText().toString());
      tapItem(grid, 1);
      tapItem(grid, 2);
      tapItem(grid, 1);
      assertEquals("已选 2 张", count.getText().toString());
      assertNotNull(grid.getChildAt(0).getForeground());
      assertNull(grid.getChildAt(1).getForeground());
      assertNull(Shadows.shadowOf(home).peekNextStartedActivity());
      panel.query.setText("图1");
      waitFor(() -> allLoaded(grid, 1));
      assertNull(grid.getChildAt(0).getForeground());
      tapItem(grid, 0);
      assertEquals("已选 3 张", count.getText().toString());
      root.findViewById(R.id.delete_selection).performClick();
      AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
      GridView review = first.findViewById(R.id.delete_preview);
      waitFor(() -> allLoaded(review, 3));
      assertEquals(4, review.getItemIdAtPosition(0));
      assertEquals(2, review.getItemIdAtPosition(1));
      assertEquals(1, review.getItemIdAtPosition(2));
      first.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !first.isShowing());
      assertEquals(4, db.list().size());
      assertTrue(home.selecting());
      root.findViewById(R.id.delete_selection).performClick();
      ShadowAlertDialog.getLatestAlertDialog()
          .getButton(AlertDialog.BUTTON_POSITIVE)
          .performClick();
      waitFor(() -> !home.selecting() && grid.getCount() == 0);
      assertEquals(Set.of(3L), album.rows.keySet());
      assertEquals("图3", db.list().get(0).tags);
      assertTrue(album.file(3).exists());
      assertEquals("图1", panel.query.getText().toString());
    }
  }

  @Test
  public void batchContinuesAfterChangedFileAndKeepsOnlyTheFailureSelected() throws Exception {
    saveDifferentPictures(3);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      GridView grid = find(home.findViewById(android.R.id.content), GridView.class, null);
      TextView count = home.findViewById(R.id.selection_count);
      waitFor(() -> allLoaded(grid, 3));
      beginSelection(grid, 0);
      tapItem(grid, 1);
      tapItem(grid, 2);
      home.findViewById(R.id.delete_selection).performClick();
      Files.write(album.file(2).toPath(), png);
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> !dialog.isShowing() && allLoaded(grid, 1));
      assertEquals("已选 1 张", count.getText().toString());
      assertNotNull(grid.getChildAt(0).getForeground());
      assertEquals(Set.of(2L), album.rows.keySet());
      assertTrue(album.file(2).exists());
      assertEquals("图2", db.list().get(0).tags);
      home.onBackPressed();
      assertFalse(home.selecting());
      assertFalse(home.isFinishing());
      assertFalse(grid.getChildAt(0).findViewById(R.id.selection_mark).isShown());
    }
  }

  @Test
  public void largeReviewScrollsToLastChosenImageAndCanBeCancelled() throws Exception {
    addBatch(9);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      GridView grid = find(home.findViewById(android.R.id.content), GridView.class, null);
      waitFor(() -> allLoaded(grid, 9));
      beginSelection(grid, 0);
      for (int i = 1; i < 9; i++) tapItem(grid, i);
      home.findViewById(R.id.delete_selection).performClick();
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      GridView review = dialog.findViewById(R.id.delete_preview);
      waitFor(() -> review.getCount() == 9 && review.canScrollList(1));
      assertTrue(review.getLastVisiblePosition() < 8);
      review.scrollListBy(review.getHeight());
      waitFor(
          () ->
              review.getLastVisiblePosition() == 8
                  && thumbnail(review.getChildAt(review.getChildCount() - 1)));
      assertEquals(1, review.getItemIdAtPosition(8));
      dialog.cancel();
      waitFor(() -> !dialog.isShowing());
      assertTrue(home.selecting());
      for (int i = 8; i >= 0; i--) tapItem(grid, i);
      assertFalse(home.selecting());
      assertTrue(home.findViewById(R.id.add_sticker).isShown());
      assertEquals(9, db.list().size());
    }
  }

  @Test
  public void checksFollowTheImageDuringScrollAndRefreshAndCancelDoesNotDelete() throws Exception {
    addBatch(36);
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity home = controller.get();
      SearchPanel panel = find(home.findViewById(android.R.id.content), SearchPanel.class, null);
      GridView grid = panel.grid;
      waitFor(
          () -> grid.getCount() == 36 && grid.getChildCount() > 0 && thumbnail(grid.getChildAt(0)));
      beginSelection(grid, 0);
      // Entering selection replaces the banner and add button with a bottom toolbar.
      // Let GridView finish its resize before asking it to jump to the last row.
      waitFor(() -> !grid.isLayoutRequested() && home.findViewById(R.id.multi_tags).getWidth() > 0);
      grid.setSelection(35);
      waitFor(
          () ->
              grid.getLastVisiblePosition() == 35
                  && thumbnail(grid.getChildAt(grid.getChildCount() - 1)));
      assertNull(grid.getChildAt(grid.getChildCount() - 1).getForeground());
      tapItem(grid, 35);
      album.rows.remove(36L);
      panel.refresh();
      waitFor(() -> grid.getCount() == 35 && grid.getLastVisiblePosition() == 34);
      TextView count = home.findViewById(R.id.selection_count);
      assertEquals("已选 1 张", count.getText().toString());
      assertNotNull(grid.getChildAt(grid.getChildCount() - 1).getForeground());
      home.findViewById(R.id.cancel_selection).performClick();
      assertFalse(home.selecting());
      assertEquals(35, db.list().size());
      assertTrue(home.findViewById(R.id.add_sticker).isShown());
    }
  }

  @Test
  public void identicalFilesAreIndependentAndEditingDoesNotResetUsage() throws Exception {
    try (Incoming original = image();
        Incoming second = image()) {
      assertTrue(db.save(original, "猫猫 开心", "旧描述"));
      Sticker first = db.list().get(0);
      db.recordUse(first);
      assertTrue(db.save(second, "", "　躲在被窝里，\n只露出眼睛！  "));
      db.close();
      List<Sticker> entries = db.list();
      assertEquals(2, entries.size());
      assertEquals(2, album.rows.size());
      Sticker added = entries.get(0);
      assertNotEquals(first.uri, added.uri);
      assertNotEquals(first.displayName, added.displayName);
      assertEquals("", added.tags);
      assertEquals("躲在被窝里，\n只露出眼睛！", added.description);
      assertEquals(0, added.uses);
      assertEquals(1, Tags.filter(entries, "被窝 眼睛").size());
      assertThrows(IOException.class, () -> db.save(second, "， #", "  \n　"));
      assertThrows(IOException.class, () -> db.edit(added, "", "　\t"));
      assertEquals(added.description, db.list().get(0).description);
      Sticker previous = entries.get(1);
      assertEquals(first.uri, previous.uri);
      assertEquals(1, previous.uses);
      assertEquals("猫猫 开心", previous.tags);
      assertEquals("旧描述", previous.description);
      assertEquals(Catalog.DeleteResult.DELETED, db.delete(added));
      assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
      assertEquals(first.uri, db.list().get(0).uri);
    }
  }

  @Test
  public void oldDatabaseGetsEmptyDescriptionWithoutLosingHistory() throws Exception {
    try (android.database.sqlite.SQLiteDatabase old =
        app.openOrCreateDatabase("tags.db", Context.MODE_PRIVATE, null)) {
      old.execSQL(
          "CREATE TABLE tagged (id INTEGER PRIMARY KEY,digest TEXT NOT NULL,tags TEXT NOT NULL,mime"
              + " TEXT NOT NULL,uses INTEGER NOT NULL DEFAULT 0,last_used INTEGER NOT NULL DEFAULT"
              + " 0)");
      old.execSQL("INSERT INTO tagged VALUES(1,'legacy','老标签','image/png',17,321)");
      old.setVersion(2);
    }
    addAlbumEntry();
    Files.write(album.file(1).toPath(), png);
    Sticker old = db.list().get(0);
    assertEquals("老标签", old.tags);
    assertEquals("", old.description);
    assertEquals(17, old.uses);
    db.edit(old, old.tags, "旧图也能补写描述");
    db.close();
    assertEquals(17, Tags.filter(db.list(), "老标签 补写").get(0).uses);
  }

  @Test
  public void bothSearchSurfacesMatchEitherFieldAndKeepAllTerms() throws Exception {
    addBatch(4);
    List<Sticker> items = db.list();
    db.edit(items.get(0), "猫猫 偷看", "");
    db.edit(items.get(1), "", "小狗趴着偷看，Ｈｉ！");
    db.edit(items.get(2), "猫猫", "躲在被窝里偷看");
    db.edit(items.get(3), "偷看", "偷看了一眼");
    List<Sticker> saved = db.list();
    assertEquals(4, Tags.filter(saved, "偷看").size());
    assertEquals(2, Tags.filter(saved, "猫猫 偷看").size());
    assertEquals(1, Tags.filter(saved, "猫猫 被窝").size());
    assertEquals(1, Tags.filter(saved, "hi").size());
    assertTrue(Tags.filter(saved, "猫猫 趴着").isEmpty());
    assertTrue(Tags.filter(saved, "猫躲").isEmpty());
    assertFalse(Tags.common(saved).contains("躲在被窝里偷看"));
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel floating = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      SearchPanel home =
          find(controller.get().findViewById(android.R.id.content), SearchPanel.class, null);
      for (SearchPanel panel : new SearchPanel[] {home, floating}) {
        waitFor(() -> panel.grid.getCount() == 4);
        panel.query.setText("偷看");
        assertEquals(4, panel.grid.getCount());
        panel.query.setText("猫猫 被窝");
        assertEquals(1, panel.grid.getCount());
        assertEquals(items.get(2).uri, ((Sticker) panel.grid.getItemAtPosition(0)).uri);
        panel.query.setText("小狗");
        assertEquals(1, panel.grid.getCount());
        assertEquals(items.get(1).uri, ((Sticker) panel.grid.getItemAtPosition(0)).uri);
      }
    } finally {
      helper.destroy();
    }
  }

  @Test
  public void floatingTagsShowTopNineWithoutLimitingSearchOrHome() throws Exception {
    addBatch(20);
    db.getWritableDatabase().execSQL("UPDATE tagged SET tags='表情' || id || '号', uses=21-id");
    try (FloatingIcon icon = new FloatingIcon()) {
      icon.view.performClick();
      SearchPanel panel = ReflectionHelpers.getField(icon.host, "panel");
      waitFor(() -> panel.grid.getCount() == 9);
      assertEquals(
          Arrays.asList("表情1号", "表情2号", "表情3号", "表情4号", "表情5号", "表情6号", "表情7号", "表情8号", "表情9号"),
          tagLabels(panel));
      find(panel.chips, TextView.class, "表情9号").performClick();
      assertEquals(9L, panel.grid.getItemIdAtPosition(0));
      panel.query.setText("表情20号");
      assertEquals(1, panel.grid.getCount());
      assertEquals(20L, panel.grid.getItemIdAtPosition(0));
    }
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      SearchPanel home =
          find(controller.get().findViewById(android.R.id.content), SearchPanel.class, null);
      waitFor(() -> home.grid.getCount() == 20);
      assertEquals(18, tagLabels(home).size());
    }
  }

  private List<String> tagLabels(SearchPanel panel) {
    List<String> labels = new ArrayList<>();
    for (int i = 0; i < panel.chips.getChildCount(); i++) {
      View child = panel.chips.getChildAt(i);
      if (child instanceof TextView chip) labels.add(chip.getText().toString());
    }
    return labels;
  }

  @Test
  public void ocrSettingPersistsAndOffNeverStartsAReader() throws Exception {
    assertEquals(OcrSettings.Mode.OFFLINE, app.ocr.mode());
    try (var page = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      selectOcr(page.get(), R.id.ocr_off);
      page.recreate();
      assertEquals(
          "关闭", ((TextView) page.get().findViewById(R.id.ocr_setting)).getText().toString());
    }
    assertEquals(OcrSettings.Mode.OFF, app.ocr.mode());
    app.newTextReader =
        () -> {
          throw new AssertionError("disabled reader");
        };
    Uri first = localPhoto("DCIM/A/"), second = localPhoto("DCIM/B/");
    try (var c = openPhoto(first, "com.tencent.mobileqq")) {
      fillPhoto(c.get()).performClick();
      waitFor(c.get()::isFinishing);
    }
    try (var c = openBatch(Arrays.asList(first, second), "com.tencent.mobileqq")) {
      TextView save = fillPhoto(c.get());
      assertFalse(((Switch) c.get().findViewById(R.id.ocr_batch)).isChecked());
      assertFalse(c.get().findViewById(R.id.ocr_spinner).isShown());
      save.performClick();
      waitFor(c.get()::isFinishing);
    }
    assertEquals(3, db.list().size());
    assertTrue(db.list().stream().allMatch(item -> item.description.isEmpty()));
  }

  @Test
  public void ocrPrefillsAnEditableSingleAndLeavesExistingFilesAlone() throws Exception {
    app.newTextReader =
        () ->
            file -> {
              assertNotSame(Looper.getMainLooper(), Looper.myLooper());
              assertTrue(file.length() > 0);
              return "  今天～\n也想你❤️！  ";
            };
    try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      EditText description = a.findViewById(R.id.sticker_description);
      waitFor(() -> description.getText().toString().equals("今天\n也想你"));
      description.setText("今天也想你❤️！");
      a.findViewById(R.id.import_save).performClick();
      waitFor(a::isFinishing);
    }
    Sticker saved = db.list().get(0);
    assertEquals("今天也想你❤️！", saved.description);
    assertEquals(1, Tags.filter(db.list(), "想你").size());
    app.newTextReader =
        () -> {
          throw new AssertionError("existing file");
        };
    try (var c = openPhoto(saved.uri, app.getPackageName())) {
      waitFor(() -> c.get().findViewById(R.id.import_save).isEnabled());
      assertEquals(
          saved.description,
          ((EditText) c.get().findViewById(R.id.sticker_description)).getText().toString());
    }
  }

  @Test
  public void ocrSingleDoesNotOverwriteTypingOrAnIntentionalClear() throws Exception {
    for (String manual : new String[] {"手写", ""}) {
      java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
      app.newTextReader =
          () ->
              file -> {
                gate.await(6, TimeUnit.SECONDS);
                return "迟到的识别结果";
              };
      try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
        SaveActivity a = c.get();
        TextView save = fillPhoto(a);
        EditText desc = a.findViewById(R.id.sticker_description);
        assertTrue(a.findViewById(R.id.ocr_spinner).isShown());
        desc.setText("先输入");
        assertFalse(a.findViewById(R.id.ocr_spinner).isShown());
        desc.setText(manual);
        gate.countDown();
        TextScan s = ReflectionHelpers.getField(a, "scan");
        waitFor(() -> s.remaining() == 0);
        assertEquals(manual, desc.getText().toString());
        save.performClick();
        waitFor(a::isFinishing);
      } finally {
        gate.countDown();
      }
      assertEquals(manual, db.list().get(0).description);
    }
  }

  @Test
  public void ocrSpinnerStaysNextToTheLabelUntilTheResultArrives() throws Exception {
    var gate = new java.util.concurrent.CountDownLatch(1);
    app.newTextReader =
        () ->
            file -> {
              gate.await(10, TimeUnit.SECONDS);
              return "贴贴～";
            };
    try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      View root = a.findViewById(android.R.id.content);
      ProgressBar spinner = a.findViewById(R.id.ocr_spinner);
      TextView message = a.findViewById(R.id.ocr_busy);
      EditText input = a.findViewById(R.id.sticker_description);
      waitFor(() -> spinner.isShown() && spinner.getWidth() > 0);
      assertTrue(spinner.isIndeterminate());
      assertEquals(a.ui.dp(16), spinner.getWidth());
      assertEquals(a.ui.dp(16), spinner.getHeight());
      assertEquals(Ui.VIOLET, spinner.getIndeterminateTintList().getDefaultColor());
      // The first frame must be visible even before the system advances its animation.
      var ring = spinner.getIndeterminateDrawable();
      int size = spinner.getWidth();
      Bitmap first = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
      Bitmap next = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
      ring.setLevel(0);
      ring.draw(new Canvas(first));
      assertFalse(first.sameAs(next));
      ring.setLevel(2500);
      ring.draw(new Canvas(next));
      assertFalse(first.sameAs(next));
      assertEquals("正在识别…", message.getText().toString());
      View label = find(root, TextView.class, "图片描述");
      assertTrue(bounds(label).right < bounds(spinner).left);
      assertTrue(bounds(spinner).right < bounds(message).left);
      assertEquals(bounds(label).centerY(), bounds(spinner).centerY(), 1);
      int top = bounds(input).top;
      screenshot(root, "ocr-reading");
      gate.countDown();
      waitFor(() -> input.getText().toString().equals("贴贴"));
      assertFalse(spinner.isShown());
      assertFalse(message.isShown());
      assertEquals(top, bounds(input).top);
    } finally {
      gate.countDown();
    }
  }

  @Test
  public void ocrBatchSpinnerAdvancesAndDisappearsWhenDisabled() throws Exception {
    var first = new java.util.concurrent.CountDownLatch(1);
    var second = new java.util.concurrent.CountDownLatch(1);
    var index = new java.util.concurrent.atomic.AtomicInteger();
    app.newTextReader =
        () ->
            file -> {
              (index.incrementAndGet() == 1 ? first : second).await(10, TimeUnit.SECONDS);
              return "猫猫";
            };
    var selected = Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/"));
    try (var c = openBatch(selected, "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      View spinner = a.findViewById(R.id.ocr_spinner);
      TextView message = a.findViewById(R.id.ocr_busy);
      waitFor(() -> spinner.isShown() && "识别中 1/2".contentEquals(message.getText()));
      first.countDown();
      waitFor(() -> "识别中 2/2".contentEquals(message.getText()));
      assertTrue(spinner.isShown());
      screenshot(a.findViewById(android.R.id.content), "ocr-reading-batch");
      Switch toggle = a.findViewById(R.id.ocr_batch);
      toggle.setChecked(false);
      assertFalse(spinner.isShown());
      toggle.setChecked(true);
      assertTrue(spinner.isShown());
      second.countDown();
      waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
      assertFalse(spinner.isShown());
    } finally {
      first.countDown();
      second.countDown();
    }
  }

  @Test
  public void ocrSaveWaitsForSingleAndReaderFailureDoesNotDiscardTags() throws Exception {
    for (boolean fail : new boolean[] {false, true}) {
      java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
      app.newTextReader =
          () ->
              file -> {
                gate.await(6, TimeUnit.SECONDS);
                if (fail) throw new UnsatisfiedLinkError();
                return "猫猫";
              };
      try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
        SaveActivity a = c.get();
        TextView save = fillPhoto(a);
        save.performClick();
        assertFalse(save.isEnabled());
        assertFalse(a.isFinishing());
        assertTrue(a.findViewById(R.id.ocr_spinner).isShown());
        gate.countDown();
        waitFor(a::isFinishing);
      } finally {
        gate.countDown();
      }
      assertEquals(fail ? "" : "猫猫", db.list().get(0).description);
    }
  }

  @Test
  public void ocrBatchCorrectedTextSurvivesRotationAndMissingImagesAreFlagged() throws Exception {
    Sticker kept = registerExisting("不变");
    Uri first = localPhoto("DCIM/A/"),
        second = localPhoto("DCIM/B/"),
        third = localPhoto("DCIM/C/");
    java.util.concurrent.atomic.AtomicInteger reads =
        new java.util.concurrent.atomic.AtomicInteger();
    app.newTextReader =
        () ->
            file -> {
              int n = reads.incrementAndGet();
              if (n == 2) throw new IOException();
              return n == 1 ? "吃瓜🍉" : "晚安～！";
            };
    try (var c = openBatch(Arrays.asList(first, kept.uri, second, third), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      TextView save = a.findViewById(R.id.import_save);
      View review = a.findViewById(R.id.ocr_results);
      waitFor(() -> review.isShown() && review.getWidth() > 0);
      assertEquals(3, reads.get());
      assertNull(a.findViewById(R.id.sticker_description));
      save.performClick();
      AlertDialog warning = ShadowAlertDialog.getLatestAlertDialog();
      assertTrue(warning.isShowing());
      assertEquals("仅保存 2 张", warning.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
      warning.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !warning.isShowing());
      assertEquals(1, db.list().size());
      ((EditText) a.findViewById(R.id.sticker_tags)).setText("测试");
      screenshot(a.findViewById(android.R.id.content), "ocr-batch");
      review.performClick();
      Dialog dialog = ShadowDialog.getLatestDialog();
      ListView list = dialog.findViewById(R.id.ocr_results_list);
      waitFor(() -> list.getChildCount() == 3);
      screenshot(dialog.getWindow().getDecorView(), "ocr-review");
      list.performItemClick(list.getChildAt(0), 0, 0);
      Dialog edit = ShadowDialog.getLatestDialog();
      ((EditText) edit.findViewById(R.id.ocr_edit)).setText("小猫吃瓜🍉！");
      edit.findViewById(R.id.batch_next).performClick();
      assertEquals("", ((EditText) edit.findViewById(R.id.ocr_edit)).getText().toString());
      edit.findViewById(R.id.batch_prev).performClick();
      waitFor(() -> edit.findViewById(R.id.ocr_edit).getWidth() > 0);
      screenshot(edit.getWindow().getDecorView(), "batch-edit-description");
      assertEquals("小猫吃瓜🍉！", ((EditText) edit.findViewById(R.id.ocr_edit)).getText().toString());
      edit.findViewById(R.id.batch_done).performClick();
      waitFor(() -> !edit.isShowing());
      dialog.findViewById(R.id.batch_filter_edited).performClick();
      assertEquals(1, list.getCount());
      dialog.findViewById(R.id.batch_filter_empty).performClick();
      assertEquals(1, list.getCount());
      dialog.dismiss();
      c.recreate();
      SaveActivity restored = c.get();
      waitFor(() -> restored.findViewById(R.id.ocr_results).isShown());
      restored.findViewById(R.id.import_save).performClick();
      waitFor(restored::isFinishing);
    }
    assertEquals(3, reads.get());
    assertEquals(4, db.list().size());
    assertEquals(1, Tags.filter(db.list(), "测试 小猫吃瓜").size());
    assertEquals(1, Tags.filter(db.list(), "测试 晚安").size());
    assertTrue(db.list().stream().anyMatch(s -> s.description.equals("晚安")));
    assertTrue(db.list().stream().anyMatch(s -> s.description.equals("小猫吃瓜🍉！")));
    assertEquals(1, db.list().stream().filter(s -> s.description.isEmpty()).count());
    assertEquals("保留描述", db.byUsage().get(0).description);
  }

  @Test
  public void ocrBatchSavesWithOnlyRecognizedTextOrManualTextEvenWhenDisabled() throws Exception {
    app.newTextReader = () -> file -> "识别文字～";
    for (int n = 0; n < 2; n++) {
      try (var c =
          openBatch(
              Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/")),
              "com.tencent.mobileqq")) {
        SaveActivity a = c.get();
        waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
        if (n == 1) {
          a.findViewById(R.id.ocr_batch).performClick();
          a.findViewById(R.id.ocr_results).performClick();
          Dialog list = ShadowDialog.getLatestDialog();
          ListView rows = list.findViewById(R.id.ocr_results_list);
          waitFor(() -> rows.getChildCount() == 2);
          rows.performItemClick(rows.getChildAt(0), 0, 0);
          Dialog edit = ShadowDialog.getLatestDialog();
          EditText field = edit.findViewById(R.id.ocr_edit);
          assertEquals(0, field.length());
          field.setText("第一张！");
          edit.findViewById(R.id.batch_next).performClick();
          field.setText("第二张！");
          edit.dismiss();
          list.dismiss();
          waitFor(() -> !list.isShowing());
          a.findViewById(R.id.ocr_batch).performClick();
          waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
        }
        a.findViewById(R.id.import_save).performClick();
        waitFor(a::isFinishing);
      }
    }
    assertEquals(4, db.list().size());
    assertTrue(db.list().stream().allMatch(s -> s.tags.isEmpty()));
    assertEquals(2, Tags.filter(db.list(), "识别文字").size());
    assertEquals(2, Tags.filter(db.list(), "张！").size());
    assertEquals(OcrSettings.Mode.OFFLINE, app.ocr.mode());
  }

  @Test
  public void ocrBatchWaitsForOutstandingPhotosAndRetainsEachNote() throws Exception {
    java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
    java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
    app.newTextReader =
        () ->
            file -> {
              gate.await(6, TimeUnit.SECONDS);
              return "第" + n.incrementAndGet() + "张";
            };
    try (var c =
        openBatch(
            Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/")), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      TextView save = fillPhoto(a);
      save.performClick();
      assertFalse(save.isEnabled());
      assertTrue(db.list().isEmpty());
      gate.countDown();
      waitFor(a::isFinishing);
    } finally {
      gate.countDown();
    }
    assertEquals(1, Tags.filter(db.list(), "第1张 猫猫").size());
    assertEquals(1, Tags.filter(db.list(), "第2张 猫猫").size());
  }

  private Uri localPhoto(String folder) throws IOException {
    ContentValues values = new ContentValues();
    values.put("mime_type", "image/png");
    values.put("volume_name", "external_primary");
    values.put("relative_path", folder);
    values.put("_display_name", "测试.png");
    Uri uri = album.insert(Catalog.ALBUM, values);
    Files.write(album.file(ContentUris.parseId(uri)).toPath(), png);
    return uri;
  }

  private org.robolectric.android.controller.ActivityController<SaveActivity> openPhoto(
      Uri uri, String caller) {
    return openPhoto(uri, caller, null);
  }

  private org.robolectric.android.controller.ActivityController<SaveActivity> openPhoto(
      Uri uri, String caller, Bundle state) {
    Intent i =
        caller.equals(app.getPackageName())
            ? new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/png")
            : new Intent(Intent.ACTION_SEND)
                .setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri);
    var controller = Robolectric.buildActivity(SaveActivity.class, i);
    Shadows.shadowOf(controller.get()).setCallingPackage(caller);
    return state == null ? controller.setup().visible() : controller.setup(state).visible();
  }

  private TextView fillPhoto(SaveActivity a) throws Exception {
    TextView save = a.findViewById(R.id.import_save);
    waitFor(save::isEnabled);
    assertEquals("保存", save.getText().toString());
    ((EditText) a.findViewById(R.id.sticker_tags)).setText("猫猫 开心");
    return save;
  }

  private Dialog importNotice(SaveActivity a) throws Exception {
    waitFor(
        () -> ShadowDialog.getLatestDialog() != null && ShadowDialog.getLatestDialog().isShowing());
    Dialog dialog = ShadowDialog.getLatestDialog();
    assertEquals("确定", ((TextView) dialog.findViewById(R.id.import_confirm)).getText().toString());
    assertEquals("取消", ((TextView) dialog.findViewById(R.id.import_cancel)).getText().toString());
    assertNotNull(find(dialog.findViewById(android.R.id.content), CheckBox.class, "记住本次选择"));
    assertFalse(a.findViewById(R.id.sticker_tags).isEnabled());
    if (a.findViewById(R.id.batch_preview) == null)
      assertFalse(a.findViewById(R.id.sticker_description).isEnabled());
    else {
      assertNull(a.findViewById(R.id.sticker_description));
      assertFalse(a.findViewById(R.id.ocr_batch).isEnabled());
    }
    assertFalse(a.findViewById(R.id.import_save).isEnabled());
    assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
    assertNull(Shadows.shadowOf(a).getLastIntentSenderRequest());
    return dialog;
  }

  private void chooseMove(SaveActivity a) throws Exception {
    Dialog d = importNotice(a);
    d.findViewById(R.id.import_move).performClick();
    d.findViewById(R.id.import_confirm).performClick();
  }

  @Test
  public void cancellingImportOrUsingBackReturnsWithoutChangingThePhotoOrReminder()
      throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    for (boolean back : new boolean[] {false, true}) {
      try (var controller =
          openPhoto(uri, back ? "com.sec.android.gallery3d" : app.getPackageName())) {
        SaveActivity a = controller.get();
        Dialog dialog = importNotice(a);
        dialog.findViewById(R.id.import_move).performClick();
        dialog.findViewById(R.id.import_remember).performClick();
        if (back) dialog.cancel();
        else dialog.findViewById(R.id.import_cancel).performClick();
        waitFor(a::isFinishing);
        assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
        assertEquals(0, album.moves);
        assertTrue(db.list().isEmpty());
        assertEquals(1, album.rows.size());
        assertEquals("DCIM/Camera/", album.rows.get(1L).getAsString("relative_path"));
        assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
      }
    }
  }

  private void mediaManagement(boolean allowed) {
    Shadows.shadowOf(app.getSystemService(AppOpsManager.class))
        .setMode(
            AppOpsManager.permissionToOp(android.Manifest.permission.MANAGE_MEDIA),
            app.getApplicationInfo().uid,
            app.getPackageName(),
            allowed ? AppOpsManager.MODE_ALLOWED : AppOpsManager.MODE_IGNORED);
    assertEquals(allowed, android.provider.MediaStore.canManageMedia(app));
  }

  private void supportMediaSettings(boolean specific) {
    Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA);
    if (specific) intent.setData(Uri.parse("package:" + app.getPackageName()));
    registerSystemHandler("com.android.settings", intent);
    mediaManagement(false);
  }

  private AlertDialog mediaPrompt() throws Exception {
    waitFor(
        () ->
            ShadowAlertDialog.getLatestAlertDialog() != null
                && ShadowAlertDialog.getLatestAlertDialog().isShowing());
    return ShadowAlertDialog.getLatestAlertDialog();
  }

  @Test
  public void mediaMoveCanSkipGuideAndStillUseNormalWriteConfirmation() throws Exception {
    supportMediaSettings(true);
    Uri photo = localPhoto("DCIM/Camera/");
    try (var c = openPhoto(photo, app.getPackageName())) {
      SaveActivity a = c.get();
      chooseMove(a);
      AlertDialog prompt = mediaPrompt();
      assertFalse(a.findViewById(R.id.import_save).isEnabled());
      assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
      View view = prompt.getWindow().getDecorView();
      waitFor(() -> view.getWidth() > 0);
      screenshot(view, "media-guide");
      CheckBox skip = prompt.findViewById(R.id.media_skip);
      assertFalse(skip.isChecked());
      skip.performClick();
      prompt.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
      fillPhoto(a);
      assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
      assertNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
      assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
      assertEquals(0, album.moves);
    }
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    album.denyMove = album.enableWritePrompt = true;
    try (var c = openPhoto(photo, app.getPackageName())) {
      SaveActivity a = c.get();
      fillPhoto(a).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      assertEquals(photo, album.requestedItems.getItemAt(0).getUri());
      a.onActivityResult(
          Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode,
          Activity.RESULT_CANCELED,
          null);
      assertEquals(0, album.moves);
    }
    try (var c = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = c.get();
      assertEquals("未开启", ((TextView) a.findViewById(R.id.media_status)).getText().toString());
      screenshot(a.findViewById(android.R.id.content), "media-settings");
      a.findViewById(R.id.media_access).performClick();
      AlertDialog prompt = mediaPrompt();
      assertNull(prompt.findViewById(R.id.media_skip));
      prompt.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
    }
  }

  @Test
  public void mediaMoveGrantWaitsForReturnAndDoesNotSaveOnItsOwn() throws Exception {
    supportMediaSettings(true);
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    Uri photo = localPhoto("DCIM/A/");
    Bundle saved = new Bundle();
    int requestCode;
    try (var c = openPhoto(photo, "com.sec.android.gallery3d")) {
      SaveActivity a = c.get();
      mediaPrompt().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastRequestedPermission() != null);
      var request = Shadows.shadowOf(a).getLastRequestedPermission();
      var runtime = Shadows.shadowOf(a).getNextStartedActivityForResult();
      assertEquals(request.requestCode, runtime.requestCode);
      assertEquals("android.content.pm.action.REQUEST_PERMISSIONS", runtime.intent.getAction());
      var permissions = Arrays.asList(request.requestedPermissions);
      assertTrue(permissions.contains(android.Manifest.permission.READ_MEDIA_IMAGES));
      assertTrue(permissions.contains(android.Manifest.permission.ACCESS_MEDIA_LOCATION));
      assertEquals(
          Build.VERSION.SDK_INT >= 34,
          permissions.contains(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED));
      assertNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
      Shadows.shadowOf((Application) app).grantPermissions(request.requestedPermissions);
      a.onRequestPermissionsResult(
          request.requestCode, request.requestedPermissions, new int[permissions.size()]);
      var intent = Shadows.shadowOf(a).getNextStartedActivityForResult();
      assertNotNull(intent);
      assertEquals(
          android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA, intent.intent.getAction());
      assertEquals("package:" + app.getPackageName(), intent.intent.getDataString());
      assertFalse(a.findViewById(R.id.import_save).isEnabled());
      requestCode = intent.requestCode;
      c.saveInstanceState(saved);
    }
    mediaManagement(true);
    try (var c = openPhoto(photo, "com.sec.android.gallery3d", saved)) {
      SaveActivity a = c.get();
      a.onActivityResult(requestCode, Activity.RESULT_CANCELED, null);
      fillPhoto(a);
      assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
      assertEquals(0, album.moves);
      assertEquals(R.string.media_on, a.mediaAccess.status());
    }
    try (var c = openPhoto(photo, app.getPackageName())) {
      SaveActivity a = c.get();
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
      assertEquals(1, album.moves);
    }
  }

  @Test
  public void mediaBatchOneGuideAndDeniedOrPartialAccessStillAllowsEditing() throws Exception {
    supportMediaSettings(false);
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    Uri first = localPhoto("DCIM/A/"), second = localPhoto("DCIM/B/");
    try (var c = openBatch(Arrays.asList(first, second), app.getPackageName())) {
      SaveActivity a = c.get();
      AlertDialog prompt = mediaPrompt();
      prompt.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastRequestedPermission() != null);
      var request = Shadows.shadowOf(a).getLastRequestedPermission();
      var runtime = Shadows.shadowOf(a).getNextStartedActivityForResult();
      assertEquals(request.requestCode, runtime.requestCode);
      assertEquals("android.content.pm.action.REQUEST_PERMISSIONS", runtime.intent.getAction());
      if (Build.VERSION.SDK_INT >= 34)
        Shadows.shadowOf((Application) app)
            .grantPermissions(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
      a.onRequestPermissionsResult(
          request.requestCode, request.requestedPermissions, new int[] {-1});
      fillPhoto(a);
      assertSame(prompt, ShadowAlertDialog.getLatestAlertDialog());
      assertNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
      assertEquals(0, album.moves);
    }
    try (var c = openPhoto(first, app.getPackageName())) {
      mediaPrompt().cancel();
      fillPhoto(c.get());
      assertEquals(0, album.moves);
    }
  }

  @Test
  public void mediaAccessNotOfferedForCopyChatOrRegisteredImages() throws Exception {
    supportMediaSettings(true);
    Uri photo = localPhoto("DCIM/Camera/");
    PhotoImport.setGalleryDefault(app, Policy.COPY);
    try (var c = openPhoto(photo, app.getPackageName())) {
      fillPhoto(c.get());
      assertNull(Shadows.shadowOf(c.get()).getLastRequestedPermission());
    }
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    try (var c = openPhoto(photo, "com.tencent.mm")) {
      fillPhoto(c.get());
    }
    try (var c = openPhoto(registerExisting("已有").uri, app.getPackageName())) {
      fillPhoto(c.get());
    }
    assertNull(ShadowAlertDialog.getLatestAlertDialog());
  }

  @Test
  public void mediaSettingsFallBackToListAndRefreshAfterPermissionChanges() throws Exception {
    supportMediaSettings(false);
    Shadows.shadowOf((Application) app)
        .grantPermissions(
            android.Manifest.permission.READ_MEDIA_IMAGES,
            android.Manifest.permission.ACCESS_MEDIA_LOCATION);
    try (var c = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = c.get();
      TextView status = a.findViewById(R.id.media_status);
      a.findViewById(R.id.media_access).performClick();
      mediaPrompt().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      var intent = Shadows.shadowOf(a).getNextStartedActivityForResult();
      assertNotNull(intent);
      assertEquals(
          android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA, intent.intent.getAction());
      assertNull(intent.intent.getData());
      assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
      c.pause();
      mediaManagement(true);
      a.onActivityResult(intent.requestCode, Activity.RESULT_CANCELED, null);
      c.resume();
      assertEquals("已开启", status.getText().toString());
      a.findViewById(R.id.media_access).performClick();
      assertNotNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
      c.pause();
      Shadows.shadowOf((Application) app)
          .denyPermissions(android.Manifest.permission.ACCESS_MEDIA_LOCATION);
      c.resume();
      assertEquals("部分开启", status.getText().toString());
      c.pause();
      mediaManagement(false);
      c.resume();
      assertEquals("未开启", status.getText().toString());
    }
  }

  @Test
  public void mediaMoveDeniedInSystemSettingsResumesEditorOnce() throws Exception {
    supportMediaSettings(true);
    Shadows.shadowOf((Application) app)
        .grantPermissions(
            android.Manifest.permission.READ_MEDIA_IMAGES,
            android.Manifest.permission.ACCESS_MEDIA_LOCATION);
    try (var c = openPhoto(localPhoto("DCIM/Camera/"), app.getPackageName())) {
      SaveActivity a = c.get();
      chooseMove(a);
      AlertDialog prompt = mediaPrompt();
      prompt.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      var intent = Shadows.shadowOf(a).getNextStartedActivityForResult();
      assertNotNull(intent);
      assertFalse(a.findViewById(R.id.import_save).isEnabled());
      a.onActivityResult(intent.requestCode, Activity.RESULT_CANCELED, null);
      fillPhoto(a);
      assertSame(prompt, ShadowAlertDialog.getLatestAlertDialog());
      assertNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
      assertEquals(R.string.media_off, a.mediaAccess.status());
      assertEquals(0, album.moves);
    }
  }

  @Test
  public void mediaSettingsHiddenWithoutSystemHandler() {
    try (var c = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      assertNull(c.get().findViewById(R.id.media_access));
    }
  }

  @Test
  @Config(sdk = 32)
  public void mediaManagementOnAndroid12RequestsLegacyReadAndPhotoLocationOnly() throws Exception {
    supportMediaSettings(true);
    try (var c = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = c.get();
      a.findViewById(R.id.media_access).performClick();
      mediaPrompt().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastRequestedPermission() != null);
      assertArrayEquals(
          new String[] {
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.ACCESS_MEDIA_LOCATION
          },
          Shadows.shadowOf(a).getLastRequestedPermission().requestedPermissions);
    }
  }

  @Test
  public void importNoticePrecedesInputAndOnlySaveMovesThePhoto() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      Dialog dialog = importNotice(a);
      View content = dialog.getWindow().getDecorView();
      waitFor(() -> content.getWidth() > 0);
      screenshot(content, "import-choice");
      assertTrue(dialog.findViewById(R.id.import_copy).isSelected());
      assertFalse(dialog.findViewById(R.id.import_move).isSelected());
      assertFalse(((CheckBox) dialog.findViewById(R.id.import_remember)).isChecked());
      dialog.findViewById(R.id.import_move).performClick();
      assertFalse(dialog.findViewById(R.id.import_copy).isSelected());
      assertTrue(dialog.findViewById(R.id.import_move).isSelected());
      dialog.findViewById(R.id.import_confirm).performClick();
      waitFor(() -> !dialog.isShowing() && a.findViewById(R.id.import_save).isEnabled());
      assertTrue(a.findViewById(R.id.sticker_tags).isEnabled());
      assertTrue(a.findViewById(R.id.sticker_description).isEnabled());
      assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
      assertEquals(0, album.moves);
      assertTrue(db.list().isEmpty());
      TextView save = a.findViewById(R.id.import_save);
      save.performClick();
      assertFalse(a.isFinishing());
      assertTrue(db.list().isEmpty());
      fillPhoto(a);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
      screenshot(a.findViewById(android.R.id.content), "gallery-save");
      save.performClick();
      waitFor(a::isFinishing);
      assertSame(dialog, ShadowDialog.getLatestDialog());
    }
    assertEquals(1, album.moves);
    assertEquals(1, album.rows.size());
    assertEquals(Catalog.DIRECTORY, album.rows.get(1L).getAsString("relative_path"));
    db.close();
    Sticker sticker = db.list().get(0);
    assertEquals(uri, sticker.uri);
    assertEquals("测试.png", sticker.displayName);
    assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
    assertTrue(db.exists(sticker));
    assertEquals(Catalog.DeleteResult.DELETED, db.delete(sticker));
    assertTrue(album.rows.isEmpty());
  }

  @Test
  public void rememberOnConfirmAppliesToNextGallerySourceAndSettingsCanResetIt() throws Exception {
    Uri uri = localPhoto("Pictures/朋友/");
    try (var controller = openPhoto(uri, "com.sec.android.gallery3d")) {
      SaveActivity a = controller.get();
      Dialog d = importNotice(a);
      d.findViewById(R.id.import_move).performClick();
      d.findViewById(R.id.import_remember).performClick();
      assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
      CheckBox remember = d.findViewById(R.id.import_remember);
      assertTrue(remember.isChecked());
      remember.jumpDrawablesToCurrentState();
      screenshot(d.getWindow().getDecorView(), "remember-move");
      d.findViewById(R.id.import_confirm).performClick();
      waitFor(() -> !d.isShowing());
      assertEquals(Policy.MOVE, PhotoImport.galleryDefault(app));
      assertTrue(
          ((TextView) a.findViewById(R.id.import_action)).getText().toString().contains("移到"));
      find(a.findViewById(android.R.id.content), TextView.class, "取消").performClick();
      waitFor(a::isFinishing);
      assertEquals(0, album.moves);
      assertTrue(db.list().isEmpty());
    }
    Uri other = localPhoto("DCIM/Camera/");
    try (var controller = openPhoto(other, app.getPackageName())) {
      SaveActivity a = controller.get();
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
      assertEquals(1, album.moves);
      assertEquals(other, db.list().get(0).uri);
      assertEquals("Pictures/朋友/", album.rows.get(1L).getAsString("relative_path"));
    }
    assertEquals(Catalog.DeleteResult.DELETED, db.delete(db.list().get(0)));
    try (var settings = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = settings.get();
      assertEquals("移动", ((TextView) a.findViewById(R.id.import_dropdown)).getText().toString());
      View list = settingsMenu(a).getContentView();
      assertTrue(list.findViewById(R.id.import_move).isSelected());
      list.findViewById(R.id.import_copy).performClick();
      assertEquals(Policy.COPY, PhotoImport.galleryDefault(app));
    }
    try (var settings = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = settings.get();
      assertEquals("复制", ((TextView) a.findViewById(R.id.import_dropdown)).getText().toString());
      View list = settingsMenu(a).getContentView();
      assertTrue(list.findViewById(R.id.import_copy).isSelected());
      list.findViewById(R.id.import_ask).performClick();
      assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
    }
    try (var controller = openPhoto(uri, app.getPackageName())) {
      Dialog dialog = importNotice(controller.get());
      assertTrue(dialog.findViewById(R.id.import_copy).isSelected());
      dialog.cancel();
      waitFor(controller.get()::isFinishing);
    }
  }

  @Test
  public void oldDontRemindFlagDoesNotAuthorizeMovingAndRememberCopyIsRespected() throws Exception {
    app.getSharedPreferences("photo_import", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("confirm_move", false)
        .apply();
    Uri photo = localPhoto("DCIM/Camera/");
    try (var controller = openPhoto(photo, app.getPackageName())) {
      SaveActivity a = controller.get();
      Dialog d = importNotice(a);
      assertTrue(d.findViewById(R.id.import_copy).isSelected());
      d.findViewById(R.id.import_move).performClick();
      d.findViewById(R.id.import_copy).performClick();
      d.findViewById(R.id.import_remember).performClick();
      d.findViewById(R.id.import_confirm).performClick();
      assertEquals(Policy.COPY, PhotoImport.galleryDefault(app));
      assertTrue(
          ((TextView) a.findViewById(R.id.import_action)).getText().toString().contains("保留原图"));
      assertEquals(1, album.rows.size());
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
    }
    assertNotEquals(photo, db.list().get(0).uri);
    assertEquals(Catalog.DeleteResult.DELETED, db.delete(db.list().get(0)));
    try (var controller = openPhoto(photo, "com.sec.android.gallery3d")) {
      SaveActivity a = controller.get();
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
      assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
      assertNull(Shadows.shadowOf(a).getLastIntentSenderRequest());
    }
    assertEquals(0, album.moves);
    assertEquals(2, album.rows.size());
    assertEquals("DCIM/Camera/", album.rows.get(1L).getAsString("relative_path"));
    assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
  }

  @Test
  public void pendingChoiceSurvivesRotationButIsNotRememberedBeforeConfirmation() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    Bundle state = new Bundle();
    try (var controller = openPhoto(uri, app.getPackageName())) {
      Dialog d = importNotice(controller.get());
      d.findViewById(R.id.import_move).performClick();
      d.findViewById(R.id.import_remember).performClick();
      controller.saveInstanceState(state);
    }
    try (var controller = openPhoto(uri, app.getPackageName(), state)) {
      Dialog d = importNotice(controller.get());
      assertTrue(d.findViewById(R.id.import_move).isSelected());
      assertTrue(((CheckBox) d.findViewById(R.id.import_remember)).isChecked());
      d.cancel();
      waitFor(controller.get()::isFinishing);
    }
    assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
    assertEquals(0, album.moves);
  }

  @Test
  public void mobileMessagingAppsOnlyCopyEvenWhenMoveIsTheDefault() throws Exception {
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    Uri photo = localPhoto("Pictures/朋友/");
    for (String caller : new String[] {"com.tencent.mobileqq", "com.tencent.mm", "other.app"}) {
      try (var controller = openPhoto(photo, caller)) {
        SaveActivity a = controller.get();
        fillPhoto(a).performClick();
        waitFor(a::isFinishing);
        assertEquals(0, album.moves);
        assertEquals(2, album.rows.size());
        assertNotEquals(photo, db.list().get(0).uri);
        assertEquals(Catalog.DeleteResult.DELETED, db.delete(db.list().get(0)));
      }
    }
    assertEquals(Policy.MOVE, PhotoImport.galleryDefault(app));
    assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h568dp-port-mdpi")
  public void compactImportAndSettingsChangesApplyToFutureImports() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    try (var controller = openPhoto(uri, app.getPackageName())) {
      Dialog d = importNotice(controller.get());
      View content = d.getWindow().getDecorView();
      waitFor(() -> content.getWidth() > 0);
      assertTrue(content.getWidth() <= 320);
      assertTrue(d.findViewById(R.id.import_confirm).getWidth() >= 48);
      screenshot(content, "compact-import");
      d.findViewById(R.id.import_confirm).performClick();
      assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
      assertTrue(
          ((TextView) controller.get().findViewById(R.id.import_action))
              .getText()
              .toString()
              .contains("保留原图"));
    }
    try (var page = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = page.get();
      PopupWindow menu = settingsMenu(a);
      assertTrue(menu.getContentView().getWidth() <= 320);
      assertEquals(
          1, find(a.findViewById(android.R.id.content), TextView.class, "相册导入方式").getLineCount());
      menu.getContentView().findViewById(R.id.import_move).performClick();
      assertEquals(Policy.MOVE, PhotoImport.galleryDefault(app));
      assertFalse(menu.isShowing());
      assertEquals("移动", ((TextView) a.findViewById(R.id.import_dropdown)).getText().toString());
    }
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      TextView save = fillPhoto(a);
      assertTrue(
          ((TextView) a.findViewById(R.id.import_action)).getText().toString().contains("移到"));
      assertEquals(0, album.moves);
      save.performClick();
      waitFor(a::isFinishing);
      assertEquals(1, album.moves);
    }
  }

  @Test
  public void acceptanceWithoutSkipOnlySurvivesRecreatingThisImport() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    Bundle state = new Bundle();
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      chooseMove(a);
      fillPhoto(a);
      controller.saveInstanceState(state);
    }
    try (var controller = openPhoto(uri, app.getPackageName(), state)) {
      SaveActivity a = controller.get();
      waitFor(() -> a.findViewById(R.id.import_save).isEnabled());
      assertEquals("猫猫 开心", ((EditText) a.findViewById(R.id.sticker_tags)).getText().toString());
      assertFalse(ShadowDialog.getLatestDialog().isShowing());
    }
    try (var controller = openPhoto(uri, app.getPackageName())) {
      Dialog dialog = importNotice(controller.get());
      dialog.cancel();
      waitFor(controller.get()::isFinishing);
    }
    assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
    assertEquals(0, album.moves);
    assertTrue(db.list().isEmpty());
  }

  @Test
  public void sourceAndStorageAreBothRequiredForMove() throws Exception {
    Uri photo = localPhoto("DCIM/Camera/");
    assertTrue(PhotoImport.galleryPackage("com.sec.android.gallery3d"));
    assertTrue(PhotoImport.galleryPackage("com.google.android.apps.photos"));
    for (String sender :
        new String[] {
          "com.tencent.mm", "com.tencent.mobileqq", "com.tencent.tim", "unknown", null
        }) {
      assertFalse(PhotoImport.galleryPackage(sender));
      assertSame(
          PhotoImport.COPY, PhotoImport.inspect(app, photo, PhotoImport.galleryPackage(sender)));
    }
    Uri external = Uri.parse("content://media/external/images/media/1");
    assertEquals(photo, PhotoImport.inspect(app, external, true).item);
    album.resolvedDocument = external;
    Uri doc = Uri.parse("content://com.android.providers.media.documents/document/image%3A1");
    assertEquals(photo, PhotoImport.inspect(app, doc, true).item);
    assertEquals(PhotoImport.Mode.MOVE, PhotoImport.inspect(app, doc, true).mode);
    for (String s :
        new String[] {
          "content://com.tencent.mm.fileprovider/cache/1",
          "content://media/picker/0/provider/media/1",
          "content://com.tencent.mobileqq.fileprovider/image/1",
          "content://unknown/document/image%3A1",
          "content://media/external/video/media/1",
          "content://media/sdcard/images/media/1"
        }) {
      assertSame(PhotoImport.COPY, PhotoImport.inspect(app, Uri.parse(s), true));
    }
    album.rows.get(1L).put("volume_name", "abcd-1234");
    assertSame(PhotoImport.COPY, PhotoImport.inspect(app, external, true));
    album.rows.get(1L).put("volume_name", "external_primary");
    album.rows.get(1L).put("is_trashed", 1);
    assertSame(PhotoImport.COPY, PhotoImport.inspect(app, photo, true));
  }

  @Test
  public void contentMatchDoesNotSuppressGalleryChoiceOrTouchChatCopy() throws Exception {
    Uri original = localPhoto("Pictures/QQ/");
    try (var controller = openPhoto(original, "com.tencent.mobileqq")) {
      SaveActivity a = controller.get();
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
    }
    Sticker copy = db.list().get(0);
    assertNotEquals(original, copy.uri);
    db.recordUse(copy);
    try (var controller = openPhoto(original, app.getPackageName())) {
      SaveActivity a = controller.get();
      chooseMove(a);
      TextView save = fillPhoto(a);
      ((EditText) a.findViewById(R.id.sticker_tags)).setText("新收录");
      save.performClick();
      waitFor(a::isFinishing);
    }
    assertEquals(1, album.moves);
    assertEquals(2, album.rows.size());
    assertEquals(2, db.list().size());
    assertEquals(original, db.list().get(0).uri);
    assertEquals("新收录", db.list().get(0).tags);
    assertEquals(copy.uri, db.byUsage().get(0).uri);
    assertEquals(1, db.byUsage().get(0).uses);
    assertEquals(copy.tags, db.byUsage().get(0).tags);
  }

  @Test
  public void alreadyInsideRegistersWithoutAnyFileWrite() throws Exception {
    Uri uri = localPhoto(Catalog.DIRECTORY);
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
    }
    assertNull(ShadowAlertDialog.getLatestAlertDialog());
    assertEquals(0, album.moves);
    assertEquals(1, album.rows.size());
    assertEquals(uri, db.list().get(0).uri);
    assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
  }

  @Test
  public void changedOriginalNeverMovesAndRegistrationRollsBack() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    PhotoImport plan = PhotoImport.inspect(app, uri, true);
    try (Incoming image = image()) {
      Files.write(album.file(1).toPath(), new byte[] {2, 3, 4});
      assertThrows(PhotoImport.Changed.class, () -> db.save(image, "猫", "", plan));
      Files.write(album.file(1).toPath(), png);
      album.rows.get(1L).put("_display_name", "替换.png");
      assertThrows(PhotoImport.Changed.class, () -> db.save(image, "猫", "", plan));
      album.rows.get(1L).put("_display_name", "测试.png");
      album.ignoreMove = true;
      assertThrows(PhotoImport.Changed.class, () -> db.save(image, "猫", "", plan));
      album.ignoreMove = false;
      album.moveBeforeUpdate = true;
      assertThrows(PhotoImport.Changed.class, () -> db.save(image, "猫", "", plan));
    }
    assertEquals(0, album.moves);
    assertEquals("Pictures/Edited/", album.rows.get(1L).getAsString("relative_path"));
    assertEquals(
        0, android.database.DatabaseUtils.queryNumEntries(db.getReadableDatabase(), "tagged"));
  }

  @Test
  public void deniedReadDoesNotCopyUntilUserExplicitlyChoosesIt() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    album.sharedOnly = true;
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      chooseMove(a);
      TextView save = fillPhoto(a);
      save.performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastRequestedPermission() != null);
      var request = Shadows.shadowOf(a).getLastRequestedPermission();
      assertTrue(
          Arrays.asList(request.requestedPermissions)
              .contains(android.Manifest.permission.READ_MEDIA_IMAGES));
      assertEquals(
          Build.VERSION.SDK_INT >= 34,
          Arrays.asList(request.requestedPermissions)
              .contains(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED));
      a.onRequestPermissionsResult(
          request.requestCode, request.requestedPermissions, new int[] {-1});
      assertEquals("保存", save.getText().toString());
      assertNotNull(
          find(a.findViewById(android.R.id.content), TextView.class, "原图未移动。再次点「保存」会保留原图并复制一份"));
      assertEquals("猫猫 开心", ((EditText) a.findViewById(R.id.sticker_tags)).getText().toString());
      assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
      assertEquals(1, album.rows.size());
      assertEquals(0, album.moves);
      assertFalse(a.isFinishing());
      album.sharedOnly = false;
      save.performClick();
      waitFor(a::isFinishing);
    }
    assertEquals(2, album.rows.size());
    assertEquals("DCIM/Camera/", album.rows.get(1L).getAsString("relative_path"));
    assertNotEquals(uri, db.list().get(0).uri);
  }

  @Test
  public void moveRechecksOnlySelectedImageAfterSystemWriteApproval() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    album.denyMove = album.enableWritePrompt = true;
    try (var controller = openPhoto(uri, "com.sec.android.gallery3d")) {
      SaveActivity a = controller.get();
      fillPhoto(a).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      assertEquals(1, album.requestedItems.getItemCount());
      assertEquals(uri, album.requestedItems.getItemAt(0).getUri());
      assertEquals(
          0, android.database.DatabaseUtils.queryNumEntries(db.getReadableDatabase(), "tagged"));
      assertEquals(0, album.moves);
      album.denyMove = false;
      a.onActivityResult(
          Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode, Activity.RESULT_OK, null);
      waitFor(a::isFinishing);
    }
    assertEquals(1, album.moves);
    assertEquals(uri, db.list().get(0).uri);
  }

  @Test
  public void replacementDuringAuthorizationIsNotMoved() throws Exception {
    Uri uri = localPhoto("Pictures/朋友/");
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    album.enableWritePrompt = album.denyMove = true;
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      TextView save = fillPhoto(a);
      save.performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      Files.write(album.file(1).toPath(), new byte[] {9, 8, 7});
      album.denyMove = false;
      a.onActivityResult(
          Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode, Activity.RESULT_OK, null);
      waitFor(() -> a.findViewById(R.id.sticker_tags).isEnabled());
      assertFalse(save.isEnabled());
      assertFalse(a.isFinishing());
      assertEquals(0, album.moves);
      assertEquals("Pictures/朋友/", album.rows.get(1L).getAsString("relative_path"));
      assertArrayEquals(new byte[] {9, 8, 7}, Files.readAllBytes(album.file(1).toPath()));
      assertTrue(db.list().isEmpty());
    }
  }

  @Test
  public void cancellingAndroidWriteKeepsOriginalAndDoesNotSuppressNextReminder() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    album.enableWritePrompt = album.denyMove = true;
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      chooseMove(a);
      TextView save = fillPhoto(a);
      save.performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      int code = Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode;
      a.onActivityResult(code, Activity.RESULT_CANCELED, null);
      a.onActivityResult(code, Activity.RESULT_OK, null);
      assertEquals("保存", save.getText().toString());
      assertNotNull(
          find(a.findViewById(android.R.id.content), TextView.class, "原图未移动。再次点「保存」会保留原图并复制一份"));
      assertFalse(a.isFinishing());
      assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
      assertEquals(0, album.moves);
      assertEquals(1, album.rows.size());
      assertTrue(db.list().isEmpty());
      assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
    }
  }

  @Test
  public void selectedPhotoGrantThenDeletionRechecksTheMovedPhoto() throws Exception {
    Uri uri = localPhoto("DCIM/Camera/");
    album.sharedOnly = true;
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    try (var controller = openPhoto(uri, app.getPackageName())) {
      SaveActivity a = controller.get();
      fillPhoto(a).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastRequestedPermission() != null);
      var request = Shadows.shadowOf(a).getLastRequestedPermission();
      album.sharedOnly = false;
      a.onRequestPermissionsResult(
          request.requestCode,
          request.requestedPermissions,
          Build.VERSION.SDK_INT >= 34 ? new int[] {-1, 0} : new int[] {0});
      waitFor(a::isFinishing);
    }
    assertEquals(1, album.moves);
    album.enableWritePrompt = album.denyDelete = true;
    Intent edit = SaveActivity.editIntent(app, db.list().get(0));
    try (var controller = Robolectric.buildActivity(SaveActivity.class, edit).setup().visible()) {
      SaveActivity a = controller.get();
      View delete = a.findViewById(R.id.delete_sticker);
      waitFor(delete::isEnabled);
      delete.performClick();
      ShadowAlertDialog.getLatestAlertDialog()
          .getButton(AlertDialog.BUTTON_POSITIVE)
          .performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      assertEquals(1, album.requestedItems.getItemCount());
      assertEquals(uri, album.requestedItems.getItemAt(0).getUri());
      assertEquals(1, db.list().size());
      assertTrue(album.file(1).exists());
      album.denyDelete = false;
      a.onActivityResult(
          Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode, Activity.RESULT_OK, null);
      waitFor(a::isFinishing);
    }
    assertTrue(db.list().isEmpty());
    assertFalse(album.file(1).exists());
  }

  @Test
  public void olderGalleryIdStillLeadsTheRecentList() throws Exception {
    Uri first = localPhoto("Pictures/Inbox/");
    addBatch(3);
    db.getWritableDatabase().execSQL("UPDATE tagged SET added=1");
    db.recordUse(db.list().get(0));
    try (Incoming incoming = image()) {
      assertTrue(db.save(incoming, "新收录", "", PhotoImport.inspect(app, first, true)));
    }
    assertEquals(first, db.list().get(0).uri);
    assertEquals(1, db.byUsage().get(0).uses);
    assertEquals(first, db.byUsage().get(1).uri);
  }

  @Test
  public void descriptionOnlyFromShareAndEditWithDraftRestore() throws Exception {
    ContentValues values = new ContentValues();
    values.put("mime_type", "image/png");
    Uri source = album.insert(Catalog.ALBUM, values);
    Files.write(album.file(1).toPath(), png);
    Intent share =
        new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, source);
    try (var controller = Robolectric.buildActivity(SaveActivity.class, share).setup().visible()) {
      SaveActivity activity = controller.get();
      View root = activity.findViewById(android.R.id.content);
      assertNull(root.findViewById(R.id.delete_sticker));
      TextView save = root.findViewById(R.id.import_save);
      EditText tags = activity.findViewById(R.id.sticker_tags);
      EditText note = activity.findViewById(R.id.sticker_description);
      waitFor(save::isEnabled);
      tags.setText("， #");
      note.setText("　\n  ");
      save.performClick();
      assertFalse(activity.isFinishing());
      assertTrue(db.list().isEmpty());
      tags.setText("");
      note.setText("猫猫躲在被窝里偷看");
      save.performClick();
      waitFor(activity::isFinishing);
    }
    Sticker item = db.list().get(0);
    assertEquals("", item.tags);
    assertEquals("猫猫躲在被窝里偷看", item.description);
    try (var controller =
        Robolectric.buildActivity(SaveActivity.class, SaveActivity.editIntent(app, item))
            .setup()
            .visible()) {
      EditText note = controller.get().findViewById(R.id.sticker_description);
      waitFor(note::isEnabled);
      assertEquals(item.description, note.getText().toString());
      note.setText("没睡醒，揉眼睛");
      controller.recreate();
      SaveActivity activity = controller.get();
      EditText draft = activity.findViewById(R.id.sticker_description);
      waitFor(draft::isEnabled);
      assertEquals("没睡醒，揉眼睛", draft.getText().toString());
      EditText tags = activity.findViewById(R.id.sticker_tags);
      tags.setText("猫猫 起床");
      TextView save = find(activity.findViewById(android.R.id.content), TextView.class, "保存");
      save.performClick();
      waitFor(activity::isFinishing);
    }
    assertEquals(1, Tags.filter(db.list(), "起床 揉眼").size());
    assertTrue(Tags.filter(db.list(), "被窝").isEmpty());
  }

  @Test
  public void savingTheSameExternalFileAgainCreatesANewCopy() throws Exception {
    File sample = new File(testPhotos(), "bili_poster-1797698371822.gif");
    ContentValues values = new ContentValues();
    String type = sample.isFile() ? "image/gif" : "image/png";
    values.put("mime_type", type);
    Uri source = album.insert(Catalog.ALBUM, values);
    Files.write(
        album.file(1).toPath(), sample.isFile() ? Files.readAllBytes(sample.toPath()) : png);
    Intent open = new Intent(Intent.ACTION_VIEW).setDataAndType(source, type);
    for (int attempt = 0; attempt < 2; attempt++) {
      try (var controller = Robolectric.buildActivity(SaveActivity.class, open).setup().visible()) {
        SaveActivity a = controller.get();
        View root = a.findViewById(android.R.id.content);
        TextView save = root.findViewById(R.id.import_save);
        waitFor(() -> save.isEnabled() && find(root, ImageView.class, null).getDrawable() != null);
        EditText tags = a.findViewById(R.id.sticker_tags);
        EditText note = a.findViewById(R.id.sticker_description);
        assertEquals("", tags.getText().toString());
        assertEquals("", note.getText().toString());
        TextView warning = find(root, TextView.class, "图片已存在，保存会覆盖原有标签和描述");
        if (attempt == 0) {
          assertNull(warning);
          note.setText("粉头发的女孩举起双手，眼睛里冒出爱心");
          Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
          screenshot(root, "save-description");
        } else {
          assertNull(warning);
          tags.setText("爱莉 喜欢");
          Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
          screenshot(root, "separate-copy");
        }
        save.performClick();
        waitFor(a::isFinishing);
        assertEquals(attempt + 1, db.list().size());
      }
    }
    assertEquals(3, album.rows.size());
    assertEquals("粉头发的女孩举起双手，眼睛里冒出爱心", db.list().get(1).description);
    assertEquals("爱莉 喜欢", db.list().get(0).tags);
    assertEquals("", db.list().get(0).description);
  }

  @Test
  public void editingWithDescriptionOnlyReplacesItsTags() throws Exception {
    try (Incoming item = image()) {
      assertTrue(db.save(item, "旧标签", "旧描述"));
      db.edit(db.list().get(0), "", "猫猫在被窝里偷看");
    }
    assertEquals("", db.list().get(0).tags);
    assertEquals("猫猫在被窝里偷看", db.list().get(0).description);
    assertEquals(1, album.rows.size());
  }

  @Test
  public void failedPublicationRollsBack() throws Exception {
    album.failPublish = true;
    try (Incoming image = image()) {
      assertThrows(IOException.class, () -> db.save(image, "猫", ""));
    }
    assertTrue(db.list().isEmpty());
    assertEquals(0, album.rows.size());
    assertThrows(
        IOException.class,
        () -> Incoming.read(app, new ByteArrayInputStream(new byte[] {0, 1, 2})));
  }

  private org.robolectric.android.controller.ActivityController<SaveActivity> openBatch(
      List<Uri> uris, String caller) throws Exception {
    // Initialize the native decoder on the test thread. Robolectric on macOS can
    // abort in JNI if the first FileDescriptor decode runs on several workers.
    if (Build.VERSION.SDK_INT >= 28) {
      try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.getContentResolver(), uris.get(0)))
            .recycle();
      } catch (ImageDecoder.DecodeException unavailable) {
        // The API 35 simulator can expose only the stream-based path used by Pictures.
        try (InputStream in = app.getContentResolver().openInputStream(uris.get(0))) {
          Bitmap bitmap = BitmapFactory.decodeStream(in);
          assertNotNull(bitmap);
          bitmap.recycle();
        }
      }
    }
    Intent i =
        new Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("image/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(uris));
    var controller = Robolectric.buildActivity(SaveActivity.class, i);
    Shadows.shadowOf(controller.get()).setCallingPackage(caller);
    return controller.setup().visible();
  }

  private Sticker registerExisting(String tags) throws Exception {
    Uri uri = localPhoto(Catalog.DIRECTORY);
    try (Incoming f = Incoming.open(app, uri)) {
      assertTrue(db.save(f, tags, "保留描述", PhotoImport.inspect(app, uri, true)));
    }
    Sticker saved = db.list().stream().filter(s -> s.uri.equals(uri)).findFirst().get();
    db.recordUse(saved);
    return saved;
  }

  @Test
  public void importExactRegisteredFileOpensPrefilledEditorAndPreservesHistory() throws Exception {
    Sticker kept = registerExisting("原标签");
    Uri alias =
        ContentUris.withAppendedId(
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, 1);
    album.resolvedDocument = alias;
    Uri doc = Uri.parse("content://com.android.providers.media.documents/document/image%3A1");
    for (Uri uri : new Uri[] {kept.uri, alias, doc}) {
      try (var c = openPhoto(uri, app.getPackageName())) {
        SaveActivity a = c.get();
        waitFor(() -> a.findViewById(R.id.import_save).isEnabled());
        assertNotNull(find(a.findViewById(android.R.id.content), TextView.class, "编辑表情"));
        assertTrue(a.findViewById(R.id.delete_sticker).isEnabled());
        assertEquals("原标签", ((EditText) a.findViewById(R.id.sticker_tags)).getText().toString());
        assertEquals(
            "保留描述", ((EditText) a.findViewById(R.id.sticker_description)).getText().toString());
        if (uri == doc) {
          ((EditText) a.findViewById(R.id.sticker_tags)).setText("手动编辑");
          a.findViewById(R.id.import_save).performClick();
          waitFor(a::isFinishing);
        }
      }
    }
    assertEquals(1, album.rows.size());
    assertEquals("手动编辑", db.list().get(0).tags);
    assertEquals(1, db.list().get(0).uses);
    try (Incoming image = Incoming.open(app, kept.uri)) {
      assertFalse(db.save(image, "禁止覆盖", "", PhotoImport.inspect(app, kept.uri, true)));
    }
    assertEquals("手动编辑", db.list().get(0).tags);
    assertEquals("保留描述", db.list().get(0).description);
  }

  @Test
  public void importMediaDocumentAndImageAliasAreOneRegisteredFile() throws Exception {
    Sticker old = registerExisting("已收录");
    Uri doc = Uri.parse("content://com.android.providers.media.documents/document/image%3A1");
    Uri external = Uri.parse("content://media/external/images/media/1");
    album.resolvedDocument = null;
    List<ImportItem> items =
        ImportItem.resolve(app, Arrays.asList(doc, external, old.uri), true, db.list());
    assertEquals(1, items.size());
    assertEquals(old.uri, items.get(0).existing.uri);
    Uri foreign = Uri.parse("content://unknown/document/image%3A1");
    assertNull(ImportItem.resolve(app, Arrays.asList(foreign), true, db.list()).get(0).existing);
  }

  @Test
  public void importPickerForwardsAllDistinctImageUrisWithReadAccess() throws Exception {
    Uri one = localPhoto("DCIM/Camera/"), two = localPhoto("DCIM/Camera/");
    ClipData clip = ClipData.newRawUri("images", one);
    clip.addItem(new ClipData.Item(Uri.parse("file:///not-allowed")));
    clip.addItem(new ClipData.Item(two));
    clip.addItem(new ClipData.Item(one));
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity a = home.get();
      a.findViewById(R.id.add_sticker).performClick();
      var picker = Shadows.shadowOf(a).getNextStartedActivityForResult();
      Intent returned = new Intent().setData(one);
      returned.setClipData(clip);
      a.onActivityResult(picker.requestCode, Activity.RESULT_OK, returned);
      Intent sent = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
      assertEquals(Intent.ACTION_SEND_MULTIPLE, sent.getAction());
      assertEquals(SaveActivity.class.getName(), sent.getComponent().getClassName());
      assertEquals(2, sent.getClipData().getItemCount());
      assertEquals(
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
          sent.getFlags()
              & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
      assertEquals(Arrays.asList(one, two), Incoming.sources(sent, false));
      sent.putParcelableArrayListExtra(
          Intent.EXTRA_STREAM, new ArrayList<>(Arrays.asList(one, two)));
      assertEquals(Arrays.asList(one, two), Incoming.sources(sent, false));
    }
  }

  @Test
  public void importMixedBatchAppliesTagsAndSkipsRegisteredFiles() throws Exception {
    app.newTextReader = () -> file -> "单独识别";
    List<Uri> uris = new ArrayList<>();
    for (int i = 0; i < 3; i++) uris.add(registerExisting("已有" + i).uri);
    for (int i = 0; i < 17; i++) uris.add(localPhoto("DCIM/Camera/"));
    uris.add(uris.get(0));
    uris.add(uris.get(5));
    try (var c = openBatch(uris, "com.sec.android.gallery3d")) {
      SaveActivity a = c.get();
      Dialog choice = importNotice(a);
      choice.findViewById(R.id.import_confirm).performClick();
      TextView save = fillPhoto(a);
      assertTrue(
          ((TextView) a.findViewById(R.id.batch_count))
              .getText()
              .toString()
              .contains("20 张图片，其中 3 张已收录"));
      assertNotNull(find(a.findViewById(R.id.batch_preview), TextView.class, "+15"));
      assertNull(a.findViewById(R.id.sticker_description));
      save.performClick();
      save.performClick();
      waitFor(a::isFinishing);
      assertEquals("已新增 17 张，跳过 3 张", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
      assertSame(choice, ShadowDialog.getLatestDialog());
    }
    assertEquals(37, album.rows.size());
    assertEquals(0, album.moves);
    assertEquals(20, db.list().size());
    for (Sticker entry : db.list()) {
      long id = ContentUris.parseId(entry.uri);
      if (id <= 3) {
        assertEquals("已有" + (id - 1), entry.tags);
        assertEquals("保留描述", entry.description);
        assertEquals(1, entry.uses);
      } else {
        assertEquals("猫猫 开心", entry.tags);
        assertEquals("单独识别", entry.description);
        assertEquals(0, entry.uses);
      }
    }
  }

  @Test
  public void importBatchReviewKeepsExcludedFilesOutOfWritesAndSurvivesRotation() throws Exception {
    List<Uri> uris = new ArrayList<>();
    for (int i = 0; i < 8; i++) uris.add(localPhoto("DCIM/Camera/"));
    try (var c = openBatch(uris, "com.tencent.mm")) {
      SaveActivity a = c.get();
      fillPhoto(a);
      View more = find(a.findViewById(R.id.batch_preview), TextView.class, "+3");
      assertNotNull(more);
      ((View) more.getParent()).performClick();
      Dialog review = ShadowDialog.getLatestDialog();
      GridView grid = review.findViewById(R.id.batch_all);
      waitFor(() -> grid.getChildCount() > 1);
      ViewGroup tile = (ViewGroup) grid.getChildAt(0);
      tile.getChildAt(tile.getChildCount() - 1).performClick();
      review.findViewById(R.id.batch_done).performClick();
      assertTrue(
          ((TextView) a.findViewById(R.id.batch_count)).getText().toString().contains("7 张"));
      c.recreate();
      SaveActivity again = c.get();
      waitFor(() -> again.findViewById(R.id.import_save).isEnabled());
      assertTrue(
          ((TextView) again.findViewById(R.id.batch_count)).getText().toString().contains("7 张"));
      assertEquals(
          "猫猫 开心", ((EditText) again.findViewById(R.id.sticker_tags)).getText().toString());
      again.findViewById(R.id.import_save).performClick();
      waitFor(again::isFinishing);
    }
    assertEquals(7, db.list().size());
    assertEquals(15, album.rows.size());
    assertEquals(0, album.moves);
  }

  @Test
  public void importBatchAllExistingNeedsNoWritesAndNoChoice() throws Exception {
    Sticker a = registerExisting("保留一"), b = registerExisting("保留二");
    try (var c = openBatch(Arrays.asList(a.uri, b.uri), "com.sec.android.gallery3d")) {
      SaveActivity screen = c.get();
      TextView status = screen.findViewById(R.id.import_action);
      waitFor(() -> status.getText().toString().equals(screen.getString(R.string.batch_nothing)));
      assertFalse(screen.findViewById(R.id.import_save).isEnabled());
      assertEquals(2, album.rows.size());
      assertEquals(2, db.list().size());
      assertEquals(0, album.moves);
    }
  }

  @Test
  public void importGalleryBatchRequestsWriteOnceForEligibleFilesOnly() throws Exception {
    Sticker s = registerExisting("保留");
    Uri first = localPhoto("DCIM/A/"), second = localPhoto("DCIM/B/");
    album.denyMove = album.enableWritePrompt = true;
    try (var c = openBatch(Arrays.asList(first, s.uri, second), "com.sec.android.gallery3d")) {
      SaveActivity a = c.get();
      chooseMove(a);
      fillPhoto(a).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      assertEquals(2, album.requestedItems.getItemCount());
      assertEquals(first, album.requestedItems.getItemAt(0).getUri());
      assertEquals(second, album.requestedItems.getItemAt(1).getUri());
      assertEquals(0, album.moves);
      album.denyMove = false;
      a.onActivityResult(
          Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode, Activity.RESULT_OK, null);
      waitFor(a::isFinishing);
    }
    assertEquals(3, db.list().size());
    assertEquals(3, album.rows.size());
    assertEquals(2, album.moves);
    assertEquals("保留", db.byUsage().get(0).tags);
  }

  @Test
  public void importBatchDeniedMoveNeverCopiesOrChangesOriginals() throws Exception {
    Uri first = localPhoto("DCIM/A/"), second = localPhoto("DCIM/B/");
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    album.denyMove = album.enableWritePrompt = true;
    try (var c = openBatch(Arrays.asList(first, second), app.getPackageName())) {
      SaveActivity a = c.get();
      fillPhoto(a).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      a.onActivityResult(
          Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode,
          Activity.RESULT_CANCELED,
          null);
      waitFor(a::isFinishing);
    }
    assertEquals(0, album.moves);
    assertEquals(2, album.rows.size());
    assertTrue(db.list().isEmpty());
    assertEquals("DCIM/A/", album.rows.get(1L).getAsString("relative_path"));
  }

  @Test
  public void importBatchBadInputDoesNotAbortOtherFiles() throws Exception {
    app.newTextReader = () -> file -> "一起导入";
    Uri first = localPhoto("Pictures/A/"),
        bad = localPhoto("Pictures/A/"),
        last = localPhoto("Pictures/A/");
    Files.write(album.file(2).toPath(), new byte[] {1, 2, 3});
    try (var c = openBatch(Arrays.asList(first, bad, last), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      TextView save = fillPhoto(a);
      ((EditText) a.findViewById(R.id.sticker_tags)).setText("备用");
      save.performClick();
      waitFor(a::isFinishing);
      assertEquals(
          "已新增 2 张，跳过 0 张，失败 1 张", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }
    assertEquals(2, db.list().size());
    assertTrue(
        db.list().stream().allMatch(s -> "一起导入".equals(s.description) && "备用".equals(s.tags)));
  }

  @Test
  public void importBatchActualStickersPreviewAndSelection() throws Exception {
    app.newTextReader = () -> file -> "聊天时用的可爱反应";
    File dir = testPhotos();
    File labels =
        new File(System.getenv().getOrDefault("MEMEO_TEST_LABELS", "../本地资料/测试素材/pocket.json"));
    Assume.assumeTrue(dir.isDirectory() && labels.isFile());
    var samples =
        new org.json.JSONObject(
                new String(
                    Files.readAllBytes(labels.toPath()), java.nio.charset.StandardCharsets.UTF_8))
            .getJSONArray("items");
    List<Uri> uris = new ArrayList<>();
    for (int n :
        new int[] {36, 9, 23, 11, 24, 26, 7, 30, 10, 22, 18, 12, 3, 17, 31, 6, 16, 35, 21, 2}) {
      boolean existing = n == 36 || n == 23 || n == 22;
      File photo = new File(dir, samples.getJSONObject(n - 1).getString("file"));
      Uri uri = localPhoto(existing ? Catalog.DIRECTORY : "Pictures/Collection/");
      long id = ContentUris.parseId(uri);
      Files.write(album.file(id).toPath(), Files.readAllBytes(photo.toPath()));
      album
          .rows
          .get(id)
          .put(
              "mime_type",
              photo.getName().toLowerCase(Locale.ROOT).endsWith(".gif")
                  ? "image/gif"
                  : "image/png");
      if (existing)
        try (Incoming f = Incoming.open(app, uri)) {
          db.save(f, "原有", "原内容", PhotoImport.inspect(app, uri, true));
        }
      uris.add(uri);
    }
    PhotoImport.setGalleryDefault(app, Policy.COPY);
    try (var c = openBatch(uris, app.getPackageName())) {
      SaveActivity a = c.get();
      fillPhoto(a);
      EditText tags = a.findViewById(R.id.sticker_tags);
      tags.setText("可爱 日常");
      a.findViewById(R.id.batch_add).performClick();
      View root = a.findViewById(android.R.id.content);
      LinearLayout preview = a.findViewById(R.id.batch_preview);
      waitFor(
          () -> {
            for (int i : new int[] {0, 2}) {
              LinearLayout row = (LinearLayout) preview.getChildAt(i);
              for (int n : new int[] {0, 2, 4}) {
                ImageView pic = find(row.getChildAt(n), ImageView.class, null);
                if (pic == null || pic.getDrawable() == null || pic.getWidth() < 1) return false;
              }
            }
            return true;
          });
      screenshot(root, "batch-add");
      a.findViewById(R.id.batch_count).performClick();
      Dialog review = ShadowDialog.getLatestDialog();
      GridView all = review.findViewById(R.id.batch_all);
      waitFor(
          () ->
              all.getChildCount() > 5
                  && find(all.getChildAt(5), ImageView.class, null).getDrawable() != null);
      assertEquals(20, all.getCount());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(240, TimeUnit.MILLISECONDS);
      screenshot(review.getWindow().getDecorView(), "batch-all");
      review.dismiss();
      assertEquals(3, db.list().size());
      a.findViewById(R.id.import_save).performClick();
      waitFor(a::isFinishing);
      assertEquals(20, db.list().size());
      assertEquals(17, Tags.filter(db.list(), "聊天时用").size());
      assertEquals(3, Tags.filter(db.list(), "原内容").size());
      assertTrue(
          db.list().stream()
              .anyMatch(row -> row.mime.equals("image/gif") && row.tags.contains("日常")));
    }
  }

  @Test
  public void importBatchChangingFileDuringPermissionIsNotMoved() throws Exception {
    Uri first = localPhoto("DCIM/A/"), second = localPhoto("DCIM/B/");
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    album.denyMove = album.enableWritePrompt = true;
    try (var c = openBatch(Arrays.asList(first, second), app.getPackageName())) {
      SaveActivity a = c.get();
      fillPhoto(a).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      int code = Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode;
      Files.write(album.file(1).toPath(), twoFrameGif());
      album.denyMove = false;
      a.onActivityResult(code, Activity.RESULT_OK, null);
      waitFor(a::isFinishing);
      assertEquals(1, db.list().size());
      assertEquals(second, db.list().get(0).uri);
      assertEquals("DCIM/A/", album.rows.get(1L).getAsString("relative_path"));
      assertEquals(1, album.moves);
    }
  }

  @Test
  public void importBatchRotationDuringSaveDoesNotReplayCopies() throws Exception {
    Uri first = localPhoto("DCIM/A/"), second = localPhoto("DCIM/B/");
    PhotoImport.setGalleryDefault(app, Policy.COPY);
    java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
    try (var c = openBatch(Arrays.asList(first, second), app.getPackageName())) {
      SaveActivity a = c.get();
      app.writes.execute(
          () -> {
            try {
              gate.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          });
      fillPhoto(a).performClick();
      c.recreate();
      SaveActivity after = c.get();
      assertFalse(after.findViewById(R.id.import_save).isEnabled());
      gate.countDown();
      waitFor(after::isFinishing);
      assertEquals(2, db.list().size());
      assertEquals(4, album.rows.size());
    } finally {
      gate.countDown();
    }
  }

  @Test
  public void importBatchReadPermissionPauseDoesNotResaveFirstCopy() throws Exception {
    Uri first = localPhoto("DCIM/A/"), second = localPhoto(Catalog.DIRECTORY);
    album.sharedOnly = true;
    try (var c = openBatch(Arrays.asList(first, second), "com.tencent.mm")) {
      SaveActivity a = c.get();
      fillPhoto(a).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastRequestedPermission() != null);
      var p = Shadows.shadowOf(a).getLastRequestedPermission();
      album.sharedOnly = false;
      a.onRequestPermissionsResult(
          p.requestCode,
          p.requestedPermissions,
          new int[] {android.content.pm.PackageManager.PERMISSION_GRANTED});
      waitFor(a::isFinishing);
      assertEquals(2, db.list().size());
      assertEquals(3, album.rows.size());
    }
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
      TextView save = root.findViewById(R.id.import_save);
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

  private boolean allLoaded(GridView grid, int count) {
    if (grid.getChildCount() != count) return false;
    for (int i = 0; i < count; i++) if (!thumbnail(grid.getChildAt(i))) return false;
    return true;
  }

  private int loadedEditorPhotos(View v) {
    if (v instanceof ImageView photo && photo.getTag() != null && thumbnail(v)) return 1;
    int loaded = 0;
    if (v instanceof ViewGroup group) {
      for (int i = 0; i < group.getChildCount(); i++)
        loaded += loadedEditorPhotos(group.getChildAt(i));
    }
    return loaded;
  }

  private boolean thumbnail(View v) {
    ImageView image = find(v, ImageView.class, null);
    return image != null
        && image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable
        && ((android.graphics.drawable.BitmapDrawable) image.getDrawable()).getBitmap() != null;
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
  private void setWindowFocus(View v, boolean focused) {
    Object root = org.robolectric.util.ReflectionHelpers.callInstanceMethod(v, "getViewRootImpl");
    org.robolectric.shadows.ShadowViewRootImpl shadow =
        org.robolectric.shadow.api.Shadow.extract(root);
    shadow.callWindowFocusChanged(focused);
  }

  private void focusOverlay(View v) throws Exception {
    waitFor(() -> v.isAttachedToWindow() && v.getWidth() > 0);
    setWindowFocus(v, true);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS);
    assertTrue(v.hasWindowFocus());
  }

  private void assertCentered(SearchPanel panel) {
    View window = panel.getRootView();
    assertEquals(window.getWidth() / 2f, panel.getX() + panel.getWidth() / 2f, 1f);
    assertEquals(window.getHeight() / 2f, panel.getY() + panel.getHeight() / 2f, 1f);
  }

  private Rect bounds(View v) {
    int[] loc = new int[2];
    v.getLocationOnScreen(loc);
    return new Rect(loc[0], loc[1], loc[0] + v.getWidth(), loc[1] + v.getHeight());
  }

  private void keyboardInset(View window, int percent) {
    int height = window.getHeight() * percent / 100;
    window.dispatchApplyWindowInsets(
        new WindowInsets.Builder()
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsets.Type.ime(), height > 0)
            .build());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
  }

  private void openResults(SearchPanel panel) throws Exception {
    focusOverlay(panel);
    waitFor(() -> panel.grid.getChildCount() > 0 && !panel.isLayoutRequested());
    assertCentered(panel);
    assertFalse(panel.query.hasFocus());
    touchAt(panel, panel.query, MotionEvent.ACTION_DOWN);
    touchAt(panel, panel.query, MotionEvent.ACTION_UP);
    waitFor(panel.query::hasFocus);
    assertCentered(panel);
    assertTrue(panel.query.hasFocus());
  }

  private void slideForSend(SearchPanel panel, View inside) {
    View window = panel.getRootView();
    touchAt(window, inside, MotionEvent.ACTION_DOWN);
    touchAt(
        window,
        inside,
        MotionEvent.ACTION_MOVE,
        ViewConfiguration.get(app).getScaledTouchSlop() + 2);
  }

  private void touchAt(View panel, View inside, int action) {
    touchAt(panel, inside, action, 0);
  }

  private void touchAt(View panel, View inside, int action, float dx) {
    int[] target = new int[2], parent = new int[2];
    inside.getLocationOnScreen(target);
    panel.getLocationOnScreen(parent);
    long now = SystemClock.uptimeMillis();
    MotionEvent e =
        MotionEvent.obtain(
            now,
            now,
            action,
            target[0] + inside.getWidth() / 2f + dx,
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
    int launches, accepted;
    boolean allowAcceptance;
    Object token;
    ClipData payload;
    boolean transparentAtLaunch;
    String error;
    boolean started;

    DragCase() throws Exception {
      try (Incoming image = image()) {
        db.save(image, "猫", "");
      }
      sticker = db.list().get(0);
      ShadowSettings.setCanDrawOverlays(true);
      helper = Robolectric.buildService(BubbleService.class).create();
      host = helper.get();
      host.onStartCommand(new Intent(), 0, 0);
      host.expand();
      panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
      window = (FrameLayout) panel.getRootView();
      openResults(panel);
      StickerGrid page = panel.grid;
      waitFor(() -> page.isShown() && page.getHeight() > 0 && thumbnail(page));
      photo = find(page, ImageView.class, null);
      oldFlags = layout().flags;
      drag =
          new PictureDrag(
              new Ui(host),
              window,
              host.getSystemService(WindowManager.class),
              () -> {
                assertTrue("Cancel must not count as an external drop", allowAcceptance);
                accepted++;
              },
              message -> {
                error = message;
                panel.tapHint(message);
              },
              (clip, shadow, token, flags) -> {
                this.token = token;
                payload = clip;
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
      assertNull(ReflectionHelpers.getField(drag, "cancelBar"));
      assertEquals(oldFlags, layout().flags);
      assertEquals(1f, layout().alpha, 0f);
      assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    }

    public void close() {
      drag.cancel();
      helper.destroy();
    }
  }

  // Simulate the two ViewRoots. The bottom window sees the MIME type and the drop
  // payload, but only the original window receives the local token.
  private boolean dragEvent(View target, int action, Object local, ClipData data, boolean result) {
    DragEvent event = ReflectionHelpers.callStaticMethod(DragEvent.class, "obtain");
    ReflectionHelpers.setField(event, "mAction", action);
    ReflectionHelpers.setField(event, "mLocalState", local);
    ReflectionHelpers.setField(event, "mDragResult", result);
    ReflectionHelpers.setField(event, "mX", target.getWidth() / 2f);
    ReflectionHelpers.setField(event, "mY", target.getHeight() / 2f);
    if (data != null) {
      ReflectionHelpers.setField(event, "mClipDescription", data.getDescription());
      if (action == DragEvent.ACTION_DROP) ReflectionHelpers.setField(event, "mClipData", data);
    }
    if (action == DragEvent.ACTION_DRAG_EXITED) {
      // Crossing a window boundary clears drag focus through ViewRootImpl. A ViewGroup's
      // dispatchDragEvent alone does not route the top-level exit to the focused listener.
      Object root = ReflectionHelpers.callInstanceMethod(target, "getViewRootImpl");
      ReflectionHelpers.callInstanceMethod(
          root, "handleDragEvent", ReflectionHelpers.ClassParameter.from(DragEvent.class, event));
      return true;
    }
    return target.dispatchDragEvent(event);
  }

  private CancelBar startWithBar(DragCase t) throws Exception {
    return startWithBar(t, t.photo);
  }

  private CancelBar startWithBar(DragCase t, ImageView source) throws Exception {
    t.started = true;
    ReflectionHelpers.setField(t.host, "dragSession", t.drag);
    t.drag.start(source, t.sticker);
    t.input(MotionEvent.ACTION_MOVE);
    CancelBar bar = ReflectionHelpers.getField(t.drag, "cancelBar");
    assertNotNull(bar);
    waitFor(() -> bar.isAttachedToWindow() && bar.getWidth() > 0);
    assertTrue(t.drag.active());
    assertTrue(t.transparentAtLaunch);
    assertTrue(dragEvent(t.window, DragEvent.ACTION_DRAG_STARTED, t.token, t.payload, false));
    assertTrue(dragEvent(bar, DragEvent.ACTION_DRAG_STARTED, null, t.payload, false));
    return bar;
  }

  @Test
  public void droppingInInputStripRestoresPreviousResultsWithoutSending() throws Exception {
    try (DragCase t = new DragCase()) {
      t.panel.query.setText("猫");
      waitFor(() -> thumbnail(t.panel.grid));
      CancelBar bar = startWithBar(t);
      WindowManager.LayoutParams params = (WindowManager.LayoutParams) bar.getLayoutParams();
      assertEquals(Gravity.BOTTOM, params.gravity & Gravity.VERTICAL_GRAVITY_MASK);
      assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.width);
      assertEquals(0, params.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
      assertTrue((params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0);
      assertTrue(bar.getHeight() < t.window.getHeight() / 6);
      assertNotNull(find(bar, TextView.class, "拖到这里取消发送"));
      screenshot(bar, "cancel-bar");
      dragEvent(bar, DragEvent.ACTION_DRAG_LOCATION, null, null, false);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS);
      assertTrue(bar.hovering());
      assertNotNull(find(bar, TextView.class, "松手取消发送"));
      screenshot(bar, "cancel-hover");
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.SECONDS);
      assertTrue(t.drag.active());
      assertTrue(dragEvent(bar, DragEvent.ACTION_DROP, null, t.payload, false));
      dragEvent(t.window, DragEvent.ACTION_DRAG_ENDED, t.token, null, true);
      dragEvent(bar, DragEvent.ACTION_DRAG_ENDED, null, null, true);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
      t.checkRestored();
      assertFalse(bar.isAttachedToWindow());
      assertNull(t.error);
      assertTrue(t.panel.isShown());
      assertEquals("猫", t.panel.query.getText().toString());
      assertEquals(1, t.launches);
      assertEquals(0, t.accepted);
      assertEquals(0, db.byUsage().get(0).uses);
    }
  }

  @Test
  public void localCancellationKeepsSecondPageEvenIfSourceEndIsDelayed() throws Exception {
    try (DragCase t = new DragCase()) {
      addBatch(15);
      StickerGrid grid = t.panel.grid;
      t.panel.query.setText("猫");
      t.panel.refresh();
      waitFor(() -> grid.pager.isShown() && allLoaded(grid, 9));
      find(t.panel, TextView.class, "下一页").performClick();
      waitFor(() -> allLoaded(grid, 7));
      long pageStart = grid.getItemIdAtPosition(0);
      ImageView source = find(grid.getChildAt(6), ImageView.class, null);
      assertEquals(t.sticker.uri.toString(), source.getTag());
      CancelBar bar = startWithBar(t, source);
      // A fast drop can arrive without any prior hover notification.
      assertTrue(dragEvent(bar, DragEvent.ACTION_DROP, null, t.payload, false));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
      t.checkRestored();
      assertFalse(bar.isAttachedToWindow());
      assertEquals(0, t.accepted);
      assertEquals("猫", t.panel.query.getText().toString());
      assertEquals(pageStart, grid.getItemIdAtPosition(0));
      assertTrue(find(t.panel, TextView.class, "2 / 2").isShown());
    }
  }

  @Test
  public void leavingCancelBarAllowsAnOrdinaryExternalDropOnce() throws Exception {
    try (DragCase t = new DragCase()) {
      t.allowAcceptance = true;
      CancelBar bar = startWithBar(t);
      dragEvent(bar, DragEvent.ACTION_DRAG_LOCATION, null, null, false);
      assertTrue(bar.hovering());
      dragEvent(bar, DragEvent.ACTION_DRAG_EXITED, null, null, false);
      assertFalse(bar.hovering());
      assertNotNull(find(bar, TextView.class, "拖到这里取消发送"));
      dragEvent(bar, DragEvent.ACTION_DRAG_ENDED, null, null, true);
      dragEvent(t.window, DragEvent.ACTION_DRAG_ENDED, t.token, null, true);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
      assertEquals(1, t.accepted);
      assertEquals(1, t.launches);
      assertFalse(bar.isAttachedToWindow());
      assertFalse(t.drag.active());
    }
  }

  @Test
  public void onlyTheCurrentStickerCanCompleteLocalCancellation() throws Exception {
    try (DragCase t = new DragCase()) {
      CancelBar bar = startWithBar(t);
      ClipData other =
          new ClipData(
              "other",
              new String[] {"image/png"},
              new ClipData.Item(ContentUris.withAppendedId(Catalog.ALBUM, 999)));
      assertFalse(dragEvent(bar, DragEvent.ACTION_DROP, null, other, false));
      assertTrue(t.drag.active());
      dragEvent(t.window, DragEvent.ACTION_DRAG_ENDED, t.token, null, false);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
      t.checkRestored();
      assertFalse(bar.isAttachedToWindow());
      assertNotNull(t.error);
    }
  }

  @Test
  public void homeRemovesCancelBarDuringDrag() throws Exception {
    try (DragCase t = new DragCase()) {
      CancelBar bar = startWithBar(t);
      deliverSystemEvent(t.host, new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
      assertFalse(bar.isAttachedToWindow());
      assertFalse(t.window.isAttachedToWindow());
      assertFalse(t.drag.active());
      assertEquals(0, t.accepted);
    }
  }

  private void deliverSystemEvent(BubbleService service, Intent intent) {
    // Deliver directly to the registered receiver in Robolectric, never broadcast to the OS.
    BroadcastReceiver receiver =
        org.robolectric.util.ReflectionHelpers.getField(service, "dismissPicker");
    assertTrue(
        Shadows.shadowOf((Application) app).getReceiversForIntent(intent).contains(receiver));
    receiver.onReceive(service, intent);
  }

  @Test
  public void homeAndRecentsDismissOnlyThePickerAndAllowReopening() throws Exception {
    Intent home = new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).putExtra("reason", "homekey");
    BroadcastReceiver receiver;
    try (DragCase t = new DragCase()) {
      receiver = org.robolectric.util.ReflectionHelpers.getField(t.host, "dismissPicker");
      ImageView bubble = org.robolectric.util.ReflectionHelpers.getField(t.host, "bubble");
      for (Intent event :
          new Intent[] {
            home,
            new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).putExtra("reason", "recentapps"),
            new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS),
            new Intent(Intent.ACTION_SCREEN_OFF)
          }) {
        SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(t.host, "panel");
        waitFor(() -> panel.isAttachedToWindow() && panel.grid.getChildCount() == 1);
        assertFalse(bubble.isShown());
        deliverSystemEvent(t.host, event);
        assertFalse(panel.isAttachedToWindow());
        assertTrue(bubble.isShown());
        assertTrue(BubbleService.running);
        assertFalse(
            Shadows.shadowOf(t.host.getSystemService(InputMethodManager.class))
                .isSoftInputVisible());
        bubble.performClick();
      }
      assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    }
    assertFalse(Shadows.shadowOf((Application) app).getReceiversForIntent(home).contains(receiver));
  }

  @Test
  public void expandedPickerLeavesChatUndimmed() throws Exception {
    try (DragCase t = new DragCase()) {
      assertEquals(0, t.layout().flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      assertEquals(PixelFormat.TRANSLUCENT, t.layout().format);
      int width = t.window.getWidth(), height = t.window.getHeight();
      Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
      try {
        t.window.draw(new Canvas(frame));
        assertEquals(0, Color.alpha(frame.getPixel(width / 2, 1)));
        assertEquals(0, Color.alpha(frame.getPixel(width / 2, height - 2)));
        assertEquals(255, Color.alpha(frame.getPixel(width / 2, t.panel.getTop() + 8)));
      } finally {
        frame.recycle();
      }
    }
  }

  @Test
  public void outsideDownDismissesEvenWhenGestureIsTakenBySystem() throws Exception {
    try (DragCase t = new DragCase()) {
      touchAt(t.window, t.panel.query, MotionEvent.ACTION_DOWN);
      touchAt(t.window, t.panel.query, MotionEvent.ACTION_UP);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
      assertTrue(t.panel.isAttachedToWindow());
      long now = SystemClock.uptimeMillis();
      MotionEvent e =
          MotionEvent.obtain(
              now,
              now,
              MotionEvent.ACTION_DOWN,
              t.window.getWidth() / 2f,
              t.window.getHeight() - 2f,
              0);
      assertTrue(t.window.dispatchTouchEvent(e));
      e.setAction(MotionEvent.ACTION_CANCEL);
      t.window.dispatchTouchEvent(e);
      e.recycle();
      waitFor(() -> !t.panel.isAttachedToWindow());
      ImageView bubble = org.robolectric.util.ReflectionHelpers.getField(t.host, "bubble");
      assertTrue(bubble.isShown());
      assertNull(org.robolectric.util.ReflectionHelpers.getField(t.host, "dragSession"));
    }
  }

  @Test
  public void sustainedWindowFocusLossDismissesButKeyboardAndBriefChangesDoNot() throws Exception {
    try (DragCase t = new DragCase()) {
      var loop = Shadows.shadowOf(Looper.getMainLooper());
      keyboardInset(t.window, 40);
      setWindowFocus(t.window, false);
      loop.idleFor(50, TimeUnit.MILLISECONDS);
      setWindowFocus(t.window, true);
      keyboardInset(t.window, 0);
      assertTrue(t.panel.isAttachedToWindow());
      assertTrue(t.panel.hasWindowFocus());
      setWindowFocus(t.window, false);
      loop.idleFor(350, TimeUnit.MILLISECONDS);
      assertFalse(t.panel.isAttachedToWindow());
      ImageView bubble = org.robolectric.util.ReflectionHelpers.getField(t.host, "bubble");
      assertTrue(bubble.isShown());
    }
  }

  @Test
  public void focusTransferDuringDragIsNotMistakenForLeaving() throws Exception {
    try (DragCase t = new DragCase()) {
      org.robolectric.util.ReflectionHelpers.setField(t.host, "dragSession", t.drag);
      t.started = true;
      t.drag.start(t.photo, t.sticker);
      setWindowFocus(t.window, false);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
      assertTrue(t.panel.isAttachedToWindow());
      assertTrue(t.drag.active());
      assertEquals(1, t.launches);
      deliverSystemEvent(t.host, new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
      assertFalse(t.panel.isAttachedToWindow());
      assertFalse(t.drag.active());
      assertEquals(0, db.byUsage().get(0).uses);
    }
  }

  @Test
  public void previousFocusLossCannotCloseNewPicker() throws Exception {
    try (DragCase t = new DragCase()) {
      setWindowFocus(t.window, false);
      deliverSystemEvent(t.host, new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
      t.host.expand();
      SearchPanel next = org.robolectric.util.ReflectionHelpers.getField(t.host, "panel");
      focusOverlay(next);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
      assertTrue(next.isAttachedToWindow());
      assertTrue(next.hasWindowFocus());
    }
  }

  @Test
  public void yieldThenStartOnceWhileStationary() throws Exception {
    try (DragCase t = new DragCase()) {
      t.drag.start(t.photo, t.sticker);
      assertEquals(0, t.launches);
      assertEquals(0f, t.layout().alpha, 0);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
      assertEquals(1, t.launches);
      assertTrue(t.transparentAtLaunch);
      t.checkRestored();
      assertEquals(
          WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
          t.layout().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE);
      assertEquals(
          WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
          t.layout().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
      assertEquals(t.error, t.panel.count.getText().toString());
      t.panel.tapHint(null);
      assertFalse(t.panel.count.getText().toString().contains("未能"));
      t.drag.start(t.photo, t.sticker);
      assertEquals(1, t.launches);
    }
  }

  @Test
  public void earlyMoveDoesNotWaitForSlopOrLaunchTwice() throws Exception {
    try (DragCase t = new DragCase()) {
      t.started = true;
      t.drag.start(t.photo, t.sticker);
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
    try (DragCase t = new DragCase()) {
      t.drag.start(t.photo, t.sticker);
      CancelBar bar = ReflectionHelpers.getField(t.drag, "cancelBar");
      assertNotNull(bar);
      t.input(MotionEvent.ACTION_UP);
      assertTrue(t.error.contains("松手过早"));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
      assertEquals(0, t.launches);
      assertFalse(bar.isAttachedToWindow());
      t.checkRestored();
    }
  }

  @Test
  public void sourceReboundDuringFrameCancels() throws Exception {
    try (DragCase t = new DragCase()) {
      t.drag.start(t.photo, t.sticker);
      t.photo.setTag("another image");
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
      assertEquals(0, t.launches);
      t.checkRestored();
    }
  }

  @Test
  public void cancelBeforeTransferNeverStartsAShare() throws Exception {
    try (DragCase t = new DragCase()) {
      t.drag.start(t.photo, t.sticker);
      t.input(MotionEvent.ACTION_CANCEL);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS);
      assertEquals(0, t.launches);
      t.checkRestored();
      assertEquals(1, album.rows.size());
    }
  }

  private void assertSimple(View root) {
    for (String old :
        new String[] {"QQ 分享", "复制", "点发", "点发方式", "立即启动", "QQ", "微信", "切换输入法", "启用图片键盘（可选）"}) {
      assertNull(old, find(root, TextView.class, old));
    }
  }

  @Test
  public void overlayHasSinglePathEvenWithOldPreference() throws Exception {
    app.getSharedPreferences("bubble", 0).edit().putBoolean("yield_first", false).commit();
    try (DragCase t = new DragCase()) {
      assertSimple(t.panel);
      assertTrue(t.panel.grid.isShown());
      assertFalse(find(t.panel, TextView.class, "上一页").isShown());
      assertFalse(find(t.panel, TextView.class, "下一页").isShown());
      assertFalse(t.panel.count.isShown());
      assertTrue(t.panel.query.hasFocus());
      t.panel.dismissTyping();
      assertFalse(t.panel.query.hasFocus());
      screenshot(t.panel, "single");
      t.drag.start(t.photo, t.sticker);
      assertEquals(0, t.launches);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(90, TimeUnit.MILLISECONDS);
      assertTrue(t.transparentAtLaunch);
      assertEquals(1, t.launches);
      t.checkRestored();
    }
  }

  private byte[] twoFrameGif() throws IOException {
    ByteArrayOutputStream data = new ByteArrayOutputStream();
    data.write(
        new byte[] {
          'G', 'I', 'F', '8', '9', 'a', 1, 0, 1, 0, (byte) 0x80, 0, 0, 0, 0, 0, -1, -1, -1
        });
    for (byte pixel : new byte[] {0x44, 0x4c}) {
      data.write(
          new byte[] {
            0x21, (byte) 0xf9, 4, 0, 10, 0, 0, 0, 0x2c, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, pixel, 1, 0
          });
    }
    data.write(0x3b);
    return data.toByteArray();
  }

  private void checkGifDelivery(Sticker expected, ClipData clip, byte[] original) throws Exception {
    assertEquals(1, clip.getItemCount());
    assertEquals("image/gif", clip.getDescription().getMimeType(0));
    Uri uri = clip.getItemAt(0).getUri();
    assertEquals(expected.uri, uri);
    assertEquals("media", uri.getAuthority());
    assertNull(clip.getItemAt(0).getIntent());
    assertNull(clip.getItemAt(0).getText());
    String label = clip.getDescription().getLabel().toString();
    assertTrue(label.endsWith(".gif"));
    ContentResolver resolver = app.getContentResolver();
    assertEquals("image/gif", resolver.getType(uri));
    try (android.database.Cursor meta = resolver.query(uri, null, null, null, null)) {
      assertNotNull(meta);
      assertTrue(meta.moveToFirst());
      assertEquals(label, meta.getString(meta.getColumnIndexOrThrow("_display_name")));
      assertEquals("image/gif", meta.getString(meta.getColumnIndexOrThrow("mime_type")));
      assertEquals(original.length, meta.getLong(meta.getColumnIndexOrThrow("_size")));
    }
    try (InputStream in = resolver.openInputStream(uri)) {
      assertArrayEquals(original, in.readAllBytes());
    }
    try (android.content.res.AssetFileDescriptor file =
            resolver.openTypedAssetFileDescriptor(uri, "image/*", null);
        InputStream stream = file.createInputStream()) {
      byte[] sent = stream.readAllBytes();
      assertArrayEquals(original, sent);
      android.graphics.BitmapFactory.Options dimensions =
          new android.graphics.BitmapFactory.Options();
      dimensions.inJustDecodeBounds = true;
      android.graphics.BitmapFactory.decodeByteArray(sent, 0, sent.length, dimensions);
      assertEquals("image/gif", dimensions.outMimeType);
      // Logical screen width and height are little-endian in the original GIF header.
      assertEquals((original[6] & 255) | ((original[7] & 255) << 8), dimensions.outWidth);
      assertEquals((original[8] & 255) | ((original[9] & 255) << 8), dimensions.outHeight);
    }
  }

  @Test
  public void missingOrChangedAlbumNameDoesNotReplaceGifUri() throws Exception {
    try (Incoming source = Incoming.read(app, new ByteArrayInputStream(twoFrameGif()))) {
      db.save(source, "动图", "");
    }
    Uri original = db.list().get(0).uri;
    for (String name : new String[] {null, "图", "表情 123.GIF"}) {
      album.rows.get(1L).put("_display_name", name);
      ClipData clip = PictureDrag.clipFor(app, db.list().get(0));
      assertEquals(original, clip.getItemAt(0).getUri());
      assertEquals("image/gif", clip.getDescription().getMimeType(0));
      assertEquals(
          "表情 123.GIF".equals(name) ? name : "表情.gif", clip.getDescription().getLabel().toString());
    }
  }

  @Test
  public void gifDragDeliversNamedOriginalAndOnlyGrantsRead() throws Exception {
    // An optional local reproduction file can exercise the same test as the tiny fixture.
    String sample = System.getenv("POCKET_TEST_GIF");
    byte[] bytes = sample == null ? twoFrameGif() : Files.readAllBytes(new File(sample).toPath());
    try (Incoming source = Incoming.read(app, new ByteArrayInputStream(bytes))) {
      assertEquals("image/gif", source.mime);
      db.save(source, "动图", "");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    focusOverlay(panel);
    waitFor(() -> allLoaded(panel.grid, 1));
    Sticker gif = db.list().get(0);
    ImageView photo = find(panel.grid, ImageView.class, null);
    ClipData[] received = {null};
    PictureDrag drag =
        new PictureDrag(
            new Ui(host),
            (FrameLayout) panel.getRootView(),
            host.getSystemService(WindowManager.class),
            () -> fail("no real chat"),
            reason -> {},
            (clip, shadow, token, flags) -> {
              assertNull(received[0]);
              received[0] = clip;
              assertEquals(View.DRAG_FLAG_GLOBAL | View.DRAG_FLAG_GLOBAL_URI_READ, flags);
              return false;
            });
    drag.start(photo, gif);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(90, TimeUnit.MILLISECONDS);
    assertNotNull(received[0]);
    checkGifDelivery(gif, received[0], bytes);
    if (sample != null) System.out.println("Verified original GIF bytes: " + bytes.length);
    assertEquals(1, album.rows.size());
    assertEquals(gif.uri, db.list().get(0).uri);
    assertFalse(drag.active());
    assertNull(app.getPackageManager().resolveContentProvider(app.getPackageName() + ".gifs", 0));
    assertArrayEquals(bytes, Files.readAllBytes(album.file(1).toPath()));
    helper.destroy();
  }

  private void holdForPreview() {
    Shadows.shadowOf(Looper.getMainLooper())
        .idleFor(ViewConfiguration.getLongPressTimeout() + 75L, TimeUnit.MILLISECONDS);
  }

  @Test
  public void holdingThenSlidingPreviewsWithoutSending() throws Exception {
    addBatch(9);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    StickerGrid grid = panel.grid;
    focusOverlay(panel);
    waitFor(() -> allLoaded(grid, 9));
    View root = panel.getRootView();
    StickerPreview popup = find(root, StickerPreview.class, null);
    ImageView big = find(popup, ImageView.class, null);
    View first = grid.getChildAt(0);
    View last = grid.getChildAt(8);
    touchAt(root, first, MotionEvent.ACTION_DOWN);
    touchAt(root, first, MotionEvent.ACTION_MOVE, 1);
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    assertFalse(popup.isShown());
    holdForPreview();
    assertTrue(popup.isShown());
    assertNotNull(first.getForeground());
    assertEquals(((Sticker) grid.getItemAtPosition(0)).uri.toString(), big.getTag());
    assertTrue(big.getWidth() > first.getWidth());
    assertTrue(bounds(root).contains(bounds(big)));
    assertTrue(bounds(big).bottom <= bounds(first).top);
    touchAt(root, last, MotionEvent.ACTION_MOVE);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS);
    assertNull(first.getForeground());
    assertNotNull(last.getForeground());
    assertEquals(((Sticker) grid.getItemAtPosition(8)).uri.toString(), big.getTag());
    assertTrue(bounds(root).contains(bounds(big)));
    assertTrue(bounds(big).bottom <= bounds(last).top);
    touchAt(root, panel.query, MotionEvent.ACTION_MOVE);
    assertFalse(popup.isShown());
    touchAt(root, first, MotionEvent.ACTION_MOVE);
    assertTrue(popup.isShown());
    touchAt(root, first, MotionEvent.ACTION_UP);
    holdForPreview();
    assertFalse(popup.isShown());
    assertNull(big.getDrawable());
    assertNull(first.getForeground());
    assertTrue(panel.isAttachedToWindow());
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    assertEquals(0, db.byUsage().get(0).uses);
    slideForSend(panel, last);
    assertNotNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    helper.destroy();
  }

  @Test
  public void previewStaysAboveKeyboardAndPageChangeCancelsIt() throws Exception {
    addBatch(24);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    openResults(panel);
    panel.query.setText("猫猫");
    waitFor(() -> allLoaded(panel.grid, 9) && panel.grid.pager.isShown());
    View window = panel.getRootView();
    keyboardInset(window, 40);
    StickerPreview popup = find(window, StickerPreview.class, null);
    ImageView image = find(popup, ImageView.class, null);
    View left = panel.grid.getChildAt(0), right = panel.grid.getChildAt(2);
    touchAt(window, left, MotionEvent.ACTION_DOWN);
    holdForPreview();
    assertTrue(popup.isShown());
    assertTrue(bounds(window).contains(bounds(image)));
    touchAt(window, right, MotionEvent.ACTION_MOVE);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
    assertTrue(bounds(window).contains(bounds(image)));
    assertTrue(bounds(image).bottom < bounds(window).top + window.getHeight() * .6f);
    assertEquals(((Sticker) panel.grid.getItemAtPosition(2)).uri.toString(), image.getTag());
    find(panel, TextView.class, "下一页").performClick();
    assertFalse(popup.isShown());
    touchAt(window, panel.grid.getChildAt(1), MotionEvent.ACTION_MOVE);
    touchAt(window, panel.grid.getChildAt(1), MotionEvent.ACTION_UP);
    holdForPreview();
    assertFalse(popup.isShown());
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    helper.destroy();
  }

  @Test
  public void releaseCancelRefreshAndFocusLossCancelTheHold() throws Exception {
    try (DragCase t = new DragCase()) {
      StickerPreview popup = find(t.window, StickerPreview.class, null);
      for (int action : new int[] {MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL}) {
        touchAt(t.window, t.photo, MotionEvent.ACTION_DOWN);
        touchAt(t.window, t.photo, action);
        holdForPreview();
        assertFalse(popup.isShown());
      }
      touchAt(t.window, t.photo, MotionEvent.ACTION_DOWN);
      t.panel.grid.setStale(true);
      holdForPreview();
      assertFalse(popup.isShown());
      t.panel.grid.setStale(false);
      touchAt(t.window, t.photo, MotionEvent.ACTION_DOWN);
      holdForPreview();
      assertTrue(popup.isShown());
      touchAt(t.window, t.photo, MotionEvent.ACTION_CANCEL);
      assertFalse(popup.isShown());
      touchAt(t.window, t.photo, MotionEvent.ACTION_DOWN);
      t.panel.query.setText("换一张");
      holdForPreview();
      assertFalse(popup.isShown());
      t.panel.query.setText("");
      waitFor(() -> allLoaded(t.panel.grid, 1));
      touchAt(t.window, t.panel.grid.getChildAt(0), MotionEvent.ACTION_DOWN);
      holdForPreview();
      assertTrue(popup.isShown());
      setWindowFocus(t.window, false);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.MILLISECONDS);
      assertTrue(t.panel.isAttachedToWindow());
      assertFalse(popup.isShown());
      assertNull(org.robolectric.util.ReflectionHelpers.getField(t.host, "dragSession"));
    }
  }

  @Test
  public void slidingStartsDragWithoutShareOrClipboard() throws Exception {
    try (Incoming img = image()) {
      db.save(img, "猫", "");
    }
    ClipboardManager cm = app.getSystemService(ClipboardManager.class);
    cm.setPrimaryClip(ClipData.newPlainText("before", "unchanged"));
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    focusOverlay(panel);
    StickerGrid page = panel.grid;
    waitFor(() -> page.isShown() && page.getHeight() > 0 && thumbnail(page));
    ImageView photo = find(page, ImageView.class, null);
    assertCentered(panel);
    assertTrue(photo.isAttachedToWindow());
    assertTrue(photo.hasWindowFocus());
    slideForSend(panel, photo);
    PictureDrag drag = org.robolectric.util.ReflectionHelpers.getField(host, "dragSession");
    assertNotNull(drag);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(21, TimeUnit.SECONDS);
    assertFalse(drag.active());
    assertEquals(0, db.byUsage().get(0).uses);
    assertEquals("unchanged", cm.getPrimaryClip().getItemAt(0).getText());
    assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    assertEquals(1, album.rows.size());
    find(panel, TextView.class, "收起").performClick();
    host.expand();
    SearchPanel next = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    assertSimple(next);
    waitFor(() -> next.chips.getChildCount() > 0);
    assertCentered(next);
    assertTrue(next.grid.isShown());
    assertFalse(next.query.hasFocus());
    helper.destroy();
  }

  @Test
  public void fixedCellsDoNotSendThroughKeyboardOrChatInput() throws Exception {
    addBatch(14);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    openResults(panel);
    StickerGrid grid = panel.grid;
    waitFor(() -> allLoaded(grid, 9));
    View window = panel.getRootView();
    View last = grid.getChildAt(8);
    Rect fixed = bounds(last);
    keyboardInset(window, 40);
    assertEquals(fixed, bounds(last));
    assertTrue(fixed.centerY() > bounds(window).top + window.getHeight() * .60f);
    slideForSend(panel, last);
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    assertTrue(panel.count.isShown());
    assertEquals("收起键盘后再试", panel.count.getText().toString());
    keyboardInset(window, 0);
    assertEquals(fixed, bounds(last));
    slideForSend(panel, last);
    assertNotNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    helper.destroy();
  }

  @Test
  public void favoritesRankByUsageThenRecencyAndFillWithLatestSaves() throws Exception {
    addBatch(17);
    db.getWritableDatabase().execSQL("UPDATE tagged SET uses=20,last_used=100 WHERE id=1");
    db.getWritableDatabase().execSQL("UPDATE tagged SET uses=1,last_used=200 WHERE id=2");
    db.getWritableDatabase().execSQL("UPDATE tagged SET uses=3,last_used=300 WHERE id=3");
    db.getWritableDatabase().execSQL("UPDATE tagged SET uses=1,last_used=400 WHERE id=4");
    album.rows.get(3L).put("is_trashed", 1);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    StickerGrid grid = panel.grid;
    waitFor(() -> allLoaded(grid, 9));
    long[] expected = {1, 4, 2, 17, 16, 15, 14, 13, 12};
    for (int i = 0; i < expected.length; i++)
      assertEquals(expected[i], grid.getItemIdAtPosition(i));
    assertTrue(grid.pager.isShown());
    find(panel, TextView.class, "下一页").performClick();
    waitFor(() -> allLoaded(grid, 7));
    for (int i = 0; i < 7; i++) assertEquals(11 - i, grid.getItemIdAtPosition(i));
    assertTrue(find(panel, TextView.class, "2 / 2").isShown());
    panel.query.setText("猫猫");
    waitFor(() -> allLoaded(grid, 9) && grid.pager.isShown());
    assertEquals(1, grid.getItemIdAtPosition(0));
    find(panel, TextView.class, "下一页").performClick();
    waitFor(() -> allLoaded(grid, 7));
    panel.query.setText("");
    waitFor(() -> allLoaded(grid, 9) && grid.pager.isShown());
    assertTrue(find(panel, TextView.class, "1 / 2").isShown());
    for (int i = 0; i < expected.length; i++)
      assertEquals(expected[i], grid.getItemIdAtPosition(i));
    helper.destroy();
  }

  @Test
  public void laterPagesAndSearchBothIncludeLowerRankedImages() throws Exception {
    addBatch(17);
    db.getWritableDatabase().execSQL("UPDATE tagged SET uses=id,last_used=100-id");
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    StickerGrid grid = panel.grid;
    waitFor(() -> allLoaded(grid, 9));
    assertEquals(9, grid.getCount());
    for (int i = 0; i < 9; i++) assertEquals(17 - i, grid.getItemIdAtPosition(i));
    assertTrue(grid.pager.isShown());
    find(panel, TextView.class, "下一页").performClick();
    waitFor(() -> allLoaded(grid, 8));
    assertEquals(1, grid.getItemIdAtPosition(7));
    panel.query.setText("抱抱");
    waitFor(() -> allLoaded(grid, 1));
    assertFalse(grid.pager.isShown());
    assertEquals(1, grid.getItemIdAtPosition(0));
    helper.destroy();
  }

  @Test
  public void emptyQueryPagesThroughWholeLibraryWithoutRereadingAlbum() throws Exception {
    addBatch(301);
    db.getWritableDatabase().execSQL("UPDATE tagged SET uses=50 WHERE id=1");
    try (FloatingIcon icon = new FloatingIcon()) {
      icon.view.performClick();
      SearchPanel panel = ReflectionHelpers.getField(icon.host, "panel");
      StickerGrid grid = panel.grid;
      waitFor(() -> allLoaded(grid, 9));
      int reads = album.albumQueries.get();
      assertTrue(reads > 0);
      Object first = grid.getItemAtPosition(0);
      TextView next = find(panel, TextView.class, "下一页");
      TextView previous = find(panel, TextView.class, "上一页");
      Rect buttons = bounds(grid.pager);
      assertFalse(previous.isEnabled());
      assertTrue(find(panel, TextView.class, "1 / 34").isShown());
      for (int page = 0; page < 34; page++) {
        int count = page == 33 ? 4 : 9;
        waitFor(() -> allLoaded(grid, count));
        assertEquals("", panel.query.getText().toString());
        assertFalse(panel.query.hasFocus());
        assertEquals(buttons, bounds(grid.pager));
        for (int n = 0; n < count; n++) {
          int rank = page * 9 + n;
          assertEquals(rank == 0 ? 1 : 302 - rank, grid.getItemIdAtPosition(n));
        }
        if (page < 33) {
          assertTrue(next.isEnabled());
          next.performClick();
        }
      }
      assertFalse(next.isEnabled());
      assertTrue(find(panel, TextView.class, "34 / 34").isShown());
      previous.performClick();
      waitFor(() -> allLoaded(grid, 9));
      assertEquals(14, grid.getItemIdAtPosition(0));
      panel.query.setText("  ");
      waitFor(() -> allLoaded(grid, 9));
      assertSame(first, grid.getItemAtPosition(0));
      assertEquals(reads, album.albumQueries.get());
    }
  }

  @Test
  public void quickNeverHandsOffAStaleImage() throws Exception {
    try (Incoming img = image()) {
      db.save(img, "猫", "");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    host.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    openResults(panel);
    StickerGrid page = panel.grid;
    waitFor(() -> page.isShown() && page.getHeight() > 0 && thumbnail(page));
    ImageView photo = find(page, ImageView.class, null);
    host.tap(photo, db.list().get(0), 1);
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    page.setStale(true);
    slideForSend(panel, photo);
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    helper.destroy();
  }

  @Test
  public void memeoLabelsMatchAcrossLauncherHomeShareAndNotification() throws Exception {
    var pm = app.getPackageManager();
    assertEquals("cn.biaoqing.pocket", app.getPackageName());
    assertEquals("Memeo", app.getApplicationInfo().loadLabel(pm).toString());
    assertEquals(
        "保存到 Memeo",
        pm.getActivityInfo(new ComponentName(app, SaveActivity.class), 0).loadLabel(pm).toString());
    try (FloatingIcon icon = new FloatingIcon();
        var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      View root = home.get().findViewById(android.R.id.content);
      assertTrue(find(root, TextView.class, "Memeo").isShown());
      SearchPanel gallery = find(root, SearchPanel.class, null);
      waitFor(() -> gallery.empty.getText().toString().contains("保存到 Memeo"));
      Notification notification =
          Shadows.shadowOf((Service) icon.host).getLastForegroundNotification();
      assertEquals(
          "Memeo · 悬浮球已开启",
          notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
    }
  }

  private Intent takeBubbleStart() {
    var shadow = Shadows.shadowOf((Application) app);
    Intent intent = shadow.getNextStartedService();
    assertNotNull(intent);
    assertEquals(new ComponentName(app, BubbleService.class), intent.getComponent());
    assertNull(intent.getAction());
    assertNull(shadow.getNextStartedService());
    return intent;
  }

  @Test
  public void openingHomeAndReopeningAfterStopStartsOnlyWithPermission() {
    ShadowSettings.setCanDrawOverlays(true);
    var shadow = Shadows.shadowOf((Application) app);
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      takeBubbleStart();
      assertNull(Shadows.shadowOf(home.get()).getLastRequestedPermission());
      assertNull(shadow.getNextStartedActivity());
      home.pause().resume();
      assertNull(shadow.getNextStartedService());
      // On these SDKs restart() calls performRestart with start=true.
      home.pause().stop().restart().resume();
      takeBubbleStart();
      ShadowSettings.setCanDrawOverlays(false);
      home.pause().stop().restart().resume();
      assertNull(shadow.getNextStartedService());
    }
  }

  @Test
  public void grantingOverlayFromHomeStartsOnceAndDenialStaysQuiet() {
    ShadowSettings.setCanDrawOverlays(false);
    var shadow = Shadows.shadowOf((Application) app);
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      assertNull(shadow.getNextStartedActivity());
      assertNull(shadow.getNextStartedService());
      View toggle = ReflectionHelpers.getField(home.get(), "toggle");
      toggle.performClick();
      AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      assertEquals(
          android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
          shadow.getNextStartedActivity().getAction());
      home.pause().stop();
      ShadowSettings.setCanDrawOverlays(true);
      home.restart().resume();
      takeBubbleStart();
    }
  }

  @Test
  public void bootReceiverStartsWithoutOpeningUiAfterAgreementAndOverlayPermission()
      throws Exception {
    Intent boot = new Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(app.getPackageName());
    var receiver =
        app.getPackageManager().getReceiverInfo(new ComponentName(app, BootReceiver.class), 0);
    assertTrue(receiver.enabled);
    assertFalse(receiver.exported);
    assertTrue(
        app.getPackageManager().queryBroadcastReceivers(boot, 0).stream()
            .anyMatch(r -> BootReceiver.class.getName().equals(r.activityInfo.name)));
    var shadow = Shadows.shadowOf((Application) app);
    BootReceiver startup = new BootReceiver();
    ShadowSettings.setCanDrawOverlays(false);
    startup.onReceive(app, boot);
    assertNull(shadow.getNextStartedService());
    ShadowSettings.setCanDrawOverlays(true);
    startup.onReceive(app, new Intent(Intent.ACTION_SCREEN_ON));
    assertNull(shadow.getNextStartedService());
    startup.onReceive(app, boot);
    Intent request = takeBubbleStart();
    var helper = Robolectric.buildService(BubbleService.class).create();
    try {
      BubbleService host = helper.get();
      assertEquals(Service.START_STICKY, host.onStartCommand(request, 0, 1));
      ImageView icon = ReflectionHelpers.getField(host, "bubble");
      waitFor(icon::isShown);
      assertNull(ReflectionHelpers.getField(host, "panel"));
      startup.onReceive(app, boot);
      assertNull(shadow.getNextStartedService());
      assertNull(shadow.getNextStartedActivity());
      assertEquals(
          Service.START_NOT_STICKY, host.onStartCommand(new Intent(BubbleService.STOP), 0, 2));
    } finally {
      helper.destroy();
    }
    // Manually stopping before shutdown must not suppress the next boot.
    startup.onReceive(app, boot);
    takeBubbleStart();
  }

  @Test
  public void restrictedBootDoesNotCrashAndHomeCanTryAgain() {
    ShadowSettings.setCanDrawOverlays(true);
    Context restricted =
        new ContextWrapper(app) {
          @Override
          public ComponentName startForegroundService(Intent intent) {
            throw new IllegalStateException("Background start denied");
          }
        };
    new BootReceiver().onReceive(restricted, new Intent(Intent.ACTION_BOOT_COMPLETED));
    assertNull(Shadows.shadowOf((Application) app).getNextStartedService());
    assertNull(Shadows.shadowOf((Application) app).getNextStartedActivity());
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      takeBubbleStart();
    }
  }

  @Test
  public void homeDoesNotDuplicateAnExistingBubbleAndStopsItWhenPermissionIsLost()
      throws Exception {
    try (FloatingIcon icon = new FloatingIcon();
        var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      var shadow = Shadows.shadowOf((Application) app);
      assertNull(shadow.getNextStartedService());
      assertTrue(icon.view.isShown());
      ShadowSettings.setCanDrawOverlays(false);
      home.pause().resume();
      assertEquals(
          new ComponentName(app, BubbleService.class),
          shadow.getNextStoppedService().getComponent());
      assertNull(shadow.getNextStartedService());
    }
  }

  private final class FloatingIcon implements AutoCloseable {
    final org.robolectric.android.controller.ServiceController<BubbleService> helper;
    final BubbleService host;
    final ImageView view;
    final WindowManager.LayoutParams position;
    final int right;

    FloatingIcon() throws Exception {
      ShadowSettings.setCanDrawOverlays(true);
      helper = Robolectric.buildService(BubbleService.class).create();
      host = helper.get();
      host.onStartCommand(new Intent(), 0, 0);
      view = ReflectionHelpers.getField(host, "bubble");
      waitFor(() -> view.isAttachedToWindow() && view.getWidth() > 0);
      position = (WindowManager.LayoutParams) view.getLayoutParams();
      right =
          host.getSystemService(WindowManager.class).getCurrentWindowMetrics().getBounds().width()
              - position.width;
    }

    // Touch the center of the icon at the given screen position, even as its window moves.
    void touch(int action, int left, int top) {
      long now = SystemClock.uptimeMillis();
      MotionEvent event =
          MotionEvent.obtain(
              now, now, action, left + position.width / 2f, top + position.height / 2f, 0);
      event.offsetLocation(-position.x, -position.y);
      assertTrue(view.dispatchTouchEvent(event));
      event.recycle();
    }

    void down() {
      touch(MotionEvent.ACTION_DOWN, position.x, position.y);
    }

    void settle(int expectedX, int expectedY) {
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
      assertEquals(expectedX, position.x);
      assertEquals(expectedY, position.y);
      assertTrue(view.isShown());
      assertNull(ReflectionHelpers.getField(host, "panel"));
    }

    public void close() {
      helper.destroy();
    }
  }

  @Test
  public void draggingSnapsToNearestSideKeepsHeightAndStillAllowsTapping() throws Exception {
    try (FloatingIcon icon = new FloatingIcon()) {
      assertEquals(icon.right, icon.position.x);
      icon.down();
      icon.touch(MotionEvent.ACTION_MOVE, icon.right / 3, 360);
      assertEquals(icon.right / 3, icon.position.x);
      icon.touch(MotionEvent.ACTION_UP, icon.right / 3, 360);
      icon.settle(0, 360);
      icon.down();
      icon.touch(MotionEvent.ACTION_MOVE, icon.right / 3, 500);
      icon.touch(MotionEvent.ACTION_UP, icon.right * 2 / 3, 550);
      icon.settle(icon.right, 550);
      icon.down();
      icon.touch(MotionEvent.ACTION_UP, icon.right - 1, 549);
      waitFor(() -> !icon.view.isShown());
      assertNotNull(ReflectionHelpers.getField(icon.host, "panel"));
    }
  }

  @Test
  public void oldPositionDocksOnUpgradeAndNewSideSurvivesRestart() throws Exception {
    app.getSharedPreferences("bubble", 0).edit().putInt("x", 110).putInt("y", 300).commit();
    try (FloatingIcon icon = new FloatingIcon()) {
      icon.settle(0, 300);
      icon.down();
      icon.touch(MotionEvent.ACTION_UP, icon.right * 3 / 4, 420);
      // Stop the service before the animation finishes.
    }
    try (FloatingIcon icon = new FloatingIcon()) {
      icon.settle(icon.right, 420);
    }
  }

  @Test
  public void grabbingDuringSnapTakesOverAndCancelledDragDoesNotOpenPicker() throws Exception {
    try (FloatingIcon icon = new FloatingIcon()) {
      icon.down();
      icon.touch(MotionEvent.ACTION_MOVE, icon.right / 3, 520);
      icon.touch(MotionEvent.ACTION_UP, icon.right / 3, 520);
      icon.down();
      icon.touch(MotionEvent.ACTION_MOVE, icon.right * 2 / 3, 750);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
      assertEquals(icon.right * 2 / 3, icon.position.x);
      icon.touch(MotionEvent.ACTION_UP, icon.right * 2 / 3, 750);
      icon.settle(icon.right, 750);
      icon.down();
      icon.touch(MotionEvent.ACTION_MOVE, 55, 580);
      icon.touch(MotionEvent.ACTION_CANCEL, 55, 580);
      icon.settle(icon.right, 750);
    }
  }

  @Test
  public void bubbleStaysCenteredWhileFocusingSearch() throws Exception {
    try (Incoming img = image()) {
      db.save(img, "猫猫", "");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService host = helper.get();
    host.onStartCommand(new Intent(), 0, 0);
    ImageView bubble = org.robolectric.util.ReflectionHelpers.getField(host, "bubble");
    bubble.performClick();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(host, "panel");
    focusOverlay(panel);
    waitFor(() -> panel.chips.getChildCount() > 0 && allLoaded(panel.grid, 1));
    View window = panel.getRootView();
    StickerGrid page = panel.grid;
    var keyboard = Shadows.shadowOf(host.getSystemService(InputMethodManager.class));
    int originalTop = panel.getTop();
    assertEquals(
        (window.getHeight() - window.getPaddingBottom()) / 2,
        panel.getTop() + panel.getHeight() / 2,
        1);
    assertEquals(window.getWidth() / 2, panel.getLeft() + panel.getWidth() / 2, 1);
    assertTrue(panel.query.isShown());
    assertFalse(panel.query.hasFocus());
    assertFalse(keyboard.isSoftInputVisible());
    assertFalse(panel.empty.isShown());
    assertTrue(panel.chips.isShown());
    assertTrue(page.isShown());
    assertTrue(find(panel, TextView.class, "收起").isShown());
    screenshot(window, "center");

    touchAt(panel, panel.query, MotionEvent.ACTION_DOWN);
    assertCentered(panel);
    touchAt(panel, panel.query, MotionEvent.ACTION_UP);
    waitFor(() -> panel.query.hasFocus() && page.isShown() && thumbnail(page));
    assertEquals(originalTop, panel.getTop());
    assertCentered(panel);
    assertEquals(0f, panel.getTranslationY(), 0f);
    assertNull(panel.getClipBounds());
    assertTrue(panel.query.hasFocus());
    assertTrue(keyboard.isSoftInputVisible());
    assertTrue(panel.chips.isShown());
    assertTrue(find(panel, TextView.class, "收起").isShown());
    assertNull(org.robolectric.util.ReflectionHelpers.getField(host, "dragSession"));
    window.performClick();
    assertFalse(keyboard.isSoftInputVisible());
    assertTrue(bubble.isShown());
    helper.destroy();
  }

  @Test
  public void floatingSearch() throws Exception {
    try (Incoming image = image()) {
      db.save(image, "爱莉希雅 猫猫", "");
    }
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    assertTrue(BubbleService.running);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    assertNotNull(panel);
    openResults(panel);
    StickerGrid page = panel.grid;
    waitFor(page::isShown);
    panel.query.setText("爱莉 狗");
    assertTrue(panel.empty.isShown());
    assertFalse(page.isShown());
    panel.query.setText("爱莉 猫猫");
    waitFor(() -> page.isShown() && thumbnail(page));
    assertFalse(panel.empty.isShown());
    assertSimple(panel);
    assertEquals(db.list().get(0).uri.toString(), find(page, ImageView.class, null).getTag());
    helper.destroy();
    assertFalse(BubbleService.running);
  }

  @Test
  public void bottomAddDirectlyPicksOnePhotoAndOpensTheEditor() throws Exception {
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity activity = home.get();
      View root = activity.findViewById(android.R.id.content);
      ImageButton add = root.findViewById(R.id.add_sticker);
      waitFor(() -> add.isShown() && add.getWidth() > 0);
      assertEquals("添加表情", add.getContentDescription());
      assertNotNull(add.getDrawable());
      assertNull(find(root, TextView.class, "＋ 保存"));
      assertEquals(bounds(root).centerX(), bounds(add).centerX(), 1);
      assertTrue(bounds(add).top > bounds(root).top + root.getHeight() * .75f);
      touchAt(root, add, MotionEvent.ACTION_DOWN);
      touchAt(root, add, MotionEvent.ACTION_UP);
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      var request = Shadows.shadowOf(activity).getNextStartedActivityForResult();
      assertNotNull(request);
      Intent picker = request.intent;
      assertEquals(android.provider.MediaStore.ACTION_PICK_IMAGES, picker.getAction());
      assertEquals("image/*", picker.getType());
      assertEquals(
          android.provider.MediaStore.getPickImagesMaxLimit(),
          picker.getIntExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, 0));
      assertTrue(picker.filterEquals(Shadows.shadowOf(activity).getNextStartedActivity()));
      Uri uri = addAlbumEntry();
      activity.onActivityResult(request.requestCode, Activity.RESULT_OK, new Intent().setData(uri));
      Intent editor = Shadows.shadowOf(activity).getNextStartedActivity();
      assertEquals(SaveActivity.class.getName(), editor.getComponent().getClassName());
      assertEquals(Intent.ACTION_VIEW, editor.getAction());
      assertEquals(uri, editor.getData());
      assertEquals(
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
          editor.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
      assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
      assertTrue(db.list().isEmpty());
    }
  }

  @Test
  public void cancellingPhotoPickerOrReturningUnrelatedDataDoesNothing() throws Exception {
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity activity = home.get();
      View add = activity.findViewById(R.id.add_sticker);
      add.performClick();
      var request = Shadows.shadowOf(activity).getNextStartedActivityForResult();
      assertNotNull(request);
      // Robolectric also records the initial picker in the ordinary activity queue.
      assertTrue(request.intent.filterEquals(Shadows.shadowOf(activity).getNextStartedActivity()));
      Intent data = new Intent().setData(addAlbumEntry());
      activity.onActivityResult(request.requestCode, Activity.RESULT_CANCELED, data);
      activity.onActivityResult(request.requestCode + 1, Activity.RESULT_OK, data);
      activity.onActivityResult(request.requestCode, Activity.RESULT_OK, null);
      activity.onActivityResult(request.requestCode, Activity.RESULT_OK, new Intent());
      activity.onActivityResult(
          request.requestCode,
          Activity.RESULT_OK,
          new Intent().setData(Uri.parse("file:///not-a-content-uri.png")));
      assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
      assertTrue(add.isEnabled());
      assertTrue(db.list().isEmpty());
    }
  }

  private PopupWindow settingsMenu(SettingsActivity a) throws Exception {
    TextView selector = a.findViewById(R.id.import_dropdown);
    waitFor(() -> selector.getWidth() > 0);
    selector.performClick();
    PopupWindow menu = ReflectionHelpers.getField(a, "dropdown");
    assertTrue(menu.isShowing());
    assertTrue(menu.isOutsideTouchable());
    assertTrue(menu.isFocusable());
    waitFor(() -> menu.getContentView().getHeight() > 0);
    return menu;
  }

  // The menu and activity are separate Android windows. Render both from their live views.
  private void captureSettingsPreview(
      SettingsActivity a, View screen, View anchor, PopupWindow popup, Bitmap collapsed)
      throws Exception {
    View menu = popup.getContentView();
    Bitmap expanded =
        Bitmap.createBitmap(screen.getWidth(), screen.getHeight(), Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(expanded);
    screen.draw(canvas);
    Rect button = bounds(anchor);
    int left = button.right - bounds(screen).left - menu.getWidth();
    int top = button.bottom - bounds(screen).top + a.ui.dp(6);
    assertTrue(left >= 0 && top + menu.getHeight() < screen.getHeight());
    canvas.translate(left, top);
    Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    surface.setColor(Color.WHITE);
    surface.setShadowLayer(a.ui.dp(11), 0, a.ui.dp(4), 0x30222039);
    canvas.drawRoundRect(
        0, 0, menu.getWidth(), menu.getHeight(), a.ui.dp(18), a.ui.dp(18), surface);
    menu.draw(canvas);
    savePreview(expanded, "settings-open");
    int gap = a.ui.dp(14);
    Bitmap comparison =
        Bitmap.createBitmap(
            2 * screen.getWidth() + gap,
            top + menu.getHeight() + a.ui.dp(30),
            Bitmap.Config.ARGB_8888);
    Canvas pair = new Canvas(comparison);
    pair.drawColor(0xffe7e6f2);
    pair.drawBitmap(collapsed, 0, 0, null);
    pair.drawBitmap(expanded, screen.getWidth() + gap, 0, null);
    savePreview(comparison, "settings-compare");
  }

  private void savePreview(Bitmap bitmap, String name) throws Exception {
    try (OutputStream out = new FileOutputStream(new File("build/screens/" + name + ".png"))) {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
  }

  @Test
  public void dropdownChangesImmediatelyAndDismissalKeepsCurrentChoice() throws Exception {
    try (var page = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = page.get();
      TextView selector = a.findViewById(R.id.import_dropdown);
      int[] ids = {R.id.import_copy, R.id.import_move, R.id.import_ask};
      String[] labels = {"复制", "移动", "每次询问"};
      Policy[] policies = {Policy.COPY, Policy.MOVE, Policy.ASK};
      for (int i = 0; i < ids.length; i++) {
        PopupWindow menu = settingsMenu(a);
        menu.getContentView().findViewById(ids[i]).performClick();
        assertFalse(menu.isShowing());
        assertEquals(policies[i], PhotoImport.galleryDefault(app));
        assertEquals(labels[i], selector.getText().toString());
        PopupWindow reopened = settingsMenu(a);
        assertTrue(reopened.getContentView().findViewById(ids[i]).isSelected());
        reopened.dismiss();
        assertEquals(policies[i], PhotoImport.galleryDefault(app));
      }
    }
  }

  @Test
  public void headerSettingsHasBackButtonAndKeepsHelp() throws Exception {
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      MainActivity activity = home.get();
      View root = activity.findViewById(android.R.id.content);
      View settings = root.findViewById(R.id.open_settings);
      waitFor(() -> settings.getWidth() > 0);
      assertEquals("设置", settings.getContentDescription());
      assertTrue(bounds(settings).left > bounds(find(root, TextView.class, "?")).left);
      settings.performClick();
      Intent intent = Shadows.shadowOf(activity).getNextStartedActivity();
      assertEquals(SettingsActivity.class.getName(), intent.getComponent().getClassName());
      assertFalse(app.getPackageManager().getActivityInfo(intent.getComponent(), 0).exported);
      try (var page = Robolectric.buildActivity(SettingsActivity.class, intent).setup().visible()) {
        SettingsActivity screen = page.get();
        View content = screen.findViewById(android.R.id.content);
        View back = content.findViewById(R.id.settings_back);
        waitFor(() -> back.getWidth() > 0);
        assertTrue(find(content, TextView.class, "设置").isShown());
        assertEquals(
            "离线识别", ((TextView) content.findViewById(R.id.ocr_setting)).getText().toString());
        assertNull(find(content, CheckBox.class, null));
        assertNotNull(find(content, TextView.class, "相册导入方式"));
        TextView selector = screen.findViewById(R.id.import_dropdown);
        assertEquals("每次询问", selector.getText().toString());
        assertNull(screen.findViewById(R.id.import_ask));
        assertNull(screen.findViewById(R.id.import_copy));
        assertNull(screen.findViewById(R.id.import_move));
        TextView label = find(content, TextView.class, "相册导入方式");
        assertEquals(bounds(label).centerY(), bounds(selector).centerY(), 1);
        assertTrue(bounds(label).right < bounds(selector).left);
        assertTrue(
            find(content, TextView.class, "Memeo  ·  版本 " + BuildConfig.VERSION_NAME).isShown());
        screenshot(content, "settings");
        Bitmap collapsed =
            Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
        content.draw(new Canvas(collapsed));
        PopupWindow dropdown = settingsMenu(screen);
        View items = dropdown.getContentView();
        assertTrue(items.findViewById(R.id.import_ask).isSelected());
        assertFalse(items.findViewById(R.id.import_copy).isSelected());
        assertFalse(items.findViewById(R.id.import_move).isSelected());
        captureSettingsPreview(screen, content, selector, dropdown, collapsed);
        dropdown.dismiss();
        assertEquals(Policy.ASK, PhotoImport.galleryDefault(app));
        assertFalse(screen.isFinishing());
        back.performClick();
        assertTrue(screen.isFinishing());
      }
    }
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h568dp-port-mdpi")
  public void lastRowScrollsAboveTheFloatingButtonOnSmallPhones() throws Exception {
    addBatch(36);
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      View root = home.get().findViewById(android.R.id.content);
      GridView grid = find(root, SearchPanel.class, null).grid;
      View add = root.findViewById(R.id.add_sticker);
      waitFor(() -> grid.getCount() == 36 && grid.getChildCount() > 0);
      Rect fixed = bounds(add);
      // Scroll through the bottom padding even once the last item is visible.
      for (int n = 0; n < 28 && grid.canScrollList(1); n++) {
        grid.scrollListBy(65);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS);
      }
      assertEquals(fixed, bounds(add));
      assertEquals(35, grid.getLastVisiblePosition());
      View last = grid.getChildAt(grid.getChildCount() - 1);
      assertTrue(
          "Last row " + bounds(last) + " vs button " + fixed, bounds(last).bottom <= fixed.top);
      assertTrue(bounds(grid).contains(bounds(last)));
    }
  }

  private void addBatch(int size) throws Exception {
    for (int i = 1; i <= size; i++) {
      Uri uri = addAlbumEntry();
      long id = ContentUris.parseId(uri);
      Files.write(album.file(id).toPath(), png);
      db.getWritableDatabase()
          .execSQL(
              "insert into tagged(id,digest,tags,mime,added) values(?,?,?,?,?)",
              new Object[] {
                id,
                "digest" + id,
                "猫猫 " + (i == 1 ? "抱抱" : "摆手"),
                "image/png",
                System.currentTimeMillis()
              });
    }
  }

  @Test
  public void upgradeKeepsTagsAndRanksOnlyAvailableImages() throws Exception {
    try (android.database.sqlite.SQLiteDatabase old =
        app.openOrCreateDatabase("tags.db", Context.MODE_PRIVATE, null)) {
      old.execSQL(
          "CREATE TABLE tagged (id INTEGER PRIMARY KEY,digest TEXT NOT NULL,tags TEXT NOT NULL,mime"
              + " TEXT NOT NULL)");
      old.execSQL("INSERT INTO tagged VALUES(1,'legacy','老图','image/png')");
      old.setVersion(1);
    }
    Uri first = addAlbumEntry();
    Files.write(album.file(1).toPath(), png);
    addBatch(7);
    List<Sticker> list = db.byUsage();
    assertEquals(8, list.size());
    assertEquals(0, list.get(7).uses);
    assertEquals("老图", list.get(7).tags);
    assertEquals("", list.get(7).description);
    assertEquals(first, list.get(7).uri);
    assertEquals(8, ContentUris.parseId(list.get(0).uri));
    db.recordUse(list.get(7));
    db.recordUse(list.get(7));
    db.recordUse(list.get(6));
    db.close();
    assertEquals(first, db.byUsage().get(0).uri);
    assertEquals(2, db.byUsage().get(0).uses);
    assertEquals("老图", Tags.common(db.byUsage(), true).get(0));
    assertEquals(8, ContentUris.parseId(db.list().get(0).uri));
    album.rows.get(1L).put("is_trashed", 1);
    assertEquals(7, db.byUsage().size());
    assertEquals(2, ContentUris.parseId(db.byUsage().get(0).uri));
  }

  @Test
  public void buttonsChangePagesAndSecondPageSendsOnSlide() throws Exception {
    addBatch(18);
    Sticker favorite = db.list().get(17);
    db.recordUse(favorite);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    focusOverlay(panel);
    StickerGrid grid = panel.grid;
    waitFor(() -> grid.getChildCount() == 9 && thumbnail(grid));
    assertEquals(favorite.uri, ((Sticker) grid.getItemAtPosition(0)).uri);
    find(panel.chips, TextView.class, "猫猫").performClick();
    waitFor(
        () -> grid.pager.isShown() && grid.getChildCount() == 9 && thumbnail(grid.getChildAt(6)));
    assertCentered(panel);
    assertFalse(
        Shadows.shadowOf(service.getSystemService(InputMethodManager.class)).isSoftInputVisible());
    List<Sticker> ordered = db.byUsage();
    TextView prev = find(panel, TextView.class, "上一页");
    TextView next = find(panel, TextView.class, "下一页");
    assertEquals(9, grid.getCount());
    assertFalse(grid.canScrollVertically(1));
    assertFalse(prev.isEnabled());
    assertTrue(next.isEnabled());
    assertTrue(find(panel, TextView.class, "1 / 2").isShown());
    next.performClick();
    waitFor(() -> allLoaded(grid, 9));
    assertFalse(next.isEnabled());
    assertTrue(prev.isEnabled());
    assertTrue(find(panel, TextView.class, "2 / 2").isShown());
    assertFalse(grid.canScrollVertically(1));
    assertFalse(grid.canScrollVertically(-1));
    for (int n = 0; n < 9; n++) {
      assertEquals(
          ordered.get(9 + n).uri.toString(),
          find(grid.getChildAt(n), ImageView.class, null).getTag());
    }
    prev.performClick();
    waitFor(() -> allLoaded(grid, 9));
    assertEquals(favorite.uri.toString(), find(grid, ImageView.class, null).getTag());
    next.performClick();
    waitFor(() -> allLoaded(grid, 9));
    assertNull(org.robolectric.util.ReflectionHelpers.getField(service, "dragSession"));
    ImageView target = find(grid.getChildAt(8), ImageView.class, null);
    slideForSend(panel, target);
    PictureDrag drag = org.robolectric.util.ReflectionHelpers.getField(service, "dragSession");
    assertNotNull(drag);
    Sticker selected = org.robolectric.util.ReflectionHelpers.getField(drag, "item");
    assertEquals(ordered.get(17).uri, selected.uri);
    assertEquals(target.getTag(), selected.uri.toString());
    helper.destroy();
  }

  @Test
  public void acceptedDropPromotesSelectedStickerOnlyOnce() throws Exception {
    addBatch(8);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    focusOverlay(panel);
    waitFor(() -> panel.grid.getChildCount() == 8 && thumbnail(panel.grid.getChildAt(5)));
    ImageView target = find(panel.grid.getChildAt(5), ImageView.class, null);
    slideForSend(panel, target);
    PictureDrag drag = org.robolectric.util.ReflectionHelpers.getField(service, "dragSession");
    assertNotNull(drag);
    Sticker selected = org.robolectric.util.ReflectionHelpers.getField(drag, "item");
    assertEquals(target.getTag(), selected.uri.toString());
    // Simulate duplicate success callbacks from the platform. Only the first can count.
    for (int i = 0; i < 2; i++) {
      org.robolectric.util.ReflectionHelpers.callInstanceMethod(
          drag,
          "finish",
          org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class, true),
          org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, 0));
    }
    app.writes.submit(() -> {}).get(2, TimeUnit.SECONDS);
    assertEquals(
        1, db.list().stream().filter(s -> s.uri.equals(selected.uri)).findFirst().get().uses);
    assertFalse(panel.isAttachedToWindow());
    service.expand();
    SearchPanel next = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    waitFor(() -> next.grid.getChildCount() == 8 && thumbnail(next.grid));
    assertEquals(selected.uri, ((Sticker) next.grid.getItemAtPosition(0)).uri);
    helper.destroy();
  }

  private void resizeOverlay(View window, int height) {
    int width = window.getWidth();
    window.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
    window.layout(0, 0, width, height);
  }

  @Test
  public void inputBeforeAlbumFinishesUsesFullPickerAnchor() throws Exception {
    addBatch(9);
    var gate = new java.util.concurrent.CountDownLatch(1);
    app.reads.submit(() -> gate.await(5, TimeUnit.SECONDS));
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    try {
      focusOverlay(panel);
      assertEquals(0, panel.grid.getCount());
      Rect original = bounds(panel.query);
      touchAt(panel, panel.query, MotionEvent.ACTION_DOWN);
      touchAt(panel, panel.query, MotionEvent.ACTION_UP);
      waitFor(panel.query::hasFocus);
      keyboardInset(panel.getRootView(), 40);
      gate.countDown();
      waitFor(() -> allLoaded(panel.grid, 9));
      assertEquals(original, bounds(panel.query));
      keyboardInset(panel.getRootView(), 0);
      assertEquals(original, bounds(panel.query));
      assertCentered(panel);
    } finally {
      gate.countDown();
      helper.destroy();
    }
  }

  @Test
  public void keyboardShorteningOverlayCannotPushHeaderAboveScreen() throws Exception {
    addBatch(21);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    StickerGrid grid = panel.grid;
    waitFor(() -> allLoaded(grid, 9));
    View window = panel.getRootView();
    int fullHeight = window.getHeight();
    Rect query = bounds(panel.query), tags = bounds(panel.chips), last = bounds(grid.getChildAt(8));
    openResults(panel);
    keyboardInset(window, 43);
    // Reproduce an OEM that also resizes the actual overlay to the area above the IME.
    resizeOverlay(window, fullHeight * 57 / 100);
    assertEquals(query, bounds(panel.query));
    assertEquals(tags, bounds(panel.chips));
    assertTrue(query.top >= bounds(window).top);
    assertTrue(tags.bottom <= bounds(window).bottom);
    assertEquals(last, bounds(grid.getChildAt(8)));
    assertTrue(last.bottom > bounds(window).bottom);
    resizeOverlay(window, fullHeight);
    keyboardInset(window, 0);
    assertCentered(panel);
    assertEquals(query, bounds(panel.query));
    helper.destroy();
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h568dp-port-mdpi")
  public void smallScreenShowsCenteredThreeByThreeAndOneOnNextPage() throws Exception {
    addBatch(10);
    try (FloatingIcon icon = new FloatingIcon()) {
      icon.view.performClick();
      SearchPanel panel = ReflectionHelpers.getField(icon.host, "panel");
      StickerGrid grid = panel.grid;
      waitFor(() -> allLoaded(grid, 9));
      assertCentered(panel);
      Rect window = bounds(panel.getRootView());
      assertTrue(window.contains(bounds(panel)));
      assertEquals(3, grid.getNumColumns());
      for (int i = 0; i < 9; i++) {
        Rect cell = bounds(grid.getChildAt(i));
        assertEquals(bounds(grid.getChildAt(i % 3)).left, cell.left);
        assertEquals(bounds(grid.getChildAt(i / 3 * 3)).top, cell.top);
        assertTrue(bounds(grid).contains(cell));
      }
      Rect pager = bounds(grid.pager);
      assertTrue(pager.top >= bounds(grid.getChildAt(8)).bottom);
      assertEquals(2, grid.getItemIdAtPosition(8));
      find(panel, TextView.class, "下一页").performClick();
      waitFor(() -> allLoaded(grid, 1));
      assertTrue(find(panel, TextView.class, "2 / 2").isShown());
      assertEquals(1, grid.getItemIdAtPosition(0));
      assertEquals(pager, bounds(grid.pager));
      assertCentered(panel);
    }
  }

  @Test
  public void singlePageUsesOnlyOccupiedRowsAndNoFooter() throws Exception {
    addBatch(9);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    StickerGrid grid = panel.grid;
    waitFor(() -> allLoaded(grid, 9));
    List<Sticker> items = db.byUsage();
    int cell = grid.getChildAt(0).getHeight();
    for (int count : new int[] {9, 7, 6, 4, 3, 2, 1, 9}) {
      grid.setItems(items.subList(0, count), true);
      waitFor(() -> allLoaded(grid, count));
      assertCentered(panel);
      assertEquals(View.GONE, grid.pager.getVisibility());
      assertEquals(cell, grid.getChildAt(count - 1).getHeight());
      assertEquals(
          panel.getPaddingBottom(),
          bounds(panel).bottom - bounds(grid.getChildAt(count - 1)).bottom);
    }
    helper.destroy();
  }

  @Test
  public void keyboardKeepsHeaderStillAndResultsFitTheirRows() throws Exception {
    addBatch(16);
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel panel = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    StickerGrid grid = panel.grid;
    waitFor(() -> allLoaded(grid, 9));
    View window = panel.getRootView();
    WindowManager.LayoutParams lp = (WindowManager.LayoutParams) window.getLayoutParams();
    assertEquals(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
        lp.softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
    Rect frame = bounds(panel),
        first = bounds(grid.getChildAt(0)),
        last = bounds(grid.getChildAt(8));
    Rect chips = bounds(panel.chips);
    openResults(panel);
    keyboardInset(window, 40);
    panel.query.setText("猫猫");
    waitFor(() -> grid.pager.isShown() && allLoaded(grid, 9));
    assertEquals(3, grid.getNumColumns());
    assertEquals(first, bounds(grid.getChildAt(0)));
    assertEquals(last, bounds(grid.getChildAt(8)));
    assertEquals(frame, bounds(panel));
    assertEquals(chips, bounds(panel.chips));
    find(panel, TextView.class, "下一页").performClick();
    waitFor(() -> allLoaded(grid, 7));
    long pageStart = grid.getItemIdAtPosition(0);
    Rect buttons = bounds(grid.pager);
    for (int percent : new int[] {48, 54}) {
      keyboardInset(window, percent);
      assertEquals(first, bounds(grid.getChildAt(0)));
      assertEquals(chips, bounds(panel.chips));
      assertEquals(buttons, bounds(grid.pager));
      assertEquals(pageStart, grid.getItemIdAtPosition(0));
      assertEquals("猫猫", panel.query.getText().toString());
      assertTrue(find(panel, TextView.class, "2 / 2").isShown());
    }
    keyboardInset(window, 0);
    assertCentered(panel);
    assertFalse(panel.query.hasFocus());
    assertEquals(pageStart, grid.getItemIdAtPosition(0));
    Rect secondHeader = bounds(panel.query);
    touchAt(panel, panel.query, MotionEvent.ACTION_DOWN);
    touchAt(panel, panel.query, MotionEvent.ACTION_UP);
    waitFor(panel.query::hasFocus);
    keyboardInset(window, 40);
    panel.query.setText("抱抱");
    waitFor(() -> allLoaded(grid, 1));
    assertFalse(grid.pager.isShown());
    assertEquals(secondHeader, bounds(panel.query));
    assertEquals(first.height(), grid.getChildAt(0).getHeight());
    assertEquals(
        panel.getPaddingBottom(), bounds(panel).bottom - bounds(grid.getChildAt(0)).bottom);
    window.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
    window.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
    keyboardInset(window, 0);
    assertTrue(panel.isAttachedToWindow());
    assertFalse(panel.query.hasFocus());
    assertCentered(panel);
    assertEquals(first.height(), grid.getChildAt(0).getHeight());
    panel.query.setText("空结果");
    waitFor(panel.empty::isShown);
    assertTrue(panel.getHeight() < frame.height());
    panel.query.setText("");
    waitFor(() -> allLoaded(grid, 9));
    assertEquals(last, bounds(grid.getChildAt(8)));
    assertEquals(frame, bounds(panel));
    assertNull(org.robolectric.util.ReflectionHelpers.getField(service, "dragSession"));
    helper.destroy();
  }

  @Test
  public void personalPhotos() throws Exception {
    File photos = testPhotos().getCanonicalFile();
    File labels =
        new File(System.getenv().getOrDefault("MEMEO_TEST_LABELS", "../本地资料/测试素材/pocket.json"));
    Assume.assumeTrue(photos.isDirectory() && labels.isFile());
    org.json.JSONArray samples =
        new org.json.JSONObject(
                new String(
                    Files.readAllBytes(labels.toPath()), java.nio.charset.StandardCharsets.UTF_8))
            .getJSONArray("items");
    for (int index = 0; index < samples.length(); index++) {
      org.json.JSONObject sample = samples.getJSONObject(index);
      File photo = new File(photos, sample.getString("file")).getCanonicalFile();
      assertEquals(photos, photo.getParentFile());
      try (InputStream stream = new FileInputStream(photo);
          Incoming incoming = Incoming.read(app, stream)) {
        assertEquals(sample.getString("sha256"), incoming.digest);
        assertTrue(db.save(incoming, sample.getString("tags"), sample.optString("description")));
        long id = index + 1L;
        assertEquals("Pictures/memeo/", album.rows.get(id).getAsString("relative_path"));
        assertArrayEquals(
            Files.readAllBytes(photo.toPath()), Files.readAllBytes(album.file(id).toPath()));
      }
    }
    assertEquals(36, db.list().size());
    assertEquals(15, db.list().stream().filter(s -> s.mime.equals("image/gif")).count());
    for (Sticker sticker : db.list()) {
      if (sticker.mime.equals("image/gif")) {
        checkGifDelivery(
            sticker,
            PictureDrag.clipFor(app, sticker),
            Files.readAllBytes(album.file(ContentUris.parseId(sticker.uri)).toPath()));
      }
    }
    assertEquals(1, Tags.filter(db.list(), "粉发 冒爱心").size());
    assertEquals(1, Tags.filter(db.list(), "蓝发 摸头").size());
    ShadowSettings.setCanDrawOverlays(true);
    var helper = Robolectric.buildService(BubbleService.class).create();
    BubbleService service = helper.get();
    service.onStartCommand(new Intent(), 0, 0);
    service.expand();
    SearchPanel overlay = org.robolectric.util.ReflectionHelpers.getField(service, "panel");
    StickerGrid quick = overlay.grid;
    waitFor(() -> allLoaded(quick, 9));
    assertEquals(9, quick.getCount());
    assertEquals(3, quick.getNumColumns());
    assertCentered(overlay);
    assertTrue(overlay.chips.isShown());
    assertFalse(quick.canScrollVertically(1));
    assertSimple(overlay);
    assertTrue(find(overlay, TextView.class, "1 / 4").isShown());
    screenshot(overlay.getRootView(), "frequent9");
    focusOverlay(overlay);
    View rootWindow = overlay.getRootView();
    StickerPreview card = find(rootWindow, StickerPreview.class, null);
    ImageView large = find(card, ImageView.class, null);
    touchAt(rootWindow, quick.getChildAt(4), MotionEvent.ACTION_DOWN);
    holdForPreview();
    assertTrue(card.isShown());
    waitFor(() -> large.getDrawable() != null && large.getWidth() > 0);
    screenshot(rootWindow, "preview");
    touchAt(rootWindow, quick.getChildAt(1), MotionEvent.ACTION_MOVE);
    assertEquals(((Sticker) quick.getItemAtPosition(1)).uri.toString(), large.getTag());
    assertEquals("image/gif", ((Sticker) quick.getItemAtPosition(1)).mime);
    waitFor(() -> large.getDrawable() instanceof android.graphics.drawable.Animatable);
    android.graphics.drawable.Animatable animation =
        (android.graphics.drawable.Animatable) large.getDrawable();
    assertTrue(animation.isRunning());
    screenshot(rootWindow, "preview-gif");
    touchAt(rootWindow, quick.getChildAt(1), MotionEvent.ACTION_UP);
    assertFalse(animation.isRunning());
    assertFalse(card.isShown());
    assertNull(org.robolectric.util.ReflectionHelpers.getField(service, "dragSession"));
    openResults(overlay);
    assertEquals(9, quick.getCount());
    overlay.query.setText("动图");
    overlay.query.setSelection(overlay.query.length());
    waitFor(() -> allLoaded(quick, 9));
    assertEquals(9, quick.getCount());
    assertEquals(3, quick.getNumColumns());
    assertFalse(quick.canScrollVertically(1));
    TextView next = find(overlay, TextView.class, "下一页");
    TextView previous = find(overlay, TextView.class, "上一页");
    assertTrue(next.isShown() && next.isEnabled());
    assertFalse(previous.isEnabled());
    screenshot(overlay.getRootView(), "pages");
    int[] pos = new int[2];
    next.getLocationOnScreen(pos);
    int pageY = pos[1];
    next.performClick();
    waitFor(() -> allLoaded(quick, 6));
    assertTrue(previous.isEnabled());
    assertFalse(next.isEnabled());
    next.getLocationOnScreen(pos);
    assertEquals(pageY, pos[1]);
    assertEquals(
        Tags.filter(db.byUsage(), "动图").get(9).uri.toString(),
        find(quick, ImageView.class, null).getTag());
    screenshot(overlay.getRootView(), "lastpage");
    overlay.query.setText("静图");
    waitFor(() -> allLoaded(quick, 9));
    assertFalse(previous.isEnabled());
    assertTrue(next.isEnabled());
    assertEquals(
        Tags.filter(db.byUsage(), "静图").get(0).uri.toString(),
        find(quick, ImageView.class, null).getTag());
    overlay.query.setText("粉发 点头");
    assertFalse(next.isShown());
    assertFalse(previous.isShown());
    waitFor(
        () ->
            quick.getFirstVisiblePosition() == 0 && quick.getChildCount() == 1 && thumbnail(quick));
    assertEquals(
        Tags.filter(db.list(), "粉发 点头").get(0).uri.toString(),
        find(quick, ImageView.class, null).getTag());
    overlay.dismissTyping();
    waitFor(() -> !overlay.query.hasFocus());
    assertCentered(overlay);
    screenshot(overlay.getRootView(), "compact-single");
    overlay.query.setText("");
    waitFor(() -> quick.getCount() == 9 && quick.getChildCount() == 9);
    assertFalse(quick.canScrollVertically(1));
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
      assertSimple(root);
      screenshot(root, "home");
      waitFor(
          () ->
              thumbnail(grid.getChildAt(0))
                  && thumbnail(grid.getChildAt(2))
                  && thumbnail(grid.getChildAt(4))
                  && thumbnail(grid.getChildAt(6)));
      beginSelection(grid, 0);
      tapItem(grid, 2);
      tapItem(grid, 4);
      tapItem(grid, 6);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS);
      screenshot(root, "multi");
      root.findViewById(R.id.multi_tags).performClick();
      ((EditText) root.findViewById(R.id.multi_input)).setText("常用");
      waitFor(() -> loadedEditorPhotos(find(root, BatchEditor.class, null)) == 5);
      View effect = root.findViewById(R.id.multi_effect);
      assertTrue(bounds(root).contains(bounds(effect)));
      assertTrue(
          effect.getWidth()
              >= ((TextView) effect)
                  .getPaint()
                  .measureText(((TextView) effect).getText().toString()));
      screenshot(root, "multi-tags");
      root.findViewById(R.id.multi_back).performClick();
      root.findViewById(R.id.multi_notes).performClick();
      ((EditText) root.findViewById(R.id.multi_input)).setText("可可爱爱的日常反应");
      waitFor(() -> loadedEditorPhotos(find(root, BatchEditor.class, null)) == 5);
      screenshot(root, "multi-notes");
      root.findViewById(R.id.multi_back).performClick();
      root.findViewById(R.id.delete_selection).performClick();
      AlertDialog batch = ShadowAlertDialog.getLatestAlertDialog();
      GridView review = batch.findViewById(R.id.delete_preview);
      waitFor(() -> allLoaded(review, 4));
      screenshot(batch.getWindow().getDecorView(), "multi-confirm");
      batch.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !batch.isShowing());
      root.findViewById(R.id.cancel_selection).performClick();
      panel.query.setText("粉发");
      waitFor(
          () ->
              grid.getCount() >= 4
                  && find(grid.getChildAt(3), ImageView.class, null).getDrawable() != null);
      screenshot(root, "search");
      Sticker s = (Sticker) grid.getItemAtPosition(0);
      grid.performItemClick(grid.getChildAt(0), 0, 0);
      waitFor(() -> Shadows.shadowOf(a).peekNextStartedActivity() != null);
      Intent launched = Shadows.shadowOf(a).getNextStartedActivity();
      assertEquals(SaveActivity.class.getName(), launched.getComponent().getClassName());
      assertEquals(s.uri, launched.getData());
      try (var edit =
          Robolectric.buildActivity(SaveActivity.class, SaveActivity.editIntent(a, s))
              .setup()
              .visible()) {
        View editRoot = edit.get().findViewById(android.R.id.content);
        waitFor(
            () ->
                find(editRoot, TextView.class, "保存").isEnabled()
                    && find(editRoot, ImageView.class, null).getDrawable() != null);
        EditText note = edit.get().findViewById(R.id.sticker_description);
        note.setText("粉头发的女孩举起双手，眼睛里冒出爱心");
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS);
        screenshot(editRoot, "edit");
        editRoot.findViewById(R.id.delete_sticker).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        ImageView picture = dialog.findViewById(R.id.delete_preview);
        waitFor(() -> picture.getDrawable() != null && picture.getWidth() > 0);
        screenshot(dialog.getWindow().getDecorView(), "delete-confirm");
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      }
    }
  }

  private PopupWindow languageMenu(SettingsActivity activity) throws Exception {
    View button = activity.findViewById(R.id.language_dropdown);
    waitFor(() -> button.getWidth() > 0);
    button.performClick();
    PopupWindow popup = ReflectionHelpers.getField(activity, "dropdown");
    waitFor(() -> popup.isShowing() && popup.getContentView().getHeight() > 0);
    return popup;
  }

  @Test
  public void languagePickerPersistsUsingAndroidAndRestoresSystem() throws Exception {
    PhotoImport.setGalleryDefault(app, Policy.COPY);
    db.edit(savedSticker(), "猫猫 タグ cat", "偷看 • ちら見 • peeking");
    Sticker saved = db.list().get(0);
    for (AppLanguage option :
        new AppLanguage[] {
          AppLanguage.EN, AppLanguage.HANT, AppLanguage.JA, AppLanguage.HANS, AppLanguage.SYSTEM
        }) {
      try (var page = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
        SettingsActivity a = page.get();
        PopupWindow popup = languageMenu(a);
        View choices = popup.getContentView();
        for (AppLanguage entry : AppLanguage.values()) {
          TextView item = choices.findViewById(entry.id);
          assertEquals(entry.label(a), item.getText().toString());
          assertEquals(entry == AppLanguage.selected(a), item.isSelected());
        }
        if (option == AppLanguage.EN) {
          View screen = a.findViewById(android.R.id.content);
          Bitmap full =
              Bitmap.createBitmap(screen.getWidth(), screen.getHeight(), Bitmap.Config.ARGB_8888);
          Canvas canvas = new Canvas(full);
          screen.draw(canvas);
          Rect anchor = bounds(a.findViewById(R.id.language_dropdown));
          canvas.translate(
              anchor.right - bounds(screen).left - choices.getWidth(),
              anchor.bottom - bounds(screen).top + a.ui.dp(6));
          Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
          surface.setColor(Color.WHITE);
          surface.setShadowLayer(a.ui.dp(11), 0, a.ui.dp(4), 0x30222039);
          canvas.drawRoundRect(
              0, 0, choices.getWidth(), choices.getHeight(), a.ui.dp(18), a.ui.dp(18), surface);
          choices.draw(canvas);
          savePreview(full, "language-menu");
        }
        choices.findViewById(option.id).performClick();
        assertFalse(popup.isShowing());
        assertEquals(option, AppLanguage.selected(a));
        assertEquals(
            option.tag,
            a.getSystemService(LocaleManager.class).getApplicationLocales().toLanguageTags());
      }
    }
    assertEquals(Policy.COPY, PhotoImport.galleryDefault(app));
    assertEquals(saved.description, db.list().get(0).description);
    assertEquals(saved.tags, db.list().get(0).tags);
  }

  @Test
  public void languageMigratesOldChoiceWithoutOverwritingSystemPreference() {
    SharedPreferences legacy = AppLanguage.legacyPrefs(app);
    legacy.edit().putString("language_tag", "ja").apply();
    AppLanguage.migrate(app);
    assertEquals(AppLanguage.JA, AppLanguage.selected(app));
    assertFalse(legacy.contains("language_tag"));
    AppLanguage.HANT.apply(app);
    legacy.edit().putString("language_tag", "en").apply();
    AppLanguage.migrate(app);
    assertEquals(AppLanguage.HANT, AppLanguage.selected(app));
    AppLanguage.SYSTEM.apply(app);
    assertEquals(AppLanguage.SYSTEM, AppLanguage.selected(app));
  }

  @Test
  public void languageRefreshesExistingBubbleOnSystemChange() throws Exception {
    try (FloatingIcon icon = new FloatingIcon()) {
      assertEquals("搜索表情", icon.view.getContentDescription().toString());
      icon.host.expand();
      RuntimeEnvironment.setQualifiers("ja-rJP-w393dp-h850dp-xhdpi");
      icon.host.onConfigurationChanged(app.getResources().getConfiguration());
      assertNull(ReflectionHelpers.getField(icon.host, "panel"));
      assertEquals("画像を検索", icon.view.getContentDescription().toString());
      Notification updated = Shadows.shadowOf((Service) icon.host).getLastForegroundNotification();
      assertEquals("フローティング検索をオフ", updated.actions[0].title.toString());
      icon.host.expand();
      SearchPanel panel = ReflectionHelpers.getField(icon.host, "panel");
      assertEquals("タグや説明を検索", panel.query.getHint().toString());
    } finally {
      RuntimeEnvironment.setQualifiers("zh-rCN-w393dp-h850dp-xhdpi");
    }
  }

  @Test
  public void languageResourceFallbackAndLegacyWrappers() {
    assertEquals("设置", AppLanguage.HANS.wrap(app).getString(R.string.settings));
    assertEquals("繁體中文", AppLanguage.from(Locale.forLanguageTag("zh-HK")).label(app));
    assertEquals("從相簿匯入", AppLanguage.HANT.wrap(app).getString(R.string.import_title));
    assertEquals("Gallery imports", AppLanguage.EN.wrap(app).getString(R.string.import_settings));
    assertEquals("取り込み方法", AppLanguage.JA.wrap(app).getString(R.string.import_settings));
    assertEquals("设置", AppLanguage.SYSTEM.wrap(app).getString(R.string.settings));
    assertEquals(AppLanguage.HANS, AppLanguage.from(Locale.forLanguageTag("zh-SG")));
    assertEquals(AppLanguage.HANT, AppLanguage.from(Locale.forLanguageTag("zh-MO")));
    assertEquals(AppLanguage.HANS, AppLanguage.from(Locale.forLanguageTag("zh-Hans-HK")));
    assertEquals(AppLanguage.JA, AppLanguage.from(Locale.JAPAN));
    assertEquals(AppLanguage.EN, AppLanguage.from(Locale.UK));
  }

  @Test
  @Config(qualifiers = "de-rDE-w360dp-h740dp-xhdpi")
  public void languageFallsBackToEnglish() {
    assertEquals("Gallery imports", app.getString(R.string.import_settings));
    assertEquals("Cancel", app.getString(R.string.cancel));
    assertEquals("Save to Memeo", app.getString(R.string.save_to_app));
  }

  @Test
  @Config(qualifiers = "en-rUS-w320dp-h568dp-port-mdpi")
  public void languageEnglishCompact() throws Exception {
    checkTranslatedPages(
        "en-small",
        "Settings",
        "Language",
        "Save",
        "Tags or description",
        "Memeo · Floating search is on",
        "Copy");
  }

  @Test
  @Config(qualifiers = "en-rUS-w393dp-h850dp-xhdpi")
  public void languageEnglish() throws Exception {
    checkTranslatedPages(
        "en",
        "Settings",
        "Language",
        "Save",
        "Tags or description",
        "Memeo · Floating search is on",
        "Copy");
  }

  @Test
  @Config(qualifiers = "zh-rTW-w393dp-h850dp-xhdpi")
  public void languageTraditionalChinese() throws Exception {
    checkTranslatedPages("hant", "設定", "語言", "儲存", "搜尋標籤或描述", "Memeo · 懸浮球已開啟", "複製");
  }

  @Test
  @Config(qualifiers = "ja-rJP-w393dp-h850dp-xhdpi")
  public void languageJapanese() throws Exception {
    checkTranslatedPages("ja", "設定", "言語", "保存", "タグや説明を検索", "Memeo · フローティング検索がオンです", "コピー");
  }

  private void checkTranslatedPages(
      String name,
      String setting,
      String language,
      String save,
      String search,
      String notification,
      String copy)
      throws Exception {
    try (var page = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = page.get();
      View root = a.findViewById(android.R.id.content);
      waitFor(() -> root.getWidth() > 0);
      assertNotNull(find(root, TextView.class, setting));
      assertNotNull(find(root, TextView.class, language));
      screenshot(root, "settings-" + name);
      assertEquals(1, ((TextView) a.findViewById(R.id.language_dropdown)).getLineCount());
      assertEquals(1, ((TextView) a.findViewById(R.id.import_dropdown)).getLineCount());
    }
    Uri source = localPhoto("DCIM/Camera/");
    try (var page = openPhoto(source, app.getPackageName())) {
      SaveActivity a = page.get();
      waitFor(
          () ->
              ShadowDialog.getLatestDialog() != null && ShadowDialog.getLatestDialog().isShowing());
      Dialog dialog = ShadowDialog.getLatestDialog();
      View content = dialog.getWindow().getDecorView();
      waitFor(() -> content.getWidth() > 0);
      assertNotNull(find(content, TextView.class, copy));
      screenshot(content, "import-" + name);
      dialog.findViewById(R.id.import_confirm).performClick();
      View root = a.findViewById(android.R.id.content);
      TextView action = a.findViewById(R.id.import_save);
      assertEquals(save, action.getText().toString());
      waitFor(() -> action.isEnabled() && root.getWidth() > 0);
      screenshot(root, "save-" + name);
      ((EditText) a.findViewById(R.id.sticker_tags)).setText("猫猫 タグ cat");
      action.performClick();
      waitFor(a::isFinishing);
    }
    assertEquals("猫猫 タグ cat", db.list().get(0).tags);
    try (FloatingIcon icon = new FloatingIcon();
        var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      View root = home.get().findViewById(android.R.id.content);
      SearchPanel gallery = find(root, SearchPanel.class, null);
      waitFor(() -> gallery.grid.getCount() == 1 && root.getWidth() > 0);
      assertEquals(search, gallery.query.getHint().toString());
      Notification n = Shadows.shadowOf((Service) icon.host).getLastForegroundNotification();
      assertEquals(notification, n.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
      screenshot(root, "home-" + name);
      icon.host.expand();
      SearchPanel panel = ReflectionHelpers.getField(icon.host, "panel");
      waitFor(() -> panel != null && panel.getWidth() > 0 && panel.grid.getCount() == 1);
      assertEquals(search, panel.query.getHint().toString());
      screenshot(panel, "panel-" + name);
      assertTrue(
          panel.query.getPaint().measureText(search)
              <= panel.query.getWidth()
                  - panel.query.getCompoundPaddingStart()
                  - panel.query.getCompoundPaddingEnd()
                  + 1);
      home.get().confirmDelete(db.list().get(0), () -> fail("Preview must not delete"));
      AlertDialog deletion = ShadowAlertDialog.getLatestAlertDialog();
      assertEquals(
          app.getString(R.string.confirm_delete),
          deletion.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
      waitFor(() -> deletion.getWindow().getDecorView().getWidth() > 0);
      screenshot(deletion.getWindow().getDecorView(), "delete-" + name);
      deletion.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !deletion.isShowing());
      assertEquals(1, db.list().size());
    }
  }

  @Test
  public void sharingAndUsingTheFloatingPanelNeverCheckForUpdates() throws Exception {
    new AutoUpdates(app).setEnabled(true);
    app.newUpdateClient =
        () -> {
          throw new AssertionError("Only the home page may auto-check");
        };
    try (var share = openPhoto(localPhoto("DCIM/Camera/"), "com.tencent.mm")) {
      waitFor(() -> share.get().findViewById(R.id.import_save) != null);
    }
    try (FloatingIcon icon = new FloatingIcon()) {
      icon.host.expand();
      assertNotNull(ReflectionHelpers.getField(icon.host, "panel"));
    }
    assertTrue(new AutoUpdates(app).reserve(System.currentTimeMillis()));
  }

  @Test
  public void ocrOnlineChoiceNeverNavigatesUntilTappedAndSettingsSurviveSwitching()
      throws Exception {
    app.ocr = OnlineOcrTest.testSettings(app);
    app.newOcrClient =
        () -> {
          throw new AssertionError("Saving must never contact the API");
        };
    try (var settings = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity page = settings.get();
      View link = page.findViewById(R.id.api_settings);
      assertFalse(link.isShown());
      selectOcr(page, R.id.ocr_online);
      assertNull(Shadows.shadowOf(page).getNextStartedActivity());
      waitFor(() -> link.isShown() && link.getWidth() > 0);
      assertEquals("尚未配置", ((TextView) page.findViewById(R.id.api_summary)).getText().toString());
      screenshot(page.findViewById(android.R.id.content), "ocr-online");
      link.performClick();
      Intent editor = Shadows.shadowOf(page).getNextStartedActivity();
      assertEquals(ApiActivity.class.getName(), editor.getComponent().getClassName());
      assertFalse(app.getPackageManager().getActivityInfo(editor.getComponent(), 0).exported);
      settings.pause().stop();
      try (var api = Robolectric.buildActivity(ApiActivity.class, editor).setup().visible()) {
        ApiActivity a = api.get();
        EditText url = a.findViewById(R.id.api_address),
            key = a.findViewById(R.id.api_key),
            model = a.findViewById(R.id.api_model);
        waitFor(() -> url.getWidth() > 0);
        screenshot(a.findViewById(android.R.id.content), "ocr-api");
        assertFalse(key.isSaveEnabled());
        assertNotNull(key.getTransformationMethod());
        url.setText(OnlineOcrTest.SERVICE);
        key.setText(OnlineOcrTest.KEY);
        model.setText("vision-mini");
        a.findViewById(R.id.api_save).performClick();
        waitFor(a::isFinishing);
      }
      settings.restart().resume();
      assertEquals(
          "vision-mini", ((TextView) page.findViewById(R.id.api_summary)).getText().toString());
      selectOcr(page, R.id.ocr_offline);
      assertFalse(link.isShown());
      selectOcr(page, R.id.ocr_off);
      assertFalse(link.isShown());
      selectOcr(page, R.id.ocr_online);
      assertTrue(link.isShown());
      assertEquals(OnlineOcrTest.KEY, app.ocr.keyFor(OnlineOcrTest.END));
      try (var api = Robolectric.buildActivity(ApiActivity.class).setup().visible()) {
        assertEquals(0, ((EditText) api.get().findViewById(R.id.api_key)).length());
        assertEquals(
            "vision-mini",
            ((EditText) api.get().findViewById(R.id.api_model)).getText().toString());
      }
    }
  }

  @Test
  public void importBatchTagsAreIndependentOfInclusionAndEditableAfterRotation() throws Exception {
    List<Uri> photos = new ArrayList<>();
    for (int i = 0; i < 8; i++) photos.add(localPhoto("DCIM/Import/"));
    app.newTextReader = () -> file -> "新图";
    try (var c = openBatch(photos, "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      fillPhoto(a);
      a.findViewById(R.id.batch_add).performClick();
      LinearLayout top = a.findViewById(R.id.batch_preview);
      ((LinearLayout) top.getChildAt(0)).getChildAt(0).performClick();
      a.findViewById(R.id.batch_count).performClick();
      Dialog album = ShadowDialog.getLatestDialog();
      GridView cells = album.findViewById(R.id.batch_all);
      waitFor(() -> cells.getChildCount() >= 2);
      cells.performItemClick(cells.getChildAt(1), 1, 1);
      album.findViewById(R.id.batch_group_add).performClick();
      AlertDialog tag = ShadowAlertDialog.getLatestAlertDialog();
      ((EditText) tag.findViewById(R.id.batch_group_input)).setText("分组");
      tag.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> !tag.isShowing());
      album.findViewById(R.id.batch_done).performClick();
      waitFor(() -> !album.isShowing());
      c.recreate();
      SaveActivity b = c.get();
      waitFor(() -> b.findViewById(R.id.ocr_results).isShown());
      TextView chip = find(b.findViewById(android.R.id.content), TextView.class, "分组 · 2 张");
      assertNotNull(chip);
      chip.performClick();
      Dialog change = ShadowDialog.getLatestDialog();
      GridView second = change.findViewById(R.id.batch_all);
      waitFor(() -> second.getChildCount() >= 3);
      second.performItemClick(second.getChildAt(2), 2, 2);
      change.findViewById(R.id.batch_done).performClick();
      waitFor(() -> !change.isShowing());
      b.findViewById(R.id.import_save).performClick();
      waitFor(b::isFinishing);
      assertEquals(8, db.list().size());
      assertEquals(8, Tags.filter(db.list(), "猫猫 开心 新图").size());
      assertEquals(3, Tags.filter(db.list(), "分组").size());
    }
  }

  @Test
  public void importBatchFillOnlyTheMissingImagesThenSaveAll() throws Exception {
    var read = new java.util.concurrent.atomic.AtomicInteger();
    app.newTextReader = () -> file -> read.incrementAndGet() == 2 ? "" : "已有文字";
    try (var c =
        openBatch(
            Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/"), localPhoto("DCIM/C/")),
            "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
      a.findViewById(R.id.import_save).performClick();
      AlertDialog prompt = ShadowAlertDialog.getLatestAlertDialog();
      prompt.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> !prompt.isShowing());
      Dialog missing = ShadowDialog.getLatestDialog();
      assertEquals(1, ((ListView) missing.findViewById(R.id.ocr_results_list)).getCount());
      missing.findViewById(R.id.batch_fill_tags).performClick();
      AlertDialog tags = ShadowAlertDialog.getLatestAlertDialog();
      ((EditText) tags.findViewById(R.id.batch_group_input)).setText("补充");
      tags.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> !tags.isShowing() && !missing.isShowing());
      assertTrue(db.list().isEmpty());
      a.findViewById(R.id.import_save).performClick();
      waitFor(a::isFinishing);
      assertEquals(3, db.list().size());
      assertEquals(2, Tags.filter(db.list(), "已有文字").size());
      assertEquals(1, Tags.filter(db.list(), "补充").size());
      assertEquals(3, read.get());
    }
  }

  @Test
  public void importBatchPartialConsentNeverRequestsOrMovesUntaggedOriginals() throws Exception {
    Uri first = localPhoto("DCIM/A/"), second = localPhoto("DCIM/B/");
    PhotoImport.setGalleryDefault(app, Policy.MOVE);
    album.denyMove = album.enableWritePrompt = true;
    app.ocr.setMode(OcrSettings.Mode.OFF);
    try (var c = openBatch(Arrays.asList(first, second), app.getPackageName())) {
      SaveActivity a = c.get();
      waitFor(() -> a.findViewById(R.id.import_save).isEnabled());
      a.findViewById(R.id.import_save).performClick();
      AlertDialog empty = ShadowAlertDialog.getLatestAlertDialog();
      assertFalse(empty.getButton(AlertDialog.BUTTON_NEUTRAL).isShown());
      empty.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !empty.isShowing());
      LinearLayout preview = a.findViewById(R.id.batch_preview);
      ((LinearLayout) preview.getChildAt(0)).getChildAt(2).performClick();
      fillPhoto(a).performClick();
      AlertDialog partial = ShadowAlertDialog.getLatestAlertDialog();
      assertEquals("仅保存 1 张", partial.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
      partial.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
      waitFor(() -> Shadows.shadowOf(a).getLastIntentSenderRequest() != null);
      assertEquals(1, album.requestedItems.getItemCount());
      assertEquals(second, album.requestedItems.getItemAt(0).getUri());
      album.denyMove = false;
      a.onActivityResult(
          Shadows.shadowOf(a).getLastIntentSenderRequest().requestCode, Activity.RESULT_OK, null);
      waitFor(a::isFinishing);
      assertEquals(1, db.list().size());
      assertEquals(1, album.moves);
      assertEquals("DCIM/A/", album.rows.get(1L).getAsString("relative_path"));
    }
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
  public void ocrBatchConsentRequiresPositiveButtonAndCanBeRestored() throws Exception {
    configureOnline();
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data) {
                calls.incrementAndGet();
                return "在线";
              }
            };
    var photos = Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/"));
    for (int n = 0; n < 4; n++) {
      try (var c = openBatch(photos, "com.tencent.mobileqq")) {
        SaveActivity a = c.get();
        if (n < 3) {
          waitFor(
              () ->
                  ShadowAlertDialog.getLatestAlertDialog() != null
                      && ShadowAlertDialog.getLatestAlertDialog().isShowing());
          AlertDialog cost = ShadowAlertDialog.getLatestAlertDialog();
          assertEquals(0, calls.get());
          CheckBox auto = cost.findViewById(R.id.batch_auto);
          assertNotNull(auto);
          assertFalse(auto.isChecked());
          auto.performClick();
          if (n == 2) {
            waitFor(() -> auto.getHeight() > 0);
            screenshot(cost.getWindow().getDecorView(), "batch-online-confirm");
          }
          if (n == 0) cost.cancel();
          else
            cost.getButton(n == 1 ? AlertDialog.BUTTON_NEGATIVE : AlertDialog.BUTTON_POSITIVE)
                .performClick();
          waitFor(() -> !cost.isShowing());
        }
        waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
        assertEquals(n >= 2, app.ocr.automaticBatch());
        assertEquals(n >= 2 ? (n - 1) * 2 : 0, calls.get());
      }
    }
    try (var api = Robolectric.buildActivity(ApiActivity.class).setup().visible()) {
      View restore = api.get().findViewById(R.id.batch_restore_prompt);
      assertTrue(restore.isShown());
      restore.performClick();
      assertFalse(app.ocr.automaticBatch());
    }
  }

  @Test
  public void ocrBatchSwitchingModesDoesNotResubmitAndKeepsManualEdits() throws Exception {
    configureOnline();
    app.ocr.setAutomaticBatch(true);
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data) {
                calls.incrementAndGet();
                return "在线";
              }
            };
    app.newTextReader = () -> file -> "离线";
    try (var c =
        openBatch(
            Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/")), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
      assertEquals(2, calls.get());
      a.findViewById(R.id.ocr_results).performClick();
      Dialog list = ShadowDialog.getLatestDialog();
      ListView rows = list.findViewById(R.id.ocr_results_list);
      waitFor(() -> rows.getChildCount() == 2);
      rows.performItemClick(rows.getChildAt(0), 0, 0);
      Dialog edit = ShadowDialog.getLatestDialog();
      EditText note = edit.findViewById(R.id.ocr_edit);
      note.setText("纠正");
      edit.findViewById(R.id.batch_reset_text).performClick();
      assertEquals("在线", note.getText().toString());
      note.setText("手动！");
      edit.dismiss();
      list.dismiss();
      waitFor(() -> !list.isShowing());
      for (int i : new int[] {0, 1}) {
        a.findViewById(R.id.batch_mode).performClick();
        AlertDialog picker = ShadowAlertDialog.getLatestAlertDialog();
        ListView choices = picker.getListView();
        choices.performItemClick(choices.getChildAt(i), i, i);
        waitFor(() -> !picker.isShowing() && a.findViewById(R.id.ocr_results).isShown());
      }
      a.findViewById(R.id.import_save).performClick();
      waitFor(a::isFinishing);
      assertEquals(2, calls.get());
      assertEquals(1, Tags.filter(db.list(), "手动！").size());
      assertEquals(1, Tags.filter(db.list(), "在线").size());
    }
  }

  @Test
  public void importBatchSaveDuringRecognitionWithNoTagsCanReturnToFillMissing() throws Exception {
    var gate = new java.util.concurrent.CountDownLatch(1);
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newTextReader =
        () ->
            file -> {
              gate.await(6, TimeUnit.SECONDS);
              return calls.incrementAndGet() == 2 ? "" : "成功";
            };
    try (var c =
        openBatch(
            Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/")), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      waitFor(() -> a.findViewById(R.id.ocr_spinner).isShown());
      a.findViewById(R.id.import_save).performClick();
      assertFalse(a.findViewById(R.id.import_save).isEnabled());
      gate.countDown();
      waitFor(
          () ->
              ShadowAlertDialog.getLatestAlertDialog() != null
                  && ShadowAlertDialog.getLatestAlertDialog().isShowing());
      AlertDialog prompt = ShadowAlertDialog.getLatestAlertDialog();
      assertEquals("仅保存 1 张", prompt.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
      prompt.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
      waitFor(() -> !prompt.isShowing());
      assertTrue(a.findViewById(R.id.batch_count).isEnabled());
      assertTrue(db.list().isEmpty());
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
      assertEquals(2, db.list().size());
      assertEquals(2, calls.get());
    } finally {
      gate.countDown();
    }
  }

  private org.robolectric.android.controller.ActivityController<SaveActivity> editSaved(
      Sticker item) throws Exception {
    var c =
        Robolectric.buildActivity(SaveActivity.class, SaveActivity.editIntent(app, item))
            .setup()
            .visible();
    waitFor(() -> c.get().findViewById(R.id.import_save).isEnabled());
    return c;
  }

  @Test
  public void retrySavedFillsBlankDraftWithUndoAndOnlyCommitsOnSave() throws Exception {
    Sticker item = registerExisting("猫猫");
    db.edit(item, item.tags, "");
    app.newTextReader = () -> file -> "贴贴～";
    try (var c = editSaved(item)) {
      SaveActivity a = c.get();
      EditText note = a.findViewById(R.id.sticker_description);
      View retry = a.findViewById(R.id.ocr_retry);
      assertEquals(0, note.length());
      retry.performClick();
      waitFor(() -> "贴贴".contentEquals(note.getText()));
      assertFalse(a.findViewById(R.id.ocr_candidate).isShown());
      assertTrue(a.findViewById(R.id.ocr_undo).isShown());
      assertEquals("", db.list().get(0).description);
      a.findViewById(R.id.ocr_undo).performClick();
      assertEquals(0, note.length());
      note.setText("　 \n");
      retry.performClick();
      waitFor(() -> "贴贴".contentEquals(note.getText()));
      assertFalse(a.findViewById(R.id.ocr_apply).isShown());
      a.findViewById(R.id.import_save).performClick();
      waitFor(a::isFinishing);
    }
    Sticker updated = db.list().get(0);
    assertEquals("贴贴", updated.description);
    assertEquals(item.tags, updated.tags);
    assertEquals(1, updated.uses);
  }

  @Test
  public void retryBatchFillsOnlyTheBlankPhotoAndKeepsItAcrossNavigation() throws Exception {
    app.ocr.setMode(OcrSettings.Mode.OFF);
    app.newTextReader = () -> file -> "好耶！";
    try (var c =
        openBatch(
            Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/")), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
      a.findViewById(R.id.ocr_results).performClick();
      Dialog list = ShadowDialog.getLatestDialog();
      ListView rows = list.findViewById(R.id.ocr_results_list);
      waitFor(() -> rows.getChildCount() == 2);
      rows.performItemClick(rows.getChildAt(0), 0, 0);
      Dialog page = ShadowDialog.getLatestDialog();
      EditText field = page.findViewById(R.id.ocr_edit);
      page.findViewById(R.id.ocr_retry).performClick();
      waitFor(() -> "好耶".contentEquals(field.getText()));
      assertFalse(page.findViewById(R.id.ocr_apply).isShown());
      page.findViewById(R.id.batch_next).performClick();
      assertEquals(0, field.length());
      field.setText("手写！");
      page.findViewById(R.id.batch_prev).performClick();
      assertEquals("好耶", field.getText().toString());
      assertTrue(page.findViewById(R.id.ocr_undo).isShown());
      page.dismiss();
      list.dismiss();
      waitFor(() -> !list.isShowing());
      a.findViewById(R.id.import_save).performClick();
      waitFor(a::isFinishing);
      assertEquals(2, db.list().size());
      assertEquals(1, Tags.filter(db.list(), "好耶").size());
      assertEquals(1, Tags.filter(db.list(), "手写！").size());
    }
  }

  @Test
  public void retrySavedOnlyReplacesTheDraftAfterConfirmationAndCanUndoAcrossRotation()
      throws Exception {
    Sticker item = registerExisting("大肥鱼 可爱 鲸鱼");
    app.ocr.setMode(OcrSettings.Mode.OFF);
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    var gate = new java.util.concurrent.CountDownLatch(1);
    app.newTextReader =
        () ->
            file -> {
              calls.incrementAndGet();
              gate.await(7, TimeUnit.SECONDS);
              return "一鸣鲸人！～";
            };
    app.newOcrClient =
        () -> {
          throw new AssertionError("Offline only");
        };
    try (var c = editSaved(item)) {
      SaveActivity a = c.get();
      assertEquals(0, calls.get());
      EditText note = a.findViewById(R.id.sticker_description);
      note.setText("一鸣惊人");
      View retry = a.findViewById(R.id.ocr_retry);
      waitFor(() -> retry.getWidth() > 0);
      screenshot(a.findViewById(android.R.id.content), "retry-saved");
      note.setText(""); // Start empty, then type while the reader is busy.
      retry.performClick();
      waitFor(() -> calls.get() == 1 && a.findViewById(R.id.ocr_retry_spinner).isShown());
      note.setText("我刚输入的文字！");
      gate.countDown();
      waitFor(() -> a.findViewById(R.id.ocr_candidate).isShown());
      assertEquals("我刚输入的文字！", note.getText().toString());
      assertEquals("一鸣鲸人", ((TextView) a.findViewById(R.id.ocr_candidate)).getText().toString());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
      screenshot(a.findViewById(android.R.id.content), "retry-compare");
      a.findViewById(R.id.ocr_apply).performClick();
      assertEquals("一鸣鲸人", note.getText().toString());
      assertEquals("保留描述", db.list().get(0).description);
      c.recreate();
      SaveActivity b = c.get();
      waitFor(() -> b.findViewById(R.id.import_save).isEnabled());
      EditText restored = b.findViewById(R.id.sticker_description);
      assertEquals("一鸣鲸人", restored.getText().toString());
      assertTrue(b.findViewById(R.id.ocr_undo).isShown());
      b.findViewById(R.id.ocr_undo).performClick();
      assertEquals("我刚输入的文字！", restored.getText().toString());
      b.findViewById(R.id.ocr_retry).performClick();
      waitFor(() -> b.findViewById(R.id.ocr_apply).isShown());
      b.findViewById(R.id.ocr_apply).performClick();
      b.findViewById(R.id.import_save).performClick();
      waitFor(b::isFinishing);
      assertEquals(2, calls.get());
    } finally {
      gate.countDown();
    }
    Sticker saved = db.byUsage().get(0);
    assertEquals("一鸣鲸人", saved.description);
    assertEquals(item.tags, saved.tags);
    assertEquals(item.uri, saved.uri);
    assertEquals(item.digest, saved.digest);
    assertEquals(1, saved.uses);
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
  public void retrySavedOnlyOneOnlineCallPerClickAndNoReplacementOnErrorOrKeep() throws Exception {
    configureOnline();
    Sticker item = registerExisting("原标签");
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] frame)
                  throws IOException {
                assertEquals(OnlineOcrTest.SERVICE, url);
                assertEquals("vision", model);
                assertEquals("image/jpeg", mime);
                return switch (calls.incrementAndGet()) {
                  case 1 -> "保留描述。";
                  case 2 -> "？！❤️";
                  case 3 -> throw new IOException();
                  default -> "新描述";
                };
              }
            };
    app.newTextReader =
        () -> {
          throw new AssertionError("No second attempt");
        };
    try (var c = editSaved(item)) {
      SaveActivity a = c.get();
      View button = a.findViewById(R.id.ocr_retry);
      TextView status = a.findViewById(R.id.ocr_retry_status);
      assertEquals(0, calls.get());
      assertEquals(a.getString(R.string.ocr_retry_online), status.getText().toString());
      EditText note = a.findViewById(R.id.sticker_description);
      for (int code :
          new int[] {
            R.string.ocr_retry_same, R.string.ocr_retry_empty, R.string.ocr_retry_failed
          }) {
        button.performClick();
        waitFor(() -> a.getString(code).contentEquals(status.getText()));
        assertFalse(a.findViewById(R.id.ocr_apply).isShown());
        assertEquals("保留描述", note.getText().toString());
      }
      button.performClick();
      waitFor(() -> a.findViewById(R.id.ocr_keep).isShown());
      note.setText("新描述");
      note.setText("保留描述");
      assertFalse(a.findViewById(R.id.ocr_apply).isShown());
      button.performClick();
      waitFor(() -> a.findViewById(R.id.ocr_keep).isShown());
      a.findViewById(R.id.ocr_keep).performClick();
      assertEquals("保留描述", note.getText().toString());
      button.performClick();
      waitFor(() -> a.findViewById(R.id.ocr_apply).isShown());
      a.findViewById(R.id.import_save).performClick();
      AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
      assertTrue(d.isShowing());
      d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(a::isFinishing);
      assertEquals(6, calls.get());
    }
    assertEquals("保留描述", db.list().get(0).description);
  }

  @Test
  public void retryBatchUsesOnlyCurrentPhotoAndHonorsOfflineChoice() throws Exception {
    configureOnline();
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () -> {
          throw new AssertionError("No batch consent");
        };
    app.newTextReader = () -> file -> "描述" + calls.incrementAndGet();
    try (var c =
        openBatch(
            Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/")), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      waitFor(
          () ->
              ShadowAlertDialog.getLatestAlertDialog() != null
                  && ShadowAlertDialog.getLatestAlertDialog().isShowing());
      ShadowAlertDialog.getLatestAlertDialog()
          .getButton(AlertDialog.BUTTON_NEGATIVE)
          .performClick();
      waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
      a.findViewById(R.id.ocr_results).performClick();
      Dialog list = ShadowDialog.getLatestDialog();
      ListView rows = list.findViewById(R.id.ocr_results_list);
      waitFor(() -> rows.getChildCount() == 2);
      rows.performItemClick(rows.getChildAt(0), 0, 0);
      Dialog d = ShadowDialog.getLatestDialog();
      EditText input = d.findViewById(R.id.ocr_edit);
      assertEquals("描述1", input.getText().toString());
      d.findViewById(R.id.ocr_retry).performClick();
      waitFor(() -> d.findViewById(R.id.ocr_apply).isShown());
      assertEquals("描述1", input.getText().toString());
      d.findViewById(R.id.batch_next).performClick();
      assertFalse(d.findViewById(R.id.ocr_apply).isShown());
      assertEquals("描述2", input.getText().toString());
      d.findViewById(R.id.batch_prev).performClick();
      assertTrue(d.findViewById(R.id.ocr_apply).isShown());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
      screenshot(d.getWindow().getDecorView(), "retry-batch");
      d.findViewById(R.id.ocr_apply).performClick();
      assertEquals("描述3", input.getText().toString());
      d.findViewById(R.id.batch_next).performClick();
      d.findViewById(R.id.batch_prev).performClick();
      d.findViewById(R.id.ocr_undo).performClick();
      assertEquals("描述1", input.getText().toString());
      d.findViewById(R.id.ocr_retry).performClick();
      waitFor(() -> d.findViewById(R.id.ocr_apply).isShown());
      d.findViewById(R.id.ocr_apply).performClick();
      d.dismiss();
      list.dismiss();
      waitFor(() -> !list.isShowing());
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
    }
    assertEquals(4, calls.get());
    assertEquals(1, Tags.filter(db.list(), "猫猫 描述4").size());
    assertEquals(1, Tags.filter(db.list(), "开心 描述2").size());
  }

  @Test
  public void retryCancelledOrLateResponseNeverMutatesAnotherPhoto() throws Exception {
    var gate = new java.util.concurrent.CountDownLatch(1);
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    var released = new java.util.concurrent.atomic.AtomicInteger();
    app.ocr.setMode(OcrSettings.Mode.OFF);
    app.newTextReader =
        () ->
            new TextScan.Reader() {
              public String read(File f) throws Exception {
                calls.incrementAndGet();
                gate.await(5, TimeUnit.SECONDS);
                return "过期结果";
              }

              public void close() {
                released.incrementAndGet();
              }
            };
    try (var c =
        openBatch(
            Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/")), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      waitFor(() -> a.findViewById(R.id.ocr_results).isShown());
      a.findViewById(R.id.ocr_results).performClick();
      Dialog list = ShadowDialog.getLatestDialog();
      ListView rows = list.findViewById(R.id.ocr_results_list);
      waitFor(() -> rows.getChildCount() == 2);
      rows.performItemClick(rows.getChildAt(0), 0, 0);
      Dialog d = ShadowDialog.getLatestDialog();
      View retry = d.findViewById(R.id.ocr_retry);
      retry.performClick();
      waitFor(() -> calls.get() == 1);
      retry.performClick();
      assertFalse(d.findViewById(R.id.ocr_retry_spinner).isShown());
      retry.performClick();
      waitFor(() -> calls.get() == 2);
      d.findViewById(R.id.batch_next).performClick();
      EditText field = d.findViewById(R.id.ocr_edit);
      field.setText("另一张");
      gate.countDown();
      waitFor(() -> released.get() == 2);
      assertEquals("另一张", field.getText().toString());
      assertFalse(d.findViewById(R.id.ocr_apply).isShown());
      d.findViewById(R.id.batch_prev).performClick();
      assertEquals("", field.getText().toString());
      assertFalse(d.findViewById(R.id.ocr_apply).isShown());
    } finally {
      gate.countDown();
    }
    assertTrue(db.list().isEmpty());
  }

  @Test
  public void retryRejectsAReplacedFileBeforeContactingProvider() throws Exception {
    configureOnline();
    Sticker item = registerExisting("原文件");
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] frame) {
                throw new AssertionError("Changed image sent to provider");
              }
            };
    try (var c = editSaved(item)) {
      SaveActivity a = c.get();
      try (FileOutputStream bytes =
          new FileOutputStream(album.file(ContentUris.parseId(item.uri)), true)) {
        bytes.write(1);
      }
      a.findViewById(R.id.ocr_retry).performClick();
      TextView label = a.findViewById(R.id.ocr_retry_status);
      waitFor(() -> a.getString(R.string.ocr_retry_failed).contentEquals(label.getText()));
      assertEquals(
          "保留描述", ((EditText) a.findViewById(R.id.sticker_description)).getText().toString());
      assertFalse(a.findViewById(R.id.ocr_candidate).isShown());
    }
  }

  private void configureOnline() throws Exception {
    app.ocr = OnlineOcrTest.testSettings(app);
    app.ocr.save(OnlineOcrTest.SERVICE, "vision", OnlineOcrTest.KEY);
    app.ocr.setMode(OcrSettings.Mode.ONLINE);
  }

  @Test
  public void ocrOnlineSingleUsesTheConfiguredProviderAndRetainsTextAcrossRotation()
      throws Exception {
    configureOnline();
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data) {
                assertEquals(OnlineOcrTest.SERVICE, url);
                assertEquals("vision", model);
                assertEquals("image/jpeg", mime);
                assertEquals(0xff, data[0] & 255);
                assertEquals(0xd8, data[1] & 255);
                calls.incrementAndGet();
                return "「线上文字」～❤️";
              }
            };
    app.newTextReader =
        () -> {
          throw new AssertionError("Unexpected offline read");
        };
    try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
      EditText desc = c.get().findViewById(R.id.sticker_description);
      waitFor(() -> "线上文字".equals(desc.getText().toString()));
      c.recreate();
      waitFor(() -> c.get().findViewById(R.id.import_save).isEnabled());
      EditText restored = c.get().findViewById(R.id.sticker_description);
      assertEquals("线上文字", restored.getText().toString());
      restored.setText("我写的");
      c.get().findViewById(R.id.import_save).performClick();
      waitFor(c.get()::isFinishing);
    }
    assertEquals("我写的", db.list().get(0).description);
    assertEquals(1, calls.get());
  }

  @Test
  public void ocrOnlineMissingConfigUsesOfflineWithoutOpeningSettings() throws Exception {
    app.ocr.setMode(OcrSettings.Mode.ONLINE);
    app.newTextReader = () -> file -> "离线文字～！";
    app.newOcrClient =
        () -> {
          throw new AssertionError("No provider configured");
        };
    try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
      EditText desc = c.get().findViewById(R.id.sticker_description);
      waitFor(() -> "离线文字".equals(desc.getText().toString()));
      assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());
      assertTrue(c.get().findViewById(R.id.ocr_status).isShown());
    }
  }

  @Test
  public void ocrOnlineBatchAsksOnceAndDoesNotRetryAfterFailure() throws Exception {
    configureOnline();
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data)
                  throws IOException {
                calls.incrementAndGet();
                throw new java.net.SocketTimeoutException();
              }
            };
    var offline = new java.util.concurrent.atomic.AtomicInteger();
    app.newTextReader =
        () ->
            file -> {
              offline.incrementAndGet();
              return "本地识别";
            };
    Sticker known = registerExisting("不变");
    var images = Arrays.asList(localPhoto("DCIM/A/"), known.uri, localPhoto("DCIM/B/"));
    for (boolean approve : new boolean[] {false, true}) {
      try (var c = openBatch(images, "com.tencent.mobileqq")) {
        waitFor(
            () ->
                ShadowAlertDialog.getLatestAlertDialog() != null
                    && ShadowAlertDialog.getLatestAlertDialog().isShowing());
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        String prompt = ((TextView) dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(prompt.contains("2 张"));
        assertTrue(prompt.contains("vision.example"));
        assertEquals(0, calls.get());
        dialog
            .getButton(approve ? AlertDialog.BUTTON_POSITIVE : AlertDialog.BUTTON_NEGATIVE)
            .performClick();
        waitFor(() -> c.get().findViewById(R.id.ocr_results).isShown());
        assertEquals(approve ? 1 : 0, calls.get());
        assertEquals(2, offline.getAndSet(0));
        assertEquals(OcrSettings.Mode.ONLINE, app.ocr.mode());
      }
    }
  }

  @Test
  public void ocrConnectionTestUsesOnlyGeneratedPixelsAndDoesNotSave() throws Exception {
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data) {
                assertEquals("image/png", mime);
                assertEquals(480, BitmapFactory.decodeByteArray(data, 0, data.length).getWidth());
                calls.incrementAndGet();
                return "wrong response";
              }
            };
    try (var api = Robolectric.buildActivity(ApiActivity.class).setup().visible()) {
      ApiActivity a = api.get();
      ((EditText) a.findViewById(R.id.api_address)).setText(OnlineOcrTest.SERVICE);
      ((EditText) a.findViewById(R.id.api_key)).setText(OnlineOcrTest.KEY);
      ((EditText) a.findViewById(R.id.api_model)).setText("vision-mini");
      a.findViewById(R.id.api_test).performClick();
      TextView status = a.findViewById(R.id.api_status);
      waitFor(() -> a.getString(R.string.api_bad_test).equals(status.getText().toString()));
      assertEquals(1, calls.get());
      assertFalse(app.ocr.configured());
    }
  }

  @Test
  public void ocrSpinnerAnnouncesOfflineFallbackBeforeItFinishes() throws Exception {
    configureOnline();
    var gate = new java.util.concurrent.CountDownLatch(1);
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data)
                  throws IOException {
                throw new IOException();
              }
            };
    app.newTextReader =
        () ->
            file -> {
              gate.await(10, TimeUnit.SECONDS);
              return "";
            };
    try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
      SaveActivity a = c.get();
      TextView label = a.findViewById(R.id.ocr_busy);
      View spinner = a.findViewById(R.id.ocr_spinner);
      waitFor(() -> "正在离线识别…".contentEquals(label.getText()));
      assertTrue(spinner.isShown());
      gate.countDown();
      waitFor(() -> !spinner.isShown());
      assertTrue(a.findViewById(R.id.ocr_status).isShown());
    } finally {
      gate.countDown();
    }
  }

  @Test
  public void ocrOnlineRotationWhileInFlightNeverResendsOrOverwritesTyping() throws Exception {
    configureOnline();
    var started = new java.util.concurrent.atomic.AtomicInteger();
    var gate = new java.util.concurrent.CountDownLatch(1);
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data)
                  throws Exception {
                started.incrementAndGet();
                gate.await(6, TimeUnit.SECONDS);
                return "不应覆盖手写内容";
              }
            };
    try (var c = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
      waitFor(() -> started.get() == 1);
      assertTrue(c.get().findViewById(R.id.ocr_spinner).isShown());
      c.recreate();
      waitFor(() -> c.get().findViewById(R.id.import_save).isEnabled());
      assertTrue(c.get().findViewById(R.id.ocr_spinner).isShown());
      EditText input = c.get().findViewById(R.id.sticker_description);
      input.setText("手写描述");
      assertFalse(c.get().findViewById(R.id.ocr_spinner).isShown());
      gate.countDown();
      TextScan scan = ReflectionHelpers.getField(c.get(), "scan");
      waitFor(() -> scan.remaining() == 0);
      assertEquals(1, started.get());
      assertEquals("手写描述", input.getText().toString());
    } finally {
      gate.countDown();
    }
  }

  @Test
  public void ocrBatchOnlineResponsesAreSavedByImage() throws Exception {
    configureOnline();
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    app.newOcrClient =
        () ->
            new OcrClient(app) {
              @Override
              String recognize(String url, String model, String key, String mime, byte[] data) {
                return "第" + calls.incrementAndGet() + "张！！！";
              }
            };
    app.newTextReader =
        () -> {
          throw new AssertionError("Unexpected offline read");
        };
    var images = Arrays.asList(localPhoto("DCIM/A/"), localPhoto("DCIM/B/"));
    try (var c = openBatch(images, "com.tencent.mobileqq")) {
      waitFor(
          () ->
              ShadowAlertDialog.getLatestAlertDialog() != null
                  && ShadowAlertDialog.getLatestAlertDialog().isShowing());
      assertEquals(0, calls.get());
      ShadowAlertDialog.getLatestAlertDialog()
          .getButton(AlertDialog.BUTTON_POSITIVE)
          .performClick();
      waitFor(() -> c.get().findViewById(R.id.ocr_results).isShown());
      fillPhoto(c.get()).performClick();
      waitFor(c.get()::isFinishing);
    }
    assertEquals(2, calls.get());
    assertEquals(1, Tags.filter(db.list(), "第1张 猫猫").size());
    assertEquals(1, Tags.filter(db.list(), "第2张 猫猫").size());
    assertTrue(db.list().stream().allMatch(s -> s.description.matches("第[12]张")));
  }

  @Test
  public void ocrSymbolOnlyImageLeavesDescriptionEmptyAndCanBeSavedWithTags() throws Exception {
    app.newTextReader = () -> file -> "？？？❤️～！";
    try (var page = openPhoto(localPhoto("DCIM/A/"), "com.tencent.mobileqq")) {
      SaveActivity a = page.get();
      TextView status = a.findViewById(R.id.ocr_status);
      waitFor(() -> a.getString(R.string.ocr_empty).contentEquals(status.getText()));
      assertFalse(a.findViewById(R.id.ocr_spinner).isShown());
      assertEquals(0, ((EditText) a.findViewById(R.id.sticker_description)).length());
      fillPhoto(a).performClick();
      waitFor(a::isFinishing);
    }
    assertEquals("", db.list().get(0).description);
  }

  private void selectOcr(SettingsActivity page, int id) {
    page.findViewById(R.id.ocr_setting).performClick();
    PopupWindow menu = ReflectionHelpers.getField(page, "dropdown");
    menu.getContentView().findViewById(id).performClick();
  }

  private void firstUse() {
    app.getSharedPreferences("disclaimer", Context.MODE_PRIVATE).edit().clear().apply();
    assertFalse(EntryActivity.accepted(app));
  }

  private Dialog notice() throws Exception {
    Dialog dialog = ShadowDialog.getLatestDialog();
    assertNotNull(dialog);
    assertTrue(dialog.isShowing());
    View agree = dialog.findViewById(R.id.notice_agree);
    assertNotNull(agree);
    waitFor(() -> agree.getWidth() > 0);
    return dialog;
  }

  @Test
  public void firstUseDeclineAndBackKeepOverlayAndLibraryClosed() throws Exception {
    firstUse();
    ShadowSettings.setCanDrawOverlays(true);
    var shadow = Shadows.shadowOf((Application) app);
    new BootReceiver().onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
    assertNull(shadow.getNextStartedService());
    assertNull(shadow.getNextStartedActivity());
    for (boolean back : new boolean[] {false, true}) {
      try (var page = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
        MainActivity activity = page.get();
        Dialog dialog = notice();
        assertNull(activity.findViewById(R.id.open_settings));
        assertNull(Shadows.shadowOf(activity).getLastRequestedPermission());
        if (back) dialog.cancel();
        else dialog.findViewById(R.id.notice_exit).performClick();
        waitFor(activity::isFinishing);
        assertFalse(EntryActivity.accepted(app));
        assertNull(shadow.getNextStartedService());
        assertEquals(0, album.albumQueries.get());
      }
    }
  }

  @Test
  public void firstUseFullTextIsOptionalAndOnlyAgreementStartsHome() throws Exception {
    firstUse();
    ShadowSettings.setCanDrawOverlays(true);
    try (var page = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      Dialog dialog = notice();
      dialog.findViewById(R.id.notice_details).performClick();
      Intent target = Shadows.shadowOf(page.get()).getNextStartedActivity();
      assertEquals(InfoActivity.class.getName(), target.getComponent().getClassName());
      page.pause().stop();
      try (var details = Robolectric.buildActivity(InfoActivity.class, target).setup().visible()) {
        InfoActivity a = details.get();
        assertEquals("免责声明", a.getTitle());
        assertNotNull(find(a.findViewById(android.R.id.content), TextView.class, "用户内容与行为"));
        a.findViewById(R.id.info_back).performClick();
        assertTrue(a.isFinishing());
      }
      page.restart().resume();
      assertSame(dialog, notice());
      assertFalse(EntryActivity.accepted(app));
      assertNull(Shadows.shadowOf((Application) app).getNextStartedService());
      page.recreate();
      dialog = notice();
      assertFalse(EntryActivity.accepted(app));
      dialog.findViewById(R.id.notice_agree).performClick();
      waitFor(() -> page.get().findViewById(R.id.open_settings) != null);
      assertTrue(EntryActivity.accepted(app));
      assertFalse(dialog.isShowing());
      takeBubbleStart();
    }
    try (var reopened = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      assertNotNull(reopened.get().findViewById(R.id.open_settings));
      takeBubbleStart();
    }
  }

  @Test
  public void firstUseSharedImageSurvivesAgreementAndExitDoesNotImport() throws Exception {
    firstUse();
    Uri uri = localPhoto("DCIM/Camera/");
    try (var share = openPhoto(uri, "com.tencent.mm")) {
      Dialog d = notice();
      assertNull(share.get().findViewById(R.id.import_save));
      assertNull(ReflectionHelpers.getField(share.get(), "image"));
      d.findViewById(R.id.notice_exit).performClick();
      waitFor(share.get()::isFinishing);
      assertFalse(EntryActivity.accepted(app));
      assertTrue(db.list().isEmpty());
    }
    try (var share = openPhoto(uri, "com.tencent.mm")) {
      notice().findViewById(R.id.notice_agree).performClick();
      waitFor(() -> share.get().findViewById(R.id.import_save) != null);
      assertTrue(EntryActivity.accepted(app));
      assertEquals(uri, Incoming.source(share.get().getIntent()));
      fillPhoto(share.get());
      assertTrue(db.list().isEmpty());
      assertEquals(0, album.moves);
    }
  }

  @Test
  public void firstUseGalleryStillPresentsMoveOrCopyAndLeavesTheOriginalAlone() throws Exception {
    firstUse();
    Uri uri = localPhoto("DCIM/Camera/");
    try (var share = openPhoto(uri, "com.sec.android.gallery3d")) {
      SaveActivity entry = share.get();
      notice().findViewById(R.id.notice_agree).performClick();
      waitFor(() -> share.get().findViewById(R.id.import_save) != null);
      assertSame(entry, share.get());
      Dialog choice = importNotice(share.get());
      assertTrue(choice.findViewById(R.id.import_move).isShown());
      choice.cancel();
      waitFor(share.get()::isFinishing);
      assertTrue(EntryActivity.accepted(app));
      assertEquals(0, album.moves);
      assertArrayEquals(png, Files.readAllBytes(album.file(1).toPath()));
    }
  }

  private Intent openInfo(Activity parent, int id) throws Exception {
    View link = parent.findViewById(id);
    assertTrue(link.isShown());
    assertTrue(link.performClick());
    Intent intent = Shadows.shadowOf(parent).getNextStartedActivity();
    assertNotNull(intent);
    assertEquals(InfoActivity.class.getName(), intent.getComponent().getClassName());
    assertFalse(app.getPackageManager().getActivityInfo(intent.getComponent(), 0).exported);
    assertNull(intent.getData());
    return intent;
  }

  private void verifyInfoPages(String name, String about, String disclaimer) throws Exception {
    firstUse();
    try (var home = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
      Dialog dialog = notice();
      View content = dialog.getWindow().getDecorView();
      assertNotNull(find(content, TextView.class, disclaimer));
      assertNotNull(find(content, TextView.class, app.getString(R.string.notice_summary)));
      assertTrue(
          bounds(dialog.findViewById(R.id.notice_exit)).right
              <= bounds(dialog.findViewById(R.id.notice_agree)).left);
      assertTrue(bounds(dialog.findViewById(R.id.notice_agree)).bottom <= bounds(content).bottom);
      screenshot(content, "notice-" + name);
    }
    EntryActivity.accept(app);
    Intent openAbout, openNotice;
    try (var settings = Robolectric.buildActivity(SettingsActivity.class).setup().visible()) {
      SettingsActivity a = settings.get();
      View content = a.findViewById(android.R.id.content);
      waitFor(() -> content.getWidth() > 0 && a.findViewById(R.id.info_about).getWidth() > 0);
      assertEquals(
          disclaimer, ((TextView) a.findViewById(R.id.info_disclaimer)).getText().toString());
      assertEquals(about, ((TextView) a.findViewById(R.id.info_about)).getText().toString());
      assertTrue(
          bounds(a.findViewById(R.id.info_disclaimer)).bottom
              <= bounds(a.findViewById(R.id.info_about)).top);
      if (name.equals("zh")) screenshot(content, "settings-info");
      openAbout = openInfo(a, R.id.info_about);
      openNotice = openInfo(a, R.id.info_disclaimer);
    }
    Intent project, third;
    try (var page = Robolectric.buildActivity(InfoActivity.class, openAbout).setup().visible()) {
      InfoActivity a = page.get();
      View content = a.findViewById(android.R.id.content);
      waitFor(() -> content.getWidth() > 0 && a.findViewById(R.id.info_help).getWidth() > 0);
      assertEquals(about, a.getTitle());
      assertNotNull(find(content, TextView.class, "Memeo"));
      assertNotNull(find(content, TextView.class, "Ltfh-Inf"));
      assertNotNull(
          find(
              content,
              TextView.class,
              a.getString(R.string.version_label, BuildConfig.VERSION_NAME)));
      assertNotNull(find(content, TextView.class, a.getString(R.string.about_intro)));
      screenshot(content, "about-" + name);
      TextView repository = a.findViewById(R.id.info_project);
      assertEquals(a.getString(R.string.project_home), repository.getText().toString());
      assertTrue(bounds(a.findViewById(R.id.info_update)).bottom <= bounds(repository).top);
      assertTrue(bounds(repository).bottom <= bounds(a.findViewById(R.id.info_help)).top);
      assertNull(Shadows.shadowOf(a).getNextStartedActivity());
      assertTrue(repository.performClick());
      Intent link = Shadows.shadowOf(a).getNextStartedActivity();
      assertEquals(Intent.ACTION_VIEW, link.getAction());
      assertEquals("https://github.com/Ltfh-Inf/Memeo", link.getDataString());
      assertNull(link.getPackage());
      assertFalse(a.isFinishing());
      a.findViewById(R.id.info_help).performClick();
      AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
      assertTrue(dialog.isShowing());
      assertEquals(
          a.getString(R.string.help_text, a.getString(R.string.save_to_app), StickerGrid.PAGE_SIZE),
          ((TextView) dialog.findViewById(android.R.id.message)).getText().toString());
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      waitFor(() -> !dialog.isShowing());
      assertFalse(a.isFinishing());
      project = openInfo(a, R.id.info_license);
      third = openInfo(a, R.id.info_third_party);
      a.findViewById(R.id.info_back).performClick();
      assertTrue(a.isFinishing());
    }
    try (var page = Robolectric.buildActivity(InfoActivity.class, openNotice).setup().visible()) {
      InfoActivity a = page.get();
      View content = a.findViewById(android.R.id.content);
      waitFor(() -> content.getWidth() > 0 && a.findViewById(R.id.info_license).getWidth() > 0);
      assertEquals(disclaimer, a.getTitle());
      for (int text :
          new int[] {
            R.string.notice_images_body,
            R.string.notice_use_body,
            R.string.notice_storage_body,
            R.string.notice_data_body,
            R.string.notice_send_body,
            R.string.notice_warranty_body
          }) {
        TextView paragraph = find(content, TextView.class, a.getString(text));
        assertNotNull(paragraph);
        assertTrue(paragraph.getLineCount() > 0);
        assertEquals(0, paragraph.getLayout().getEllipsisCount(paragraph.getLineCount() - 1));
      }
      screenshot(content, "disclaimer-" + name);
      ScrollView scroll = a.findViewById(R.id.info_scroll);
      scroll.scrollTo(0, scroll.getChildAt(0).getHeight());
      assertTrue(bounds(a.findViewById(R.id.info_license)).bottom <= bounds(scroll).bottom);
      Intent noticeProject = openInfo(a, R.id.info_license);
      assertEquals(
          project.getExtras().getString("cn.biaoqing.pocket.info.PAGE"),
          noticeProject.getExtras().getString("cn.biaoqing.pocket.info.PAGE"));
      a.findViewById(R.id.info_back).performClick();
      assertTrue(a.isFinishing());
    }
    if (name.equals("zh")) {
      for (Intent intent : new Intent[] {project, third}) {
        try (var page = Robolectric.buildActivity(InfoActivity.class, intent).setup().visible()) {
          InfoActivity a = page.get();
          TextView text = a.findViewById(R.id.info_text);
          waitFor(() -> text.getHeight() > 0);
          ScrollView scroll = a.findViewById(R.id.info_scroll);
          assertTrue(scroll.canScrollVertically(1));
          assertTrue(text.isTextSelectable());
          String license = text.getText().toString();
          if (intent == project) {
            byte[] source = Files.readAllBytes(new File("../LICENSE").toPath());
            assertArrayEquals(
                source,
                Files.readAllBytes(new File("src/main/res/raw/memeo_license.txt").toPath()));
            String original = new String(source, java.nio.charset.StandardCharsets.UTF_8).trim();
            assertEquals(original.replaceAll("\\s+", " "), license.replaceAll("\\s+", " "));
            assertTrue(license.contains("\n(i)"));
            assertTrue(license.contains("\n(ii)"));
            screenshot(a.findViewById(android.R.id.content), "project-license");
          } else {
            assertTrue(license.contains("Apache License"));
            assertTrue(license.endsWith("END OF TERMS AND CONDITIONS"));
            assertNotNull(find(scroll, TextView.class, "AndroidX"));
            assertNotNull(find(scroll, TextView.class, "JetBrains"));
            assertNotNull(find(scroll, TextView.class, "Google Guava"));
            screenshot(a.findViewById(android.R.id.content), "third-party");
          }
          scroll.scrollTo(0, scroll.getChildAt(0).getHeight());
          assertFalse(scroll.canScrollVertically(1));
          a.findViewById(R.id.info_back).performClick();
          assertTrue(a.isFinishing());
        }
      }
    }
    assertTrue(db.list().isEmpty());
  }

  @Test
  public void infoChinese() throws Exception {
    verifyInfoPages("zh", "关于", "免责声明");
  }

  @Test
  @Config(qualifiers = "zh-rTW-w393dp-h850dp-xhdpi")
  public void infoTraditional() throws Exception {
    verifyInfoPages("hant", "關於", "免責聲明");
  }

  @Test
  @Config(qualifiers = "en-rUS-w320dp-h568dp-port-mdpi")
  public void infoEnglishSmallScreen() throws Exception {
    verifyInfoPages("en", "About", "Disclaimer");
  }

  @Test
  @Config(qualifiers = "ja-rJP-w360dp-h720dp-xhdpi")
  public void infoJapanese() throws Exception {
    verifyInfoPages("ja", "このアプリについて", "免責事項");
  }
}
