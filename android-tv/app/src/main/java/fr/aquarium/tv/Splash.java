package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Éclaboussure à la surface (un plongeur qui saute ou ressort) : des gouttes jaillissent et
 * retombent, et des rides s'éloignent sur l'eau.
 */
final class Splash {
    static final double LIFE = 3.5;
    final double x, y, big;
    double age;
    final List<double[]> drops = new ArrayList<>();   // x, y, vx, vy

    Splash(double x, double y, Rng rng, double big) {
        this.x = x;
        this.y = y;
        this.big = big;
        int n = (int) (14 * big);
        for (int i = 0; i < n; i++) {
            drops.add(new double[]{x + rng.uniform(-2.0, 2.0), y - 0.3, rng.uniform(-6, 6) * big,
                    -rng.uniform(5, 10) * big});
        }
    }

    void update(double dt, Scene scene) {
        age += dt;
        for (Iterator<double[]> it = drops.iterator(); it.hasNext(); ) {
            double[] d = it.next();
            d[3] += 24 * dt;          // elles retombent
            d[0] += d[2] * dt;
            d[1] += d[3] * dt;
            if (!(d[3] < 0 || d[1] < scene.levelAt(d[0]))) it.remove();
        }
    }

    /** Soulèvement de l'eau en x (en lignes) : une gerbe, puis des rides qui s'étalent. */
    double disp(double px) {
        double r = Math.abs(px - x), a = age;
        if (r > 3 + 16 * a) return 0.0;
        return big * 1.1 * Math.exp(-1.1 * a - 0.05 * r) * Math.cos(0.8 * r - 7.0 * a);
    }

    boolean gone() {
        return age > LIFE && drops.isEmpty();
    }

    void draw(Grid g, Env env) {
        int c = env.shade(Sprites.SPRAY_COLOR);
        for (double[] d : drops) {
            int gx = Phys.iround(d[0]), gy = (int) d[1];
            if (g.free(gx, gy)) g.put(gx, gy, d[3] < -3 ? '\'' : (d[3] > 3 ? '.' : '°'), c);
        }
    }
}
