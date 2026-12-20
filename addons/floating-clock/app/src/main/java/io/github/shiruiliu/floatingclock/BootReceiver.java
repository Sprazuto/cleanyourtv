package io.github.shiruiliu.floatingclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Brings the overlay back after a reboot when it was on (the permission survives reboots). */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            OverlayService.apply(ctx);
        }
    }
}
