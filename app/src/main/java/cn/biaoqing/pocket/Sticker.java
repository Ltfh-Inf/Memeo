package cn.biaoqing.pocket;

import android.net.Uri;

final class Sticker {
  final Uri uri;
  final String tags, normalized, mime, digest;
  final long uses;

  Sticker(Uri uri, String tags, String mime, String digest, long uses) {
    this.uri = uri;
    this.tags = tags;
    this.normalized = Tags.key(tags);
    this.mime = mime;
    this.digest = digest;
    this.uses = uses;
  }
}
