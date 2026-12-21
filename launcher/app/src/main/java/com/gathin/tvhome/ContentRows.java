package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.media.tv.TvContract;
import android.os.Handler;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * continue_watching (config.xml or a theme, off by default): reads the preview channels other apps
 * publish to the TV provider - the same data the stock Google TV home draws as rows - and feeds it to
 * the contextual panel, where it shows when the publishing app's tile takes focus.
 *
 * Owns the provider reads (a single background thread, like GameDay) and the poster loader the panel's
 * cards draw from. The launcher needs two permissions it otherwise refuses on purpose:
 * READ_TV_LISTINGS to read the provider (a runtime permission, so a TV without it granted sees no
 * content) and INTERNET for the poster art apps publish as https URIs - the launcher's only network
 * use, and only while this key is on. tests/test_launcher_no_network.py stays red on this fork for
 * that reason; see the commit message.
 */
final class ContentRows {
    private final Context ctx;
    private final Handler main;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ContentObserver observer;
    private final PosterLoader posters;
    /** continue_watching_only / continue_watching_skip: the packages whose items may show. */
    private final List<String> only;
    private final List<String> skip;
    private boolean watching;
    private List<TvPrograms.Row> rows = Collections.emptyList();
    /** Lets the contextual panel repaint when provider data lands or changes. */
    private Runnable onRowsChanged;

    private ContentRows(Context ctx, Handler main, List<String> only, List<String> skip) {
        this.ctx = ctx;
        this.main = main;
        this.only = only;
        this.skip = skip;
        posters = new PosterLoader(ctx);
        observer = new ContentObserver(main) {
            @Override public void onChange(boolean selfChange) {
                read();
            }
        };
    }

    /** Null when the key is off or the single-row layout has no panel to feed. */
    static ContentRows create(Context ctx, Config cfg, Handler main) {
        return cfg.continueWatching && !cfg.singleRow
                ? new ContentRows(ctx, main, cfg.continueWatchingOnly, cfg.continueWatchingSkip)
                : null;
    }

    /** Home is on screen: read the provider and watch it for changes, as GameDay does for its add-on. */
    void start() {
        read();
        if (watching) return;
        watching = true;
        ContentResolver cr = ctx.getContentResolver();
        cr.registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, observer);
        cr.registerContentObserver(TvContract.PreviewPrograms.CONTENT_URI, true, observer);
        cr.registerContentObserver(TvContract.Channels.CONTENT_URI, true, observer);
    }

    void stop() {
        if (!watching) return;
        watching = false;
        ctx.getContentResolver().unregisterContentObserver(observer);
    }

    void shutdown() {
        stop();
        io.shutdown();
        posters.close();
    }

    /** Home in the background under memory pressure: the poster bitmaps go with the tiles. */
    void trimMemory() {
        posters.clearMemory();
    }

    /** Reads the provider off the main thread; READ_TV_LISTINGS missing shows no content. */
    void read() {
        if (ctx.checkSelfPermission("android.permission.READ_TV_LISTINGS") != PackageManager.PERMISSION_GRANTED) {
            publish(Collections.emptyList());
            return;
        }
        try {
            io.execute(() -> {
                List<TvPrograms.Row> found = TvPrograms.filterSources(
                        TvPrograms.read(ctx.getContentResolver(),
                                System.currentTimeMillis(), ctx.getString(R.string.continue_watching)),
                        only, skip);
                main.post(() -> publish(found));
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void publish(List<TvPrograms.Row> found) {
        rows = found;
        if (onRowsChanged != null) onRowsChanged.run();
    }

    /** What the focused app publishes, at most `limit` cards; empty when it publishes nothing. */
    List<TvPrograms.Item> itemsForPackage(String pkg, int limit) {
        return TvPrograms.forPackage(rows, pkg, limit);
    }

    /** The panel reuses the rows' poster cache rather than keeping a second copy of the art. */
    PosterLoader posters() {
        return posters;
    }

    void setOnRowsChanged(Runnable r) {
        onRowsChanged = r;
    }

    /** OK on a card: the deep link the app published, or the app itself when there is none. */
    void open(TvPrograms.Item it) {
        Intent i = null;
        if (it.intent != null) {
            try {
                i = Intent.parseUri(it.intent, 0);
            } catch (java.net.URISyntaxException ignored) {
            }
        }
        if (i == null && it.pkg != null) {
            i = ctx.getPackageManager().getLaunchIntentForPackage(it.pkg);
        }
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(ctx, ctx.getString(R.string.cant_open,
                    it.title != null ? it.title : it.pkg), Toast.LENGTH_SHORT).show();
        }
    }
}
