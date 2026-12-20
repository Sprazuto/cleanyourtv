package io.github.shiruiliu.floatingclock;

import static org.junit.Assert.assertEquals;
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
        // Out of range falls back to the default top right instead of crashing.
        assertEquals(Gravity.TOP | Gravity.END, Prefs.gravityFor(4));
        assertEquals(Gravity.TOP | Gravity.END, Prefs.gravityFor(-1));
    }

    @Test
    public void sizesAndOpacityStayInsideTheirTables() {
        assertEquals(20, Prefs.textSp(0));
        assertEquals(28, Prefs.textSp(1));
        assertEquals(38, Prefs.textSp(2));
        assertEquals(38, Prefs.textSp(9));

        assertEquals(55, Prefs.opacityPct(0));
        assertEquals(95, Prefs.opacityPct(3));
        assertEquals(95, Prefs.opacityPct(42));
        for (int pct : Prefs.OPACITY) assertTrue(pct > 0 && pct <= 100);
    }

    @Test
    public void everyCornerHasAName() {
        for (int i = 0; i < Prefs.CORNERS; i++) assertTrue(Prefs.cornerName(i).length() > 0);
        assertEquals("Top right", Prefs.cornerName(1));
        assertEquals("Medium", Prefs.sizeName(1));
        assertEquals("Large", Prefs.sizeName(2));
    }
}
