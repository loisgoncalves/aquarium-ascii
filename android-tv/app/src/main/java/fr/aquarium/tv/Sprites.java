package fr.aquarium.tv;

import static fr.aquarium.tv.Col.rgb;

/**
 * Dessins ASCII originaux (sprites.py). Tous sont dessinés tournés vers la droite ; la version
 * tournée vers la gauche est obtenue par miroir automatique.
 */
final class Sprites {
    private Sprites() {
    }

    private static final String MIRROR_FROM = "()<>[]{}/\\";
    private static final String MIRROR_TO = ")(><][}{\\/";

    static String ljust(String s, int w) {
        if (s.length() >= w) return s;
        StringBuilder b = new StringBuilder(w).append(s);
        while (b.length() < w) b.append(' ');
        return b.toString();
    }

    static String rstrip(String s) {
        int e = s.length();
        while (e > 0 && s.charAt(e - 1) == ' ') e--;
        return s.substring(0, e);
    }

    static int maxLen(String[] lines) {
        int w = 0;
        for (String l : lines) w = Math.max(w, l.length());
        return w;
    }

    static String[] mirror(String[] lines) {
        int w = maxLen(lines);
        String[] out = new String[lines.length];
        for (int i = 0; i < lines.length; i++) {
            String p = ljust(lines[i], w);
            StringBuilder b = new StringBuilder(w);
            for (int k = w - 1; k >= 0; k--) {
                char c = p.charAt(k);
                int m = MIRROR_FROM.indexOf(c);
                b.append(m >= 0 ? MIRROR_TO.charAt(m) : c);
            }
            out[i] = b.toString();
        }
        return out;
    }

    static String[] pad(String[] lines) {
        int w = maxLen(lines);
        String[] out = new String[lines.length];
        for (int i = 0; i < lines.length; i++) out[i] = ljust(lines[i], w);
        return out;
    }

    /** Images tournées vers la droite et vers la gauche, à largeur commune. */
    static final class Oriented {
        final String[][] right, left;
        final int w;

        Oriented(String[][] right, String[][] left, int w) {
            this.right = right;
            this.left = left;
            this.w = w;
        }
    }

    static Oriented orient(String[][] frames) {
        int w = 0;
        for (String[] f : frames) w = Math.max(w, maxLen(f));
        String[][] right = new String[frames.length][];
        String[][] left = new String[frames.length][];
        for (int i = 0; i < frames.length; i++) {
            right[i] = new String[frames[i].length];
            for (int r = 0; r < frames[i].length; r++) right[i][r] = ljust(frames[i][r], w);
            left[i] = mirror(right[i]);
        }
        return new Oriented(right, left, w);
    }

    /** Ligne de la bouche (ou du nez) : celle qui avance le plus vers l'avant. */
    static int mouthRow(String[] lines) {
        int best = 0, bestLen = -1;
        for (int i = 0; i < lines.length; i++) {
            int len = rstrip(lines[i]).length();
            if (len > bestLen) {
                best = i;
                bestLen = len;
            }
        }
        return best;
    }

    // --- Poissons -----------------------------------------------------------
    static final int[] FISH_COLORS = {
            rgb(255, 95, 90), rgb(255, 165, 60), rgb(255, 225, 80), rgb(130, 230, 110),
            rgb(80, 220, 235), rgb(95, 145, 255), rgb(200, 125, 255), rgb(255, 120, 200),
            rgb(240, 240, 240), rgb(255, 200, 150),
    };

    /** Caractères dessinés avec la couleur « accent » (contours, nageoires). */
    static final String ACCENT_CHARS = "<>/\\|_-.'`,=";
    static final String EYE_CHARS = "o@";
    static final int EYE_COLOR = rgb(250, 250, 250);

    static final class Species {
        final String[] art;
        final double vmin, vmax;
        final int weight;

        Species(String[] art, double vmin, double vmax, int weight) {
            this.art = art;
            this.vmin = vmin;
            this.vmax = vmax;
            this.weight = weight;
        }
    }

    static final Species[] FISH_SPECIES = {
            new Species(new String[]{"><>"}, 7.0, 12.0, 5),
            new Species(new String[]{"><((('>"}, 5.0, 9.0, 4),
            new Species(new String[]{">-{{{o>"}, 5.0, 8.0, 3),
            new Species(new String[]{
                    "   __",
                    "\\_/ o\\",
                    "/ \\__/",
            }, 4.0, 7.0, 3),
            new Species(new String[]{
                    "  .---.",
                    ">=(   o)",
                    "  `---'",
            }, 2.0, 4.0, 2),
            new Species(new String[]{
                    "      __",
                    "\\  .-'  '-.",
                    " >(  ((   o>",
                    "/  '-.__.-'",
            }, 3.0, 5.5, 2),
            new Species(new String[]{
                    "   _/|\\_",
                    "><(|||  o>",
                    "   `\\|/'",
            }, 3.5, 6.0, 2),
            // Baudroie des abysses : poids nul, elle ne vient que la nuit (voir la scène)
            new Species(new String[]{
                    "            __   *",
                    " |\\    .-''  ''./",
                    " | \\_.'  o    /VVV",
                    " | /  `-.___  \\^^^",
                    " |/         `-'",
            }, 1.4, 2.4, 0),
    };
    static final int ANGLER = FISH_SPECIES.length - 1;
    static final int[] SPECIES_WEIGHTS = new int[FISH_SPECIES.length];

    static {
        for (int i = 0; i < FISH_SPECIES.length; i++) SPECIES_WEIGHTS[i] = FISH_SPECIES[i].weight;
    }

    static final int ANGLER_COLOR = rgb(130, 92, 140);
    static final int ANGLER_TEETH = rgb(235, 230, 205);
    static final int LURE_COLOR = rgb(150, 255, 215);

    // --- Bancs de poissons ----------------------------------------------------
    static final String[][] SCHOOL_ARTS = {{"><>"}, {"><>"}, {">=>"}, {">)'>"}};
    static final int[] SCHOOL_COLORS = {rgb(205, 222, 238), rgb(95, 175, 255), rgb(255, 208, 95),
            rgb(120, 240, 205), rgb(255, 135, 115)};
    /** Poissons-lanternes : petits poissons lumineux, en banc, la nuit. */
    static final String[] LANTERN_ART = {"><\u00b0>"};
    static final int[] LANTERN_COLORS = {rgb(110, 230, 255), rgb(120, 255, 190), rgb(165, 175, 255)};

    // --- Visiteurs --------------------------------------------------------------
    static final String[] SHARK = {
            "              /|",
            "             / |",
            "\\.   _______/  `-------._",
            " >=-'                  o  `-.",
            "/'   `--.___________.------'",
            "           \\/",
    };
    static final int SHARK_COLOR = rgb(165, 178, 192);

    /** Tortue : deux images pour le battement des nageoires. */
    static final String[][] TURTLE_FRAMES = {
            {
                    "    ,.-''''-.,",
                    "   _/\\/\\/\\/\\/\\_   .-.",
                    "  <____________>=( o)",
                    "     /_/    \\_\\",
            },
            {
                    "    ,.-''''-.,",
                    "   _/\\/\\/\\/\\/\\_   .-.",
                    "  <____________>=( o)",
                    "     \\_\\    /_/",
            },
    };
    static final int TURTLE_SHELL = rgb(95, 160, 85);
    static final int TURTLE_PATTERN = rgb(155, 210, 110);
    static final int TURTLE_SKIN = rgb(190, 212, 145);

    static final String[] SUB = {
            "          __",
            "         |  |",
            "  _______|__|________",
            "=(   o    o    o     )>",
            "  `-----------------'",
    };
    static final int SUB_COLOR = rgb(140, 185, 178);
    static final int SUB_LIGHT = rgb(255, 232, 140);
    static final int SONAR_COLOR = rgb(110, 255, 150);

    /*
     * Plongeur. À l'horizontale il nage (deux images : battement des palmes) ; il se tient à la
     * verticale pour descendre et remonter. Les cartes de couleurs donnent la couleur de chaque
     * caractère : s combinaison, y bouteille, f palmes, m masque, l lampe.
     */
    static final String[][] DIVER_SWIM = {
            {
                    "             ___",
                    "\\   ______ _[###]_ __",
                    " >=(______(_______)(o]",
                    "/             \\_\\__=",
            },
            {
                    "             ___",
                    "    ______ _[###]_ __",
                    "=-=(______(_______)(o]",
                    "              \\_\\__=",
            },
    };
    static final String[][] DIVER_SWIM_CMAP = {
            {
                    "             yyy",
                    "f   ssssss syyyyys ss",
                    " ffssssssssssssssssmmm",
                    "f             sssssl",
            },
            {
                    "             yyy",
                    "    ssssss syyyyys ss",
                    "fffssssssssssssssssmmm",
                    "              sssssl",
            },
    };
    static final String[][] DIVER_VERT = {
            {
                    "  _",
                    " (o)",
                    "/[#]\\",
                    " | |",
                    "_/ \\_",
            },
            {
                    "  _",
                    " (o)",
                    "/[#]\\",
                    " | |",
                    "\\_ _/",
            },
    };
    private static final String[] DIVER_VERT_CMAP_ONE = {
            "  s",
            " sms",
            "syyys",
            " s s",
            "ff ff",
    };
    static final String[][] DIVER_VERT_CMAP = {DIVER_VERT_CMAP_ONE, DIVER_VERT_CMAP_ONE};

    static int diverColor(char key) {
        switch (key) {
            case 's': return rgb(125, 140, 170);
            case 'y': return rgb(255, 205, 60);
            case 'f': return rgb(255, 215, 70);
            case 'm': return rgb(140, 225, 255);
            default: return rgb(255, 250, 225);   // l : la lampe
        }
    }

    static final int LAMP_LIGHT = rgb(255, 244, 205);

    /** Méduse : ombrelle ouverte puis contractée. */
    static final String[][] JELLY_FRAMES = {
            {" .-~~~-. ", "(       )", " '-,-,-' "},
            {"  .-~-.  ", " (     ) ", "  ',','  "},
    };
    static final int[] JELLY_COLORS = {rgb(240, 140, 225), rgb(140, 215, 255), rgb(190, 160, 255),
            rgb(255, 170, 200)};

    static final String[][] CRAB_FRAMES = {
            {
                    "(\\/)    (\\/)",
                    "  \\ (oo) /",
                    "   /(__)\\",
            },
            {
                    "(\\/)    (\\/)",
                    "  \\ (oo) /",
                    "   |(__)|",
            },
    };
    static final int CRAB_COLOR = rgb(235, 95, 65);
    static final String CRAB_SNAP = "(/\\)    (/\\)";   // pinces qui claquent

    // --- Bulles de pensée ---------------------------------------------------------
    static final char HEART = '\u2665';
    static final int HEART_COLOR = rgb(255, 105, 150);

    static int markColor(char ch) {
        return ch == '?' ? rgb(255, 225, 110) : rgb(255, 95, 85);
    }

    static final int ZAP_COLOR = rgb(255, 255, 215);

    // --- Décor ---------------------------------------------------------------------
    static final String[][] ROCKS = {
            {
                    "   ___",
                    " _/   \\_",
                    "/       \\",
            },
            {
                    "  __",
                    " /  \\__",
                    "/      \\",
            },
            {
                    " _",
                    "/ \\",
            },
    };
    static final int[] ROCK_COLORS = {rgb(165, 160, 175), rgb(180, 160, 140), rgb(150, 158, 170)};

    static final String[] CHEST_CLOSED = {
            "  ______",
            " /______\\",
            " |__[]__|",
            " |______|",
    };
    static final String[] CHEST_OPEN = {
            "  ______",
            " |      |",
            " |$*$$*$|",
            " |______|",
    };
    static final int WOOD = rgb(170, 110, 60);
    static final int GOLD = rgb(255, 210, 80);

    static final String[] DIFFUSER = {"_[=]_"};
    static final int DIFFUSER_COLOR = rgb(150, 160, 170);

    /** Coraux : colorés le jour, ils luisent doucement la nuit. */
    static final String[][] CORALS = {
            {   // corail branchu
                    "  \\|/",
                    " \\\\|//",
                    "  \\|/",
                    "   |",
            },
            {   // gorgone en éventail
                    " .:*:.",
                    "(:::::)",
                    " '\\|/'",
                    "   |",
            },
            {   // corail cerveau
                    " .-~~-.",
                    "(@@@@@@)",
            },
            {   // corne de cerf
                    " Y  Y",
                    "\\|Y/|/",
                    " \\|/",
                    "  |",
            },
    };
    /** Anémone : ses tentacules ondulent (deux images). */
    static final String[][] ANEMONE_FRAMES = {
            {"\\ \\|/ /", " \\\\|//", "  (_)"},
            {"/ /|\\ \\", " //|\\\\", "  (_)"},
    };
    static final int[] CORAL_COLORS = {rgb(255, 110, 150), rgb(255, 150, 70), rgb(190, 115, 255),
            rgb(255, 215, 90), rgb(90, 225, 215)};

    static final int[] SEAWEED_COLORS = {rgb(40, 170, 80), rgb(60, 205, 105), rgb(30, 140, 95),
            rgb(95, 190, 60), rgb(70, 160, 130)};
    static final int SEAWEED_GLOW = rgb(120, 255, 175);   // algues phosphorescentes, la nuit

    static final int[] SAND_COLORS = {rgb(196, 172, 112), rgb(172, 147, 92), rgb(212, 192, 132),
            rgb(152, 127, 82)};
    static final String SAND_TOP_CHARS = ".,_.:,.";
    static final String SAND_CHARS = "#%@&:;.#%";
    static final char[] SAND_TREASURE_CHARS = {'*', '@', '*'};
    static final int[] SAND_TREASURE_COLORS = {rgb(255, 140, 60), rgb(255, 160, 190), rgb(255, 200, 80)};

    // --- Effets ----------------------------------------------------------------------
    static final int BUBBLE_COLOR = rgb(175, 220, 255);
    static final int WAVE_COLOR = rgb(120, 190, 235);
    static final int CREST_COLOR = rgb(200, 235, 255);     // crêtes et écume
    static final int SPRAY_COLOR = rgb(215, 240, 255);     // gouttes d'une éclaboussure
    static final int SHIMMER_COLOR = rgb(80, 140, 190);    // reflets qui dansent sous la surface
    static final int GLINT_COLOR = rgb(255, 248, 215);     // éclats de soleil (ou de lune)
    static final int SUN_COLOR = rgb(255, 240, 190);       // rayons de soleil dans l'eau
    static final int PLANKTON_COLOR = rgb(70, 110, 140);
    static final int GLOW_COLOR = rgb(90, 255, 220);
    static final String FOOD_CHARS = "*\u00b0";
    static final int FOOD_COLOR = rgb(235, 170, 95);
}
