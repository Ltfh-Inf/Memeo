package cn.biaoqing.pocket;

import static android.provider.MediaStore.MediaColumns.*;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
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

  static final PhotoImport COPY = new PhotoImport(Mode.COPY, null, null, null);
  final Mode mode;
  final Uri item;
  private final String path, name;

  private PhotoImport(Mode mode, Uri item, String path, String name) {
    this.mode = mode;
    this.item = item;
    this.path = path;
    this.name = name;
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
    if (a.getPackageName().equals(caller)) return true; // Our ACTION_OPEN_DOCUMENT result.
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

  static PhotoImport inspect(Context context, Uri source, boolean gallery) {
    if (Build.VERSION.SDK_INT < 29 || source == null || !"content".equals(source.getScheme()))
      return COPY;
    try {
      Uri media = source;
      if ("com.android.providers.media.documents".equals(source.getAuthority())
          || "com.android.externalstorage.documents".equals(source.getAuthority())) {
        // Let Android resolve the document; never derive an ID from an arbitrary file name.
        media = MediaStore.getMediaUri(context, source);
      }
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
                  new String[] {_ID, VOLUME_NAME, RELATIVE_PATH, DISPLAY_NAME, MIME_TYPE},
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
            name);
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
            new String[] {_ID, RELATIVE_PATH, DISPLAY_NAME},
            _ID + "=? AND " + Catalog.visibleFilter(),
            new String[] {String.valueOf(id)},
            null)) {
      if (c == null || !c.moveToFirst()) throw new ReadRequired();
      if (c.getLong(0) != id || !path.equals(c.getString(1)) || !name.equals(c.getString(2)))
        throw new Changed();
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
