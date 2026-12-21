package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Outline;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The spotlight from the owner-approved Home revision, composed like kermes-tv's recs_hero:
 * the highlighted provider item's landscape art fills the screen edge to edge under a soft
 * scrim, and "From {APP}" + the item's title and detail sit on it as bare overlay type. At
 * most two small cards wait at the side corner as the NEXT items in the list - never a shelf:
 * the first takes the remote, the second is a pure peek.
 *
 * The remote moves through the whole list with two slots: Up from the dock lands on the next
 * card and that item takes over the backdrop, Right advances one item, Left steps back until
 * the start and hands the remote to the dock, Down returns to the tiles. OK opens the item on
 * the big screen through the deep link the app published, so no list data is dropped -
 * only the two slots preview it. An app that publishes nothing hands the slot back to the
 * rotating info hero, as before.
 */
final class ContextPanel {
    /** Told when real content covers the hero slot (true) or an empty app hands it back (false). */
    interface Host {
        void onContextContent(boolean covering);
        /** Left on the first preview card at the list start: the remote goes back to the dock. */
        void onCardExit();
    }
    /** Wait after the last dock move before the panel swaps - the mockup's 280ms debounce. */
    private static final long DEBOUNCE_MS = 280;
    /** Provider items kept for the focused app; the two slots are only a window on it. */
    static final int ITEM_LIMIT = 12;
    private static final int CARD_W_DP = 128;
    private static final int CARD_H_DP = 72;
    private static final int CARD_GAP_DP = 12;

    private final Context ctx;
    private final Handler main;
    private final View panel;
    private final TextView kicker;
    private final TextView title;
    private final TextView meta;
    private final LinearLayout cards;
    private final BackdropArtView backA;
    private final BackdropArtView backB;
    private final View scrim;
    private final PosterLoader posters;
    private final LayoutInflater inflater;
    private final boolean animations;
    private final boolean reducedMotion;
    private final int cardW, cardH, gap;
    private final int screenW, screenH;
    /** The "next item" preview; the only card that takes the remote. */
    private final View slotNext;
    /** The "item after next" peek; never focusable. */
    private final View slotPeek;
    /** What the focused tile's package is, for the rows lookup at swap time. */
    private final ContentRows rowsSource;

    private String shownPkg;
    private String shownLabel;
    private String pendingPkg;
    private String pendingLabel;
    private Host host;
    private boolean covering;
    /** The focused app's whole list; never truncated to the two slots. */
    private List<TvPrograms.Item> items = java.util.Collections.emptyList();
    /** The item on the big screen; the slots preview highlight+1 and highlight+2. */
    private int highlight;
    /** Which backdrop view holds the current art, for the crossfade. */
    private boolean backFlip;

    private ContextPanel(View root, Context ctx, Handler main, ContentRows rowsSource,
                         boolean animations, boolean reducedMotion) {
        this.ctx = ctx;
        this.main = main;
        this.rowsSource = rowsSource;
        this.animations = animations;
        this.reducedMotion = reducedMotion;
        inflater = LayoutInflater.from(ctx);
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        float d = dm.density;
        cardW = Math.round(CARD_W_DP * d);
        cardH = Math.round(CARD_H_DP * d);
        gap = Math.round(CARD_GAP_DP * d);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        posters = rowsSource.posters();
        panel = root.findViewById(R.id.contextPanel);
        kicker = root.findViewById(R.id.panelKicker);
        title = root.findViewById(R.id.panelTitle);
        meta = root.findViewById(R.id.panelMeta);
        cards = root.findViewById(R.id.panelCards);
        backA = root.findViewById(R.id.backdropA);
        backB = root.findViewById(R.id.backdropB);
        scrim = root.findViewById(R.id.backdropScrim);
        slotNext = card(true);
        slotPeek = card(false);
        cards.addView(slotNext, slotParams(true));
        cards.addView(slotPeek, slotParams(false));
    }

    void setHost(Host h) {
        host = h;
    }

    /** Null when there is no provider data source at all (continue_watching off). */
    static ContextPanel create(View root, Context ctx, Handler main, ContentRows rowsSource,
                               boolean animations, boolean reducedMotion) {
        return rowsSource == null ? null
                : new ContextPanel(root, ctx, main, rowsSource, animations, reducedMotion);
    }

    private final Runnable swap = new Runnable() {
        @Override public void run() {
            final String pkg = pendingPkg;
            if (pkg == null || pkg.equals(shownPkg)) return;
            shownPkg = pkg;
            shownLabel = pendingLabel;
            final List<TvPrograms.Item> found = rowsSource.itemsForPackage(pkg, ITEM_LIMIT);
            if (animations && !reducedMotion) {
                panel.animate().cancel();
                cards.animate().cancel();
                panel.animate().alpha(0f).setDuration(120).start();
                cards.animate().alpha(0f).setDuration(120).withEndAction(() -> {
                    bind(found);
                    panel.animate().alpha(1f).setDuration(200).start();
                    cards.animate().alpha(1f).setDuration(200).start();
                }).start();
            } else {
                panel.animate().cancel();
                cards.animate().cancel();
                panel.setAlpha(1f);
                cards.setAlpha(1f);
                bind(found);
            }
        }
    };

    /**
     * A tile took focus: remember the app, swap after the debounce. Returning to the same app
     * resets the spotlight to its first item (any peek at a side card ends).
     */
    void focus(String pkg, String label) {
        if (pkg == null) return;
        pendingPkg = pkg;
        pendingLabel = label;
        main.removeCallbacks(swap);
        if (pkg.equals(shownPkg)) {
            if (highlight != 0) {
                highlight = 0;
                if (!items.isEmpty()) render();
                else fadeBackdrop();
            }
            return;
        }
        main.postDelayed(swap, DEBOUNCE_MS);
    }

    /** Provider rows changed under the shown package: repaint in place, keeping the peek. */
    void refresh() {
        if (shownPkg == null) return;
        int keep = highlight;
        bind(rowsSource.itemsForPackage(shownPkg, ITEM_LIMIT));
        if (!items.isEmpty() && keep > 0) {
            highlight = Math.min(keep, items.size() - 1);
            render();
        }
    }

    private String label() {
        return shownLabel != null && !shownLabel.isEmpty() ? shownLabel
                : (shownPkg != null ? shownPkg : "");
    }

    private void bind(List<TvPrograms.Item> found) {
        items = found == null ? java.util.Collections.<TvPrograms.Item>emptyList() : found;
        highlight = 0;
        if (items.isEmpty()) {
            // Nothing published: the panel leaves and the rotating info hero keeps the slot.
            panel.setVisibility(View.GONE);
            cards.setVisibility(View.GONE);
            fadeBackdrop();
            if (covering) {
                covering = false;
                if (host != null) host.onContextContent(false);
            }
            return;
        }
        panel.setVisibility(View.VISIBLE);
        cards.setVisibility(items.size() > 1 ? View.VISIBLE : View.GONE);
        if (!covering) {
            covering = true;
            if (host != null) host.onContextContent(true);
        }
        render();
    }

    /** Repaint the overlay text, the two preview slots and the backdrop for `highlight`. */
    private void render() {
        TvPrograms.Item it = items.get(highlight);
        kicker.setText(ctx.getString(R.string.context_panel_from, label()));
        title.setText(it.title != null && !it.title.isEmpty() ? Emoji.strip(it.title) : label());
        StringBuilder m = new StringBuilder();
        if (it.detail != null && !it.detail.isEmpty()) m.append(Emoji.strip(it.detail));
        if (items.size() > 1) {
            if (m.length() > 0) m.append("  ·  ");
            m.append(highlight + 1).append('/').append(items.size());
        }
        meta.setText(m);
        fillSlot(slotNext, highlight + 1);
        fillSlot(slotPeek, highlight + 2);
        backdrop(it.poster);
    }

    /** One preview slot shows items[index], or hides when the list ends before it. */
    private void fillSlot(View v, int index) {
        if (index >= items.size()) {
            v.setVisibility(View.GONE);
            return;
        }
        v.setVisibility(View.VISIBLE);
        TvPrograms.Item it = items.get(index);
        ImageView poster = v.findViewById(R.id.card_poster);
        poster.setImageDrawable(null);
        poster.setTag(null);
        posters.load(it.poster, poster, cardW, cardH);
        TextView cardTitle = v.findViewById(R.id.card_title);
        cardTitle.setText(Emoji.strip(it.title != null ? it.title : (it.detail != null ? it.detail : "")));
        v.findViewById(R.id.card_source).setVisibility(View.GONE);
        View fill = v.findViewById(R.id.card_progress_fill);
        double p = it.progress();
        fill.setVisibility(p > 0 ? View.VISIBLE : View.GONE);
        if (p > 0) {
            float d = v.getResources().getDisplayMetrics().density;
            ViewGroup.LayoutParams lp = fill.getLayoutParams();
            lp.width = Math.round((cardW - 24f * d) * (float) p);
            fill.setLayoutParams(lp);
        }
        v.setContentDescription(Emoji.strip(it.title != null ? it.title
                : (it.detail != null ? it.detail : it.pkg)));
    }

    /** The highlighted item's landscape art, crossfaded edge to edge over the wallpaper. */
    private void backdrop(final String uri) {
        if (uri == null || uri.isEmpty()) {
            fadeBackdrop();
            return;
        }
        final BackdropArtView next = backFlip ? backA : backB;
        final BackdropArtView prev = backFlip ? backB : backA;
        posters.load(uri, screenW, screenH, next, next::setArt, () -> {
            next.animate().cancel();
            prev.animate().cancel();
            scrim.setVisibility(View.VISIBLE);
            if (!animations || reducedMotion) {
                next.setAlpha(1f);
                next.setVisibility(View.VISIBLE);
                prev.setVisibility(View.GONE);
            } else {
                next.setAlpha(0f);
                next.setVisibility(View.VISIBLE);
                next.animate().alpha(1f).setDuration(320).start();
                prev.animate().alpha(0f).setDuration(320)
                        .withEndAction(() -> prev.setVisibility(View.GONE)).start();
            }
            backFlip = !backFlip;
        });
    }

    private void fadeBackdrop() {
        backA.animate().cancel();
        backB.animate().cancel();
        scrim.setVisibility(View.GONE);
        if (reducedMotion || !animations) {
            backA.setVisibility(View.GONE);
            backB.setVisibility(View.GONE);
            return;
        }
        backA.animate().alpha(0f).setDuration(240)
                .withEndAction(() -> backA.setVisibility(View.GONE)).start();
        backB.animate().alpha(0f).setDuration(240)
                .withEndAction(() -> backB.setVisibility(View.GONE)).start();
    }

    private LinearLayout.LayoutParams slotParams(boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, cardH);
        if (!first) lp.setMarginStart(gap);
        return lp;
    }

    /**
     * A preview card: the first is focusable - focusing it promotes its item to the backdrop,
     * Right advances through the whole list, Left steps back (out to the dock at the start)
     * and OK opens the item on the big screen. The peek card never takes the remote.
     */
    private View card(boolean interactive) {
        View v = inflater.inflate(R.layout.item_content_card, cards, false);
        v.setBackgroundResource(R.drawable.panel_card);
        v.setForeground(ctx.getDrawable(R.drawable.panel_card_fg));
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        AppAdapter.cardRadius(view.getWidth(),
                                view.getResources().getDisplayMetrics().density));
            }
        });
        v.setClipToOutline(true);
        if (!interactive) {
            v.setFocusable(false);
            v.setClickable(false);
            return v;
        }
        v.setOnFocusChangeListener((view, focused) -> {
            float density = view.getResources().getDisplayMetrics().density;
            float scale = focused && animations ? AppAdapter.FOCUS_SCALE : 1f;
            view.animate().cancel();
            if (!animations || reducedMotion) {
                view.animate().scaleX(scale).scaleY(scale)
                        .setDuration(focused ? Motion.REDUCED_MS : 60)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else {
                view.animate().scaleX(scale).scaleY(scale)
                        .translationZ(focused ? 8f * density : 0f)
                        .setDuration(focused ? 240 : 180)
                        .setInterpolator(new OvershootInterpolator(focused ? 0.9f : 0f))
                        .withLayer().start();
            }
            // Taking the remote promotes the previewed item to the backdrop; the slot then
            // shows the item after it, like the strip slid one to the left.
            if (focused && highlight + 1 < items.size()) {
                highlight++;
                render();
            }
        });
        v.setOnClickListener(x -> {
            if (highlight < items.size()) rowsSource.open(items.get(highlight));
        });
        v.setOnKeyListener((view, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (highlight + 1 < items.size()) {
                    highlight++;
                    render();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (highlight > 0) {
                    highlight--;
                    render();
                } else if (host != null) {
                    host.onCardExit();
                }
                return true;
            }
            return false;
        });
        return v;
    }

}
