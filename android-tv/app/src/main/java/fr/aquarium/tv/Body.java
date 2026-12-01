package fr.aquarium.tv;

/**
 * Boîte [x0, x1) x [y0, y1) et vitesse horizontale d'une créature ou d'un objet du décor.
 * Un corps « pushy » (grand visiteur, méduse) ne s'écarte pas pour les poissons :
 * c'est à eux de lui laisser la place.
 */
final class Body {
    static final int STATIC = 0, FISH = 1, JELLY = 2, VISITOR = 3, CRAB = 4;

    final Ent ent;
    final int kind;
    final boolean pushy;
    double x0, y0, x1, y1, vx;

    Body(Ent ent, int kind, boolean pushy) {
        this.ent = ent;
        this.kind = kind;
        this.pushy = pushy;
    }

    Body(Ent ent, int kind, double x0, double y0, double x1, double y1) {
        this(ent, kind, false);
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
    }

    double cx() {
        return (x0 + x1) * 0.5;
    }

    double cy() {
        return (y0 + y1) * 0.5;
    }

    /** Un corps de l'une de ces sortes ? */
    boolean is(int a, int b, int c) {
        return kind == a || kind == b || kind == c;
    }
}
