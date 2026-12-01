package fr.aquarium.tv;

import java.util.Random;

/** Les tirages au hasard du module random de Python, sur java.util.Random. */
final class Rng {
    private final Random r;

    Rng(Long seed) {
        r = seed == null ? new Random() : new Random(seed);
    }

    double random() {
        return r.nextDouble();
    }

    double uniform(double a, double b) {
        return a + (b - a) * r.nextDouble();
    }

    double uniform(double[] range) {
        return uniform(range[0], range[1]);
    }

    /** Entier de a à b inclus. */
    int randint(int a, int b) {
        return a + r.nextInt(b - a + 1);
    }

    /** Entier de a (inclus) à b (exclu). */
    int randrange(int a, int b) {
        return a + r.nextInt(b - a);
    }

    double gauss(double mu, double sigma) {
        return mu + sigma * r.nextGaussian();
    }

    /** -1 ou 1. */
    int sign() {
        return r.nextBoolean() ? 1 : -1;
    }

    int pick(int[] a) {
        return a[r.nextInt(a.length)];
    }

    double pick(double[] a) {
        return a[r.nextInt(a.length)];
    }

    char pick(String s) {
        return s.charAt(r.nextInt(s.length()));
    }

    <T> T pick(T[] a) {
        return a[r.nextInt(a.length)];
    }

    /** Indice tiré selon les poids (un poids nul n'est jamais tiré). */
    int weighted(int[] weights) {
        int sum = 0;
        for (int w : weights) sum += w;
        double v = r.nextDouble() * sum;
        for (int i = 0; i < weights.length; i++) {
            v -= weights[i];
            if (v < 0) return i;
        }
        return 0;
    }
}
