package io.github.sprazuto.homeglance;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * BMKG open data, no key (data.bmkg.go.id / bmkg.go.id, attribution required): the recent
 * M5+ earthquake list and the active severe-weather nowcast feed. Both are small public
 * documents. The nowcast RSS already carries the affected districts and the validity window
 * inside its item description, so one fetch is enough — no per-alert detail calls.
 * Parsing lives here, pure Java, so the JVM tests cover it.
 */
final class Bmkg {
    static final int QUAKE_COLOUR = 0xFFEF6C00;
    static final int WARN_COLOUR = 0xFFFFB300;
    /** Warnings leave the feed when they end; keep a shown one at most this long anyway. */
    static final long WARN_MAX_AGE_MS = 6 * 3_600_000L;
    /** A fresh quake keeps its segment for an hour. */
    static final long QUAKE_WINDOW_MS = 3_600_000L;

    private Bmkg() {
    }

    static String quakeUrl() {
        return "https://data.bmkg.go.id/DataMKG/TEWS/gempaterkini.json";
    }

    static String feedUrl() {
        return "https://www.bmkg.go.id/alerts/nowcast/id/rss.xml";
    }

    // --- earthquakes ---

    static final class Quake {
        /** The DateTime string: unique per event, doubles as the dedup key. */
        final String id;
        final double mag;
        /** BMKG's own region text, e.g. "201 km BaratDaya SERAMBAGIANTIMUR-MALUKU". */
        final String region;
        final long atMs;
        /** BMKG's felt report ("III Morowali") or "" when nobody reported it. */
        final String felt;

        Quake(String id, double mag, String region, long atMs, String felt) {
            this.id = id;
            this.mag = mag;
            this.region = region;
            this.atMs = atMs;
            this.felt = felt;
        }
    }

    /** Every event in gempaterkini.json, newest first. Magnitudes arrive as "5,9". */
    static List<Quake> quakes(String json) {
        List<Quake> out = new ArrayList<>();
        try {
            JSONArray list = new JSONObject(json).getJSONObject("Infogempa").getJSONArray("gempa");
            for (int i = 0; i < list.length(); i++) {
                JSONObject g = list.getJSONObject(i);
                long at = instant(g.optString("DateTime", ""));
                String id = g.optString("DateTime", "");
                if (id.isEmpty()) continue;
                out.add(new Quake(id, mag(g.optString("Magnitude", "")),
                        g.optString("Wilayah", ""), at, g.optString("Dirasakan", "")));
            }
        } catch (Exception e) {
            return out;
        }
        return out;
    }

    /** The quakes at or above minMag whose region mentions area ("" = anywhere). */
    static List<Quake> filter(List<Quake> all, double minMag, String area) {
        List<Quake> out = new ArrayList<>();
        String needle = norm(area);
        for (Quake q : all) {
            if (q.mag < minMag) continue;
            if (!needle.isEmpty() && !norm(q.region).contains(needle)) continue;
            out.add(q);
        }
        return out;
    }

    /** "M5,9 · 201 km BaratDaya SERAMBAGIANTIMUR" — magnitude as BMKG writes it, region verbatim. */
    static String quakeText(Quake q) {
        return "M" + mag(q.mag) + " · " + q.region;
    }

    /** "5,9" with BMKG's comma decimal. */
    static String mag(double m) {
        return String.format(Locale.US, "%.1f", m).replace('.', ',');
    }

    private static double mag(String s) {
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long instant(String iso) {
        try {
            // "2026-12-19T06:03:03+00:00"
            return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
                    .parse(iso).getTime();
        } catch (ParseException | NullPointerException e) {
            return 0;
        }
    }

    // --- severe-weather nowcast (CAP RSS) ---

    static final class Item {
        /** The alert code inside the link: "…/CJB20261221004_alert.xml" → "CJB20261221004". */
        final String code;
        /** "Hujan Lebat disertai Petir di Jawa Barat". */
        final String title;
        /** District list and the validity window, straight from BMKG's description. */
        final String desc;
        final long pubMs;

        Item(String code, String title, String desc, long pubMs) {
            this.code = code;
            this.title = title;
            this.desc = desc;
            this.pubMs = pubMs;
        }
    }

    /** The feed's active warnings, in feed order. */
    static List<Item> items(String xml) {
        List<Item> out = new ArrayList<>();
        int from = 0;
        while (true) {
            int open = xml.indexOf("<item", from);
            if (open < 0) break;
            int close = xml.indexOf("</item>", open);
            if (close < 0) break;
            String item = xml.substring(open, close);
            String title = News.tag(item, "title");
            String link = News.tag(item, "link");
            String code = link.endsWith("_alert.xml")
                    ? link.substring(link.lastIndexOf('/') + 1, link.length() - 10) : "";
            out.add(new Item(code, title, News.tag(item, "description"),
                    pubDate(News.tag(item, "pubDate"))));
            from = close + 7;
        }
        return out;
    }

    /** True when the warning is local: the title (province) or the district list mentions area. */
    static boolean local(Item item, String area) {
        String needle = norm(area);
        if (needle.isEmpty()) return true; // no area configured: the feed is already the "local" choice
        return norm(item.title).contains(needle) || norm(item.desc).contains(needle);
    }

    /** "Hujan Lebat di Jawa Barat" shortened for the chip, capped at max chars. */
    static String warnText(Item item, int max) {
        String t = item.title.replace("Peringatan Dini Cuaca: ", "").trim();
        return t.length() <= max ? t : t.substring(0, max - 1).trim() + "…";
    }

    /** RFC 1123 "Mon, 21 Dec 2026 19:08:00 +0800" → ms; 0 when unparseable. */
    static long pubDate(String rfc) {
        try {
            Date d = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US)
                    .parse(rfc);
            return d == null ? 0 : d.getTime();
        } catch (ParseException | NullPointerException e) {
            return 0;
        }
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
