package com.gathin.tvhome;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * game_day (config.xml or a theme): each team's next game in the race panel's place, from an add-on such as
 * Game Day, rotating with the theme's F1 weekend. The launcher only reads what the add-on publishes and stays
 * offline. Contract: docs/modules.md.
 */
final class GameDay {
    static final String META = "com.gathin.tvhome.games";
    static final int TURN_DEFAULT = 30;
    static final int KIND_PANEL = 0;
    static final int KIND_CHIP = 1;
    static final int KIND_HERO = 2;
    private static final String[] COLUMNS = {"top_line", "word", "start_ms", "end_ms", "colour", "calendar",
            "turn_seconds", "kind", "hero_title", "hero_body", "hero_image"};

    private final Context ctx;
    private final Uri uri;
    private final Handler main;
    private final Runnable onChange;
    /** home_glance: rows without a time (start_ms 0) show their top line and word as rotating static text. */
    private final boolean staticOk;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ContentObserver observer;
    private boolean watching;
    private List<Turn> turns = Collections.emptyList();
    private int turnSeconds = TURN_DEFAULT;

    private GameDay(Context ctx, Uri uri, Handler main, Runnable onChange, boolean staticOk) {
        this.ctx = ctx;
        this.uri = uri;
        this.main = main;
        this.onChange = onChange;
        this.staticOk = staticOk;
        observer = new ContentObserver(main) {
            @Override
            public void onChange(boolean selfChange) {
                read();
            }
        };
    }

    /**
     * Null when the key is empty, the package is not installed, or it names no provider of its own in a
     * {@value #META} meta-data. Naming the package is the owner's opt-in.
     */
    static GameDay create(Context ctx, String pkg, Handler main, Runnable onChange) {
        return create(ctx, pkg, main, onChange, false);
    }

    /**
     * As {@link #create(Context, String, Handler, Runnable)}, taking rows without times too
     * ({@code staticOk}, for the home_glance key).
     */
    static GameDay create(Context ctx, String pkg, Handler main, Runnable onChange, boolean staticOk) {
        if (pkg == null || pkg.trim().isEmpty()) return null;
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(pkg.trim(), PackageManager.GET_META_DATA);
            String authority = info.metaData == null ? null : info.metaData.getString(META);
            if (authority == null || authority.trim().isEmpty()) return null;
            // The provider must be the named package's own, not another app's that claims the authority.
            ProviderInfo provider = pm.resolveContentProvider(authority.trim(), 0);
            if (provider == null || !pkg.trim().equals(provider.packageName)) return null;
            Uri uri = new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(authority.trim()).appendPath("turns").build();
            return new GameDay(ctx, uri, main, onChange, staticOk);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Home is on screen: read now and watch for changes. */
    void start() {
        if (!watching) {
            try {
                ctx.getContentResolver().registerContentObserver(uri, false, observer);
                watching = true;
            } catch (SecurityException e) {
                // The add-on's provider went away; the panel keeps what it had.
            }
        }
        read();
    }

    /** Home is off screen: nothing runs until it is back. */
    void stop() {
        if (watching) ctx.getContentResolver().unregisterContentObserver(observer);
        watching = false;
    }

    void shutdown() {
        stop();
        io.shutdownNow();
    }

    /** One query off the main thread (the provider lives in the add-on's process), then onChange on the main thread. */
    void read() {
        try {
            io.execute(() -> {
                List<Object[]> rows = new ArrayList<>();
                try (Cursor c = ctx.getContentResolver().query(uri, COLUMNS, null, null, null)) {
                    while (c != null && c.moveToNext()) {
                        // Columns are read by name, not position: older providers answer only the first seven.
                        rows.add(new Object[] {str(c, "top_line"), str(c, "word"), lng(c, "start_ms"),
                                lng(c, "end_ms"), num(c, "colour"), str(c, "calendar"), num(c, "turn_seconds"),
                                str(c, "kind"), str(c, "hero_title"), str(c, "hero_body"), str(c, "hero_image")});
                    }
                } catch (RuntimeException gone) {
                    // Uninstalled or crashed mid-query: keep what is on screen.
                    return;
                }
                List<Turn> parsed = fromRows(rows, staticOk);
                int seconds = turnSeconds(rows);
                main.post(() -> {
                    turns = parsed;
                    turnSeconds = seconds;
                    onChange.run();
                });
            });
        } catch (RejectedExecutionException shutDown) {
            // Home is being destroyed.
        }
    }

    /** Column reads that survive a provider which does not ship the newer columns. */
    private static String str(Cursor c, String name) {
        int i = c.getColumnIndex(name);
        return i < 0 || c.isNull(i) ? null : c.getString(i);
    }

    private static Long lng(Cursor c, String name) {
        int i = c.getColumnIndex(name);
        // NULL in the column reads as 0, as getLong on the old fixed columns did.
        return i < 0 ? null : (c.isNull(i) ? 0L : c.getLong(i));
    }

    private static Integer num(Cursor c, String name) {
        int i = c.getColumnIndex(name);
        return i < 0 || c.isNull(i) ? null : c.getInt(i);
    }

    List<Turn> turns() {
        return turns;
    }

    int turnSeconds() {
        return turnSeconds;
    }

    /** The add-on's rows as turns; a row without a top line or with impossible times is skipped. */
    static List<Turn> fromRows(List<Object[]> rows) {
        return fromRows(rows, false);
    }

    /**
     * The add-on's rows as turns. With {@code staticOk} (the home_glance key) a row with no times at all
     * ({@code start_ms} and {@code end_ms} 0 or empty) becomes a {@link Turn#timeless} turn: static text
     * in the rotation instead of a countdown. A row with only part of its times is still skipped.
     */
    static List<Turn> fromRows(List<Object[]> rows, boolean staticOk) {
        List<Turn> out = new ArrayList<>();
        for (Object[] r : rows) {
            if (!(r[0] instanceof String) || ((String) r[0]).isEmpty()) continue;
            long start = r[2] instanceof Number ? ((Number) r[2]).longValue() : -1;
            long end = r[3] instanceof Number ? ((Number) r[3]).longValue() : -1;
            String word = r[1] instanceof String ? (String) r[1] : "";
            int colour = r[4] instanceof Number ? ((Number) r[4]).intValue() : 0xFFFFFFFF;
            // Optional extras: kind ("chip" or "hero"; anything else stays a panel row) and the hero fields.
            int kind = r.length > 7 && "chip".equals(r[7]) ? KIND_CHIP
                    : r.length > 7 && "hero".equals(r[7]) ? KIND_HERO : KIND_PANEL;
            String heroTitle = r.length > 8 && r[8] instanceof String ? (String) r[8] : "";
            String heroBody = r.length > 9 && r[9] instanceof String ? (String) r[9] : "";
            String heroImage = r.length > 10 && r[10] instanceof String ? (String) r[10] : "";
            if (start == 0 && end == 0) {
                if (staticOk) out.add(Turn.timeless((String) r[0], word, colour, kind, heroTitle, heroBody,
                        heroImage));
                continue;
            }
            if (start < 0 || end <= start) continue;
            out.add(new Turn((String) r[0], word, start, end, colour, kind, heroTitle, heroBody, heroImage));
        }
        return out;
    }

    /** 10 to 120 seconds per turn, as the add-on's settings allow; anything else is the default. */
    static int turnSeconds(List<Object[]> rows) {
        if (rows.isEmpty() || !(rows.get(0)[6] instanceof Number)) return TURN_DEFAULT;
        int s = ((Number) rows.get(0)[6]).intValue();
        return s >= 10 && s <= 120 ? s : TURN_DEFAULT;
    }

    /** One turn in the rotation: a game from the add-on, or the theme's F1 weekend ({@link #f1}). */
    static final class Turn {
        final String topLine;
        /** "Puck drop": the countdown reads "Puck drop in 2h 18m"; the whole line on a timeless turn. */
        final String word;
        /** For the F1 turn: when its next session starts, or now while one is live (the sort key). */
        final long startMs;
        final long endMs;
        /** ARGB, for the short bar. */
        final int colour;
        final boolean f1;
        /** A home_glance row with no times: static text, never dropped and never "live". */
        final boolean timeless;
        /** KIND_PANEL (the rotating line), KIND_CHIP (always-on pill) or KIND_HERO (the big card). */
        final int kind;
        /** The hero card's big line ({@link #word} when absent), its detail text, and an image URI to draw. */
        final String heroTitle;
        final String heroBody;
        final String heroImage;

        Turn(String topLine, String word, long startMs, long endMs, int colour) {
            this(topLine, word, startMs, endMs, colour, false, false, KIND_PANEL, "", "", "");
        }

        Turn(String topLine, String word, long startMs, long endMs, int colour, int kind, String heroTitle,
                String heroBody, String heroImage) {
            this(topLine, word, startMs, endMs, colour, false, false, kind, heroTitle, heroBody, heroImage);
        }

        private Turn(String topLine, String word, long startMs, long endMs, int colour, boolean f1,
                boolean timeless, int kind, String heroTitle, String heroBody, String heroImage) {
            this.topLine = topLine;
            this.word = word;
            this.startMs = startMs;
            this.endMs = endMs;
            this.colour = colour;
            this.f1 = f1;
            this.timeless = timeless;
            this.kind = kind;
            this.heroTitle = heroTitle;
            this.heroBody = heroBody;
            this.heroImage = heroImage;
        }

        static Turn timeless(String topLine, String word, int colour) {
            return new Turn(topLine, word, 0, 0, colour, false, true, KIND_PANEL, "", "", "");
        }

        static Turn timeless(String topLine, String word, int colour, int kind, String heroTitle,
                String heroBody, String heroImage) {
            return new Turn(topLine, word, 0, 0, colour, false, true, kind, heroTitle, heroBody, heroImage);
        }

        static Turn f1(long startMs) {
            return new Turn("", "", startMs, Long.MAX_VALUE, 0, true, false, KIND_PANEL, "", "", "");
        }
    }

    /**
     * The turns to rotate through, soonest first: the games that have not ended, the home_glance rows
     * without times (they stay until the provider stops publishing them), and the F1 weekend as one turn
     * while the race panel would show it (sorted by its next session, or now while a session is live).
     */
    static List<Turn> merge(List<Turn> games, RaceWeekend.State f1, long nowMs) {
        List<Turn> out = new ArrayList<>();
        for (Turn t : games) {
            if (t.timeless || t.endMs > nowMs) out.add(t);
        }
        if (f1 != null) {
            long key = f1.live == null && f1.next != null ? f1.next.start.toEpochMilli() : nowMs;
            out.add(Turn.f1(key));
        }
        Collections.sort(out, Comparator.comparingLong(t -> t.startMs));
        return out;
    }

    /** Which turn is on screen, {@code sinceMs} after the rotation started. */
    static int current(int count, long sinceMs, int turnSeconds) {
        if (count <= 0) return 0;
        return (int) ((Math.max(0, sinceMs) / (turnSeconds * 1000L)) % count);
    }

    /** Milliseconds until the next turn, {@code sinceMs} after the rotation started. */
    static long delayToNextTurn(long sinceMs, int turnSeconds) {
        long turnMs = turnSeconds * 1000L;
        return turnMs - Math.floorMod(sinceMs, turnMs);
    }

    static boolean live(Turn t, long nowMs) {
        return nowMs >= t.startMs && nowMs < t.endMs;
    }

    static Duration until(Turn t, long nowMs) {
        return Duration.ofMillis(t.startMs - nowMs);
    }

    /**
     * When a game starts, under its top line: "TUE 27 OCT · 7:00 PM". The date is the clock's own
     * {@code date_format} with the day and month names shortened, so it reads in the same order in every
     * language; the time follows the clock's 12 or 24 hours, as the F1 session times do.
     */
    static String when(long startMs, String datePattern, boolean is24, Locale locale, ZoneId zone) {
        String time = is24 ? "HH:mm" : "h:mm a";
        String date = datePattern.replace("EEEE", "EEE").replace("MMMM", "MMM").replace("LLLL", "LLL")
                .replaceAll(" {2,}", " ").trim();
        DateTimeFormatter f;
        try {
            f = DateTimeFormatter.ofPattern(date + " '·' " + time, locale);
        } catch (IllegalArgumentException badPattern) {
            f = DateTimeFormatter.ofPattern("EEE d MMM '·' " + time, locale);
        }
        return f.withZone(zone).format(Instant.ofEpochMilli(startMs)).toUpperCase(locale);
    }
}
