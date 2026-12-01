package fr.aquarium.tv;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertTrue;

/**
 * Fait tourner l'aquarium sur le PC, sans la TV : de longues simulations de jour et de nuit avec
 * tous les événements, pour attraper un plantage, et une image en texte pour voir le résultat
 * (app/build/aquarium-*.txt).
 */
public class SimulationTest {
    private static final int COLS = 140, ROWS = 37;   // grille d'un écran 1920x1080 avec la police de la TV

    private static Aquarium run(double hour, long seed, double minutes, boolean events) {
        Aquarium a = new Aquarium(false, seed);
        a.env.fixedHour = hour;
        a.env.update(-1);
        a.build(COLS, ROWS, 1.95);
        double dt = 1.0 / 30;
        int steps = (int) (minutes * 60 * 30);
        for (int i = 0; i < steps; i++) {
            a.step(dt);
            if (events && i % 900 == 0) {   // toutes les 30 s, un événement (comme la touche E)
                int ev = (i / 900) % 9;
                if (a.scene.canStart(ev, a.env)) a.scene.trigger(ev, false);
            }
            if (i % 10 == 0) a.frame();
        }
        a.frame();
        return a;
    }

    private static void dump(Aquarium a, String name) throws Exception {
        File out = new File("build", "aquarium-" + name + ".txt");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8)) {
            Grid g = a.grid;
            for (int r = 0; r < g.rows; r++) {
                w.write(g.ch, r * g.cols, g.cols);
                w.write('\n');
            }
        }
    }

    @Test
    public void dayWithEvents() throws Exception {
        Aquarium a = run(12.0, 1, 20, true);
        dump(a, "jour");
        assertTrue(a.scene.fish.size() >= 3);
    }

    @Test
    public void nightWithEvents() throws Exception {
        Aquarium a = run(23.0, 2, 20, true);
        dump(a, "nuit");
        assertTrue(a.scene.fish.size() >= 3);
    }

    @Test
    public void everyEventOnScreen() throws Exception {
        for (int ev = 0; ev < 9; ev++) {
            Aquarium a = new Aquarium(false, 10L + ev);
            a.env.fixedHour = ev % 2 == 0 ? 12.0 : 23.0;
            a.env.update(-1);
            a.build(COLS, ROWS, 1.95);
            a.skipBoot();
            a.scene.trigger(ev, true);
            for (int i = 0; i < 30 * 90; i++) {
                a.step(1.0 / 30);
                if (i % 5 == 0) a.frame();
            }
            if (ev == Scene.PLONGEUR) dump(a, "plongeur");
        }
    }

    /** Le dandinement décale les poissons d'au plus WIGGLE_AMP ligne, et seulement des caractères. */
    @Test
    public void wiggle() {
        Aquarium a = run(12.0, 3, 1, false);
        Grid g = a.grid;
        assertTrue("des poissons se dandinent", g.anyDy);
        int moved = 0;
        for (int i = 0; i < g.dy.length; i++) {
            if (g.dy[i] == 0f) continue;
            moved++;
            assertTrue("décalage trop grand", Math.abs(g.dy[i]) <= Draw.WIGGLE_AMP + 1e-6);
            assertTrue("une case vide est décalée", g.ch[i] != ' ');
        }
        assertTrue("des cases décalées", moved > 0);
        // sans dandinement : plus rien ne bouge à l'affichage
        Draw.WIGGLE = false;
        try {
            a.frame();
            assertTrue(!g.anyDy);
            for (float d : g.dy) assertTrue(d == 0f);
        } finally {
            Draw.WIGGLE = true;
        }
    }

    /** Gauche / Droite : pendant le démarrage, passe l'animation ; ensuite, l'heure oui / non. */
    @Test
    public void clockToggle() {
        Aquarium a = new Aquarium(false, 4L);
        a.build(COLS, ROWS, 1.95);
        assertTrue(a.clock);
        assertTrue(!a.toggleClock());
        assertTrue(a.bootDone() && a.clock);
        assertTrue(a.toggleClock());
        assertTrue(!a.clock);
        a.toggleClock();
        assertTrue(a.clock);
    }

    @Test
    public void speed() {
        Aquarium a = new Aquarium(false, 5L);
        a.env.fixedHour = 23.0;
        a.env.update(-1);
        a.build(COLS, ROWS, 1.95);
        a.skipBoot();
        for (int ev = 0; ev < 9; ev++) a.scene.trigger(ev, true);
        for (int i = 0; i < 300; i++) {   // échauffement
            a.step(1.0 / 30);
            a.frame();
        }
        long t0 = System.nanoTime();
        int n = 900;
        for (int i = 0; i < n; i++) {
            a.step(1.0 / 30);
            a.frame();
        }
        double ms = (System.nanoTime() - t0) / 1e6 / n;
        System.out.printf("Temps de calcul par image (PC) : %.2f ms%n", ms);
    }
}
