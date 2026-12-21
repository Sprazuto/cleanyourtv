package io.github.sprazuto.homeglance;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/**
 * What the add-on is: a provider. This screen is only for the person — pick the city, switch sources on and
 * off, and preview exactly the rows Home will show. The list reads the same copies the provider serves.
 */
public final class SettingsActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Repository repo;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_settings);
        repo = new Repository(this);
        findViewById(R.id.city).setOnClickListener(v -> startActivity(new Intent(this, CityActivity.class)));
        findViewById(R.id.weather).setOnClickListener(v -> toggle("weather"));
        findViewById(R.id.prayer).setOnClickListener(v -> toggle("prayer"));
        findViewById(R.id.news).setOnClickListener(v -> toggle("news"));
        findViewById(R.id.warn).setOnClickListener(v -> toggle("warn"));
        findViewById(R.id.warnarea).setOnClickListener(
                v -> ask(R.string.warn_area_row, R.string.warn_area_hint,
                        repo.warnArea(), "warn_area"));
        findViewById(R.id.quake).setOnClickListener(v -> toggle("quake"));
        findViewById(R.id.quakemin).setOnClickListener(v -> {
            int next = (repo.quakeMinIndex() + 1) % Repository.QUAKE_MINS.length;
            repo.prefs().edit().putInt("quake_min", next).apply();
            fill();
            GlanceProvider.changed(this);
        });
        findViewById(R.id.quakearea).setOnClickListener(
                v -> ask(R.string.quake_area_row, R.string.quake_area_hint,
                        repo.quakeArea(), "quake_area"));
        findViewById(R.id.air).setOnClickListener(v -> toggle("air"));
        findViewById(R.id.rain).setOnClickListener(v -> toggle("rain"));
        findViewById(R.id.fx).setOnClickListener(v -> toggle("fx"));
        findViewById(R.id.fxpair).setOnClickListener(v -> {
            String cur = repo.fxPair();
            int i = 0;
            for (int k = 0; k < Fx.PAIRS.length; k++) if (Fx.PAIRS[k].equals(cur)) i = k;
            String next = Fx.PAIRS[(i + 1) % Fx.PAIRS.length];
            repo.prefs().edit().putString("fx_pair", next).putLong("ok_fx", 0).apply();
            fill();
            Background.refresh(this);
            GlanceProvider.changed(this);
        });
        findViewById(R.id.fetch).setOnClickListener(v -> {
            ((TextView) v).setText(R.string.fetching);
            Background.fetchNow(this);
            handler.postDelayed(this::fill, 4_000);
        });
        RefreshJob.schedule(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill();
        Background.refresh(this);
    }

    private void toggle(String source) {
        repo.prefs().edit().putBoolean("on_" + source, !repo.on(source)).apply();
        fill();
        // A source switched on is due at once (its last-good stamp is empty); the provider hears either way.
        Background.refresh(this);
        GlanceProvider.changed(this);
    }

    private void fill() {
        ((TextView) findViewById(R.id.city)).setText(getString(R.string.city) + " — " + repo.city());
        ((TextView) findViewById(R.id.weather)).setText(row(R.string.weather_row, "weather"));
        ((TextView) findViewById(R.id.prayer)).setText(row(R.string.prayer_row, "prayer"));
        ((TextView) findViewById(R.id.news)).setText(row(R.string.news_row, "news"));
        ((TextView) findViewById(R.id.warn)).setText(row(R.string.warn_row, "warn"));
        ((TextView) findViewById(R.id.warnarea))
                .setText(getString(R.string.warn_area_row) + " — " + repo.warnArea());
        ((TextView) findViewById(R.id.quake)).setText(row(R.string.quake_row, "quake"));
        ((TextView) findViewById(R.id.quakemin)).setText(
                getString(R.string.quake_min_row) + " — M" + Bmkg.mag(repo.quakeMin()) + "+");
        ((TextView) findViewById(R.id.quakearea)).setText(getString(R.string.quake_area_row)
                + " — " + (repo.quakeArea().isEmpty() ? getString(R.string.all_areas) : repo.quakeArea()));
        ((TextView) findViewById(R.id.air)).setText(row(R.string.air_row, "air"));
        ((TextView) findViewById(R.id.rain)).setText(row(R.string.rain_row, "rain"));
        ((TextView) findViewById(R.id.fx)).setText(row(R.string.fx_row, "fx"));
        ((TextView) findViewById(R.id.fxpair))
                .setText(getString(R.string.fx_pair_row) + " — " + repo.fxPair().substring(0, 3)
                        + "→" + repo.fxPair().substring(3, 6));
        ((TextView) findViewById(R.id.fetch)).setText(R.string.fetch_now);
        ((TextView) findViewById(R.id.footer))
                .setText(getString(R.string.footer, repo.footer(System.currentTimeMillis())));
        LinearLayout list = findViewById(R.id.list);
        list.removeAllViews();
        List<Repository.Turn> turns = repo.turns(System.currentTimeMillis());
        findViewById(R.id.empty).setVisibility(turns.isEmpty() ? View.VISIBLE : View.GONE);
        for (Repository.Turn t : turns) {
            TextView row = new TextView(this);
            row.setTextColor(0xFFE6FFFF);
            row.setTextSize(16);
            row.setPadding(16, 12, 16, 12);
            row.setBackgroundResource(R.drawable.row);
            String text;
            if ("hero".equals(t.kind)) {
                text = "HERO  " + t.topLine + "  ·  " + t.heroTitle
                        + (t.heroBody.isEmpty() ? "" : " — " + t.heroBody);
            } else {
                String tag = "chip".equals(t.kind) ? "CHIP  " : "";
                text = t.startMs == 0
                        ? tag + t.topLine + "  ·  " + t.word
                        : tag + t.topLine + "  ·  " + t.word + "  "
                                + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(t.startMs));
            }
            row.setText(text);
            list.addView(row);
        }
    }

    private String row(int label, String source) {
        return getString(label) + " — " + (repo.on(source) ? "On" : "Off");
    }

    /** A one-line text preference (warning area, quake area); empty falls back per field. */
    private void ask(int title, int hint, String current, String key) {
        final android.widget.EditText field = new android.widget.EditText(this);
        field.setText(current);
        field.setHint(hint);
        new android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setView(field)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    repo.prefs().edit().putString(key, field.getText().toString().trim()).apply();
                    fill();
                    GlanceProvider.changed(this);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
