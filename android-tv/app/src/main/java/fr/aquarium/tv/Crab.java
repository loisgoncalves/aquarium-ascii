package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.List;

import static fr.aquarium.tv.Phys.overlap;

/**
 * Crabe qui se promène sur le sable et ramasse les restes du repas. Si un poisson vient le
 * regarder de trop près, il claque des pinces.
 */
final class Crab extends Ent {
    final Rng rng;
    final String[][] frames;
    final String[] snapFrame;
    final int w, h, base;
    double x, minX, maxX;
    int dir = 1;
    double vx, pause, eating, snap, walk;

    Crab(Rng rng, Scene scene) {
        this.rng = rng;
        frames = new String[][]{Sprites.pad(Sprites.CRAB_FRAMES[0]), Sprites.pad(Sprites.CRAB_FRAMES[1])};
        w = Sprites.maxLen(frames[0]);
        h = frames[0].length;
        snapFrame = frames[0].clone();
        snapFrame[0] = Sprites.ljust(Sprites.CRAB_SNAP, w);
        base = scene.floorY;
        x = rng.uniform(5, Math.max(6, scene.cols - w - 5));
        minX = 1.0;
        maxX = scene.cols - w - 1.0;
        walk = rng.uniform(3, 8);
        hitbox = new Body(this, Body.CRAB, false);
        refresh();
    }

    @Override
    int face() {
        return dir;
    }

    double top() {
        return base - h + 1;
    }

    void refresh() {
        Body b = hitbox;
        b.x0 = x;
        b.y0 = top();
        b.x1 = x + w;
        b.y1 = base + 1;
        b.vx = vx;
    }

    @Override
    double focusRow() {
        return base - 1;
    }

    /**
     * Le crabe vit entre deux rochers : on le pose dans le plus grand espace libre du sol (au plus
     * span colonnes de promenade, pour laisser de la place aux coraux).
     */
    void settle(Rng rng, List<Body> statics, int cols, double span) {
        double y0 = top(), y1 = base + 1;
        List<double[]> walls = new ArrayList<>();
        for (Body b : statics) if (b.y0 < y1 && y0 < b.y1) walls.add(new double[]{b.x0, b.x1});
        walls.sort((p, q) -> p[0] != q[0] ? Double.compare(p[0], q[0]) : Double.compare(p[1], q[1]));
        List<double[]> gaps = new ArrayList<>();
        double left = 1.0;
        for (double[] wl : walls) {
            gaps.add(new double[]{left, wl[0] - 1.0});
            left = Math.max(left, wl[1] + 1.0);
        }
        gaps.add(new double[]{left, cols - 1.0});
        double[] best = gaps.get(0);
        for (double[] gp : gaps) if (gp[1] - gp[0] > best[1] - best[0]) best = gp;
        minX = best[0];
        maxX = Math.max(best[0], best[1] - w);
        if (maxX - minX > span) {
            minX = rng.uniform(minX, maxX - span);
            maxX = minX + span;
        }
        x = rng.uniform(minX, maxX);
        refresh();
    }

    void update(double dt, Scene scene, Env env, List<Body> bodies) {
        vx = 0.0;
        if (snap > 0) {
            snap -= dt;
            return;
        }
        if (eating > 0) {
            eating -= dt;
            return;
        }
        // Le crabe ramasse la nourriture tombée sur le sable (de son côté des rochers)
        double cx = x + w / 2.0;
        double loF = minX + w / 2.0 - 1.4, hiF = maxX + w / 2.0 + 1.4;
        Flake best = null;
        for (Flake f : scene.food) {
            if (f.rest > 0 && loF <= f.x && f.x <= hiF) {
                if (best == null || Math.abs(f.x - cx) < Math.abs(best.x - cx)) best = f;
            }
        }
        if (best != null) {
            if (Math.abs(best.x - cx) < 1.5) {
                scene.eat(best);
                eating = 0.8;
                return;
            }
            dir = best.x > cx ? 1 : -1;
            pause = 0.0;
            walk = Math.max(walk, 1.0);
        }
        if (pause > 0) {
            pause -= dt;
            return;
        }
        double speed = 2.2 * env.speed();
        double nx = x + dir * speed * dt;
        double y0 = top(), y1 = base + 1;
        for (Body b : bodies) {   // un poisson posé devant lui : il attend ou fait demi-tour
            if (b.kind == Body.FISH && overlap(b, nx, y0, nx + w, y1) > 0) {
                pause = rng.uniform(0.5, 1.5);
                if (rng.random() < 0.5) dir = -dir;
                return;
            }
        }
        x = nx;
        vx = dir * speed;
        walk -= dt;
        if (x < minX || x > maxX) {   // un rocher, le coffre : demi-tour
            dir *= -1;
            x = Math.min(Math.max(x, minX), maxX);
        }
        if (walk <= 0) {
            pause = rng.uniform(2, 7);
            walk = rng.uniform(3, 10);
            if (rng.random() < 0.5) dir *= -1;
        }
    }

    void draw(Grid g, Env env, double t, int baseY) {
        String[] frame;
        if (snap > 0) {
            frame = ((int) (t * 8)) % 2 != 0 ? snapFrame : frames[0];
        } else {
            frame = vx != 0 ? frames[((int) (t * 4)) % 2] : frames[0];
        }
        int y0 = baseY - frame.length + 1;
        Draw.sprite(g, env, frame, Phys.iround(x), y0,
                (ch, row) -> ch == 'o' ? Sprites.EYE_COLOR : Sprites.CRAB_COLOR);
    }
}
