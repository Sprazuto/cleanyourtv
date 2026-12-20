package io.github.sprazuto.homeglance;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a reboot, re-arm the periodic fetch (a persisted job survives anyway; this is belt and braces). */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        RefreshJob.schedule(ctx);
    }
}
