package cn.biaoqing.pocket;

import android.content.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.util.*;

/** One selection, identified by its local file, never by a match against other images' bytes. */
final class ImportItem {
  final Uri uri;
  final PhotoImport plan;
  final Sticker existing;
  final boolean gif;

  private ImportItem(Uri uri, PhotoImport plan, Sticker existing, boolean gif) {
    this.uri = uri;
    this.plan = plan;
    this.existing = existing;
    this.gif = gif;
  }

  static List<ImportItem> resolve(
      Context context, List<Uri> sources, boolean gallery, List<Sticker> library) {
    Map<Uri, Sticker> known = new HashMap<>();
    for (Sticker item : library) known.put(item.uri, item);
    Map<Uri, ImportItem> entries = new LinkedHashMap<>();
    for (Uri uri : sources) {
      Uri media = PhotoImport.resolve(context, uri);
      PhotoImport plan = PhotoImport.inspectMedia(context, media, gallery);
      Uri key = plan.item != null ? plan.item : media != null ? media : uri;
      // Only MediaStore's primary image collection and its external alias can
      // identify an entry in the verified local library. Opaque URIs stay separate.
      if (MediaStore.AUTHORITY.equals(key.getAuthority())) {
        List<String> path = key.getPathSegments();
        if (path.size() == 4
            && ("external".equals(path.get(0)) || "external_primary".equals(path.get(0)))
            && "images".equals(path.get(1))
            && "media".equals(path.get(2))) {
          Uri primary = Uri.withAppendedPath(Catalog.ALBUM, path.get(3));
          if (known.containsKey(primary)) key = primary;
        }
      }
      if (entries.containsKey(key)) continue;
      Sticker existing = known.get(key);
      boolean gif = false;
      if (sources.size() > 1) {
        try {
          gif = "image/gif".equalsIgnoreCase(context.getContentResolver().getType(uri));
        } catch (RuntimeException unavailable) {
          // The actual format is checked when opening the file.
        }
      }
      entries.put(key, new ImportItem(uri, plan, existing, gif));
    }
    return new ArrayList<>(entries.values());
  }

  PhotoImport destination(PhotoImport.Policy policy) {
    return plan.mode == PhotoImport.Mode.MOVE && policy != PhotoImport.Policy.MOVE
        ? PhotoImport.COPY
        : plan;
  }
}
