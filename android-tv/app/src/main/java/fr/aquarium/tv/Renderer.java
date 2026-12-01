package fr.aquarium.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Arrays;

/**
 * Affichage de la grille sur un Canvas Android : dégradé de l'eau, lueur des lumières, caractères
 * (Renderer de render.py).
 *
 * Pour ménager la clé, chaque rangée de caractères part en un seul appel de dessin : la couleur de
 * chaque case vient d'une petite image (un pixel par case) posée sur le texte comme un pochoir, et
 * c'est la carte graphique qui colorie. 37 appels par image au lieu de plusieurs centaines.
 */
final class Renderer {
    final int targetCols;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint solo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint bg = new Paint();
    private final Paint fill = new Paint();
    private final Paint halo = new Paint(Paint.FILTER_BITMAP_FLAG);
    float cw, chh, ox, oy, ascent;
    int cols, rows, width, height;
    private Bitmap lightmap, colormap;
    private int[] lmPx, cmPx;
    private char[] rowBuf;
    private int[] rowOff;
    private static final int SHIFT0 = 31;   // décalage maximal d'un caractère (pixels)
    private final RectF lmDst = new RectF();
    private int bgTop = -1, bgBot = -1;
    int calls;   // appels de dessin de texte de la dernière image

    Renderer(int targetCols) {
        this.targetCols = targetCols;
        text.setTypeface(Typeface.MONOSPACE);
        text.setFilterBitmap(false);   // couleurs nettes, case par case
        solo.setTypeface(Typeface.MONOSPACE);
        halo.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    void setup(int w, int h) {
        width = w;
        height = h;
        // Taille de police telle que ~targetCols colonnes tiennent dans la largeur
        float fs = 20;
        for (int i = 0; i < 4; i++) {
            text.setTextSize(fs);
            float m = text.measureText("M");
            fs = Math.max(8, fs * ((float) w / targetCols) / m);
        }
        text.setTextSize(fs);
        solo.setTextSize(fs);
        cw = text.measureText("MMMMMMMMMM") / 10f;
        Paint.FontMetrics fm = text.getFontMetrics();
        chh = fm.descent - fm.ascent;
        ascent = -fm.ascent;
        cols = (int) (w / cw);
        rows = (int) (h / chh);
        ox = (w - cols * cw) / 2;
        oy = (h - rows * chh) / 2;
        if (lightmap != null) lightmap.recycle();
        if (colormap != null) colormap.recycle();
        lightmap = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888);
        colormap = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888);
        lmPx = new int[cols * rows];
        cmPx = new int[cols * rows];
        rowBuf = new char[cols];
        rowOff = new int[cols];
        lmDst.set(ox, oy, ox + cols * cw, oy + rows * chh);
        BitmapShader sh = new BitmapShader(colormap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(cw, chh);
        m.postTranslate(ox, oy);
        sh.setLocalMatrix(m);
        text.setShader(sh);
        bgTop = bgBot = -1;
    }

    float aspect() {
        return chh / cw;
    }

    void draw(Canvas c, Grid g, int top, int bot, int coverRows, int coverColor) {
        if (top != bgTop || bot != bgBot) {
            bg.setShader(new LinearGradient(0, 0, 0, height, 0xff000000 | top, 0xff000000 | bot,
                    Shader.TileMode.CLAMP));
            bgTop = top;
            bgBot = bot;
        }
        c.drawRect(0, 0, width, height, bg);
        if (g.hcount > 0) drawHalo(c, g);
        if (coverRows > 0) {
            fill.setColor(0xff000000 | coverColor);
            c.drawRect(0, 0, width, oy + coverRows * chh, fill);
        }
        drawText(c, g);
    }

    /** Lueur douce dans l'eau autour des lumières : un pixel par case, agrandi en douceur et ajouté. */
    private void drawHalo(Canvas c, Grid g) {
        Arrays.fill(lmPx, 0xff000000);
        for (int j = 0; j < g.hcount; j++) {
            int i = g.hidx[j];
            int r = Math.min(255, (int) (g.hr[i] * Grid.HALO));
            int gg = Math.min(255, (int) (g.hg[i] * Grid.HALO));
            int b = Math.min(255, (int) (g.hb[i] * Grid.HALO));
            lmPx[i] = 0xff000000 | (r << 16) | (gg << 8) | b;
        }
        lightmap.setPixels(lmPx, 0, g.cols, 0, 0, g.cols, g.rows);
        c.drawBitmap(lightmap, null, lmDst, halo);
    }

    private void drawText(Canvas c, Grid g) {
        char[] ch = g.ch;
        int[] col = g.col;
        int n = g.cols;
        calls = 0;
        // 1. la carte des couleurs ; une case vide prend la couleur de sa voisine, pour que le bord
        //    lissé d'un caractère qui déborde un peu garde sa couleur
        for (int row = 0; row < g.rows; row++) {
            int base = row * n;
            int prev = 0xff000000;
            for (int x = 0; x < n; x++) {
                int i = base + x;
                if (ch[i] != ' ' && col[i] >= 0) prev = 0xff000000 | col[i];
                cmPx[i] = prev;
            }
            prev = -1;
            for (int x = n - 1; x >= 0; x--) {   // les vides de début de rangée : celle de droite
                int i = base + x;
                if (ch[i] != ' ' && col[i] >= 0) {
                    prev = 0xff000000 | col[i];
                } else if (prev != -1 && (x == 0 || ch[i - 1] == ' ')) {
                    cmPx[i] = prev;
                }
            }
        }
        colormap.setPixels(cmPx, 0, n, 0, 0, n, g.rows);
        // 2. une rangée = un appel (les caractères hors de la police sont dessinés à part) ; avec le
        //    dandinement, un appel par décalage (en pixels) présent dans la rangée : le canevas est
        //    décalé, et la carte des couleurs avec lui
        boolean wig = g.anyDy;
        float[] dy = g.dy;
        for (int row = 0; row < g.rows; row++) {
            int base = row * n;
            long used = 0;   // décalages présents dans la rangée (bit k : décalage k - SHIFT0)
            for (int x = 0; x < n; x++) {
                int i = base + x;
                char k = ch[i];
                int off = 0;
                if (wig && k != ' ' && dy[i] != 0f) {
                    off = Math.max(-SHIFT0, Math.min(SHIFT0, (int) Math.rint(dy[i] * chh)));
                }
                rowOff[x] = off;
                if (k >= 0x100) {
                    solo.setColor(0xff000000 | Math.max(0, col[i]));
                    c.drawText(ch, i, 1, ox + x * cw, oy + row * chh + ascent + off, solo);
                    calls++;
                    continue;
                }
                if (k != ' ') used |= 1L << (off + SHIFT0);
            }
            while (used != 0) {
                int bit = Long.numberOfTrailingZeros(used);
                used &= used - 1;
                int off = bit - SHIFT0;
                int first = -1, last = -1;
                for (int x = 0; x < n; x++) {
                    char k = ch[base + x];
                    if (k != ' ' && k < 0x100 && rowOff[x] == off) {
                        rowBuf[x] = k;
                        if (first < 0) first = x;
                        last = x;
                    } else {
                        rowBuf[x] = ' ';
                    }
                }
                if (off != 0) {
                    c.save();
                    c.translate(0, off);
                }
                c.drawText(rowBuf, first, last - first + 1, ox + first * cw, oy + row * chh + ascent, text);
                if (off != 0) c.restore();
                calls++;
            }
        }
    }
}
