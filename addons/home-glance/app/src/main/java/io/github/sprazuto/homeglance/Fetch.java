package io.github.sprazuto.homeglance;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * One HTTP GET, on the background thread only. Redirects are followed by hand — up to https from http, never
 * down — and a body over 5 MB is refused, so a misbehaving endpoint cannot fill the TV's memory.
 */
final class Fetch {
    static final int MAX_BYTES = 5 * 1024 * 1024;
    static final int MAX_REDIRECTS = 5;

    private final int connectMs;
    private final int readMs;

    Fetch() {
        this(15_000, 30_000);
    }

    Fetch(int connectMs, int readMs) {
        this.connectMs = connectMs;
        this.readMs = readMs;
    }

    static final class Error extends Exception {
        Error(String message) {
            super(message);
        }
    }

    /** The body as UTF-8 text; throws Error with a short reason to show. */
    String get(String link) throws Error {
        try {
            URL url = new URL(link);
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                try {
                    conn.setConnectTimeout(connectMs);
                    conn.setReadTimeout(readMs);
                    conn.setInstanceFollowRedirects(false);
                    conn.setRequestProperty("User-Agent", "HomeGlance/1 (Android TV)");
                    int code = conn.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        URL next = nextHop(url, conn.getHeaderField("Location"));
                        if (next == null) throw new Error("Link moved (" + code + ")");
                        url = next;
                        continue;
                    }
                    if (code != HttpURLConnection.HTTP_OK) throw new Error("Link refused (" + code + ")");
                    return body(conn);
                } finally {
                    conn.disconnect();
                }
            }
            throw new Error("Too many redirects");
        } catch (IOException e) {
            throw new Error("No answer");
        }
    }

    private static String body(HttpURLConnection conn) throws IOException, Error {
        if (conn.getContentLengthLong() > MAX_BYTES) throw new Error("Over 5 MB");
        try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16 * 1024];
            long total = 0;
            for (int n = in.read(buf); n >= 0; n = in.read(buf)) {
                total += n;
                if (total > MAX_BYTES) throw new Error("Over 5 MB");
                out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    /**
     * Where a redirect leads, or null when it must not be followed: up to https from http, and http to http,
     * never down from https.
     */
    static URL nextHop(URL from, String location) {
        if (location == null || location.trim().isEmpty()) return null;
        try {
            URL to = new URL(from, location.trim());
            String scheme = to.getProtocol().toLowerCase(java.util.Locale.ROOT);
            if (scheme.equals("https")) return to;
            if (scheme.equals("http") && from.getProtocol().equalsIgnoreCase("http")) return to;
            return null;
        } catch (java.net.MalformedURLException bad) {
            return null;
        }
    }
}
