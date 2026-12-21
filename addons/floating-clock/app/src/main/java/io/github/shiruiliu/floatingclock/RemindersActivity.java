package io.github.shiruiliu.floatingclock;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * The owner's reminders: a list of daily "HH:mm label" entries kept in prefs. OK on an entry
 * deletes it; the add row opens a text field for "HH:mm label". Daily and local only — no dates,
 * no network, cheap by design.
 */
public class RemindersActivity extends Activity {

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

        TextView title = label(getString(R.string.overlay_reminders), 30, 0xFFFFFFFF, true);
        title.setPadding(0, 0, 0, Math.round(6 * dp));
        root.addView(title);

        TextView hint = label(getString(R.string.reminder_hint), 13, 0x80FFFFFF, false);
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
        rebuild();
    }

    private void rebuild() {
        list.removeAllViews();
        List<Reminders.Entry> entries = Reminders.parse(Prefs.reminders(this));
        for (int i = 0; i < entries.size(); i++) {
            Reminders.Entry e = entries.get(i);
            String name = String.format(java.util.Locale.ROOT, "%02d:%02d",
                    e.minuteOfDay / 60, e.minuteOfDay % 60);
            addRow(name, e.label, v -> remove(entries.indexOf(e)));
        }
        addRow(getString(R.string.reminder_add), "", v -> askAdd());
        if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
    }

    private void remove(int index) {
        List<Reminders.Entry> entries = Reminders.parse(Prefs.reminders(this));
        if (index < 0 || index >= entries.size()) return;
        entries.remove(index);
        Prefs.setReminders(this, Reminders.store(entries));
        OverlayService.apply(this);
        rebuild();
    }

    private void askAdd() {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(R.string.reminder_hint);
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.reminder_add)
                .setMessage(R.string.reminder_hint)
                .setView(field)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    List<Reminders.Entry> entries = Reminders.parse(Prefs.reminders(this));
                    List<Reminders.Entry> added = Reminders.parse(field.getText().toString());
                    entries.addAll(added);
                    Prefs.setReminders(this, Reminders.store(entries));
                    OverlayService.apply(this);
                    rebuild();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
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
