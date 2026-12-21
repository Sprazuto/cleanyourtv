package io.github.sprazuto.homeglance;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Rain chances from the same keyless Open-Meteo forecast: the next hours'
 * precipitation_probability. A probability, never a promise — the chip keeps the percent.
 */
final class Rain {
    static final int COLOUR = 0xFF4FC3F7;
    /** Below this chance the next hours count as dry and no row is served. */
    static final int THRESHOLD = 40;
    /** How far ahead the forecast looks. */
    static final int HOURS = 12;

    private Rain() {
    }

    static String url(double lat, double lon) {
        return String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&hourly=precipitation_probability&forecast_days=2&timezone=auto",
                lat, lon);
    }

    static final class Soon {
        final int prob;
        final long atMs;

        Soon(int prob, long atMs) {
            this.prob = prob;
            this.atMs = atMs;
        }
    }

    /**
     * The first hour inside HOURS whose probability reaches THRESHOLD, at or after nowMs;
     * null when the window stays dry or the answer is malformed.
     */
    static Soon next(String json, long nowMs, ZoneId zone) {
        try {
            JSONObject hourly = new JSONObject(json).optJSONObject("hourly");
            if (hourly == null) return null;
            JSONArray times = hourly.optJSONArray("time");
            JSONArray probs = hourly.optJSONArray("precipitation_probability");
            if (times == null || probs == null) return null;
            for (int i = 0; i < times.length(); i++) {
                long at = LocalDateTime.parse(times.getString(i)).atZone(zone).toInstant()
                        .toEpochMilli();
                if (at < nowMs - 30 * 60_000L) continue;   // the hour still in progress counts
                if (at > nowMs + HOURS * 3_600_000L) break;
                int prob = probs.optInt(i, -1);
                if (prob >= THRESHOLD) return new Soon(prob, at);
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** "Hujan 80% · 20.00" — the percent is the chance, the clock the first wet hour. */
    static String text(Soon s, ZoneId zone) {
        return "Hujan " + s.prob + "% · " + DateTimeFormatter.ofPattern("HH.mm")
                .format(Instant.ofEpochMilli(s.atMs).atZone(zone));
    }
}
