package io.github.sprazuto.homeglance;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Aladhan's timingsByCity, method 20 (Kemenag, Indonesia). The day's five prayers are kept in order; the row
 * the panel counts down to is the first one still ahead of the clock, or tomorrow's Subuh once Isya has passed.
 * Sunrise is not a prayer and is left out.
 */
final class Prayer {
    static final int COLOUR = 0xFF2BB673;
    /** Aladhan key → the name the panel counts down to, in order. */
    static final Map<String, String> NAMES = new LinkedHashMap<>();
    static {
        NAMES.put("Fajr", "Subuh");
        NAMES.put("Dhuhr", "Dzuhur");
        NAMES.put("Asr", "Ashar");
        NAMES.put("Maghrib", "Maghrib");
        NAMES.put("Isha", "Isya");
    }

    private Prayer() {
    }

    static String timingsUrl(String city, String country, LocalDate day) {
        return "https://api.aladhan.com/v1/timingsByCity/" + day.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
                + "?city=" + enc(city)
                + "&country=" + enc(country)
                + "&method=20";
    }

    /** Prayer name → "HH:mm" for one day's answer, in NAME order; empty when the answer is not timings. */
    static Map<String, String> timings(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            JSONObject timings = new JSONObject(json).optJSONObject("data");
            timings = timings == null ? null : timings.optJSONObject("timings");
            if (timings == null) return out;
            for (String key : NAMES.keySet()) {
                String value = timings.optString(key, "");
                // "04:35" or "04:35 (WIB)" — keep the clock only.
                if (value.length() >= 5) out.put(key, value.substring(0, 5));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /**
     * The next prayer at {@code now}: name and its epoch milliseconds in {@code zone}, or null. Today's times
     * come first; once they have all passed, tomorrow's Subuh answers.
     */
    static String[] next(Map<String, String> today, Map<String, String> tomorrow, long nowMs, ZoneId zone) {
        return next(today, tomorrow, nowMs, zone, 0);
    }

    /**
     * Same, but a prayer stays the answer for {@code lingerMs} past its start so the azan window
     * is still the current prayer, not the next one.
     */
    static String[] next(Map<String, String> today, Map<String, String> tomorrow, long nowMs,
            ZoneId zone, long lingerMs) {
        LocalDate todayDate = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate();
        String[] hit = nextOn(today, todayDate, nowMs, zone, lingerMs);
        if (hit != null) return hit;
        return nextOn(tomorrow, todayDate.plusDays(1), nowMs, zone, lingerMs);
    }

    private static String[] nextOn(Map<String, String> timings, LocalDate day, long nowMs, ZoneId zone,
            long lingerMs) {
        if (timings == null) return null;
        Iterator<Map.Entry<String, String>> it = timings.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, String> e = it.next();
            LocalTime time;
            try {
                time = LocalTime.parse(e.getValue());
            } catch (Exception bad) {
                continue;
            }
            long ms = LocalDateTime.of(day, time).atZone(zone).toInstant().toEpochMilli();
            if (ms + lingerMs > nowMs) return new String[] {NAMES.get(e.getKey()), String.valueOf(ms)};
        }
        return null;
    }

    /** "12 Dzulqa'dah 1447" — the Hijri date a timings answer carries, or null. */
    static String hijri(String json) {
        try {
            JSONObject hijri = new JSONObject(json).optJSONObject("data");
            hijri = hijri == null ? null : hijri.optJSONObject("date");
            hijri = hijri == null ? null : hijri.optJSONObject("hijri");
            if (hijri == null) return null;
            JSONObject month = hijri.optJSONObject("month");
            String name = month == null ? "" : month.optString("en", "");
            if (name.isEmpty()) return null;
            return hijri.optString("day") + " " + name + " " + hijri.optString("year");
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * "Subuh 04.35 · Dzuhur 11.47 · Ashar 14.51 · Maghrib 17.58 · Isya 19.12" — today's full list for the
     * hero card, with tomorrow's Subuh added when that is the prayer being counted down.
     */
    static String schedule(Map<String, String> today, Map<String, String> tomorrow, String nextName) {
        StringBuilder out = new StringBuilder();
        appendAll(out, today);
        if ("Subuh".equals(nextName) && tomorrow != null && !tomorrow.isEmpty()) {
            String fajr = tomorrow.values().iterator().next();
            if (out.length() > 0) out.append(" · ");
            out.append("besok ").append(dot(fajr));
        }
        return out.toString();
    }

    private static void appendAll(StringBuilder out, Map<String, String> timings) {
        if (timings == null) return;
        for (Map.Entry<String, String> e : timings.entrySet()) {
            if (out.length() > 0) out.append(" · ");
            out.append(NAMES.get(e.getKey())).append(' ').append(dot(e.getValue()));
        }
    }

    private static String dot(String hhmm) {
        return hhmm.replace(':', '.');
    }

    /** Percent-encoding without the API-33 Charset overload; UTF-8 never throws. */
    private static String enc(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            return text;
        }
    }
}
