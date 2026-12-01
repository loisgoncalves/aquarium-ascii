package fr.aquarium.tv;

/** Petit cœur qui s'élève quand deux poissons se rencontrent. */
final class Heart {
    static final double LIFE = 2.4;
    final int x, y;
    double age;

    Heart(int x, int y, double delay) {
        this.x = x;
        this.y = y;
        age = -delay;
    }

    void update(double dt) {
        age += dt;
    }

    boolean gone() {
        return age >= LIFE;
    }

    void draw(Grid g, Env env) {
        if (age < 0) return;
        int yy = y - (int) (age * 0.9);
        double fade = Math.min(1.0, (LIFE - age) / 0.8);
        int c = env.glowShade(Sprites.HEART_COLOR, 0.6 * env.glow());
        if (g.free(x, yy)) g.put(x, yy, Sprites.HEART, env.inWater(c, fade, (yy + 0.5) / g.rows));
    }
}
