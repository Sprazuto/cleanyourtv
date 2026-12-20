package io.github.sprazuto.watchnext;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The tile and the "Continue Watching" module card open this: the TV's Continue watching row first -
 * what apps publish to WatchNextPrograms - then every preview channel that has rows, one horizontal row
 * each. OK plays a card through the link its publisher left. Posters load while the screen is open;
 * nothing runs in the background and nothing is stored beyond the poster cache.
 */
public class MainActivity extends Activity {
    private static final String PERM = "android.permission.READ_TV_LISTINGS";

    private LinearLayout rowsView;
    private TextView status;
    private Posters posters;
    private final Map<String, String> labels = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF0D1117);
        page.setPadding(px(48), px(32), px(48), px(24));
        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(28);
        title.setTextColor(0xFFFFFFFF);
        status = new TextView(this);
        status.setTextSize(15);
        status.setTextColor(0xFF8B949E);
        status.setPadding(0, 0, 0, px(16));
        page.addView(title);
        page.addView(status);
        ScrollView scroll = new ScrollView(this);
        rowsView = new LinearLayout(this);
        rowsView.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rowsView);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(page);
        posters = new Posters(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(PERM) != PackageManager.PERMISSION_GRANTED) {
            status.setText(R.string.need_permission);
            requestPermissions(new String[]{PERM}, 1);
            return;
        }
        status.setText("…");
        new Thread(this::load).start();
    }

    @Override
    protected void onDestroy() {
        posters.close();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] grants) {
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            status.setText("…");
            new Thread(this::load).start();
        }
    }

    private void load() {
        List<Programs.Item> watchNext = Programs.filterWatchNext(
                Programs.watchNext(getContentResolver()), System.currentTimeMillis());
        Map<Long, Programs.RowModel> channels = Programs.channels(getContentResolver());
        Programs.preview(getContentResolver(), channels);
        List<Programs.RowModel> channelRows = Programs.channelRows(channels);
        int total = watchNext.size();
        for (Programs.RowModel r : channelRows) total += r.items.size();
        final int count = total;
        runOnUiThread(() -> render(watchNext, channelRows, count));
    }

    private void render(List<Programs.Item> watchNext, List<Programs.RowModel> channelRows, int total) {
        rowsView.removeAllViews();
        View first = null;
        if (!watchNext.isEmpty()) {
            first = addRow(getString(R.string.row_watch_next), null, watchNext);
        }
        for (Programs.RowModel r : channelRows) {
            View row = addRow(r.name != null ? r.name : appLabel(r.pkg), r.pkg, r.items);
            if (first == null) first = row;
        }
        if (total == 0) {
            status.setText(R.string.empty);
        } else {
            status.setText(getResources().getQuantityString(R.plurals.rows_published, total, total));
            if (first != null) first.requestFocus();
        }
    }

    /** A labelled row of horizontally scrolling cards; returns the first card for initial focus. */
    private View addRow(String name, String pkg, List<Programs.Item> items) {
        TextView header = new TextView(this);
        String app = pkg != null ? appLabel(pkg) : null;
        header.setText(app != null && !app.equals(name) ? name + " · " + app : name);
        header.setTextSize(17);
        header.setTextColor(0xFFDFE6EE);
        header.setPadding(0, px(12), 0, px(6));
        rowsView.addView(header);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(strip);
        rowsView.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        View first = null;
        for (Programs.Item it : items) {
            View card = card(it);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(px(12));
            strip.addView(card, lp);
            if (first == null) first = card;
        }
        return first;
    }

    private View card(final Programs.Item it) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.card_background);
        card.setFocusable(true);
        card.setPadding(px(8), px(8), px(8), px(8));
        card.setDescendantFocusability(LinearLayout.FOCUS_BLOCK_DESCENDANTS);

        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(0xFF1B2530);
        card.addView(poster, new LinearLayout.LayoutParams(px(216), px(121)));
        posters.load(it.poster, poster, px(432), px(243));

        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        double p = it.progress();
        if (p >= 0) {
            progress.setIndeterminate(false);
            progress.setMax(1000);
            progress.setProgress((int) (p * 1000));
        } else {
            progress.setVisibility(View.GONE);
        }
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, px(3));
        plp.setMargins(0, px(4), 0, 0);
        card.addView(progress, plp);

        TextView title = new TextView(this);
        title.setText(it.title != null ? it.title : appLabel(it.pkg));
        title.setTextSize(14);
        title.setTextColor(0xFFFFFFFF);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(0, px(6), 0, 0);
        card.addView(title, tlp);

        String sub = it.detail != null && !it.detail.isEmpty() ? it.detail : appLabel(it.pkg);
        if (sub != null && !sub.isEmpty()) {
            TextView detail = new TextView(this);
            detail.setText(sub);
            detail.setTextSize(12);
            detail.setTextColor(0xFF8B949E);
            detail.setMaxLines(1);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(detail);
        }

        card.setOnFocusChangeListener((v, focused) -> v.animate()
                .scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f).setDuration(120).start());
        card.setOnClickListener(v -> open(it));
        return card;
    }

    private void open(Programs.Item it) {
        try {
            Intent i = it.intent != null ? Intent.parseUri(it.intent, 0) : null;
            if (i == null) i = getPackageManager().getLaunchIntentForPackage(it.pkg);
            if (i == null) {
                status.setText(R.string.cant_open);
                return;
            }
            startActivity(i);
        } catch (URISyntaxException | ActivityNotFoundException | SecurityException e) {
            status.setText(R.string.cant_open);
        }
    }

    private String appLabel(String pkg) {
        String cached = labels.get(pkg);
        if (cached == null) {
            try {
                cached = String.valueOf(getPackageManager()
                        .getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)));
            } catch (PackageManager.NameNotFoundException e) {
                cached = pkg;
            }
            labels.put(pkg, cached);
        }
        return cached;
    }

    private int px(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
