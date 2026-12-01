package fr.aquarium.tv;

/** Paillette de nourriture qui coule doucement. */
final class Flake {
    double x, y;
    final double vy, phase;
    final char ch;
    double rest;   // temps passé posée sur le sable

    Flake(double x, double y, Rng rng) {
        this.x = x;
        this.y = y;
        vy = rng.uniform(0.9, 1.6);
        phase = rng.uniform(0, 6.28);
        ch = rng.pick(Sprites.FOOD_CHARS);
    }

    void update(double dt, Scene scene) {
        if (y < scene.floorY) {
            y = Math.min(scene.floorY, y + vy * dt);
            x += Math.sin(scene.t * 1.3 + phase) * 0.6 * dt;
        } else {
            rest += dt;
        }
    }

    boolean gone() {
        return rest > 15;
    }

    void draw(Grid g, Env env) {
        int gx = Phys.iround(x), gy = (int) y;
        if (g.free(gx, gy)) g.put(gx, gy, ch, env.shade(Sprites.FOOD_COLOR));   // derrière les animaux
    }
}
