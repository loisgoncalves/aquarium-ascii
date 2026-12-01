package fr.aquarium.tv;

import java.util.Calendar;

import static fr.aquarium.tv.Col.rgb;

/** Ambiance jour / aube / crépuscule / nuit selon l'heure locale (daynight.py). */
final class Env {
    static final String[] MODES = {"auto", "jour", "crépuscule", "nuit"};

    // bright, teinte r g b, haut r g b, bas r g b, density, speed, bubbles, glow
    // glow : intensité de la bioluminescence (plancton, méduses, hublots…)
    private static final double[] JOUR = {1.0, 1.0, 1.0, 1.0, 14, 52, 96, 2, 10, 30, 1.0, 1.0, 1.0, 0.0};
    private static final double[] AUBE = {0.8, 1.05, 0.85, 0.95, 60, 42, 82, 6, 8, 30, 0.8, 0.85, 0.7, 0.25};
    private static final double[] CREP = {0.75, 1.12, 0.8, 0.72, 72, 36, 52, 10, 6, 24, 0.7, 0.8, 0.6, 0.35};
    private static final double[] NUIT = {0.42, 0.75, 0.85, 1.15, 4, 10, 26, 0, 2, 8, 0.5, 0.55, 0.35, 1.0};

    // (heure, préréglage) : interpolation linéaire entre deux points
    private static final double[] KEY_H = {0.0, 5.5, 7.0, 8.5, 18.5, 20.0, 21.5, 24.0};
    private static final double[][] KEY_P = {NUIT, NUIT, AUBE, JOUR, JOUR, CREP, NUIT, NUIT};

    /** Heure imposée (tests), NaN pour l'heure réelle. */
    double fixedHour = Double.NaN;
    int mode = 0;
    final double[] p = JOUR.clone();
    private final double[] tgt = new double[JOUR.length];

    Env() {
        update(-1);
    }

    double hour() {
        if (!Double.isNaN(fixedHour)) return fixedHour;
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0 + c.get(Calendar.SECOND) / 3600.0;
    }

    /** Nom de l'ambiance en cours, pour l'affichage. */
    String label() {
        if (mode != 0) return MODES[mode];
        double h = Phys.pymod(hour(), 24);
        if (6 <= h && h < 8.5) return "aube";
        if (8.5 <= h && h < 18.5) return "jour";
        if (18.5 <= h && h < 21.5) return "crépuscule";
        return "nuit";
    }

    private double[] target() {
        if (mode == 1) return JOUR;
        if (mode == 2) return CREP;
        if (mode == 3) return NUIT;
        double h = Phys.pymod(hour(), 24);
        for (int i = 0; i < KEY_H.length - 1; i++) {
            double h0 = KEY_H[i], h1 = KEY_H[i + 1];
            if (h0 <= h && h <= h1) {
                double t = h1 == h0 ? 0 : (h - h0) / (h1 - h0);
                double[] a = KEY_P[i], b = KEY_P[i + 1];
                for (int k = 0; k < tgt.length; k++) tgt[k] = a[k] + (b[k] - a[k]) * t;
                return tgt;
            }
        }
        return NUIT;
    }

    /** dt < 0 : saut immédiat ; sinon fondu doux vers la cible (~2 s). */
    void update(double dt) {
        double[] g = target();
        double k = dt < 0 ? 1.0 : Math.min(1.0, dt * 0.6);
        for (int i = 0; i < p.length; i++) p[i] += (g[i] - p[i]) * k;
    }

    /** Ambiance suivante (step 1) ou précédente (step -1). */
    int cycle(int step) {
        mode = Math.floorMod(mode + step, MODES.length);
        return mode;
    }

    double density() {
        return p[10];
    }

    double speed() {
        return p[11];
    }

    double bubbles() {
        return p[12];
    }

    double glow() {
        return p[13];
    }

    int top() {
        return rgb((int) p[4], (int) p[5], (int) p[6]);
    }

    int bot() {
        return rgb((int) p[7], (int) p[8], (int) p[9]);
    }

    int shade(int c) {
        return shade(c, 1.0);
    }

    int shade(int c, double dim) {
        double b = p[0] * dim;
        return rgb(Math.min(255, (int) (Col.r(c) * p[1] * b)),
                Math.min(255, (int) (Col.g(c) * p[2] * b)),
                Math.min(255, (int) (Col.b(c) * p[3] * b)));
    }

    /** La couleur s'estompe dans l'eau (alpha=0 : invisible) au lieu de virer au noir. */
    int inWater(int c, double alpha, double frac) {
        double a = Phys.clamp(alpha, 0, 1), f = Phys.clamp(frac, 0, 1);
        double wr = p[4] + (p[7] - p[4]) * f;
        double wg = p[5] + (p[8] - p[5]) * f;
        double wb = p[6] + (p[9] - p[6]) * f;
        return rgb((int) (wr + (Col.r(c) - wr) * a), (int) (wg + (Col.g(c) - wg) * a),
                (int) (wb + (Col.b(c) - wb) * a));
    }

    /**
     * Couleur d'un objet qui émet sa propre lumière : amount=0 suit l'ambiance, amount=1 garde sa
     * pleine couleur même la nuit.
     */
    int glowShade(int c, double amount, double dim) {
        double a = Phys.clamp(amount, 0, 1);
        int base = shade(c, dim);
        return rgb(Math.min(255, (int) (Col.r(base) + (Col.r(c) * dim - Col.r(base)) * a)),
                Math.min(255, (int) (Col.g(base) + (Col.g(c) * dim - Col.g(base)) * a)),
                Math.min(255, (int) (Col.b(base) + (Col.b(c) * dim - Col.b(base)) * a)));
    }

    int glowShade(int c, double amount) {
        return glowShade(c, amount, 1.0);
    }
}
