package cn.biaoqing.pocket;

import android.content.*;
import android.graphics.BitmapFactory;
import android.net.Uri;
import java.io.*;
import java.security.MessageDigest;

final class Incoming implements Closeable {
  final File file;
  final String digest, mime;

  private Incoming(File file, String digest, String mime) {
    this.file = file;
    this.digest = digest;
    this.mime = mime;
  }

  static Uri source(Intent i) {
    if (i == null) return null;
    Uri uri = null;
    if (Intent.ACTION_VIEW.equals(i.getAction())) uri = i.getData();
    else if (Intent.ACTION_SEND.equals(i.getAction())) {
      Object stream = i.getParcelableExtra(Intent.EXTRA_STREAM);
      if (stream instanceof Uri) uri = (Uri) stream;
      if (uri == null && i.getClipData() != null && i.getClipData().getItemCount() > 0)
        uri = i.getClipData().getItemAt(0).getUri();
    }
    return uri != null && "content".equals(uri.getScheme()) ? uri : null;
  }

  static Incoming open(Context c, Uri uri) throws Exception {
    if (uri == null || !"content".equals(uri.getScheme())) throw new IOException("未收到本地图片");
    try (InputStream in = c.getContentResolver().openInputStream(uri)) {
      return read(c, in);
    }
  }

  static Incoming read(Context c, InputStream in) throws Exception {
    if (in == null) throw new IOException("无法读取图片");
    File file = File.createTempFile("incoming-", ".img", c.getCacheDir());
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
        copy(in, out, md);
      }
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeFile(file.getPath(), o);
      if (o.outWidth < 1
          || o.outHeight < 1
          || o.outMimeType == null
          || !o.outMimeType.startsWith("image/")
          || o.outWidth > 32768
          || o.outHeight > 32768) throw new IOException("图片格式或尺寸不支持");
      PhotoTypes.extension(o.outMimeType);
      StringBuilder key = new StringBuilder();
      for (byte v : md.digest()) key.append(Integer.toHexString(256 + (v & 255)).substring(1));
      return new Incoming(file, key.toString(), o.outMimeType);
    } catch (Exception e) {
      file.delete();
      throw e;
    }
  }

  static void copy(InputStream in, OutputStream out, MessageDigest md) throws IOException {
    int n;
    long size = 0;
    byte[] buffer = new byte[65536];
    while ((n = in.read(buffer)) != -1) {
      size += n;
      if (size > 64L * 1024 * 1024) throw new IOException("单张图片上限为 64 MB");
      out.write(buffer, 0, n);
      if (md != null) md.update(buffer, 0, n);
    }
  }

  @Override
  public void close() {
    file.delete();
  }
}
