package fr.aquarium.tv;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import static fr.aquarium.tv.Phys.GAP;
import static fr.aquarium.tv.Phys.MV;
import static fr.aquarium.tv.Phys.bandFree;
import static fr.aquarium.tv.Phys.clamp;
import static fr.aquarium.tv.Phys.overlap;

/** Composition de la scène : décor, événements, interactions et ordre de dessin (scene.py). */
final class Scene {
    static final int BANC = 0, MEDUSE = 1, TORTUE = 2, SOUSMARIN = 3, REQUIN = 4, PLONGEUR = 5,
            BAUDROIE = 6, COFFRE = 7, REPAS = 8;
    static final String[] EVENT_NAMES = {"banc de poissons", "méduses", "tortue", "sous-marin",
            "requin", "plongeur", "baudroie des abysses", "coffre au trésor", "repas"};
    // Délai avant la première apparition, puis entre deux apparitions (secondes)
    private static final double[][] FIRST = {{15, 60}, {40, 120}, {120, 300}, {200, 500}, {90, 240},
            {100, 300}, {20, 90}, {30, 90}, {150, 400}};
    private static final double[][] EVERY = {{60, 150}, {150, 360}, {300, 600}, {420, 900},
            {180, 420}, {300, 700}, {150, 400}, {70, 180}, {600, 1100}};
    private static final String[] VISITOR_KINDS = {null, null, "tortue", "sousmarin", "requin", "plongeur"};

    final Rng rng;
    final int cols, rows;
    double t;
    final int surfaceY = 2;    // ligne de repos de la surface ; les vagues vont de 0 à 3
    final int waterTop = 3;
    final int sandH = 3;
    final int sandTop, floorY; // floorY : dernière ligne d'eau, où reposent les objets

    // Sable figé
    final int[] sandX, sandY, sandCol;
    final char[] sandCh;
    // Rochers
    final List<String[]> rockArt = new ArrayList<>();
    final List<int[]> rockPos = new ArrayList<>();   // x, y, couleur
    final int diffuserX;
    final Chest chest;
    final List<Body> statics = new ArrayList<>();
    final Crab crab;
    final List<Decor.Coral> corals = new ArrayList<>();
    final double[][] rays;
    final List<Decor.Seaweed> seaweeds = new ArrayList<>();
    final double[][] plankton;

    final List<Fish> fish = new ArrayList<>();
    final List<School> schools = new ArrayList<>();
    final List<Jelly> jellies = new ArrayList<>();
    final List<Visitor> visitors = new ArrayList<>();
    final List<Bubble> bubbles = new ArrayList<>();
    final List<Flake> food = new ArrayList<>();
    final List<Heart> effects = new ArrayList<>();
    final List<Splash> splashes = new ArrayList<>();
    double glow = 0.0;   // nuit (0 le jour, 1 la nuit)
    double swell = 1.0;  // force de la houle, qui varie lentement
    final double[] levels;   // hauteur de l'eau, colonne par colonne
    int feedLeft;
    double feedX, feedAcc, spawnIn, diffuserIn;
    final double[] timers = new double[EVENT_NAMES.length];
    final int baseFish;
    List<Body> bodies;

    Scene(int cols, int rows, Long seed) {
        Rng rng = this.rng = new Rng(seed);
        this.cols = cols;
        this.rows = rows;
        sandTop = rows - sandH;
        floorY = sandTop - 1;

        // Sable
        int nt = Math.max(2, cols / 30);
        int ns = sandH * cols + nt;
        sandX = new int[ns];
        sandY = new int[ns];
        sandCol = new int[ns];
        sandCh = new char[ns];
        int k = 0;
        for (int r = 0; r < sandH; r++) {
            for (int x = 0; x < cols; x++) {
                sandX[k] = x;
                sandY[k] = sandTop + r;
                sandCh[k] = rng.pick(r == 0 ? Sprites.SAND_TOP_CHARS : Sprites.SAND_CHARS);
                sandCol[k] = rng.pick(Sprites.SAND_COLORS);
                k++;
            }
        }
        for (int i = 0; i < nt; i++) {
            int j = rng.randrange(0, Sprites.SAND_TREASURE_CHARS.length);
            sandX[k] = rng.randrange(0, cols);
            sandY[k] = sandTop + rng.randrange(0, sandH);
            sandCh[k] = Sprites.SAND_TREASURE_CHARS[j];
            sandCol[k] = Sprites.SAND_TREASURE_COLORS[j];
            k++;
        }

        // Rochers, diffuseur et coffre
        for (int i = 0, n = Math.max(2, cols / 35); i < n; i++) {
            String[] art = rng.pick(Sprites.ROCKS);
            int x = rng.randrange(0, Math.max(1, cols - 10));
            rockArt.add(art);
            rockPos.add(new int[]{x, floorY - art.length + 1, rng.pick(Sprites.ROCK_COLORS)});
        }
        diffuserX = rng.randrange(cols / 5, cols * 4 / 5);
        int chestX = rng.randrange(3, Math.max(4, cols - 14));
        if (Math.abs(chestX - diffuserX) < 14) chestX = (chestX + cols / 2) % Math.max(4, cols - 14);
        chest = new Chest(chestX, floorY);

        // Le décor est solide : les poissons passent au-dessus
        for (int i = 0; i < rockArt.size(); i++) {
            int[] p = rockPos.get(i);
            statics.add(new Body(null, Body.STATIC, p[0], p[1], p[0] + Sprites.maxLen(rockArt.get(i)), floorY + 1));
        }
        statics.add(new Body(null, Body.STATIC, diffuserX, floorY, diffuserX + Sprites.DIFFUSER[0].length(), floorY + 1));
        statics.add(chest.hitbox);

        // Le crabe s'installe d'abord : il garde un coin de sable pour se promener
        crab = new Crab(rng, this);
        crab.settle(rng, statics, cols, 26);

        // Coraux et anémones, entre les rochers et hors du coin du crabe
        List<double[]> taken = new ArrayList<>();
        for (Body b : statics) taken.add(new double[]{b.x0 - 1, b.x1 + 1});
        taken.add(new double[]{crab.minX - 1, crab.maxX + crab.w + 1});
        int nCorals = Math.max(3, cols / 26);
        for (int i = 0; i < nCorals * 25 && corals.size() < nCorals; i++) {
            String[][] frames = rng.random() < 0.3 ? Sprites.ANEMONE_FRAMES : new String[][]{rng.pick(Sprites.CORALS)};
            int w = 0;
            for (String[] f : frames) w = Math.max(w, Sprites.maxLen(f));
            int x = rng.randrange(1, Math.max(2, cols - w - 1));
            boolean clash = false;
            for (double[] tk : taken) {
                if (x < tk[1] && tk[0] < x + w) {
                    clash = true;
                    break;
                }
            }
            if (clash) continue;
            taken.add(new double[]{x - 2, x + w + 2});
            corals.add(new Decor.Coral(frames, x, floorY, rng.pick(Sprites.CORAL_COLORS), rng));
        }

        // Rayons de soleil qui descendent dans l'eau, le jour
        rays = new double[Math.max(2, cols / 40)][];
        for (int i = 0; i < rays.length; i++) rays[i] = new double[]{rng.uniform(0, cols), rng.uniform(0, 6.28)};

        // Algues, qui laissent la place aux coraux
        int waterH = floorY - waterTop;
        int x = rng.randrange(2, 8);
        while (x < cols - 2) {
            Decor.Coral hit = null;
            for (Decor.Coral c : corals) {
                if (c.x - 3 <= x && x <= c.x + c.w) {   // tige sur x et x+1
                    hit = c;
                    break;
                }
            }
            if (hit != null) {
                x = hit.x + hit.w + 1 + rng.randrange(0, 3);
                continue;
            }
            int hmax = Math.max(4, Math.min(16, (int) (waterH * 0.55)));
            seaweeds.add(new Decor.Seaweed(x, rng.randint(3, hmax), rng));
            x += rng.randrange(5, 16);
        }
        // dans le coin du crabe, les algues restent derrière lui
        double lo = crab.minX - 2, hi = crab.maxX + crab.w + 1;
        for (Decor.Seaweed s : seaweeds) if (lo <= s.x && s.x <= hi) s.front = false;

        // Plancton : particules lentes, qui scintillent la nuit
        plankton = new double[cols * rows / 140][];
        for (int i = 0; i < plankton.length; i++) {
            plankton[i] = new double[]{rng.uniform(0, cols), rng.uniform(waterTop, floorY),
                    rng.uniform(-0.3, 0.3), rng.uniform(-0.15, 0.15), rng.uniform(0, 6.28),
                    rng.uniform(0.3, 1.2)};
        }

        levels = new double[cols];
        java.util.Arrays.fill(levels, surfaceY + 0.5);
        for (int i = 0; i < timers.length; i++) timers[i] = rng.uniform(FIRST[i]);

        baseFish = Math.max(6, Math.min(16, cols * rows / 450));
        bodies = collect();
        for (int i = 0; i < baseFish; i++) addFish(bodies, true, -1);
    }

    Visitor shark() {
        for (Visitor v : visitors) if (v.kind.equals("requin")) return v;
        return null;
    }

    List<Swimmer> jelliesAndVisitors() {
        List<Swimmer> out = new ArrayList<>(jellies);
        out.addAll(visitors);
        return out;
    }

    // --- qui est où -----------------------------------------------------------
    /** Toutes les boîtes de collision, à jour. */
    List<Body> collect() {
        List<Body> out = new ArrayList<>(statics);
        for (Fish f : fish) {
            f.refresh();
            out.add(f.hitbox);
        }
        for (Jelly j : jellies) {
            j.refresh();
            out.add(j.hitbox);
        }
        for (Visitor v : visitors) {
            v.refresh();
            out.add(v.hitbox);
        }
        crab.refresh();
        out.add(crab.hitbox);
        return out;
    }

    boolean onScreen(Ent e) {
        Body b = e.hitbox;
        return b.x1 > 1 && b.x0 < cols - 1;
    }

    /** Nombre de poissons venus voir target. */
    int fans(Ent target) {
        int n = 0;
        for (Fish f : fish) if (f.mode == Fish.VISIT && f.target == target) n++;
        return n;
    }

    /** La place (x, y) est-elle visible et libre pour le poisson f ? */
    boolean placeFree(Fish f, double x, double y, Ent ignore) {
        if (x < 0 || x + f.w > cols) return false;
        double top = y + f.topOff, bot = y + f.botOff;
        for (Body b : bodies) {
            if (b == f.hitbox || (ignore != null && b == ignore.hitbox)) continue;
            if (overlap(b, x, top, x + f.w, bot) != 0) return false;
        }
        return true;
    }

    /** e ne touche aucun des autres (avec un peu de marge) ? */
    boolean fits(Swimmer e, List<? extends Swimmer> others) {
        double[] bd = e.bounds();
        for (Swimmer o : others) {
            if (o == e) continue;
            if (overlap(o.hitbox, bd[0], bd[1] - 1, bd[2], bd[3] + 1, 2.0) != 0) return false;
        }
        return true;
    }

    // --- surface -------------------------------------------------------------
    /**
     * Hauteur de l'eau en x (en lignes, 0 en haut de l'écran) : une houle principale aux crêtes un
     * peu pointues, deux plus petites qui la croisent, et les éclaboussures.
     */
    private double level(double x) {
        double d = 0.95 * Math.sin(x * 0.16 - t * 1.4)
                + 0.42 * Math.sin(x * 0.29 + t * 0.9 + 1.7)
                + 0.18 * Math.sin(x * 0.61 - t * 2.5 + 0.4);
        d = swell * (d + 0.18 * d * d - 0.1);   // crêtes pointues, creux plus plats
        for (Splash s : splashes) d += s.disp(x);
        return clamp(surfaceY + 0.5 - d, 0.3, surfaceY + 1.92);
    }

    double levelAt(double x) {
        return levels[Math.min(levels.length - 1, Math.max(0, (int) x))];
    }

    /** Quelqu'un entre dans l'eau, ou en sort. */
    void splash(double x, double big) {
        splashes.add(new Splash(x, levelAt(x), rng, big));
    }

    /** Ajoute un poisson à un endroit libre ; false s'il n'y a pas de place pour l'instant. */
    boolean addFish(List<Body> bodies, boolean onscreen, int species) {
        Fish f = new Fish(rng, this, onscreen, species);
        for (int i = 0; i < 30; i++) {
            double[] bd = f.bounds();
            boolean free = true;
            for (Body b : bodies) {
                if (overlap(b, bd[0] - 1, bd[1] - 0.5, bd[2] + 1, bd[3] + 0.5) != 0) {
                    free = false;
                    break;
                }
            }
            if (free && !onscreen) {   // il entre par le bord : la voie doit être dégagée
                free = bandFree(bodies, bd[0], bd[2], f.vx, bd[1] - MV, bd[3] + MV, 3.0, 1.5, null);
            }
            if (free) {
                fish.add(f);
                bodies.add(f.hitbox);
                return true;
            }
            f.y0 = f.yTarget = rng.uniform(f.lo, f.hi);
            if (onscreen) f.x = rng.uniform(0, cols - f.w);
            f.refresh();
        }
        return false;
    }

    /** Retire ceux qui sont sortis de l'écran (ceux qui les suivaient le verront). */
    private <T extends Swimmer> void keep(List<T> group) {
        for (Iterator<T> it = group.iterator(); it.hasNext(); ) {
            T e = it.next();
            if (e.gone(cols)) {
                e.alive = false;
                it.remove();
            }
        }
    }

    /** Les poissons les plus proches viennent voir (le coffre qui s'ouvre…). */
    void attract(Ent target, int n) {
        bodies = collect();
        final Body b = target.hitbox;
        List<Fish> cands = new ArrayList<>();
        for (Fish f : fish) if (f.mode == Fish.SWIM && onScreen(f)) cands.add(f);
        cands.sort((p, q) -> Double.compare(
                Math.abs(p.hitbox.cx() - b.cx()) + 2 * Math.abs(p.hitbox.cy() - b.cy()),
                Math.abs(q.hitbox.cx() - b.cx()) + 2 * Math.abs(q.hitbox.cy() - b.cy())));
        for (Fish f : cands) {
            if (n <= 0 || Math.abs(f.hitbox.cx() - b.cx()) > 70) break;
            if (f.startVisit(target, Fish.LOOK, this)) n--;
        }
    }

    /** Deux bancs ne se mélangent pas : ils s'écartent en hauteur. */
    private void separateSchools(double dt) {
        for (int i = 0; i < schools.size(); i++) {
            School a = schools.get(i);
            for (int j = i + 1; j < schools.size(); j++) {
                School b = schools.get(j);
                if (Math.abs(a.cx - b.cx) > a.extent() + b.extent() + 30) continue;
                if (a.bandTop() < b.bandBot() && b.bandTop() < a.bandBot()) {
                    double s = a.cy0 >= b.cy0 ? 3.0 * dt : -3.0 * dt;
                    a.cy0 = clamp(a.cy0 + s, a.lo + a.ry, a.hi - a.ry);
                    b.cy0 = clamp(b.cy0 - s, b.lo + b.ry, b.hi - b.ry);
                }
            }
        }
    }

    /**
     * Si deux bancs se croisent quand même (un banc éparpillé par le requin…), celui qui est dessiné
     * en premier passe derrière l'autre.
     */
    private void layerSchools() {
        if (schools.size() < 2) return;
        List<School> order = new ArrayList<>();
        for (School s : schools) if (s.far) order.add(s);
        for (School s : schools) if (!s.far) order.add(s);
        for (int i = 0; i < order.size() - 1; i++) {
            School a = order.get(i);
            Set<Long> cells = null;
            for (int j = i + 1; j < order.size(); j++) {
                School b = order.get(j);
                if (Math.abs(a.cx - b.cx) < a.extent() + b.extent()) {
                    if (cells == null) cells = b.cells(t);
                    else cells.addAll(b.cells(t));
                }
            }
            if (cells != null) a.hideUnder(cells, t);
        }
    }

    // --- événements -----------------------------------------------------------
    boolean canStart(int ev, Env env) {
        if (VISITOR_KIND(ev) != null) return visitors.isEmpty();   // un seul grand visiteur à la fois
        switch (ev) {
            case BAUDROIE: {   // la nuit seulement, et une à la fois
                if (env.glow() <= 0.6) return false;
                for (Fish f : fish) if (f.angler) return false;
                return true;
            }
            case REPAS: return env.glow() < 0.5 && food.isEmpty() && feedLeft == 0;
            case BANC: return schools.size() < 2;
            case MEDUSE: return jellies.size() < 4;
            default: return true;
        }
    }

    private static String VISITOR_KIND(int ev) {
        return ev < VISITOR_KINDS.length ? VISITOR_KINDS[ev] : null;
    }

    /**
     * Déclenche un événement ; renvoie false s'il est déjà en cours, ou si le visiteur n'a pas la
     * place d'entrer sans traverser quelqu'un (on réessaiera).
     */
    boolean trigger(int ev, boolean onscreen) {
        String vk = VISITOR_KIND(ev);
        if (vk != null) {
            for (Visitor v : visitors) if (v.kind.equals(vk)) return false;
            Visitor v;
            switch (ev) {
                case TORTUE: v = new Turtle(rng, this, onscreen); break;
                case SOUSMARIN: v = new Submarine(rng, this, onscreen); break;
                case REQUIN: v = new Shark(rng, this, onscreen); break;
                default: v = new Diver(rng, this, onscreen); break;
            }
            if (!v.enter(this, rng)) return false;   // il n'entre pas par-dessus une méduse
            visitors.add(v);
            return true;
        }
        switch (ev) {
            case BANC: {   // la nuit, souvent des poissons-lanternes
                School s = new School(rng, this, onscreen, rng.random() < 0.7 * glow);
                for (int i = 0; i < 10; i++) {   // pas à la même hauteur qu'un autre banc
                    boolean ok = true;
                    for (School o : schools) {
                        if (!(s.bandBot() <= o.bandTop() || o.bandBot() <= s.bandTop())) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) break;
                    s.pickDepth(rng);
                }
                schools.add(s);
                return true;
            }
            case MEDUSE: {
                Jelly lead = new Jelly(rng, this, onscreen, Double.NaN, Double.NaN, 0);
                boolean ok = false;
                for (int i = 0; i < 10; i++) {
                    if (fits(lead, jelliesAndVisitors())) {
                        ok = true;
                        break;
                    }
                    lead.y0 = lead.yTarget = rng.uniform(lead.lo, lead.hi);
                    lead.refresh();
                }
                if (!ok) return false;   // pas de place pour entrer : ce sera pour plus tard
                List<Jelly> group = new ArrayList<>();
                group.add(lead);
                int extra = rng.randint(0, 2);
                for (int e = 0; e < extra; e++) {
                    for (int tr = 0; tr < 8; tr++) {
                        Jelly j = new Jelly(rng, this, false, lead.x - lead.dir * rng.uniform(10, 24),
                                lead.y0 + rng.uniform(-5, 5), lead.dir);
                        List<Swimmer> others = jelliesAndVisitors();
                        others.addAll(group);
                        if (fits(j, others)) {
                            group.add(j);
                            break;
                        }
                    }
                }
                jellies.addAll(group);
                return true;
            }
            case BAUDROIE: {
                for (Fish f : fish) if (f.angler) return false;
                return addFish(collect(), onscreen, Sprites.ANGLER);
            }
            case COFFRE: {
                if (!chest.open()) return false;
                attract(chest, 3);
                return true;
            }
            case REPAS: {
                feedLeft += rng.randint(18, 28);
                feedX = rng.uniform(cols * 0.2, cols * 0.8);
                return true;
            }
            default:
                return true;
        }
    }

    void eat(Flake f) {
        food.remove(f);
    }

    // --- animation --------------------------------------------------------------
    void update(double dt, Env env) {
        t += dt;
        glow = env.glow();

        // La houle forcit et se calme lentement (un peu plus calme la nuit)
        swell = (1.0 + 0.22 * Math.sin(t * 0.043) + 0.1 * Math.sin(t * 0.11 + 1.3))
                * (0.8 + 0.2 * env.speed());
        for (Splash s : splashes) s.update(dt, this);
        splashes.removeIf(Splash::gone);
        for (int x = 0; x < cols; x++) levels[x] = level(x);

        for (int ev = 0; ev < timers.length; ev++) {
            double rate = ev == MEDUSE ? 1 + 2 * env.glow() : 1;   // plus de méduses la nuit
            timers[ev] -= dt * rate;
            if (timers[ev] <= 0) {
                boolean ok = canStart(ev, env) && trigger(ev, false);
                timers[ev] = ok ? rng.uniform(EVERY[ev]) : rng.uniform(15, 40);
            }
        }

        List<Body> bd = bodies = collect();
        int target = Math.max(3, Phys.pyround(baseFish * env.density()));
        spawnIn -= dt;
        if (fish.size() < target && spawnIn <= 0) {
            spawnIn = addFish(bd, false, -1) ? rng.uniform(0.5, 3.0) : 1.0;
        }

        // Les grands visiteurs et les méduses d'abord : les poissons s'écartent ensuite
        for (int i = 0; i < visitors.size(); i++) visitors.get(i).update(dt, this, env, bd);
        for (int i = 0; i < jellies.size(); i++) jellies.get(i).update(dt, this, env, bd);
        for (int i = 0; i < fish.size(); i++) fish.get(i).update(dt, this, env, bd);
        crab.update(dt, this, env, bd);
        separateSchools(dt);
        for (School s : schools) s.update(dt, this, env, bd);
        layerSchools();

        // À la tombée du jour, les poissons en trop finissent leur traversée sans être remplacés
        keep(fish);
        keep(jellies);
        keep(visitors);
        schools.removeIf(s -> s.gone(cols));

        // Repas : les paillettes tombent de la surface
        if (feedLeft > 0) {
            feedAcc += dt * 10;
            while (feedAcc >= 1 && feedLeft > 0) {
                feedAcc -= 1;
                feedLeft -= 1;
                double fx = Math.min(cols - 1, Math.max(0, feedX + rng.gauss(0, 6)));
                food.add(new Flake(fx, levelAt(fx) + 0.6, rng));
            }
        }
        for (Flake f : food) f.update(dt, this);
        food.removeIf(Flake::gone);

        diffuserIn -= dt * env.bubbles();
        if (diffuserIn <= 0) {
            bubbles.add(new Bubble(diffuserX + rng.randint(1, 3), floorY - 1, rng));
            diffuserIn = rng.uniform(0.4, 1.2);
        }
        chest.update(dt, this, env);
        for (Bubble b : bubbles) b.update(dt);
        bubbles.removeIf(b -> b.gone(this));
        for (Heart h : effects) h.update(dt);
        effects.removeIf(Heart::gone);

        for (double[] p : plankton) {
            p[0] = Phys.pymod(p[0] + p[2] * dt, cols);
            p[1] += p[3] * dt;
            if (p[1] < waterTop || p[1] > floorY) p[3] = -p[3];
        }
    }

    private void drawPlankton(Grid g, Env env) {
        double gl = env.glow();
        int base = env.shade(Sprites.PLANKTON_COLOR);
        for (double[] p : plankton) {
            int x = (int) p[0], y = (int) p[1];
            if (gl > 0.05) {
                double tw = Math.pow(0.5 + 0.5 * Math.sin(t * p[5] + p[4]), 8);
                if (tw > 0.1) {
                    char ch = tw > 0.75 ? '*' : (tw > 0.4 ? '+' : '.');
                    g.put(x, y, ch, env.glowShade(Sprites.GLOW_COLOR, gl * tw));
                    continue;
                }
            }
            g.put(x, y, '.', base);
        }
    }

    /** « ? » (curiosité) et « ! » (surprise) au-dessus des têtes, sans rien recouvrir. */
    private void drawMarks(Grid g, Env env) {
        for (int i = 0; i < fish.size() + visitors.size(); i++) {
            Swimmer e = i < fish.size() ? fish.get(i) : visitors.get(i - fish.size());
            if (e.markCh == 0) continue;
            int[] pos = e.markPos(t);
            int x = pos[0], y = pos[1];
            if (g.free(x, y)) {
                double fade = Math.min(1.0, e.markT / 0.4);
                int c = env.glowShade(Sprites.markColor(e.markCh), 0.5 * env.glow());
                g.put(x, y, e.markCh, env.inWater(c, fade, (y + 0.5) / g.rows));
            }
        }
    }

    /**
     * La surface : une ligne de vagues sur trois rangées. Le caractère dépend de la hauteur de l'eau
     * dans la case (¯ ~ - _) ou de la pente (/ \) ; écume sur les plus hautes crêtes, éclats de
     * lumière, et reflets qui dansent juste dessous.
     */
    private void drawSurface(Grid g, Env env) {
        double[] lv = levels;
        int base = env.shade(Sprites.WAVE_COLOR), crest = env.shade(Sprites.CREST_COLOR);
        int shimmer = env.shade(Sprites.SHIMMER_COLOR);
        int glint = env.glowShade(Sprites.GLINT_COLOR, 0.25);
        double rest = surfaceY + 0.5;
        int tick = (int) (t * 3);
        for (int x = 0; x < cols; x++) {
            double v = lv[x];
            int r = (int) v;
            double f = v - r;
            double a = x > 0 ? lv[x - 1] : v;
            double b = x < cols - 1 ? lv[x + 1] : v;
            double slope = b - a;
            char ch;
            if (slope < -0.85) ch = '/';
            else if (slope > 0.85) ch = '\\';
            else if (f < 0.25) ch = '¯';
            else if (f < 0.5) ch = '~';
            else if (f < 0.75) ch = '-';
            else ch = '_';
            boolean high = v < rest - 0.55;
            boolean peak = high && v <= a && v <= b;
            long hh = Math.floorMod((long) x * 7919 + (long) tick * 104729, 101L);
            if (peak && hh < 7) {
                g.put(x, r, '*', glint);         // éclat de soleil (ou de lune)
            } else {
                g.put(x, r, ch, high ? crest : base);
            }
            if (peak && r > 0 && v < rest - 0.95 && hh > 70) {
                g.put(x, r - 1, hh > 88 ? '°' : '\'', crest);   // écume
            }
            double s = Math.sin(x * 0.61 + t * 1.9) * Math.sin(x * 0.137 - t * 0.7 + 1.1);
            if (s > 0.62) g.put(x, r + 1, s > 0.8 ? '~' : '-', shimmer);
        }
    }

    /** Le jour, quelques rayons de soleil descendent en biais dans l'eau. */
    private void drawRays(Grid g, Env env) {
        double day = 1.0 - env.glow();
        if (day < 0.05) return;
        int color = env.shade(Sprites.SUN_COLOR);
        for (double[] ray : rays) {
            double x0 = ray[0], ph = ray[1];
            double x = Phys.pymod(x0 + 8 * Math.sin(t * 0.04 + ph), cols);
            double ang = Math.PI / 2 - 0.35 + 0.05 * Math.sin(t * 0.11 + ph);
            double s = day * (0.17 + 0.07 * Math.sin(t * 0.35 + 2 * ph));
            g.beam(x, surfaceY + 1, 60, color, s, ang, 0.085, 9);
        }
    }

    private final List<Fish> sorted = new ArrayList<>();

    void draw(Grid g, Env env) {
        drawPlankton(g, env);
        drawSurface(g, env);
        for (Splash s : splashes) s.draw(g, env);
        drawRays(g, env);

        // Arrière-plan
        for (Decor.Seaweed s : seaweeds) if (!s.front) s.draw(g, env, t, floorY);
        sorted.clear();
        sorted.addAll(fish);
        sorted.sort((a, b) -> Double.compare(a.z, b.z));
        for (Fish f : sorted) if (f.z < 0.4) f.draw(g, env, t);
        for (School s : schools) if (s.far) s.draw(g, env, t);
        for (Jelly j : jellies) j.draw(g, env, t);

        // Décor du fond
        for (int i = 0; i < rockArt.size(); i++) {
            final int[] p = rockPos.get(i);
            Draw.sprite(g, env, rockArt.get(i), p[0], p[1], (ch, row) -> p[2]);
        }
        for (Decor.Coral c : corals) c.draw(g, env, t);
        chest.draw(g, env, t);
        Draw.sprite(g, env, Sprites.DIFFUSER, diffuserX, floorY, (ch, row) -> Sprites.DIFFUSER_COLOR);
        crab.draw(g, env, t, floorY);

        // Premier plan
        for (Decor.Seaweed s : seaweeds) if (s.front) s.draw(g, env, t, floorY);
        for (Fish f : sorted) if (f.z >= 0.4) f.draw(g, env, t);
        for (School s : schools) if (!s.far) s.draw(g, env, t);
        for (Visitor v : visitors) v.draw(g, env, t);
        for (Flake f : food) f.draw(g, env);
        for (Bubble b : bubbles) b.draw(g, env, t);
        drawMarks(g, env);
        for (Heart h : effects) h.draw(g, env);
        for (int i = 0; i < sandX.length; i++) g.put(sandX[i], sandY[i], sandCh[i], env.shade(sandCol[i]));
        g.applyLights();   // les lumières éclairent ce qui les entoure
    }
}
