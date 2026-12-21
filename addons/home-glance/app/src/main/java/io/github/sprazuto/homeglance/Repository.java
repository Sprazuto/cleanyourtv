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
    static final long WARN_STALE_MS = 15 * 60_000L;
    static final long QUAKE_STALE_MS = 5 * 60_000L;
    static final long AIR_STALE_MS = 60 * 60_000L;
    static final long RAIN_STALE_MS = 60 * 60_000L;
    static final long FX_STALE_MS = 12 * 3_600_000L;
    static final long RETRY_MS = 15 * 60_000L;
    /** The new sources stay off until the owner picks them — nobody gets a noisy panel by default. */
    static final String[] OPT_IN = {"warn", "quake", "air", "rain", "fx"};
    /** Quake magnitude floors the settings row cycles. */
    static final double[] QUAKE_MINS = {4.0, 4.5, 5.0, 5.5, 6.0};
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
        // The three original sources default on; every newer one is opt-in.
        return on(source, !java.util.Arrays.asList(OPT_IN).contains(source));
    }

    boolean on(String source, boolean def) {
        return prefs().getBoolean("on_" + source, def);
    }

    /** Keyword that makes a BMKG warning "local": province or district; falls back to the city. */
    String warnArea() {
        String s = prefs().getString("warn_area", "");
        return s == null || s.trim().isEmpty() ? city() : s.trim();
    }

    /** The quake magnitude floor as an index into QUAKE_MINS (default 5.0). */
    double quakeMin() {
        int i = prefs().getInt("quake_min", 2);
        return QUAKE_MINS[i < 0 ? 0 : Math.min(i, QUAKE_MINS.length - 1)];
    }

    int quakeMinIndex() {
        int i = prefs().getInt("quake_min", 2);
        return i < 0 ? 0 : Math.min(i, QUAKE_MINS.length - 1);
    }

    /** Optional region word filtering the quake feed ("Maluku", "Jawa"); "" = all of Indonesia. */
    String quakeArea() {
        String s = prefs().getString("quake_area", "");
        return s == null ? "" : s.trim();
    }

    /** The exchange pair as "USDIDR"; anything else falls back to USDIDR. */
    String fxPair() {
        String s = prefs().getString("fx_pair", "USDIDR");
        for (String p : Fx.PAIRS) if (p.equals(s)) return s;
        return "USDIDR";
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
        /** Optional machine-readable marker other readers can draw icons from, e.g. "wmo:61:d". */
        final String icon;

        Turn(String topLine, String word, long startMs, long endMs, int colour, String source) {
            this(topLine, word, startMs, endMs, colour, source, "panel", "", "", "", "");
        }

        private Turn(String topLine, String word, long startMs, long endMs, int colour, String source,
                String kind, String heroTitle, String heroBody, String heroImage, String icon) {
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
            this.icon = icon;
        }

        static Turn chip(String topLine, String word, long startMs, long endMs, int colour, String source,
                String image) {
            return chip(topLine, word, startMs, endMs, colour, source, image, "");
        }

        static Turn chip(String topLine, String word, long startMs, long endMs, int colour, String source,
                String image, String icon) {
            return new Turn(topLine, word, startMs, endMs, colour, source, "chip", "", "", image, icon);
        }

        static Turn hero(String topLine, String title, String body, int colour, String source, String image) {
            return new Turn(topLine, "", 0, 0, colour, source, "hero", title, body, image, "");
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
                out.add(Turn.chip(city(), Weather.temp(json), 0, 0, Weather.COLOUR, "weather", "",
                        "wmo:" + Weather.code(json) + ":" + (Weather.day(json) ? "d" : "n")));
                out.add(Turn.hero("Cuaca · " + city(), line, Weather.days(json, zone), Weather.COLOUR,
                        "weather", ""));
            }
        }
        if (on("prayer")) {
            LocalDate today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate();
            String todayJson = read(prayerFile(today));
            Map<String, String> todayT = Prayer.timings(todayJson);
            Map<String, String> tomorrowT = Prayer.timings(read(prayerFile(today.plusDays(1))));
            String[] next = Prayer.next(todayT, tomorrowT, nowMs, zone, PRAYER_LINGER_MS);
            if (next != null) {
                long start = Long.parseLong(next[1]);
                String clock = DateTimeFormatter.ofPattern("HH.mm").format(
                        Instant.ofEpochMilli(start).atZone(zone));
                out.add(Turn.chip("Sholat", next[0], start, start + PRAYER_LINGER_MS, Prayer.COLOUR,
                        "prayer", ""));
                out.add(Turn.hero("Jadwal sholat hari ini", next[0] + " " + clock,
                        Prayer.schedule(todayT, tomorrowT, next[0]), Prayer.COLOUR, "prayer", ""));
                String hijri = Prayer.hijri(todayJson);
                if (hijri != null) {
                    out.add(Turn.chip("Hijriah", hijri, 0, 0, 0xFFB083F0, "prayer", ""));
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
        if (on("warn")) {
            String xml = read(new File(dir(), "warn.xml"));
            String area = warnArea();
            for (Bmkg.Item item : xml == null ? new ArrayList<Bmkg.Item>() : Bmkg.items(xml)) {
                if (item.pubMs <= 0 || nowMs - item.pubMs > Bmkg.WARN_MAX_AGE_MS) continue;
                if (!Bmkg.local(item, area)) continue;
                out.add(Turn.chip("BMKG · " + ago(nowMs - item.pubMs), Bmkg.warnText(item, 42),
                        item.pubMs, item.pubMs + Bmkg.WARN_MAX_AGE_MS, Bmkg.WARN_COLOUR,
                        "warn", "", "warn:" + item.code));
            }
        }
        if (on("quake")) {
            String json = read(new File(dir(), "quake.json"));
            List<Bmkg.Quake> fresh = Bmkg.filter(
                    json == null ? new ArrayList<Bmkg.Quake>() : Bmkg.quakes(json),
                    quakeMin(), quakeArea());
            if (!fresh.isEmpty()) {
                Bmkg.Quake q = fresh.get(0);
                if (nowMs - q.atMs < Bmkg.QUAKE_WINDOW_MS) {
                    out.add(Turn.chip("Gempa BMKG", Bmkg.quakeText(q),
                            q.atMs, q.atMs + Bmkg.QUAKE_WINDOW_MS, Bmkg.QUAKE_COLOUR,
                            "quake", "", "quake:" + q.id));
                }
            }
        }
        if (on("air")) {
            String text = Air.text(read(new File(dir(), "air.json")));
            if (text != null) {
                out.add(Turn.chip("Udara", text, 0, 0, Air.COLOUR, "air", "", "air"));
            }
        }
        if (on("rain")) {
            Rain.Soon soon = Rain.next(read(new File(dir(), "rain.json")), nowMs, zone);
            if (soon != null) {
                out.add(Turn.chip("Prakiraan", Rain.text(soon, zone), soon.atMs,
                        soon.atMs + 3_600_000L, Rain.COLOUR, "rain", "", "wmo:61:d"));
            }
        }
        if (on("fx")) {
            String text = Fx.text(read(new File(dir(), "fx.json")), fxPair());
            if (text != null) {
                out.add(Turn.chip("Kurs", text, 0, 0, Fx.COLOUR, "fx", "", "fx"));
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
    List<String> due(long nowMs) {
        SharedPreferences p = prefs();
        List<String> due = new ArrayList<>();
        if (on("weather") && due(p, "weather", WEATHER_STALE_MS, nowMs)) due.add("weather");
        if (on("prayer") && due(p, "prayer", PRAYER_STALE_MS, nowMs)) due.add("prayer");
        for (int i = 0; i < News.FEEDS.length; i++) {
            if (on("news") && due(p, "feed" + i, NEWS_STALE_MS, nowMs)) {
                due.add("news");
                break;
            }
        }
        if (on("warn") && due(p, "warn", WARN_STALE_MS, nowMs)) due.add("warn");
        if (on("quake") && due(p, "quake", QUAKE_STALE_MS, nowMs)) due.add("quake");
        if (on("air") && due(p, "air", AIR_STALE_MS, nowMs)) due.add("air");
        if (on("rain") && due(p, "rain", RAIN_STALE_MS, nowMs)) due.add("rain");
        if (on("fx") && due(p, "fx", FX_STALE_MS, nowMs)) due.add("fx");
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
        List<String> due = due(nowMs);
        boolean changed = false;
        double[] at = null; // resolved lazily: geocoded once, shared by weather/air/rain
        if (due.contains("weather")) {
            try {
                if (at == null) at = latLon(fetch);
                String json = fetch.get(Weather.forecastUrl(at[0], at[1]));
                if (Weather.current(json) == null) throw new Fetch.Error("Not a forecast");
                write(new File(dir(), "weather.json"), json);
                ok("weather", nowMs);
                changed = true;
            } catch (Fetch.Error e) {
                bad("weather", nowMs);
            }
        }
        if (due.contains("prayer")) {
            try {
                ZoneId zone = ZoneId.systemDefault();
                LocalDate today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate();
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
        if (due.contains("news")) {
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
        if (due.contains("warn")) {
            try {
                String xml = fetch.get(Bmkg.feedUrl());
                write(new File(dir(), "warn.xml"), xml);
                ok("warn", nowMs);
                changed = true;
            } catch (Fetch.Error e) {
                bad("warn", nowMs);
            }
        }
        if (due.contains("quake")) {
            try {
                String json = fetch.get(Bmkg.quakeUrl());
                if (Bmkg.quakes(json).isEmpty()) throw new Fetch.Error("No quakes");
                write(new File(dir(), "quake.json"), json);
                ok("quake", nowMs);
                changed = true;
            } catch (Fetch.Error e) {
                bad("quake", nowMs);
            }
        }
        if (due.contains("air")) {
            try {
                if (at == null) at = latLon(fetch);
                String json = fetch.get(Air.url(at[0], at[1]));
                if (Air.aqi(json) < 0) throw new Fetch.Error("No AQI");
                write(new File(dir(), "air.json"), json);
                ok("air", nowMs);
                changed = true;
            } catch (Fetch.Error e) {
                bad("air", nowMs);
            }
        }
        if (due.contains("rain")) {
            try {
                if (at == null) at = latLon(fetch);
                String json = fetch.get(Rain.url(at[0], at[1]));
                write(new File(dir(), "rain.json"), json);
                ok("rain", nowMs);
                changed = true;
            } catch (Fetch.Error e) {
                bad("rain", nowMs);
            }
        }
        if (due.contains("fx")) {
            try {
                String json = fetch.get(Fx.url(fxPair()));
                if (Double.isNaN(Fx.rate(json, fxPair()))) throw new Fetch.Error("No rate");
                write(new File(dir(), "fx.json"), json);
                ok("fx", nowMs);
                changed = true;
            } catch (Fetch.Error e) {
                bad("fx", nowMs);
            }
        }
        prefs().edit().putLong("last_run", nowMs).apply();
        return changed;
    }

    /** The saved position, geocoding the city once when it was never resolved. */
    private double[] latLon(Fetch fetch) throws Fetch.Error {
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
        return new double[] {lat, lon};
    }

    /** For the footer: when a fetch last ran, and the most recent failure's source, if any. */
    String footer(long nowMs) {
        long last = prefs().getLong("last_run", 0);
        return last == 0 ? "never" : ago(nowMs - last);
    }

    static String ago(long ms) {
        long min = ms / 60_000L;
        if (min < 1) return "baru saja";
        if (min < 60) return min + " mnt lalu";
        long h = min / 60;
        if (h < 24) return h + " jam lalu";
        return (h / 24) + " hari lalu";
    }
}
