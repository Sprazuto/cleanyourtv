package com.gathin.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TvProgramsTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long DAY = 24L * 60 * 60 * 1000;

    @Test public void dropsRowsEngagedWithMoreThanNinetyDaysAgo() {
        List<TvPrograms.Item> items = new ArrayList<>(Arrays.asList(
                TvPrograms.item(0, NOW - 91 * DAY, 0, 0),
                TvPrograms.item(0, NOW - 89 * DAY, 0, 0)));
        List<TvPrograms.Item> kept = TvPrograms.filterWatchNext(items, NOW);
        assertEquals(1, kept.size());
        assertEquals(NOW - 89 * DAY, kept.get(0).engagedMs);
    }

    @Test public void dropsContinueRowsThatArePracticallyOver() {
        List<TvPrograms.Item> items = new ArrayList<>(Arrays.asList(
                TvPrograms.item(0, NOW - DAY, 98, 100),   // 98% of a continue row: finished
                TvPrograms.item(0, NOW - DAY, 50, 100),   // mid-episode: still continue
                TvPrograms.item(1, NOW - DAY, 99, 100))); // a "next" row keeps whatever it has
        List<TvPrograms.Item> kept = TvPrograms.filterWatchNext(items, NOW);
        assertEquals(2, kept.size());
    }

    @Test public void sortsNewestEngagementFirstAndKeepsUndatedRowsLast() {
        List<TvPrograms.Item> items = new ArrayList<>(Arrays.asList(
                TvPrograms.item(0, NOW - 5 * DAY, 0, 0),
                TvPrograms.item(0, 0, 0, 0),
                TvPrograms.item(0, NOW - DAY, 0, 0)));
        List<TvPrograms.Item> kept = TvPrograms.filterWatchNext(items, NOW);
        assertEquals(3, kept.size());
        assertEquals(NOW - DAY, kept.get(0).engagedMs);
        assertEquals(NOW - 5 * DAY, kept.get(1).engagedMs);
        assertEquals(0, kept.get(2).engagedMs);
    }

    @Test public void capsARowAtFortyCards() {
        List<TvPrograms.Item> items = new ArrayList<>();
        for (int i = 0; i < 45; i++) items.add(TvPrograms.item(0, NOW - i, 0, 0));
        assertEquals(40, TvPrograms.filterWatchNext(items, NOW).size());
    }

    @Test public void progressNeedsPositionAndDuration() {
        assertTrue(TvPrograms.item(0, NOW, 0, 100).progress() < 0);
        assertTrue(TvPrograms.item(0, NOW, 50, 0).progress() < 0);
        assertEquals(0.5, TvPrograms.item(0, NOW, 50, 100).progress(), 0.001);
        assertEquals(1.0, TvPrograms.item(0, NOW, 150, 100).progress(), 0.001);
    }

    // ---- continue_watching_only / continue_watching_skip (filterSources) ----

    private static TvPrograms.Item card(String pkg) {
        TvPrograms.Item it = TvPrograms.item(0, NOW - DAY, 0, 0);
        it.pkg = pkg;
        return it;
    }

    private static TvPrograms.Row row(String key, String... pkgs) {
        List<TvPrograms.Item> items = new ArrayList<>();
        for (String p : pkgs) items.add(card(p));
        return new TvPrograms.Row(key, key, items);
    }

    private static List<String> list(String... pkgs) {
        return Arrays.asList(pkgs);
    }

    @Test public void emptyOnlyAndSkipKeepEveryRow() {
        List<TvPrograms.Row> rows = Arrays.asList(row("a", "netflix"), row("b", "spotify"));
        assertEquals(rows, TvPrograms.filterSources(rows, list(), list()));
    }

    @Test public void skipDropsAWholeChannelAndCardsInsideTheMergedRow() {
        List<TvPrograms.Row> rows = new ArrayList<>(Arrays.asList(
                row("watch-next", "netflix", "tvbrowser", "prime"),
                row("channel-9", "tvbrowser", "tvbrowser"),
                row("channel-4", "prime")));
        List<TvPrograms.Row> kept = TvPrograms.filterSources(rows, list(), list("tvbrowser"));
        assertEquals(2, kept.size());
        assertEquals("watch-next", kept.get(0).key);
        assertEquals(2, kept.get(0).items.size());         // netflix + prime cards stay
        assertEquals("channel-4", kept.get(1).key);        // the browser's own row is gone
    }

    @Test public void aNonEmptyOnlyListIsAWhitelist() {
        List<TvPrograms.Row> rows = new ArrayList<>(Arrays.asList(
                row("channel-4", "prime"),
                row("channel-9", "tvbrowser")));
        List<TvPrograms.Row> kept = TvPrograms.filterSources(rows, list("prime"), list());
        assertEquals(1, kept.size());
        assertEquals("channel-4", kept.get(0).key);
    }

    @Test public void skipWinsWhenAPackageIsInBothLists() {
        List<TvPrograms.Row> rows = new ArrayList<>(Arrays.asList(
                row("channel-4", "prime"),
                row("channel-6", "spotify")));
        List<TvPrograms.Row> kept = TvPrograms.filterSources(rows,
                list("prime", "spotify"), list("spotify"));
        assertEquals(1, kept.size());
        assertEquals("channel-4", kept.get(0).key);
    }

    // ---- forPackage (the contextual panel's per-app cards) ----

    @Test public void forPackageCollectsThatAppsCardsAcrossRowsInOrder() {
        List<TvPrograms.Row> rows = new ArrayList<>(Arrays.asList(
                row("watch-next", "netflix", "prime"),
                row("channel-9", "prime", "prime"),
                row("channel-4", "spotify")));
        List<TvPrograms.Item> found = TvPrograms.forPackage(rows, "prime", 6);
        assertEquals(3, found.size());
        assertEquals(rows.get(0).items.get(1), found.get(0));   // watch-next card first
        assertEquals(rows.get(1).items.get(1), found.get(2));
    }

    @Test public void forPackageIsEmptyForAnAppThatPublishesNothing() {
        List<TvPrograms.Row> rows = new ArrayList<>(Arrays.asList(
                row("channel-9", "prime"), row("channel-4", "spotify")));
        // YouTube on the owner's set: publishes nothing, so the panel shows the honest fallback.
        assertTrue(TvPrograms.forPackage(rows, "youtube", 6).isEmpty());
        assertTrue(TvPrograms.forPackage(rows, null, 6).isEmpty());
    }

    @Test public void forPackageHonoursTheCardLimit() {
        List<TvPrograms.Item> items = new ArrayList<>();
        for (int i = 0; i < 10; i++) items.add(card("prime"));
        List<TvPrograms.Row> rows = new ArrayList<>();
        rows.add(new TvPrograms.Row("channel-9", "channel-9", items));
        assertEquals(6, TvPrograms.forPackage(rows, "prime", 6).size());
        assertTrue(TvPrograms.forPackage(rows, "prime", 0).isEmpty());
    }
}
