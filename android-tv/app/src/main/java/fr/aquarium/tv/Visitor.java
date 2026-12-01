package fr.aquarium.tv;

import java.util.List;

import static fr.aquarium.tv.Phys.approach;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.iround;

/**
 * Créature ou engin qui traverse l'aquarium d'un bord à l'autre. Il contourne les méduses et le
 * décor ; les poissons, eux, s'écartent sur son passage.
 */
abstract class Visitor extends Swimmer {
    final String kind;
    String[][] right, left;
    int h;
    final Rng rng;
    final double speed, anim, bob, vyMax;
    final double phase;
    private final Draw.ColorOf colorOf = this::colorOf;

    Visitor(Rng rng, Scene scene, boolean onscreen, String kind, String[][] frames, double smin,
            double smax, double anim, double bob, double vyMax) {
        this.rng = rng;
        this.kind = kind;
        this.anim = anim;
        this.bob = bob;
        this.vyMax = vyMax;
        Sprites.Oriented o = Sprites.orient(frames);
        right = o.right;
        left = o.left;
        w = o.w;
        int hh = 0;
        for (String[] f : frames) hh = Math.max(hh, f.length);
        h = hh;
        dir = rng.sign();
        speed = rng.uniform(smin, smax);
        topOff = -bob;
        botOff = h + bob;
        lo = scene.waterTop + 1 + bob;
        hi = Math.max(lo, scene.floorY - 2 - botOff);   // au-dessus du crabe
        y0 = yTarget = pickY(rng, lo, hi);
        if (onscreen) {
            x = rng.uniform(0, Math.max(0, scene.cols - w));
        } else {
            x = dir > 0 ? -w - 1 : scene.cols + 1;
        }
        phase = rng.uniform(0, 6.28);
        vx = dir * speed;
        vy = 0.0;
        hitbox = new Body(this, Body.VISITOR, true);
        refresh();
    }

    @Override
    int face() {
        return dir;
    }

    double pickY(Rng rng, double lo, double hi) {
        return rng.uniform(lo, hi);
    }

    /**
     * Choisit une hauteur d'entrée qui ne touche ni méduse ni autre visiteur (false s'il n'y en a pas
     * pour l'instant).
     */
    boolean enter(Scene scene, Rng rng) {
        for (int i = 0; i < 10; i++) {
            if (scene.fits(this, scene.jelliesAndVisitors())) return true;
            y0 = yTarget = pickY(rng, lo, hi);
            refresh();
        }
        return false;
    }

    int y(double t) {
        return iround(y0 + Math.sin(t * 0.4 + phase) * bob);
    }

    @Override
    int[] markPos(double t) {
        return new int[]{iround(x + w / 2.0), y(t) - 1};
    }

    void update(double dt, Scene scene, Env env, List<Body> bodies) {
        tickMark(dt);
        List<Body> near = only(around(bodies, 60), Body.JELLY, Body.STATIC, Body.VISITOR);
        double v = steer(dt, scene, near, dir * speed * env.speed());
        vx = approach(vx, v, 3.0 * dt);
        double want = clamp((yTarget - y0) * 1.2, -vyMax, vyMax);
        vy = approach(vy, want, 2.0 * dt);
        int moved = moveTo(x + vx * dt, y0, near);
        if ((moved & 1) == 0) vx = 0.0;
        // en hauteur, il ne monte pas sur les poissons : il attend qu'ils se poussent
        if (vy != 0) {
            List<Body> fish = only(around(bodies, 2), Body.FISH, Body.FISH, Body.FISH);
            if (!nudge(x, y0 + vy * dt, near, fish)) vy = 0.0;
        }
        refresh();
    }

    double steer(double dt, Scene scene, List<Body> near, double v) {
        return cruise(near, v, 5.0, vyMax);
    }

    @Override
    boolean gone(int cols) {
        return (dir > 0 && x > cols + 1) || (dir < 0 && x < -w - 1);
    }

    String[] frame(double t) {
        String[][] frames = dir > 0 ? right : left;
        return anim > 0 ? frames[((int) (t * anim)) % frames.length] : frames[0];
    }

    int colorOf(char ch, int row) {
        return Col.rgb(200, 200, 200);
    }

    void draw(Grid g, Env env, double t) {
        Draw.sprite(g, env, frame(t), iround(x), y(t), colorOf);
    }
}
