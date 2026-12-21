package io.github.shiruiliu.floatingclock;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * The owner's own reminders, stored in prefs as "HH:mm label;HH:mm label" — daily, no date, no
 * network. The pill shows the bell + time for the 60 minutes before one, then the bell + label for
 * LINGER_MINUTES after it rings. Pure parsing and clock math so the unit tests stay plain JUnit.
 */
final class Reminders {

    /** How long before a reminder its countdown appears, and how long it rings afterwards. */
    static final long COUNTDOWN_MS = 60 * 60_000L;
    static final long LINGER_MS = 10 * 60_000L;

    static final class Entry {
        final int minuteOfDay;
        final String label;

        Entry(int minuteOfDay, String label) {
            this.minuteOfDay = minuteOfDay;
            this.label = label;
        }
    }

    private Reminders() {
    }

    /** Parses "HH:mm label;HH:mm label"; malformed pieces are skipped, never fatal. */
    static List<Entry> parse(String stored) {
        List<Entry> out = new ArrayList<>();
        if (stored == null) return out;
        for (String piece : stored.split(";")) {
            piece = piece.trim();
            if (piece.length() < 5) continue;
            int space = piece.indexOf(' ');
            String time = space < 0 ? piece : piece.substring(0, space);
            String label = space < 0 ? "" : Emoji.clip(piece.substring(space + 1).trim(), 14);
            try {
                LocalTime t = LocalTime.parse(time);
                out.add(new Entry(t.getHour() * 60 + t.getMinute(), label));
            } catch (java.time.format.DateTimeParseException bad) {
                // skip malformed entry
            }
        }
        return out;
    }

    /** Serialises entries back to the stored string form. */
    static String store(List<Entry> entries) {
        StringBuilder b = new StringBuilder();
        for (Entry e : entries) {
            if (b.length() > 0) b.append(';');
            b.append(String.format(java.util.Locale.ROOT, "%02d:%02d", e.minuteOfDay / 60,
                    e.minuteOfDay % 60));
            if (!e.label.isEmpty()) b.append(' ').append(e.label);
        }
        return b.toString();
    }

    /**
     * The reminder the pill should show now, or null: one starts within COUNTDOWN_MS, or one rang
     * less than LINGER_MS ago. The soonest match wins.
     */
    static Entry next(List<Entry> entries, long nowMs, ZoneId zone) {
        Entry best = null;
        long bestDelta = Long.MAX_VALUE;
        for (Entry e : entries) {
            long at = at(e, nowMs, zone);
            long delta = at - nowMs; // >0 upcoming, <0 already ringing
            if (delta > COUNTDOWN_MS || delta < -LINGER_MS) continue;
            if (Math.abs(delta) < Math.abs(bestDelta)) {
                best = e;
                bestDelta = delta;
            }
        }
        return best;
    }

    /** The next (or current) occurrence of a daily reminder, in epoch ms. */
    static long at(Entry e, long nowMs, ZoneId zone) {
        java.time.ZonedDateTime now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone);
        java.time.ZonedDateTime at = now.withHour(e.minuteOfDay / 60)
                .withMinute(e.minuteOfDay % 60).withSecond(0).withNano(0);
        if (at.toInstant().toEpochMilli() < nowMs - LINGER_MS) at = at.plusDays(1);
        return at.toInstant().toEpochMilli();
    }

    static String timeText(long atMs, ZoneId zone, boolean hour24) {
        return java.time.format.DateTimeFormatter.ofPattern(hour24 ? "HH:mm" : "h:mm")
                .format(java.time.Instant.ofEpochMilli(atMs).atZone(zone));
    }
}
