package cn.biaoqing.pocket;

import android.content.*;
import android.view.inputmethod.*;

final class Delivery {
  static final String QQ = "com.tencent.mobileqq", WECHAT = "com.tencent.mm";

  static boolean chat(String name) {
    return QQ.equals(name) || WECHAT.equals(name);
  }

  static boolean acceptsImages(EditorInfo info) {
    if (info == null || info.contentMimeTypes == null || !chat(info.packageName)) return false;
    for (String mime : info.contentMimeTypes)
      if (mime != null && (mime.startsWith("image/") || mime.equals("*/*"))) return true;
    return false;
  }

  static boolean attach(EditorInfo editor, InputConnection input, Sticker sticker) {
    if (input == null || !acceptsImages(editor)) return false;
    for (String mime : editor.contentMimeTypes) {
      if (mime == null || !ClipDescription.compareMimeTypes(sticker.mime, mime)) continue;
      InputContentInfo info =
          new InputContentInfo(
              sticker.uri, new ClipDescription("表情", new String[] {sticker.mime}), null);
      try {
        return input.commitContent(
            info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
      } catch (RuntimeException ignored) {
        return false;
      }
    }
    return false;
  }

  static ClipData clip(Sticker s) {
    return new ClipData("表情", new String[] {s.mime}, new ClipData.Item(s.uri));
  }

  static Intent intent(Sticker s, String target) {
    Intent send =
        new Intent(Intent.ACTION_SEND)
            .setType(s.mime)
            .putExtra(Intent.EXTRA_STREAM, s.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    send.setClipData(clip(s));
    if (chat(target)) return send.setPackage(target);
    return Intent.createChooser(send, "分享表情");
  }

  static boolean share(Ui ui, Sticker s, String target) {
    try {
      Intent i = intent(s, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      ui.c.startActivity(i);
      return true;
    } catch (RuntimeException e) {
      ui.toast("未能打开分享，请在聊天中从「表情包」相册选择");
      return false;
    }
  }

  static boolean copy(Ui ui, Sticker s) {
    try {
      ui.c.getSystemService(ClipboardManager.class).setPrimaryClip(clip(s));
      if (android.os.Build.VERSION.SDK_INT < 33) ui.toast("已复制图片，聊天框可能不支持粘贴");
      return true;
    } catch (RuntimeException e) {
      ui.toast("未能复制，请长按图片选择分享");
      return false;
    }
  }
}
