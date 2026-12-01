package fr.aquarium.tv;

/** Bulle qui monte et éclate en atteignant la vague. */
final class Bubble {
    final int x;
    double y;
    final double yStart, vy, phase;

    Bubble(int x, double y, Rng rng) {
        this.x = x;
        this.y = y;
        this.yStart = y;
        vy = rng.uniform(2.5, 4.5);
        phase = rng.uniform(0, 6.28);
    }

    void update(double dt) {
        y -= vy * dt;
    }

    boolean gone(Scene scene) {
        return y <= scene.levelAt(x);
    }

    void draw(Grid g, Env env, double t) {
        double risen = yStart - y;
        char ch = risen < 2 ? '.' : (risen < 10 ? 'o' : 'O');
        int gx = x + (Math.sin(t * 2.5 + phase + y * 0.4) > 0.85 ? 1 : 0);
        int gy = (int) y;
        // elle passe derrière les animaux, et ne se colle pas à une autre bulle (pas de « OOO »)
        char l = g.charAt(gx - 1, gy), r = g.charAt(gx + 1, gy);
        if (g.free(gx, gy) && !(l == 'o' || l == 'O' || r == 'o' || r == 'O')) {
            g.put(gx, gy, ch, env.shade(Sprites.BUBBLE_COLOR));
        }
    }
}
