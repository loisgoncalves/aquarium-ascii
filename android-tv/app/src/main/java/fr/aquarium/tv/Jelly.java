package fr.aquarium.tv;

import java.util.List;

import static fr.aquarium.tv.Phys.approach;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.iround;

/**
 * Méduse qui dérive en pulsant ; elle brille la nuit. Un poisson trop curieux peut se faire piquer ;
 * la tortue, elle, la fait fuir.
 */
final class Jelly extends Swimmer {
    static final int W = 9;
    private static final int[] TDX = {2, 4, 6};

    final Rng rng;
    final int color, tcolor;
    final double speed, rate, sway;
    double pulse;
    final int[] tlen;
    double zap;      // éclair quand elle pique
    double scared;   // fuite quand la tortue s'approche

    Jelly(Rng rng, Scene scene, boolean onscreen, double ax, double ay, int direction) {
        this.rng = rng;
        color = rng.pick(Sprites.JELLY_COLORS);
        tcolor = Col.rgb(Math.min(255, (int) (Col.r(color) * 0.85 + 40)),
                Math.min(255, (int) (Col.g(color) * 0.85 + 40)),
                Math.min(255, (int) (Col.b(color) * 0.85 + 40)));
        dir = direction != 0 ? direction : rng.sign();
        speed = rng.uniform(0.8, 1.5);
        rate = rng.uniform(0.35, 0.55);
        pulse = rng.uniform(0, 1);
        sway = rng.uniform(0, 7);
        tlen = new int[]{rng.randint(3, 5), rng.randint(4, 6), rng.randint(3, 5)};
        w = W;
        // place prise : l'ombrelle remonte de 1,6 ligne en se contractant
        topOff = -1.6;
        int maxT = Math.max(tlen[0], Math.max(tlen[1], tlen[2]));
        botOff = Sprites.JELLY_FRAMES[0].length + maxT;
        lo = scene.waterTop + 3;
        hi = Math.max(lo, scene.floorY - 3 - botOff);   // au-dessus du décor
        y0 = clamp(!Double.isNaN(ay) ? ay : rng.uniform(lo, hi), lo, hi);
        yTarget = y0;
        if (!Double.isNaN(ax)) {
            x = ax;
        } else if (onscreen) {
            x = rng.uniform(0, scene.cols - W);
        } else {
            x = dir > 0 ? -W - 1 : scene.cols + 1;
        }
        vx = dir * speed;
        vy = 0.0;
        hitbox = new Body(this, Body.JELLY, true);
        refresh();
    }

    @Override
    int face() {
        return dir;
    }

    @Override
    double focusRow() {
        return y0 + 1;
    }

    /** Elle file en pulsant vite, vers le haut ou vers le bas. */
    void scare(Body other) {
        scared = 3.0;
        zap = 0.4;
        boolean up = y0 + 1.5 <= other.cy();
        if (up && y0 - 9 < lo) {
            up = false;
        } else if (!up && y0 + 9 > hi) {
            up = true;
        }
        yTarget = clamp(y0 + (up ? -10 : 10), lo, hi);
    }

    void update(double dt, Scene scene, Env env, List<Body> bodies) {
        zap -= dt;
        scared -= dt;
        boolean sc = scared > 0;
        pulse += dt * rate * (sc ? 2.5 : 1.0);
        List<Body> near = only(around(bodies, 40), Body.JELLY, Body.STATIC, Body.VISITOR);
        List<Body> fish = only(around(bodies, 12), Body.FISH, Body.FISH, Body.FISH);
        double v = dir * speed * env.speed() * (sc ? 1.6 : 1.0);
        v = cruise(near, v, 6.0, 0.7);
        // elle ne pousse pas les poissons : elle ralentit derrière celui qui lui barre la route
        Body b = firstContact(fish, v, 2.0);
        if (b != null) v = brake(b, v);
        vx = approach(vx, v, 1.5 * dt);
        double vyMax = sc ? 2.2 : 0.7;
        double want = clamp((yTarget - y0) * 1.2, -vyMax, vyMax);
        vy = approach(vy, want, 3.0 * dt);
        if (!unstick(near, dt, 3.0)) {
            // ni de côté, ni en montant ou en descendant, elle n'entre dans un poisson
            if (!nudge(x + vx * dt, y0, near, fish)) vx = 0.0;
            if (vy != 0 && !nudge(x, y0 + vy * dt, near, fish)) vy = 0.0;
        }
        refresh();
    }

    @Override
    boolean gone(int cols) {
        return (dir > 0 && x > cols + 1) || (dir < 0 && x < -W - 1);
    }

    void draw(Grid g, Env env, double t) {
        double p = pulse % 1.0;
        double lift;
        String[] frame;
        if (p < 0.25) {   // contraction : la méduse remonte d'un coup
            lift = 1.6 * (p / 0.25);
            frame = Sprites.JELLY_FRAMES[1];
        } else {          // relâchement : elle redescend doucement
            lift = 1.6 * (1 - (p - 0.25) / 0.75);
            frame = Sprites.JELLY_FRAMES[0];
        }
        int x0 = iround(x), yy = iround(y0 - lift);
        boolean flash = zap > 0 && ((int) (t * 14)) % 2 == 0;
        double glow = zap > 0 ? 1.0 : 0.15 + 0.85 * env.glow();
        final int c = flash ? Sprites.ZAP_COLOR : color;
        int tc = flash ? Sprites.ZAP_COLOR : tcolor;
        Draw.sprite(g, env, frame, x0, yy, (ch, row) -> c, 0.9, glow);
        int k = (int) (t * 2.2 + sway);
        int top = yy + frame.length;
        for (int j = 0; j < 3; j++) {
            int dx = TDX[j], n = tlen[j];
            for (int i = 0; i < n; i++) {
                int sw = (i + k + dx) % 2;
                int cc = env.glowShade(tc, glow * (1 - i / (double) (n + 2)), 0.8);
                g.put(x0 + dx + sw, top + i, sw == 0 ? '(' : ')', cc);
            }
        }
        if (flash) {     // l'éclair de la piqûre illumine les alentours
            g.light(x0 + 4, yy + 1, 9, Sprites.ZAP_COLOR, 0.9);
        } else if (env.glow() > 0.05) {
            g.light(x0 + 4, yy + 1, 6.5, color, 0.3 * env.glow());
        }
    }
}
