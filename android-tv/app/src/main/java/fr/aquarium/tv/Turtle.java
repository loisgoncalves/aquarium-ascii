package fr.aquarium.tv;

import java.util.List;

import static fr.aquarium.tv.Phys.STOP_GAP;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.iround;

/**
 * Tortue de mer. Elle adore les méduses : elle va en voir une de près, et la méduse s'enfuit en
 * pulsant.
 */
final class Turtle extends Visitor {
    static final int HEAD = 2;   // ligne de la tête dans le dessin

    Jelly prey;
    double nibble;
    double curiousIn;

    Turtle(Rng rng, Scene scene, boolean onscreen) {
        super(rng, scene, onscreen, "tortue", Sprites.TURTLE_FRAMES, 2.0, 3.0, 1.2, 0.6, 1.2);
        curiousIn = rng.uniform(1, 4);
    }

    @Override
    double pickY(Rng rng, double lo, double hi) {
        return rng.uniform((lo + hi) / 2, hi);
    }

    @Override
    int[] markPos(double t) {
        return new int[]{iround(x) + (dir > 0 ? w - 2 : 1), y(t)};
    }

    @Override
    double steer(double dt, Scene scene, List<Body> near, double v) {
        curiousIn -= dt;
        double mid = x + w / 2.0;
        Jelly j = prey;
        if (j == null && curiousIn <= 0) {
            curiousIn = rng.uniform(3, 6);
            Jelly best = null;
            for (Jelly c : scene.jellies) {
                double ahead = (c.hitbox.cx() - mid) * dir;
                if (c.alive && c.scared <= 0 && scene.onScreen(c) && 0 < ahead && ahead < 80) {
                    if (best == null || Math.abs(c.hitbox.cx() - mid) < Math.abs(best.hitbox.cx() - mid)) {
                        best = c;
                    }
                }
            }
            if (best != null) {
                prey = j = best;
                setMark('?', 2.0);
            }
        }
        if (j == null) return super.steer(dt, scene, near, v);
        if (!j.alive || j.scared > 0 || (j.hitbox.cx() - mid) * dir < 0) {
            prey = null;
            nibble = 0.0;
            return super.steer(dt, scene, near, v);
        }
        // tête à la hauteur de l'ombrelle, puis on s'approche tout doucement (on freine devant elle
        // même avant d'être aligné, pour ne pas lui rentrer dedans)
        yTarget = clamp(j.y0 + 1 - HEAD, lo, hi);
        Body jb = j.hitbox;
        Body b = firstContact(near, v, 5.0);
        if (b != null) v = brake(b, v);
        v = brake(jb, v);
        double gap = dir > 0 ? jb.x0 - (x + w) : x - jb.x1;
        double top = y0 + topOff, bot = y0 + botOff;
        if (gap < STOP_GAP + 1.5 && top < jb.y1 && jb.y0 < bot && Math.abs(y0 - yTarget) < 1.0) {
            nibble += dt;
            if (nibble > 1.0) {
                j.scare(hitbox);
                prey = null;
                nibble = 0.0;
                curiousIn = rng.uniform(25, 50);
            }
        }
        return v;
    }

    @Override
    int colorOf(char ch, int row) {
        if (ch == 'o') return Sprites.EYE_COLOR;
        if (ch == '(' || ch == ')' || ch == '=' || row == 3 || (row == 1 && (ch == '.' || ch == '-'))) {
            return Sprites.TURTLE_SKIN;
        }
        if (row == 1 && (ch == '/' || ch == '\\')) return Sprites.TURTLE_PATTERN;
        return Sprites.TURTLE_SHELL;
    }
}
