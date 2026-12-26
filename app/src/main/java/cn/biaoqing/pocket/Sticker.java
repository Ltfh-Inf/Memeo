package cn.biaoqing.pocket;

import android.net.Uri;

final class Sticker {
  final Uri uri;
  final String tags, description, normalized, mime, digest;
  final long uses;
  // Supplied by the album query before publishing the list to the UI.
  String displayName;

  Sticker(Uri uri, String tags, String description, String mime, String digest, long uses) {
    this.uri = uri;
    this.tags = tags;
    this.description = description;
    // A search term cannot cross the boundary between tags and prose.
    this.normalized = Tags.key(tags + "\n" + description);
    this.mime = mime;
    this.digest = digest;
    this.uses = uses;
  }
}
