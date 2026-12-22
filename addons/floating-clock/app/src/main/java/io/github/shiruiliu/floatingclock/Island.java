package io.github.shiruiliu.floatingclock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The dynamic-island brain for STYLE_ISLAND. The pill rests as a bare clock plus its ambient
 * segments; it widens to the right, stacking every relevant item side by side rather than
 * replacing one with another, and narrows back when the news has passed. Two kinds of input:
 *
 * - sticky displays (the always-lit weather, a live event, a ringing reminder, the mm:ss
 *   countdown of the last COUNT_MS before azan/reminder) each hold a segment for as long as
 *   they exist — several may sit side by side.
 * - transient displays (a new notification, a calendar event glancing in, a Wi-Fi or
 *   storage change, an approach beat) flash a segment once per new key for at least ten
 *   seconds — counted from the end of the widen animation, so the text is actually
 *   readable — and longer when the reading matters or the text is long (see
 *   {@link InfoMode#dwellMs}); then let it go. A key that leaves and returns counts as new
 *   once more.
 *
 * Anti-clutter rules: the first snapshot after (re)start seeds keys without flashing; at most
 * MAX_SHOWN transient segments show at once, extras queue to MAX_QUEUE and promote in turn;
 * the segment list is capped at MAX_SEGMENTS by priority, but a live flash is never cut
 * mid-dwell — the cap drops ambient stickies first; the azan's arrival notice always
 * stands alone and drops anything still queued.
 */
final class Island {

    /** The widen animation's settle time: a flash's readable dwell starts after it. */
    static final long ENTER_MS = 400L;
    /**
     * The dwell a flash earns is the tier's own floor plus reading time for its text — see
     * {@link InfoMode#dwellMs}. Ten seconds is the floor every flash gets, not the only length:
     * an important reading gets 16 s, an urgent one 26 s, and a long headline up to 42 s.
     */
    static long holdMs(String text, int tier) {
        return InfoMode.dwellMs(text, tier);
    }

    /** The dwell a routine reading earns; kept for callers that carry no tier. */
    static long holdMs(String text) {
        return holdMs(text, InfoMode.TIER_AMBIENT);
    }

    /** The most transient segments shown side by side; the rest queue. */
    static final int MAX_SHOWN = 3;
    /** The most transients remembered while the island is busy; extras are dropped. */
    static final int MAX_QUEUE = 4;
    /** Hard cap on segments drawn, lowest priority dropped first. */
    static final int MAX_SEGMENTS = 6;
    /** The ceiling on any one dwell: past this, a reading would hog the pill. */
    static final long HOLD_MAX_MS = InfoMode.GLANCE_SHOW_LONG_MS;

    /** A transient holding a segment until a moment in ms; its display may refresh in place. */
    private static final class Flash {
        InfoMode.Display d;
        final long until;

        Flash(InfoMode.Display d, long until) {
            this.d = d;
            this.until = until;
        }
    }

    /** The transient keys each source kind currently reports; an arriving key means news. */
    private final Map<Integer, Set<String>> present = new HashMap<>();
    /** Live transient segments, keyed so the same key never holds two slots. */
    private final LinkedHashMap<String, Flash> flashes = new LinkedHashMap<>();
    private final ArrayDeque<InfoMode.Display> queue = new ArrayDeque<>();
    private boolean seeded;

    /**
     * The segments the island shows now, in priority order — empty for the bare clock. Called
     * every frame with the freshly gathered candidates (InfoMode.candidates).
     */
    List<InfoMode.Display> update(long nowMs, List<InfoMode.Display> candidates) {
        List<InfoMode.Display> out = new ArrayList<>();
        InfoMode.Display azan = null;
        List<InfoMode.Display> fresh = new ArrayList<>();
        Map<Integer, Set<String>> now = new HashMap<>();
        Set<String> stickyFacts = new HashSet<>();
        InfoMode.Display urgentFirst = null;
        int urgentTier = Integer.MIN_VALUE;
        for (InfoMode.Display d : candidates) {
            if (d.kind == InfoMode.AZAN) {
                azan = d;
                continue;
            }
            if (d.sticky) {
                // The same fact arriving twice — two provider rows for one source — draws
                // once; distinct facts of a kind (two warnings) each keep their segment.
                if (stickyFacts.add(d.kind + "|" + (d.icon == null ? "" : d.icon) + "|" + d.text)) {
                    out.add(d);
                }
                continue;
            }
            if (d.key == null) continue;
            now.computeIfAbsent(d.kind, k -> new LinkedHashSet<>()).add(d.key);
            Flash live = flashes.get(d.key);
            if (live != null) {
                // Same item, fresh content (a longer body, a corrected headline): show the
                // update but never reset its dwell — it still leaves on its own clock.
                live.d = d;
                continue;
            }
            InfoMode.Display stale = null;
            for (InfoMode.Display q : queue) {
                if (d.key.equals(q.key)) { stale = q; break; }
            }
            if (stale != null) { queue.remove(stale); queue.offer(d); }
            Set<String> was = present.get(d.kind);
            if (was == null || !was.contains(d.key)) {
                if (d.tier > urgentTier) {
                    // Urgent news outranks the pile: it takes the next slot instead of
                    // waiting behind routine readings already queued.
                    urgentTier = d.tier;
                    urgentFirst = d;
                }
                fresh.add(d);
            }
        }
        present.clear();
        present.putAll(now);
        if (seeded) {
            List<InfoMode.Display> arriving = new ArrayList<>(fresh.size());
            if (urgentFirst != null) arriving.add(urgentFirst);
            for (InfoMode.Display d : fresh) {
                if (d != urgentFirst) arriving.add(d);
            }
            for (InfoMode.Display d : arriving) {
                if (queue.size() >= MAX_QUEUE) {
                    // Make room by dropping the least important queued reading, so a fresh
                    // urgent warning is never lost to a routine one that was there first.
                    InfoMode.Display drop = null;
                    for (InfoMode.Display q : queue) {
                        if (drop == null || q.tier <= drop.tier) drop = q;
                    }
                    if (drop != null && drop.tier < d.tier) queue.remove(drop);
                    else if (drop != null) continue;
                }
                queue.offer(d);
            }
        }
        seeded = true;

        if (azan != null) {
            flashes.clear();
            queue.clear();
            out.clear();
            out.add(azan);
            return out;
        }

        flashes.values().removeIf(f -> nowMs >= f.until);
        Set<Integer> liveKinds = new HashSet<>();
        for (Flash f : flashes.values()) liveKinds.add(f.d.kind);
        while (flashes.size() < MAX_SHOWN && !queue.isEmpty()) {
            // One segment per source: a queued item waits while its kind is on screen,
            // so several headlines or feeds take turns instead of stacking.
            InfoMode.Display d = null;
            for (Iterator<InfoMode.Display> it = queue.iterator(); it.hasNext();) {
                InfoMode.Display q = it.next();
                if (!liveKinds.contains(q.kind)) {
                    d = q;
                    it.remove();
                    break;
                }
            }
            if (d == null) break;
            flashes.put(d.key, new Flash(d, nowMs + ENTER_MS + holdMs(d.text, d.tier)));
            liveKinds.add(d.kind);
        }
        for (Flash f : flashes.values()) out.add(f.d);
        out.sort(Comparator.comparingInt(d -> d.priority));
        while (out.size() > MAX_SEGMENTS) {
            // A flash already up keeps its dwell: drop the lowest-priority ambient
            // segment first, only then (never in practice) a flash.
            int cut = -1;
            for (int i = out.size() - 1; i >= 0; i--) {
                if (out.get(i).sticky) { cut = i; break; }
            }
            out.remove(cut >= 0 ? cut : out.size() - 1);
        }
        return out;
    }

    /** Forget every key, flash and queued item — the next update re-seeds instead of flashing. */
    void reset() {
        present.clear();
        flashes.clear();
        queue.clear();
        seeded = false;
    }
}
