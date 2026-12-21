package io.github.sprazuto.homeglance;

import android.content.Context;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The one thread Home Glance fetches on. A refresh runs when the launcher asks for the rows and a copy is past
 * its stale age, when the settings screen opens, and on the periodic job — never while the TV sleeps.
 */
final class Background {
    private static final ExecutorService ONE = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean REFRESHING = new AtomicBoolean();

    private Background() {
    }

    /** Fetch the feeds that are due; tell the launcher when a copy changed. */
    static void refresh(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!REFRESHING.compareAndSet(false, true)) return;
        ONE.execute(() -> {
            try {
                if (new Repository(app).refresh(new Fetch(), System.currentTimeMillis())) {
                    GlanceProvider.changed(app);
                }
            } finally {
                REFRESHING.set(false);
            }
        });
    }

    /** Settings' Fetch now: skip the staleness gate by marking everything due. */
    static void fetchNow(Context ctx) {
        Context app = ctx.getApplicationContext();
        String[] keys = {"weather", "prayer", "feed0", "feed1", "feed2",
                "warn", "quake", "air", "rain", "fx"};
        android.content.SharedPreferences.Editor e = new Repository(app).prefs().edit();
        for (String key : keys) e.putLong("ok_" + key, 0).putLong("bad_" + key, 0);
        e.apply();
        refresh(app);
    }
}
