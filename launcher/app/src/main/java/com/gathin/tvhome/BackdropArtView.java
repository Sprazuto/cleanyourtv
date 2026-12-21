package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.util.AttributeSet;
import android.view.View;

/**
 * The spotlight backdrop. The art always covers the screen one of two ways, decided by what the
 * provider actually published - never stretched beyond what its pixels can hold:
 *
 * - Art at least FULLBLEED_MIN_WIDTH wide is real key art: it is centre-cropped edge to edge.
 * - Smaller art is a thumbnail. Under it goes a full-bleed tonal wash (HeroArt's softened, saturated
 *   48x27 reduction stretched - a cheap decode-time "blur", not a runtime one), and the art itself
 *   sits bounded at the end side at most MAX_UPSCALE x its own size, its edges feathered into the
 *   wash so the screen reads as one cinematic field rather than a box or a pixelated wall.
 *
 * The readability scrim stays a separate sibling view so this class only owns the art.
 */
public final class BackdropArtView extends View {
    /** Source width below which the art is treated as a thumbnail, not key art. */
    private static final int FULLBLEED_MIN_WIDTH = 1600;
    /** Bounds for a bounded thumbnail, as a share of the view. */
    private static final float BOX_W = 0.58f;
    private static final float BOX_H = 0.70f;
    /** A thumbnail never shows larger than this times its own pixels. */
    private static final float MAX_UPSCALE = 2.2f;
    /** Feathered share of each edge on a bounded thumbnail. */
    private static final float FEATHER_X = 0.24f;
    private static final float FEATHER_Y = 0.30f;

    private Bitmap art;
    private Bitmap wash;
    private BitmapDrawable artDrawable;
    private boolean fullBleed;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    public BackdropArtView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** New art: the tonal wash is derived and, for a thumbnail, its edges feathered - once, not per frame. */
    void setArt(Bitmap b) {
        fullBleed = b != null && b.getWidth() >= FULLBLEED_MIN_WIDTH;
        wash = b == null ? null : HeroArt.from(new BitmapDrawable(getResources(), b));
        art = b == null ? null : fullBleed ? b : feather(b);
        artDrawable = art == null ? null : new BitmapDrawable(getResources(), art);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (wash != null) {
            src.set(0, 0, wash.getWidth(), wash.getHeight());
            dst.set(0, 0, w, h);
            canvas.drawBitmap(wash, src, dst, paint);
            // The wash is a tonal field, not a second picture: dim it to a dark gradient so
            // overlay type stays readable and the bounded art emerges from the colour, soft.
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x90000000, 0xB4000000}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        } else {
            canvas.drawColor(0xff0c1116);
        }
        if (art == null) return;
        if (fullBleed) {
            float scale = Math.max(w / (float) art.getWidth(), h / (float) art.getHeight());
            float dw = art.getWidth() * scale, dh = art.getHeight() * scale;
            dst.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f);
        } else {
            float scale = Math.min(Math.min(BOX_W * w / art.getWidth(), BOX_H * h / art.getHeight()),
                    MAX_UPSCALE);
            float dw = art.getWidth() * scale, dh = art.getHeight() * scale;
            // Anchored to the end side, riding in the clear band between the overlay type and the dock.
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float end = rtl ? 0.035f * w + dw : w - 0.035f * w;
            float cy = h * 0.40f;
            dst.set(end - dw, cy - dh / 2f, end, cy + dh / 2f);
        }
        artDrawable.setBounds(Math.round(dst.left), Math.round(dst.top),
                Math.round(dst.right), Math.round(dst.bottom));
        artDrawable.draw(canvas);
    }

    /**
     * A copy of art whose edges fade to transparent: two DST_IN gradient passes, so the wash shows
     * through where the thumbnail ends. A fixed cost in setArt, nothing per frame.
     */
    private static Bitmap feather(Bitmap b) {
        Bitmap out = b.copy(Bitmap.Config.ARGB_8888, true);
        if (out == null) return b;
        Canvas c = new Canvas(out);
        Paint mask = new Paint();
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        int w = out.getWidth(), h = out.getHeight();
        mask.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0, 0xff000000, 0xff000000, 0},
                new float[]{0, FEATHER_X, 1f - FEATHER_X, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, mask);
        mask.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0, 0xff000000, 0xff000000, 0},
                new float[]{0, FEATHER_Y, 1f - FEATHER_Y, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, mask);
        return out;
    }
}
