package io.github.shiruiliu.floatingclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import org.junit.Test;

public class SourcesTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    @Test
    public void emojiStripsSymbolsAndClips() {
        assertEquals("LIVE Arsenal v MUN", Emoji.strip("\u26BD LIVE   Arsenal v MUN"));
        assertEquals("", Emoji.strip("\uD83D\uDCF7"));
        assertEquals("Match of the…", Emoji.clip("Match of the day tonight", 14));
        assertEquals("Cast", Emoji.clip("Cast", 14));
    }

    @Test
    public void remindersParseAndStore() {
        List<Reminders.Entry> e = Reminders.parse("19:30 News; 07:00 ;bogus;xx");
        assertEquals(2, e.size());
        assertEquals(19 * 60 + 30, e.get(0).minuteOfDay);
        assertEquals("News", e.get(0).label);
        assertEquals("", e.get(1).label);
        assertEquals("19:30 News;07:00", Reminders.store(e));
    }

    @Test
    public void reminderNextHonoursWindows() {
        List<Reminders.Entry> e = Reminders.parse("12:00 News");
        // 10 minutes before: show it; two hours before: not yet.
        long noon = Instant.parse("2023-11-14T12:00:00Z").toEpochMilli();
        assertNull(Reminders.next(e, noon - 2 * 3_600_000L, UTC));
        Reminders.Entry hit = Reminders.next(e, noon - 10 * 60_000L, UTC);
        assertTrue(hit != null);
        // Five minutes after it rings: still showing; twenty minutes after: gone.
        assertTrue(Reminders.next(e, noon + 5 * 60_000L, UTC) != null);
        assertNull(Reminders.next(e, noon + 20 * 60_000L, UTC));
    }

    @Test
    public void icsParsesEventsInWindow() throws Exception {
        String body = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n"
                + "SUMMARY:Uji \u26BD Match\r\nDTSTART:20231114T150000Z\r\nDTEND:20231114T170000Z\r\n"
                + "END:VEVENT\r\nBEGIN:VEVENT\r\nSUMMARY:Old\r\nDTSTART:20231101T100000Z\r\n"
                + "END:VEVENT\r\nEND:VCALENDAR\r\n";
        Instant from = Instant.parse("2023-11-14T00:00:00Z");
        List<Ics.Event> events = Ics.parse(new StringReader(body), UTC, from,
                from.plus(java.time.Duration.ofDays(2)));
        assertEquals(1, events.size());
        assertEquals(Instant.parse("2023-11-14T15:00:00Z"), events.get(0).start);
        assertEquals(Instant.parse("2023-11-14T17:00:00Z"), events.get(0).end);
        assertEquals("Uji ⚽ Match", events.get(0).title); // title as written; display strips emoji
    }

    @Test
    public void icsRejectsANonCalendar() {
        try {
            Ics.parse(new StringReader("<html>sign in</html>"), UTC,
                    Instant.EPOCH, Instant.parse("2200-01-01T00:00:00Z"));
            org.junit.Assert.fail("a web page is not a calendar");
        } catch (Ics.NotACalendar expected) {
            // expected
        } catch (java.io.IOException e) {
            org.junit.Assert.fail(e.toString());
        }
    }

    @Test
    public void linkNormaliseAndMask() {
        assertEquals("https://cal.example.com/x.ics",
                IcsFeed.normalise(" webcal://cal.example.com/x.ics "));
        assertEquals("", IcsFeed.normalise("javascript:alert(1)"));
        assertEquals("", IcsFeed.normalise("not a url"));
        assertEquals("", IcsFeed.normalise("http://cleartext.example.com/x.ics")); // no cleartext
        assertEquals("cal.example.com", IcsFeed.mask("https://cal.example.com/secret/key/basic.ics"));
    }
}
