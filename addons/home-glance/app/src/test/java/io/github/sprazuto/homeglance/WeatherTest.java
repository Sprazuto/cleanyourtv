package io.github.sprazuto.homeglance;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WeatherTest {
    private static final String GEOCODE = "{\"results\":[{\"id\":1650357,\"name\":\"Bandung\","
            + "\"latitude\":-6.90389,\"longitude\":107.60861,\"country\":\"Indonesia\"}]}";

    private static final String CURRENT = "{\"current\":{\"time\":\"2026-10-28T10:00\",\"interval\":900,"
            + "\"temperature_2m\":25.7,\"weather_code\":3}}";

    @Test public void geocodeReadsTheFirstResult() {
        double[] ll = Weather.geocode(GEOCODE);
        assertEquals(-6.90389, ll[0], 0.0001);
        assertEquals(107.60861, ll[1], 0.0001);
    }

    @Test public void geocodeMissesAnEmptyAnswer() {
        assertNull(Weather.geocode("{\"results\":[]}"));
        assertNull(Weather.geocode("{}"));
        assertNull(Weather.geocode("not json"));
    }

    @Test public void currentRoundsAndDescribes() {
        assertEquals("26°C · Berawan", Weather.current(CURRENT));
    }

    @Test public void currentMissesBadAnswers() {
        assertNull(Weather.current("{}"));
        assertNull(Weather.current("not json"));
    }

    @Test public void urlsAreHttpsAndEncodeTheCity() {
        assertTrue(Weather.geocodeUrl("Kota Bandung").startsWith("https://"));
        assertTrue(Weather.geocodeUrl("Kota Bandung").contains("Kota%20Bandung")
                || Weather.geocodeUrl("Kota Bandung").contains("Kota+Bandung"));
        assertEquals("https://api.open-meteo.com/v1/forecast?latitude=-6.9039&longitude=107.6086"
                + "&current=temperature_2m,weather_code"
                + "&daily=temperature_2m_max,temperature_2m_min&forecast_days=3"
                + "&timezone=auto",
                Weather.forecastUrl(-6.90389, 107.60861));
    }

    private static final String WITH_DAILY = "{\"current\":{\"temperature_2m\":25.7,\"weather_code\":3},"
            + "\"daily\":{\"time\":[\"2026-10-28\",\"2026-10-29\",\"2026-10-30\"],"
            + "\"temperature_2m_max\":[31.4,30.1,29.9],\"temperature_2m_min\":[24.2,23.0,22.4]}}";

    @Test public void tempIsJustTheDegrees() {
        assertEquals("26°", Weather.temp(WITH_DAILY));
        assertEquals("", Weather.temp("{}"));
    }

    @Test public void codeReadsTheWmoCode() {
        assertEquals(3, Weather.code(WITH_DAILY));
        assertEquals(-1, Weather.code("{}"));
    }

    @Test public void daysNameTodayAndTomorrow() {
        java.time.ZoneId wib = java.time.ZoneId.of("Asia/Jakarta");
        // Whatever today is, day names must read "Hari ini"/"Besok" for the first two entries. Craft the
        // fixture around today so the check holds any day it runs.
        java.time.LocalDate today = java.time.LocalDate.now(wib);
        String json = "{\"daily\":{\"time\":[\"" + today + "\",\"" + today.plusDays(1) + "\",\""
                + today.plusDays(2) + "\"],"
                + "\"temperature_2m_max\":[31.4,30.1,29.9],\"temperature_2m_min\":[24.2,23.0,22.4]}}";
        String line = Weather.days(json, wib);
        assertTrue(line.startsWith("Hari ini 24–31° · Besok 23–30° · "));
        assertTrue(line.endsWith("°"));
    }

    @Test public void daysSurviveBadAnswers() {
        assertEquals("", Weather.days("{}", java.time.ZoneId.of("Asia/Jakarta")));
        assertEquals("", Weather.days("not json", java.time.ZoneId.of("Asia/Jakarta")));
    }

    @Test public void emojiFollowsTheCode() {
        assertEquals("☀️", Weather.emoji(0));
        assertEquals("🌧️", Weather.emoji(61));
        assertEquals("⛈️", Weather.emoji(95));
        assertEquals("🌡️", Weather.emoji(-1));
    }

    @Test public void wmoCodesHaveIndonesianWords() {
        assertEquals("Cerah", Weather.describe(0));
        assertEquals("Berkabut", Weather.describe(45));
        assertEquals("Hujan", Weather.describe(61));
        assertEquals("Badai petir", Weather.describe(95));
        assertEquals("Cuaca", Weather.describe(-1));
    }
}
