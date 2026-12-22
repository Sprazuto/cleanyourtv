package io.github.shiruiliu.floatingclock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * The small overlay sibling of FloatingClockView: HH:mm in the same hand — Outfit — on a dim
 * rounded pill in a screen corner. The window never moves: it is parked in the corner and the
 * pill inside it just widens and narrows, anchored to the corner edge like a dynamic island —
 * a bare clock at rest, a gentle spring expansion for news, and back. The window stays as wide
 * as the widest state so resizing itself is never needed; content outside the pill clips away.
 * Burn-in is answered with the adjustable opacity and by repainting only while the screen is on.
 */
final class OverlayClockView extends View {

    /** Spring constants for the widen/narrow animation: mildly underdamped, settles in ~400 ms. */
    private static final float SPRING_K = 300f;
    private static final float SPRING_D = 24f;
    /** Window slack beside the collapsed clock, per style (rotate holds one item). */
    private static final float EXTRA_SP = 10f;
    private static final float EXTRA_SP_TOGETHER = 16f;
    /** The width of pill that must open before the info block is fully opaque. */
    private static final float FADE_SP = 4f;
    /** Island mode: the pill may widen to this fraction of the screen — the TV safe area. */
    private static final float MAX_PILL_FRAC = 0.62f;
    /** Island mode: a notification line may take at most this many text heights of width. */
    private static final float NOTIFY_W_SP = 9f;
    /**
     * Characters a notification keeps before the ellipsis, in the compact styles and in island
     * mode. A notification only flashes for a few seconds, so it is allowed to be a full
     * sentence: a fragment the reader cannot finish is worse than a wide pill.
     */
    private static final int NOTIFY_CLIP_COMPACT = 60;
    /**
     * How much the overlay brightens while an info block is showing (fraction of full alpha).
     * The owner picks an opacity that keeps the clock out of the way, which is also too faint
     * to read a headline through; a short flash lifts it a little so the text is legible
     * without making the pill a permanent slab. 0.15 ≈ two steps up the settings' ladder.
     */
    private static final float INFO_ALPHA_BOOST = 0.15f;
    /** Speed the boost fades in and out — fast enough to be there with the widen, no flash. */
    private static final float INFO_ALPHA_RATE = 8f;

    private final TextPaint paint =
            new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fade = new Paint();
    private final RectF pillRect = new RectF();

    private final float dp;
    private final int screenW;
    private float sz;
    private float cellW;
    private float colonW;
    private float baseline;
    private float padX, padY;

    private boolean running;
    private long startUptimeMs;
    private String lastText = "";

    /** The animated pill size in px (-1 = snap to target on first frame) and its velocities. */
    private float pillW = -1f;
    private float pillV;
    private float pillH = -1f;
    private float pillHV;
    private long lastFrameMs;
    /** 0..1: how far the info-flash opacity boost is engaged; eased toward its target. */
    private float boost;
    /** The alpha the owner picked (1.0 = fully opaque), the ceiling a boost may not pass. */
    private float baseAlpha = 1f;
    private float appliedAlpha = -1f;
    /** Animator-duration scale cache: 0 under reduced motion means every change snaps. */
    private float animScale = 1f;
    private long animCheckedMs;

    /** The dynamic-island state machine for STYLE_ISLAND; other styles stay stateless. */
    private final Island island = new Island();

    /** The provider snapshot behind the pill's dynamic info; null while info is off or unread. */
    private volatile GlanceInfo.Info info;
    private volatile boolean infoOn;
    private boolean queryBusy;
    private long lastQueryMs = -1;

    /** Provider reads run off the UI thread; the query answers in a few ms and races are harmless. */
    private static final Executor QUERY = Executors.newSingleThreadExecutor();

    /** Re-queries the provider roughly twice a minute so a stale prayer never lingers. */
    private static final long REFRESH_MS = 30_000L;

    OverlayClockView(Context ctx, int size) {
        super(ctx);
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        dp = dm.density;
        screenW = dm.widthPixels;
        applySize(size);
        paint.setColor(0xFFFFFFFF);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setHinting(Paint.HINTING_OFF);
        try {
            paint.setTypeface(ctx.getResources().getFont(R.font.outfit_extralight));
        } catch (Exception ignored) {
            paint.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        }
        pill.setColor(0x99000000);
        infoOn = Prefs.info(ctx);
    }

    /** The size pref (0 small, 1 medium, 2 large) re-lays out the clock. */
    void applySize(int size) {
        sz = Prefs.textSp(size) * dp;
        paint.setTextSize(sz);
        cellW = 0f;
        for (char c = '0'; c <= '9'; c++) cellW = Math.max(cellW, paint.measureText(String.valueOf(c)));
        cellW *= 1.22f;
        colonW = cellW * 0.62f;
        Paint.FontMetrics fm = paint.getFontMetrics();
        baseline = -(fm.ascent + fm.descent) * 0.5f;
        padX = 14f * dp;
        padY = 8f * dp;
        requestLayout();
    }

    void start() {
        running = true;
        startUptimeMs = SystemClock.uptimeMillis();
        refreshInfo();
        postInvalidateOnAnimation();
    }

    void stop() {
        running = false;
    }

    /** Re-reads the info switch and re-queries the provider (settings changes and data changes). */
    void refreshInfo() {
        infoOn = Prefs.info(getContext());
        if (!infoOn) {
            info = null;
            island.reset();
            return;
        }
        if (queryBusy) return;
        queryBusy = true;
        lastQueryMs = System.currentTimeMillis();
        QUERY.execute(() -> {
            Context ctx = getContext();
            GlanceInfo.Info fresh = GlanceInfo.read(ctx);
            IcsFeed.CALENDAR.maybeFetch(ctx, QUERY, Prefs.infoCalendar(ctx)
                    ? Prefs.icsUrl(ctx) : "");
            IcsFeed.AGENDA.maybeFetch(ctx, QUERY,
                    Prefs.infoSource(ctx, Prefs.KEY_INFO_HOLIDAY)
                            ? Prefs.agendaUrl(ctx) : "");
            DeviceStatus.refresh(ctx);
            post(() -> {
                info = fresh;
                queryBusy = false;
            });
        });
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // The window never resizes: always wide enough for the broadest state of the style in
        // use, so the island's widen is drawn, not relaid out. The pill anchors to the corner
        // edge and the slack just stays transparent. The island's window also covers the
        // two-line notification state and the safe-area width cap.
        float textW = cellW * 4f + colonW;
        if (Prefs.infoStyle(getContext()) == InfoMode.STYLE_ISLAND) {
            setMeasuredDimension(
                    (int) Math.ceil(Math.max(textW + padX * 2f, screenW * MAX_PILL_FRAC)),
                    (int) Math.ceil(sz + padY * 2f + extraH()));
            return;
        }
        float extra = sz * (Prefs.infoStyle(getContext()) == InfoMode.STYLE_TOGETHER
                ? EXTRA_SP_TOGETHER : EXTRA_SP);
        setMeasuredDimension(
                (int) Math.ceil(textW + padX * 2f + extra),
                (int) Math.ceil(sz + padY * 2f));
    }

    /** How much taller the pill grows when a notification wraps to a second line. */
    private float extraH() {
        return sz * 0.62f + sz * 0.10f;
    }

    /** The pill's maximum width: capped at the safe-area fraction, and at the window itself. */
    private float maxPillW() {
        return Math.min(getWidth(), screenW * MAX_PILL_FRAC);
    }

    @Override
    protected void onDraw(Canvas c) {
        LocalDateTime now = LocalDateTime.now();
        long upMs = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, (upMs - lastFrameMs) * 0.001f);
        lastFrameMs = upMs;
        float t = (upMs - startUptimeMs) * 0.001f;

        float bottom = getHeight();
        float cy = bottom - padY - sz * 0.5f;   // the clock row: fixed, never drifts

        List<InfoMode.Display> displays = displays();
        String text = text(now);
        lastText = text;
        float clockW = widthOf(text);
        float collapsedW = padX * 2f + clockW;
        float collapsedH = sz + padY * 2f;

        List<Seg> segs = layout(displays, maxPillW() - collapsedW);
        // The opacity lift follows a FLASH, not the ambient rows: a transient item needs to be
        // read inside its ~10 seconds, while the sticky ones (weather, a warning that is still
        // fresh) are allowed to sit at the opacity the owner chose.
        boolean flashing = false;
        for (int i = 0; i < segs.size(); i++) {
            if (!segs.get(i).d.sticky) { flashing = true; break; }
        }
        float boostTarget = flashing ? 1f : 0f;
        if (dt > 0f) {
            boost += (boostTarget - boost) * Math.min(1f, INFO_ALPHA_RATE * dt);
            if (Math.abs(boostTarget - boost) < 0.01f) boost = boostTarget;
        } else {
            boost = boostTarget;
        }
        applyAlpha();
        float infoW = 0f;
        boolean tall = false;
        if (!segs.isEmpty()) {
            infoW = sz * 0.45f;
            for (int i = 0; i < segs.size(); i++) {
                infoW += segs.get(i).w;
                if (i > 0) infoW += sz * 0.55f;
                if (segs.get(i).line2 != null) tall = true;
            }
        }
        float targetW = Math.min(collapsedW + infoW, maxPillW());
        float targetH = tall ? collapsedH + extraH() : collapsedH;

        if (pillW < 0f || !animating()) {
            pillW = targetW;
            pillV = 0f;
            pillH = targetH;
            pillHV = 0f;
        } else if (dt > 0f) {
            pillV += (SPRING_K * (targetW - pillW) - SPRING_D * pillV) * dt;
            pillW += pillV * dt;
            pillHV += (SPRING_K * (targetH - pillH) - SPRING_D * pillHV) * dt;
            pillH += pillHV * dt;
            if (Math.abs(targetW - pillW) < 0.5f && Math.abs(pillV) < 10f) {
                pillW = targetW;
                pillV = 0f;
            }
            if (Math.abs(targetH - pillH) < 0.5f && Math.abs(pillHV) < 10f) {
                pillH = targetH;
                pillHV = 0f;
            }
        }

        // The pill hugs the window's corner edge and its bottom edge so neither the clock
        // digits nor the pill's anchor shifts when it grows — it only widens right and up.
        boolean end = (Prefs.gravityFor(Prefs.corner(getContext()))
                & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) == Gravity.END;
        float left = end ? getWidth() - pillW : 0f;
        pillRect.set(left, bottom - pillH, left + pillW, bottom);
        c.drawRoundRect(pillRect, pillH * 0.38f, pillH * 0.38f, pill);

        float x = left + padX;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            float w = ch == ':' ? colonW : cellW;
            paint.setAlpha(ch == ':' ? 200 : 255);
            c.drawText(String.valueOf(ch), x + w * 0.5f, cy + baseline, paint);
            x += w;
        }
        paint.setAlpha(255);

        float reveal = pillW - collapsedW;
        if (!segs.isEmpty() && reveal > 1f) {
            fade.setAlpha((int) (255 * Math.min(1f, reveal / (sz * FADE_SP))));
            int layer = c.saveLayer(pillRect, fade);
            drawInfo(c, x, cy, bottom - pillH * 0.5f, segs, t);
            c.restoreToCount(layer);
        }

        if (running) postInvalidateOnAnimation();
    }

    /** A laid-out segment: its display, up to two text lines, and its width. */
    private static final class Seg {
        final InfoMode.Display d;
        String line1;
        String line2;
        float w;

        Seg(InfoMode.Display d) {
            this.d = d;
        }
    }

    /**
     * Turns the displays into drawable segments within the width the pill may use: the
     * notification wraps to two lines of at most NOTIFY_W_SP text heights, every other
     * item stays one line, ellipsised when the remaining width runs out.
     */
    private List<Seg> layout(List<InfoMode.Display> displays, float availW) {
        List<Seg> segs = new ArrayList<>();
        float used = sz * 0.45f; // the divider after the clock
        paint.setTextSize(sz * 0.62f);
        for (InfoMode.Display d : displays) {
            Seg s = new Seg(d);
            float icon = hasIcon(d) ? sz * 1.1f : 0f;
            float sep = segs.isEmpty() ? 0f : sz * 0.55f;
            float textMax = Math.max(sz * 1.5f, availW - used - sep - icon - sz * 0.6f);
            if (d.kind == InfoMode.NOTIFY) {
                wrap(s, Math.min(textMax, sz * NOTIFY_W_SP));
            } else {
                s.line1 = (String) TextUtils.ellipsize(d.text, paint, textMax,
                        TextUtils.TruncateAt.END);
            }
            s.w = icon + textW(s);
            if (used + sep + s.w > availW && !segs.isEmpty()) break; // no room: drop the rest
            used += sep + s.w;
            segs.add(s);
        }
        paint.setTextSize(sz);
        return segs;
    }

    /** Splits a notification into up to two lines of at most maxW each; line two ellipsises. */
    private void wrap(Seg s, float maxW) {
        if (paint.measureText(s.d.text) <= maxW) {
            s.line1 = s.d.text;
            return;
        }
        int n = paint.breakText(s.d.text, true, maxW, null);
        int cut = s.d.text.lastIndexOf(' ', n);
        if (cut < n / 2) cut = n;
        s.line1 = s.d.text.substring(0, cut).trim();
        String rest = s.d.text.substring(cut).trim();
        s.line2 = (String) TextUtils.ellipsize(rest, paint, maxW, TextUtils.TruncateAt.END);
    }

    /** The text part of a segment's width: the wider of its lines, plus its padding. */
    private float textW(Seg s) {
        if (s.line1 == null || s.line1.isEmpty()) return 0f;
        float w = Math.max(paint.measureText(s.line1),
                s.line2 == null ? 0f : paint.measureText(s.line2));
        return w * 1.04f + sz * 0.42f;
    }

    /** The info block inside the pill: divider, then each segment's icon + line(s). */
    private void drawInfo(Canvas c, float x, float cy, float midY, List<Seg> segs, float t) {
        x += sz * 0.22f;
        pill.setAlpha(70);
        c.drawRect(x, cy - sz * 0.32f, x + dp, cy + sz * 0.32f, pill);
        pill.setAlpha(255);
        x += sz * 0.23f;
        float lh = sz * 0.62f + sz * 0.10f;
        for (int i = 0; i < segs.size(); i++) {
            Seg s = segs.get(i);
            InfoMode.Display d = s.d;
            if (i > 0) {
                x += sz * 0.27f;
                pill.setAlpha(70);
                c.drawRect(x, cy - sz * 0.24f, x + dp, cy + sz * 0.24f, pill);
                pill.setAlpha(255);
                x += sz * 0.28f;
            }
            if (hasIcon(d)) {
                float icx = x + sz * 0.55f;
                float icy = s.line2 != null ? midY : cy;
                switch (d.kind) {
                    case InfoMode.WEATHER:
                        PillIcons.weather(c, paint, icx, icy, sz * 0.9f, t,
                                PillIcons.wmo(d.icon), PillIcons.day(d.icon));
                        break;
                    case InfoMode.NOTIFY:
                        PillIcons.bell(c, paint, icx, icy, sz * 0.9f, t, false);
                        break;
                    case InfoMode.REMINDER:
                        PillIcons.bell(c, paint, icx, icy, sz * 0.9f, t, "ring".equals(d.icon));
                        break;
                    case InfoMode.EVENT:
                        PillIcons.calendar(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.WIFI:
                        int level = 0;
                        if (d.icon != null && d.icon.startsWith("wifi:")) {
                            try {
                                level = Integer.parseInt(d.icon.substring(5));
                            } catch (NumberFormatException bad) {
                                level = 0;
                            }
                        }
                        PillIcons.wifi(c, paint, icx, icy, sz * 0.9f, level);
                        break;
                    case InfoMode.STORAGE:
                        PillIcons.storage(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.WARN:
                        PillIcons.warn(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.QUAKE:
                        PillIcons.quake(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.AIR:
                        PillIcons.air(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.RAIN:
                        PillIcons.rainChance(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.NEWS:
                        PillIcons.news(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.FX:
                        PillIcons.fx(c, paint, icx, icy, sz * 0.9f);
                        break;
                    case InfoMode.HOLIDAY:
                        PillIcons.calendar(c, paint, icx, icy, sz * 0.9f);
                        break;
                    default: // PRAYER and AZAN
                        PillIcons.prayer(c, paint, icx, icy, sz * 0.9f, t,
                                d.kind == InfoMode.AZAN);
                        break;
                }
                x += sz * 1.1f;
            }
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(sz * 0.62f);
            paint.setAlpha(220);
            if (s.line2 != null) {
                c.drawText(s.line1, x + sz * 0.12f, midY - lh * 0.5f + baseline * 0.62f, paint);
                c.drawText(s.line2, x + sz * 0.12f, midY + lh * 0.5f + baseline * 0.62f, paint);
            } else if (s.line1 != null && !s.line1.isEmpty()) {
                c.drawText(s.line1, x + sz * 0.12f, cy + baseline * 0.62f, paint);
            }
            paint.setAlpha(255);
            paint.setTextSize(sz);
            paint.setTextAlign(Paint.Align.CENTER);
            x += s.w - (hasIcon(d) ? sz * 1.1f : 0f);
        }
    }

    private float widthOf(String text) {
        float w = 0f;
        for (int i = 0; i < text.length(); i++) w += text.charAt(i) == ':' ? colonW : cellW;
        return w;
    }

    /** False under reduced motion / animation scale 0: the island snaps instead of springing. */
    private boolean animating() {
        long now = SystemClock.uptimeMillis();
        if (now - animCheckedMs > 1000) {
            animCheckedMs = now;
            animScale = android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        }
        return animScale > 0f;
    }

    /** The info items for this moment, or empty for the clock alone. */
    private List<InfoMode.Display> displays() {
        if (infoOn && System.currentTimeMillis() - lastQueryMs > REFRESH_MS && !queryBusy) {
            refreshInfo();
        }
        Context ctx = getContext();
        // The master pause collapses the pill to the clock without touching any source's
        // switch or the queued flashes: unpausing picks up right where it left off.
        if (Prefs.paused(ctx)) return new ArrayList<>();
        long nowMs = System.currentTimeMillis();
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        boolean hour24 = DateFormat.is24HourFormat(ctx);
        int style = Prefs.infoStyle(ctx);
        List<InfoMode.Display> ds;
        if (style == InfoMode.STYLE_ISLAND) {
            ds = island.update(nowMs, InfoMode.candidates(nowMs, info,
                    infoOn ? extras(ctx, nowMs, zone, hour24, true) : null, infoOn, zone,
                    hour24, Prefs.infoItems(ctx), true));
        } else {
            ds = InfoMode.pick(nowMs, info, infoOn ? extras(ctx, nowMs, zone, hour24, false)
                    : null, infoOn, SystemClock.uptimeMillis(), zone, hour24,
                    Prefs.infoItems(ctx), style);
        }
        if (Prefs.quietNow(ctx, minuteOfDay(nowMs, zone))) {
            // Quiet hours mute the flashes; ambient state (weather, countdowns, warnings,
            // a ringing reminder) stays lit.
            ds.removeIf(d -> !d.sticky);
        }
        return ds;
    }

    /** Minutes since midnight in the TV's own timezone, for the quiet-hours window. */
    private static int minuteOfDay(long nowMs, java.time.ZoneId zone) {
        java.time.ZonedDateTime now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone);
        return now.getHour() * 60 + now.getMinute();
    }

    /**
     * The non-provider sources for the rotation: notification, calendar events (the pasted iCal
     * feed and Game Day's next match), the owner's reminders, Wi-Fi and storage — each gated by
     * its own toggle and degrading silently when the source has nothing. Transient items carry a
     * key so island mode can tell a fresh one from one it already showed; sticky items hold a
     * segment open while they exist. In island mode the reminder follows the same approach
     * pattern as the azan and the notification keeps its full clipped text.
     */
    private List<InfoMode.Display> extras(Context ctx, long nowMs, java.time.ZoneId zone,
            boolean hour24, boolean island) {
        List<InfoMode.Display> x = new ArrayList<>();
        if (Prefs.infoNotify(ctx)) {
            NotifyService.Note note = NotifyService.current();
            if (note != null && !note.text.isEmpty()) {
                String text = Emoji.clip(note.text, NOTIFY_CLIP_COMPACT);
                x.add(new InfoMode.Display(InfoMode.NOTIFY, InfoMode.PRIO_NOTIFY, text, null,
                        "n:" + note.key, false));
            }
        }
        if (Prefs.infoCalendar(ctx)) {
            Ics.Event feed = IcsFeed.CALENDAR.next(nowMs);
            if (feed != null) {
                long endMs = feed.end == null ? 0 : feed.end.toEpochMilli();
                add(x, InfoMode.event(Emoji.strip(feed.title), feed.start.toEpochMilli(),
                        endMs, nowMs, zone, hour24));
            }
            GlanceInfo.Info i = info;
            if (i != null && i.event != null) {
                add(x, InfoMode.event(Emoji.strip(i.event), i.eventStartMs, i.eventEndMs,
                        nowMs, zone, hour24));
            }
        }
        List<Reminders.Entry> reminders = Reminders.parse(Prefs.reminders(ctx));
        Reminders.Entry reminder = Reminders.next(reminders, nowMs, zone);
        if (reminder != null) {
            long at = Reminders.at(reminder, nowMs, zone);
            if (nowMs >= at) {
                x.add(new InfoMode.Display(InfoMode.REMINDER, InfoMode.PRIO_LIVE,
                        Emoji.clip(reminder.label, 24), "ring", null, true));
            } else if (island) {
                InfoMode.Display d = InfoMode.approach(InfoMode.REMINDER, "r:", at, nowMs,
                        zone, hour24);
                if (d != null) x.add(d);
            } else {
                x.add(new InfoMode.Display(InfoMode.REMINDER, InfoMode.PRIO_SOON,
                        Reminders.timeText(at, zone, hour24), null, null, true));
            }
        }
        if (Prefs.infoWifi(ctx) && DeviceStatus.wifiLevel >= 0) {
            x.add(new InfoMode.Display(InfoMode.WIFI, InfoMode.PRIO_WIFI, "",
                    "wifi:" + DeviceStatus.wifiLevel, "wifi:" + DeviceStatus.wifiLevel, false));
        }
        if (Prefs.infoStorage(ctx) && !DeviceStatus.storageFree.isEmpty()) {
            x.add(new InfoMode.Display(InfoMode.STORAGE, InfoMode.PRIO_STORAGE,
                    DeviceStatus.storageFree, null, "st:" + DeviceStatus.storageFree, false));
        }
        // The opt-in sources: Home Glance rows plus the agenda feed, each behind its own
        // switch (all off by default). Warnings, quakes, air, rain and FX are ambient state —
        // they hold a segment while valid; each headline flashes once when it is new.
        GlanceInfo.Info i = info;
        if (i != null && i.rows != null) {
            for (GlanceInfo.Row r : i.rows) {
                if (r.endMs != 0 && r.endMs < nowMs) continue;   // stale: never drawn
                String text = InfoMode.compact(r.source, r.text);
                switch (r.source) {
                    case "warn":
                        if (Prefs.infoSource(ctx, Prefs.KEY_INFO_WARN)) {
                            add(x, InfoMode.ambient(InfoMode.WARN, InfoMode.PRIO_WARN, text,
                                    "warn", "warn:" + r.key, isUrgent(r, nowMs), nowMs, zone,
                                    changed(ctx, "warn", text)));
                        }
                        break;
                    case "quake":
                        if (Prefs.infoSource(ctx, Prefs.KEY_INFO_QUAKE)) {
                            add(x, InfoMode.ambient(InfoMode.QUAKE, InfoMode.PRIO_QUAKE, text,
                                    "quake", "quake:" + r.key, isUrgent(r, nowMs), nowMs, zone,
                                    changed(ctx, "quake", text)));
                        }
                        break;
                    case "air":
                        if (Prefs.infoSource(ctx, Prefs.KEY_INFO_AIR))
                            add(x, InfoMode.ambient(InfoMode.AIR, InfoMode.PRIO_AIR, text,
                                    "air", "air", InfoMode.airIsImportant(text), nowMs, zone,
                                    changed(ctx, "air", text)));
                        break;
                    case "rain":
                        if (Prefs.infoSource(ctx, Prefs.KEY_INFO_RAIN))
                            add(x, InfoMode.ambient(InfoMode.RAIN, InfoMode.PRIO_RAIN, text,
                                    "rain", "rain", InfoMode.rainIsImportant(text), nowMs, zone,
                                    changed(ctx, "rain", text)));
                        break;
                    case "fx":
                        if (Prefs.infoSource(ctx, Prefs.KEY_INFO_FX))
                            add(x, InfoMode.ambient(InfoMode.FX, InfoMode.PRIO_FX, text,
                                    "fx", "fx", false, nowMs, zone, changed(ctx, "fx", text)));
                        break;
                    case "news":
                        if (Prefs.infoSource(ctx, Prefs.KEY_INFO_NEWS))
                            add(x, InfoMode.ambient(InfoMode.NEWS, InfoMode.PRIO_NEWS, text,
                                    "news", "news", false, nowMs, zone,
                                    changed(ctx, "news", text)));
                        break;
                    default:
                        break;
                }
            }
        }
        if (Prefs.infoSource(ctx, Prefs.KEY_INFO_HOLIDAY)) {
            Ics.Event day = IcsFeed.AGENDA.next(nowMs);
            if (day != null) {
                add(x, InfoMode.holiday(Emoji.strip(day.title), day.start.toEpochMilli(),
                        day.end == null ? 0 : day.end.toEpochMilli(), nowMs, zone));
            }
        }
        return x;
    }

    private static void add(List<InfoMode.Display> list, InfoMode.Display d) {
        if (d != null) list.add(d);
    }

    /**
     * The second layer: a reading that has just changed is news, so it flashes immediately
     * instead of waiting for the next glance window. Returns a one-shot flash key the first
     * time a new value is seen, or null when the value is what we already had (the caller then
     * falls back to the sparse window). The last value is persisted, so a restart does not
     * re-announce the same reading.
     */
    private static String changed(Context ctx, String source, String text) {
        android.content.SharedPreferences p =
                ctx.getSharedPreferences("info_seen", Context.MODE_PRIVATE);
        String key = "seen_" + source;
        String seen = p.getString(key, null);
        if (text.equals(seen)) return null;
        p.edit().putString(key, text).apply();
        return "chg:" + source + ":" + text;
    }

    private static final long PIN_WARN_MS = 15 * 60_000L;
    private static final long PIN_QUAKE_MS = 15 * 60_000L;

    /**
     * Whether a provider row is still inside its short pin window: a fresh warning or quake is
     * urgent enough to hold the pill, anything older is only worth the occasional glance. The
     * row itself stays valid for hours; pinning it that long turns a TV into a noticeboard.
     */
    private static boolean isUrgent(GlanceInfo.Row r, long nowMs) {
        if (r.startMs <= 0 || nowMs < r.startMs) return false;
        long pin = "quake".equals(r.source) ? PIN_QUAKE_MS : PIN_WARN_MS;
        return nowMs - r.startMs < pin;
    }

    /**
     * The overlay's alpha is owned by the settings (OverlayService pushes it on start and on
     * every change) and lifted a little while an info block is on screen, so a flash is easier
     * to read than the resting clock without making the resting clock louder.
     */
    @Override
    public void setAlpha(float alpha) {
        baseAlpha = Math.max(0f, Math.min(1f, alpha));
        appliedAlpha = Math.min(1f, baseAlpha + INFO_ALPHA_BOOST * boost);
        super.setAlpha(appliedAlpha);
    }

    /** Applies base alpha plus the eased info boost, only when the value actually moves. */
    private void applyAlpha() {
        float a = Math.min(1f, baseAlpha + INFO_ALPHA_BOOST * boost);
        if (appliedAlpha < 0f || Math.abs(a - appliedAlpha) > 0.002f) {
            appliedAlpha = a;
            super.setAlpha(a);
        }
    }

    private static boolean hasIcon(InfoMode.Display d) {
        return d.kind != InfoMode.WEATHER || PillIcons.isWeather(d.icon);
    }

    /** "HH:mm" or "h:mm" by the TV's 24-hour setting; the meridiem is small beside the time. */
    private String text(LocalDateTime now) {
        if (DateFormat.is24HourFormat(getContext())) {
            return String.format("%02d:%02d", now.getHour(), now.getMinute());
        }
        int h = now.getHour() % 12;
        if (h == 0) h = 12;
        return h + ":" + String.format("%02d", now.getMinute());
    }

    /** Test seam: the drawn text right now (HH:mm or h:mm). */
    String drawnText() {
        return lastText;
    }
}
