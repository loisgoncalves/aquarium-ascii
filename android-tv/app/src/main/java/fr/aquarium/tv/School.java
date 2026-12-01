package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static fr.aquarium.tv.Phys.approach;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.clampi;
import static fr.aquarium.tv.Phys.iround;

/**
 * Banc de petits poissons qui nagent ensemble en ondulant. Les membres s'écartent pour laisser
 * passer les autres habitants, comme un rideau. La nuit, ce peut être un banc de poissons-lanternes
 * qui scintillent.
 */
final class School {
    final boolean glow;
    final String rightLine, leftLine;
    final int fw, spot;
    final int n;
    final double[] mdx, mdy, mph, mf;
    final int[] mcol;
    final double rx, ry;
    final double[] offs;     // écart vertical pour laisser passer
    final int[] hidden;      // colonnes cachées derrière un autre (masque de bits)
    int dir;
    double speed;
    final int lo, hi;
    double cy0;
    final double amp, wf, ph;
    double cx;
    double spread = 1.0, boost = 1.0;
    final boolean far;
    final double dim;

    private final double[] px, py;   // positions de l'image en cours

    School(Rng rng, Scene scene, boolean onscreen, boolean glow) {
        this.glow = glow;
        String[] art = glow ? Sprites.LANTERN_ART : rng.pick(Sprites.SCHOOL_ARTS);
        Sprites.Oriented o = Sprites.orient(new String[][]{art});
        rightLine = o.right[0][0];
        leftLine = o.left[0][0];
        fw = o.w;
        spot = glow ? art[0].indexOf('°') : 0;   // point lumineux (vers la droite)
        int want = rng.randint(10, 22);
        int base = rng.pick(glow ? Sprites.LANTERN_COLORS : Sprites.SCHOOL_COLORS);
        rx = 4 + want * 1.2;
        ry = Math.max(2.0, want / 4.0);
        List<double[]> members = new ArrayList<>();
        for (int k = 0; k < 400 && members.size() < want; k++) {
            double a = rng.uniform(0, 2 * Math.PI);
            double r = Math.sqrt(rng.random());
            double dx = Math.cos(a) * r * rx;
            double dy = Math.rint(Math.sin(a) * r * ry);
            // assez d'écart, même avec l'ondulation de chacun, entre voisins de même ligne ou de
            // lignes voisines : deux membres ne se dessinent jamais l'un sur l'autre
            boolean ok = true;
            for (double[] m : members) {
                if (!(Math.abs(dy - m[1]) > 1 || Math.abs(dx - m[0]) >= fw + 2.6)) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                if (glow) base = rng.pick(Sprites.LANTERN_COLORS);   // chaque poisson-lanterne a sa nuance
                int c = Col.rgb(clampi(Col.r(base) + rng.randint(-18, 18), 0, 255),
                        clampi(Col.g(base) + rng.randint(-18, 18), 0, 255),
                        clampi(Col.b(base) + rng.randint(-18, 18), 0, 255));
                members.add(new double[]{dx, dy, rng.uniform(0, 6.28), rng.uniform(0.6, 1.4), c});
            }
        }
        n = members.size();
        mdx = new double[n];
        mdy = new double[n];
        mph = new double[n];
        mf = new double[n];
        mcol = new int[n];
        for (int i = 0; i < n; i++) {
            double[] m = members.get(i);
            mdx[i] = m[0];
            mdy[i] = m[1];
            mph[i] = m[2];
            mf[i] = m[3];
            mcol[i] = (int) m[4];
        }
        offs = new double[n];
        hidden = new int[n];
        px = new double[n];
        py = new double[n];
        dir = rng.sign();
        speed = rng.uniform(7.0, 10.0);
        lo = scene.waterTop + 1;
        hi = scene.floorY - 1;
        pickDepth(rng);
        amp = rng.uniform(1.0, 3.0);
        wf = rng.uniform(0.25, 0.5);
        ph = rng.uniform(0, 6.28);
        if (onscreen) {
            cx = rng.uniform(rx, Math.max(rx, scene.cols - rx - fw));
        } else {
            cx = dir > 0 ? -rx - fw - 2 : scene.cols + rx + 2;
        }
        far = rng.random() < 0.35 && !glow;
        dim = far ? 0.65 : 1.0;
        if (glow) speed = rng.uniform(5.0, 7.5);
    }

    void pickDepth(Rng rng) {
        double loC = lo + ry + 2, hiC = hi - ry - 2;
        cy0 = rng.uniform(loC, Math.max(loC, hiC));
    }

    /** Hauteur occupée par le banc (deux bancs ne se mélangent pas). */
    double bandTop() {
        return cy0 - (ry * spread + amp + 1.0);
    }

    double bandBot() {
        return cy0 + (ry * spread + amp + 1.0) + 1.0;
    }

    double extent() {
        return rx * spread + fw + 2;
    }

    /** Position de chaque membre, sans l'écart pour laisser passer. */
    private void positions(double t) {
        double cy = cy0 + amp * Math.sin(t * wf + ph);
        for (int i = 0; i < n; i++) {
            px[i] = cx + mdx[i] * spread + 0.8 * Math.sin(t * mf[i] + mph[i]);
            py[i] = clamp(cy + mdy[i] * spread + 0.35 * Math.sin(t * mf[i] * 1.3 + mph[i]), lo, hi);
        }
    }

    void update(double dt, Scene scene, Env env, List<Body> bodies) {
        boolean threat = false;
        Visitor shark = scene.shark();
        if (shark != null) {
            double dx = cx - (shark.x + shark.w / 2.0);
            double dy = cy0 - (shark.y0 + shark.h / 2.0);
            if (Math.abs(dx) < 45 && Math.abs(dy) < 12 && dx * shark.dir > -10) {
                threat = true;   // le banc s'éparpille et file devant le requin
                dir = shark.dir;
                cy0 = clamp(cy0 + (dy >= 0 ? 3 : -3) * dt, lo + ry, hi - ry);
            }
        }
        double k = Math.min(1.0, dt * 2.5);
        spread += ((threat ? 2.2 : 1.0) - spread) * k;
        boost += ((threat ? 1.9 : 1.0) - boost) * k;
        double vx = dir * speed * boost * env.speed();
        cx += vx * dt;
        part(dt, scene.t, bodies, vx);
    }

    private static long cell(int x, int r) {
        return ((long) x << 32) ^ (r & 0xffffffffL);
    }

    /**
     * Chaque membre s'écarte, au-dessus ou au-dessous, de ce qui traverse le banc, puis reprend sa
     * place une fois la voie libre. Il ne passe jamais à travers quelqu'un pour rejoindre une place
     * libre : coincé entre deux, il se faufile.
     */
    private void part(double dt, double t, List<Body> bodies, double vx) {
        double ext = extent() + 20;
        List<Body> near = new ArrayList<>();
        for (Body b : bodies) if (b.x0 < cx + ext && cx - ext < b.x1) near.add(b);
        positions(t);
        boolean anyOff = false;
        for (double o : offs) if (o != 0) anyOff = true;
        if (!near.isEmpty() || anyOff) dodge(dt, near, vx);

        // Sans aucun passage (foule autour d'un repas, mur de méduses…), il passe derrière : on ne
        // dessine pas ce qui tombe dans le dessin d'un autre, ni un membre qui se retrouverait sur
        // un autre membre du banc.
        Set<Long> taken = new HashSet<>();
        int full = (1 << fw) - 1;
        for (int i = 0; i < n; i++) {
            int r = clampi(iround(py[i] + offs[i]), lo, hi);
            int x0 = iround(px[i]);
            boolean clash = false;
            for (int k = 0; k < fw; k++) {
                if (taken.contains(cell(x0 + k, r))) {
                    clash = true;
                    break;
                }
            }
            if (clash) {
                hidden[i] = full;
                continue;
            }
            for (int k = 0; k < fw; k++) taken.add(cell(x0 + k, r));
            int cut = 0;
            for (Body b : near) {
                if (b.y0 < r + 0.5 && r + 0.5 <= b.y1) {
                    for (int k = 0; k < fw; k++) {
                        if (b.x0 < x0 + k + 0.5 && x0 + k + 0.5 <= b.x1) cut |= 1 << k;
                    }
                }
            }
            hidden[i] = cut;
        }
    }

    // État de dodge(), partagé avec ses petites fonctions
    private List<Body> dNear;
    private double[] dMargin;
    private int[] dRows, dXs;

    /** Corps que toucherait un membre placé en (x, yy) ; avec de la marge si loose. */
    private List<Body> hits(double x, double yy, boolean loose) {
        List<Body> out = null;
        for (int j = 0; j < dNear.size(); j++) {
            Body b = dNear.get(j);
            double m = loose ? dMargin[j] : 1.0;
            if (x + fw + m > b.x0 && x - m < b.x1 && yy + 1.6 > b.y0 && yy - 0.6 < b.y1) {
                if (out == null) out = new ArrayList<>(2);
                out.add(b);
            }
        }
        return out == null ? java.util.Collections.emptyList() : out;
    }

    /** Un autre membre du banc est déjà là (en laissant une colonne d'écart) ? */
    private boolean crowded(int i, double x, double yy) {
        int r = clampi(iround(yy), lo, hi), c = iround(x);
        for (int j = 0; j < n; j++) {
            if (j != i && dRows[j] == r && Math.abs(dXs[j] - c) <= fw) return true;
        }
        return false;
    }

    /** Place libre la plus proche qu'il peut rejoindre sans traverser personne (NaN si aucune). */
    private double escape(int i, double x, double cur, int[] order, boolean loose) {
        List<Body> inside = hits(x, cur, false);   // ceux qu'il touche déjà : il peut en sortir
        int bestK = -1;
        double bestY = Double.NaN;
        for (int s : order) {
            for (int k = 1; k <= 40; k++) {
                double yy = cur + s * k * 0.5;
                if (yy < lo || yy > hi || (bestK >= 0 && k >= bestK)) break;
                List<Body> tight = hits(x, yy, false);
                boolean blocked = false;
                for (Body b : tight) {
                    if (!inside.contains(b)) {
                        blocked = true;
                        break;
                    }
                }
                if (blocked) break;                   // un autre lui barre le chemin
                if (tight.isEmpty() && (!loose || hits(x, yy, true).isEmpty()) && !crowded(i, x, yy)) {
                    bestK = k;
                    bestY = yy;
                    break;
                }
            }
        }
        return bestY;
    }

    /**
     * Décale verticalement (offs) les membres gênés, sans qu'ils traversent personne ni ne viennent
     * se poser sur un autre membre du banc.
     */
    private void dodge(double dt, List<Body> near, double vx) {
        dNear = near;
        dMargin = new double[near.size()];
        for (int j = 0; j < near.size(); j++) {   // plus ça arrive vite, plus on s'écarte tôt
            dMargin[j] = 2.5 + Math.abs(near.get(j).vx - vx) * 0.35;
        }
        dRows = new int[n];
        dXs = new int[n];
        for (int i = 0; i < n; i++) {
            dRows[i] = clampi(iround(py[i] + offs[i]), lo, hi);
            dXs[i] = iround(px[i]);
        }

        for (int i = 0; i < n; i++) {
            double x = px[i], y = py[i];
            double off = offs[i];
            double cur = y + off;
            List<Body> ahead = hits(x, cur, true);
            // écarté de sa place, il ne reste pas collé à un autre membre : il se décale encore
            boolean jammed = off != 0 && crowded(i, x, cur);
            if (ahead.isEmpty() && !jammed) {
                // bien placé : il regagne doucement sa place dans le banc, si elle est libre
                if (off != 0 && hits(x, y, true).isEmpty()) {
                    double nw = approach(off, 0.0, 3.0 * dt);
                    int r = clampi(iround(y + nw), lo, hi);
                    if (hits(x, y + nw, true).isEmpty() && (r == dRows[i] || !crowded(i, x, y + nw))) {
                        offs[i] = nw;
                        dRows[i] = r;
                    }
                }
                continue;
            }
            int[] order;
            if (!ahead.isEmpty()) {
                order = cur + 0.5 < ahead.get(0).cy() ? new int[]{-1, 1} : new int[]{1, -1};
            } else {
                order = off > 0 ? new int[]{-1, 1} : new int[]{1, -1};   // plutôt vers sa place
            }
            double yy = escape(i, x, cur, order, true);
            if (Double.isNaN(yy)) {
                if (hits(x, cur, false).isEmpty()) continue;   // pas de place large : il se faufile
                yy = escape(i, x, cur, order, false);
            }
            if (Double.isNaN(yy)) {   // cerné : la place libre la plus proche
                search:
                for (int k = 1; k <= 40; k++) {
                    for (int s : order) {
                        double c = cur + s * k * 0.5;
                        if (lo <= c && c <= hi && hits(x, c, false).isEmpty() && !crowded(i, x, c)) {
                            yy = c;
                            break search;
                        }
                    }
                }
            }
            if (!Double.isNaN(yy)) {
                offs[i] = approach(off, yy - y, 15.0 * dt);
                dRows[i] = clampi(iround(y + offs[i]), lo, hi);
            }
        }
        dNear = null;
    }

    /** Cases où le banc dessine un caractère. */
    Set<Long> cells(double t) {
        String line = dir > 0 ? rightLine : leftLine;
        positions(t);
        Set<Long> out = new HashSet<>();
        for (int i = 0; i < n; i++) {
            int r = clampi(iround(py[i] + offs[i]), lo, hi), x0 = iround(px[i]);
            for (int k = 0; k < fw; k++) {
                if (line.charAt(k) != ' ' && (hidden[i] & (1 << k)) == 0) out.add(cell(x0 + k, r));
            }
        }
        return out;
    }

    /** Là où un autre banc, dessiné par-dessus, le croise : il passe derrière. */
    void hideUnder(Set<Long> cells, double t) {
        String line = dir > 0 ? rightLine : leftLine;
        positions(t);
        for (int i = 0; i < n; i++) {
            int r = clampi(iround(py[i] + offs[i]), lo, hi), x0 = iround(px[i]);
            for (int k = 0; k < fw; k++) {
                if (line.charAt(k) != ' ' && cells.contains(cell(x0 + k, r))) hidden[i] |= 1 << k;
            }
        }
    }

    boolean gone(int cols) {
        double ext = rx * spread + fw + 2;
        return (dir > 0 && cx - ext > cols) || (dir < 0 && cx + ext < 0);
    }

    void draw(Grid g, Env env, double t) {
        String line = dir > 0 ? rightLine : leftLine;
        String[] lines = {line};
        int sp = dir > 0 ? spot : fw - 1 - spot;
        positions(t);
        for (int i = 0; i < n; i++) {
            int yy = clampi(iround(py[i] + offs[i]), lo, hi);
            int x0 = iround(px[i]);
            double gl = 0.0;
            if (glow) {   // chacun scintille à son rythme
                gl = env.glow() * (0.55 + 0.45 * Math.sin(t * mf[i] * 2.3 + mph[i] * 3.0));
                g.light(x0 + sp, yy, 3.0, mcol[i], 0.32 * gl);
            }
            final int c0 = mcol[i];
            int cut = hidden[i];
            if (cut == 0) {
                Draw.sprite(g, env, lines, x0, yy, (ch, row) -> c0, dim, gl);
                Draw.wiggle(g, lines, x0, yy, dir, t, mph[i] * 3.0);
                continue;
            }
            int c = env.glowShade(c0, gl, dim);
            for (int k = 0; k < fw; k++) {
                char ch = line.charAt(k);
                if (ch != ' ' && (cut & (1 << k)) == 0) g.put(x0 + k, yy, ch, c);
            }
        }
    }
}
