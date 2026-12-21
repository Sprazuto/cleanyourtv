package io.github.shiruiliu.floatingclock;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * An iCal source for the pill: fetches the address in its pref, keeps the last good copy on
 * disk (a failed fetch or a non-calendar body never erases it), and offers the next event for
 * the info slot. Two instances exist: CALENDAR (the owner's pasted link) and AGENDA (public
 * holidays/agendas). Fetches run on the view's background executor at most every STALE_MS;
 * the link itself is never logged and only its host is shown in settings.
 */
final class IcsFeed {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final long STALE_MS = 30 * 60_000L;
    /** The pill cares about today and tomorrow; parsing a year of events would be waste. */
    private static final long HORIZON_MS = 36 * 3_600_000L;
    /** The agenda looks further out: a holiday next week still glances ahead of time. */
    private static final long AGENDA_HORIZON_MS = 7 * 24 * 3_600_000L;
    private static final int MAX_REDIRECTS = 5;

    /** The owner's own calendar: toggled by the Calendar events switch. */
    static final IcsFeed CALENDAR = new IcsFeed("feed.ics", HORIZON_MS);
    /** Public holidays/agendas: toggled by the Holidays switch, prefilled with a public ICS. */
    static final IcsFeed AGENDA = new IcsFeed("agenda.ics", AGENDA_HORIZON_MS);

    private final String file;
    private final long horizonMs;

    /** The parsed events from the last good fetch, soonest first; empty until one succeeds. */
    private volatile List<Ics.Event> events = new ArrayList<>();
    private volatile String fetchedLink;
    private volatile long lastFetchMs;
    private volatile boolean fetching;

    private IcsFeed(String file, long horizonMs) {
        this.file = file;
        this.horizonMs = horizonMs;
    }

    /** The stored URL cleaned for use: webcal:// becomes https://, anything else is refused. */
    static String normalise(String raw) {
        String link = raw == null ? "" : raw.trim();
        if (link.toLowerCase(Locale.ROOT).startsWith("webcal://")) {
            link = "https://" + link.substring(9);
        }
        // Cleartext http is refused on purpose: targetSdk blocks it anyway, and a calendar link
        // worth trusting is served over TLS.
        if (!link.toLowerCase(Locale.ROOT).startsWith("https://")) return "";
        try {
            if (new URI(link).getHost() == null) return "";
        } catch (java.net.URISyntaxException bad) {
            return "";
        }
        return link;
    }

    /** Just the host, for the settings row — the secret part of a calendar link stays hidden. */
    static String mask(String link) {
        try {
            String host = new URI(normalise(link)).getHost();
            return host == null ? "" : host;
        } catch (java.net.URISyntaxException bad) {
            return "";
        }
    }

    /**
     * Kicks a fetch when the link changed or the copy is stale; safe to call every refresh tick.
     * The work happens on the given executor; a fetch already in flight is not doubled.
     */
    void maybeFetch(Context ctx, java.util.concurrent.Executor executor, String rawUrl) {
        String link = normalise(rawUrl);
        if (link.isEmpty()) {
            events = new ArrayList<>();
            fetchedLink = null;
            return;
        }
        long now = System.currentTimeMillis();
        if (fetching || (link.equals(fetchedLink) && now - lastFetchMs < STALE_MS)) return;
        fetching = true;
        File dir = ctx.getFilesDir();
        executor.execute(() -> {
            try {
                fetch(link, dir);
            } finally {
                fetching = false;
                lastFetchMs = System.currentTimeMillis();
            }
        });
    }

    /** Downloads, parses, and swaps in the new list only when the body really is a calendar. */
    private void fetch(String link, File dir) {
        File part = new File(dir, file + ".part");
        try {
            download(link, part);
            List<Ics.Event> fresh;
            Instant now = Instant.now();
            try (Reader r = new InputStreamReader(Files.newInputStream(part.toPath()),
                    StandardCharsets.UTF_8)) {
                fresh = Ics.parse(r, ZoneId.systemDefault(),
                        now.minus(java.time.Duration.ofHours(6)),
                        now.plus(java.time.Duration.ofMillis(horizonMs)));
            }
            fresh.sort(Comparator.comparing(e -> e.start));
            Files.move(part.toPath(), new File(dir, file).toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            events = fresh;
            fetchedLink = link;
        } catch (IOException | Ics.NotACalendar | RuntimeException failed) {
            part.delete();
            // The last good list stays; the pill just keeps showing it.
        }
    }

    /** The event the pill should show now: a live one first, else the soonest upcoming. */
    Ics.Event next(long nowMs) {
        Instant now = Instant.ofEpochMilli(nowMs);
        Ics.Event upcoming = null;
        for (Ics.Event e : events) {
            Instant end = e.end != null ? e.end : e.start.plus(Ics.NO_END_GRACE);
            if (!end.isAfter(now)) continue;
            if (!e.start.isAfter(now)) return e; // live right now
            if (upcoming == null) upcoming = e;
        }
        return upcoming;
    }

    private static void download(String link, File out) throws IOException {
        String target = link;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(target).openConnection();
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(30_000);
            conn.setInstanceFollowRedirects(false);
            int code = conn.getResponseCode();
            if (code >= 300 && code < 400) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null) throw new IOException("redirect without location");
                target = new URL(new URL(target), location).toString();
                continue;
            }
            if (code != 200) {
                conn.disconnect();
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[8192];
                int total = 0, read;
                while ((read = in.read(buf)) >= 0) {
                    total += read;
                    if (total > MAX_BYTES) throw new IOException("calendar too large");
                    fos.write(buf, 0, read);
                }
            } finally {
                conn.disconnect();
            }
            return;
        }
        throw new IOException("too many redirects");
    }
}
