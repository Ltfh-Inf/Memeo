package cn.biaoqing.pocket;

import static android.provider.MediaStore.MediaColumns.*;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import java.io.*;
import java.util.List;

/** An immutable snapshot of the specific local image shown in the editor. */
final class PhotoImport {
  enum Mode {
    COPY,
    MOVE,
    REGISTER
  }

  static final PhotoImport COPY = new PhotoImport(Mode.COPY, null, null, null, null, null);
  final Mode mode;
  final Uri item;
  private final String path, name;
  private final Long revision, size;
  private static final String REVISION =
      Build.VERSION.SDK_INT >= 30 ? GENERATION_MODIFIED : DATE_MODIFIED;

  private static Long value(Cursor row, int column) {
    return row.isNull(column) ? null : row.getLong(column);
  }

  private PhotoImport(Mode mode, Uri item, String path, String name, Long revision, Long size) {
    this.mode = mode;
    this.item = item;
    this.path = path;
    this.name = name;
    this.revision = revision;
    this.size = size;
  }

  private static SharedPreferences preferences(Context c) {
    return c.getSharedPreferences("photo_import", Context.MODE_PRIVATE);
  }

  enum Policy {
    ASK,
    COPY,
    MOVE
  }

  // A previous "don't remind me" only dismissed an explanation. It did not select MOVE.
  static Policy galleryDefault(Context c) {
    String saved = preferences(c).getString("gallery_default", null);
    if (Policy.COPY.name().equals(saved)) return Policy.COPY;
    if (Policy.MOVE.name().equals(saved)) return Policy.MOVE;
    return Policy.ASK;
  }

  static void setGalleryDefault(Context c, Policy choice) {
    preferences(c).edit().putString("gallery_default", choice.name()).apply();
  }

  static boolean fromGallery(Activity a) {
    String caller = a.getCallingPackage();
    if (a.getPackageName().equals(caller)) return true; // Selection forwarded by our own photo picker.
    if (caller == null && Build.VERSION.SDK_INT >= 35) caller = a.getLaunchedFromPackage();
    if (caller == null) {
      // Never trust a referrer supplied as an intent extra.
      Intent i = a.getIntent();
      if (i.hasExtra(Intent.EXTRA_REFERRER) || i.hasExtra(Intent.EXTRA_REFERRER_NAME)) return false;
      Uri origin = a.getReferrer();
      if (origin != null && "android-app".equals(origin.getScheme())) caller = origin.getHost();
    }
    return galleryPackage(caller);
  }

  static boolean galleryPackage(String caller) {
    if (caller == null) return false;
    return switch (caller) {
      case "com.sec.android.gallery3d",
              "com.google.android.apps.photos",
              "com.android.gallery3d",
              "com.android.gallery",
              "com.miui.gallery",
              "com.huawei.photos",
              "com.hihonor.photos",
              "com.coloros.gallery3d",
              "com.oplus.gallery",
              "com.oneplus.gallery",
              "com.vivo.gallery" ->
          true;
      default -> false;
    };
  }

  // A document URI and the two MediaStore collection aliases can point to one image.
  // For opaque providers we keep the original URI and never guess an ID from a filename.
  static Uri resolve(Context context, Uri source) {
    if (source == null || !"content".equals(source.getScheme())) return null;
    try {
      if ("com.android.providers.media.documents".equals(source.getAuthority())
          || "com.android.externalstorage.documents".equals(source.getAuthority())) {
        if (Build.VERSION.SDK_INT >= 29) {
          try {
            Uri resolved = MediaStore.getMediaUri(context, source);
            if (resolved != null) return resolved;
          } catch (IllegalArgumentException | UnsupportedOperationException unsupported) {
            // Some older MediaProviders do not offer the document conversion call.
          }
        }
        if ("com.android.providers.media.documents".equals(source.getAuthority())) {
          String id = DocumentsContract.getDocumentId(source);
          if (id.matches("image:[0-9]+"))
            return ContentUris.withAppendedId(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Long.parseLong(id.substring(6)));
        }
        return null;
      }
      return source;
    } catch (RuntimeException unavailable) {
      return null;
    }
  }

  static PhotoImport inspect(Context context, Uri source, boolean gallery) {
    return inspectMedia(context, resolve(context, source), gallery);
  }

  static PhotoImport inspectMedia(Context context, Uri media, boolean gallery) {
    if (Build.VERSION.SDK_INT < 29) return COPY;
    try {
      if (media == null || !MediaStore.AUTHORITY.equals(media.getAuthority())) return COPY;
      List<String> parts = media.getPathSegments();
      boolean images =
          parts.size() == 4 && "images".equals(parts.get(1)) && "media".equals(parts.get(2));
      boolean files = parts.size() == 3 && "file".equals(parts.get(1));
      if ((!images && !files)
          || !("external".equals(parts.get(0)) || "external_primary".equals(parts.get(0))))
        return COPY;
      long id = ContentUris.parseId(media);
      if (id <= 0) return COPY;
      try (Cursor row =
          context
              .getContentResolver()
              .query(
                  media,
                  new String[] {
                    _ID, VOLUME_NAME, RELATIVE_PATH, DISPLAY_NAME, MIME_TYPE, REVISION, SIZE
                  },
                  Catalog.visibleFilter(),
                  null,
                  null)) {
        if (row == null
            || !row.moveToFirst()
            || row.getLong(0) != id
            || !MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(row.getString(1))) return COPY;
        String path = row.getString(2), name = row.getString(3), mime = row.getString(4);
        if (path == null
            || path.isEmpty()
            || name == null
            || name.isEmpty()
            || mime == null
            || !mime.startsWith("image/")) return COPY;
        boolean inside = Catalog.inStickerAlbum(path);
        if (!inside && !gallery) return COPY;
        return new PhotoImport(
            inside ? Mode.REGISTER : Mode.MOVE,
            ContentUris.withAppendedId(Catalog.ALBUM, id),
            path,
            name,
            value(row, 5),
            value(row, 6));
      }
    } catch (RuntimeException unavailable) {
      return COPY;
    }
  }

  static final class ReadRequired extends IOException {}

  static final class Changed extends IOException {}

  // A temporary share grant may work in this Activity yet leave the saved image
  // inaccessible in the floating window after a restart. Check the collection by exact ID.
  void verify(ContentResolver resolver, Incoming image) throws IOException {
    long id = ContentUris.parseId(item);
    try (Cursor c =
        resolver.query(
            Catalog.ALBUM,
            new String[] {_ID, RELATIVE_PATH, DISPLAY_NAME, REVISION, SIZE},
            _ID + "=? AND " + Catalog.visibleFilter(),
            new String[] {String.valueOf(id)},
            null)) {
      if (c == null || !c.moveToFirst()) throw new ReadRequired();
      if (c.getLong(0) != id
          || !path.equals(c.getString(1))
          || !name.equals(c.getString(2))
          || (revision != null && !revision.equals(value(c, 3)))
          || (size != null && !size.equals(value(c, 4)))) throw new Changed();
    } catch (SecurityException denied) {
      throw new ReadRequired();
    }
    try (InputStream in = resolver.openInputStream(item)) {
      if (in == null || !image.digest.equals(Incoming.digestAndCopy(in, null))) throw new Changed();
    } catch (SecurityException denied) {
      throw new ReadRequired();
    }
  }

  void move(ContentResolver resolver) throws IOException {
    if (mode != Mode.MOVE || Build.VERSION.SDK_INT < 29) throw new IllegalStateException();
    ContentValues destination = new ContentValues();
    destination.put(RELATIVE_PATH, Catalog.DIRECTORY);
    int affected =
        resolver.update(
            item,
            destination,
            RELATIVE_PATH + "=? AND " + DISPLAY_NAME + "=? AND " + Catalog.visibleFilter(),
            new String[] {path, name});
    if (affected != 1) throw new Changed();
    // Some gallery providers accept the update without applying the requested path.
    try (Cursor check =
        resolver.query(
            item, new String[] {_ID, RELATIVE_PATH}, Catalog.visibleFilter(), null, null)) {
      if (check == null
          || !check.moveToFirst()
          || check.getLong(0) != ContentUris.parseId(item)
          || !Catalog.inStickerAlbum(check.getString(1))) throw new Changed();
    } catch (RuntimeException unavailable) {
      throw new Changed();
    }
  }
}
