package cn.biaoqing.pocket;

import android.content.*;
import android.graphics.BitmapFactory;
import android.net.Uri;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

final class Incoming implements Closeable {
  final File file;
  final String digest, mime;

  private Incoming(File file, String digest, String mime) {
    this.file = file;
    this.digest = digest;
    this.mime = mime;
  }

  static Uri source(Intent intent) {
    List<Uri> items = sources(intent, false);
    return items.isEmpty() ? null : items.get(0);
  }

  // Android may send the same URI in both EXTRA_STREAM and ClipData. Preserve selection order.
  static ArrayList<Uri> sources(Intent intent, boolean picker) {
    LinkedHashSet<Uri> items = new LinkedHashSet<>();
    if (intent != null) {
      String action = intent.getAction();
      if (picker || Intent.ACTION_VIEW.equals(action)) add(items, intent.getData());
      boolean share =
          Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action);
      if ((picker || share) && intent.hasExtra(Intent.EXTRA_STREAM)) {
        Object extra = intent.getExtras().get(Intent.EXTRA_STREAM);
        if (extra instanceof List<?> many) {
          for (Object item : many) add(items, item);
        } else add(items, extra);
      }
      if (picker || share) {
        ClipData clip = intent.getClipData();
        if (clip != null)
          for (int n = 0; n < clip.getItemCount(); n++) add(items, clip.getItemAt(n).getUri());
      }
    }
    return new ArrayList<>(items);
  }

  private static void add(Set<Uri> items, Object value) {
    if (value instanceof Uri uri && "content".equals(uri.getScheme()) && uri.getAuthority() != null)
      items.add(uri);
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
      String digest;
      try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
        digest = digestAndCopy(in, out);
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
      return new Incoming(file, digest, o.outMimeType);
    } catch (Exception e) {
      file.delete();
      throw e;
    }
  }

  // A null output verifies the current MediaStore file without creating another copy.
  static String digestAndCopy(InputStream in, OutputStream out) throws IOException {
    MessageDigest md;
    try {
      md = MessageDigest.getInstance("SHA-256");
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
    copy(in, out, md);
    StringBuilder key = new StringBuilder();
    for (byte v : md.digest()) key.append(Integer.toHexString(256 + (v & 255)).substring(1));
    return key.toString();
  }

  static void copy(InputStream in, OutputStream out, MessageDigest md) throws IOException {
    int n;
    long size = 0;
    byte[] buffer = new byte[65536];
    while ((n = in.read(buffer)) != -1) {
      size += n;
      if (size > 64L * 1024 * 1024) throw new IOException("单张图片上限为 64 MB");
      if (out != null) out.write(buffer, 0, n);
      if (md != null) md.update(buffer, 0, n);
    }
  }

  @Override
  public void close() {
    file.delete();
  }
}
