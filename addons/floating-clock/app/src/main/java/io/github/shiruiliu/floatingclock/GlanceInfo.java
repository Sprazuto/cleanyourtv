package io.github.shiruiliu.floatingclock;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads exported /turns rows for the overlay's dynamic info: Home Glance's prayer and weather
 * chips plus its newer sources (BMKG warnings, quakes, air, rain, FX, headlines) and Game Day's
 * next match or event. Both providers are exported without a permission and hold only what
 * Home shows anyway, so this needs no new permission and no network. An absent provider or
 * empty rows leave the overlay as a plain clock — graceful degradation.
 */
final class GlanceInfo {

    private static final Uri TURNS = Uri.parse("content://io.github.sprazuto.homeglance.turns/turns");
    private static final Uri GAMES = Uri.parse("content://io.github.justinnewman.gameday.games/turns");

    /** A new-source row the pill may turn into an island segment. */
    static final class Row {
        /** The provider's source name: "warn", "quake", "air", "rain", "fx", "news". */
        final String source;
        final String text;
        /** Validity window: 0 means static; rows past end_ms are dropped as stale. */
        final long startMs;
        final long endMs;
        /** The icon marker ("wmo:…:d", "warn:<code>", "quake:<id>"), or "" for the source's icon. */
        final String icon;
        /** The dedup key for flashes, or "" (always new). */
        final String key;

        Row(String source, String text, long startMs, long endMs, String icon, String key) {
            this.source = source;
            this.text = text;
            this.startMs = startMs;
            this.endMs = endMs;
            this.icon = icon;
            this.key = key;
        }
    }

    /** What the pill needs: the next prayer's window, the weather line, the next game-day
     * event, and any newer source rows. */
    static final class Info {
        final String prayerName;
        final long prayerStartMs;
        final long prayerEndMs;
        final String weather;
        /** The weather row's "icon" marker, e.g. "wmo:61:d" (WMO code + day/night). */
        final String weatherIcon;
        /** Game Day's next event label, or null. */
        final String event;
        final long eventStartMs;
        final long eventEndMs;
        final List<Row> rows;

        Info(String prayerName, long prayerStartMs, long prayerEndMs, String weather,
                String weatherIcon, String event, long eventStartMs, long eventEndMs,
                List<Row> rows) {
            this.prayerName = prayerName;
            this.prayerStartMs = prayerStartMs;
            this.prayerEndMs = prayerEndMs;
            this.weather = weather;
            this.weatherIcon = weatherIcon;
            this.event = event;
            this.eventStartMs = eventStartMs;
            this.eventEndMs = eventEndMs;
            this.rows = rows;
        }
    }

    private GlanceInfo() {
    }

    /** Queries both providers; returns null when neither is installed or answers anything. */
    static Info read(Context ctx) {
        String prayerName = null, weather = null, weatherIcon = "", event = null;
        long start = 0, end = 0, eventStart = 0, eventEnd = 0;
        List<Row> rows = new ArrayList<>();
        try (Cursor c = ctx.getContentResolver().query(TURNS, null, null, null, null)) {
            if (c != null) {
                int word = c.getColumnIndex("word");
                int startMs = c.getColumnIndex("start_ms");
                int endMs = c.getColumnIndex("end_ms");
                int calendar = c.getColumnIndex("calendar");
                int icon = c.getColumnIndex("icon");
                int topLine = c.getColumnIndex("top_line");
                int heroTitle = c.getColumnIndex("hero_title");
                int kind = c.getColumnIndex("kind");
                while (c.moveToNext()) {
                    String cal = calendar < 0 ? "" : c.getString(calendar);
                    if ("prayer".equals(cal) && prayerName == null
                            && startMs >= 0 && c.getLong(startMs) > 0 && c.getLong(endMs) > 0) {
                        prayerName = c.getString(word);
                        start = c.getLong(startMs);
                        end = c.getLong(endMs);
                    } else if ("weather".equals(cal) && weather == null) {
                        weather = c.getString(word);
                        weatherIcon = icon < 0 || c.getString(icon) == null ? "" : c.getString(icon);
                    } else if ("warn".equals(cal) || "quake".equals(cal) || "air".equals(cal)
                            || "rain".equals(cal) || "fx".equals(cal)) {
                        String k = kind < 0 ? "" : c.getString(kind);
                        if (!"chip".equals(k)) continue;
                        String ic = icon < 0 || c.getString(icon) == null ? "" : c.getString(icon);
                        String key = ic.contains(":") ? ic : cal + ":" + c.getString(word);
                        rows.add(new Row(cal, c.getString(word), c.getLong(startMs),
                                c.getLong(endMs), ic, key));
                    } else if ("news".equals(cal)) {
                        String k = kind < 0 ? "" : c.getString(kind);
                        if (!"hero".equals(k) || heroTitle < 0) continue;
                        String title = c.getString(heroTitle);
                        if (title == null || title.isEmpty()) continue;
                        String channel = topLine < 0 ? "" : c.getString(topLine);
                        rows.add(new Row("news", title, 0, 0, "news",
                                "news:" + channel + ":" + title));
                    }
                }
            }
        } catch (RuntimeException providerGone) {
            // home-glance is not installed: try the games provider below
        }
        try (Cursor c = ctx.getContentResolver().query(GAMES, null, null, null, null)) {
            if (c != null) {
                int word = c.getColumnIndex("word");
                int startMs = c.getColumnIndex("start_ms");
                int endMs = c.getColumnIndex("end_ms");
                while (c.moveToNext()) {
                    if (event == null && startMs >= 0 && c.getLong(startMs) > 0) {
                        event = c.getString(word);
                        eventStart = c.getLong(startMs);
                        eventEnd = endMs < 0 ? 0 : c.getLong(endMs);
                    }
                }
            }
        } catch (RuntimeException providerGone) {
            // game-day is not installed
        }
        if (prayerName == null && weather == null && event == null && rows.isEmpty()) return null;
        return new Info(prayerName, start, end, weather, weatherIcon, event, eventStart,
                eventEnd, rows);
    }
}
