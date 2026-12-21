package io.github.shiruiliu.floatingclock;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.os.StatFs;

/**
 * Local device readouts for the info slot. Privacy rule: the Wi-Fi icon carries signal strength
 * only — the SSID is never read, never stored, never drawn. Storage is a short free-space figure.
 * The view refreshes this snapshot at most every REFRESH_MS so no binder call runs per frame.
 */
final class DeviceStatus {

    static final long REFRESH_MS = 30_000L;

    static volatile int wifiLevel = -1; // 0..3, -1 = no Wi-Fi
    static volatile String storageFree = "";
    private static volatile long lastMs;

    private DeviceStatus() {
    }

    static void refresh(Context ctx) {
        long now = System.currentTimeMillis();
        if (now - lastMs < REFRESH_MS) return;
        lastMs = now;
        wifiLevel = readWifi(ctx);
        storageFree = free(ctx);
    }

    /** Signal level 0..3, or -1 when Wi-Fi is off or unreadable. Never touches the SSID. */
    private static int readWifi(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return -1;
            WifiInfo info = wm.getConnectionInfo();
            if (info == null) return -1;
            int rssi = info.getRssi();
            if (rssi >= 0 || rssi <= -127) return -1; // 0 / -127 = "no signal" sentinels
            if (rssi >= -55) return 3;
            if (rssi >= -70) return 2;
            return rssi >= -85 ? 1 : 0;
        } catch (RuntimeException unavailable) {
            return -1;
        }
    }

    private static String free(Context ctx) {
        try {
            long bytes = new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes();
            if (bytes >= 1L << 30) return Math.round(bytes / (float) (1L << 30)) + "G";
            return Math.max(1, Math.round(bytes / (float) (1L << 20))) + "M";
        } catch (RuntimeException unavailable) {
            return "";
        }
    }
}
