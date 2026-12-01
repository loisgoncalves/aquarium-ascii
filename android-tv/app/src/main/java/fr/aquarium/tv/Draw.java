package fr.aquarium.tv;

/** Dessin d'un sprite dans la grille (draw_sprite). */
final class Draw {
    private Draw() {
    }

    interface ColorOf {
        /** Couleur de base d'un caractère (ou de sa lettre dans la carte de couleurs). */
        int of(char key, int row);
    }

    static void sprite(Grid g, Env env, String[] lines, int x0, int y0, ColorOf colorOf) {
        sprite(g, env, lines, x0, y0, colorOf, 1.0, 0.0, null, null);
    }

    static void sprite(Grid g, Env env, String[] lines, int x0, int y0, ColorOf colorOf, double dim,
                       double glow) {
        sprite(g, env, lines, x0, y0, colorOf, dim, glow, null, null);
    }

    /**
     * Dessine un sprite ; les espaces intérieurs masquent ce qui est derrière. glow (0..1) rend
     * lumineux tous les caractères, ou seulement ceux de glowChars. Avec une carte de couleurs
     * (cmap, mêmes dimensions que le dessin), colorOf reçoit la lettre de la carte au lieu du
     * caractère.
     */
    static void sprite(Grid g, Env env, String[] lines, int x0, int y0, ColorOf colorOf, double dim,
                       double glow, String glowChars, String[] cmap) {
        for (int dy = 0; dy < lines.length; dy++) {
            String s = lines[dy];
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == ' ') end--;
            int first = 0;
            while (first < end && s.charAt(first) == ' ') first++;
            int y = y0 + dy;
            String m = cmap != null ? cmap[dy] : null;
            for (int dx = first; dx < end; dx++) {
                char c = s.charAt(dx);
                if (c == ' ') {
                    g.block(x0 + dx, y);
                    continue;
                }
                int base = colorOf.of(m != null ? m.charAt(dx) : c, dy);
                if (glow > 0 && (glowChars == null || glowChars.indexOf(c) >= 0)) {
                    g.put(x0 + dx, y, c, env.glowShade(base, glow, dim));
                } else {
                    g.put(x0 + dx, y, c, env.shade(base, dim));
                }
            }
        }
    }

    // Dandinement : une petite onde parcourt le corps du poisson, de la tête vers la queue
    // (chaque colonne du dessin monte et descend d'un peu moins d'un quart de ligne),
    // et la nage pulse légèrement, comme des coups de nageoire (entities.py).
    static boolean WIGGLE = true;
    static final double WIGGLE_AMP = 0.18;      // en fraction de ligne
    static final double WIGGLE_SPEED = 5.6;     // radians par seconde
    static final double WIGGLE_SPACING = 0.85;  // déphasage d'une colonne à la suivante
    static final double SURGE = 0.18;           // la vitesse varie de ±18 %
    static final double SURGE_RATE = 3.2;

    static void wiggle(Grid g, String[] lines, int x0, int y0, int face, double t, double phase) {
        wiggle(g, lines, x0, y0, face, t, phase, WIGGLE_AMP);
    }

    /** Décale chaque colonne déjà dessinée du sprite selon l'onde. */
    static void wiggle(Grid g, String[] lines, int x0, int y0, int face, double t, double phase,
                       double amp) {
        if (!WIGGLE) return;
        int w = 0;
        for (String l : lines) w = Math.max(w, l.length());
        double base = t * WIGGLE_SPEED + phase;
        for (int c = 0; c < w; c++) {
            int k = face > 0 ? c : w - 1 - c;   // l'onde file vers la queue
            double off = amp * Math.sin(base + k * WIGGLE_SPACING);
            for (int r = 0; r < lines.length; r++) {
                String line = lines[r];
                if (c < line.length() && line.charAt(c) != ' ') g.shift(x0 + c, y0 + r, off);
            }
        }
    }
}
