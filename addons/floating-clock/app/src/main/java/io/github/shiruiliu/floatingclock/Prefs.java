package io.github.shiruiliu.floatingclock;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;

/** The overlay clock's settings: on/off, which corner, size and opacity, kept in shared prefs. */
final class Prefs {

    static final String FILE = "floating_clock";
    static final String KEY_ON = "overlay_on";
    static final String KEY_CORNER = "overlay_corner";
    static final String KEY_SIZE = "overlay_size";
    static final String KEY_OPACITY = "overlay_opacity";

    /** Corners in cycle order: top left, top right, bottom left, bottom right. Default bottom left. */
    static final int CORNERS = 4;
    /** Clock text sizes in sp for Small / Medium / Large. */
    static final int[] TEXT_SP = {20, 28, 38};
    /** Opacity choices in percent. */
    static final int[] OPACITY = {55, 70, 85, 95};

    private Prefs() {
    }

    private static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean on(Context ctx) {
        return get(ctx).getBoolean(KEY_ON, false);
    }

    static void setOn(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_ON, on).apply();
    }

    static int corner(Context ctx) {
        return clamp(get(ctx).getInt(KEY_CORNER, 2), CORNERS - 1);
    }

    static int size(Context ctx) {
        return clamp(get(ctx).getInt(KEY_SIZE, 0), TEXT_SP.length - 1);
    }

    static int opacityIndex(Context ctx) {
        return clamp(get(ctx).getInt(KEY_OPACITY, 2), OPACITY.length - 1);
    }

    /** Cycles a preference between 0 and count - 1, wraps around, and returns the new value. */
    static int cycle(Context ctx, String key, int count) {
        int next = (clamp(get(ctx).getInt(key, 0), count - 1) + 1) % count;
        get(ctx).edit().putInt(key, next).apply();
        return next;
    }

    private static int clamp(int v, int max) {
        return v < 0 ? 0 : Math.min(v, max);
    }

    /** The window gravity for a corner index; the service adds the same margin on both axes. */
    static int gravityFor(int corner) {
        switch (corner) {
            case 0: return Gravity.TOP | Gravity.START;
            case 1: return Gravity.TOP | Gravity.END;
            case 3: return Gravity.BOTTOM | Gravity.END;
            case 2:
            default: return Gravity.BOTTOM | Gravity.START;
        }
    }

    static int textSp(int size) {
        return TEXT_SP[clamp(size, TEXT_SP.length - 1)];
    }

    static int opacityPct(int index) {
        return OPACITY[clamp(index, OPACITY.length - 1)];
    }

    static String cornerName(int corner) {
        switch (corner) {
            case 0: return "Top left";
            case 1: return "Top right";
            case 3: return "Bottom right";
            case 2:
            default: return "Bottom left";
        }
    }

    static String sizeName(int size) {
        switch (size) {
            case 1: return "Medium";
            case 2: return "Large";
            case 0:
            default: return "Small";
        }
    }
}
