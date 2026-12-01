package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.List;

import static fr.aquarium.tv.Phys.MV;
import static fr.aquarium.tv.Phys.STOP_GAP;
import static fr.aquarium.tv.Phys.approach;
import static fr.aquarium.tv.Phys.bandFree;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.iround;

/**
 * Poisson. Il nage sans traverser les autres, fuit le requin, mange, et va voir de plus près ce qui
 * l'intrigue : tortue, sous-marin, plongeur, méduse, crabe, coffre ouvert, gros poisson, lumière
 * d'une baudroie, ou un poisson de son espèce avec qui il fait un bout de chemin.
 *
 * La baudroie (la nuit seulement) rôde au fond ; sa lumière attire les petits poissons, qui
 * sursautent quand elle s'allume d'un coup.
 */
final class Fish extends Swimmer {
    static final int SWIM = 0, FLEE = 1, STARTLE = 2, FOOD = 3, VISIT = 4, MEET = 5, PAIR = 6;
    /** Sortes de visite. */
    static final int NONE = -1, LOOK = 0, ESCORT = 1, MEET_K = 2;

    final int species;
    final boolean angler;
    final String[] right, left;
    final int h, mrow;
    final Rng rng;
    int face;
    final double z, dim, speed;
    int body, accent;
    final double amp, bobF, phase;
    int lureR, lureC;
    double flash;

    int mode = SWIM;
    double modeT;
    Ent target;           // ce qu'il va voir, ou son partenaire
    int goalKind, goalSide;  // visite : où se placer par rapport à la cible
    double goalOff;
    double meetGx, meetGy;   // rencontre : sa place, face à l'autre
    int meetFace;
    double pairOff;          // nage à deux : décalage vertical du suiveur
    boolean arrived, leader;
    double timer, kiss;
    Detour detour;
    double blocked;
    boolean hasFaceWant;
    int faceWant;
    double curiousIn, socialIn;
    Flake food;
    double bubbleIn, turnIn, flee, full;
    int eaten;

    private double oVx, oVyMax, oAcc;            // sortie des comportements
    private double gX, gY, gVx;                  // sortie de visitGoal
    private int gLook;                           // 0 : pas de sens de regard
    private final Draw.ColorOf colorOf = this::colorOf;

    static final class Detour {
        final Body ob;
        final int side;
        double t;

        Detour(Body ob, int side, double t) {
            this.ob = ob;
            this.side = side;
            this.t = t;
        }
    }

    Fish(Rng rng, Scene scene, boolean onscreen, int species) {
        if (species < 0) species = rng.weighted(Sprites.SPECIES_WEIGHTS);
        this.species = species;
        this.rng = rng;
        angler = species == Sprites.ANGLER;
        Sprites.Species sp = Sprites.FISH_SPECIES[species];
        String[] art = sp.art;
        Sprites.Oriented o = Sprites.orient(new String[][]{art});
        right = o.right[0];
        left = o.left[0];
        w = o.w;
        h = art.length;
        mrow = Sprites.mouthRow(art);
        dir = rng.sign();   // sens de nage voulu
        face = dir;         // sens dans lequel il est dessiné
        z = angler ? rng.uniform(0.5, 1.0) : rng.random();
        boolean far = z < 0.4;
        dim = far ? 0.6 : 1.0;
        speed = rng.uniform(sp.vmin, sp.vmax) * (far ? 0.7 : 1.0);
        body = rng.pick(Sprites.FISH_COLORS);
        accent = rng.pick(Sprites.FISH_COLORS);
        amp = rng.uniform(0.2, 0.8);   // ondulation verticale
        bobF = rng.uniform(0.3, 0.9);
        phase = rng.uniform(0, 6.28);
        topOff = -amp;
        botOff = h + amp;
        lo = scene.waterTop + 1 + amp;
        hi = Math.max(lo, scene.floorY - h - amp);
        if (angler) {   // elle reste dans la moitié basse, et garde ses couleurs sombres
            lo = Math.min(hi, Math.max(lo, (scene.waterTop + scene.floorY) / 2.0 - 2));
            body = accent = Sprites.ANGLER_COLOR;
            for (int r = 0; r < right.length; r++) {
                int c = right[r].indexOf('*');
                if (c >= 0) {
                    lureR = r;
                    lureC = c;
                    break;
                }
            }
        }
        y0 = yTarget = rng.uniform(lo, hi);
        if (onscreen) {
            x = rng.uniform(0, scene.cols - w);
        } else {
            x = dir > 0 ? -w - rng.uniform(1, 10) : scene.cols + rng.uniform(1, 10);
        }
        vx = dir * speed;
        vy = 0.0;
        curiousIn = rng.uniform(10, 40);
        socialIn = rng.uniform(20, 60);
        bubbleIn = rng.uniform(2, 8);
        turnIn = rng.uniform(8, 30);
        hitbox = new Body(this, Body.FISH, false);
        refresh();
    }

    @Override
    int face() {
        return face;
    }

    @Override
    boolean isAngler() {
        return angler;
    }

    // --- apparence ---------------------------------------------------------------
    int colorOf(char ch, int row) {
        if (Sprites.EYE_CHARS.indexOf(ch) >= 0) return Sprites.EYE_COLOR;
        if (angler) {
            if (ch == '*') return flash > 0 ? Sprites.ZAP_COLOR : Sprites.LURE_COLOR;
            if (ch == 'V' || ch == '^') return Sprites.ANGLER_TEETH;
        }
        return Sprites.ACCENT_CHARS.indexOf(ch) >= 0 ? accent : body;
    }

    int y(double t) {
        return iround(y0 + Math.sin(t * bobF + phase) * amp);
    }

    double mouthX() {
        return face > 0 ? x + w : x - 1;
    }

    double mouthY() {
        return y0 + mrow;
    }

    /** Ligne que l'on vient regarder : la lumière de la baudroie, sinon la bouche. */
    @Override
    double focusRow() {
        return y0 + (angler ? lureR : mrow);
    }

    @Override
    int[] markPos(double t) {
        return new int[]{iround(x) + (face > 0 ? w - 1 : 0), y(t) - 1};
    }

    @Override
    boolean gone(int cols) {
        return (dir > 0 && x > cols + 1) || (dir < 0 && x < -w - 1);
    }

    void draw(Grid g, Env env, double t) {
        String[] lines = face > 0 ? right : left;
        if (!angler) {
            Draw.sprite(g, env, lines, iround(x), y(t), colorOf, dim, 0.0);
            Draw.wiggle(g, lines, iround(x), y(t), face, t, phase);
            return;
        }
        // la baudroie : seule sa lumière brille, et elle éclaire sa propre tête
        Draw.sprite(g, env, lines, iround(x), y(t), colorOf, dim, 1.0, "*", null);
        Draw.wiggle(g, lines, iround(x), y(t), face, t * 0.6, phase, Draw.WIGGLE_AMP * 0.7);
        int lx = iround(x) + (face > 0 ? lureC : w - 1 - lureC);
        int ly = y(t) + lureR;
        if (flash > 0) {
            g.light(lx, ly, 11, Sprites.ZAP_COLOR, 1.0);
        } else {
            double pulse = 0.8 + 0.2 * Math.sin(t * 1.7 + phase);
            g.light(lx, ly, 8.5, Sprites.LURE_COLOR, 0.6 * pulse * Math.max(0.35, env.glow()));
        }
    }

    // --- boucle ------------------------------------------------------------------
    void update(double dt, Scene scene, Env env, List<Body> bodies) {
        double sp = speed * env.speed();
        if (Draw.WIGGLE) sp *= 1 + Draw.SURGE * Math.sin(scene.t * Draw.SURGE_RATE + phase);   // coups de nageoire
        flee -= dt;
        full -= dt;
        modeT += dt;
        socialIn -= dt;
        if (angler) flash -= dt;
        tickMark(dt);
        List<Body> near = around(bodies, 50);

        watchShark(scene);
        if (mode != FLEE && mode != STARTLE && !angler) lookForFood(scene);
        if (mode == SWIM && !angler) {
            curiousIn -= dt * env.speed();
            if (curiousIn <= 0) getCurious(scene, env);
        }

        hasFaceWant = false;
        switch (mode) {
            case FLEE: doFlee(dt, near, sp); break;
            case STARTLE: doStartle(dt, near, sp); break;
            case FOOD: doFood(dt, scene, near, sp); break;
            case VISIT: doVisit(dt, scene, near, sp); break;
            case MEET: doMeet(dt, scene, near, sp); break;
            case PAIR: doPair(dt, env, near, sp); break;
            default: doSwim(dt, scene, env, near, sp); break;
        }
        double vyMax = oVyMax;

        // Mouvement : accélération douce, puis déplacement sans chevaucher personne
        vx = approach(vx, oVx, oAcc * dt);
        if (hurry) {
            vyMax = Math.max(vyMax, 2.5);
            if (Math.abs(yTarget - y0) < 0.1) hurry = false;
        }
        double want = clamp((yTarget - y0) * 2.0, -vyMax, vyMax);
        vy = approach(vy, want, 10.0 * dt);
        if (!unstick(near, dt, 8.0)) {
            int moved = moveTo(x + vx * dt, y0 + vy * dt, near);
            if ((moved & 1) == 0) vx = 0.0;
            if ((moved & 2) == 0) vy = 0.0;
        }
        refresh();

        if (hasFaceWant) {
            face = faceWant;
        } else if (Math.abs(vx) > 0.8) {
            face = vx > 0 ? 1 : -1;
        }

        bubbleIn -= dt * env.bubbles();
        if (bubbleIn <= 0) {
            bubbleIn = rng.uniform(3, 9);
            scene.bubbles.add(new Bubble(iround(mouthX()), iround(mouthY()), rng));
        }
    }

    private void out(double v, double vyMax, double acc) {
        oVx = v;
        oVyMax = vyMax;
        oAcc = acc;
    }

    private void setFaceWant(int f) {
        hasFaceWant = true;
        faceWant = f;
    }

    void endMode() {
        endMode(Double.NaN, Double.NaN);
    }

    /** Revient à la nage normale et libère le partenaire éventuel. */
    void endMode(double cdLo, double cdHi) {
        Ent p = target;
        if (mode == MEET || mode == PAIR) {
            socialIn = rng.uniform(90, 200);
            if (p instanceof Fish) {
                Fish f = (Fish) p;
                if (f.target == this && (f.mode == MEET || f.mode == PAIR)) {
                    f.target = null;
                    f.detour = null;
                    f.leader = false;
                    f.kiss = 0.0;
                    f.mode = SWIM;
                    f.modeT = 0.0;
                    f.dir = f.face;
                    f.socialIn = f.rng.uniform(90, 200);
                    f.curiousIn = Math.max(f.curiousIn, f.rng.uniform(30, 80));
                }
            }
        }
        mode = SWIM;
        modeT = 0.0;
        target = null;
        detour = null;
        food = null;
        arrived = leader = false;
        kiss = 0.0;
        dir = face;
        if (!Double.isNaN(cdLo)) curiousIn = rng.uniform(cdLo, cdHi);
    }

    // --- danger et repas -----------------------------------------------------------
    private void watchShark(Scene scene) {
        Visitor shark = scene.shark();
        if (shark == null) return;
        double dx = (x + w / 2.0) - (shark.x + shark.w / 2.0);
        double dy = (y0 + h / 2.0) - (shark.y0 + shark.h / 2.0);
        if (Math.abs(dx) < 28 && Math.abs(dy) < 8) {
            if (mode != FLEE) {   // « ! » et esquive vers le haut ou le bas
                endMode();
                mode = FLEE;
                setMark('!', 1.8);
                yTarget = clamp(y0 + (dy >= 0 ? 6 : -6), lo, hi);
                hurry = true;
            }
            flee = 2.5;
            dir = dx >= 0 ? 1 : -1;
        }
    }

    private void lookForFood(Scene scene) {
        if (mode == FOOD) {
            Flake f = food;
            if (full <= 0 && scene.food.contains(f) && f.rest <= 0 && modeT < 8) return;
            boolean timeout = modeT >= 8;
            endMode();
            full = Math.max(full, timeout ? 3.0 : 0.4);
            return;
        }
        if (full > 0) return;
        Flake f = nearestFood(scene);
        if (f != null) {
            endMode();
            mode = FOOD;
            food = f;
        }
    }

    /** Paillette la plus proche qui tombe encore (celles posées sont pour le crabe). */
    private Flake nearestFood(Scene scene) {
        if (scene.food.isEmpty()) return null;
        double mx = mouthX(), my = mouthY();
        Flake best = null;
        double bestD = 45.0 * 45.0;
        for (Flake f : scene.food) {
            if (f.rest > 0) continue;
            double ddy = (f.y - my) * 2.2;
            double d = (f.x - mx) * (f.x - mx) + ddy * ddy;
            if (d < bestD) {
                best = f;
                bestD = d;
            }
        }
        return best;
    }

    // --- comportements (vitesse voulue, vitesse verticale max, accélération) -----
    private void doSwim(double dt, Scene scene, Env env, List<Body> near, double sp) {
        turnIn -= dt;
        if (turnIn <= 0) {   // demi-tour ou changement de profondeur
            turnIn = rng.uniform(10, 35);
            // au lever du jour, la baudroie ne fait plus demi-tour : elle s'en va
            boolean leaving = angler && env.glow() < 0.4;
            if (4 < x && x < scene.cols - w - 4 && rng.random() < 0.4 && !leaving) dir = -dir;
            double y = rng.uniform(lo, hi);
            if (bandFree(near, x, x + w, dir * sp, y + topOff - MV, y + botOff + MV, 2.5, 1.5, null)) {
                yTarget = y;
            }
        }
        out(steer(dt, near, dir * sp, 2.5), 0.8, 10.0);
    }

    private void doFlee(double dt, List<Body> near, double sp) {
        if (flee <= 0) endMode();
        out(steer(dt, near, dir * sp * 2.4, 1.5), 3.0, 30.0);
    }

    private void doStartle(double dt, List<Body> near, double sp) {
        timer -= dt;
        if (timer <= 0) endMode();
        out(steer(dt, near, dir * Math.max(sp * 2.2, 9.0), 1.5), 3.0, 40.0);
    }

    private void doFood(double dt, Scene scene, List<Body> near, double sp) {
        Flake f = food;
        int want = f.x >= x + w / 2.0 ? 1 : -1;
        double gx = want > 0 ? f.x - w : f.x + 1;
        double v = seek(near, gx, f.y - mrow, 0.0, Math.max(sp, 4.0) * 1.5, dt, 1.5);
        if (Math.abs(gx - x) < 3) setFaceWant(want);
        double mx = want > 0 ? x + w : x - 1, my = y0 + mrow;
        if (Math.abs(f.x - mx) < 1.0 && Math.abs(f.y - my) < 1.0) {
            scene.eat(f);
            eaten += 1;
            endMode();
            yTarget = y0;
            if (eaten >= rng.randint(3, 6)) {
                full = rng.uniform(40, 90);
                eaten = 0;
            }
        }
        out(v, 4.0, 25.0);
    }

    private void doVisit(double dt, Scene scene, List<Body> near, double sp) {
        Ent T = target;
        int kind = goalKind;
        if (!T.alive || visitOver(T, scene)) {
            endMode(30, 90);
            out(dir * sp, 0.8, 10.0);
            return;
        }
        visitGoal();
        double gx = gX, gy = gY;
        int look = gLook;
        double v = seek(near, gx, gy, gVx, Math.max(sp * 1.4, 4.0), dt, 1.5);
        if (!arrived) {
            if (Math.abs(gx - x) < 1.5 && Math.abs(clamp(gy, lo, hi) - y0) < 1.0) {
                arrived = true;
                if (T == scene.crab) {   // le crabe n'aime pas qu'on le regarde de si près
                    scene.crab.snap = 1.6;
                    timer = 1.1;
                }
            } else if (modeT > 15) {    // trop loin, ou chemin bloqué : il laisse tomber
                endMode(20, 60);
            }
            out(v, 2.0, 12.0);
            return;
        }
        if (look != 0) setFaceWant(look);
        timer -= dt;
        if (timer <= 0) {
            if (T == scene.crab) {
                startle(T.hitbox.cx(), true);          // clac ! il file
            } else if (T.isAngler()) {
                ((Fish) T).flash = 0.7;                // la lumière s'allume d'un coup : sursaut !
                startle(T.hitbox.cx(), true);
            } else if (kind == LOOK && T instanceof Jelly && rng.random() < 0.5) {
                ((Jelly) T).zap = 0.6;                 // piqué par la méduse
                startle(T.hitbox.cx(), true);
            } else {
                endMode(30, 90);
                if (kind == LOOK && look != 0) {
                    dir = -look;                       // il repart dans l'autre sens
                } else if (rng.random() < 0.5) {
                    dir = -dir;
                }
            }
        }
        out(v, 2.0, 12.0);
    }

    private void doMeet(double dt, Scene scene, List<Body> near, double sp) {
        Fish p = target instanceof Fish ? (Fish) target : null;
        if (p == null || !p.alive || p.mode != MEET || p.target != this || modeT > 15) {
            endMode(30, 90);
            out(dir * sp, 0.8, 10.0);
            return;
        }
        double gx = meetGx, gy = meetGy;
        int fc = meetFace;
        if (kiss > 0) {   // face à face : petit cœur
            kiss -= dt;
            setFaceWant(fc);
            if (leader && kiss <= 0) startPair();
            out(clamp((gx - x) * 1.5, -1.0, 1.0), 0.8, 8.0);
            return;
        }
        double v = seek(near, gx, gy, 0.0, Math.max(sp, 3.0), dt, 1.5);
        if (Math.abs(gx - x) < 4) setFaceWant(fc);
        arrived = Math.abs(gx - x) < 1.2 && Math.abs(gy - y0) < 0.8;
        if (leader && arrived && p.arrived) {
            kiss = p.kiss = 2.6;
            Fish l = fc > 0 ? this : p;
            int hx = iround(l.x + l.w);   // entre les deux bouches
            int hy = iround(Math.min(y0 + mrow, p.y0 + p.mrow)) - 1;
            scene.effects.add(new Heart(hx, hy, 0.0));
            scene.effects.add(new Heart(hx + 1, hy, 0.8));
        }
        out(v, 1.5, 12.0);
    }

    private void doPair(double dt, Env env, List<Body> near, double sp) {
        Fish p = target instanceof Fish ? (Fish) target : null;
        if (p == null || !p.alive || p.mode != PAIR || p.target != this) {
            endMode(30, 90);
            out(dir * sp, 0.8, 10.0);
            return;
        }
        if (leader) {
            timer -= dt;
            if (timer <= 0) {        // chacun reprend sa route
                endMode(40, 120);
                out(dir * sp, 0.8, 10.0);
                return;
            }
            double v = Math.min(speed, p.speed) * env.speed() * 0.9;
            out(steer(dt, near, dir * v, 2.5), 0.8, 10.0);
            return;
        }
        // le suiveur se tient juste derrière le meneur
        double gx = p.face > 0 ? p.x - w - 2.5 : p.x + p.w + 2.5;
        double gy = p.y0 + p.mrow - mrow + pairOff;
        double v = seek(near, gx, gy, p.vx, Math.max(sp * 1.6, 5.0), dt, 1.5);
        if (Math.abs(gx - x) < 4) setFaceWant(p.face);
        dir = p.dir;
        out(v, 1.5, 14.0);
    }

    // --- curiosité -----------------------------------------------------------------
    private final List<Double> optW = new ArrayList<>();
    private final List<Integer> optK = new ArrayList<>();
    private final List<Ent> optT = new ArrayList<>();
    private double optCx, optCy;

    private void option(double weight, int kind, Ent T) {
        Body b = T.hitbox;
        double dist = Math.abs(b.cx() - optCx) + 2.0 * Math.abs(b.cy() - optCy);
        if (dist < 100) {
            optW.add(weight * 40.0 / (40.0 + dist));
            optK.add(kind);
            optT.add(T);
        }
    }

    /** Regarde autour de lui et va voir ce qui l'intrigue (ou rien du tout). */
    private void getCurious(Scene scene, Env env) {
        curiousIn = rng.uniform(15, 40);
        if (!scene.onScreen(this)) return;
        optCx = x + w / 2.0;
        optCy = y0 + h / 2.0;
        optW.clear();
        optK.clear();
        optT.clear();
        optW.add(2.0);   // souvent, rien ne l'intéresse
        optK.add(NONE);
        optT.add(null);
        double glow = env.glow();

        for (Visitor v : scene.visitors) {
            if ((v.kind.equals("tortue") || v.kind.equals("sousmarin")) && scene.onScreen(v)) {
                boolean turtle = v.kind.equals("tortue");
                if (scene.fans(v) < (turtle ? 3 : 3 + (glow > 0.5 ? 1 : 0))) {
                    // le sous-marin attire surtout la nuit, avec ses hublots allumés
                    option(turtle ? 4.0 : 2.5 + 4.0 * glow, ESCORT, v);
                }
            } else if (v instanceof Diver && ((Diver) v).state == Diver.EXPLORE && scene.onScreen(v)) {
                if (scene.fans(v) < 3) option(3.5 + 2.5 * glow, ESCORT, v);   // sa lampe attire
            }
        }
        for (Jelly j : scene.jellies) {
            if (scene.onScreen(j) && j.scared <= 0 && scene.fans(j) == 0) option(2.0, LOOK, j);
        }
        Chest chest = scene.chest;
        if (chest.isOpen() && scene.fans(chest) < 3) option(4.0, LOOK, chest);
        Crab crab = scene.crab;
        if (h <= 3 && crab.snap <= 0 && scene.fans(crab) == 0) option(1.2, LOOK, crab);
        for (Fish f : scene.fish) {
            if (f == this || f.mode != SWIM || !scene.onScreen(f)) continue;
            if (f.angler) {   // la petite lumière dans le noir intrigue les petits poissons
                if (h <= 3 && glow > 0.5 && scene.fans(f) == 0) option(4.0, LOOK, f);
                continue;
            }
            if (f.species == species && socialIn <= 0 && f.socialIn <= 0) {
                option(2.5, MEET_K, f);
            } else if (f.w >= w + 6 && scene.fans(f) == 0) {
                option(1.0, ESCORT, f);
            }
        }
        double sum = 0;
        for (double ow : optW) sum += ow;
        double r = rng.uniform(0, sum);
        int pick = optW.size() - 1;
        for (int i = 0; i < optW.size(); i++) {
            r -= optW.get(i);
            if (r <= 0) {
                pick = i;
                break;
            }
        }
        int kind = optK.get(pick);
        Ent T = optT.get(pick);
        if (kind == MEET_K) {
            startMeet((Fish) T, scene);
        } else if (kind != NONE) {
            startVisit(T, kind, scene);
        }
    }

    /**
     * Part voir T de plus près : ESCORT nage au-dessus ou au-dessous de lui, LOOK s'arrête à côté
     * pour le regarder. False s'il n'y a pas de place.
     */
    boolean startVisit(Ent T, int kind, Scene scene) {
        Body b = T.hitbox;
        double mid = y0 + h / 2.0;
        Ent oldTarget = target;
        int oldKind = goalKind, oldSide = goalSide;
        double oldOff = goalOff;
        target = T;
        double off;
        int[] sides;
        if (kind == ESCORT) {
            off = rng.uniform(0.1, 0.9) * Math.max(0.0, (b.x1 - b.x0) - w);
            sides = mid < b.cy() ? new int[]{-1, 1} : new int[]{1, -1};
        } else if (T.isAngler()) {
            off = 0.0;
            sides = new int[]{T.face()};   // devant sa tête, face à la lumière
        } else {
            off = 0.0;
            sides = x + w / 2.0 < b.cx() ? new int[]{-1, 1, 0} : new int[]{1, -1, 0};
        }
        boolean found = false;
        int foundSide = 0;
        for (int side : sides) {
            goalKind = kind;
            goalSide = side;
            goalOff = off;
            visitGoal();
            if (lo <= gY && gY <= hi && (kind == ESCORT || scene.placeFree(this, gX, gY, T))) {
                found = true;
                foundSide = side;
                break;
            }
        }
        target = oldTarget;
        goalKind = oldKind;
        goalSide = oldSide;
        goalOff = oldOff;
        if (!found) return false;
        endMode();
        mode = VISIT;
        target = T;
        goalKind = kind;
        goalSide = foundSide;
        goalOff = off;
        timer = kind == ESCORT ? rng.uniform(10, 25) : rng.uniform(3.5, 6.0);
        if (T == scene.chest) timer = 99.0;   // il reste jusqu'à ce que le coffre se referme
        setMark('?', 1.8);
        return true;
    }

    /** Position visée près de la cible : gX, gY, vitesse de la cible gVx, sens du regard gLook. */
    private void visitGoal() {
        Ent T = target;
        Body b = T.hitbox;
        if (goalKind == ESCORT) {   // au-dessus ou au-dessous, dans le même sens
            gX = b.x0 + goalOff;
            gY = goalSide < 0 ? b.y0 - 0.4 - botOff : b.y1 + 0.4 - topOff;
            gVx = b.vx;
            gLook = T.face();
            return;
        }
        if (goalSide == 0) {        // au-dessus (quand les côtés sont encombrés)
            gX = b.cx() - w / 2.0;
            gY = b.y0 - 0.4 - botOff;
            gVx = b.vx;
            gLook = 0;
            return;
        }
        gX = goalSide < 0 ? b.x0 - STOP_GAP - 0.3 - w : b.x1 + STOP_GAP + 0.3;
        gY = T.focusRow() - mrow;
        gVx = b.vx;
        gLook = -goalSide;
    }

    /** La visite s'arrête d'elle-même : coffre refermé, cible qui s'en va… */
    private boolean visitOver(Ent T, Scene scene) {
        if (T == scene.chest) return !scene.chest.isOpen();
        if (T instanceof Jelly) return ((Jelly) T).scared > 0;
        if (T.isAngler()) return ((Fish) T).mode != SWIM;
        if (T instanceof Diver && ((Diver) T).state != Diver.EXPLORE) {
            return true;   // il remonte : on ne le suit pas jusqu'à la surface
        }
        if (goalKind == ESCORT) {
            Body b = T.hitbox;
            if ((b.vx > 0 && b.x1 > scene.cols - 2) || (b.vx < 0 && b.x0 < 2)) return true;
            if (T instanceof Fish) {
                int m = ((Fish) T).mode;
                if (m == FLEE || m == STARTLE || m == FOOD) return true;
            }
        }
        return false;
    }

    /** Rencontre avec un poisson de la même espèce : ils se rejoignent face à face. */
    private boolean startMeet(Fish other, Scene scene) {
        Fish a = x <= other.x ? this : other;
        Fish b = x <= other.x ? other : this;
        double mx = (a.x + a.w + b.x) / 2;
        double mouth = (a.y0 + a.mrow + b.y0 + b.mrow) / 2;
        double gax = mx - 1.0 - a.w, gay = clamp(mouth - a.mrow, a.lo, a.hi);
        double gbx = mx + 1.0, gby = clamp(mouth - b.mrow, b.lo, b.hi);
        if (!(scene.placeFree(a, gax, gay, b) && scene.placeFree(b, gbx, gby, a))) return false;
        a.endMode();
        a.mode = MEET;
        a.target = b;
        a.meetGx = gax;
        a.meetGy = gay;
        a.meetFace = 1;
        b.endMode();
        b.mode = MEET;
        b.target = a;
        b.meetGx = gbx;
        b.meetGy = gby;
        b.meetFace = -1;
        leader = true;
        setMark('?', 1.8);
        return true;
    }

    /** Après la rencontre, ils nagent ensemble un moment ; l'initiateur mène. */
    private void startPair() {
        Fish p = (Fish) target;
        mode = p.mode = PAIR;
        modeT = p.modeT = 0.0;
        leader = true;
        p.leader = false;
        dir = -meetFace;      // il se retourne et part ; l'autre le suit
        p.dir = dir;
        p.pairOff = rng.pick(new double[]{-1.0, 0.0, 1.0});   // léger décalage vertical du suiveur
        timer = rng.uniform(15, 40);
    }

    /** Sursaut : « ! » et il file à toute allure. */
    void startle(double fromX, boolean up) {
        endMode(40, 100);
        mode = STARTLE;
        timer = rng.uniform(1.0, 1.5);
        dir = face = x + w / 2.0 >= fromX ? 1 : -1;
        yTarget = clamp(y0 + (up ? -5 : 5), lo, hi);
        hurry = true;
        setMark('!', 1.8);
    }

    // --- pilotage ------------------------------------------------------------------
    /** Nage en couloir ; demi-tour si l'on reste coincé trop longtemps. */
    private double steer(double dt, List<Body> near, double v, double horizon) {
        double o = cruise(near, v, horizon, 2.5);
        Body b = cruiseHit;
        if (b != null && Math.abs(o) < 0.3 * Math.abs(v)) {
            blocked += dt;
            if (blocked > 2.5) {
                dir = -dir;
                blocked = 0.0;
            }
        } else {
            blocked = Math.max(0.0, blocked - dt);
        }
        return o;
    }

    /**
     * Va vers (gx, gy) en suivant une cible qui avance à gvx, et contourne par au-dessus ou
     * au-dessous ce qui se trouve entre le but et lui.
     */
    private double seek(List<Body> near, double gx, double gy, double gvx, double vmax, double dt,
                        double horizon) {
        double v = clamp((gx - x) * 1.8 + gvx, -vmax, vmax);
        gy = clamp(gy, lo, hi);
        double mid = x + w * 0.5, goalMid = gx + w * 0.5;
        Detour d = detour;
        if (d != null) {
            Body ob = d.ob;
            d.t -= dt;
            boolean gone = ob.ent != null && !ob.ent.alive;
            boolean passed = goalMid > ob.cx() ? x >= ob.x1 + 1.0 : x + w <= ob.x0 - 1.0;
            boolean between = (goalMid - ob.cx()) * (ob.cx() - mid) > 0;
            if (gone || passed || !between || d.t <= 0) detour = d = null;
        }
        Body b = firstContact(near, v, horizon);
        if (b != null && d == null) {
            boolean inWay = gy + topOff < b.y1 && b.y0 < gy + botOff;
            boolean between = (goalMid - b.cx()) * (b.cx() - mid) > 0;
            if (inWay && between) {
                double y = pickLane(b, near, v, horizon, 2.5, gy);
                if (!Double.isNaN(y)) detour = d = new Detour(b, y < b.cy() ? -1 : 1, 6.0);
            }
        }
        if (d != null) {
            Body ob = d.ob;
            double y = d.side < 0 ? ob.y0 - MV - botOff - 0.01 : ob.y1 + MV - topOff + 0.01;
            if (lo <= y && y <= hi) {
                gy = y;
                hurry = true;
            } else {
                detour = null;
            }
        }
        yTarget = gy;
        if (b != null) v = brake(b, v);
        return v;
    }
}
