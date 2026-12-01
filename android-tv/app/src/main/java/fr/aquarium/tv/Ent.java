package fr.aquarium.tv;

/** Tout ce qui a une boîte de collision et qu'un poisson peut aller voir. */
abstract class Ent {
    Body hitbox;
    boolean alive = true;

    /** Sens dans lequel il regarde (1 vers la droite, -1 vers la gauche). */
    int face() {
        return 0;
    }

    /** Ligne que l'on vient regarder de près. */
    double focusRow() {
        return hitbox.cy();
    }

    boolean isAngler() {
        return false;
    }
}
