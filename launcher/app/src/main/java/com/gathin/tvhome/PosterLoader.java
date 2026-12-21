package com.gathin.tvhome;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Poster art for the continue_watching rows: memory cache, then a disk cache in the app's cache dir,
 * then the network for https:// art or the content resolver for content:// and android.resource://
 * art. Fetches run on a small pool while Home is on screen; ContentRows closes the pool with Home.
 * This is the launcher's only use of INTERNET, and only while continue_watching is on.
 */
final class PosterLoader {
    private static final long DISK_CACHE_MAX = 32L * 1024 * 1024;
    private static final int CONNECT_MS = 10_000;
    private static final int READ_MS = 10_000;
    private static final int REDIRECTS = 3;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> mem;
    private final File dir;
    private final ContentResolver cr;
    private volatile boolean closed;

    PosterLoader(Context ctx) {
        int kb = (int) Math.min(12 * 1024, Runtime.getRuntime().maxMemory() / 8 / 1024);
        mem = new LruCache<String, Bitmap>(Math.max(1, kb)) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
        };
        dir = new File(ctx.getCacheDir(), "posters");
        cr = ctx.getContentResolver();
    }

    /** Receives the decoded bitmap on the main thread once it is in the memory cache. */
    interface Sink {
        void set(Bitmap b);
    }

    /** Load uri into view, sampled to about width x height px. Safe to call for every card. */
    void load(final String uri, final ImageView view, final int width, final int height) {
        load(uri, view, width, height, null);
    }

    /** As load, then runs onSet on the main thread once the view actually holds the bitmap. */
    void load(final String uri, final ImageView view, final int width, final int height,
              final Runnable onSet) {
        load(uri, width, height, view, view::setImageBitmap, onSet);
    }

    /**
     * As load, but hands the bitmap to sink for views that compose it themselves; tagView's tag
     * marks the pending uri so a stale fetch finishing late cannot overwrite newer art.
     */
    void load(final String uri, final int width, final int height, final View tagView,
              final Sink sink, final Runnable onSet) {
        if (uri == null) return;
        tagView.setTag(uri);
        // Keyed by uri AND target size: a bitmap sampled for a small card must never be
        // served to the fullscreen backdrop, or it gets stretched past its resolution.
        final String key = uri + "@" + width + "x" + height;
        Bitmap hit = mem.get(key);
        if (hit != null) {
            sink.set(hit);
            if (onSet != null) onSet.run();
            return;
        }
        try {
            pool.execute(() -> {
                Bitmap b = mem.get(key);
                if (b == null) b = fetch(uri, width, height);
                if (b != null) {
                    mem.put(key, b);
                    final Bitmap done = b;
                    main.post(() -> {
                        if (uri.equals(tagView.getTag())) {
                            sink.set(done);
                            if (onSet != null) onSet.run();
                        }
                    });
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    /** Stop the pool when Home is destroyed; queued fetches finish or drop. */
    void close() {
        closed = true;
        pool.shutdown();
    }

    /** The memory cache still holds bitmaps on a memory trim; drop it with the tiles. */
    void clearMemory() {
        mem.evictAll();
    }

    private Bitmap fetch(String uri, int width, int height) {
        try {
            File file = new File(dir, hash(uri));
            if (!file.isFile()) {
                byte[] data = read(uri);
                if (data == null || data.length == 0 || closed) return null;
                dir.mkdirs();
                File tmp = new File(dir, hash(uri) + ".tmp");
                try (OutputStream os = new FileOutputStream(tmp)) {
                    os.write(data);
                }
                if (!tmp.renameTo(file)) file = tmp;
                trim(dir);
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0) {
                file.delete();
                return null;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) {
                sample *= 2;
            }
            opts.inSampleSize = sample;
            Bitmap out = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            return out;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private byte[] read(String uri) throws Exception {
        try (InputStream in = open(uri)) {
            if (in == null) return null;
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) >= 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    private InputStream open(String uri) throws Exception {
        if (uri.startsWith("http://") || uri.startsWith("https://")) {
            String current = uri;
            for (int i = 0; i <= REDIRECTS; i++) {
                HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
                c.setConnectTimeout(CONNECT_MS);
                c.setReadTimeout(READ_MS);
                c.setInstanceFollowRedirects(true);
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String next = c.getHeaderField("Location");
                    c.disconnect();
                    if (next == null) return null;
                    current = new URL(new URL(current), next).toString();
                    continue;
                }
                return code == 200 ? c.getInputStream() : null;
            }
            return null;
        }
        return cr.openInputStream(android.net.Uri.parse(uri));
    }

    private static void trim(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_CACHE_MAX) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (File f : files) {
            if (total <= DISK_CACHE_MAX) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

    private static String hash(String uri) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(uri.getBytes("UTF-8"));
            StringBuilder s = new StringBuilder(d.length * 2);
            for (byte b : d) s.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            return s.toString();
        } catch (Exception e) {
            return String.valueOf(uri.hashCode());
        }
    }
}
