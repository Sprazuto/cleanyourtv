package io.github.sprazuto.watchnext;

import android.content.ContentResolver;
import android.database.Cursor;
import android.media.tv.TvContract;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the rows other apps publish to the TV provider: their Continue watching (Watch Next) rows and
 * their preview channels. The rules come from docs/watch-next.md: query with a named projection and no
 * selection - a caller without ACCESS_ALL_EPG_DATA gets a SecurityException for a selection, and a null
 * projection can name a column a provider's table does not have (split_id on Philips TPM191E).
 */
public final class Programs {
    /** A Watch Next row engaged with longer ago than this is dropped. */
    static final long MAX_AGE_MS = 90L * 24 * 60 * 60 * 1000;
    /** A "continue" row past this share of its video counts as done, not continue. */
    static final double DONE_PROGRESS = 0.97;
    /** Cards one row shows at most. */
    static final int MAX_PER_ROW = 40;

    /** One card: a watch-next row or a preview program. Fields are plain for the JVM tests. */
    public static final class Item {
        public String pkg;
        public String title;
        public String detail;
        public String poster;
        public String intent;
        public int watchNextType = -1;
        public long channelId;
        public long posMs;
        public long durMs;
        public long engagedMs;

        /** Playback progress 0..1, or -1 when the publisher gave no duration. */
        public double progress() {
            return durMs > 0 && posMs > 0 ? Math.min(1.0, (double) posMs / durMs) : -1;
        }
    }

    /** One screen row: its header text, the publishing package and its cards. */
    public static final class RowModel {
        public String name;
        public String pkg;
        public final List<Item> items = new ArrayList<>();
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
            TvContract.WatchNextPrograms.COLUMN_CONTENT_ID,
    };

    private static final String[] CH_PROJECTION = {
            TvContract.Channels._ID,
            TvContract.Channels.COLUMN_PACKAGE_NAME,
            TvContract.Channels.COLUMN_DISPLAY_NAME,
            TvContract.Channels.COLUMN_TYPE,
            TvContract.Channels.COLUMN_BROWSABLE,
            TvContract.Channels.COLUMN_APP_LINK_INTENT_URI,
    };

    private static final String[] PP_PROJECTION = {
            TvContract.PreviewPrograms._ID,
            TvContract.PreviewPrograms.COLUMN_CHANNEL_ID,
            TvContract.PreviewPrograms.COLUMN_PACKAGE_NAME,
            TvContract.PreviewPrograms.COLUMN_TITLE,
            TvContract.PreviewPrograms.COLUMN_EPISODE_TITLE,
            TvContract.PreviewPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContract.PreviewPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI,
            TvContract.PreviewPrograms.COLUMN_INTENT_URI,
            TvContract.PreviewPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContract.PreviewPrograms.COLUMN_DURATION_MILLIS,
            TvContract.PreviewPrograms.COLUMN_TYPE,
            TvContract.PreviewPrograms.COLUMN_WEIGHT,
    };

    private Programs() {}

    /** Every visible Watch Next row, unfiltered; filterWatchNext() applies the age and progress rules. */
    public static List<Item> watchNext(ContentResolver cr) {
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
    public static Map<Long, RowModel> channels(ContentResolver cr) {
        Map<Long, RowModel> out = new TreeMap<>();
        try (Cursor c = cr.query(TvContract.Channels.CONTENT_URI, CH_PROJECTION, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                RowModel r = new RowModel();
                r.pkg = str(c, "package_name");
                r.name = str(c, "display_name");
                out.put(c.getLong(0), r);
            }
        } catch (RuntimeException e) {
            return out;
        }
        return out;
    }

    /** Fill each channel's items from preview_programs, capped at MAX_PER_ROW. */
    public static void preview(ContentResolver cr, Map<Long, RowModel> channels) {
        try (Cursor c = cr.query(TvContract.PreviewPrograms.CONTENT_URI, PP_PROJECTION, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                RowModel r = channels.get(num(c, "channel_id", -1));
                if (r == null || r.items.size() >= MAX_PER_ROW) continue;
                Item it = new Item();
                it.pkg = r.pkg;
                it.channelId = num(c, "channel_id", -1);
                it.title = str(c, "title");
                it.detail = detail(str(c, "episode_title"), str(c, "season_display_number"),
                        str(c, "episode_display_number"));
                it.poster = str(c, "poster_art_uri");
                it.intent = str(c, "intent_uri");
                it.posMs = num(c, "last_playback_position_millis", 0);
                it.durMs = num(c, "duration_millis", 0);
                r.items.add(it);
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

    /** Channel rows with at least one program, fullest first, then by name. */
    static List<RowModel> channelRows(Map<Long, RowModel> channels) {
        List<RowModel> out = new ArrayList<>();
        for (RowModel r : channels.values()) {
            if (!r.items.isEmpty()) out.add(r);
        }
        out.sort((a, b) -> a.items.size() != b.items.size()
                ? Integer.compare(b.items.size(), a.items.size())
                : String.CASE_INSENSITIVE_ORDER.compare(name(a), name(b)));
        return out;
    }

    static String name(RowModel r) {
        return r.name != null ? r.name : "";
    }

    private static String detail(String episode, String season, String episodeNumber) {
        StringBuilder d = new StringBuilder();
        if (season != null && !season.isEmpty()) d.append('S').append(season);
        if (episodeNumber != null && !episodeNumber.isEmpty()) {
            if (d.length() > 0) d.append(' ');
            d.append('E').append(episodeNumber);
        }
        if (episode != null && !episode.isEmpty()) {
            if (d.length() > 0) d.append(" · ");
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
}
