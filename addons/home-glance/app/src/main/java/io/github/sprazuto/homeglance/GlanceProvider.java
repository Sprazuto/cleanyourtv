package io.github.sprazuto.homeglance;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * The glance rows for the Clean Your TV launcher's home_glance panel (docs/modules.md). Read-only and exported
 * without a permission: it holds only what Home shows anyway. Rows without times (weather, headlines) carry
 * start_ms and end_ms of 0, which Home shows as static rotating text.
 */
public final class GlanceProvider extends ContentProvider {
    static final String AUTHORITY = "io.github.sprazuto.homeglance.turns";
    static final Uri TURNS = Uri.parse("content://" + AUTHORITY + "/turns");
    static final String[] COLUMNS = {"top_line", "word", "start_ms", "end_ms", "colour", "calendar", "turn_seconds"};

    static void changed(Context ctx) {
        ctx.getContentResolver().notifyChange(TURNS, null);
    }

    @Override
    public boolean onCreate() {
        Context ctx = getContext();
        if (ctx != null) RefreshJob.schedule(ctx);
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (!"turns".equals(uri.getLastPathSegment())) return null;
        Context ctx = getContext();
        if (ctx == null) return null;
        Repository repo = new Repository(ctx);
        long now = System.currentTimeMillis();
        int seconds = repo.turnSeconds();
        MatrixCursor c = new MatrixCursor(COLUMNS);
        for (Repository.Turn t : repo.turns(now)) {
            c.addRow(new Object[] {t.topLine, t.word, t.startMs, t.endMs, t.colour, t.source, seconds});
        }
        c.setNotificationUri(ctx.getContentResolver(), TURNS);
        Background.refresh(ctx);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd." + AUTHORITY + ".turn";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }
}
