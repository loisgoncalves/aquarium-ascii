package fr.aquarium.tv;

/** Le décor qui vit un peu : algues, coraux et anémones. */
final class Decor {
    private Decor() {
    }

    /**
     * Algue qui ondule. Certaines sont phosphorescentes : la nuit, une onde de lumière remonte le
     * long de leur tige de temps en temps.
     */
    static final class Seaweed {
        final int x, h, color;
        final double rate, phase, lumPeriod, lumPhase;
        boolean front;
        final boolean lum;

        Seaweed(int x, int height, Rng rng) {
            this.x = x;
            h = height;
            color = rng.pick(Sprites.SEAWEED_COLORS);
            rate = rng.uniform(0.8, 1.6);
            phase = rng.uniform(0, 10);
            front = rng.random() < 0.5;
            lum = rng.random() < 0.4;
            lumPeriod = rng.uniform(5.0, 11.0);
            lumPhase = rng.uniform(0, 11.0);
        }

        void draw(Grid g, Env env, double t, int baseY) {
            int k = (int) (t * rate + phase);
            double dim = front ? 1.0 : 0.7;
            int c = env.shade(color, dim);
            double glow = lum ? env.glow() : 0.0;
            double head = Double.NaN;
            if (glow > 0.05) {   // l'onde de lumière monte d'environ 5 lignes par seconde
                head = ((t + lumPhase) % lumPeriod) * 5.0;
                if (head > h + 2) head = Double.NaN;
            }
            for (int i = 0; i < h; i++) {
                int sway = (i + k) % 2;
                int ci = c;
                if (!Double.isNaN(head)) {
                    double a = 1 - Math.abs(i - head) / 2.5;
                    if (a > 0) ci = env.glowShade(Sprites.SEAWEED_GLOW, glow * a, dim);
                }
                g.put(x + sway, baseY - i, sway == 0 ? '(' : ')', ci);
            }
            if (!Double.isNaN(head) && head < h) {
                g.light(x, baseY - head, 3.5, Sprites.SEAWEED_GLOW, 0.4 * glow * dim);
            }
        }
    }

    /**
     * Corail ou anémone posé sur le sable : coloré le jour, il luit doucement la nuit, chacun à son
     * rythme. Les tentacules de l'anémone ondulent.
     */
    static final class Coral {
        final String[][] frames;
        final int w, h, x, y, color;
        final double rate, phase, anim;

        Coral(String[][] frames, int x, int baseY, int color, Rng rng) {
            this.frames = new String[frames.length][];
            int ww = 0;
            for (int i = 0; i < frames.length; i++) {
                this.frames[i] = Sprites.pad(frames[i]);
                ww = Math.max(ww, Sprites.maxLen(this.frames[i]));
            }
            w = ww;
            h = this.frames[0].length;
            this.x = x;
            y = baseY - h + 1;
            this.color = color;
            rate = rng.uniform(0.4, 0.9);
            phase = rng.uniform(0, 6.28);
            anim = rng.uniform(0.8, 1.3);
        }

        void draw(Grid g, Env env, double t) {
            String[] frame = frames[((int) (t * anim + phase)) % frames.length];
            double gl = env.glow() * (0.55 + 0.45 * Math.sin(t * rate + phase));
            final int c = color;
            Draw.sprite(g, env, frame, x, y, (ch, row) -> c, 1.0, gl);
            if (gl > 0.03) g.light(x + w / 2, y + h / 2, 6.5, color, 0.5 * gl);
        }
    }
}
