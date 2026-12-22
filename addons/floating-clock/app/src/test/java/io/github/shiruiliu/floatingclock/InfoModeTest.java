package io.github.shiruiliu.floatingclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class InfoModeTest {

    private static final long T0 = 1_700_000_000_000L;
    private static final ZoneId UTC = ZoneId.of("UTC");

    private static GlanceInfo.Info info(String name, long start, long end, String weather) {
        return new GlanceInfo.Info(name, start, end, weather, "wmo:61:d", null, 0, 0,
                new ArrayList<GlanceInfo.Row>());
    }

    private static List<InfoMode.Display> pick(long now, GlanceInfo.Info i, long uptimeMs) {
        return pick(now, i, null, uptimeMs, InfoMode.ITEMS_ALL, InfoMode.STYLE_ROTATE);
    }

    private static List<InfoMode.Display> pick(long now, GlanceInfo.Info i,
            List<InfoMode.Display> extra, long uptimeMs, int items, int style) {
        return InfoMode.pick(now, i, extra, true, uptimeMs, UTC, true, items, style);
    }

    private static InfoMode.Display extra(int kind, int priority, String text) {
        return new InfoMode.Display(kind, priority, text, null);
    }

    @Test
    public void countdownShowsPrayerIconAndClockTime() {
        // Prayer at 12:00 UTC, now 10 minutes before: the icon plus "12:00".
        long start = java.time.Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        long now = start - 10 * 60_000;
        List<InfoMode.Display> d = pick(now, info("Dzuhur", start, start + 20 * 60_000, null), 0);
        assertEquals(1, d.size());
        assertEquals(InfoMode.PRAYER, d.get(0).kind);
        assertEquals("12:00", d.get(0).text);
        // Outside the 60-minute window the pill is a clock.
        assertTrue(pick(start - InfoMode.COUNTDOWN_MS - 60_000,
                info("Dzuhur", start, 0, null), 0).isEmpty());
    }

    @Test
    public void azanShowsTheIconAlone() {
        long start = T0;
        List<InfoMode.Display> d = pick(T0 + 60_000,
                info("Dzuhur", start, start + 20 * 60_000, "22°"), 0);
        assertEquals(1, d.size());
        assertEquals(InfoMode.AZAN, d.get(0).kind);
        assertEquals("", d.get(0).text);
        // After the linger window the pill is a clock again.
        assertTrue(pick(start + 21 * 60_000, info("Dzuhur", start, start + 20 * 60_000, null), 0)
                .isEmpty());
    }

    @Test
    public void azanOverridesExtras() {
        long start = T0;
        List<InfoMode.Display> x = new ArrayList<>();
        x.add(extra(InfoMode.NOTIFY, InfoMode.PRIO_NOTIFY, "Alert"));
        List<InfoMode.Display> d = pick(T0 + 60_000,
                info("Dzuhur", start, start + 20 * 60_000, "22°"), x, 0,
                InfoMode.ITEMS_ALL, InfoMode.STYLE_ROTATE);
        assertEquals(1, d.size());
        assertEquals(InfoMode.AZAN, d.get(0).kind);
    }

    @Test
    public void weatherRotatesInForPartOfEachMinute() {
        GlanceInfo.Info i = info(null, 0, 0, "22°");
        assertTrue(pick(T0, i, 10_000).isEmpty());
        List<InfoMode.Display> d = pick(T0, i, 55_000);
        assertEquals(1, d.size());
        assertEquals(InfoMode.WEATHER, d.get(0).kind);
        assertEquals("22°", d.get(0).text);
        assertEquals("wmo:61:d", d.get(0).icon);
        assertTrue(pick(T0, i, 49_000).isEmpty()); // just before the window
    }

    @Test
    public void extrasRotateWithProviderItems() {
        // Weather, the ambient anchor, outranks a notification; they take one slot each.
        GlanceInfo.Info i = info(null, 0, 0, "22°");
        List<InfoMode.Display> x = new ArrayList<>();
        x.add(extra(InfoMode.NOTIFY, InfoMode.PRIO_NOTIFY, "Arsenal v MUN"));
        assertEquals(InfoMode.WEATHER, pick(T0, i, x, 0, InfoMode.ITEMS_ALL,
                InfoMode.STYLE_ROTATE).get(0).kind);
        assertEquals(InfoMode.NOTIFY, pick(T0, i, x, InfoMode.SLOT_MS, InfoMode.ITEMS_ALL,
                InfoMode.STYLE_ROTATE).get(0).kind);
        assertEquals(InfoMode.WEATHER, pick(T0, i, x, 2 * InfoMode.SLOT_MS, InfoMode.ITEMS_ALL,
                InfoMode.STYLE_ROTATE).get(0).kind);
    }

    @Test
    public void togetherStyleShowsWeatherBesidePrayer() {
        long start = java.time.Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        GlanceInfo.Info i = info("Dzuhur", start, start + 20 * 60_000, "22°");
        List<InfoMode.Display> d = pick(start - 10 * 60_000, i, null, 10_000,
                InfoMode.ITEMS_ALL, InfoMode.STYLE_TOGETHER);
        assertEquals(2, d.size());
        assertEquals(InfoMode.PRAYER, d.get(0).kind); // prayer outranks weather
        assertEquals(InfoMode.WEATHER, d.get(1).kind);
        // And weather shows constantly, not only in the minute's last seconds.
        d = pick(T0, info(null, 0, 0, "22°"), null, 10_000,
                InfoMode.ITEMS_ALL, InfoMode.STYLE_TOGETHER);
        assertEquals(1, d.size());
        assertEquals(InfoMode.WEATHER, d.get(0).kind);
    }

    @Test
    public void togetherCapsAtThreeByPriority() {
        GlanceInfo.Info i = info(null, 0, 0, "22°");
        List<InfoMode.Display> x = new ArrayList<>();
        x.add(extra(InfoMode.STORAGE, InfoMode.PRIO_STORAGE, "8G"));
        x.add(extra(InfoMode.NOTIFY, InfoMode.PRIO_NOTIFY, "Cast"));
        x.add(extra(InfoMode.WIFI, InfoMode.PRIO_WIFI, ""));
        List<InfoMode.Display> d = pick(T0, i, x, 0, InfoMode.ITEMS_ALL,
                InfoMode.STYLE_TOGETHER);
        assertEquals(3, d.size());
        assertEquals(InfoMode.WEATHER, d.get(0).kind);
        assertEquals(InfoMode.NOTIFY, d.get(1).kind);
        assertEquals(InfoMode.WIFI, d.get(2).kind);
    }

    @Test
    public void itemFilterPicksOneSource() {
        long start = java.time.Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        GlanceInfo.Info i = info("Dzuhur", start, start + 20 * 60_000, "22°");
        List<InfoMode.Display> d = pick(start - 10 * 60_000, i, null, 55_000,
                InfoMode.ITEMS_WEATHER, InfoMode.STYLE_ROTATE);
        assertEquals(1, d.size());
        assertEquals(InfoMode.WEATHER, d.get(0).kind);
        d = pick(start - 10 * 60_000, i, null, 0, InfoMode.ITEMS_PRAYER, InfoMode.STYLE_ROTATE);
        assertEquals(1, d.size());
        assertEquals(InfoMode.PRAYER, d.get(0).kind);
    }

    @Test
    public void prayerOutranksWeatherAndOffKillsEverything() {
        long start = java.time.Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        GlanceInfo.Info i = info("Dzuhur", start, start + 20 * 60_000, "22°");
        List<InfoMode.Display> d = pick(start - 10 * 60_000, i, 20_000);
        assertEquals(1, d.size());
        assertEquals(InfoMode.PRAYER, d.get(0).kind);
        assertTrue(InfoMode.pick(start - 10 * 60_000, i, null, false, 20_000, UTC, true,
                InfoMode.ITEMS_ALL, InfoMode.STYLE_ROTATE).isEmpty());
        assertTrue(pick(T0, null, 55_000).isEmpty());
    }

    private static List<InfoMode.Display> islandCandidates(long now, GlanceInfo.Info i) {
        return InfoMode.candidates(now, i, null, true, UTC, true, InfoMode.ITEMS_ALL, true);
    }

    private static InfoMode.Display ofKind(List<InfoMode.Display> ds, int kind) {
        for (InfoMode.Display d : ds) if (d.kind == kind) return d;
        return null;
    }

    @Test
    public void islandApproachBeatsQuickenThenCountdown() {
        long start = java.time.Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        GlanceInfo.Info i = info("Dzuhur", start, start + 20 * 60_000, "22°");
        // 60–30 min out: a beat flash keyed by its 15-minute slot, weather beside it.
        InfoMode.Display d = ofKind(islandCandidates(start - 40 * 60_000, i), InfoMode.PRAYER);
        assertEquals(false, d == null);
        assertEquals(false, d.sticky);
        assertEquals("12:00", d.text);
        InfoMode.Display d2 = ofKind(islandCandidates(start - 38 * 60_000, i), InfoMode.PRAYER);
        assertEquals(d.key, d2.key); // same beat slot, one flash only
        InfoMode.Display d3 = ofKind(islandCandidates(start - 46 * 60_000, i), InfoMode.PRAYER);
        assertTrue(!d.key.equals(d3.key)); // a different beat slot is a new flash
        InfoMode.Display d4 = ofKind(islandCandidates(start - 29 * 60_000, i), InfoMode.PRAYER);
        assertTrue(!d.key.equals(d4.key)); // the quicker 5-minute beat is new too
        // The last ten minutes: a persistent mm:ss countdown segment, no longer a flash.
        InfoMode.Display c = ofKind(islandCandidates(start - 8 * 60_000, i), InfoMode.PRAYER);
        assertEquals(true, c.sticky);
        assertEquals("8:00", c.text);
        c = ofKind(islandCandidates(start - 60_000 - 500, i), InfoMode.PRAYER);
        assertEquals("1:01", c.text);
        // The weather is always there beside every phase — it is never displaced.
        for (long now : new long[]{start - 45 * 60_000, start - 20 * 60_000, start - 8 * 60_000}) {
            assertEquals("22°", ofKind(islandCandidates(now, i), InfoMode.WEATHER).text);
        }
    }

    @Test
    public void islandAzanIsABriefNoticeNotAWindow() {
        long start = java.time.Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        GlanceInfo.Info i = info("Dzuhur", start, start + 20 * 60_000, "22°");
        // The azan plays saliently only for its notice, not for the provider's whole window.
        assertEquals(InfoMode.AZAN, ofKind(
                islandCandidates(start + 10_000, i), InfoMode.AZAN).kind);
        assertEquals(null, ofKind(
                islandCandidates(start + InfoMode.NOTICE_MS + 1, i), InfoMode.AZAN));
        // After the notice the pill rests — and the weather is right back.
        List<InfoMode.Display> d = islandCandidates(start + 60_000, i);
        assertEquals(1, d.size());
        assertEquals(InfoMode.WEATHER, d.get(0).kind);
    }

    /** First millisecond at/after {@code from} inside a glance window for the seed+day+tier. */
    private static long firstWindow(long seed, long dayStart, long from, int tier) {
        for (long t = from; t < dayStart + 24 * 3_600_000L; t += 1_000) {
            if (InfoMode.inGlanceWindow(seed, dayStart, t, tier)) return t;
        }
        return -1;
    }

    private static long firstWindow(long seed, long dayStart, long from) {
        return firstWindow(seed, dayStart, from, InfoMode.TIER_AMBIENT);
    }

    @Test
    public void glanceWindowsAreSparseDeterministicAndBrief() {
        long dayStart = java.time.Instant.parse("2023-11-14T00:00:00Z").toEpochMilli();
        long seed = 4242;
        long prevEnd = -1;
        int windows = 0;
        for (long t = firstWindow(seed, dayStart, dayStart); t >= 0 && windows < 10;
                t = firstWindow(seed, dayStart, t + InfoMode.GLANCE_SHOW_MS)) {
            // The window is GLANCE_SHOW_MS wide (t may be up to a second inside it).
            assertTrue(InfoMode.inGlanceWindow(seed, dayStart,
                    t + InfoMode.GLANCE_SHOW_MS - 1_000, InfoMode.TIER_AMBIENT));
            assertTrue(!InfoMode.inGlanceWindow(seed, dayStart,
                    t + InfoMode.GLANCE_SHOW_MS + 1_000, InfoMode.TIER_AMBIENT));
            // The gap since the last window is a random 6.5–11 minutes, never a fixed beat.
            if (prevEnd >= 0) {
                assertTrue(t - prevEnd >= InfoMode.GLANCE_GAP_AMBIENT_MIN_MS);
                assertTrue(t - prevEnd
                        < InfoMode.GLANCE_GAP_AMBIENT_MIN_MS
                                + InfoMode.GLANCE_GAP_AMBIENT_SPAN_MS);
            }
            prevEnd = t + InfoMode.GLANCE_SHOW_MS;
            windows++;
        }
        assertTrue(windows >= 10); // a full day should offer well over ten glances
        // Deterministic: same moment, same answer — a wake or restart never adds a burst.
        long w = firstWindow(seed, dayStart, dayStart);
        for (long t = w; t < w + InfoMode.GLANCE_SHOW_MS; t += 1_000) {
            assertTrue(InfoMode.inGlanceWindow(seed, dayStart, t, InfoMode.TIER_AMBIENT));
        }
        // A different seed shifts the windows.
        assertTrue(firstWindow(seed, dayStart, dayStart)
                != firstWindow(seed + 1, dayStart, dayStart));
    }

    /**
     * The cadence is random per window, not a metronome: two consecutive gaps in the same tier
     * differ, and every tier's minimum is what it promises. A more important tier comes back
     * sooner than a routine one.
     */
    @Test
    public void glanceCadenceIsRandomAndTiersGetTighter() {
        long dayStart = java.time.Instant.parse("2023-11-14T00:00:00Z").toEpochMilli();
        long seed = 987L;
        long show = InfoMode.GLANCE_SHOW_IMPORTANT_MS;
        long prevEnd = -1;
        long previousGap = -1;
        int gaps = 0;
        boolean vary = false;
        for (long t = dayStart; t < dayStart + 6 * 3_600_000L; t += 1_000) {
            if (!InfoMode.inGlanceWindow(seed, dayStart, t, InfoMode.TIER_IMPORTANT)) continue;
            if (prevEnd >= 0) {
                long gap = t - prevEnd;
                // The sampled start can sit up to a second inside its window; allow that.
                assertTrue("gap below the tier's floor: " + gap,
                        gap >= InfoMode.GLANCE_GAP_IMPORTANT_MIN_MS - 1_000);
                assertTrue("gap above the tier's ceiling: " + gap,
                        gap < InfoMode.GLANCE_GAP_IMPORTANT_MIN_MS
                                + InfoMode.GLANCE_GAP_IMPORTANT_SPAN_MS + 1_000);
                if (previousGap > 0 && Math.abs(gap - previousGap) > 1_000) vary = true;
                previousGap = gap;
                gaps++;
            }
            prevEnd = t + show;
            t = prevEnd;                      // step past this window, do not re-count it
            if (gaps > 8) break;
        }
        assertTrue("expected several important-tier windows in six hours", gaps >= 3);
        assertTrue("the interval must vary, not repeat every N minutes", vary);
        // Urgent comes back sooner than important, which comes back sooner than routine.
        assertTrue(InfoMode.GLANCE_GAP_URGENT_MIN_MS < InfoMode.GLANCE_GAP_IMPORTANT_MIN_MS);
        assertTrue(InfoMode.GLANCE_GAP_IMPORTANT_MIN_MS < InfoMode.GLANCE_GAP_AMBIENT_MIN_MS);
        assertTrue(InfoMode.GLANCE_GAP_AMBIENT_MIN_MS < InfoMode.GLANCE_GAP_RELAXED_MIN_MS);
    }

    @Test
    public void eventGlancesTodayOnlyNeverSticky() {
        long start = java.time.Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        long dayStart = java.time.Instant.parse("2023-11-14T00:00:00Z").toEpochMilli();
        long end = start + 12 * 60 * 60_000L;
        // In a window before the event: the clock time, transient.
        long w = firstWindow(start, dayStart, dayStart, InfoMode.TIER_RELAXED);
        assertTrue(w >= 0);
        InfoMode.Display d = InfoMode.event("Meeting", start, end, w, UTC, true);
        assertEquals(InfoMode.EVENT, d.kind);
        assertEquals(false, d.sticky);
        assertEquals("12:00", d.text);
        // Between windows nothing shows — no countdown, no segment.
        assertEquals(null, InfoMode.event("Meeting", start, end,
                w + InfoMode.GLANCE_SHOW_MS + 60_000, UTC, true));
        // A live event glances its title, again only inside a window.
        long w2 = firstWindow(start, dayStart, start, InfoMode.TIER_RELAXED);
        assertTrue(w2 < end);
        InfoMode.Display live = InfoMode.event("Meeting", start, end, w2, UTC, true);
        assertEquals("Meeting", live.text);
        assertEquals(false, live.sticky);
        // Ended is past, and tomorrow's event is not today's.
        assertEquals(null, InfoMode.event("Meeting", start, end, end, UTC, true));
        long tomorrow = start + 24 * 60 * 60_000L;
        assertEquals(null, InfoMode.event("Meeting", tomorrow, tomorrow + 60 * 60_000L,
                w, UTC, true));
    }

    @Test
    public void holidayGlancesWhileOnNotBefore() {
        long start = java.time.Instant.parse("2023-11-14T00:00:00Z").toEpochMilli();
        long end = start + 24 * 60 * 60_000L;
        // The day before, even minutes before midnight: nothing.
        assertEquals(null, InfoMode.holiday("Libur", start, end,
                start - 60_000, UTC));
        // During the day, inside a window: the title, transient.
        long w = firstWindow(start, start, start, InfoMode.TIER_RELAXED);
        assertTrue(w >= 0);
        InfoMode.Display d = InfoMode.holiday("Libur", start, end, w, UTC);
        assertEquals(InfoMode.HOLIDAY, d.kind);
        assertEquals(false, d.sticky);
        assertEquals("Libur", d.text);
        // After it ends: gone.
        assertEquals(null, InfoMode.holiday("Libur", start, end, end + 60_000, UTC));
    }

    @Test
    public void compactKeepsOnlyTheNumbers() {
        assertEquals("AQI 96", InfoMode.compact("air", "AQI 96 · Sedang"));
        assertEquals("Hujan 48%", InfoMode.compact("rain", "Hujan 48% · 21.00"));
        assertEquals("18.420", InfoMode.compact("fx", "USD→IDR 18.420 · 18 Des"));
        assertEquals("18.420", InfoMode.compact("fx", "USD→IDR 18.420"));
        assertEquals("", InfoMode.compact("air", null));
        assertEquals("", InfoMode.compact("air", ""));
    }

    @Test
    public void transientTextKeepsItsWords() {
        // A headline only flashes for a few seconds: the reader needs the sentence, not a
        // fragment — so nothing is clipped away for being "too long".
        String news = "H-4 Natal 2026, Pelabuhan Ciwandan Terpantau Lengang "
                + "dan Arus Keluar Meningkat Drastis";
        assertEquals(news, InfoMode.compact("news", news));
        String warn = "Peringatan Dini Cuaca: Gelombang Tinggi dan Angin Kencang";
        assertEquals(warn, InfoMode.compact("warn", warn));
        assertEquals("M5.2 · Sumatera Barat",
                InfoMode.compact("quake", "M5.2 · Sumatera Barat"));
        // The sticky rows keep their numbers only; those are the ones always on screen.
        assertEquals("AQI 96", InfoMode.compact("air", "AQI 96 · Sedang"));
        assertEquals("18.420", InfoMode.compact("fx", "USD→IDR 18.420 · 18 Des"));
    }

    @Test
    public void importantReadingsComeBackSticky() {
        // Air above "Sedang" and a likely rain are worth pinning; the thresholds are the agreement.
        assertFalse(InfoMode.airIsImportant("AQI 100"));
        assertTrue(InfoMode.airIsImportant("AQI 101"));
        assertFalse(InfoMode.rainIsImportant("Hujan 49%"));
        assertTrue(InfoMode.rainIsImportant("Hujan 50%"));
        assertFalse(InfoMode.airIsImportant(""));
        assertFalse(InfoMode.airIsImportant(null));
        assertEquals(97, InfoMode.number("AQI 97"));
        assertEquals(-1, InfoMode.number("Sedang"));
    }

    @Test
    public void ambientFlashHappensInEachGlanceWindowAndOnEveryNewValue() {
        ZoneId zone = ZoneId.of("Asia/Jakarta");
        long dayStart = Instant.parse("2026-12-21T17:00:00Z").toEpochMilli(); // 00:00 WIB
        // Find the first glance window of the day for this source (windows are 10 s wide, so
        // step in seconds rather than minutes).
        long t = -1;
        for (long s = 1; s < 120 * 60; s += 2) {
            long at = dayStart + s * 1_000L;
            if (InfoMode.glanceWindowIndex("air".hashCode(), dayStart, at,
                    InfoMode.GLANCE_GAP_AMBIENT_MIN_MS, InfoMode.GLANCE_GAP_AMBIENT_SPAN_MS,
                    InfoMode.GLANCE_SHOW_MS) >= 0) { t = at; break; }
        }
        assertTrue("no glance window found in the first two hours", t > 0);
        // Inside a window: a flash, keyed by source+value+window so it shows once and leaves.
        InfoMode.Display in = InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, "AQI 97",
                "air", "air", InfoMode.TIER_AMBIENT, t, zone, null);
        assertNotNull(in);
        assertFalse(in.sticky);
        InfoMode.Display again = InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, "AQI 97",
                "air", "air", InfoMode.TIER_AMBIENT, t + 1_000L, zone, null);
        assertEquals(in.key, again.key);
        // A new reading is a new flash, even in the same window.
        InfoMode.Display changed = InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, "AQI 88",
                "air", "air", InfoMode.TIER_AMBIENT, t + 1_000L, zone, null);
        assertNotEquals(in.key, changed.key);
        // Outside every window: nothing, which is what keeps the pill quiet most of the time.
        assertEquals(null, InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, "AQI 97",
                "air", "air", InfoMode.TIER_AMBIENT, t + InfoMode.GLANCE_SHOW_MS + 1_000L,
                zone, null));
        // An urgent reading shows in a much tighter window but still leaves (never pinned).
        InfoMode.Display bad = InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, "AQI 160",
                "air", "air", InfoMode.TIER_URGENT, t + InfoMode.GLANCE_SHOW_MS + 1_000L,
                zone, null);
        boolean seenUrgent = bad != null || urgentAlwaysWithin(InfoMode.AIR, "AQI 160", zone,
                dayStart, t + 10 * 60_000L);
        assertTrue("an urgent reading must still show, just never pinned", seenUrgent);
        if (bad != null) assertFalse("nothing is pinned any more", bad.sticky);
        // The middle layer: a value that just changed flashes at once, windows or not.
        InfoMode.Display now = InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, "AQI 97",
                "air", "air", InfoMode.TIER_AMBIENT,
                t + InfoMode.GLANCE_SHOW_MS + 1_000L, zone, "chg:air:AQI 97");
        assertNotNull(now);
        assertFalse(now.sticky);
        assertEquals("chg:air:AQI 97", now.key);
    }

    @Test
    public void tiersFollowTheReadingNotTheClock() {
        long now = 1_700_000_000_000L;
        // Air: above 100 urgent, 51–100 important, 50 and below routine.
        assertEquals(InfoMode.TIER_URGENT, InfoMode.airTier("AQI 160"));
        assertEquals(InfoMode.TIER_IMPORTANT, InfoMode.airTier("AQI 97"));
        assertEquals(InfoMode.TIER_AMBIENT, InfoMode.airTier("AQI 42"));
        // Rain: 50%+ urgent, 30–49% important, below that routine.
        assertEquals(InfoMode.TIER_URGENT, InfoMode.rainTier("Hujan 75%"));
        assertEquals(InfoMode.TIER_IMPORTANT, InfoMode.rainTier("Hujan 40%"));
        assertEquals(InfoMode.TIER_AMBIENT, InfoMode.rainTier("Hujan 10%"));
        assertEquals(InfoMode.TIER_URGENT, InfoMode.rowTier(now - 60_000L, now));
        assertEquals(InfoMode.TIER_IMPORTANT, InfoMode.rowTier(now - 30 * 60_000L, now));
        assertEquals(InfoMode.TIER_AMBIENT, InfoMode.rowTier(now - 6 * 3_600_000L, now));
        assertEquals(InfoMode.TIER_AMBIENT, InfoMode.rowTier(0, now));
        // The display carries its tier, so the island can size the dwell.
        InfoMode.Display urgent = InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, "AQI 160",
                "air", "air", InfoMode.TIER_URGENT, now, UTC, "chg:air:AQI 160");
        assertEquals(InfoMode.TIER_URGENT, urgent.tier);
    }

    /** Whether an urgent reading shows at some point in the next stretch — it must, never sticking. */
    private static boolean urgentAlwaysWithin(int kind, String text, ZoneId zone, long fromMs,
            long untilMs) {
        for (long t = fromMs; t < untilMs; t += 1_000L) {
            InfoMode.Display d = InfoMode.ambient(kind, InfoMode.PRIO_AIR, text, "air", "air",
                    InfoMode.TIER_URGENT, t, zone, null);
            if (d != null) {
                assertFalse("nothing is pinned any more", d.sticky);
                return true;
            }
        }
        return false;
    }
}
