package io.github.shiruiliu.floatingclock;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What the overlay pill shows beside the clock, and when. Pure logic kept separate so the
 * thresholds are unit-testable. The clock itself is always on the left; the info slot sits on the
 * right. Three layouts: STYLE_ROTATE turns one item at a time, STYLE_TOGETHER draws up to
 * MAX_TOGETHER items side by side, and STYLE_ISLAND behaves like a dynamic island — the pill is a
 * bare clock until something new or urgent arrives (handled by Island, which needs the full
 * candidate list from candidates()).
 *
 * Sources: the glance provider's prayer and weather rows, plus extra Displays the caller gathers —
 * a live or upcoming calendar event, a reminder, the newest notification, the Wi-Fi icon, storage.
 * Each Display carries a priority; the azan, when due, always takes the slot alone. With a single
 * quiet source (just weather) the legacy rhythm holds: it appears for the last WEATHER_SECONDS of
 * each minute. With more sources all of them rotate one SLOT_MS each. ITEMS_* filters only the
 * provider's prayer/weather rows; every other source has its own toggle.
 * Dynamic info off, or nothing to show: the pill stays a plain clock.
 */
final class InfoMode {

    /** How long before the prayer its icon + time appears: 60 minutes. */
    static final long COUNTDOWN_MS = 60 * 60_000L;
    /** Island approach beats: inside NEAR_MS the beats quicken; inside COUNT_MS a persistent
     *  mm:ss countdown segment takes over; at the moment a NOTICE_MS salient flash plays. */
    static final long NEAR_MS = 30 * 60_000L;
    static final long COUNT_MS = 10 * 60_000L;
    static final long BEAT_FAR_MS = 15 * 60_000L;
    static final long BEAT_NEAR_MS = 5 * 60_000L;
    static final long NOTICE_MS = 30_000L;
    /** The weather shows during the last seconds of each minute when it is the only source. */
    static final long WEATHER_SECONDS = 10;
    /** Each candidate's share of the rotation while several sources are live — at least the
     *  ten seconds a glance needs to be read. */
    static final long SLOT_MS = 10_000L;
    /** The most items the side-by-side style draws. */
    static final int MAX_TOGETHER = 3;

    static final int WEATHER = 1;
    static final int PRAYER = 2;
    static final int AZAN = 3;
    static final int NOTIFY = 4;
    static final int EVENT = 5;
    static final int REMINDER = 6;
    static final int WIFI = 7;
    static final int STORAGE = 8;
    static final int WARN = 9;
    static final int QUAKE = 10;
    static final int AIR = 11;
    static final int RAIN = 12;
    static final int NEWS = 13;
    static final int FX = 14;
    static final int HOLIDAY = 15;

    /** Info source filter, mirroring Prefs.KEY_INFO_ITEMS: provider prayer/weather rows only. */
    static final int ITEMS_ALL = 0;
    static final int ITEMS_PRAYER = 1;
    static final int ITEMS_WEATHER = 2;

    /** Info slot layout, mirroring Prefs.KEY_INFO_STYLE. */
    static final int STYLE_ROTATE = 0;
    static final int STYLE_TOGETHER = 1;
    static final int STYLE_ISLAND = 2;

    /** Extra-source priorities (lower draws first in together style): */
    static final int PRIO_LIVE = 0;      // a live event or a ringing reminder
    static final int PRIO_WARN = 1;      // an active BMKG warning
    static final int PRIO_SOON = 2;      // event/reminder within its countdown
    static final int PRIO_PRAYER = 3;    // the prayer countdown itself
    static final int PRIO_WEATHER = 4;   // ambient anchor — stays lit through everything below
    static final int PRIO_QUAKE = 5;     // a fresh quake inside its window
    static final int PRIO_NOTIFY = 6;
    static final int PRIO_NEWS = 7;      // a fresh headline
    static final int PRIO_LATER = 8;     // event/holiday later today
    static final int PRIO_AIR = 9;
    static final int PRIO_RAIN = 10;
    static final int PRIO_FX = 11;
    static final int PRIO_WIFI = 12;
    static final int PRIO_STORAGE = 13;

    /** A display state: which icon, its small digits/text ("" = icon alone), and its priority. */
    static final class Display {
        final int kind;
        final int priority;
        final String text;
        /** The icon marker ("wmo:…:d|n", "wifi:<level>", "ring"), or null for a fixed icon. */
        final String icon;
        /**
         * Island mode only: the item's identity, used to tell "new" from "still there". The island
         * flashes a transient item once per new key. null means the item never flashes.
         */
        final String key;
        /** Island mode only: stays expanded for as long as it exists (azan, countdowns, live). */
        final boolean sticky;

        Display(int kind, int priority, String text, String icon) {
            this(kind, priority, text, icon, null, false);
        }

        Display(int kind, int priority, String text, String icon, String key, boolean sticky) {
            this.kind = kind;
            this.priority = priority;
            this.text = text;
            this.icon = icon;
            this.key = key;
            this.sticky = sticky;
        }
    }

    private InfoMode() {
    }

    /**
     * Every live source for this moment, best first. The azan joins as a sticky display rather
     * than replacing the list so island mode can weigh it against a transient queue; the rotate
     * and together styles still give it the slot alone via pick().
     */
    static List<Display> candidates(long nowMs, GlanceInfo.Info info, List<Display> extra,
            boolean on, ZoneId zone, boolean hour24, int items) {
        return candidates(nowMs, info, extra, on, zone, hour24, items, false);
    }

    /**
     * Same candidate gathering, but with the island's approach shape for the prayer: quickening
     * beat flashes, then a persistent countdown, then a brief NOTICE_MS salient azan instead of
     * one display that pins the slot for the whole provider window.
     */
    static List<Display> candidates(long nowMs, GlanceInfo.Info info, List<Display> extra,
            boolean on, ZoneId zone, boolean hour24, int items, boolean island) {
        List<Display> candidates = new ArrayList<>(extra == null ? 0 : extra.size() + 2);
        if (extra != null) candidates.addAll(extra);
        if (!on) return new ArrayList<>();

        boolean wantPrayer = items != ITEMS_WEATHER;
        boolean wantWeather = items != ITEMS_PRAYER;

        if (wantPrayer && info != null && info.prayerName != null) {
            if (island) {
                if (nowMs >= info.prayerStartMs
                        && nowMs < Math.min(info.prayerEndMs, info.prayerStartMs + NOTICE_MS)) {
                    candidates.add(new Display(AZAN, PRIO_LIVE, "", null, null, true));
                } else if (nowMs < info.prayerStartMs) {
                    add(candidates, approach(PRAYER, "p:", info.prayerStartMs, nowMs,
                            zone, hour24));
                }
            } else if (nowMs >= info.prayerStartMs && nowMs < info.prayerEndMs) {
                candidates.add(new Display(AZAN, PRIO_LIVE, "", null, null, true));
            } else {
                long until = info.prayerStartMs - nowMs;
                if (until > 0 && until <= COUNTDOWN_MS) {
                    String at = DateTimeFormatter.ofPattern(hour24 ? "HH:mm" : "h:mm")
                            .format(Instant.ofEpochMilli(info.prayerStartMs).atZone(zone));
                    candidates.add(new Display(PRAYER, PRIO_PRAYER, at, null, null, true));
                }
            }
        }
        if (wantWeather && info != null && info.weather != null) {
            // Weather is ambient state, not news: in island mode it stays lit, yielding only to
            // the azan, live/soon items and queued flashes.
            candidates.add(new Display(WEATHER, PRIO_WEATHER, info.weather, info.weatherIcon,
                    null, true));
        }

        candidates.sort(Comparator.comparingInt(d -> d.priority));
        return candidates;
    }

    /**
     * The island's approach pattern for something due at atMs (a prayer, a reminder): beat
     * flashes that quicken as it nears — every BEAT_FAR_MS while 60–30 min out, every
     * BEAT_NEAR_MS while 30–10 min out — then a persistent mm:ss countdown for the last
     * COUNT_MS. Each beat carries a fresh key (the beat's index) so the island flashes it once.
     */
    static Display approach(int kind, String keyPrefix, long atMs, long nowMs,
            ZoneId zone, boolean hour24) {
        long until = atMs - nowMs;
        if (until <= 0 || until > COUNTDOWN_MS) return null;
        if (until <= COUNT_MS) {
            return new Display(kind, PRIO_SOON, countdownText(until), null, null, true);
        }
        long interval = until > NEAR_MS ? BEAT_FAR_MS : BEAT_NEAR_MS;
        String key = keyPrefix + atMs + ":" + interval + ":" + until / interval;
        return new Display(kind, PRIO_PRAYER,
                DateTimeFormatter.ofPattern(hour24 ? "HH:mm" : "h:mm")
                        .format(Instant.ofEpochMilli(atMs).atZone(zone)),
                null, key, false);
    }

    /** "m:ss" left, e.g. "9:41"; rounds up so 10:00 shows a hair early rather than late. */
    static String countdownText(long untilMs) {
        long s = (untilMs + 999) / 1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Sparse glance: a ~10-second window every random 45–90 minutes, per item and day. */
    static final long GLANCE_GAP_MIN_MS = 45 * 60_000L;
    static final long GLANCE_GAP_SPAN_MS = 45 * 60_000L;
    /**
     * An urgent reading (a BMKG warning that is minutes old, a quake, unhealthy air, a likely
     * rain) shows more often — a ~10-second window every 8–15 minutes — but still leaves.
     */
    static final long GLANCE_GAP_URGENT_MIN_MS = 8 * 60_000L;
    static final long GLANCE_GAP_URGENT_SPAN_MS = 7 * 60_000L;
    static final long GLANCE_SHOW_MS = 10_000L;
    /** Air quality above this ("Sedang" ends at 100) is worth pinning to the pill. */
    static final int AIR_UNHEALTHY_MAX = 100;
    /** A rain chance at or above this is worth pinning: the household plans around it. */
    static final int RAIN_LIKELY_PCT = 50;

    /**
     * Whether {@code nowMs} sits inside one of the day's sparse glance windows for an item:
     * deterministic per (seed, day) so every frame of the same window agrees, restarts and
     * process wakes change nothing, and consecutive windows are always at least
     * GLANCE_GAP_MIN_MS apart — no bursts.
     */
    static boolean inGlanceWindow(long seed, long dayStartMs, long nowMs) {
        return glanceWindowIndex(seed, dayStartMs, nowMs, GLANCE_GAP_MIN_MS, GLANCE_GAP_SPAN_MS)
                >= 0;
    }

    /**
     * Which of the day's glance windows {@code nowMs} sits in, or -1 outside all of them. The
     * index lets a caller key a flash per window: the same reading flashes once in every window
     * instead of holding the pill.
     */
    static int glanceWindowIndex(long seed, long dayStartMs, long nowMs, long gapMin,
            long gapSpan) {
        long t = dayStartMs;
        for (int i = 0; ; i++) {
            t += gapMin + Math.floorMod(mix64(seed ^ dayStartMs ^ i), gapSpan);
            if (nowMs < t) return -1;
            if (nowMs < t + GLANCE_SHOW_MS) return i;
            t += GLANCE_SHOW_MS;
        }
    }

    /**
     * An ambient reading (air quality, rain, fx, warning, quake, news).
     *
     * Three layers, in this order: a reading that has just changed flashes at once (that is the
     * "new information" worth interrupting for), an urgent reading gets its own frequent glance
     * window, and everything else waits for the day's sparse window. Nothing is pinned: the
     * owner asked for every reading to show for ~10 seconds and go away, never to sit on screen.
     */
    static Display ambient(int kind, int priority, String text, String icon, String source,
            boolean urgent, long nowMs, ZoneId zone, String changeKey) {
        if (text == null || text.isEmpty()) return null;
        if (changeKey != null) return new Display(kind, priority, text, icon, changeKey, false);
        long gap = urgent ? GLANCE_GAP_URGENT_MIN_MS : GLANCE_GAP_MIN_MS;
        long span = urgent ? GLANCE_GAP_URGENT_SPAN_MS : GLANCE_GAP_SPAN_MS;
        int win = glanceWindowIndex(source.hashCode(), dayStartMs(nowMs, zone), nowMs, gap, span);
        if (win < 0) return null;
        String tag = urgent ? ":!" : ":";
        return new Display(kind, priority, text, icon, source + tag + text + ":" + win, false);
    }

    /** The first whole number in a text ("AQI 97" → 97, "Hujan 43%" → 43), or -1. */
    static int number(String text) {
        if (text == null) return -1;
        int i = 0;
        int n = text.length();
        while (i < n && !Character.isDigit(text.charAt(i))) i++;
        int j = i;
        while (j < n && Character.isDigit(text.charAt(j))) j++;
        if (j == i) return -1;
        try {
            return Integer.parseInt(text.substring(i, j));
        } catch (NumberFormatException tooLong) {
            return -1;
        }
    }

    /** Air quality worth pinning: above "Sedang", i.e. unhealthy for a sensitive group. */
    static boolean airIsImportant(String text) {
        int aqi = number(text);
        return aqi >= 0 && aqi > AIR_UNHEALTHY_MAX;
    }

    /** Rain worth pinning: an even-or-better chance, so the household plans around it. */
    static boolean rainIsImportant(String text) {
        int pct = number(text);
        return pct >= RAIN_LIKELY_PCT;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    private static long dayStartMs(long nowMs, ZoneId zone) {
        return Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
                .atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /**
     * A calendar event that matters today — an ended event and tomorrow's event are never
     * shown, and there is no countdown or sticky segment: while it is relevant it glances
     * inside the day's sparse random windows. An upcoming one shows its clock time, a live
     * one its title.
     */
    static Display event(String title, long startMs, long endMs, long nowMs,
            ZoneId zone, boolean hour24) {
        long end = endMs > 0 ? endMs : startMs + Ics.NO_END_GRACE.toMillis();
        if (nowMs >= end) return null;
        if (nowMs < startMs
                && !Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
                        .equals(Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate())) {
            return null; // tomorrow's event is not today's
        }
        if (!inGlanceWindow(startMs, dayStartMs(nowMs, zone), nowMs)) return null;
        String text = nowMs < startMs ? Reminders.timeText(startMs, zone, hour24)
                : Emoji.clip(title, 40);
        return new Display(EVENT, PRIO_LATER, text, null, "ev:" + startMs, false);
    }

    /**
     * The pill's compact form of a STICKY row — the ones that stay lit (weather, air, rain, FX):
     * the drawn icon carries the meaning, so the text keeps only the numbers — "AQI 96",
     * "Hujan 48%", "18.420" — never a full sentence. Transient rows (a headline, a warning, a
     * quake, a notification) are deliberately left long: they flash for a few seconds and leave,
     * so the reader needs the sentence, not a fragment.
     */
    static String compact(String source, String text) {
        if (text == null || text.isEmpty()) return "";
        switch (source) {
            case "fx": {
                // "USD→IDR 18.420 · 18 Des" → the rate itself.
                String head = head(text);
                int sp = head.lastIndexOf(' ');
                return sp >= 0 ? head.substring(sp + 1) : head;
            }
            case "air":
            case "rain":
                // "AQI 96 · Sedang" / "Hujan 48% · 21.00" → drop the trailing clause.
                return head(text);
            default:
                // Transient content keeps its words; the pill ellipsises only when the width
                // truly runs out.
                return Emoji.strip(text);
        }
    }

    /** The part before the first " · " clause, or the whole text. */
    private static String head(String text) {
        int sep = text.indexOf(" · ");
        return sep > 0 ? text.substring(0, sep).trim() : text.trim();
    }

    /**
     * A holiday/agenda entry while it is actually on — never tomorrow's, never sticky: it
     * glances inside the same sparse random windows and leaves when the day ends it.
     */
    static Display holiday(String title, long startMs, long endMs, long nowMs, ZoneId zone) {
        long end = endMs > 0 ? endMs : startMs + 24 * 3_600_000L;
        if (nowMs < startMs || nowMs >= end) return null;
        if (!inGlanceWindow(startMs, dayStartMs(nowMs, zone), nowMs)) return null;
        return new Display(HOLIDAY, PRIO_LATER, Emoji.clip(title, 40), "holiday",
                "hol:" + startMs, false);
    }

    private static void add(List<Display> list, Display d) {
        if (d != null) list.add(d);
    }

    /**
     * The info items for this moment, in draw order, for the rotate and together styles.
     * {@code extra} holds the non-provider sources the caller gathered (calendar, reminders,
     * notification, wifi, storage), already prioritised. Empty means the pill shows the clock
     * alone; the azan, when due, is always the only item.
     */
    static List<Display> pick(long nowMs, GlanceInfo.Info info, List<Display> extra, boolean on,
            long uptimeMs, ZoneId zone, boolean hour24, int items, int style) {
        List<Display> candidates = candidates(nowMs, info, extra, on, zone, hour24, items);
        for (Display d : candidates) {
            if (d.kind == AZAN) {
                List<Display> solo = new ArrayList<>(1);
                solo.add(d);
                return solo;
            }
        }
        if (candidates.isEmpty()) return candidates;

        if (style == STYLE_TOGETHER) {
            return candidates.subList(0, Math.min(MAX_TOGETHER, candidates.size()));
        }
        if (candidates.size() == 1) {
            Display only = candidates.get(0);
            // A lone weather readout keeps the legacy rhythm: the last seconds of each minute.
            if (only.kind == WEATHER && (uptimeMs / 1000) % 60 < 60 - WEATHER_SECONDS) {
                return new ArrayList<>();
            }
            List<Display> one = new ArrayList<>(1);
            one.add(only);
            return one;
        }
        int slot = (int) ((uptimeMs / SLOT_MS) % candidates.size());
        List<Display> one = new ArrayList<>(1);
        one.add(candidates.get(slot));
        return one;
    }
}
