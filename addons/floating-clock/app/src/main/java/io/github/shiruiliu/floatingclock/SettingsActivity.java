package io.github.shiruiliu.floatingclock;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The app's screen from the launcher tile: start the full-screen clock, and switch + tune the
 * overlay clock (on/off, corner, size, opacity). Turns the overlay permission row into the
 * system "display over other apps" prompt when the permission is missing.
 */
public class SettingsActivity extends Activity {

    private final List<View> rows = new ArrayList<>();
    private LinearLayout list;
    private float dp;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF101014));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(Math.round(120 * dp), Math.round(90 * dp), Math.round(120 * dp), 0);

        TextView title = label(getString(R.string.app_name), 30, 0xFFFFFFFF, true);
        title.setPadding(0, 0, 0, Math.round(6 * dp));
        root.addView(title);

        TextView hint = label(getString(R.string.settings_hint), 13, 0x80FFFFFF, false);
        hint.setPadding(0, 0, 0, Math.round(34 * dp));
        root.addView(hint);

        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(Math.round(520 * dp), 0, 1));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild(-1);
    }

    /** Rebuilds the rows and returns focus to the row that changed (or the first on fresh opens). */
    private void rebuild(int keep) {
        list.removeAllViews();
        rows.clear();
        addRow(getString(R.string.start_clock), "", v ->
                startActivity(new Intent(this, FloatingClockActivity.class)));
        addRow(getString(R.string.overlay_toggle),
                getString(Prefs.on(this) ? R.string.on : R.string.off), v -> toggle(rowOf(v)));
        addRow(getString(R.string.overlay_position), Prefs.cornerName(Prefs.corner(this)),
                v -> change(Prefs.KEY_CORNER, Prefs.CORNERS, rowOf(v)));
        addRow(getString(R.string.overlay_size), Prefs.sizeName(Prefs.size(this)),
                v -> change(Prefs.KEY_SIZE, Prefs.TEXT_SP.length, rowOf(v)));
        addRow(getString(R.string.overlay_opacity), Prefs.opacityPct(Prefs.opacityIndex(this)) + "%",
                v -> change(Prefs.KEY_OPACITY, Prefs.OPACITY.length, rowOf(v)));
        addRow(getString(R.string.overlay_info),
                getString(Prefs.info(this) ? R.string.on : R.string.off), v -> {
                    Prefs.setInfo(this, !Prefs.info(this));
                    OverlayService.apply(this);
                    rebuild(rowOf(v));
                });
        if (Prefs.info(this)) {
            addRow(getString(R.string.overlay_info_items),
                    Prefs.infoItemsName(Prefs.infoItems(this)),
                    v -> change(Prefs.KEY_INFO_ITEMS, 3, rowOf(v)));
            addRow(getString(R.string.overlay_info_style),
                    Prefs.infoStyleName(Prefs.infoStyle(this)),
                    v -> change(Prefs.KEY_INFO_STYLE, 3, rowOf(v)));
            addToggle(R.string.overlay_notify, () -> Prefs.infoNotify(this),
                    on -> Prefs.setInfoNotify(this, on));
            if (Prefs.infoNotify(this) && !NotifyService.enabled(this)) {
                addRow(getString(R.string.overlay_notify_access),
                        getString(R.string.overlay_notify_access_hint), v -> startActivity(
                                new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            }
            addToggle(R.string.overlay_calendar, () -> Prefs.infoCalendar(this),
                    on -> Prefs.setInfoCalendar(this, on));
            if (Prefs.infoCalendar(this)) {
                addRow(getString(R.string.overlay_calendar_link),
                        IcsFeed.mask(Prefs.icsUrl(this)), v -> askLink(rowOf(v)));
            }
            addToggle(R.string.overlay_wifi, () -> Prefs.infoWifi(this),
                    on -> Prefs.setInfoWifi(this, on));
            addToggle(R.string.overlay_storage, () -> Prefs.infoStorage(this),
                    on -> Prefs.setInfoStorage(this, on));
            int reminders = Reminders.parse(Prefs.reminders(this)).size();
            addRow(getString(R.string.overlay_reminders),
                    reminders == 0 ? getString(R.string.reminders_empty) : String.valueOf(reminders),
                    v -> startActivity(new Intent(this, RemindersActivity.class)));
            // The opt-in sources: all off until the owner picks them.
            addToggle(R.string.overlay_warn,
                    () -> Prefs.infoSource(this, Prefs.KEY_INFO_WARN),
                    on -> Prefs.setInfoSource(this, Prefs.KEY_INFO_WARN, on));
            addToggle(R.string.overlay_quake,
                    () -> Prefs.infoSource(this, Prefs.KEY_INFO_QUAKE),
                    on -> Prefs.setInfoSource(this, Prefs.KEY_INFO_QUAKE, on));
            addToggle(R.string.overlay_air,
                    () -> Prefs.infoSource(this, Prefs.KEY_INFO_AIR),
                    on -> Prefs.setInfoSource(this, Prefs.KEY_INFO_AIR, on));
            addToggle(R.string.overlay_rain,
                    () -> Prefs.infoSource(this, Prefs.KEY_INFO_RAIN),
                    on -> Prefs.setInfoSource(this, Prefs.KEY_INFO_RAIN, on));
            addToggle(R.string.overlay_news,
                    () -> Prefs.infoSource(this, Prefs.KEY_INFO_NEWS),
                    on -> Prefs.setInfoSource(this, Prefs.KEY_INFO_NEWS, on));
            addToggle(R.string.overlay_fx,
                    () -> Prefs.infoSource(this, Prefs.KEY_INFO_FX),
                    on -> Prefs.setInfoSource(this, Prefs.KEY_INFO_FX, on));
            addToggle(R.string.overlay_holiday,
                    () -> Prefs.infoSource(this, Prefs.KEY_INFO_HOLIDAY),
                    on -> Prefs.setInfoSource(this, Prefs.KEY_INFO_HOLIDAY, on));
            if (Prefs.infoSource(this, Prefs.KEY_INFO_HOLIDAY)) {
                addRow(getString(R.string.overlay_agenda_link),
                        IcsFeed.mask(Prefs.agendaUrl(this)), v -> askAgendaLink(rowOf(v)));
            }
            addToggle(R.string.overlay_pause, () -> Prefs.paused(this),
                    on -> Prefs.setPaused(this, on));
            addToggle(R.string.overlay_quiet, () -> Prefs.quietOn(this), on -> {
                if (on) Prefs.setQuietWindow(this, Prefs.quietFromHour(this),
                        Prefs.quietToHour(this));
                Prefs.setQuietOn(this, on);
            });
            if (Prefs.quietOn(this)) {
                addRow(getString(R.string.overlay_quiet_from),
                        String.format("%02d:00", Prefs.quietFromHour(this)),
                        v -> change(Prefs.KEY_QUIET_FROM, 24, rowOf(v)));
                addRow(getString(R.string.overlay_quiet_to),
                        String.format("%02d:00", Prefs.quietToHour(this)),
                        v -> change(Prefs.KEY_QUIET_TO, 24, rowOf(v)));
            }
        }
        if (!Settings.canDrawOverlays(this)) {
            addRow(getString(R.string.overlay_permission),
                    getString(R.string.overlay_permission_hint), v -> askPermission());
        }
        if (!rows.isEmpty()) rows.get(keep >= 0 && keep < rows.size() ? keep : 0).requestFocus();
    }

    /** The row index a click came from, so the rebuilt list can keep the remote's place. */
    private int rowOf(View v) {
        return rows.indexOf(v);
    }

    private void toggle(int row) {
        if (!Prefs.on(this) && !Settings.canDrawOverlays(this)) {
            askPermission();
            return;
        }
        Prefs.setOn(this, !Prefs.on(this));
        OverlayService.apply(this);
        rebuild(row);
    }

    private void change(String key, int count, int row) {
        Prefs.cycle(this, key, count);
        OverlayService.apply(this);
        rebuild(row);
    }

    private void addToggle(int nameRes, java.util.function.Supplier<Boolean> source,
            java.util.function.Consumer<Boolean> sink) {
        addRow(getString(nameRes), getString(source.get() ? R.string.on : R.string.off), v -> {
            sink.accept(!source.get());
            OverlayService.apply(this);
            rebuild(rowOf(v));
        });
    }

    /** The iCal link editor: paste an address, or clear it. Only the host ever shows on screen. */
    private void askLink(int row) {
        askLink(row, R.string.overlay_calendar_link, R.string.overlay_calendar_link_hint,
                Prefs.icsUrl(this), url -> Prefs.setIcsUrl(this, url), "");
    }

    /** The same editor for the agenda feed; clearing restores the public holiday calendar. */
    private void askAgendaLink(int row) {
        askLink(row, R.string.overlay_agenda_link, R.string.overlay_agenda_link_hint,
                Prefs.agendaUrl(this), url -> Prefs.setAgendaUrl(this, url),
                Prefs.DEF_AGENDA_URL);
    }

    private void askLink(int row, int titleRes, int hintRes, String current,
            java.util.function.Consumer<String> sink, String emptyValue) {
        android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(current);
        field.setHint(hintRes);
        new android.app.AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setMessage(hintRes)
                .setView(field)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    sink.accept(field.getText().toString());
                    OverlayService.apply(this);
                    rebuild(row);
                })
                .setNegativeButton(R.string.off, (d, w) -> {
                    sink.accept(emptyValue);
                    OverlayService.apply(this);
                    rebuild(row);
                })
                .show();
    }

    private void askPermission() {
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())));
    }

    private void addRow(String name, String value, View.OnClickListener action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(20 * dp), 0, Math.round(20 * dp), 0);
        row.setMinimumHeight(Math.round(56 * dp));
        row.setFocusable(true);
        row.setClickable(true);
        row.setOnClickListener(action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = Math.round(8 * dp);
        list.addView(row, params);

        TextView nameView = label(name, 17, 0xF2FFFFFF, false);
        TextView valueView = label(value, 15, 0xA6FFFFFF, false);
        row.addView(nameView, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(valueView);

        // A rounded frosted row, like the launcher's settings rows.
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x1AFFFFFF);
        bg.setCornerRadius(16 * dp);
        row.setBackground(bg);
        row.setOnFocusChangeListener((v, focused) -> {
            bg.setColor(focused ? 0xF2FFFFFF : 0x1AFFFFFF);
            nameView.setTextColor(focused ? 0xFF101014 : 0xF2FFFFFF);
            valueView.setTextColor(focused ? 0xFF101014 : 0xA6FFFFFF);
            v.animate().scaleX(focused ? 1.03f : 1f).scaleY(focused ? 1.03f : 1f)
                    .setDuration(150).start();
        });
        rows.add(row);
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }
}
