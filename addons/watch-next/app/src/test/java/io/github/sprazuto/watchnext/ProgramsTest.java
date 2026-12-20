package io.github.sprazuto.watchnext;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class ProgramsTest {
    private static final long NOW = 1_700_000_000_000L;
    private static final long DAY = 24L * 60 * 60 * 1000;

    private Programs.Item item(long engagedDaysAgo, int type, long pos, long dur) {
        Programs.Item it = new Programs.Item();
        it.pkg = "pkg";
        it.title = "t";
        it.watchNextType = type;
        it.engagedMs = engagedDaysAgo < 0 ? 0 : NOW - engagedDaysAgo * DAY;
        it.posMs = pos;
        it.durMs = dur;
        return it;
    }

    @Test
    public void watchNext_dropsRowsOlderThan90Days() {
        List<Programs.Item> in = new ArrayList<>();
        in.add(item(89, 0, 0, 0));
        in.add(item(91, 0, 0, 0));
        assertEquals(1, Programs.filterWatchNext(in, NOW).size());
    }

    @Test
    public void watchNext_keepsARowWithNoEngagementTime() {
        List<Programs.Item> in = new ArrayList<>();
        in.add(item(-1, 0, 0, 0));
        assertEquals(1, Programs.filterWatchNext(in, NOW).size());
    }

    @Test
    public void watchNext_dropsAContinueRowPast97Percent() {
        List<Programs.Item> in = new ArrayList<>();
        in.add(item(1, 0, 98, 100));   // continue, 98%
        in.add(item(1, 0, 96, 100));   // continue, 96%
        in.add(item(1, 1, 99, 100));   // "next", 99% - not a continue row
        in.add(item(1, 0, 50, 0));     // continue, no duration - progress unreadable
        List<Programs.Item> out = Programs.filterWatchNext(in, NOW);
        assertEquals(3, out.size());
    }

    @Test
    public void watchNext_sortsNewestEngagementFirst() {
        List<Programs.Item> in = new ArrayList<>();
        Programs.Item old = item(10, 0, 0, 0);
        Programs.Item fresh = item(1, 0, 0, 0);
        Programs.Item undated = item(-1, 0, 0, 0);
        in.add(old);
        in.add(undated);
        in.add(fresh);
        List<Programs.Item> out = Programs.filterWatchNext(in, NOW);
        assertSame(fresh, out.get(0));
        assertSame(old, out.get(1));
        assertSame(undated, out.get(2));
    }

    @Test
    public void watchNext_capsAtMaxPerRow() {
        List<Programs.Item> in = new ArrayList<>();
        for (int i = 0; i < Programs.MAX_PER_ROW + 10; i++) in.add(item(1, 0, 0, 0));
        assertEquals(Programs.MAX_PER_ROW, Programs.filterWatchNext(in, NOW).size());
    }

    @Test
    public void channelRows_skipsEmptyChannelsAndSortsFullestFirst() {
        Programs.RowModel a = new Programs.RowModel();
        a.name = "beta";
        a.items.add(new Programs.Item());
        Programs.RowModel b = new Programs.RowModel();
        b.name = "alpha";
        b.items.add(new Programs.Item());
        b.items.add(new Programs.Item());
        Programs.RowModel empty = new Programs.RowModel();
        empty.name = "empty";
        Map<Long, Programs.RowModel> channels = new TreeMap<>();
        channels.put(1L, a);
        channels.put(2L, b);
        channels.put(3L, empty);
        List<Programs.RowModel> rows = Programs.channelRows(channels);
        assertEquals(2, rows.size());
        assertSame(b, rows.get(0));
        assertSame(a, rows.get(1));
    }
}
