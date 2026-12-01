package fr.aquarium.tv;

/** Couleurs rangées dans un int 0xRRGGBB ; -1 veut dire « pas de couleur ». */
final class Col {
    private Col() {
    }

    static int rgb(int r, int g, int b) {
        return (r << 16) | (g << 8) | b;
    }

    static int r(int c) {
        return (c >> 16) & 255;
    }

    static int g(int c) {
        return (c >> 8) & 255;
    }

    static int b(int c) {
        return c & 255;
    }
}
