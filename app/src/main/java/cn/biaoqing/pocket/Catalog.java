package cn.biaoqing.pocket;

import static android.provider.MediaStore.MediaColumns.*;

import android.content.*;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.io.*;
import java.util.*;

final class Catalog extends SQLiteOpenHelper {
  static final Uri ALBUM =
      Build.VERSION.SDK_INT >= 29
          ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
          : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
  private static final String FOLDER = "memeo";
  static final String DIRECTORY = Environment.DIRECTORY_PICTURES + "/" + FOLDER + "/";
  private static final String LOCATION = Build.VERSION.SDK_INT >= 29 ? RELATIVE_PATH : DATA;
  private final ContentResolver resolver;

  Catalog(Context app) {
    super(app, "tags.db", null, 4);
    resolver = app.getContentResolver();
    setWriteAheadLoggingEnabled(true);
  }

  @Override
  public void onCreate(SQLiteDatabase db) {
    db.execSQL(
        "CREATE TABLE tagged (id INTEGER PRIMARY KEY,digest TEXT NOT NULL,tags TEXT NOT NULL,mime"
            + " TEXT NOT NULL, uses INTEGER NOT NULL DEFAULT 0, last_used INTEGER NOT NULL DEFAULT"
            + " 0, description TEXT NOT NULL DEFAULT '', added INTEGER NOT NULL DEFAULT 0)");
  }

  @Override
  public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    if (oldVersion < 2) {
      db.execSQL("ALTER TABLE tagged ADD COLUMN uses INTEGER NOT NULL DEFAULT 0");
      db.execSQL("ALTER TABLE tagged ADD COLUMN last_used INTEGER NOT NULL DEFAULT 0");
    }
    if (oldVersion < 3) {
      db.execSQL("ALTER TABLE tagged ADD COLUMN description TEXT NOT NULL DEFAULT ''");
    }
    if (oldVersion < 4) {
      db.execSQL("ALTER TABLE tagged ADD COLUMN added INTEGER NOT NULL DEFAULT 0");
    }
  }

  void recordUse(Sticker item) {
    getWritableDatabase()
        .execSQL(
            "UPDATE tagged SET uses=uses+1,last_used=? WHERE id=? AND digest=?",
            new Object[] {System.currentTimeMillis(), id(item.uri), item.digest});
  }

  private long id(Uri uri) {
    long n = ContentUris.parseId(uri);
    if (!ContentUris.withAppendedId(ALBUM, n).equals(uri)) throw new IllegalArgumentException();
    return n;
  }

  static String visibleFilter() {
    if (Build.VERSION.SDK_INT >= 30) return "is_pending=0 AND is_trashed=0";
    if (Build.VERSION.SDK_INT >= 29) return "is_pending=0";
    return "1";
  }

  private static String visible() {
    return " AND " + visibleFilter();
  }

  // Start from our registrations, never enumerate unregistered photos in the album.
  List<Sticker> list() {
    return list(false);
  }

  List<Sticker> byUsage() {
    return list(true);
  }

  private List<Sticker> list(boolean byUsage) {
    List<Sticker> rows = new ArrayList<>();
    try (Cursor c =
        getReadableDatabase()
            .query(
                "tagged",
                null,
                null,
                null,
                null,
                null,
                byUsage
                    ? "uses DESC, last_used DESC, added DESC, id DESC"
                    : "added DESC, id DESC")) {
      while (c.moveToNext()) {
        long id = c.getLong(c.getColumnIndexOrThrow("id"));
        rows.add(
            new Sticker(
                ContentUris.withAppendedId(ALBUM, id),
                c.getString(c.getColumnIndexOrThrow("tags")),
                c.getString(c.getColumnIndexOrThrow("description")),
                c.getString(c.getColumnIndexOrThrow("mime")),
                c.getString(c.getColumnIndexOrThrow("digest")),
                c.getLong(c.getColumnIndexOrThrow("uses"))));
      }
    }
    return available(rows, false);
  }

  private List<Sticker> available(List<Sticker> rows, boolean verifyName) {
    List<Sticker> available = new ArrayList<>();
    for (int from = 0; from < rows.size(); from += 300) {
      List<Sticker> chunk = rows.subList(from, Math.min(rows.size(), from + 300));
      String[] ids = new String[chunk.size()];
      for (int j = 0; j < ids.length; j++) ids[j] = String.valueOf(id(chunk.get(j).uri));
      String where =
          _ID + " IN (" + String.join(",", Collections.nCopies(ids.length, "?")) + ")" + visible();
      Map<Long, String> live = new HashMap<>();
      try (Cursor c =
          resolver.query(ALBUM, new String[] {_ID, DISPLAY_NAME, LOCATION}, where, ids, null)) {
        if (c == null) throw new IllegalStateException("无法访问系统相册");
        int name = c.getColumnIndex(DISPLAY_NAME);
        int location = c.getColumnIndexOrThrow(LOCATION);
        while (c.moveToNext()) {
          if (inStickerAlbum(c.getString(location)))
            live.put(c.getLong(0), name < 0 ? null : c.getString(name));
        }
      }
      for (Sticker s : chunk) {
        long key = id(s.uri);
        if (!live.containsKey(key)) continue;
        if (verifyName) {
          if (!Objects.equals(s.displayName, live.get(key))) continue;
        } else s.displayName = live.get(key);
        available.add(s);
      }
    }
    return available;
  }

  boolean exists(Sticker s) {
    try (Cursor c =
        resolver.query(
            ALBUM,
            new String[] {_ID, LOCATION},
            _ID + "=?" + visible(),
            new String[] {"" + id(s.uri)},
            null)) {
      if (c == null || !c.moveToFirst() || !inStickerAlbum(c.getString(1))) return false;
      try (ParcelFileDescriptor file = resolver.openFileDescriptor(s.uri, "r")) {
        return file != null;
      }
    } catch (Exception e) {
      return false;
    }
  }

  private static ContentValues metadata(String tags, String description) throws IOException {
    String words = Tags.join(tags);
    String note = Tags.cleanDescription(description);
    if (words.isEmpty() && note.isEmpty()) throw new IOException("请填写标签或描述");
    ContentValues values = new ContentValues();
    values.put("tags", words);
    values.put("description", note);
    return values;
  }

  void edit(Sticker sticker, String tags, String description) throws IOException {
    if (!exists(sticker)) throw new IOException("图片已移除或无法读取");
    updateMetadata(sticker, metadata(tags, description));
  }

  // Never overwrite an intervening edit, including during undo. Validate album membership
  // in bounded queries and commit only metadata, leaving files, order and usage unchanged.
  boolean editBatch(BatchEdit.Plan plan, boolean undo) throws IOException {
    List<Sticker> expected = new ArrayList<>();
    for (BatchEdit.Change change : plan.changes.values())
      expected.add(undo ? change.after : change.before);
    if (expected.isEmpty() || available(expected, true).size() != expected.size()) return false;
    SQLiteDatabase db = getWritableDatabase();
    db.beginTransaction();
    try {
      for (BatchEdit.Change change : plan.changes.values()) {
        Sticker old = undo ? change.after : change.before;
        Sticker next = undo ? change.before : change.after;
        int updated =
            db.update(
                "tagged",
                metadata(next.tags, next.description),
                "id=? AND digest=? AND tags=? AND description=?",
                new String[] {String.valueOf(id(old.uri)), old.digest, old.tags, old.description});
        if (updated != 1) return false;
      }
      db.setTransactionSuccessful();
      return true;
    } finally {
      db.endTransaction();
    }
  }

  enum DeleteResult {
    DELETED,
    OUTSIDE_ALBUM,
    CHANGED,
    FAILED
  }

  static boolean inStickerAlbum(String location) {
    if (location == null || location.isEmpty()) return false;
    if (Build.VERSION.SDK_INT >= 29) {
      String path = location.endsWith("/") ? location : location + "/";
      return DIRECTORY.equals(path);
    }
    try {
      File pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
      File parent = new File(location).getCanonicalFile().getParentFile();
      return new File(pictures, FOLDER).getCanonicalFile().equals(parent);
    } catch (IOException unavailable) {
      return false;
    }
  }

  // Only the exact registered copy may be removed. Never follow a matching digest to another URI.
  DeleteResult delete(Sticker sticker) throws IOException {
    String[] identity = {String.valueOf(id(sticker.uri)), sticker.digest};
    String row = "id=? AND digest=?";
    SQLiteDatabase db = getWritableDatabase();
    if (DatabaseUtils.queryNumEntries(db, "tagged", row, identity) != 1)
      return DeleteResult.CHANGED;

    String location, name;
    try (Cursor c =
        resolver.query(sticker.uri, new String[] {LOCATION, DISPLAY_NAME}, null, null, null)) {
      if (c == null || !c.moveToFirst()) return DeleteResult.CHANGED;
      location = c.getString(c.getColumnIndexOrThrow(LOCATION));
      name = c.getString(c.getColumnIndexOrThrow(DISPLAY_NAME));
    }
    if (!inStickerAlbum(location)) return DeleteResult.OUTSIDE_ALBUM;
    if (name == null || !name.equals(sticker.displayName)) return DeleteResult.CHANGED;
    try (InputStream in = resolver.openInputStream(sticker.uri)) {
      if (in == null || !sticker.digest.equals(Incoming.digestAndCopy(in, null))) {
        return DeleteResult.CHANGED;
      }
    }
    // Recheck the path at deletion time. Roll back the registration if MediaStore refuses.
    db.beginTransaction();
    try {
      if (db.delete("tagged", row, identity) != 1) return DeleteResult.CHANGED;
      int removed =
          resolver.delete(
              sticker.uri,
              LOCATION + "=? AND " + DISPLAY_NAME + "=?" + visible(),
              new String[] {location, name});
      if (removed != 1) return DeleteResult.FAILED;
      db.setTransactionSuccessful();
      return DeleteResult.DELETED;
    } finally {
      db.endTransaction();
    }
  }

  private void updateMetadata(Sticker sticker, ContentValues values) throws IOException {
    int n =
        getWritableDatabase()
            .update(
                "tagged",
                values,
                "id=? AND digest=?",
                new String[] {String.valueOf(id(sticker.uri)), sticker.digest});
    if (n != 1) throw new IOException("无法更新表情信息");
  }

  boolean save(Incoming image, String tags, String description) throws IOException {
    return save(image, tags, description, PhotoImport.COPY);
  }

  boolean save(Incoming image, String tags, String description, PhotoImport source)
      throws IOException {
    ContentValues row = metadata(tags, description);
    if (source != PhotoImport.COPY) {
      source.verify(resolver, image);
      SQLiteDatabase db = getWritableDatabase();
      db.beginTransaction();
      try {
        // Another import may already have registered this exact album item.
        // Only an explicit edit can change its metadata.
        if (source.mode == PhotoImport.Mode.REGISTER
            && DatabaseUtils.queryNumEntries(
                    db, "tagged", "id=?", new String[] {Long.toString(id(source.item))})
                > 0) return false;
        register(db, row, source.item, image);
        // Prepare the local record before changing the file. A rejected update rolls it back.
        if (source.mode == PhotoImport.Mode.MOVE) source.move(resolver);
        db.setTransactionSuccessful();
      } finally {
        db.endTransaction();
      }
      return true;
    }
    // Distinct inputs can have identical bytes and arrive in the same millisecond.
    String name = "BQ_" + UUID.randomUUID() + "." + PhotoTypes.extension(image.mime);
    ContentValues meta = new ContentValues();
    meta.put(DISPLAY_NAME, name);
    meta.put(MIME_TYPE, image.mime);
    if (Build.VERSION.SDK_INT >= 29) {
      meta.put(RELATIVE_PATH, DIRECTORY);
      meta.put(IS_PENDING, 1);
    } else {
      File parent =
          new File(
              Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
              FOLDER);
      if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("无法创建相册");
      meta.put(DATA, new File(parent, name).getPath());
    }
    Uri dest = resolver.insert(ALBUM, meta);
    if (dest == null) throw new IOException("无法新建图片");
    boolean success = false;
    try {
      try (InputStream input = new FileInputStream(image.file);
          OutputStream output = resolver.openOutputStream(dest, "w")) {
        if (output == null) throw new IOException("无法写入相册");
        Incoming.copy(input, output, null);
      }
      SQLiteDatabase db = getWritableDatabase();
      db.beginTransaction();
      try {
        register(db, row, dest, image);
        if (Build.VERSION.SDK_INT >= 29) {
          ContentValues ready = new ContentValues();
          ready.put(IS_PENDING, 0);
          if (resolver.update(dest, ready, null, null) != 1) throw new IOException("无法发布到相册");
        }
        db.setTransactionSuccessful();
      } finally {
        db.endTransaction();
      }
      success = true;
      return true;
    } finally {
      if (!success) resolver.delete(dest, null, null);
    }
  }

  private void register(SQLiteDatabase db, ContentValues row, Uri dest, Incoming image)
      throws IOException {
    // Moving an old photo preserves its MediaStore ID, which is unrelated to import order.
    row.put("added", System.currentTimeMillis());
    row.put("id", id(dest));
    row.put("digest", image.digest);
    row.put("mime", image.mime);
    if (db.insertWithOnConflict("tagged", null, row, SQLiteDatabase.CONFLICT_REPLACE) == -1)
      throw new IOException("无法登记表情信息");
  }
}
