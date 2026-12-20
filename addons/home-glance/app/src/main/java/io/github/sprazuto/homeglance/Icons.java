package io.github.sprazuto.homeglance;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;

/**
 * The little glyphs rows point at through hero_image: an emoji drawn once onto a transparent PNG in
 * files/icons/, then served to Home through the provider's openFile at content://<authority>/img/<name>.png.
 */
final class Icons {
    private static final int SIZE = 96;

    private Icons() {
    }

    /** The content URI for {@code emoji}, drawing it first when the file is missing. */
    static String uri(Context ctx, String name, String emoji) {
        String safe = name.replaceAll("[^A-Za-z0-9_-]", "");
        if (safe.isEmpty()) return "";
        File file = new File(new File(ctx.getFilesDir(), "icons"), safe + ".png");
        if (!file.isFile() && !draw(file, emoji)) return "";
        return Uri.parse("content://" + GlanceProvider.AUTHORITY + "/img/" + file.getName()).toString();
    }

    private static boolean draw(File file, String emoji) {
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return false;
            Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(SIZE * 0.72f);
            Paint.FontMetrics fm = paint.getFontMetrics();
            canvas.drawText(emoji, SIZE / 2f, SIZE / 2f - (fm.ascent + fm.descent) / 2f, paint);
            try (FileOutputStream out = new FileOutputStream(file)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            bitmap.recycle();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
