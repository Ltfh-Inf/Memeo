package cn.biaoqing.pocket;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Start only the floating button after unlock, without opening an activity. */
public final class BootReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
      BubbleService.startIfAllowed(context);
    }
  }
}
