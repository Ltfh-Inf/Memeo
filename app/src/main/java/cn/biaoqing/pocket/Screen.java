package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.*;

abstract class Screen extends Activity {
  Ui ui;
  Pocket pocket;
  Runnable afterGrant;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    ui = new Ui(this);
    pocket = Pocket.get(this);
  }

  void withAlbum(Runnable next) {
    if (Build.VERSION.SDK_INT >= 29
        || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            == PackageManager.PERMISSION_GRANTED) next.run();
    else {
      afterGrant = next;
      requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, 98);
    }
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(code, permissions, grants);
    if (code == 98 && afterGrant != null) {
      Runnable job = afterGrant;
      afterGrant = null;
      if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) job.run();
      else ui.toast("安卓 8 和 9 需要存储权限才能保存到相册");
    }
  }
}
