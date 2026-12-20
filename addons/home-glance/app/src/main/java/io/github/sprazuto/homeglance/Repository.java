package io.github.sprazuto.homeglance;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Settings (SharedPreferences) plus the last good copy of each feed (files). The panel's rows are built from
 * the copies, never from the network: a fetch that fails or answers rubbish leaves the old copy, so Home keeps
 * showing what it showed. All file work happens on the background thread.
 */
final class Repository {
    static final String PREFS = "glance";
    static final String DEF_CITY = "Bandung";
    static final String DEF_COUNTRY = "Indonesia";

    // Stale ages: how long a good copy serves before a refresh, and how soon a failed fetch is retried.
    static final long WEATHER_STALE_MS = 45 * 60_000L;
    static final long PRAYER_STALE_MS = 12 * 3_600_000L;
    static final long NEWS_STALE_MS = 30 * 60_000L;
    static final long RETRY_MS = 15 * 60_000L;
    /** The prayer's bar stays up a little past its start, through the adhan. */
    static final long PRAYER_LINGER_MS = 20 * 60_000L;

    private final Context ctx;

    Repository(Context ctx) {
        this.ctx = ctx;
    }

    SharedPreferences prefs() {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    File dir() {
        return new File(ctx.getFilesDir(), "glance");
    }

    String city() {
        return prefs().getString("city", DEF_CITY);
    }

    String country() {
        return prefs().getString("country", DEF_COUNTRY);
    }

    boolean on(String source) {
        return prefs().getBoolean("on_" + source, true);
    }

    void setCity(String city, String country) {
        prefs().edit().putString("city", city).putString("country", country)
                .remove("lat").remove("lon").apply();
    }

    /** Seconds the launcher holds each row before the next; the contract's floor is 10. */
    int turnSeconds() {
        return 10;
    }

    static final class Turn {
        final String topLine;
        final String word;
        final long startMs;
        final long endMs;
        final int colour;
        final String source;
        /** "chip" (the always-on pills), "hero" (the big card) or "panel" (the rotating line). */
        final String kind;
        final String heroTitle;
        final String heroBody;
        /** An icon the launcher draws, served by the provider at content://<authority>/img/<name>. */
        final String heroImage;

        Turn(String topLine, String word, long startMs, long endMs, int colour, String source) {
            this(topLine, word, startMs, endMs, colour, source, "panel", "", "", "");
        }

        private Turn(String topLine, String word, long startMs, long endMs, int colour, String source,
                String kind, String heroTitle, String heroBody, String heroImage) {
            this.topLine = topLine;
            this.word = word;
            this.startMs = startMs;
            this.endMs = endMs;
            this.colour = colour;
            this.source = source;
            this.kind = kind;
            this.heroTitle = heroTitle;
            this.heroBody = heroBody;
            this.heroImage = heroImage;
        }

        static Turn chip(String topLine, String word, long startMs, long endMs, int colour, String source,
                String image) {
            return new Turn(topLine, word, startMs, endMs, colour, source, "chip", "", "", image);
        }

        static Turn hero(String topLine, String title, String body, int colour, String source, String image) {
            return new Turn(topLine, "", 0, 0, colour, source, "hero", title, body, image);
        }
    }

    /**
     * The rows the provider serves: chips stay pinned (weather temp, the next prayer counted down, the
     * Hijri date), heroes rotate in the big card (the three-day forecast, today's full prayer list, the
     * feeds' top stories), and nothing lands in the small rotating panel any more.
     */
    List<Turn> turns(long nowMs) {
        List<Turn> out = new ArrayList<>();
        ZoneId zone = ZoneId.systemDefault();
        if (on("weather")) {
            String json = read(new File(dir(), "weather.json"));
            String line = Weather.current(json);
            if (line != null) {
                String icon = Icons.uri(ctx, "w" + Weather.code(json), Weather.emoji(Weather.code(json)));
                out.add(Turn.chip(city(), Weather.temp(json), 0, 0, Weather.COLOUR, "weather", icon));
                out.add(Turn.hero("Cuaca · " + city(), line, Weather.days(json, zone), Weather.COLOUR,
                        "weather", icon));
            }
        }
        if (on("prayer")) {
            LocalDate today = LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), zone);
            String todayJson = read(prayerFile(today));
            Map<String, String> todayT = Prayer.timings(todayJson);
            Map<String, String> tomorrowT = Prayer.timings(read(prayerFile(today.plusDays(1))));
            String[] next = Prayer.next(todayT, tomorrowT, nowMs, zone);
            if (next != null) {
                long start = Long.parseLong(next[1]);
                String clock = DateTimeFormatter.ofPattern("HH.mm").format(
                        Instant.ofEpochMilli(start).atZone(zone));
                String icon = Icons.uri(ctx, "p" + next[0], Prayer.emoji(next[0]));
                out.add(Turn.chip("Sholat", next[0], start, start + PRAYER_LINGER_MS, Prayer.COLOUR,
                        "prayer", icon));
                out.add(Turn.hero("Jadwal sholat hari ini", next[0] + " " + clock,
                        Prayer.schedule(todayT, tomorrowT, next[0]), Prayer.COLOUR, "prayer", icon));
                String hijri = Prayer.hijri(todayJson);
                if (hijri != null) {
                    out.add(Turn.chip("Hijriah", hijri, 0, 0, 0xFFB083F0, "prayer",
                            Icons.uri(ctx, "hijri", "🌙")));
                }
            }
        }
        if (on("news")) {
            for (int i = 0; i < News.FEEDS.length; i++) {
                String xml = read(feedFile(i));
                if (xml == null) continue;
                List<String> titles = News.titles(xml, 2);
                if (titles.isEmpty()) continue;
                out.add(Turn.hero(News.channel(xml, "News"), titles.get(0),
                        titles.size() > 1 ? titles.get(1) : "", News.COLOUR, "news", ""));
            }
        }
        return out;
    }

    static File prayerFile(File dir, LocalDate day) {
        return new File(dir, "prayer-" + day + ".json");
    }

    private File prayerFile(LocalDate day) {
        return prayerFile(dir(), day);
    }

    static File feedFile(File dir, int index) {
        return new File(dir, "feed-" + index + ".xml");
    }

    private File feedFile(int index) {
        return feedFile(dir(), index);
    }

    private static String read(File file) {
        try {
            return file.isFile() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static void write(File file, String text) {
        try {
            dir(file);
            File part = new File(file.getParentFile(), file.getName() + ".part");
            Files.write(part.toPath(), text.getBytes(StandardCharsets.UTF_8));
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }

    private static void dir(File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("no dir");
    }

    /** Which sources need a fetch: a good copy past its stale age, or a failure past the retry wait. */
    boolean[] due(long nowMs) {
        SharedPreferences p = prefs();
        boolean[] due = new boolean[3];
        due[0] = on("weather") && due(p, "weather", WEATHER_STALE_MS, nowMs);
        due[1] = on("prayer") && due(p, "prayer", PRAYER_STALE_MS, nowMs);
        for (int i = 0; i < News.FEEDS.length; i++) {
            due[2] |= on("news") && due(p, "feed" + i, NEWS_STALE_MS, nowMs);
        }
        return due;
    }

    private static boolean due(SharedPreferences p, String key, long staleMs, long nowMs) {
        return nowMs - p.getLong("ok_" + key, 0) >= staleMs
                && nowMs - p.getLong("bad_" + key, 0) >= RETRY_MS;
    }

    private void ok(String key, long nowMs) {
        prefs().edit().putLong("ok_" + key, nowMs).apply();
    }

    private void bad(String key, long nowMs) {
        prefs().edit().putLong("bad_" + key, nowMs).apply();
    }

    /**
     * Fetch whatever {@link #due} says is stale; returns whether any copy changed so the provider can tell Home.
     * The city name is geocoded once and kept in prefs until the city changes.
     */
    boolean refresh(Fetch fetch, long nowMs) {
        boolean[] due = due(nowMs);
        boolean changed = false;
        if (due[0]) {
            try {
                SharedPreferences p = prefs();
                double lat = Double.longBitsToDouble(p.getLong("lat", Double.doubleToRawLongBits(Double.NaN)));
                double lon = Double.longBitsToDouble(p.getLong("lon", Double.doubleToRawLongBits(Double.NaN)));
                if (Double.isNaN(lat) || Double.isNaN(lon)) {
                    double[] found = Weather.geocode(fetch.get(Weather.geocodeUrl(city())));
                    if (found == null) throw new Fetch.Error("City not found");
                    lat = found[0];
                    lon = found[1];
                    p.edit().putLong("lat", Double.doubleToRawLongBits(lat))
                            .putLong("lon", Double.doubleToRawLongBits(lon)).apply();
                }
                String json = fetch.get(Weather.forecastUrl(lat, lon));
                if (Weather.current(json) == null) throw new Fetch.Error("Not a forecast");
                write(new File(dir(), "weather.json"), json);
                ok("weather", nowMs);
                changed = true;
            } catch (Fetch.Error e) {
                bad("weather", nowMs);
            }
        }
        if (due[1]) {
            try {
                ZoneId zone = ZoneId.systemDefault();
                LocalDate today = LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), zone);
                boolean any = false;
                for (int d = 0; d < 2; d++) {
                    LocalDate day = today.plusDays(d);
                    String json = fetch.get(Prayer.timingsUrl(city(), country(), day));
                    if (Prayer.timings(json).isEmpty()) throw new Fetch.Error("Not timings");
                    write(prayerFile(day), json);
                    any = true;
                }
                ok("prayer", nowMs);
                changed |= any;
            } catch (Fetch.Error e) {
                bad("prayer", nowMs);
            }
        }
        if (due[2]) {
            for (int i = 0; i < News.FEEDS.length; i++) {
                try {
                    String xml = fetch.get(News.FEEDS[i]);
                    if (News.titles(xml, 1).isEmpty()) throw new Fetch.Error("No items");
                    write(feedFile(i), xml);
                    ok("feed" + i, nowMs);
                    changed = true;
                } catch (Fetch.Error e) {
                    bad("feed" + i, nowMs);
                }
            }
        }
        prefs().edit().putLong("last_run", nowMs).apply();
        return changed;
    }

    /** For the footer: when a fetch last ran, and the most recent failure's source, if any. */
    String footer(long nowMs) {
        long last = prefs().getLong("last_run", 0);
        return last == 0 ? "never" : ago(nowMs - last);
    }

    static String ago(long ms) {
        long min = ms / 60_000L;
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        long h = min / 60;
        if (h < 24) return h + " h ago";
        return (h / 24) + " d ago";
    }
}
