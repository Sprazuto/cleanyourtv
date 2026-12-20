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
                + "&current=temperature_2m,weather_code&timezone=auto",
                Weather.forecastUrl(-6.90389, 107.60861));
    }

    @Test public void wmoCodesHaveIndonesianWords() {
        assertEquals("Cerah", Weather.describe(0));
        assertEquals("Berkabut", Weather.describe(45));
        assertEquals("Hujan", Weather.describe(61));
        assertEquals("Badai petir", Weather.describe(95));
        assertEquals("Cuaca", Weather.describe(-1));
    }
}
