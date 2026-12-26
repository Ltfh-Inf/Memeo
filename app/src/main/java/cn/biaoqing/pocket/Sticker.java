package cn.biaoqing.pocket;

import android.net.Uri;

final class Sticker {
  final Uri uri;
  final String tags, normalized, mime, digest;

  Sticker(Uri uri, String tags, String mime, String digest) {
    this.uri = uri;
    this.tags = tags;
    this.normalized = Tags.key(tags);
    this.mime = mime;
    this.digest = digest;
  }
}
