package cn.biaoqing.pocket;

import android.webkit.MimeTypeMap;
import java.io.IOException;

final class PhotoTypes {
    static String extension(String type) throws IOException {
        switch(type) {
            case "image/png": return "png";
            case "image/jpeg": return "jpg";
            case "image/gif": return "gif";
            case "image/webp": return "webp";
            default:
                String e=MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
                if(e==null || !e.matches("[a-z0-9]{1,10}")) throw new IOException("格式不支持");
                return e;
        }
    }
    static String mime(String key) {
        String ext=key.substring(key.lastIndexOf('.')+1);
        switch(ext) {
            case "png": return "image/png";
            case "jpg": return "image/jpeg";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            default:
                String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                return type==null?"image/*":type;
        }
    }
}
