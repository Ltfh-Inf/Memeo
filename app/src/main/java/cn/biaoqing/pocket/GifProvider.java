package cn.biaoqing.pocket;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

/** A named, read-only view of the original GIF. No preview bitmap or temporary copy is sent. */
public final class GifProvider extends ContentProvider {
  private static final String MIME = "image/gif";
  private static final String[] DEFAULT_COLUMNS = {
    OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE
  };

  static ClipData clip(Context context, Sticker sticker) {
    long id = ContentUris.parseId(sticker.uri);
    if (!MIME.equals(sticker.mime)
        || !ContentUris.withAppendedId(Catalog.ALBUM, id).equals(sticker.uri))
      throw new IllegalArgumentException("无效的动图");
    Uri uri = uriFor(context, id, sticker.digest);
    return new ClipData(uri.getLastPathSegment(), new String[] {MIME}, new ClipData.Item(uri));
  }

  private static Uri uriFor(Context context, long id, String digest) {
    return new Uri.Builder()
        .scheme(ContentResolver.SCHEME_CONTENT)
        .authority(context.getPackageName() + ".gifs")
        .appendPath(digest)
        .appendPath("BQ_" + id + ".gif")
        .build();
  }

  @Override
  public boolean onCreate() {
    return true;
  }

  @Override
  public String getType(Uri uri) {
    return MIME;
  }

  @Override
  public String[] getStreamTypes(Uri uri, String filter) {
    return ClipDescription.compareMimeTypes(MIME, filter) ? new String[] {MIME} : null;
  }

  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new FileNotFoundException("只允许读取");
    Context context = getContext();
    List<String> parts = uri.getPathSegments();
    if (parts.size() != 2 || !parts.get(1).matches("BQ_[0-9]{1,19}\\.gif"))
      throw new FileNotFoundException("无效的动图地址");
    String name = parts.get(1);
    long id;
    try {
      id = Long.parseLong(name.substring(3, name.length() - 4));
    } catch (NumberFormatException invalid) {
      throw new FileNotFoundException("无效的图片编号");
    }
    String digest = parts.get(0);
    if (!uriFor(context, id, digest).equals(uri)
        || !Pocket.get(context).catalog.registeredGif(id, digest))
      throw new FileNotFoundException("未登记的动图");

    // Android checks the incoming grant. Resolve only this registered image in our own album.
    Uri original = ContentUris.withAppendedId(Catalog.ALBUM, id);
    long identity = Binder.clearCallingIdentity();
    try {
      ContentResolver resolver = context.getContentResolver();
      if (!MIME.equals(resolver.getType(original))) throw new FileNotFoundException("动图已移除或格式已变更");
      ParcelFileDescriptor file = resolver.openFileDescriptor(original, "r");
      if (file == null) throw new FileNotFoundException("无法读取动图");
      return file;
    } finally {
      Binder.restoreCallingIdentity(identity);
    }
  }

  @Override
  public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
    String[] columns = projection == null ? DEFAULT_COLUMNS : projection;
    MatrixCursor result = new MatrixCursor(columns, 1);
    try (ParcelFileDescriptor fd = openFile(uri, "r")) {
      Object[] values = new Object[columns.length];
      for (int i = 0; i < columns.length; i++) {
        switch (columns[i]) {
          case OpenableColumns.DISPLAY_NAME:
            values[i] = uri.getLastPathSegment();
            break;
          case OpenableColumns.SIZE:
            values[i] = fd.getStatSize();
            break;
          case MediaStore.MediaColumns.MIME_TYPE:
            values[i] = MIME;
            break;
        }
      }
      result.addRow(values);
    } catch (IOException | SecurityException missing) {
      // An album item may disappear between choosing a sticker and opening it.
    }
    return result;
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int update(Uri uri, ContentValues values, String where, String[] args) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int delete(Uri uri, String where, String[] args) {
    throw new UnsupportedOperationException();
  }
}
