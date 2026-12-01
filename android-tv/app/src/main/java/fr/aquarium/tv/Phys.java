package fr.aquarium.tv;

import java.util.List;

/**
 * Collisions : les habitants de l'aquarium ne se traversent pas (physics.py).
 *
 * Chaque créature (et chaque objet du décor) a une boîte de collision, en colonnes et en lignes,
 * qui englobe toute la place que son dessin peut prendre (ondulation comprise).
 */
final class Phys {
    static final double GAP = 1.0;       // colonnes vides minimales entre deux créatures côte à côte
    static final double STOP_GAP = 2.0;  // écart auquel on s'arrête derrière un obstacle
    static final double MV = 0.6;        // marge verticale quand on choisit un couloir de nage

    private Phys() {
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static int clampi(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static double approach(double v, double target, double step) {
        if (Math.abs(target - v) <= step) return target;
        return target > v ? v + step : v - step;
    }

    /** Arrondi qui conserve les écarts : deux boîtes disjointes restent disjointes à l'écran. */
    static int iround(double v) {
        return (int) Math.floor(v + 0.5);
    }

    /** round() de Python (arrondi au pair). */
    static int pyround(double v) {
        return (int) Math.rint(v);
    }

    /** Modulo de Python : le résultat a le signe du diviseur. */
    static double pymod(double a, double b) {
        double m = a % b;
        return m < 0 ? m + b : m;
    }

    /** Profondeur du chevauchement entre b et une boîte (0 s'il reste au moins gap colonnes). */
    static double overlap(Body b, double x0, double y0, double x1, double y1, double gap) {
        double ox = Math.min(x1, b.x1) - Math.max(x0, b.x0) + gap;
        if (ox <= 0) return 0.0;
        double oy = Math.min(y1, b.y1) - Math.max(y0, b.y0);
        return oy > 0 ? Math.min(ox, oy) : 0.0;
    }

    static double overlap(Body b, double x0, double y0, double x1, double y1) {
        return overlap(b, x0, y0, x1, y1, GAP);
    }

    /** Surface du chevauchement (marge de gap colonnes comprise). */
    static double overlapArea(Body b, double x0, double y0, double x1, double y1) {
        double ox = Math.min(x1, b.x1) - Math.max(x0, b.x0) + GAP;
        if (ox <= 0) return 0.0;
        double oy = Math.min(y1, b.y1) - Math.max(y0, b.y0);
        return oy > 0 ? ox * oy : 0.0;
    }

    /**
     * Dans combien de secondes [x0, x1), qui avance à vx, arrive à moins de gap colonnes de b.
     * 0 si c'est déjà le cas, NaN si cela n'arrive pas avant horizon.
     */
    static double contactTime(double x0, double x1, double vx, Body b, double horizon, double gap) {
        double c1 = b.x0 - x1 - gap;   // >= 0 : b est à droite
        double c2 = x0 - b.x1 - gap;   // >= 0 : b est à gauche
        if (c1 < 0 && c2 < 0) return 0.0;
        double r = b.vx - vx;
        double t;
        if (c1 >= 0) {
            t = r < -1e-6 ? c1 / -r : Double.NaN;
        } else {
            t = r > 1e-6 ? c2 / r : Double.NaN;
        }
        return !Double.isNaN(t) && t <= horizon ? t : Double.NaN;
    }

    /** Personne n'entrera dans la bande [top, bot) autour de [x0, x1) avant horizon secondes. */
    static boolean bandFree(List<Body> bodies, double x0, double x1, double vx, double top, double bot,
                            double horizon, double gap, Body skip) {
        for (int i = 0, n = bodies.size(); i < n; i++) {
            Body b = bodies.get(i);
            if (b == skip || b.y0 >= bot || top >= b.y1) continue;
            if (!Double.isNaN(contactTime(x0, x1, vx, b, horizon, gap))) return false;
        }
        return true;
    }
}
