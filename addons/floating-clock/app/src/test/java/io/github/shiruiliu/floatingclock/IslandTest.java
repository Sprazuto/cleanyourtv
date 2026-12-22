package io.github.shiruiliu.floatingclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class IslandTest {

    private static final long T0 = 1_700_000_000_000L;

    private static InfoMode.Display flash(int kind, int priority, String text, String key) {
        return new InfoMode.Display(kind, priority, text, null, key, false);
    }

    private static InfoMode.Display sticky(int kind, int priority, String text) {
        return new InfoMode.Display(kind, priority, text, null, null, true);
    }

    private static List<InfoMode.Display> list(InfoMode.Display... ds) {
        return new ArrayList<>(Arrays.asList(ds));
    }

    private static boolean has(List<InfoMode.Display> segs, InfoMode.Display d) {
        return segs.contains(d);
    }

    @Test
    public void idleIslandIsAPlainClock() {
        Island island = new Island();
        assertTrue(island.update(T0, new ArrayList<>()).isEmpty());
        // A source already present at the first snapshot seeds silently, no flash.
        InfoMode.Display n = flash(InfoMode.NOTIFY, 3, "Cast", "n:1");
        Island island2 = new Island();
        assertTrue(island2.update(T0, list(n)).isEmpty());
        assertTrue(island2.update(T0 + 1000, list(n)).isEmpty());
    }

    @Test
    public void newNotificationFlashesThenFolds() {
        Island island = new Island();
        island.update(T0, new ArrayList<>()); // seed: nothing around
        InfoMode.Display n = flash(InfoMode.NOTIFY, 3, "Uji", "n:9");
        assertTrue(has(island.update(T0 + 1000, list(n)), n));
        assertTrue(has(island.update(T0 + 2000, list(n)), n));
        // While the hold lasts, the segment stays even if the source clears mid-flash.
        assertTrue(has(island.update(T0 + 3000, new ArrayList<>()), n));
        // After the hold the segment folds; still-gone sources show nothing.
        assertTrue(island.update(T0 + 1000 + Island.ENTER_MS + Island.HOLD_MAX_MS + 1, new ArrayList<>()).isEmpty());
        // A key that stays continuously present never re-flashes after folding.
        Island island2 = new Island();
        island2.update(T0, new ArrayList<>());
        assertTrue(has(island2.update(T0 + 500, list(n)), n));
        assertFalse(has(island2.update(T0 + 500 + Island.ENTER_MS + Island.HOLD_MAX_MS + 1, list(n)), n));
    }

    @Test
    public void leavingAndReturningFlashesAgain() {
        Island island = new Island();
        InfoMode.Display n = flash(InfoMode.NOTIFY, 3, "Uji", "n:9");
        island.update(T0, list(n)); // seeds
        island.update(T0 + 1000, new ArrayList<>()); // gone
        assertTrue(has(island.update(T0 + 2000, list(n)), n)); // back: new again
    }

    @Test
    public void stickyStaysWhileItLives() {
        Island island = new Island();
        InfoMode.Display prayer = sticky(InfoMode.PRAYER, 2, "15:15");
        assertTrue(has(island.update(T0, list(prayer)), prayer));
        assertTrue(has(island.update(T0 + 60_000, list(prayer)), prayer));
        assertTrue(island.update(T0 + 61_000, new ArrayList<>()).isEmpty());
    }

    @Test
    public void segmentsStackSideBySide() {
        // The owner's bug: the countdown used to hide the weather. Now both hold segments,
        // and a flash joins them instead of replacing anything.
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display countdown = sticky(InfoMode.PRAYER, InfoMode.PRIO_SOON, "9:41");
        InfoMode.Display weather = sticky(InfoMode.WEATHER, InfoMode.PRIO_WEATHER, "24°");
        InfoMode.Display n = flash(InfoMode.NOTIFY, InfoMode.PRIO_NOTIFY, "Uji", "n:1");
        List<InfoMode.Display> segs = island.update(T0 + 1000, list(countdown, weather, n));
        assertTrue(has(segs, countdown));
        assertTrue(has(segs, weather));
        assertTrue(has(segs, n));
        // Drawn in priority order: countdown, weather, notification.
        assertSame(countdown, segs.get(0));
        assertSame(weather, segs.get(1));
        assertSame(n, segs.get(2));
        // The flash folds; the countdown and the weather stay.
        segs = island.update(T0 + 1000 + Island.ENTER_MS + Island.HOLD_MAX_MS + 1, list(countdown, weather, n));
        assertTrue(has(segs, countdown));
        assertTrue(has(segs, weather));
        assertFalse(has(segs, n));
    }

    @Test
    public void transientsStackThenTakeTurns() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display a = flash(InfoMode.NOTIFY, 3, "A", "n:1");
        InfoMode.Display b = flash(InfoMode.EVENT, 4, "B", "ev:1");
        List<InfoMode.Display> segs = island.update(T0 + 1000, list(a, b));
        // Two new items at once: both get a segment, not a carousel.
        assertTrue(has(segs, a));
        assertTrue(has(segs, b));
        assertTrue(island.update(T0 + 1000 + Island.ENTER_MS + Island.HOLD_MAX_MS + 1, list(a, b)).isEmpty());
    }

    @Test
    public void shownTransientsAreBoundedAndQueuePromotes() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        int[] kinds = {InfoMode.NOTIFY, InfoMode.EVENT, InfoMode.WIFI,
                InfoMode.REMINDER, InfoMode.NEWS};
        List<InfoMode.Display> burst = new ArrayList<>();
        for (int i = 0; i < Island.MAX_SHOWN + 2; i++) {
            burst.add(flash(kinds[i], 3, "n" + i, "k:" + i));
        }
        assertEquals(Island.MAX_SHOWN, island.update(T0 + 1000, burst).size());
        // As the first segments fold, the queued ones promote and take their turn.
        List<InfoMode.Display> next = island.update(
                T0 + 1000 + Island.ENTER_MS + Island.HOLD_MAX_MS + 1, burst);
        assertFalse(next.isEmpty());
        assertTrue(next.size() <= Island.MAX_SHOWN);
    }

    @Test
    public void sameKindFlashesTakeTurnsInsteadOfStacking() {
        // One segment per source: two headlines never sit side by side; the
        // second waits in the queue and promotes once the first folds.
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display a = flash(InfoMode.NEWS, 7, "Berita A", "news:a");
        InfoMode.Display b = flash(InfoMode.NEWS, 7, "Berita B", "news:b");
        List<InfoMode.Display> segs = island.update(T0 + 1000, list(a, b));
        assertEquals(1, segs.size());
        assertTrue(has(segs, a));
        assertFalse(has(segs, b));
        segs = island.update(T0 + 1000 + Island.ENTER_MS + Island.holdMs("Berita A") + 1, list(a, b));
        assertTrue(has(segs, b));
        assertFalse(has(segs, a));
    }

    @Test
    public void identicalStickyFactDrawsOnce() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display w1 = sticky(InfoMode.WEATHER, InfoMode.PRIO_WEATHER, "24°");
        InfoMode.Display w2 = sticky(InfoMode.WEATHER, InfoMode.PRIO_WEATHER, "24°");
        InfoMode.Display warnA = sticky(InfoMode.WARN, InfoMode.PRIO_WARN, "W A");
        InfoMode.Display warnB = sticky(InfoMode.WARN, InfoMode.PRIO_WARN, "W B");
        List<InfoMode.Display> segs = island.update(T0 + 1000, list(w1, w2, warnA, warnB));
        // The duplicated weather fact draws once; two distinct warnings both stay.
        int weather = 0;
        for (InfoMode.Display d : segs) if (d.kind == InfoMode.WEATHER) weather++;
        assertEquals(1, weather);
        assertTrue(has(segs, warnA));
        assertTrue(has(segs, warnB));
    }

    @Test
    public void azanStandsAloneAndDropsTheQueue() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display n = flash(InfoMode.NOTIFY, 3, "Uji", "n:1");
        InfoMode.Display azan = sticky(InfoMode.AZAN, 0, "");
        InfoMode.Display weather = sticky(InfoMode.WEATHER, 5, "24°");
        // The azan's arrival notice is salient: it stands alone, even over the weather.
        List<InfoMode.Display> segs = island.update(T0 + 1000, list(n, weather, azan));
        assertEquals(1, segs.size());
        assertSame(azan, segs.get(0));
        // When the notice ends, the queued news is forgotten — it seeds instead of flashing.
        segs = island.update(T0 + 2000, list(n, weather));
        assertTrue(has(segs, weather));
        assertFalse(has(segs, n));
    }

    @Test
    public void changedKeyFlashesAgain() {
        Island island = new Island();
        InfoMode.Display w1 = flash(InfoMode.WIFI, 6, "", "wifi:2");
        island.update(T0, list(w1)); // seeds
        InfoMode.Display w2 = flash(InfoMode.WIFI, 6, "", "wifi:1");
        assertTrue(has(island.update(T0 + 60_000, list(w2)), w2));
        // ...and a later change back is new again.
        island.update(T0 + 60_000 + Island.ENTER_MS + Island.HOLD_MAX_MS + 1, list(w2));
        assertTrue(has(island.update(T0 + 120_000, list(w1)), w1));
    }

    @Test
    public void weatherStaysLitAsAmbientSticky() {
        Island island = new Island();
        InfoMode.Display w = sticky(InfoMode.WEATHER, InfoMode.PRIO_WEATHER, "24°");
        assertTrue(has(island.update(T0, list(w)), w));
        assertTrue(has(island.update(T0 + 3_600_000, list(w)), w));
        // A flash joins the weather briefly, then folds while the weather stays.
        InfoMode.Display n = flash(InfoMode.NOTIFY, InfoMode.PRIO_NOTIFY, "Uji", "n:1");
        List<InfoMode.Display> segs = island.update(T0 + 3_601_000, list(w, n));
        assertTrue(has(segs, w));
        assertTrue(has(segs, n));
        segs = island.update(T0 + 3_601_000 + Island.ENTER_MS + Island.HOLD_MAX_MS + 1, list(w, n));
        assertTrue(has(segs, w));
        assertFalse(has(segs, n));
    }

    @Test
    public void resetReseedsWithoutFlashing() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display n = flash(InfoMode.NOTIFY, 3, "Uji", "n:1");
        assertTrue(has(island.update(T0 + 1000, list(n)), n));
        island.reset();
        assertTrue(island.update(T0 + 2000, list(n)).isEmpty()); // re-seeded, not new
    }

    @Test
    public void queueIsBounded() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        List<InfoMode.Display> burst = new ArrayList<>();
        for (int i = 0; i < Island.MAX_QUEUE + 3; i++) {
            burst.add(flash(InfoMode.NOTIFY, 3, "n" + i, "n:" + i));
        }
        island.update(T0 + 1000, burst);
        java.util.Set<InfoMode.Display> seen = new java.util.HashSet<>();
        for (int i = 0; i < 20; i++) {
            seen.addAll(island.update(T0 + 2000 + i * 10_000L, burst));
        }
        assertEquals(Island.MAX_QUEUE, seen.size());
    }

    @Test
    public void flashStaysReadableAtLeastTenSecondsAfterEnter() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display n = flash(InfoMode.NOTIFY, 3, "Uji", "n:1");
        long shown = T0 + 1000;
        assertTrue(has(island.update(shown, list(n)), n));
        // Still up just before the dwell floor ends — measured after the enter animation.
        long floor = InfoMode.GLANCE_SHOW_MS;
        assertTrue(has(island.update(shown + Island.ENTER_MS + floor - 1,
                new ArrayList<>()), n));
        // Gone once its own dwell elapses — the same tick never resets it.
        assertFalse(has(island.update(shown + Island.ENTER_MS + floor + 5_000,
                list(n)), n));
        assertFalse(has(island.update(shown + Island.ENTER_MS + floor + 60_000,
                list(n)), n));
    }

    @Test
    public void dwellFollowsTheGoldenLadderAndTenSecondsIsOnlyTheFloor() {
        // Ten seconds is the least any reading gets — not the length every reading gets.
        assertEquals(InfoMode.GLANCE_SHOW_MS, Island.holdMs("", InfoMode.TIER_AMBIENT));
        assertEquals(InfoMode.GLANCE_SHOW_IMPORTANT_MS,
                Island.holdMs("", InfoMode.TIER_IMPORTANT));
        assertEquals(InfoMode.GLANCE_SHOW_URGENT_MS, Island.holdMs("", InfoMode.TIER_URGENT));
        // The steps really are the golden ratio, rounded to whole seconds.
        double step1 = (double) InfoMode.GLANCE_SHOW_IMPORTANT_MS / InfoMode.GLANCE_SHOW_MS;
        double step2 = (double) InfoMode.GLANCE_SHOW_URGENT_MS / InfoMode.GLANCE_SHOW_IMPORTANT_MS;
        assertEquals(InfoMode.PHI, step1, 0.02);
        assertEquals(InfoMode.PHI, step2, 0.02);
        // Text buys more time on top, and the cap is the long reading's ceiling.
        assertTrue(Island.holdMs("a notification with a fairly long body to read aloud",
                InfoMode.TIER_AMBIENT) > InfoMode.GLANCE_SHOW_MS);
        assertEquals(InfoMode.GLANCE_SHOW_LONG_MS,
                Island.holdMs(new String(new char[500]).replace('\0', 'x'), InfoMode.TIER_URGENT));
        // An urgent reading of the same text always outlasts a routine one.
        String text = "Peringatan dini cuaca";
        assertTrue(Island.holdMs(text, InfoMode.TIER_URGENT)
                > Island.holdMs(text, InfoMode.TIER_AMBIENT));
    }

    @Test
    public void contentRefreshesMidDwellWithoutResettingIt() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        InfoMode.Display a = flash(InfoMode.NEWS, 7, "Headline lama", "news:x");
        long shown = T0 + 1000;
        island.update(shown, list(a));
        // The feed refreshes mid-dwell: same key, corrected text.
        InfoMode.Display b = flash(InfoMode.NEWS, 7, "Headline baru", "news:x");
        List<InfoMode.Display> segs = island.update(shown + 5_000, list(b));
        assertEquals(1, segs.size());
        assertEquals("Headline baru", segs.get(0).text);
        // The deadline is the original one's: it folds on the first schedule, not 5s later.
        long until = shown + Island.ENTER_MS + Island.holdMs("Headline lama");
        assertTrue(has(island.update(until - 1, list(b)), b));
        assertTrue(island.update(until + 1, list(b)).isEmpty());
    }

    @Test
    public void segmentCapDropsAmbientBeforeALiveFlash() {
        Island island = new Island();
        island.update(T0, new ArrayList<>());
        List<InfoMode.Display> six = new ArrayList<>();
        six.add(sticky(InfoMode.WARN, InfoMode.PRIO_WARN, "W"));
        six.add(sticky(InfoMode.PRAYER, InfoMode.PRIO_PRAYER, "P"));
        six.add(sticky(InfoMode.WEATHER, InfoMode.PRIO_WEATHER, "24°"));
        six.add(sticky(InfoMode.QUAKE, InfoMode.PRIO_QUAKE, "Q"));
        six.add(sticky(InfoMode.AIR, InfoMode.PRIO_AIR, "A"));
        InfoMode.Display rain = sticky(InfoMode.RAIN, InfoMode.PRIO_RAIN, "R");
        InfoMode.Display n = flash(InfoMode.NOTIFY, InfoMode.PRIO_NOTIFY, "Uji", "n:1");
        six.add(n);
        six.add(rain);
        // Seven candidates over the cap: the lowest-priority sticky yields, the
        // flash keeps its full dwell.
        List<InfoMode.Display> segs = island.update(T0 + 1000, six);
        assertEquals(Island.MAX_SEGMENTS, segs.size());
        assertTrue(has(segs, n));
        assertFalse(has(segs, rain));
    }
}
