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
    static final String KEY_INFO = "overlay_info";
    static final String KEY_INFO_ITEMS = "overlay_info_items";
    static final String KEY_INFO_STYLE = "overlay_info_style";
    static final String KEY_INFO_NOTIFY = "overlay_info_notify";
    static final String KEY_INFO_CAL = "overlay_info_calendar";
    static final String KEY_INFO_WIFI = "overlay_info_wifi";
    static final String KEY_INFO_STORAGE = "overlay_info_storage";
    static final String KEY_ICS_URL = "overlay_ics_url";
    static final String KEY_REMINDERS = "overlay_reminders";
    static final String KEY_INFO_WARN = "overlay_info_warn";
    static final String KEY_INFO_QUAKE = "overlay_info_quake";
    static final String KEY_INFO_AIR = "overlay_info_air";
    static final String KEY_INFO_RAIN = "overlay_info_rain";
    static final String KEY_INFO_NEWS = "overlay_info_news";
    static final String KEY_INFO_FX = "overlay_info_fx";
    static final String KEY_INFO_HOLIDAY = "overlay_info_holiday";
    static final String KEY_AGENDA_URL = "overlay_agenda_url";
    static final String KEY_PAUSE = "overlay_pause";
    static final String KEY_QUIET = "overlay_quiet";
    static final String KEY_QUIET_FROM = "overlay_quiet_from";
    static final String KEY_QUIET_TO = "overlay_quiet_to";

    /** Verified public holiday calendar (Google's "Holidays in Indonesia" ICS) — the agenda default. */
    static final String DEF_AGENDA_URL =
            "https://calendar.google.com/calendar/ical/en.indonesian%23holiday%40group.v.calendar.google.com/public/basic.ics";

    /** Corners in cycle order: top left, top right, bottom left, bottom right. Default bottom left. */
    static final int CORNERS = 4;
    /** Clock text sizes in sp for Tiny / Small / Medium / Large. */
    static final int[] TEXT_SP = {14, 20, 28, 38};
    /** Opacity choices in percent. */
    static final int[] OPACITY = {35, 45, 55, 70, 85, 95};
    /** Set once stored indices are shifted for the prepended size/opacity choices above. */
    private static final String KEY_V2 = "overlay_v2";
    /** Set once the info style is moved to the island layout, the layout every install starts on. */
    private static final String KEY_V3 = "overlay_v3";

    private Prefs() {
    }

    private static SharedPreferences get(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_V2, false)) {
            prefs.edit()
                    .putInt(KEY_SIZE, prefs.getInt(KEY_SIZE, 0) + 1)
                    .putInt(KEY_OPACITY, prefs.getInt(KEY_OPACITY, 2) + 2)
                    .putBoolean(KEY_V2, true)
                    .apply();
        }
        if (!prefs.getBoolean(KEY_V3, false)) {
            prefs.edit()
                    .putInt(KEY_INFO_STYLE, InfoMode.STYLE_ISLAND)
                    .putBoolean(KEY_V3, true)
                    .apply();
        }
        return prefs;
    }

    static boolean on(Context ctx) {
        return get(ctx).getBoolean(KEY_ON, false);
    }

    static void setOn(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_ON, on).apply();
    }

    /** Prayer/weather info in the pill: on by default, off keeps the clock alone. */
    static boolean info(Context ctx) {
        return get(ctx).getBoolean(KEY_INFO, true);
    }

    static void setInfo(Context ctx, boolean info) {
        get(ctx).edit().putBoolean(KEY_INFO, info).apply();
    }

    /** Which sources may fill the info slot: 0 all, 1 prayer only, 2 weather only. */
    static int infoItems(Context ctx) {
        return clamp(get(ctx).getInt(KEY_INFO_ITEMS, 0), 2);
    }

    /** The info slot layout: 0 rotate, 1 side by side, 2 dynamic island (the default). */
    static int infoStyle(Context ctx) {
        return clamp(get(ctx).getInt(KEY_INFO_STYLE, InfoMode.STYLE_ISLAND), InfoMode.STYLE_ISLAND);
    }

    static String infoItemsName(int items) {
        switch (items) {
            case 1: return "Prayer";
            case 2: return "Weather";
            case 0:
            default: return "All";
        }
    }

    static String infoStyleName(int style) {
        switch (style) {
            case 0: return "Rotate";
            case 1: return "Together";
            case 2:
            default: return "Island";
        }
    }

    /** Notifications in the info slot: on by default, inert until the listener is granted. */
    static boolean infoNotify(Context ctx) {
        return get(ctx).getBoolean(KEY_INFO_NOTIFY, true);
    }

    static void setInfoNotify(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_INFO_NOTIFY, on).apply();
    }

    /** Calendar events in the info slot: on by default, inert without a link. */
    static boolean infoCalendar(Context ctx) {
        return get(ctx).getBoolean(KEY_INFO_CAL, true);
    }

    static void setInfoCalendar(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_INFO_CAL, on).apply();
    }

    /** The Wi-Fi signal icon in the info slot. */
    static boolean infoWifi(Context ctx) {
        return get(ctx).getBoolean(KEY_INFO_WIFI, true);
    }

    static void setInfoWifi(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_INFO_WIFI, on).apply();
    }

    /** Free storage in the info slot: off by default, a niche readout. */
    static boolean infoStorage(Context ctx) {
        return get(ctx).getBoolean(KEY_INFO_STORAGE, false);
    }

    static void setInfoStorage(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_INFO_STORAGE, on).apply();
    }

    /** The pasted iCal address, or "" for none. */
    static String icsUrl(Context ctx) {
        return get(ctx).getString(KEY_ICS_URL, "");
    }

    static void setIcsUrl(Context ctx, String url) {
        get(ctx).edit().putString(KEY_ICS_URL, url).apply();
    }

    /** A new info source's display switch: everything added later is opt-in, off by default. */
    static boolean infoSource(Context ctx, String key) {
        return get(ctx).getBoolean(key, false);
    }

    static void setInfoSource(Context ctx, String key, boolean on) {
        get(ctx).edit().putBoolean(key, on).apply();
    }

    /** The agenda (public holidays) iCal address: the verified public feed unless changed. */
    static String agendaUrl(Context ctx) {
        return get(ctx).getString(KEY_AGENDA_URL, DEF_AGENDA_URL);
    }

    static void setAgendaUrl(Context ctx, String url) {
        get(ctx).edit().putString(KEY_AGENDA_URL, url).apply();
    }

    /** Master pause: hides every info segment without touching the sources' own switches. */
    static boolean paused(Context ctx) {
        return get(ctx).getBoolean(KEY_PAUSE, false);
    }

    static void setPaused(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_PAUSE, on).apply();
    }

    /** Quiet hours suppress flashing segments and news; ambient state stays lit. */
    static boolean quietOn(Context ctx) {
        return get(ctx).getBoolean(KEY_QUIET, false);
    }

    static void setQuietOn(Context ctx, boolean on) {
        get(ctx).edit().putBoolean(KEY_QUIET, on).apply();
    }

    /** Window bounds in minutes since midnight, default 22:00–06:00; may wrap midnight.
     * The stored values are whole hours (0–23) so the settings row can cycle them. */
    static int quietFrom(Context ctx) {
        return clamp(get(ctx).getInt(KEY_QUIET_FROM, 22), 23) * 60;
    }

    static int quietTo(Context ctx) {
        return clamp(get(ctx).getInt(KEY_QUIET_TO, 6), 23) * 60;
    }

    /** The stored hour (0–23) for display in the settings row. */
    static int quietFromHour(Context ctx) {
        return clamp(get(ctx).getInt(KEY_QUIET_FROM, 22), 23);
    }

    static int quietToHour(Context ctx) {
        return clamp(get(ctx).getInt(KEY_QUIET_TO, 6), 23);
    }

    static void setQuietWindow(Context ctx, int fromHour, int toHour) {
        get(ctx).edit().putInt(KEY_QUIET_FROM, fromHour).putInt(KEY_QUIET_TO, toHour).apply();
    }

    /** True inside the quiet window when enabled; from == to is never quiet. */
    static boolean quietNow(Context ctx, int minuteOfDay) {
        return quietOn(ctx) && inWindow(quietFrom(ctx), quietTo(ctx), minuteOfDay);
    }

    /** The pure window test, split out for unit tests: wraps midnight, equal ends mean never. */
    static boolean inWindow(int fromMin, int toMin, int minuteOfDay) {
        if (fromMin == toMin) return false;
        return fromMin < toMin ? minuteOfDay >= fromMin && minuteOfDay < toMin
                : minuteOfDay >= fromMin || minuteOfDay < toMin;
    }

    /** Manual reminders as "HH:mm label;HH:mm label". */
    static String reminders(Context ctx) {
        return get(ctx).getString(KEY_REMINDERS, "");
    }

    static void setReminders(Context ctx, String list) {
        get(ctx).edit().putString(KEY_REMINDERS, list).apply();
    }

    static int corner(Context ctx) {
        return clamp(get(ctx).getInt(KEY_CORNER, 2), CORNERS - 1);
    }

    static int size(Context ctx) {
        return clamp(get(ctx).getInt(KEY_SIZE, 1), TEXT_SP.length - 1);
    }

    static int opacityIndex(Context ctx) {
        return clamp(get(ctx).getInt(KEY_OPACITY, 4), OPACITY.length - 1);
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
            case 1: return "Small";
            case 2: return "Medium";
            case 3: return "Large";
            case 0:
            default: return "Tiny";
        }
    }
}
