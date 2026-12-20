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
}
