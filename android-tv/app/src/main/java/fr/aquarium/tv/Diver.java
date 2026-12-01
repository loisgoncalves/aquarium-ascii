package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.List;

import static fr.aquarium.tv.Phys.MV;
import static fr.aquarium.tv.Phys.approach;
import static fr.aquarium.tv.Phys.bandFree;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.iround;
import static fr.aquarium.tv.Phys.overlap;

/**
 * Plongeur. Il saute à l'eau (éclaboussure), descend debout, nage en explorant (il ouvre parfois le
 * coffre au trésor), puis remonte et ressort. Il souffle des bulles ; les poissons curieux
 * l'escortent, les timides sursautent devant lui. La nuit, sa lampe éclaire ce qu'elle vise.
 */
final class Diver extends Visitor {
    static final int CHUTE = 0, DESCENTE = 1, EXPLORE = 2, REMONTEE = 3, SORTIE = 4;

    /** Une posture : nage à l'horizontale, ou debout. */
    private static final class Pose {
        final String[][] right, left, cmapR, cmapL;
        final int w, h;

        Pose(String[][] frames, String[][] cmaps) {
            Sprites.Oriented o = Sprites.orient(frames);
            right = o.right;
            left = o.left;
            w = o.w;
            int hh = 0;
            for (String[] f : frames) hh = Math.max(hh, f.length);
            h = hh;
            // cartes de couleurs vers la droite et vers la gauche (simple miroir)
            cmapR = new String[cmaps.length][];
            cmapL = new String[cmaps.length][];
            for (int i = 0; i < cmaps.length; i++) {
                cmapR[i] = new String[cmaps[i].length];
                cmapL[i] = new String[cmaps[i].length];
                for (int r = 0; r < cmaps[i].length; r++) {
                    cmapR[i][r] = Sprites.ljust(cmaps[i][r], w);
                    cmapL[i][r] = new StringBuilder(cmapR[i][r]).reverse().toString();
                }
            }
        }
    }

    private final Pose swim, vert;
    private Pose pose;
    private String[][] cmapR, cmapL;
    private final int lampR, lampC;
    private final int waterTop, floorY;
    int state;
    double stateT;
    double bubbleIn, scareIn, wanderIn, exploreT, depth;
    private boolean hasGoal;
    private double goalX, goalY;   // place visée : au-dessus du coffre
    private double hover;
    private boolean chestDone, splashed, out, done;
    private final double sweep;

    Diver(Rng rng, Scene scene, boolean onscreen) {
        super(rng, scene, onscreen, "plongeur", Sprites.DIVER_SWIM, 2.2, 3.2, 2.4, 0.3, 1.0);
        swim = new Pose(Sprites.DIVER_SWIM, Sprites.DIVER_SWIM_CMAP);
        vert = new Pose(Sprites.DIVER_VERT, Sprites.DIVER_VERT_CMAP);
        int lr = 0, lc = 0;
        for (int r = 0; r < swim.cmapR[0].length; r++) {
            int c = swim.cmapR[0][r].indexOf('l');
            if (c >= 0) {
                lr = r;
                lc = c;
                break;
            }
        }
        lampR = lr;
        lampC = lc;
        waterTop = scene.waterTop;
        floorY = scene.floorY;
        bubbleIn = rng.uniform(0.8, 2.0);
        scareIn = rng.uniform(3, 6);
        wanderIn = rng.uniform(6, 12);
        sweep = rng.uniform(0, 6.28);
        setPose(swim);
        if (onscreen) {
            state = EXPLORE;
            exploreT = rng.uniform(35, 60);
        } else {
            state = CHUTE;
            exploreT = rng.uniform(35, 70);
            setPose(vert);
            depth = rng.uniform((lo + hi) / 2, hi);
            x = rng.uniform(11, Math.max(12, scene.cols - w - 16));
            y0 = yTarget = -h - 0.5;      // encore hors de l'eau, hors de l'écran
            vx = 0.0;
            vy = 8.0;
        }
        refresh();
    }

    // --- posture --------------------------------------------------------------
    /** Nage à l'horizontale, ou debout pour descendre et remonter (même centre). */
    private void setPose(Pose p) {
        double cx = x + w / 2.0, cy = y0 + h / 2.0;
        pose = p;
        right = p.right;
        left = p.left;
        w = p.w;
        h = p.h;
        cmapR = p.cmapR;
        cmapL = p.cmapL;
        topOff = -bob;
        botOff = h + bob;
        lo = waterTop + 1 + bob;
        hi = Math.max(lo, floorY - 2 - botOff);
        x = cx - w / 2.0;
        y0 = cy - h / 2.0;
    }

    /** Change de posture seulement si la nouvelle place est libre. */
    private boolean tryPose(Pose p, List<Body> bodies, int cols) {
        Pose oldPose = pose;
        double ox = x, oy = y0;
        setPose(p);
        boolean ok = lo <= y0 && y0 <= hi && 1 <= x && x + w <= cols - 1
                && penetration(x, y0, around(bodies, 4)) == 0;
        if (ok) {
            yTarget = y0;
        } else {
            setPose(oldPose);
            x = ox;
            y0 = oy;
        }
        return ok;
    }

    /** Avant de sauter, il choisit un endroit où rien ne gêne sa descente. */
    @Override
    boolean enter(Scene scene, Rng rng) {
        if (state != CHUTE) return super.enter(scene, rng);
        List<Body> others = new ArrayList<>();
        for (Swimmer s : scene.jelliesAndVisitors()) others.add(s.hitbox);
        others.addAll(scene.statics);
        for (int i = 0; i < 15; i++) {
            double nx = rng.uniform(11, Math.max(12, scene.cols - w - 16));
            double bx0 = nx - 2, by0 = scene.waterTop, bx1 = nx + w + 2, by1 = depth + botOff + 1.5;
            boolean free = true;
            for (Body b : others) {
                if (overlap(b, bx0, by0, bx1, by1, 2.0) != 0) {
                    free = false;
                    break;
                }
            }
            if (free) {
                x = nx;
                refresh();
                return true;
            }
        }
        return false;
    }

    // --- boucle ---------------------------------------------------------------
    @Override
    void update(double dt, Scene scene, Env env, List<Body> bodies) {
        tickMark(dt);
        stateT += dt;
        switch (state) {
            case CHUTE: doChute(dt, scene, bodies); break;
            case DESCENTE: doDescente(dt, scene, bodies); break;
            case EXPLORE: doExplore(dt, scene, env, bodies); break;
            case REMONTEE: doRemontee(dt, scene, bodies); break;
            default: doSortie(dt, scene); break;
        }
        breathe(dt, scene);
        refresh();
    }

    private void setState(int s) {
        state = s;
        stateT = 0.0;
    }

    /** Le saut : il tombe dans l'eau en éclaboussant, puis l'eau le freine. */
    private void doChute(double dt, Scene scene, List<Body> bodies) {
        if (!splashed && y0 + h >= scene.levelAt(x + w / 2.0)) {
            splashed = true;
            scene.splash(x + w / 2.0, 1.0);
        }
        if (splashed) vy = approach(vy, 1.2, 10.0 * dt);
        List<Body> near = around(bodies, 3);
        double ny = y0 + vy * dt;
        if (penetration(x, ny, near) <= penetration(x, y0, near) + 1e-9) {
            y0 = ny;
        } else {
            vy = 0.0;       // un poisson juste dessous : il attend qu'il se pousse
        }
        if (y0 >= lo) setState(DESCENTE);
    }

    private void doDescente(double dt, Scene scene, List<Body> bodies) {
        List<Body> near = around(bodies, 3);
        if (y0 < depth - 0.05) {
            vy = approach(vy, Math.min(1.3, (depth - y0) * 1.5 + 0.2), 2.0 * dt);
            if (!nudge(x, Math.min(depth, y0 + vy * dt), near)) vy = 0.0;
        } else if (tryPose(swim, bodies, scene.cols)) {
            vy = 0.0;
            setState(EXPLORE);
        } else if (stateT > 6) {   // pas la place de s'allonger ici : un peu plus haut ou plus bas
            depth = clamp(depth + (rng.random() < 0.5 ? -3 : 3), lo, hi);
            stateT = 0.0;
        }
    }

    private void doExplore(double dt, Scene scene, Env env, List<Body> bodies) {
        exploreT -= dt;
        List<Body> near = only(around(bodies, 60), Body.JELLY, Body.STATIC, Body.VISITOR);
        if (!hasGoal) lookForChest(scene);
        double v;
        if (hasGoal) {
            v = visitChest(dt, scene, near);
        } else {
            v = cruise(near, dir * speed * env.speed(), 5.0, vyMax);
            if ((dir > 0 && x + w > scene.cols - 3) || (dir < 0 && x < 3)) {
                dir = -dir;       // demi-tour au bord de l'aquarium
            }
            wanderIn -= dt;
            if (wanderIn <= 0) {  // il change de profondeur de temps en temps
                wanderIn = rng.uniform(7, 14);
                double y = rng.uniform(lo, hi);
                if (bandFree(near, x, x + w, vx, y + topOff - MV, y + botOff + MV, 3.0, 1.5, null)) {
                    yTarget = y;
                }
            }
        }
        vx = approach(vx, v, 3.0 * dt);
        double want = clamp((yTarget - y0) * 1.2, -vyMax, vyMax);
        vy = approach(vy, want, 2.0 * dt);
        int moved = moveTo(x + vx * dt, y0, near);
        if ((moved & 1) == 0) vx = 0.0;
        if (vy != 0) {   // il ne monte ni ne descend sur un poisson : il attend qu'il se pousse
            List<Body> fish = only(around(bodies, 2), Body.FISH, Body.FISH, Body.FISH);
            if (!nudge(x, y0 + vy * dt, near, fish)) vy = 0.0;
        }
        scareFish(dt, scene);
        if (exploreT <= 0 && !hasGoal && tryPose(vert, bodies, scene.cols)) {
            vx = vy = 0.0;
            setState(REMONTEE);
        }
    }

    private void lookForChest(Scene scene) {
        Chest chest = scene.chest;
        if (chestDone || chest.isOpen() || exploreT < 15) return;
        Body cb = chest.hitbox;
        double ahead = (cb.cx() - (x + w / 2.0)) * dir;
        double gx = cb.cx() - w / 2.0, gy = cb.y0 - 1.0 - botOff;
        if (0 < ahead && ahead < 50 && lo <= gy && gy <= hi && 1 <= gx && gx <= scene.cols - w - 1) {
            hasGoal = true;
            goalX = gx;
            goalY = gy;
            hover = 0.0;
            stateT = 0.0;
        }
    }

    /** Il vient flotter au-dessus du coffre, l'ouvre, admire le trésor, puis repart. */
    private double visitChest(double dt, Scene scene, List<Body> near) {
        double gx = goalX, gy = goalY;
        Chest chest = scene.chest;
        yTarget = gy;
        double v = clamp(gx - x, -speed, speed);
        if (Math.abs(gx - x) > 1.0) dir = gx > x ? 1 : -1;
        Body b = firstContact(near, v, 3.0);
        if (b != null) v = brake(b, v);
        if (Math.abs(gx - x) < 1.0 && Math.abs(gy - y0) < 0.5) {
            hover += dt;
            if (hover > 1.0 && !chestDone) {
                chestDone = true;
                if (chest.open()) {
                    scene.attract(chest, 2);
                    setMark('!', 2.5);
                }
            }
            if (hover > 7.0) hasGoal = false;
        } else if (stateT > 25) {      // il n'y arrive pas : tant pis
            hasGoal = false;
            chestDone = true;
        }
        return v;
    }

    /** Un poisson timide, juste devant lui, sursaute et file. */
    private void scareFish(double dt, Scene scene) {
        scareIn -= dt;
        if (scareIn > 0) return;
        scareIn = rng.uniform(3.0, 6.0);
        double mid = x + w / 2.0;
        for (Fish f : scene.fish) {
            if (f.mode != Fish.SWIM || f.angler) continue;
            Body fb = f.hitbox;
            double ahead = (fb.cx() - mid) * dir;
            if (w / 2.0 < ahead && ahead < w / 2.0 + 12 && fb.y0 < y0 + h + 2 && y0 - 2 < fb.y1) {
                if (rng.random() < 0.5) f.startle(mid, fb.cy() < y0 + h / 2.0);
                return;
            }
        }
    }

    private void doRemontee(double dt, Scene scene, List<Body> bodies) {
        List<Body> near = around(bodies, 3);
        if (y0 > lo + 0.02) {
            vy = approach(vy, -1.3, 2.0 * dt);
            if (!nudge(x, Math.max(lo, y0 + vy * dt), near)) vy = 0.0;
        } else {   // tout en haut, il n'y a plus personne au-dessus de lui
            setState(SORTIE);
        }
    }

    /** Il sort de l'eau (petite éclaboussure) et disparaît par le haut. */
    private void doSortie(double dt, Scene scene) {
        vy = approach(vy, -3.0, 4.0 * dt);
        y0 += vy * dt;
        if (!out && y0 + h < scene.levelAt(x + w / 2.0)) {
            out = true;
            scene.splash(x + w / 2.0, 0.6);
        }
        if (y0 + h < -0.5) done = true;
    }

    /** Toutes les quelques secondes, une colonne de bulles s'échappe du détendeur. */
    private void breathe(double dt, Scene scene) {
        int hx;
        double hy;
        if (pose == swim) {
            hx = iround(x) + (dir > 0 ? w - 2 : 1);
            hy = y0 + 0.5;
        } else {
            hx = iround(x) + 2;
            hy = y0 - 0.5;
        }
        if (hy < scene.levelAt(hx) + 1.0) return;   // la tête est hors de l'eau
        bubbleIn -= dt;
        if (bubbleIn <= 0) {
            bubbleIn = rng.uniform(2.5, 4.0);
            // deux ou trois bulles en chapelet, jamais côte à côte
            int n = rng.randint(2, 3);
            for (int k = 0; k < n; k++) scene.bubbles.add(new Bubble(hx + k % 2, hy - k * 1.4, rng));
        }
    }

    @Override
    boolean gone(int cols) {
        return done;
    }

    @Override
    void draw(Grid g, Env env, double t) {
        boolean r = dir > 0;
        String[][] frames = r ? right : left;
        String[][] cmaps = r ? cmapR : cmapL;
        boolean moving = Math.abs(vx) > 0.4 || Math.abs(vy) > 0.4;
        int k = ((int) (t * (moving ? anim : 0.7))) % frames.length;
        int x0 = iround(x), yy = y(t);
        Draw.sprite(g, env, frames[k], x0, yy, (key, row) -> Sprites.diverColor(key), 1.0, 0.0, null, cmaps[k]);
        // la lampe : discrète le jour, elle fait un vrai faisceau la nuit
        double s = 0.12 + 0.68 * env.glow();
        if (pose == swim) {
            int lx = x0 + (r ? lampC + 1 : w - 2 - lampC);
            double tilt = 0.3 + 0.2 * Math.sin(t * 0.45 + sweep);   // il balaie lentement
            g.beam(lx, yy + lampR, 24, Sprites.LAMP_LIGHT, s, r ? tilt : Math.PI - tilt, 0.32, 0);
        } else if (state == DESCENTE || state == REMONTEE) {
            boolean down = state == DESCENTE;
            g.beam(x0 + 2, yy + (down ? h : -1), 18, Sprites.LAMP_LIGHT, 0.8 * s,
                    down ? Math.PI / 2 : -Math.PI / 2, 0.3, 0);
        }
    }
}
