package io.github.sprazuto.homeglance;

import org.junit.Test;

import java.time.ZoneId;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The new opt-in sources' parsers and filters — pure JVM, no network. */
public class SourcesTest {

    // --- BMKG earthquakes ---

    private static final String QUAKES = "{\"Infogempa\":{\"gempa\":["
            + "{\"Tanggal\":\"21 Des 2026\",\"Jam\":\"10:00:00 WIB\",\"DateTime\":\"2026-12-21T03:00:00+00:00\","
            + "\"Magnitude\":\"5,9\",\"Wilayah\":\"201 km BaratDaya SERAMBAGIANTIMUR-MALUKU\","
            + "\"Dirasakan\":\"III Morowali\"},"
            + "{\"Tanggal\":\"21 Des 2026\",\"Jam\":\"09:00:00 WIB\",\"DateTime\":\"2026-12-21T02:00:00+00:00\","
            + "\"Magnitude\":\"4,2\",\"Wilayah\":\"5 km Tenggara CIANJUR-JABAR\",\"Dirasakan\":\"-\"}]}}";

    @Test public void quakesParseMagnitudeRegionAndId() {
        List<Bmkg.Quake> all = Bmkg.quakes(QUAKES);
        assertEquals(2, all.size());
        Bmkg.Quake q = all.get(0);
        assertEquals(5.9, q.mag, 0.001);
        assertEquals("201 km BaratDaya SERAMBAGIANTIMUR-MALUKU", q.region);
        assertEquals("2026-12-21T03:00:00+00:00", q.id);
        assertEquals("III Morowali", q.felt);
        assertTrue(q.atMs > 0);
    }

    @Test public void quakesIgnoreMalformedAnswers() {
        assertTrue(Bmkg.quakes("{}").isEmpty());
        assertTrue(Bmkg.quakes("not json").isEmpty());
        assertTrue(Bmkg.quakes("{\"Infogempa\":{\"gempa\":[]}}").isEmpty());
    }

    @Test public void quakeFilterHonoursMagnitudeFloorAndArea() {
        List<Bmkg.Quake> all = Bmkg.quakes(QUAKES);
        assertEquals(1, Bmkg.filter(all, 5.0, "").size());
        assertEquals(2, Bmkg.filter(all, 4.0, "").size());
        assertEquals(1, Bmkg.filter(all, 4.0, "maluku").size());
        assertTrue(Bmkg.filter(all, 4.0, "papua").isEmpty());
        assertTrue(Bmkg.filter(all, 6.0, "").isEmpty());
    }

    @Test public void quakeTextKeepsBmkgFormat() {
        Bmkg.Quake q = Bmkg.quakes(QUAKES).get(0);
        assertEquals("M5,9 · 201 km BaratDaya SERAMBAGIANTIMUR-MALUKU", Bmkg.quakeText(q));
    }

    // --- BMKG nowcast warnings ---

    private static final String RSS = "<?xml version=\"1.0\"?><rss><channel>"
            + "<item><title>Peringatan Dini Cuaca: Hujan Lebat di Jawa Barat</title>"
            + "<link>https://www.bmkg.go.id/alerts/nowcast/id/CJB20261221004_alert.xml</link>"
            + "<pubDate>Mon, 21 Dec 2026 19:08:00 +0700</pubDate>"
            + "<description>Berpotensi terjadi di Kec. Ciparay, Kec. Majalaya pukul 19:08-21:08.</description>"
            + "</item>"
            + "<item><title>Peringatan Dini Cuaca: Angin Kencang di Aceh</title>"
            + "<link>https://www.bmkg.go.id/alerts/nowcast/id/ACE20261221001_alert.xml</link>"
            + "<pubDate>Mon, 21 Dec 2026 18:00:00 +0700</pubDate>"
            + "<description>Wilayah Kec. Kuta Alam.</description>"
            + "</item></channel></rss>";

    @Test public void warnItemsParseCodeTitleAndDate() {
        List<Bmkg.Item> items = Bmkg.items(RSS);
        assertEquals(2, items.size());
        Bmkg.Item first = items.get(0);
        assertEquals("CJB20261221004", first.code);
        assertTrue(first.title.contains("Jawa Barat"));
        assertTrue(first.pubMs > 0);
    }

    @Test public void warnLocalMatchesProvinceOrDistrict() {
        Bmkg.Item first = Bmkg.items(RSS).get(0);
        assertTrue(Bmkg.local(first, "Jawa Barat"));
        assertTrue(Bmkg.local(first, "Ciparay"));   // a district inside the description
        assertFalse(Bmkg.local(first, "Aceh"));
        assertTrue(Bmkg.local(first, ""));          // no area configured: everything is local
    }

    @Test public void warnItemsIgnoreMalformedAnswers() {
        assertTrue(Bmkg.items("not xml").isEmpty());
        assertTrue(Bmkg.items("<rss></rss>").isEmpty());
    }

    @Test public void warnTextStripsPrefixAndCaps() {
        Bmkg.Item first = Bmkg.items(RSS).get(0);
        assertEquals("Hujan Lebat di Jawa Barat", Bmkg.warnText(first, 42));
        assertTrue(Bmkg.warnText(first, 12).length() <= 12);
    }

    // --- Air quality ---

    private static final String AIR = "{\"current\":{\"us_aqi\":87,\"pm2_5\":29.4}}";

    @Test public void airReadsAqiAndLabelsBands() {
        assertEquals(87, Air.aqi(AIR));
        assertEquals("Sedang", Air.label(87));
        assertEquals("Baik", Air.label(50));
        assertEquals("Sensitif", Air.label(101));
        assertEquals("Berbahaya", Air.label(400));
        assertEquals("AQI 87 · Sedang", Air.text(AIR));
    }

    @Test public void airMissesMalformedAnswers() {
        assertEquals(-1, Air.aqi("{}"));
        assertNull(Air.text("{}"));
        assertNull(Air.text("not json"));
    }

    // --- Rain forecast ---

    private static final String RAIN = "{\"hourly\":{"
            + "\"time\":[\"2026-12-21T18:00\",\"2026-12-21T19:00\",\"2026-12-21T20:00\"],"
            + "\"precipitation_probability\":[10,35,80]}}";
    private static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");

    @Test public void rainFindsFirstHourOverThreshold() {
        // "now" is 18:30 local: the running hour counts, 19:00 (35%) is under THRESHOLD,
        // so 20:00 (80%) is the first wet hour.
        long nowMs = java.time.LocalDateTime.of(2026, 12, 21, 18, 30)
                .atZone(ZONE).toInstant().toEpochMilli();
        Rain.Soon soon = Rain.next(RAIN, nowMs, ZONE);
        assertEquals(80, soon.prob);
        assertEquals("Hujan 80% · 20.00", Rain.text(soon, ZONE));
    }

    @Test public void rainMissesDryAndMalformedAnswers() {
        String dry = "{\"hourly\":{\"time\":[\"2026-12-21T18:00\"],"
                + "\"precipitation_probability\":[5]}}";
        long nowMs = java.time.LocalDateTime.of(2026, 12, 21, 18, 30)
                .atZone(ZONE).toInstant().toEpochMilli();
        assertNull(Rain.next(dry, nowMs, ZONE));
        assertNull(Rain.next("{}", nowMs, ZONE));
        assertNull(Rain.next("not json", nowMs, ZONE));
    }

    // --- Exchange rates ---

    private static final String FX = "{\"amount\":1.0,\"base\":\"USD\",\"date\":\"2026-12-18\","
            + "\"rates\":{\"IDR\":18420.4}}";

    @Test public void fxReadsRateDateAndFormats() {
        assertEquals(18420.4, Fx.rate(FX, "USDIDR"), 0.001);
        assertEquals("2026-12-18", Fx.date(FX));
        assertEquals("18.420", Fx.format(18420.4));
        String text = Fx.text(FX, "USDIDR");
        assertTrue(text.startsWith("USD→IDR 18.420"));
        assertTrue(text.contains("18 Des"));   // the rate's own date travels with it
    }

    @Test public void fxMissesMalformedAnswers() {
        assertTrue(Double.isNaN(Fx.rate("{}", "USDIDR")));
        assertNull(Fx.text("{}", "USDIDR"));
        assertNull(Fx.text("not json", "USDIDR"));
        assertTrue(Fx.url("USDIDR").contains("from=USD&to=IDR"));
    }
}
