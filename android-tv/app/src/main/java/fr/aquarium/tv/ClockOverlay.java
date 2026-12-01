package fr.aquarium.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * L'heure en incrustation, en haut à droite : un panneau de verre dépoli aux coins arrondis, l'heure
 * en grands chiffres fins, un trait couleur d'eau et la date en petites capitales. La nuit, elle se
 * teinte d'aqua et se fait plus discrète.
 *
 * Le panneau est peint une fois par minute dans une petite image ; chaque image de l'animation n'a
 * plus qu'à la poser (un seul appel de dessin).
 */
final class ClockOverlay {
    private static final Locale FR = Locale.FRENCH;
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", FR);
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE d MMMM", FR);

    private final Paint timeP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint dateP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accent = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();

    private int width, height;
    private float timeSize, dateSize, pad, gap, radius, margin, top;
    private Bitmap bmp;
    private long shownMinute = Long.MIN_VALUE;
    private int shownTint = -1;
    private float fade;   // 0 → 1 à l'apparition

    ClockOverlay() {
        timeP.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        dateP.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        dateP.setLetterSpacing(0.16f);
        edge.setStyle(Paint.Style.STROKE);
    }

    void setup(int w, int h) {
        width = w;
        height = h;
        timeSize = h * 0.088f;
        dateSize = h * 0.021f;
        pad = h * 0.026f;
        gap = h * 0.012f;
        radius = h * 0.028f;
        margin = w * 0.035f;
        top = h * 0.115f;   // sous la houle
        timeP.setTextSize(timeSize);
        dateP.setTextSize(dateSize);
        timeP.setShadowLayer(h * 0.010f, 0, h * 0.003f, 0x70000000);
        dateP.setShadowLayer(h * 0.006f, 0, h * 0.002f, 0x60000000);
        edge.setStrokeWidth(Math.max(1f, h / 720f));
        if (bmp != null) bmp.recycle();
        bmp = null;
        shownMinute = Long.MIN_VALUE;
    }

    /** Fait disparaître l'horloge (elle réapparaîtra en fondu). */
    void hide() {
        fade = 0f;
    }

    /**
     * @param night 0 (jour) … 1 (nuit noire) : l'horloge se teinte d'aqua et s'adoucit
     * @param dt    durée de l'image, pour le fondu d'apparition
     */
    void draw(Canvas c, double night, double dt) {
        if (width == 0) return;
        long now = System.currentTimeMillis();
        int tint = (int) Math.round(Math.max(0, Math.min(1, night)) * 8);   // 9 teintes, pas plus
        long minute = now / 60_000L;
        if (bmp == null || minute != shownMinute || tint != shownTint) {
            paint(new Date(now), tint / 8f);
            shownMinute = minute;
            shownTint = tint;
        }
        fade = Math.min(1f, fade + (float) dt / 1.5f);
        float a = fade * fade * (3 - 2 * fade);   // fondu doux
        blit.setAlpha(Math.round(255 * a * (0.95f - 0.30f * tint / 8f)));
        c.drawBitmap(bmp, width - margin - bmp.getWidth(), top, blit);
    }

    private void paint(Date d, float night) {
        String time = timeFmt.format(d);
        String date = dateFmt.format(d).toUpperCase(FR);

        // Couleurs : blanc le jour, aqua pâle la nuit
        int ink = mix(0xFFFFFF, 0xB8F0FF, night);
        timeP.setColor(0xFF000000 | ink);
        dateP.setColor(0xD0000000 | mix(0xE6EEF5, 0x9FD8E8, night));

        Paint.FontMetrics tm = timeP.getFontMetrics();
        Paint.FontMetrics dm = dateP.getFontMetrics();
        // Chiffres : du haut des chiffres (≈ cap height) à la ligne de base
        float capT = timeSize * 0.72f;
        float tw = timeP.measureText(time);
        float dw = dateP.measureText(date);
        float inner = Math.max(tw, dw);
        float barH = Math.max(2f, height / 540f);
        float w = inner + 2.4f * pad;
        float h = pad + capT + gap * 1.5f + barH + gap * 1.5f + (dm.descent - dm.ascent) * 0.8f + pad;
        int bw = (int) Math.ceil(w + 2 * pad), bh = (int) Math.ceil(h + 2 * pad);   // marge pour les ombres

        if (bmp == null || bmp.getWidth() != bw || bmp.getHeight() != bh) {
            if (bmp != null) bmp.recycle();
            bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        }
        bmp.eraseColor(0);
        Canvas c = new Canvas(bmp);
        float x0 = pad, y0 = pad;
        r.set(x0, y0, x0 + w, y0 + h);

        // Verre dépoli : un voile clair qui s'efface vers le bas, sur un fond sombre très léger
        glass.setShader(null);
        glass.setColor(0x33000814);
        c.drawRoundRect(r, radius, radius, glass);
        int veil = mix(0xFFFFFF, 0x9FE6FF, night);
        glass.setShader(new LinearGradient(0, y0, 0, y0 + h,
                0x30000000 | veil, 0x08000000 | veil, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, radius, radius, glass);
        // Liseré : plus vif en haut, comme un reflet
        edge.setShader(new LinearGradient(0, y0, 0, y0 + h,
                0x70000000 | veil, 0x18000000 | veil, Shader.TileMode.CLAMP));
        float e = edge.getStrokeWidth() / 2;
        r.inset(e, e);
        c.drawRoundRect(r, radius - e, radius - e, edge);

        // L'heure
        float cx = x0 + w / 2;
        float base = y0 + pad + capT;
        c.drawText(time, cx - tw / 2, base, timeP);

        // Trait couleur d'eau, qui s'efface sur les bords
        float by = base + gap * 1.5f;
        float half = Math.max(tw, dw) * 0.32f;
        int aqua = mix(0x5FD3F0, 0x3FE0D0, night);
        accent.setShader(new LinearGradient(cx - half, 0, cx + half, 0,
                new int[]{aqua, 0xE0000000 | aqua, aqua},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        r.set(cx - half, by, cx + half, by + barH);
        c.drawRoundRect(r, barH / 2, barH / 2, accent);

        // La date
        float dBase = by + barH + gap * 1.5f - dm.ascent * 0.8f;
        c.drawText(date, cx - dw / 2, dBase, dateP);
    }

    private static int mix(int a, int b, float f) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return (Math.round(ar + (br - ar) * f) << 16) | (Math.round(ag + (bg - ag) * f) << 8)
                | Math.round(ab + (bb - ab) * f);
    }
}
