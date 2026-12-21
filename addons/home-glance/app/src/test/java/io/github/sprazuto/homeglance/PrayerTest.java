package io.github.sprazuto.homeglance;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PrayerTest {
    private static final ZoneId WIB = ZoneId.of("Asia/Jakarta");

    private static final String DAY = "{\"data\":{\"timings\":{"
            + "\"Fajr\":\"04:35\",\"Sunrise\":\"05:50\",\"Dhuhr\":\"11:52\",\"Asr\":\"15:14\","
            + "\"Maghrib\":\"17:47\",\"Isha\":\"18:57\",\"Midnight\":\"23:52\"},"
            + "\"date\":{\"readable\":\"28 Oct 2026\"}},\"code\":200}";

    @Test public void timingsKeepTheFivePrayersInOrder() {
        Map<String, String> t = Prayer.timings(DAY);
        assertEquals(5, t.size());
        assertEquals("04:35", t.get("Fajr"));
        assertEquals("18:57", t.get("Isha"));
        assertNull(t.get("Sunrise"));
        assertNull(t.get("Midnight"));
        assertEquals("Fajr", t.keySet().iterator().next());
    }

    @Test public void timingsSkipBadAnswers() {
        assertTrue(Prayer.timings("{}").isEmpty());
        assertTrue(Prayer.timings("not json").isEmpty());
        assertTrue(Prayer.timings("{\"data\":{\"timings\":{}}}").isEmpty());
    }

    @Test public void nextIsTheFirstPrayerStillAhead() {
        Map<String, String> t = Prayer.timings(DAY);
        // 11:00 WIB on the timings' day → Dzuhur at 11:52.
        long now = LocalDate.now(WIB).atTime(11, 0).atZone(WIB).toInstant().toEpochMilli();
        String[] n = Prayer.next(t, null, now, WIB);
        assertEquals("Dzuhur", n[0]);
        long at = Long.parseLong(n[1]);
        assertEquals(52 * 60_000L, at - now);
    }

    @Test public void justPassedPrayerStaysThroughTheLinger() {
        Map<String, String> t = Prayer.timings(DAY);
        // Dzuhur is at 11:52 WIB; at 11:55 it is three minutes in but still inside a 20-min linger.
        long now = LocalDate.now(WIB).atTime(11, 55).atZone(WIB).toInstant().toEpochMilli();
        String[] n = Prayer.next(t, null, now, WIB, 20 * 60_000L);
        assertEquals("Dzuhur", n[0]);
        assertTrue(Long.parseLong(n[1]) < now);
        // Once the linger is over the next prayer answers instead.
        now = LocalDate.now(WIB).atTime(12, 30).atZone(WIB).toInstant().toEpochMilli();
        n = Prayer.next(t, null, now, WIB, 20 * 60_000L);
        assertEquals("Ashar", n[0]);
    }

    @Test public void afterIsyaTomorrowSubuhAnswers() {
        Map<String, String> t = Prayer.timings(DAY);
        Map<String, String> tomorrow = new LinkedHashMap<>(t);
        tomorrow.put("Fajr", "04:36");
        // 22:00 WIB → tomorrow's Subuh.
        long now = LocalDate.now(WIB).atTime(22, 0).atZone(WIB).toInstant().toEpochMilli();
        String[] n = Prayer.next(t, tomorrow, now, WIB);
        assertEquals("Subuh", n[0]);
        assertTrue(Long.parseLong(n[1]) > now);
    }

    @Test public void noTimingsMeansNoRow() {
        assertNull(Prayer.next(null, null, Instant.now().toEpochMilli(), WIB));
        assertNull(Prayer.next(new LinkedHashMap<>(), new LinkedHashMap<>(),
                Instant.now().toEpochMilli(), WIB));
    }

    @Test public void urlCarriesMethod20AndTheDate() {
        String url = Prayer.timingsUrl("Bandung", "Indonesia", LocalDate.of(2026, 10, 28));
        assertTrue(url.startsWith("https://api.aladhan.com/v1/timingsByCity/28-10-2026"));
        assertTrue(url.contains("city=Bandung"));
        assertTrue(url.contains("country=Indonesia"));
        assertTrue(url.contains("method=20"));
    }

    private static final String WITH_HIJRI = "{\"data\":{\"timings\":{\"Fajr\":\"04:35\"},"
            + "\"date\":{\"hijri\":{\"day\":\"12\",\"month\":{\"en\":\"Jumādá al-ūlá\"},\"year\":\"1448\"}}}}";

    @Test public void hijriReadsDayMonthYear() {
        assertEquals("12 Jumādá al-ūlá 1448", Prayer.hijri(WITH_HIJRI));
        assertNull(Prayer.hijri(DAY));
        assertNull(Prayer.hijri("{}"));
    }

    @Test public void scheduleListsToday() {
        Map<String, String> t = Prayer.timings(DAY);
        assertEquals("Subuh 04.35 · Dzuhur 11.52 · Ashar 15.14 · Maghrib 17.47 · Isya 18.57",
                Prayer.schedule(t, null, "Dzuhur"));
    }

    @Test public void scheduleAddsTomorrowSubuhWhenItIsNext() {
        Map<String, String> t = Prayer.timings(DAY);
        Map<String, String> tomorrow = new LinkedHashMap<>(t);
        tomorrow.put("Fajr", "04:36");
        String line = Prayer.schedule(t, tomorrow, "Subuh");
        assertTrue(line.endsWith("besok 04.36"));
    }
}
