package io.github.shiruiliu.floatingclock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.view.View;

import java.time.LocalDateTime;

/**
 * The small overlay sibling of FloatingClockView: HH:mm in the same hand — Outfit, gently bobbing
 * and tilting glyphs — on a dim rounded pill, wandering slowly inside the window for burn-in safety.
 * Redraws itself only while running; the service stops it when the screen is off.
 */
final class OverlayClockView extends View {

    /** Slack inside the window the clock body wanders through (dp), the burn-in drift's reach. */
    static final float DRIFT_DP = 14f;

    // Per-glyph slow periods (rad/s) and phases: a much calmer version of the big clock's bob.
    private static final float[] FREQ_Y = {0.52f, 0.63f, 0.45f, 0.70f, 0.58f, 0.66f};
    private static final float[] FREQ_R = {0.30f, 0.36f, 0.27f, 0.40f, 0.33f, 0.38f};
    private static final float[] PHASE = {0.0f, 1.1f, 2.3f, 3.1f, 4.4f, 5.2f};
    private static final int GLYPHS = 6;    // "HH:MM" plus a small meridiem or a fifth spacer slot

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    private final float dp;
    private float sz;
    private float cellW;
    private float colonW;
    private float baseline;
    private float padX, padY;
    private float slack;

    private boolean running;
    private long startUptimeMs;
    private String lastText = "";

    OverlayClockView(Context ctx, int size) {
        super(ctx);
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        dp = dm.density;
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
        padX = 16f * dp;
        padY = 10f * dp;
        slack = DRIFT_DP * dp;
        requestLayout();
    }

    void start() {
        running = true;
        startUptimeMs = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    void stop() {
        running = false;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // Room for the pill plus the drift slack on every side, so the body can wander without
        // ever leaving (or clipping at) the window's edge.
        setMeasuredDimension(
                (int) Math.ceil(cellW * 4f + colonW + padX * 2f + slack * 2f),
                (int) Math.ceil(sz + padY * 2f + slack * 2f));
    }

    @Override
    protected void onDraw(Canvas c) {
        LocalDateTime now = LocalDateTime.now();
        float t = (SystemClock.uptimeMillis() - startUptimeMs) * 0.001f;

        // The whole body (pill and digits) drifts inside the slack: slow Lissajous, ~5 min round trip.
        float dx = (float) Math.sin(t * 0.021f) * slack;
        float dy = (float) Math.sin(t * 0.017f + 1.3f) * slack;
        float cx = getWidth() * 0.5f + dx;
        float cy = getHeight() * 0.5f + dy;

        String text = text(now);
        lastText = text;
        float textW = widthOf(text);
        pillRect.set(cx - textW * 0.5f - padX, cy - sz * 0.5f - padY,
                cx + textW * 0.5f + padX, cy + sz * 0.5f + padY);
        c.drawRoundRect(pillRect, (pillRect.height() + sz) * 0.30f, (pillRect.height() + sz) * 0.30f, pill);

        float x = cx - textW * 0.5f;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            float w = ch == ':' ? colonW : cellW;
            float by = cy + (float) Math.sin(t * FREQ_Y[i % GLYPHS] + PHASE[i % GLYPHS]) * 2.4f * dp;
            float br = (float) Math.sin(t * FREQ_R[i % GLYPHS] + PHASE[i % GLYPHS]) * 2.6f;
            paint.setAlpha(ch == ':' ? 200 : 255);
            c.save();
            c.translate(x + w * 0.5f, by);
            c.rotate(br);
            c.drawText(String.valueOf(ch), 0f, baseline, paint);
            c.restore();
            x += w;
        }

        if (running) postInvalidateOnAnimation();
    }

    private float widthOf(String text) {
        float w = 0f;
        for (int i = 0; i < text.length(); i++) w += text.charAt(i) == ':' ? colonW : cellW;
        return w;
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
