package fr.aquarium.tv;

import java.util.Locale;

import static fr.aquarium.tv.Col.rgb;

/**
 * L'aquarium sans l'affichage (main.py) : animation de démarrage, scène, ambiance, petits messages et
 * touches de la télécommande. Le rendu Android est dans Renderer.
 */
final class Aquarium {
    static final double BOOT_TYPE = 2.6;   // durée de l'écriture du texte de démarrage (s)
    static final double BOOT_FILL = 1.6;   // durée du remplissage de l'aquarium (s)
    static final int TERM_BG = rgb(3, 6, 10);

    final Env env = new Env();
    final boolean saver;
    final Long seed;
    Grid grid;
    Scene scene;
    /** L'heure en incrustation (Gauche / Droite pour l'afficher ou la masquer). */
    boolean clock = true;
    private String toast;
    private double toastT;
    double bootT = 0.0;
    private String[][] bootLines;

    // Résultat de frame() pour le rendu
    int bgTop, bgBot, cover;

    Aquarium(boolean saver, Long seed) {
        this.saver = saver;
        this.seed = seed;
    }

    boolean bootDone() {
        return bootT >= BOOT_TYPE + BOOT_FILL;
    }

    void skipBoot() {
        bootT = BOOT_TYPE + BOOT_FILL;
    }

    void build(int cols, int rows, double aspect) {
        grid = new Grid(cols, rows, aspect);
        scene = new Scene(cols, rows, seed);
        Scene s = scene;
        s.glow = env.glow();
        double h = Phys.pymod(env.hour(), 24);
        bootLines = new String[][]{
                {"AQUA-OS 2.0  --  terminal aquatique", null},
                {"", null},
                {"Initialisation de l'affichage", cols + "x" + rows},
                {"Génération du sable", s.sandX.length + " grains"},
                {"Plantation des algues", String.valueOf(s.seaweeds.size())},
                {"Mise à l'eau des poissons", String.valueOf(s.fish.size())},
                {"Réglage de l'ambiance", String.format(Locale.ROOT, "%s %02d:%02d", env.label(),
                        (int) h, (int) (h % 1 * 60))},
                {"Remplissage de l'aquarium", "%"},
                {"", null},
                {saver ? "" : "OK : nourrir    Haut/Bas : ambiance    Gauche/Droite : horloge    Retour : quitter", null},
        };
    }

    void say(String text) {
        toast = text;
        toastT = 2.5;
    }

    // --- touches ------------------------------------------------------------------
    /** OK : c'est l'heure du repas. */
    void feed() {
        if (!bootDone()) {
            skipBoot();
            return;
        }
        scene.trigger(Scene.REPAS, false);
        say("C'EST L'HEURE DU REPAS !");
    }

    /** Haut / Bas : ambiance suivante ou précédente. */
    void cycleMode(int step) {
        if (!bootDone()) {
            skipBoot();
            return;
        }
        int mode = env.cycle(step);
        say("AMBIANCE : " + (mode == 0 ? "AUTO (heure réelle)"
                : Env.MODES[mode].toUpperCase(Locale.FRENCH)));
    }

    /** Gauche / Droite : affiche ou masque l'heure. Renvoie false pendant le démarrage. */
    boolean toggleClock() {
        if (!bootDone()) {
            skipBoot();
            return false;
        }
        clock = !clock;
        say("HORLOGE : " + (clock ? "OUI" : "NON"));
        return true;
    }

    // --- dessin ---------------------------------------------------------------------
    private void drawBoot(Grid g, double fill, int maxRow) {
        double t = bootT;
        int x0 = 3, y0 = 2;
        int cursorY = y0;
        for (int i = 0; i < bootLines.length; i++) {
            String label = bootLines[i][0], value = bootLines[i][1];
            double start = i * 0.22;
            int y = y0 + i;
            if (t < start || (maxRow >= 0 && y >= maxRow)) break;
            cursorY = y + 1;
            if (value == null) {
                int n = Math.max(0, Math.min(label.length(), (int) ((t - start) * 90)));
                g.text(x0, y, label.substring(0, n), i == 0 ? rgb(120, 255, 160) : rgb(150, 160, 170));
                continue;
            }
            boolean done = t - start > 0.18;
            g.text(x0, y, done ? "[ OK ]" : "[ .. ]", done ? rgb(90, 255, 140) : rgb(210, 210, 120));
            StringBuilder dots = new StringBuilder();
            for (int k = 0, n = Math.max(2, 34 - label.length()); k < n; k++) dots.append('.');
            g.text(x0 + 7, y, label + " " + dots, rgb(190, 200, 210));
            if (done) {
                String shown = value.equals("%") ? (int) (fill * 100) + " %" : value;
                g.text(x0 + 9 + label.length() + dots.length(), y, shown, rgb(110, 220, 255));
            }
        }
        if (maxRow < 0 && ((int) (t * 3)) % 2 == 0) g.put(x0, cursorY, '_', rgb(200, 255, 210));   // curseur
    }

    /** Prépare la grille de l'image ; le fond et la zone couverte sont dans bgTop, bgBot, cover. */
    void frame() {
        Grid g = grid;
        g.clear();
        cover = 0;
        if (bootT < BOOT_TYPE) {
            drawBoot(g, 0.0, -1);
            bgTop = bgBot = TERM_BG;
            return;
        }
        scene.draw(g, env);
        if (!bootDone()) {   // l'eau monte et recouvre le texte de démarrage
            double f = (bootT - BOOT_TYPE) / BOOT_FILL;
            f = 1 - (1 - f) * (1 - f);
            cover = Math.max(0, Math.min(g.rows, Phys.pyround(g.rows * (1 - f))));
            g.blankRows(cover);
            if (cover < g.rows) {
                for (int x = 0; x < g.cols; x++) g.put(x, cover, '~', rgb(120, 190, 235));
            }
            drawBoot(g, f, cover);
        }
        if (toast != null && toastT > 0) {
            String s = " " + toast + " ";
            g.text(g.cols - s.length() - 1, 0, s, rgb(230, 235, 245));
        }
        bgTop = env.top();
        bgBot = env.bot();
    }

    void step(double dt) {
        env.update(dt);
        scene.update(dt, env);
        toastT -= dt;
        bootT += dt;
    }
}
