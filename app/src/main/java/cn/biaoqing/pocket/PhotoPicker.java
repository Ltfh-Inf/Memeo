package cn.biaoqing.pocket;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import android.os.ext.SdkExtensions;
import android.provider.MediaStore;

/** A cancelled picker is a result, not a reason to present another picker. */
final class PhotoPicker {
  private static Intent images(String action) {
    return new Intent(action).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
  }

  static Intent gallery(PackageManager pm) {
    Intent best = null;
    int rank = 0;
    for (String action : new String[] {Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT}) {
      Intent request = images(action);
      if (Intent.ACTION_GET_CONTENT.equals(action)) request.addCategory(Intent.CATEGORY_OPENABLE);
      for (ResolveInfo candidate :
          pm.queryIntentActivities(request, PackageManager.MATCH_DEFAULT_ONLY)) {
        ActivityInfo info = candidate.activityInfo;
        if (info == null || !info.exported || !PhotoImport.galleryPackage(info.packageName))
          continue;
        // Prefer the phone's own gallery over a second installed photo service.
        boolean system =
            info.applicationInfo != null
                && (info.applicationInfo.flags
                        & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
                    != 0;
        int priority =
            (system ? 4 : 0)
                + ("com.google.android.apps.photos".equals(info.packageName) ? 0 : 2)
                + (Intent.ACTION_PICK.equals(action) ? 2 : 1);
        if (priority > rank) {
          rank = priority;
          best = new Intent(request).setPackage(info.packageName);
        }
      }
    }
    return best;
  }

  static boolean open(Activity activity, int code) {
    try {
      Intent gallery = gallery(activity.getPackageManager());
      if (gallery != null && launch(activity, code, gallery)) return true;
    } catch (SecurityException restricted) {
      // Profile policy can restrict querying gallery packages independently of picking.
    }
    if (Build.VERSION.SDK_INT >= 33
        || (Build.VERSION.SDK_INT >= 30
            && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2)) {
      Intent photos =
          new Intent(MediaStore.ACTION_PICK_IMAGES)
              .setType("image/*")
              .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit());
      if (launch(activity, code, photos)) return true;
    }
    return launch(activity, code, images(Intent.ACTION_PICK))
        || launch(
            activity,
            code,
            images(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE))
        || launch(
            activity,
            code,
            images(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE));
  }

  private static boolean launch(Activity activity, int code, Intent intent) {
    try {
      activity.startActivityForResult(intent, code);
      return true;
    } catch (ActivityNotFoundException | SecurityException unavailable) {
      return false;
    }
  }
}
