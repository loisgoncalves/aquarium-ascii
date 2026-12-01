package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.List;

import static fr.aquarium.tv.Phys.GAP;
import static fr.aquarium.tv.Phys.MV;
import static fr.aquarium.tv.Phys.STOP_GAP;
import static fr.aquarium.tv.Phys.approach;
import static fr.aquarium.tv.Phys.bandFree;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.contactTime;
import static fr.aquarium.tv.Phys.overlap;
import static fr.aquarium.tv.Phys.overlapArea;

/**
 * Pilotage commun aux poissons, méduses et grands visiteurs.
 * x, y0 (haut du couloir), w, topOff / botOff (bande occupée autour de y0),
 * lo / hi (limites de y0), yTarget, vx et hitbox.
 */
abstract class Swimmer extends Ent {
    double x, y0, topOff, botOff, lo, hi, yTarget, vx, vy;
    int w;
    int dir;
    boolean hurry;   // changement de couloir pressé (pour contourner un obstacle)

    /** Bulle de pensée : « ? » ou « ! » (0 : aucune), et son temps restant. */
    char markCh;
    double markT;

    /** Obstacle trouvé par le dernier cruise() (null s'il n'y en avait pas). */
    Body cruiseHit;

    abstract boolean gone(int cols);

    int[] markPos(double t) {
        return new int[]{Phys.iround(x), Phys.iround(y0) - 1};
    }

    void setMark(char ch, double duration) {
        markCh = ch;
        markT = duration;
    }

    void tickMark(double dt) {
        if (markCh != 0) {
            markT -= dt;
            if (markT <= 0) markCh = 0;
        }
    }

    double[] bounds() {
        return new double[]{x, y0 + topOff, x + w, y0 + botOff};
    }

    void refresh() {
        Body b = hitbox;
        b.x0 = x;
        b.y0 = y0 + topOff;
        b.x1 = x + w;
        b.y1 = y0 + botOff;
        b.vx = vx;
    }

    /** Les autres corps à moins de reach colonnes. */
    List<Body> around(List<Body> bodies, double reach) {
        double x0 = x - reach, x1 = x + w + reach;
        Body me = hitbox;
        List<Body> out = new ArrayList<>();
        for (int i = 0, n = bodies.size(); i < n; i++) {
            Body b = bodies.get(i);
            if (b != me && b.x0 < x1 && x0 < b.x1) out.add(b);
        }
        return out;
    }

    /** Premier obstacle rencontré en continuant tout droit dans la bande actuelle. */
    Body firstContact(List<Body> bodies, double vx, double horizon) {
        double top = y0 + topOff, bot = y0 + botOff;
        double mid = x + w * 0.5;
        Body best = null;
        double bestT = horizon;
        for (int i = 0, n = bodies.size(); i < n; i++) {
            Body b = bodies.get(i);
            if (b.y0 >= bot || top >= b.y1) continue;
            if (Math.abs(vx) > 0.2 && (b.cx() - mid) * vx < 0 && !b.pushy) {
                continue;  // derrière nous : c'est à lui de faire attention
            }
            double t = contactTime(x, x + w, vx, b, horizon, GAP);
            if (!Double.isNaN(t) && t <= bestT) {
                best = b;
                bestT = t;
            }
        }
        return best;
    }

    /** Vitesse à ne pas dépasser pour s'arrêter à STOP_GAP de b, ou rester derrière lui. */
    double brake(Body b, double vx) {
        if (b.cx() >= x + w * 0.5) {
            double room = b.x0 - (x + w) - STOP_GAP;
            return Math.min(vx, b.vx + Math.max(0.0, room) * 1.5);
        }
        double room = x - b.x1 - STOP_GAP;
        return Math.max(vx, b.vx - Math.max(0.0, room) * 1.5);
    }

    /** Couloir libre le plus proche pour passer au-dessus ou au-dessous de b (NaN si aucun). */
    double pickLane(Body b, List<Body> bodies, double vx, double horizon, double vy, double prefer) {
        double up = b.y0 - MV - botOff - 0.01;
        double down = b.y1 + MV - topOff + 0.01;
        final double ref = Double.isNaN(prefer) ? y0 : prefer;
        final double cur = y0;
        List<Double> cands = new ArrayList<>(10);
        for (double k : new double[]{0.0, 1.5, 3.0, 5.0, 8.0}) {
            for (double y : new double[]{up - k, down + k}) {
                if (lo <= y && y <= hi) cands.add(y);
            }
        }
        cands.sort((a, c) -> Double.compare(Math.abs(a - cur) + 0.5 * Math.abs(a - ref),
                Math.abs(c - cur) + 0.5 * Math.abs(c - ref)));
        double x0 = x, x1 = x + w;
        double top0 = y0 + topOff, bot0 = y0 + botOff;
        for (double y : cands) {
            double top = y + topOff, bot = y + botOff;
            if (!bandFree(bodies, x0, x1, vx, top - MV, bot + MV, horizon, 1.5, null)) continue;
            // le trajet vertical doit être dégagé (l'obstacle contourné mis à part)
            double sTop = y < y0 ? top : bot0;
            double sBot = y < y0 ? top0 : bot;
            if (sTop < sBot && !bandFree(bodies, x0, x1, vx, sTop, sBot,
                    Math.abs(y - y0) / vy + 0.3, GAP, b)) {
                continue;
            }
            return y;
        }
        return Double.NaN;
    }

    /**
     * Nage droit devant : freine derrière ce qui barre le couloir et, si possible, en change pour
     * le contourner. Renvoie la vitesse permise ; l'obstacle est dans cruiseHit.
     */
    double cruise(List<Body> bodies, double vx, double horizon, double vyFast) {
        Body b = firstContact(bodies, vx, horizon);
        cruiseHit = b;
        if (b == null) return vx;
        double y = yTarget;
        if (Math.abs(y - y0) < 0.05 || !bandFree(bodies, x, x + w, vx,
                y + topOff - MV, y + botOff + MV, horizon, 1.5, null)) {
            y = pickLane(b, bodies, vx, horizon, vyFast, Double.NaN);
            if (!Double.isNaN(y)) {
                yTarget = y;
                hurry = true;
            }
        }
        return brake(b, vx);
    }

    /** Chevauchement total avec bodies si l'on était en (px, py). */
    double penetration(double px, double py, List<Body> bodies) {
        double top = py + topOff, bot = py + botOff;
        double sum = 0;
        for (int i = 0, n = bodies.size(); i < n; i++) {
            sum += overlapArea(bodies.get(i), px, top, px + w, bot);
        }
        return sum;
    }

    /**
     * Se déplace vers (nx, ny) sans entrer dans une autre boîte : si le chemin est pris, glisse le
     * long de l'obstacle. Renvoie 1 s'il a bougé en x, 2 en y (3 les deux, 0 rien).
     */
    int moveTo(double nx, double ny, List<Body> bodies) {
        ny = clamp(ny, lo, hi);
        double cx = x, cy = y0;
        double p0 = penetration(cx, cy, bodies);
        double[][] tries = {{nx, ny}, {nx, cy}, {cx, ny}};
        for (double[] p : tries) {
            double px = p[0], py = p[1];
            if ((px != cx || py != cy) && penetration(px, py, bodies) <= p0 + 1e-9) {
                x = px;
                y0 = py;
                return (px != cx ? 1 : 0) | (py != cy ? 2 : 0);
            }
        }
        return 0;
    }

    /** Va en (nx, ny) sans s'enfoncer davantage dans aucun des groupes de corps. */
    @SafeVarargs
    final boolean nudge(double nx, double ny, List<Body>... groups) {
        ny = clamp(ny, lo, hi);
        for (List<Body> g : groups) {
            if (penetration(nx, ny, g) > penetration(x, y0, g) + 1e-9) return false;
        }
        x = nx;
        y0 = ny;
        return true;
    }

    /**
     * Si une boîte nous chevauche (un grand visiteur ou une méduse nous a rattrapés), on en sort par
     * la sortie la plus proche qui mène à une place libre. Renvoie true si c'était le cas.
     */
    boolean unstick(List<Body> bodies, double dt, double speed) {
        double[] bd = bounds();
        double x0 = bd[0], by0 = bd[1], x1 = bd[2], by1 = bd[3];
        Body worst = null;
        double depth = 0.0;
        for (int i = 0, n = bodies.size(); i < n; i++) {
            Body b = bodies.get(i);
            double d = overlap(b, x0, by0, x1, by1, GAP);
            if (d > depth) {
                worst = b;
                depth = d;
            }
        }
        if (worst == null) return false;
        Body b = worst;
        // (coût, x, y) : une ligne est environ deux fois plus haute qu'une colonne n'est large
        double[][] all = {
                {(x1 + GAP - b.x0) * 0.5, b.x0 - GAP - w - 0.01, y0},
                {(b.x1 + GAP - x0) * 0.5, b.x1 + GAP + 0.01, y0},
                {by1 - b.y0, x, b.y0 - botOff - 0.01},
                {b.y1 - by0, x, b.y1 - topOff + 0.01},
        };
        List<double[]> exits = new ArrayList<>(4);
        for (double[] e : all) {
            if (lo <= e[2] && e[2] <= hi) {
                // e[3] : 1 si la place visée est déjà prise
                exits.add(new double[]{e[0], e[1], e[2], penetration(e[1], e[2], bodies) > 0 ? 1 : 0});
            }
        }
        exits.sort((p, q) -> p[3] != q[3] ? Double.compare(p[3], q[3]) : Double.compare(p[0], q[0]));
        double step = speed * dt;
        for (double[] e : exits) {
            int moved = moveTo(approach(x, e[1], 2 * step), approach(y0, e[2], step), bodies);
            if (moved != 0) {
                if ((moved & 2) != 0) yTarget = y0;
                break;
            }
        }
        return true;
    }

    /** Corps de bodies qui sont de l'une de ces sortes. */
    static List<Body> only(List<Body> bodies, int a, int b, int c) {
        List<Body> out = new ArrayList<>();
        for (Body x : bodies) if (x.is(a, b, c)) out.add(x);
        return out;
    }
}
