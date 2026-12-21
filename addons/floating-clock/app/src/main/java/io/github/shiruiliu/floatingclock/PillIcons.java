package io.github.shiruiliu.floatingclock;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * The pill's little animated icons, drawn as plain canvas shapes in the same ink as the digits —
 * no emoji, no bitmaps, a few strokes per frame so it stays cheap on a 1 GB TV.
 * Kind comes from the provider's "icon" marker: "wmo:<code>:<d|n>" for weather, or a prayer icon.
 */
final class PillIcons {

    private static final RectF tmp = new RectF();
    private static final Path path = new Path();

    private PillIcons() {
    }

    /** True when the marker names a weather icon the painter knows. */
    static boolean isWeather(String marker) {
        return marker != null && marker.startsWith("wmo:");
    }

    /** The WMO code out of "wmo:<code>:<d|n>", or -1. */
    static int wmo(String marker) {
        if (!isWeather(marker)) return -1;
        int end = marker.indexOf(':', 4);
        try {
            return Integer.parseInt(marker.substring(4, end < 0 ? marker.length() : end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Day or night for "wmo:<code>:d|n"; day when the flag is absent. */
    static boolean day(String marker) {
        return marker == null || !marker.endsWith(":n");
    }

    /** Prayer time icon: a dome with two minarets; while azan it rings a slow expanding halo. */
    static void prayer(Canvas c, Paint p, float cx, float cy, float s, float t, boolean azan) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.FILL);
        // dome
        tmp.set(cx - r * 0.55f, cy - r * 0.15f, cx + r * 0.55f, cy + r * 0.45f);
        c.drawArc(tmp, 180f, 180f, true, p);
        c.drawRect(cx - r * 0.55f, cy + r * 0.15f, cx + r * 0.55f, cy + r * 0.45f, p);
        // minarets
        c.drawRect(cx - r * 0.92f, cy - r * 0.35f, cx - r * 0.72f, cy + r * 0.45f, p);
        c.drawRect(cx + r * 0.72f, cy - r * 0.35f, cx + r * 0.92f, cy + r * 0.45f, p);
        // finial
        c.drawCircle(cx, cy - r * 0.22f, r * 0.08f, p);
        if (azan) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.07f);
            for (int i = 0; i < 2; i++) {
                float ph = (t * 0.6f + i * 0.5f) % 1f;
                int a = Math.round(255 * (1f - ph) * 0.8f);
                p.setAlpha(Math.max(0, a));
                c.drawCircle(cx, cy, r * (0.7f + ph * 0.9f), p);
            }
            p.setAlpha(255);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** A weather icon for a WMO code; day picks the sun, night the moon where it matters. */
    static void weather(Canvas c, Paint p, float cx, float cy, float s, float t, int code, boolean day) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.FILL);
        switch (group(code)) {
            case 0: // clear
                if (day) sun(c, p, cx, cy, r * 0.62f, t); else moon(c, p, cx, cy, r * 0.62f);
                break;
            case 1: // partly cloudy
                if (day) sun(c, p, cx - r * 0.28f, cy - r * 0.28f, r * 0.42f, t);
                else moon(c, p, cx - r * 0.24f, cy - r * 0.26f, r * 0.40f);
                cloud(c, p, cx + r * 0.18f, cy + r * 0.22f, r * 0.52f);
                break;
            case 2: // overcast
                cloud(c, p, cx, cy, r * 0.78f);
                break;
            case 3: // fog
                cloud(c, p, cx, cy - r * 0.15f, r * 0.62f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.09f);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 0; i < 2; i++) {
                    float dx = (float) Math.sin(t * 0.8f + i * 1.7f) * r * 0.12f;
                    float y = cy + r * (0.32f + i * 0.22f);
                    c.drawLine(cx - r * 0.7f + dx, y, cx + r * 0.7f + dx, y, p);
                }
                p.setStyle(Paint.Style.FILL);
                break;
            case 4: // drizzle
                cloud(c, p, cx, cy - r * 0.15f, r * 0.62f);
                drops(c, p, cx, cy + r * 0.28f, r, t, 2, r * 0.10f, 0.5f);
                break;
            case 5: // rain
                cloud(c, p, cx, cy - r * 0.18f, r * 0.66f);
                drops(c, p, cx, cy + r * 0.22f, r, t, 3, r * 0.16f, 0.9f);
                break;
            case 6: // snow
                cloud(c, p, cx, cy - r * 0.18f, r * 0.62f);
                drops(c, p, cx, cy + r * 0.22f, r, t * 0.5f, 3, r * 0.07f, 0.5f);
                break;
            case 7: // thunder
                cloud(c, p, cx, cy - r * 0.2f, r * 0.62f);
                bolt(c, p, cx, cy + r * 0.28f, r * 0.5f, t);
                break;
            default:
                cloud(c, p, cx, cy, r * 0.7f);
        }
    }

    /** WMO code → icon group: 0 clear, 1 partly, 2 cloud, 3 fog, 4 drizzle, 5 rain, 6 snow, 7 thunder. */
    private static int group(int code) {
        if (code == 0) return 0;
        if (code == 1 || code == 2) return 1;
        if (code == 3) return 2;
        if (code == 45 || code == 48) return 3;
        if (code >= 51 && code <= 57) return 4;
        if (code >= 61 && code <= 67 || code >= 80 && code <= 82) return 5;
        if (code >= 71 && code <= 77 || code == 85 || code == 86) return 6;
        if (code >= 95) return 7;
        return 2;
    }

    private static void sun(Canvas c, Paint p, float cx, float cy, float r, float t) {
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.16f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float rot = t * 0.35f; // slow ray rotation, ~18 s per turn
        for (int i = 0; i < 8; i++) {
            double a = rot + i * Math.PI / 4;
            float x0 = cx + (float) Math.cos(a) * r * 1.45f;
            float y0 = cy + (float) Math.sin(a) * r * 1.45f;
            c.drawLine(x0, y0, cx + (float) Math.cos(a) * r * 1.9f, cy + (float) Math.sin(a) * r * 1.9f, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void moon(Canvas c, Paint p, float cx, float cy, float r) {
        path.reset();
        tmp.set(cx - r, cy - r, cx + r, cy + r);
        path.addOval(tmp, Path.Direction.CW);
        tmp.set(cx - r * 0.45f, cy - r * 1.15f, cx + r * 1.15f, cy + r * 0.55f);
        path.addOval(tmp, Path.Direction.CW);
        path.setFillType(Path.FillType.EVEN_ODD);
        c.drawPath(path, p);
    }

    /** The Wi-Fi glyph: a dot with up to three arcs, lit arcs = signal level (never the name). */
    static void wifi(Canvas c, Paint p, float cx, float cy, float s, int level) {
        float r = s * 0.5f;
        float bx = cx, by = cy + r * 0.55f;
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(bx, by, r * 0.11f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.15f);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 3; i++) {
            float rad = r * (0.45f + i * 0.30f);
            tmp.set(bx - rad, by - rad, bx + rad, by + rad);
            p.setAlpha(i < level ? 255 : 60);
            c.drawArc(tmp, 225f, 90f, false, p);
        }
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
    }

    /** A notification bell; pulse rings a slow halo like the azan icon. */
    static void bell(Canvas c, Paint p, float cx, float cy, float s, float t, boolean pulse) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.FILL);
        // dome
        tmp.set(cx - r * 0.52f, cy - r * 0.62f, cx + r * 0.52f, cy + r * 0.42f);
        c.drawArc(tmp, 180f, 180f, true, p);
        c.drawRect(cx - r * 0.52f, cy + r * 0.14f, cx + r * 0.52f, cy + r * 0.38f, p);
        // skirt
        c.drawRect(cx - r * 0.66f, cy + r * 0.36f, cx + r * 0.66f, cy + r * 0.52f, p);
        // clapper + knob
        c.drawCircle(cx, cy + r * 0.66f, r * 0.12f, p);
        c.drawCircle(cx, cy - r * 0.66f, r * 0.09f, p);
        if (pulse) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.07f);
            for (int i = 0; i < 2; i++) {
                float ph = (t * 0.6f + i * 0.5f) % 1f;
                int a = Math.round(255 * (1f - ph) * 0.8f);
                p.setAlpha(Math.max(0, a));
                c.drawCircle(cx, cy, r * (0.75f + ph * 0.9f), p);
            }
            p.setAlpha(255);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** A calendar page: outline, two binding rings and a header line. */
    static void calendar(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.14f);
        tmp.set(cx - r * 0.72f, cy - r * 0.55f, cx + r * 0.72f, cy + r * 0.66f);
        c.drawRoundRect(tmp, r * 0.2f, r * 0.2f, p);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - r * 0.72f, cy - r * 0.18f, cx + r * 0.72f, cy - r * 0.18f, p);
        c.drawLine(cx - r * 0.34f, cy - r * 0.78f, cx - r * 0.34f, cy - r * 0.34f, p);
        c.drawLine(cx + r * 0.34f, cy - r * 0.78f, cx + r * 0.34f, cy - r * 0.34f, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** BMKG warning: a triangle holding an exclamation mark. */
    static void warn(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.13f);
        p.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        path.moveTo(cx, cy - r * 0.85f);
        path.lineTo(cx + r * 0.9f, cy + r * 0.68f);
        path.lineTo(cx - r * 0.9f, cy + r * 0.68f);
        path.close();
        c.drawPath(path, p);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.15f);
        c.drawLine(cx, cy - r * 0.32f, cx, cy + r * 0.14f, p);
        c.drawPoint(cx, cy + r * 0.44f, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Earthquake: a seismograph pulse. */
    static void quake(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.13f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        path.moveTo(cx - r, cy);
        path.lineTo(cx - r * 0.45f, cy);
        path.lineTo(cx - r * 0.22f, cy - r * 0.62f);
        path.lineTo(cx + r * 0.08f, cy + r * 0.62f);
        path.lineTo(cx + r * 0.3f, cy - r * 0.28f);
        path.lineTo(cx + r * 0.48f, cy);
        path.lineTo(cx + r, cy);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Air quality: three wind gusts, longest on top. */
    static void air(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.13f);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - r * 0.9f, cy - r * 0.45f, cx + r * 0.55f, cy - r * 0.45f, p);
        c.drawLine(cx - r * 0.9f, cy, cx + r * 0.9f, cy, p);
        c.drawLine(cx - r * 0.9f, cy + r * 0.45f, cx + r * 0.2f, cy + r * 0.45f, p);
        c.drawArc(cx + r * 0.35f, cy - r * 0.85f, cx + r * 0.85f, cy - r * 0.35f,
                180f, -180f, false, p);
        c.drawArc(cx + r * 0.0f, cy + r * 0.15f, cx + r * 0.5f, cy + r * 0.65f,
                180f, -180f, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** A headline: a sheet with two text rules. */
    static void news(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.12f);
        p.setStrokeCap(Paint.Cap.ROUND);
        tmp.set(cx - r * 0.8f, cy - r * 0.62f, cx + r * 0.8f, cy + r * 0.62f);
        c.drawRoundRect(tmp, r * 0.18f, r * 0.18f, p);
        c.drawLine(cx - r * 0.5f, cy - r * 0.18f, cx + r * 0.5f, cy - r * 0.18f, p);
        c.drawLine(cx - r * 0.5f, cy + r * 0.2f, cx + r * 0.15f, cy + r * 0.2f, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Rain chance: the cloud plus a percent sign — deliberately not the weather glyph,
     *  so a rainy forecast never reads as a second weather segment. */
    static void rainChance(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.FILL);
        cloud(c, p, cx - r * 0.28f, cy + r * 0.08f, r * 0.58f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.11f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float px = cx + r * 0.55f;
        c.drawCircle(px, cy - r * 0.38f, r * 0.16f, p);
        c.drawCircle(px, cy + r * 0.38f, r * 0.16f, p);
        c.drawLine(px - r * 0.15f, cy + r * 0.23f, px + r * 0.15f, cy - r * 0.23f, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Exchange rate: two opposing arrows, right on top and left below. */
    static void fx(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.13f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        c.drawLine(cx - r * 0.9f, cy - r * 0.38f, cx + r * 0.85f, cy - r * 0.38f, p);
        c.drawLine(cx + r * 0.45f, cy - r * 0.72f, cx + r * 0.85f, cy - r * 0.38f, p);
        c.drawLine(cx + r * 0.45f, cy - r * 0.04f, cx + r * 0.85f, cy - r * 0.38f, p);
        c.drawLine(cx + r * 0.9f, cy + r * 0.38f, cx - r * 0.85f, cy + r * 0.38f, p);
        c.drawLine(cx - r * 0.45f, cy + r * 0.04f, cx - r * 0.85f, cy + r * 0.38f, p);
        c.drawLine(cx - r * 0.45f, cy + r * 0.72f, cx - r * 0.85f, cy + r * 0.38f, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Free storage: a squat database cylinder. */
    static void storage(Canvas c, Paint p, float cx, float cy, float s) {
        float r = s * 0.5f;
        p.setStyle(Paint.Style.FILL);
        tmp.set(cx - r * 0.62f, cy - r * 0.55f, cx + r * 0.62f, cy - r * 0.15f);
        c.drawOval(tmp, p);
        c.drawRect(cx - r * 0.62f, cy - r * 0.35f, cx + r * 0.62f, cy + r * 0.35f, p);
        tmp.set(cx - r * 0.62f, cy + r * 0.15f, cx + r * 0.62f, cy + r * 0.55f);
        c.drawArc(tmp, 0f, 180f, true, p);
    }

    /** A soft three-bump cloud silhouette centred on cx with its middle at cy. */
    private static void cloud(Canvas c, Paint p, float cx, float cy, float r) {
        c.drawCircle(cx - r * 0.55f, cy + r * 0.12f, r * 0.5f, p);
        c.drawCircle(cx + r * 0.5f, cy + r * 0.1f, r * 0.44f, p);
        c.drawCircle(cx, cy - r * 0.28f, r * 0.62f, p);
        tmp.set(cx - r * 1.05f, cy, cx + r * 0.95f, cy + r * 0.55f);
        c.drawRoundRect(tmp, r * 0.28f, r * 0.28f, p);
    }

    /** Streaks or dots falling inside a band under the cloud; phase loops with t. */
    private static void drops(Canvas c, Paint p, float cx, float top, float r, float t,
            int count, float len, float speed) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.08f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float band = r * 0.62f;
        for (int i = 0; i < count; i++) {
            float ph = (t * speed + i * (1f / count)) % 1f;
            float x = cx + (i - (count - 1) * 0.5f) * r * 0.55f;
            float y = top + ph * band;
            int a = Math.round(255 * (ph < 0.85f ? 1f : (1f - ph) * 6.7f));
            p.setAlpha(Math.min(255, Math.max(0, a)));
            c.drawLine(x, y, x, Math.min(top + band, y + len), p);
        }
        p.setAlpha(255);
        p.setStyle(Paint.Style.FILL);
    }

    private static void bolt(Canvas c, Paint p, float cx, float cy, float r, float t) {
        p.setAlpha(170 + Math.round(85f * (float) Math.sin(t * 5f)));
        path.reset();
        path.moveTo(cx + r * 0.1f, cy - r);
        path.lineTo(cx - r * 0.35f, cy + r * 0.1f);
        path.lineTo(cx - r * 0.02f, cy + r * 0.1f);
        path.lineTo(cx - r * 0.15f, cy + r);
        path.lineTo(cx + r * 0.35f, cy - r * 0.15f);
        path.lineTo(cx + r * 0.02f, cy - r * 0.15f);
        path.close();
        c.drawPath(path, p);
        p.setAlpha(255);
    }
}
