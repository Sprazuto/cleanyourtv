package io.github.shiruiliu.floatingclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Gravity;

import org.junit.Test;

public class PrefsTest {

    @Test
    public void everyCornerGetsAGravityAndCyclesBack() {
        assertEquals(Gravity.TOP | Gravity.START, Prefs.gravityFor(0));
        assertEquals(Gravity.TOP | Gravity.END, Prefs.gravityFor(1));
        assertEquals(Gravity.BOTTOM | Gravity.START, Prefs.gravityFor(2));
        assertEquals(Gravity.BOTTOM | Gravity.END, Prefs.gravityFor(3));
        // Out of range falls back to the default bottom left instead of crashing.
        assertEquals(Gravity.BOTTOM | Gravity.START, Prefs.gravityFor(4));
        assertEquals(Gravity.BOTTOM | Gravity.START, Prefs.gravityFor(-1));
    }

    @Test
    public void sizesAndOpacityStayInsideTheirTables() {
        assertEquals(14, Prefs.textSp(0));
        assertEquals(20, Prefs.textSp(1));
        assertEquals(38, Prefs.textSp(3));
        assertEquals(38, Prefs.textSp(9));

        assertEquals(35, Prefs.opacityPct(0));
        assertEquals(95, Prefs.opacityPct(5));
        assertEquals(95, Prefs.opacityPct(42));
        for (int pct : Prefs.OPACITY) assertTrue(pct > 0 && pct <= 100);
    }

    @Test
    public void everyCornerHasAName() {
        for (int i = 0; i < Prefs.CORNERS; i++) assertTrue(Prefs.cornerName(i).length() > 0);
        assertEquals("Bottom left", Prefs.cornerName(2));
        assertEquals("Tiny", Prefs.sizeName(0));
        assertEquals("Small", Prefs.sizeName(1));
        assertEquals("Large", Prefs.sizeName(3));
    }

    @Test
    public void quietWindowWrapsMidnightAndHonoursEqualEnds() {
        // The default 22:00–06:00 wraps midnight.
        assertTrue(Prefs.inWindow(22 * 60, 6 * 60, 23 * 60));
        assertTrue(Prefs.inWindow(22 * 60, 6 * 60, 5 * 60));
        assertTrue(Prefs.inWindow(22 * 60, 6 * 60, 22 * 60));   // from is inclusive
        assertFalse(Prefs.inWindow(22 * 60, 6 * 60, 6 * 60));   // to is exclusive
        assertFalse(Prefs.inWindow(22 * 60, 6 * 60, 12 * 60));
        // A non-wrapping window works too.
        assertTrue(Prefs.inWindow(8 * 60, 17 * 60, 12 * 60));
        assertFalse(Prefs.inWindow(8 * 60, 17 * 60, 20 * 60));
        // Equal ends are never quiet, not "always".
        assertFalse(Prefs.inWindow(10 * 60, 10 * 60, 10 * 60));
        assertFalse(Prefs.inWindow(0, 0, 0));
    }
}
