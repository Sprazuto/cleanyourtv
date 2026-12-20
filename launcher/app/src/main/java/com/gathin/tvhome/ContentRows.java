package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.graphics.Outline;
import android.media.tv.TvContract;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * continue_watching (config.xml or a theme, off by default): the Continue watching row and one row per
 * preview channel other apps publish to the TV provider, laid out as full-width grid rows right under
 * the dock - the same idea as the stock Google TV home, read from TvContract instead of drawn by it.
 *
 * Owns the provider reads (a single background thread, like GameDay), the poster loader and the card
 * widgets; AppAdapter keeps the list and draws one item per row. The launcher needs two permissions it
 * otherwise refuses on purpose: READ_TV_LISTINGS to read the provider (a runtime permission, so a TV
 * without it granted sees no rows) and INTERNET for the poster art apps publish as https URIs - the
 * launcher's only network use, and only while this key is on. tests/test_launcher_no_network.py stays
 * red on this fork for that reason; see the commit message.
 */
final class ContentRows {
    private final Context ctx;
    private final Handler main;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ContentObserver observer;
    private final AppAdapter.TileListener host;
    private final PosterLoader posters;
    /** continue_watching_only / continue_watching_skip: the packages whose cards may show. */
    private final List<String> only;
    private final List<String> skip;
    /** config.xml animations / reduced_motion: the card focus zoom obeys them like the tiles do. */
    private final boolean animations;
    private final boolean reducedMotion;
    /** Set once MainActivity's adapter exists (create() can run before it). */
    private AppAdapter adapter;
    private boolean watching;
    private List<TvPrograms.Row> rows = Collections.emptyList();

    private ContentRows(Context ctx, Handler main, AppAdapter.TileListener host,
                        List<String> only, List<String> skip, boolean animations, boolean reducedMotion) {
        this.ctx = ctx;
        this.main = main;
        this.host = host;
        this.only = only;
        this.skip = skip;
        this.animations = animations;
        this.reducedMotion = reducedMotion;
        posters = new PosterLoader(ctx);
        observer = new ContentObserver(main) {
            @Override public void onChange(boolean selfChange) {
                read();
            }
        };
    }

    /** Null when the key is off or the single-row layout has no place for rows. */
    static ContentRows create(Context ctx, Config cfg, Handler main, AppAdapter.TileListener host) {
        return cfg.continueWatching && !cfg.singleRow
                ? new ContentRows(ctx, main, host, cfg.continueWatchingOnly, cfg.continueWatchingSkip,
                        cfg.animations, cfg.reducedMotion)
                : null;
    }

    /** Home is on screen: read the provider and watch it for changes, as GameDay does for its add-on. */
    void start() {
        read();
        if (watching) return;
        watching = true;
        ContentResolver cr = ctx.getContentResolver();
        cr.registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, observer);
        cr.registerContentObserver(TvContract.PreviewPrograms.CONTENT_URI, true, observer);
        cr.registerContentObserver(TvContract.Channels.CONTENT_URI, true, observer);
    }

    void stop() {
        if (!watching) return;
        watching = false;
        ctx.getContentResolver().unregisterContentObserver(observer);
    }

    void shutdown() {
        stop();
        io.shutdown();
        posters.close();
    }

    /** Home in the background under memory pressure: the poster bitmaps go with the tiles. */
    void trimMemory() {
        posters.clearMemory();
    }

    /** Reads the provider off the main thread; READ_TV_LISTINGS missing shows no rows. */
    void read() {
        if (ctx.checkSelfPermission("android.permission.READ_TV_LISTINGS") != PackageManager.PERMISSION_GRANTED) {
            adapterPublish(Collections.emptyList());
            return;
        }
        try {
            io.execute(() -> {
                List<TvPrograms.Row> found = TvPrograms.filterSources(
                        TvPrograms.read(ctx.getContentResolver(),
                                System.currentTimeMillis(), ctx.getString(R.string.continue_watching)),
                        only, skip);
                main.post(() -> adapterPublish(found));
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    void setAdapter(AppAdapter adapter) {
        this.adapter = adapter;
    }

    private void adapterPublish(List<TvPrograms.Row> found) {
        rows = found;
        if (adapter != null) adapter.setContentRows(found);
    }

    /** One grid item: the channel's name over its cards (item_content_row.xml). */
    RecyclerView.ViewHolder createRowHolder(ViewGroup parent, int cardW, int cardH) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_content_row, parent, false);
        RecyclerView list = v.findViewById(R.id.row_list);
        list.setLayoutManager(new LinearLayoutManager(ctx, RecyclerView.HORIZONTAL, false));
        list.setItemAnimator(null);
        CardAdapter cards = new CardAdapter(cardW, cardH);
        list.setAdapter(cards);
        RowHolder holder = new RowHolder(v, cards);
        cards.holder = holder;
        return holder;
    }

    void bindRow(RecyclerView.ViewHolder holder, TvPrograms.Row row) {
        RowHolder h = (RowHolder) holder;
        h.title.setText(row.title);
        h.title.setAlpha(h.itemView.hasFocus() ? 1f : 0.75f);
        h.cards.setItems(row.items);
    }

    /** Focus the card at `index` (clamped) of the row this holder draws. */
    void focusCard(RecyclerView.ViewHolder rowHolder, int index) {
        ((RowHolder) rowHolder).cards.focusCard(index);
    }

    /** OK on a card: the deep link the app published, or the app itself when there is none. */
    private void open(TvPrograms.Item it) {
        Intent i = null;
        if (it.intent != null) {
            try {
                i = Intent.parseUri(it.intent, 0);
            } catch (java.net.URISyntaxException ignored) {
            }
        }
        if (i == null && it.pkg != null) {
            i = ctx.getPackageManager().getLaunchIntentForPackage(it.pkg);
        }
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(ctx, ctx.getString(R.string.cant_open,
                    it.title != null ? it.title : it.pkg), Toast.LENGTH_SHORT).show();
        }
    }

    private static final class RowHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final RecyclerView list;
        final CardAdapter cards;

        RowHolder(View v, CardAdapter cards) {
            super(v);
            this.cards = cards;
            title = v.findViewById(R.id.row_title);
            list = v.findViewById(R.id.row_list);
        }
    }

    /** The cards of one row: poster, title over a scrim, the publishing app's name and a progress line. */
    private final class CardAdapter extends RecyclerView.Adapter<CardAdapter.CardHolder> {
        private final int cardW, cardH;
        private List<TvPrograms.Item> items = new ArrayList<>();
        /** The row item these cards live in: the grid position the host callbacks report. */
        private RowHolder holder;

        CardAdapter(int cardW, int cardH) {
            this.cardW = cardW;
            this.cardH = cardH;
        }

        void setItems(List<TvPrograms.Item> items) {
            this.items = items;
            notifyDataSetChanged();
        }

        /** Focus the card at index (clamped), laying the row out first when the card is not on screen. */
        void focusCard(int index) {
            int at = Math.max(0, Math.min(index, items.size() - 1));
            holder.list.post(() -> {
                CardHolder h = (CardHolder) holder.list.findViewHolderForAdapterPosition(at);
                if (h != null) {
                    h.card.requestFocus();
                } else {
                    holder.list.scrollToPosition(at);
                    holder.list.post(() -> {
                        CardHolder laid = (CardHolder) holder.list.findViewHolderForAdapterPosition(at);
                        if (laid != null) laid.card.requestFocus();
                    });
                }
            });
        }

        final class CardHolder extends RecyclerView.ViewHolder {
            final View card;
            final ImageView poster;
            final TextView title;
            final TextView source;
            final View progressFill;

            CardHolder(View v) {
                super(v);
                card = v;
                poster = v.findViewById(R.id.card_poster);
                title = v.findViewById(R.id.card_title);
                source = v.findViewById(R.id.card_source);
                progressFill = v.findViewById(R.id.card_progress_fill);
                card.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                                AppAdapter.cardRadius(view.getWidth(),
                                        view.getResources().getDisplayMetrics().density));
                    }
                });
                card.setClipToOutline(true);
                card.setOnFocusChangeListener((view, focused) -> {
                    float density = view.getResources().getDisplayMetrics().density;
                    float scale = focused && animations ? AppAdapter.FOCUS_SCALE : 1f;
                    view.animate().cancel();
                    poster.animate().cancel();
                    if (!animations || reducedMotion) {
                        view.animate().scaleX(scale).scaleY(scale)
                                .setDuration(focused ? Motion.REDUCED_MS : 60)
                                .setInterpolator(new DecelerateInterpolator()).start();
                        poster.animate().scaleX(1f).scaleY(1f).setDuration(60).start();
                    } else {
                        view.animate().scaleX(scale).scaleY(scale)
                                .translationZ(focused ? 8f * density : 0f)
                                .setDuration(focused ? 240 : 180)
                                .setInterpolator(new OvershootInterpolator(focused ? 0.9f : 0f))
                                .withLayer().start();
                        poster.animate().scaleX(focused ? 1.04f : 1f).scaleY(focused ? 1.04f : 1f)
                                .setDuration(300).start();
                    }
                    holder.title.setAlpha(holder.itemView.hasFocus() ? 1f : 0.75f);
                    int pos = holder.getBindingAdapterPosition();
                    if (focused && pos != RecyclerView.NO_POSITION) host.onContentCardFocused(pos, view);
                });
                card.setOnKeyListener((view, keyCode, event) -> {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                    if (keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN
                            && keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                    int index = getBindingAdapterPosition();
                    // The row's ends swallow Left/Right so focus never wraps to another row's end,
                    // as the grid's tiles do at theirs.
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        return keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? index == 0 : index == items.size() - 1;
                    }
                    int row = holder.getBindingAdapterPosition();
                    return row != RecyclerView.NO_POSITION && index != RecyclerView.NO_POSITION
                            && host.onContentCardKey(row, index, keyCode);
                });
            }
        }

        @NonNull
        @Override
        public CardHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_content_card, parent, false);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.width = cardW;
            lp.height = cardH;
            v.setLayoutParams(lp);
            return new CardHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull CardHolder h, int position) {
            TvPrograms.Item it = items.get(position);
            h.poster.setImageDrawable(null);
            h.poster.setTag(null);
            posters.load(it.poster, h.poster, cardW, cardH);
            String text = it.title != null ? it.title : "";
            if (text.isEmpty() && it.detail != null) text = it.detail;
            h.title.setText(text);
            String app = appLabel(it.pkg);
            h.source.setText(app);
            h.source.setVisibility(app.isEmpty() ? View.GONE : View.VISIBLE);
            double p = it.progress();
            h.progressFill.setVisibility(p > 0 ? View.VISIBLE : View.GONE);
            if (p > 0) {
                // The track floats 12dp in from each edge of the card (item_content_card.xml).
                float density = h.progressFill.getResources().getDisplayMetrics().density;
                int track = Math.round(cardW - 24f * density);
                ViewGroup.LayoutParams lp = h.progressFill.getLayoutParams();
                lp.width = Math.round(track * (float) p);
                h.progressFill.setLayoutParams(lp);
            }
            StringBuilder desc = new StringBuilder(text);
            if (it.detail != null && !it.detail.isEmpty()) {
                if (desc.length() > 0) desc.append(", ");
                desc.append(it.detail);
            }
            if (!app.isEmpty()) {
                if (desc.length() > 0) desc.append(", ");
                desc.append(app);
            }
            h.card.setContentDescription(desc);
            h.card.setOnClickListener(v -> open(it));
        }

        private String appLabel(String pkg) {
            if (pkg == null) return "";
            try {
                return String.valueOf(ctx.getPackageManager()
                        .getApplicationLabel(ctx.getPackageManager().getApplicationInfo(pkg, 0)));
            } catch (PackageManager.NameNotFoundException e) {
                return "";
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
