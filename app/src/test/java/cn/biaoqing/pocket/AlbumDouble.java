package cn.biaoqing.pocket;

import android.content.*;
import android.content.pm.ProviderInfo;
import android.database.*;
import android.net.*;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.robolectric.shadows.ShadowContentResolver;

public final class AlbumDouble extends ContentProvider {
  final Map<Long, ContentValues> rows = new LinkedHashMap<>();
  final AtomicInteger albumQueries = new AtomicInteger();
  long next = 1;
  boolean failPublish;
  boolean denyDelete;
  boolean moveBeforeDelete;
  boolean moveBeforeUpdate;
  boolean denyMove;
  boolean ignoreMove;
  boolean sharedOnly;
  int moves;
  Uri resolvedDocument;
  ClipData requestedItems;
  boolean enableWritePrompt;

  @Override
  public Bundle call(String method, String arg, Bundle extras) {
    Bundle result = new Bundle();
    if ("get_media_uri".equals(method)) result.putParcelable("uri", resolvedDocument);
    if ("create_write_request".equals(method) && enableWritePrompt) {
      requestedItems = extras.getParcelable("clip_data");
      result.putParcelable(
          "result",
          android.app.PendingIntent.getActivity(
              getContext(),
              0,
              new Intent(getContext(), MainActivity.class),
              android.app.PendingIntent.FLAG_IMMUTABLE));
    }
    return result;
  }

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
    if (values.containsKey("relative_path")) {
      if (denyMove) throw new SecurityException("Requires item access");
      if (moveBeforeUpdate) row.put("relative_path", "Pictures/Edited/");
      if (!where.startsWith("relative_path=? AND _display_name=?"))
        throw new AssertionError("Unguarded move");
      if (!args[0].equals(row.getAsString("relative_path"))
          || !args[1].equals(row.getAsString("_display_name"))) return 0;
      if (ignoreMove) return 1;
      moves++;
    }
    row.putAll(values);
    return 1;
  }

  @Override
  public int delete(Uri uri, String where, String[] args) {
    if (denyDelete) throw new SecurityException("No write access");
    long id = ContentUris.parseId(uri);
    ContentValues row = rows.get(id);
    if (row == null) return 0;
    if (moveBeforeDelete) row.put("relative_path", "Pictures/Elsewhere/");
    if (where != null) {
      if (!where.startsWith("relative_path=? AND _display_name=?"))
        throw new AssertionError("Unexpected deletion filter");
      if (!args[0].equals(row.getAsString("relative_path"))
          || !args[1].equals(row.getAsString("_display_name"))) return 0;
    }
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
    if (Catalog.ALBUM.equals(uri)) albumQueries.incrementAndGet();
    if (!Catalog.ALBUM.equals(uri)) {
      if (!Catalog.ALBUM.equals(ContentUris.removeId(uri))
          && !android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI.equals(
              ContentUris.removeId(uri))) throw new AssertionError("Unexpected URI");
      args = new String[] {String.valueOf(ContentUris.parseId(uri))};
    } else if (args == null || args.length == 0 || where == null || !where.contains("_id")) {
      throw new AssertionError("Unbounded media read");
    }
    if (projection == null)
      projection = new String[] {"_id", "_display_name", "mime_type", "_size"};
    MatrixCursor cursor = new MatrixCursor(projection);
    if (sharedOnly && Catalog.ALBUM.equals(uri)) return cursor;
    for (String arg : args) {
      long id = Long.parseLong(arg);
      ContentValues row = rows.get(id);
      if (row == null
          || Integer.valueOf(1).equals(row.getAsInteger("is_pending"))
          || Integer.valueOf(1).equals(row.getAsInteger("is_trashed"))) continue;
      Object[] values = new Object[projection.length];
      for (int i = 0; i < projection.length; i++) {
        String col = projection[i];
        if ("_id".equals(col)) values[i] = id;
        else if ("_size".equals(col)) values[i] = file(id).length();
        else values[i] = row.get(col);
      }
      cursor.addRow(values);
    }
    return cursor;
  }
}
