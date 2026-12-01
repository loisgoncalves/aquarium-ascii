package fr.aquarium.tv;

/** Coffre au trésor qui s'ouvre de temps en temps dans un nuage de bulles. */
final class Chest extends Ent {
    static final double DURATION = 12.0;
    private static final int SPARKLE = Col.rgb(255, 250, 215);

    final int x, base, w, h;
    final String[][] frames;
    double openT, acc;

    Chest(int x, int floorY) {
        this.x = x;
        base = floorY;
        frames = new String[][]{Sprites.pad(Sprites.CHEST_CLOSED), Sprites.pad(Sprites.CHEST_OPEN)};
        w = Math.max(Sprites.maxLen(frames[0]), Sprites.maxLen(frames[1]));
        h = frames[0].length;
        hitbox = new Body(this, Body.STATIC, x, floorY - h + 1, x + w, floorY + 1);
    }

    boolean isOpen() {
        return openT > 0;
    }

    @Override
    double focusRow() {
        return base - 1;   // la rangée de pièces d'or
    }

    boolean open() {
        if (openT > 0) return false;
        openT = DURATION;
        return true;
    }

    void update(double dt, Scene scene, Env env) {
        if (openT <= 0) return;
        openT -= dt;
        double elapsed = DURATION - openT;
        if (0.4 < elapsed && elapsed < 3.0) {
            acc += dt * 9 * Math.max(0.4, env.bubbles());
            while (acc >= 1) {
                acc -= 1;
                int bx = x + scene.rng.randint(2, w - 3);
                scene.bubbles.add(new Bubble(bx, base - h, scene.rng));
            }
        }
    }

    void draw(Grid g, Env env, double t) {
        boolean open = openT > 0;
        String[] frame = frames[open ? 1 : 0];
        final boolean sparkle = ((int) (t * 5)) % 2 != 0;
        Draw.sprite(g, env, frame, x, base - h + 1, (ch, row) -> {
            if (ch == '*' && sparkle) return SPARKLE;
            return "$*[]".indexOf(ch) >= 0 ? Sprites.GOLD : Sprites.WOOD;
        }, 1.0, (open ? 0.8 : 0.3) * env.glow(), "$*[]", null);
        if (open) {   // le trésor jette une lueur dorée
            g.light(x + w / 2, base - 1, 7.5, Sprites.GOLD,
                    (0.2 + 0.5 * env.glow()) * (0.85 + 0.15 * (sparkle ? 1 : 0)));
        }
    }
}
