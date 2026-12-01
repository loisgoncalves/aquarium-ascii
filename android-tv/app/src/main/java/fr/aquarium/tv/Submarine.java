package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static fr.aquarium.tv.Phys.iround;

/** Petit sous-marin aux hublots éclairés, qui émet des « pings » sonar. */
final class Submarine extends Visitor {
    final int nose;
    final List<double[]> pings = new ArrayList<>();   // x, y, âge, sens
    double pingIn = 1.0;
    final int surfaceY;
    final int[][] ports;   // hublots (vers la droite) : ils éclairent l'eau autour d'eux la nuit

    Submarine(Rng rng, Scene scene, boolean onscreen) {
        super(rng, scene, onscreen, "sousmarin", new String[][]{Sprites.SUB}, 3.0, 4.2, 0.0, 0.3, 0.8);
        nose = Sprites.mouthRow(Sprites.SUB);
        surfaceY = scene.surfaceY;
        List<int[]> p = new ArrayList<>();
        String[] f = right[0];
        for (int r = 0; r < f.length; r++) {
            for (int c = 0; c < f[r].length(); c++) if (f[r].charAt(c) == 'o') p.add(new int[]{r, c});
        }
        ports = p.toArray(new int[0][]);
    }

    @Override
    void update(double dt, Scene scene, Env env, List<Body> bodies) {
        super.update(dt, scene, env, bodies);
        pingIn -= dt;
        if (pingIn <= 0) {
            pingIn = 3.0;
            double nx = dir > 0 ? x + w : x - 1;
            pings.add(new double[]{nx, y0 + nose, 0.0, dir});
        }
        for (Iterator<double[]> it = pings.iterator(); it.hasNext(); ) {
            double[] p = it.next();
            p[2] += dt;
            if (p[2] >= 2.4) it.remove();
        }
    }

    @Override
    int colorOf(char ch, int row) {
        return ch == 'o' ? Sprites.SUB_LIGHT : Sprites.SUB_COLOR;
    }

    @Override
    void draw(Grid g, Env env, double t) {
        int x0 = iround(x), yy = y(t);
        Draw.sprite(g, env, frame(t), x0, yy, this::colorOf, 1.0, 0.4 + 0.6 * env.glow(), "o", null);
        if (env.glow() > 0.05) {
            for (int[] pc : ports) {
                g.light(x0 + (dir > 0 ? pc[1] : w - 1 - pc[1]), yy + pc[0], 4.0, Sprites.SUB_LIGHT,
                        0.28 * env.glow());
            }
            // projecteur à l'avant, un peu vers le bas
            int nx = dir > 0 ? x0 + w : x0 - 1;
            double ang = dir > 0 ? 0.2 : Math.PI - 0.2;
            g.beam(nx, yy + nose, 26, Sprites.LAMP_LIGHT, 0.7 * env.glow(), ang, 0.3, 0);
        }
        int base = env.glowShade(Sprites.SONAR_COLOR, 0.5);
        for (double[] p : pings) {
            double px = p[0], py = p[1], age = p[2];
            int d = (int) p[3];
            double fade = 1 - age / 2.4;
            // deux anneaux concentriques : l'onde principale et son écho plus pâle
            double[][] rings = {{2 + age * 16, 1.0}, {age * 16 - 2, 0.5}};
            for (double[] ring : rings) {
                double r = ring[0], k = ring[1];
                if (r <= 1) continue;
                int ry = (int) (r / 2.2);
                for (int dy = -ry; dy <= ry; dy++) {
                    double inside = r * r - (dy * 2.2) * (dy * 2.2);
                    int y = Phys.pyround(py) + dy;
                    if (inside < 0 || y <= surfaceY) continue;
                    int x = Phys.pyround(px + d * Math.sqrt(inside));
                    if (g.free(x, y)) {   // l'onde passe derrière les animaux et le décor
                        g.put(x, y, d > 0 ? ')' : '(', env.inWater(base, fade * k, (y + 0.5) / g.rows));
                    }
                }
            }
        }
    }
}
