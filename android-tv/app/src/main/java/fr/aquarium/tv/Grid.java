package fr.aquarium.tv;

import java.util.Arrays;
import java.util.HashMap;

/** Grille de caractères colorés, avec ses lumières (render.py). */
final class Grid {
    static final double HALO = 0.22;      // intensité de la lueur dans l'eau autour d'une lumière
    static final double LIT_GAIN = 1.3;   // un caractère éclairé gagne en éclat…
    static final double LIT_TINT = 0.32;  // … et prend un peu la couleur de la lumière

    final int cols, rows;
    final double aspect;   // hauteur d'une case / largeur (pour des lumières bien rondes)
    final char[] ch;
    final int[] col;       // -1 : pas de couleur
    final byte[] solid;    // intérieur d'un dessin : vide, mais opaque
    final float[] dy;      // décalage vertical d'une case (fraction de ligne) : le dandinement
    boolean anyDy;         // au moins une case décalée dans l'image en cours

    // Lumières de l'image en cours
    private int nLights;
    private int[] lx = new int[64], ly = new int[64], lcol = new int[64];
    private double[] lrad = new double[64], ls = new double[64];
    private double[] lang = new double[64], lhalf = new double[64], lsoft = new double[64];
    private boolean[] lbeam = new boolean[64];

    // Lueur de l'eau : (r, g, b) par case éclairée
    final float[] hr, hg, hb;
    private final boolean[] hset;
    final int[] hidx;
    int hcount;

    Grid(int cols, int rows, double aspect) {
        this.cols = cols;
        this.rows = rows;
        this.aspect = aspect;
        int n = cols * rows;
        ch = new char[n];
        col = new int[n];
        solid = new byte[n];
        dy = new float[n];
        hr = new float[n];
        hg = new float[n];
        hb = new float[n];
        hset = new boolean[n];
        hidx = new int[n];
        clear();
    }

    void clear() {
        Arrays.fill(ch, ' ');
        Arrays.fill(col, -1);
        Arrays.fill(solid, (byte) 0);
        if (anyDy) {
            Arrays.fill(dy, 0f);
            anyDy = false;
        }
        nLights = 0;
        for (int i = 0; i < hcount; i++) hset[hidx[i]] = false;
        hcount = 0;
    }

    /** Source de lumière en (x, y) : elle éclaire les caractères autour et donne une lueur à l'eau. */
    void light(double x, double y, double radius, int color, double strength) {
        add(x, y, radius, color, strength, false, 0, 0, 0);
    }

    /** Faisceau de longueur radius : direction angle (radians), demi-ouverture half, douceur soft. */
    void beam(double x, double y, double radius, int color, double strength, double angle, double half,
              double soft) {
        add(x, y, radius, color, strength, true, angle, half, soft);
    }

    private void add(double x, double y, double radius, int color, double strength, boolean beam,
                     double angle, double half, double soft) {
        if (strength <= 0.02) return;
        if (nLights == lx.length) {
            int n = nLights * 2;
            lx = Arrays.copyOf(lx, n);
            ly = Arrays.copyOf(ly, n);
            lcol = Arrays.copyOf(lcol, n);
            lrad = Arrays.copyOf(lrad, n);
            ls = Arrays.copyOf(ls, n);
            lang = Arrays.copyOf(lang, n);
            lhalf = Arrays.copyOf(lhalf, n);
            lsoft = Arrays.copyOf(lsoft, n);
            lbeam = Arrays.copyOf(lbeam, n);
        }
        int i = nLights++;
        lx[i] = Phys.pyround(x);
        ly[i] = Phys.pyround(y);
        lrad[i] = radius;
        lcol[i] = color;
        ls[i] = strength;
        lbeam[i] = beam;
        lang[i] = angle;
        lhalf[i] = half;
        lsoft[i] = soft;
    }

    /** Éclaire les caractères proches des lumières et prépare la lueur de l'eau. */
    void applyLights() {
        if (nLights == 0) return;
        for (int l = 0; l < nLights; l++) {
            Kernel k = lbeam[l] ? Kernel.beam(lrad[l], lang[l], lhalf[l], aspect, lsoft[l])
                    : Kernel.point(lrad[l], aspect);
            float lr = Col.r(lcol[l]), lg = Col.g(lcol[l]), lb = Col.b(lcol[l]);
            double s = ls[l];
            int cx = lx[l], cy = ly[l];
            for (int j = 0; j < k.n; j++) {
                int x = cx + k.dx[j], y = cy + k.dy[j];
                if (x < 0 || x >= cols || y < 0 || y >= rows) continue;
                float f = (float) (s * k.w[j]);
                int i = y * cols + x;
                if (!hset[i]) {
                    hset[i] = true;
                    hidx[hcount++] = i;
                    hr[i] = lr * f;
                    hg[i] = lg * f;
                    hb[i] = lb * f;
                } else {
                    hr[i] += lr * f;
                    hg[i] += lg * f;
                    hb[i] += lb * f;
                }
            }
        }
        for (int j = 0; j < hcount; j++) {
            int i = hidx[j];
            int c = col[i];
            if (c < 0 || ch[i] == ' ') continue;
            int r = Col.r(c), g = Col.g(c), b = Col.b(c);
            col[i] = Col.rgb(
                    Math.min(255, (int) (r + r * hr[i] * (LIT_GAIN / 255) + hr[i] * LIT_TINT)),
                    Math.min(255, (int) (g + g * hg[i] * (LIT_GAIN / 255) + hg[i] * LIT_TINT)),
                    Math.min(255, (int) (b + b * hb[i] * (LIT_GAIN / 255) + hb[i] * LIT_TINT)));
        }
    }

    void put(int x, int y, char c, int color) {
        if (x >= 0 && x < cols && y >= 0 && y < rows) {
            int i = y * cols + x;
            ch[i] = c;
            col[i] = color;
            if (anyDy) dy[i] = 0f;
        }
    }

    /** Case vide à l'intérieur d'un dessin : elle cache ce qui est derrière. */
    void block(int x, int y) {
        if (x >= 0 && x < cols && y >= 0 && y < rows) {
            int i = y * cols + x;
            ch[i] = ' ';
            col[i] = -1;
            solid[i] = 1;
            if (anyDy) dy[i] = 0f;
        }
    }

    /** Décale à l'affichage le caractère de la case (x, y) de frac ligne vers le bas. */
    void shift(int x, int y, double frac) {
        if (x >= 0 && x < cols && y >= 0 && y < rows) {
            int i = y * cols + x;
            if (ch[i] != ' ') {
                dy[i] = (float) frac;
                anyDy = true;
            }
        }
    }

    /** Case visible, vide, et hors de tout dessin ? */
    boolean free(int x, int y) {
        if (x >= 0 && x < cols && y >= 0 && y < rows) {
            int i = y * cols + x;
            return ch[i] == ' ' && solid[i] == 0;
        }
        return false;
    }

    /** Caractère affiché en (x, y) (une espace hors de l'écran). */
    char charAt(int x, int y) {
        if (x >= 0 && x < cols && y >= 0 && y < rows) return ch[y * cols + x];
        return ' ';
    }

    void text(int x, int y, String s, int color) {
        for (int i = 0; i < s.length(); i++) put(x + i, y, s.charAt(i), color);
    }

    /** Efface les n premières lignes. */
    void blankRows(int n) {
        int k = Math.max(0, Math.min(n, rows)) * cols;
        Arrays.fill(ch, 0, k, ' ');
        Arrays.fill(col, 0, k, -1);
        Arrays.fill(solid, 0, k, (byte) 0);
    }

    /** Cases éclairées par une lumière : (dx, dy, intensité 0..1). */
    static final class Kernel {
        int n;
        int[] dx = new int[64], dy = new int[64];
        float[] w = new float[64];

        private void add(int x, int y, double weight) {
            if (n == dx.length) {
                dx = Arrays.copyOf(dx, n * 2);
                dy = Arrays.copyOf(dy, n * 2);
                w = Arrays.copyOf(w, n * 2);
            }
            dx[n] = x;
            dy[n] = y;
            w[n] = (float) weight;
            n++;
        }

        private static final HashMap<Long, Kernel> CACHE = new HashMap<>();

        /** Lumière ponctuelle. */
        static Kernel point(double radius, double aspect) {
            double r = Math.rint(radius * 2) / 2;
            double a = Math.rint(aspect * 10) / 10;
            long key = (1L << 60) | ((long) (r * 2) << 16) | (long) (a * 10);
            Kernel k = CACHE.get(key);
            if (k == null) {
                k = new Kernel();
                int ry = (int) (r / a) + 1, rx = (int) r + 1;
                for (int y = -ry; y <= ry; y++) {
                    for (int x = -rx; x <= rx; x++) {
                        double d = Math.hypot(x, y * a) / r;
                        if (d < 1) k.add(x, y, (1 - d) * (1 - d));
                    }
                }
                store(key, k);
            }
            return k;
        }

        /**
         * Faisceau (lampe, projecteur, rayon de soleil). angle : direction en radians (0 = vers la
         * droite, pi/2 = vers le bas). soft : le faisceau naît en douceur sur cette distance.
         */
        static Kernel beam(double length, double angle, double half, double aspect, double soft) {
            int len = Phys.pyround(length);
            int ai = Phys.pyround(angle / 0.04);
            int hi = Phys.pyround(half * 100);
            int as = Phys.pyround(aspect * 10);
            int so = Phys.pyround(soft);
            long key = ((long) len << 40) | ((long) (ai + 1024) << 28) | ((long) hi << 16)
                    | ((long) as << 8) | so;
            Kernel k = CACHE.get(key);
            if (k == null) {
                k = new Kernel();
                double a = as / 10.0, ang = ai * 0.04;
                double ca = Math.cos(ang), sa = Math.sin(ang);
                int ry = (int) (len / a) + 1;
                for (int y = -ry; y <= ry; y++) {
                    for (int x = -len; x <= len; x++) {
                        double px = x, py = y * a;
                        double dist = Math.hypot(px, py);
                        if (dist > len) continue;
                        double w;
                        if (dist < 1.3 && so == 0) {
                            w = 1.0;
                        } else if (dist == 0) {
                            continue;
                        } else {
                            double off = Math.acos(Math.max(-1.0, Math.min(1.0, (px * ca + py * sa) / dist)));
                            if (off >= half) continue;
                            w = Math.pow(1 - dist / len, 1.3) * (1 - (off / half) * (off / half));
                            if (so > 0 && dist < so) {
                                double u = dist / so;
                                w *= u * u * (3 - 2 * u);
                            }
                        }
                        if (w > 0.02) k.add(x, y, w);
                    }
                }
                store(key, k);
            }
            return k;
        }

        private static void store(long key, Kernel k) {
            if (CACHE.size() > 400) CACHE.clear();
            CACHE.put(key, k);
        }
    }
}
