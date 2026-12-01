package fr.aquarium.tv;

/** Le requin : les poissons s'enfuient, les bancs s'éparpillent devant lui. */
final class Shark extends Visitor {
    Shark(Rng rng, Scene scene, boolean onscreen) {
        super(rng, scene, onscreen, "requin", new String[][]{Sprites.SHARK}, 8.0, 11.0, 0.0, 0.4, 2.5);
    }

    @Override
    int colorOf(char ch, int row) {
        return Sprites.EYE_CHARS.indexOf(ch) >= 0 ? Sprites.EYE_COLOR : Sprites.SHARK_COLOR;
    }
}
