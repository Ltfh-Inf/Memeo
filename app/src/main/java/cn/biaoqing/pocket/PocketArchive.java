package cn.biaoqing.pocket;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.json.*;

/** A bounded, streaming reader. The names in the ZIP are never used as output paths. */
final class PocketArchive {
  interface Consumer {
    void accept(
        InputStream data,
        String file,
        String tags,
        String description,
        String digest,
        int index,
        int total)
        throws Exception;
  }

  static void read(InputStream raw, Consumer consumer) throws Exception {
    try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw))) {
      ZipEntry head = zip.getNextEntry();
      if (head == null || !"pocket.json".equals(head.getName())) throw new IOException("缺少表情索引");
      ByteArrayOutputStream meta = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = zip.read(buf)) != -1) {
        if (meta.size() + n > 1024 * 1024) throw new IOException("索引过大");
        meta.write(buf, 0, n);
      }
      JSONObject catalog = new JSONObject(meta.toString(StandardCharsets.UTF_8.name()));
      JSONArray items = catalog.getJSONArray("items");
      if (catalog.getInt("version") != 1 || items.length() > 2000 || items.length() == 0)
        throw new IOException("表情包格式不正确");
      long bytes = 0;
      for (int i = 0; i < items.length(); i++) {
        JSONObject item = items.getJSONObject(i);
        String file = item.getString("file"),
            tags = item.isNull("tags") ? "" : item.getString("tags"),
            description = item.isNull("description") ? "" : item.getString("description"),
            digest = item.getString("sha256");
        ZipEntry entry = zip.getNextEntry();
        if (entry == null
            || entry.isDirectory()
            || !file.equals(entry.getName())
            || file.length() > 240
            || tags.length() > 300
            || (Tags.join(tags).isEmpty() && Tags.cleanDescription(description).isEmpty())
            || !digest.matches("[a-f0-9]{64}")) throw new IOException("索引与表情不符");
        if (entry.getSize() < 1
            || entry.getSize() > 64L * 1024 * 1024
            || (bytes += entry.getSize()) > 512L * 1024 * 1024) throw new IOException("表情文件过大");
        consumer.accept(zip, file, tags, description, digest, i + 1, items.length());
      }
    }
  }
}
