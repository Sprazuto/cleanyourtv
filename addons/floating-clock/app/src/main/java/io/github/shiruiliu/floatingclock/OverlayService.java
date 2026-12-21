package io.github.shiruiliu.floatingclock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.WindowManager;

/**
 * The foreground service that keeps the overlay clock alive over other apps. It owns the one
 * TYPE_APPLICATION_OVERLAY window: not touchable, not focusable, parked in a corner by gravity, so
 * it never steals the remote or covers the middle of the screen. stopSelf() ends it when the
 * setting is off or the "show on top" permission was revoked.
 */
public class OverlayService extends Service {

    /** Re-reads the prefs and re-lays the window out; the settings screen sends this on every change. */
    static final String ACTION_REFRESH = "io.github.shiruiliu.floatingclock.REFRESH";

    private static final String CHANNEL = "overlay_clock";
    private static final int NOTIF_ID = 42;
    private static final int MARGIN_DP = 26;

    private WindowManager wm;
    private OverlayClockView clock;
    private WindowManager.LayoutParams lp;

    /** Screen off: the overlay is invisible anyway, so the view stops repainting until it is back. */
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            if (clock == null) return;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) clock.stop();
            else clock.start();
        }
    };

    /** The glance provider calls notifyChange when its rows refresh; the pill re-reads then. */
    private final android.database.ContentObserver glance = new android.database.ContentObserver(
            new android.os.Handler(android.os.Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            if (clock != null) clock.refreshInfo();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        wm = getSystemService(WindowManager.class);
        startInForeground();
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, filter);
        try {
            getContentResolver().registerContentObserver(
                    android.net.Uri.parse("content://io.github.sprazuto.homeglance.turns/turns"),
                    true, glance);
        } catch (RuntimeException providerGone) {
            // home-glance is not installed: the pill just stays a clock.
        }
        try {
            getContentResolver().registerContentObserver(
                    android.net.Uri.parse("content://io.github.justinnewman.gameday.games/turns"),
                    true, glance);
        } catch (RuntimeException providerGone) {
            // game-day is not installed
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Prefs.on(this) || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (clock == null) {
            clock = new OverlayClockView(this, Prefs.size(this));
            clock.setAlpha(Prefs.opacityPct(Prefs.opacityIndex(this)) / 100f);
            lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            try {
                wm.addView(clock, layout(lp));
            } catch (RuntimeException refused) {
                // Permission raced away between the check and the add: give up cleanly.
                stopSelf();
                return START_NOT_STICKY;
            }
            clock.start();
        } else {
            clock.applySize(Prefs.size(this));
            clock.setAlpha(Prefs.opacityPct(Prefs.opacityIndex(this)) / 100f);
            wm.updateViewLayout(clock, layout(lp));
        }
        return START_STICKY;
    }

    /** Applies the corner + margin to the params (shared by addView and updateViewLayout). */
    private WindowManager.LayoutParams layout(WindowManager.LayoutParams p) {
        float d = getResources().getDisplayMetrics().density;
        p.gravity = Prefs.gravityFor(Prefs.corner(this));
        p.x = Math.round(MARGIN_DP * d);
        p.y = Math.round(MARGIN_DP * d);
        return p;
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_MIN);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, SettingsActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.icon)
                .setContentTitle(getString(R.string.overlay_running))
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    @Override
    public void onDestroy() {
        if (clock != null) {
            clock.stop();
            try {
                wm.removeView(clock);
            } catch (RuntimeException alreadyGone) {
                // view already detached
            }
            clock = null;
        }
        try {
            unregisterReceiver(screen);
            getContentResolver().unregisterContentObserver(glance);
        } catch (RuntimeException neverRegistered) {
            // receiver already gone
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /** Starts the service when the overlay is on and the permission is there; no-op otherwise. */
    static void apply(Context ctx) {
        Intent intent = new Intent(ctx, OverlayService.class).setAction(ACTION_REFRESH);
        if (Prefs.on(ctx) && Settings.canDrawOverlays(ctx)) {
            ctx.startForegroundService(intent);
        } else {
            ctx.stopService(new Intent(ctx, OverlayService.class));
        }
    }
}
