package cn.biaoqing.pocket;

import android.content.*;
import android.content.pm.ProviderInfo;
import android.database.*;
import android.net.*;
import android.os.*;
import java.io.*;
import java.util.*;
import org.robolectric.shadows.ShadowContentResolver;

public final class AlbumDouble extends ContentProvider {
  final Map<Long, ContentValues> rows = new LinkedHashMap<>();
  long next = 1;
  boolean failPublish;

  void install(Pocket pocket) {
    ProviderInfo info = new ProviderInfo();
    info.authority = "media";
    info.grantUriPermissions = true;
    attachInfo(pocket, info);
    ShadowContentResolver.registerProviderInternal("media", this);
  }

  File file(long id) {
    return new File(getContext().getFilesDir(), "photo-" + id);
  }

  @Override
  public boolean onCreate() {
    return true;
  }

  @Override
  public String getType(Uri uri) {
    return rows.get(ContentUris.parseId(uri)).getAsString("mime_type");
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    long id = next++;
    rows.put(id, new ContentValues(values));
    return ContentUris.withAppendedId(Catalog.ALBUM, id);
  }

  @Override
  public int update(Uri uri, ContentValues values, String where, String[] args) {
    if (failPublish) return 0;
    ContentValues row = rows.get(ContentUris.parseId(uri));
    if (row == null) return 0;
    row.putAll(values);
    return 1;
  }

  @Override
  public int delete(Uri uri, String where, String[] args) {
    long id = ContentUris.parseId(uri);
    file(id).delete();
    return rows.remove(id) == null ? 0 : 1;
  }

  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    return ParcelFileDescriptor.open(
        file(ContentUris.parseId(uri)), ParcelFileDescriptor.parseMode(mode));
  }

  @Override
  public Cursor query(Uri uri, String[] projection, String where, String[] args, String sort) {
    if (args == null || args.length == 0 || !where.contains("_id"))
      throw new AssertionError("Unbounded media read");
    MatrixCursor cursor = new MatrixCursor(projection);
    for (String arg : args) {
      long id = Long.parseLong(arg);
      ContentValues row = rows.get(id);
      if (row != null
          && !Integer.valueOf(1).equals(row.getAsInteger("is_pending"))
          && !Integer.valueOf(1).equals(row.getAsInteger("is_trashed")))
        cursor.addRow(new Object[] {id});
    }
    return cursor;
  }
}
