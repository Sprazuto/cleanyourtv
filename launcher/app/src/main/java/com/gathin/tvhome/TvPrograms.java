package com.gathin.tvhome;

import android.content.ContentResolver;
import android.database.Cursor;
import android.media.tv.TvContract;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The rows other apps publish to the TV provider: their Continue watching (Watch Next) rows and their
 * preview channels, read for the continue_watching home rows (ContentRows). The rules come from
 * docs/watch-next.md: query with a named projection and no selection - a caller without
 * ACCESS_ALL_EPG_DATA gets a SecurityException for a selection, and a null projection can name a
 * column a provider's table does not have (split_id on Philips TPM191E). Without that permission a
 * query returns the caller's own rows plus every row marked searchable, which is exactly the set the
 * stock home's channels show.
 */
final class TvPrograms {
    /** A Watch Next row engaged with longer ago than this is dropped. */
    static final long MAX_AGE_MS = 90L * 24 * 60 * 60 * 1000;
    /** A "continue" row past this share of its video counts as done, not continue. */
    static final double DONE_PROGRESS = 0.97;
    /** Cards one row shows at most. */
    static final int MAX_PER_ROW = 40;

    /** One card: a watch-next row or a preview program. Fields are plain for the JVM tests. */
    static final class Item {
        String pkg;
        String title;
        String detail;
        String poster;
        String intent;
        int watchNextType = -1;
        long posMs;
        long durMs;
        long engagedMs;

        /** Playback progress 0..1, or -1 when the publisher gave no duration. */
        double progress() {
            return durMs > 0 && posMs > 0 ? Math.min(1.0, (double) posMs / durMs) : -1;
        }
    }

    /** One home row: a stable key for its view id, the header text and its cards. */
    static final class Row {
        final String key;
        final String title;
        final List<Item> items;

        Row(String key, String title, List<Item> items) {
            this.key = key;
            this.title = title;
            this.items = items;
        }
    }

    /** A preview channel while its programs are collected. */
    private static final class Channel {
        long id;
        String pkg;
        String name;
        final List<Item> items = new ArrayList<>();
    }

    private static final String[] WN_PROJECTION = {
            TvContract.WatchNextPrograms._ID,
            TvContract.WatchNextPrograms.COLUMN_PACKAGE_NAME,
            TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
            TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_TITLE,
            TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE,
            TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContract.WatchNextPrograms.COLUMN_INTENT_URI,
    };

    private static final String[] CH_PROJECTION = {
            TvContract.Channels._ID,
            TvContract.Channels.COLUMN_PACKAGE_NAME,
            TvContract.Channels.COLUMN_DISPLAY_NAME,
    };

    private static final String[] PP_PROJECTION = {
            TvContract.PreviewPrograms._ID,
            TvContract.PreviewPrograms.COLUMN_CHANNEL_ID,
            TvContract.PreviewPrograms.COLUMN_TITLE,
            TvContract.PreviewPrograms.COLUMN_EPISODE_TITLE,
            TvContract.PreviewPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContract.PreviewPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI,
            TvContract.PreviewPrograms.COLUMN_INTENT_URI,
            TvContract.PreviewPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContract.PreviewPrograms.COLUMN_DURATION_MILLIS,
    };

    private TvPrograms() {}

    /**
     * The home rows the provider currently offers: the Continue watching row first when it has cards,
     * then one row per non-empty preview channel. Called on a background thread; an empty list when
     * READ_TV_LISTINGS is missing or no app publishes rows.
     */
    static List<Row> read(ContentResolver cr, long nowMs, String continueTitle) {
        List<Row> rows = new ArrayList<>();
        List<Item> cont = filterWatchNext(watchNext(cr), nowMs);
        if (!cont.isEmpty()) rows.add(new Row("watch-next", continueTitle, cont));
        Map<Long, Channel> channels = channels(cr);
        preview(cr, channels);
        for (Channel ch : channelRows(channels)) {
            String name = ch.name != null && !ch.name.isEmpty() ? ch.name : ch.pkg;
            rows.add(new Row("channel-" + ch.id, name, ch.items));
        }
        return rows;
    }

    /**
     * The cards one app publishes, across every row, in row order, at most `limit` - the contextual
     * panel's source on Home. An empty list for a null package or an app that publishes nothing, so the
     * panel can say so honestly instead of showing another app's content.
     */
    static List<Item> forPackage(List<Row> rows, String pkg, int limit) {
        List<Item> out = new ArrayList<>();
        if (pkg == null || limit <= 0) return out;
        for (Row row : rows) {
            for (Item it : row.items) {
                if (pkg.equals(it.pkg)) out.add(it);
                if (out.size() >= limit) return out;
            }
        }
        return out;
    }

    /** Every visible Watch Next row, unfiltered; filterWatchNext() applies the age and progress rules. */
    static List<Item> watchNext(ContentResolver cr) {
        List<Item> out = new ArrayList<>();
        try (Cursor c = cr.query(TvContract.WatchNextPrograms.CONTENT_URI, WN_PROJECTION, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                Item it = new Item();
                it.pkg = str(c, "package_name");
                it.watchNextType = (int) num(c, "watch_next_type", 0);
                it.engagedMs = num(c, "last_engagement_time_utc_millis", 0);
                it.posMs = num(c, "last_playback_position_millis", 0);
                it.durMs = num(c, "duration_millis", 0);
                it.title = str(c, "title");
                it.detail = detail(str(c, "episode_title"), str(c, "season_display_number"),
                        str(c, "episode_display_number"));
                it.poster = str(c, "poster_art_uri");
                it.intent = str(c, "intent_uri");
                out.add(it);
            }
        } catch (RuntimeException e) {
            return out;
        }
        return out;
    }

    /** Preview channels keyed by id, in table order. */
    private static Map<Long, Channel> channels(ContentResolver cr) {
        Map<Long, Channel> out = new TreeMap<>();
        try (Cursor c = cr.query(TvContract.Channels.CONTENT_URI, CH_PROJECTION, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                Channel ch = new Channel();
                ch.id = c.getLong(0);
                ch.pkg = str(c, "package_name");
                ch.name = str(c, "display_name");
                out.put(c.getLong(0), ch);
            }
        } catch (RuntimeException e) {
            return out;
        }
        return out;
    }

    /** Fill each channel's items from preview_programs, capped at MAX_PER_ROW. */
    private static void preview(ContentResolver cr, Map<Long, Channel> channels) {
        try (Cursor c = cr.query(TvContract.PreviewPrograms.CONTENT_URI, PP_PROJECTION, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                Channel ch = channels.get(num(c, "channel_id", -1));
                if (ch == null || ch.items.size() >= MAX_PER_ROW) continue;
                Item it = new Item();
                it.pkg = ch.pkg;
                it.title = str(c, "title");
                it.detail = detail(str(c, "episode_title"), str(c, "season_display_number"),
                        str(c, "episode_display_number"));
                it.poster = str(c, "poster_art_uri");
                it.intent = str(c, "intent_uri");
                it.posMs = num(c, "last_playback_position_millis", 0);
                it.durMs = num(c, "duration_millis", 0);
                ch.items.add(it);
            }
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * The Continue watching row: rows engaged with in the last 90 days, and "continue" rows whose
     * playback is not past 97%, newest engagement first. A row without an engagement time cannot be
     * aged, so it is kept and sorts last.
     */
    static List<Item> filterWatchNext(List<Item> items, long nowMs) {
        List<Item> out = new ArrayList<>();
        for (Item it : items) {
            if (it.engagedMs > 0 && nowMs - it.engagedMs > MAX_AGE_MS) continue;
            if (it.watchNextType == TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
                    && it.progress() > DONE_PROGRESS) continue;
            out.add(it);
        }
        out.sort((a, b) -> Long.compare(b.engagedMs, a.engagedMs));
        return out.size() > MAX_PER_ROW ? out.subList(0, MAX_PER_ROW) : out;
    }

    /**
     * continue_watching_only / continue_watching_skip: the packages whose cards may appear in the
     * rows. "only" non-empty is a whitelist; "skip" wins when a package sits in both. The merged
     * Continue watching row keeps its other packages' cards, and a row left with none drops out.
     * Both empty returns the rows untouched, so the default path allocates nothing.
     */
    static List<Row> filterSources(List<Row> rows, List<String> only, List<String> skip) {
        if (only.isEmpty() && skip.isEmpty()) return rows;
        List<Row> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            List<Item> kept = null;
            for (int i = 0; i < r.items.size(); i++) {
                Item it = r.items.get(i);
                String p = it.pkg != null ? it.pkg : "";
                if (skip.contains(p) || (!only.isEmpty() && !only.contains(p))) {
                    if (kept == null) kept = new ArrayList<>(r.items.subList(0, i));
                } else if (kept != null) {
                    kept.add(it);
                }
            }
            if (kept == null) out.add(r);
            else if (!kept.isEmpty()) out.add(new Row(r.key, r.title, kept));
        }
        return out;
    }

    /** Channel rows with at least one program, fullest first, then by name. */
    static List<Channel> channelRows(Map<Long, Channel> channels) {
        List<Channel> out = new ArrayList<>();
        for (Channel ch : channels.values()) {
            if (!ch.items.isEmpty()) out.add(ch);
        }
        out.sort((a, b) -> a.items.size() != b.items.size()
                ? Integer.compare(b.items.size(), a.items.size())
                : String.CASE_INSENSITIVE_ORDER.compare(
                        a.name != null ? a.name : "", b.name != null ? b.name : ""));
        return out;
    }

    private static String detail(String episode, String season, String episodeNumber) {
        StringBuilder d = new StringBuilder();
        if (season != null && !season.isEmpty()) d.append('S').append(season);
        if (episodeNumber != null && !episodeNumber.isEmpty()) {
            if (d.length() > 0) d.append(' ');
            d.append('E').append(episodeNumber);
        }
        if (episode != null && !episode.isEmpty()) {
            if (d.length() > 0) d.append(" \u00B7 ");
            d.append(episode);
        }
        return d.toString();
    }

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return i < 0 || c.isNull(i) ? null : c.getString(i);
    }

    private static long num(Cursor c, String col, long fallback) {
        int i = c.getColumnIndex(col);
        return i < 0 || c.isNull(i) ? fallback : c.getLong(i);
    }

    /** For tests: an Item with the fields the filters read. */
    static Item item(int watchNextType, long engagedMs, long posMs, long durMs) {
        Item it = new Item();
        it.watchNextType = watchNextType;
        it.engagedMs = engagedMs;
        it.posMs = posMs;
        it.durMs = durMs;
        return it;
    }

}
