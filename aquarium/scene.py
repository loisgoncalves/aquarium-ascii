"""Composition de la scène : décor, événements, interactions et ordre de dessin."""
import math
import random

from . import sprites as S
from .entities import (Fish, School, Jelly, Shark, Turtle, Submarine, Diver, Bubble, Flake,
                       Splash, Seaweed, Coral, Crab, Chest, draw_sprite)
from .physics import Body, MV, band_free, clamp, overlap

EVENTS = ["banc", "meduse", "tortue", "sousmarin", "requin", "plongeur", "baudroie", "coffre",
          "repas"]
EVENT_NAMES = {
    "banc": "banc de poissons", "meduse": "méduses", "tortue": "tortue",
    "sousmarin": "sous-marin", "requin": "requin", "plongeur": "plongeur",
    "baudroie": "baudroie des abysses", "coffre": "coffre au trésor", "repas": "repas",
}
# Délai avant la première apparition, puis entre deux apparitions (secondes)
FIRST = {"banc": (15, 60), "meduse": (40, 120), "tortue": (120, 300), "sousmarin": (200, 500),
         "requin": (90, 240), "plongeur": (100, 300), "baudroie": (20, 90), "coffre": (30, 90),
         "repas": (150, 400)}
EVERY = {"banc": (60, 150), "meduse": (150, 360), "tortue": (300, 600), "sousmarin": (420, 900),
         "requin": (180, 420), "plongeur": (300, 700), "baudroie": (150, 400),
         "coffre": (70, 180), "repas": (600, 1100)}
VISITORS = {"tortue": Turtle, "sousmarin": Submarine, "requin": Shark, "plongeur": Diver}


class Scene:
    def __init__(self, cols, rows, seed=None):
        self.rng = rng = random.Random(seed)
        self.cols, self.rows = cols, rows
        self.t = 0.0
        self.surface_y = 2    # ligne de repos de la surface ; les vagues vont de 0 à 3
        self.water_top = 3
        self.sand_h = 3
        self.sand_top = rows - self.sand_h
        self.floor_y = self.sand_top - 1  # dernière ligne d'eau, où reposent les objets

        # Sable figé
        self.sand = []
        for r in range(self.sand_h):
            for x in range(cols):
                ch = rng.choice(S.SAND_TOP_CHARS if r == 0 else S.SAND_CHARS)
                self.sand.append((x, self.sand_top + r, ch, rng.choice(S.SAND_COLORS)))
        for _ in range(max(2, cols // 30)):
            ch, c = rng.choice(S.SAND_TREASURES)
            self.sand.append((rng.randrange(cols), self.sand_top + rng.randrange(self.sand_h), ch, c))

        # Rochers, diffuseur et coffre
        self.decor = []
        for _ in range(max(2, cols // 35)):
            art = rng.choice(S.ROCKS)
            x = rng.randrange(0, max(1, cols - 10))
            self.decor.append((art, x, self.floor_y - len(art) + 1, rng.choice(S.ROCK_COLORS)))
        self.diffuser_x = rng.randrange(cols // 5, cols * 4 // 5)
        chest_x = rng.randrange(3, max(4, cols - 14))
        if abs(chest_x - self.diffuser_x) < 14:
            chest_x = (chest_x + cols // 2) % max(4, cols - 14)
        self.chest = Chest(chest_x, self.floor_y)

        # Le décor est solide : les poissons passent au-dessus
        self.static = [Body(None, "static", (x, y, x + max(len(l) for l in art), self.floor_y + 1))
                       for art, x, y, _ in self.decor]
        self.static.append(Body(None, "static", (self.diffuser_x, self.floor_y,
                                                 self.diffuser_x + len(S.DIFFUSER[0]),
                                                 self.floor_y + 1)))
        self.static.append(self.chest.hitbox)

        # Le crabe s'installe d'abord : il garde un coin de sable pour se promener
        self.crab = Crab(rng, self)
        self.crab.settle(rng, self.static, cols, span=26)

        # Coraux et anémones, entre les rochers et hors du coin du crabe
        # (ils ne gênent pas les poissons : on passe devant)
        self.corals = []
        taken = [(b.x0 - 1, b.x1 + 1) for b in self.static]
        taken.append((self.crab.min_x - 1, self.crab.max_x + self.crab.w + 1))
        n_corals = max(3, cols // 26)
        for _ in range(n_corals * 25):
            if len(self.corals) >= n_corals:
                break
            frames = S.ANEMONE_FRAMES if rng.random() < 0.3 else [rng.choice(S.CORALS)]
            w = max(len(l) for f in frames for l in f)
            x = rng.randrange(1, max(2, cols - w - 1))
            if any(x < b1 and b0 < x + w for b0, b1 in taken):
                continue
            taken.append((x - 2, x + w + 2))
            self.corals.append(Coral(frames, x, self.floor_y, rng.choice(S.CORAL_COLORS), rng))

        # Rayons de soleil qui descendent dans l'eau, le jour
        self.rays = [(rng.uniform(0, cols), rng.uniform(0, 6.28)) for _ in range(max(2, cols // 40))]

        # Algues, qui laissent la place aux coraux
        water_h = self.floor_y - self.water_top
        self.seaweeds = []
        x = rng.randrange(2, 8)
        while x < cols - 2:
            c = next((c for c in self.corals if c.x - 3 <= x <= c.x + c.w), None)  # tige sur x et x+1
            if c is not None:
                x = c.x + c.w + 1 + rng.randrange(0, 3)
                continue
            hmax = max(4, min(16, int(water_h * 0.55)))
            self.seaweeds.append(Seaweed(x, rng.randint(3, hmax), rng))
            x += rng.randrange(5, 16)
        # dans le coin du crabe, les algues restent derrière lui
        lo, hi = self.crab.min_x - 2, self.crab.max_x + self.crab.w + 1
        for s in self.seaweeds:
            if lo <= s.x <= hi:
                s.front = False

        # Plancton : particules lentes, qui scintillent la nuit
        self.plankton = [[rng.uniform(0, cols), rng.uniform(self.water_top, self.floor_y),
                          rng.uniform(-0.3, 0.3), rng.uniform(-0.15, 0.15),
                          rng.uniform(0, 6.28), rng.uniform(0.3, 1.2)]
                         for _ in range(cols * rows // 140)]

        self.fish = []
        self.schools = []
        self.jellies = []
        self.visitors = []
        self.bubbles = []
        self.food = []
        self.effects = []   # petits cœurs
        self.splashes = []
        self.glow = 0.0     # nuit (0 le jour, 1 la nuit), mis à jour par update
        self.swell = 1.0    # force de la houle, qui varie lentement
        self.levels = [self.surface_y + 0.5] * cols   # hauteur de l'eau, colonne par colonne
        self.feed_left = 0
        self.feed_x = 0.0
        self.feed_acc = 0.0
        self.spawn_in = 0.0
        self.diffuser_in = 0.0
        self.timers = {name: rng.uniform(*FIRST[name]) for name in EVENTS}

        self.base_fish = max(6, min(16, cols * rows // 450))
        self.bodies = self.collect()
        for _ in range(self.base_fish):
            self.add_fish(self.bodies, onscreen=True)

    @property
    def shark(self):
        for v in self.visitors:
            if v.kind == "requin":
                return v
        return None

    # --- qui est où -----------------------------------------------------------
    def collect(self):
        """Toutes les boîtes de collision, à jour."""
        bodies = list(self.static)
        for group in (self.fish, self.jellies, self.visitors):
            for e in group:
                e.refresh()
                bodies.append(e.hitbox)
        self.crab.refresh()
        bodies.append(self.crab.hitbox)
        return bodies

    def on_screen(self, e):
        b = e.hitbox
        return b.x1 > 1 and b.x0 < self.cols - 1

    def fans(self, target):
        """Nombre de poissons venus voir target."""
        return sum(1 for f in self.fish if f.mode == "visit" and f.target is target)

    def place_free(self, f, x, y, ignore=()):
        """La place (x, y) est-elle visible et libre pour le poisson f ?"""
        if x < 0 or x + f.w > self.cols:
            return False
        skip = [f.hitbox] + [e.hitbox for e in ignore]
        top, bot = y + f.top_off, y + f.bot_off
        return all(overlap(b, x, top, x + f.w, bot) == 0 for b in self.bodies if b not in skip)

    def fits(self, e, others):
        """e ne touche aucun des autres (avec un peu de marge) ?"""
        x0, y0, x1, y1 = e.bounds()
        return all(overlap(o.hitbox, x0, y0 - 1, x1, y1 + 1, 2.0) == 0 for o in others if o is not e)

    # --- surface -------------------------------------------------------------
    def level(self, x):
        """Hauteur de l'eau en x (en lignes, 0 en haut de l'écran) : une houle principale
        aux crêtes un peu pointues, deux plus petites qui la croisent, et les éclaboussures."""
        t = self.t
        d = (0.95 * math.sin(x * 0.16 - t * 1.4)
             + 0.42 * math.sin(x * 0.29 + t * 0.9 + 1.7)
             + 0.18 * math.sin(x * 0.61 - t * 2.5 + 0.4))
        d = self.swell * (d + 0.18 * d * d - 0.1)   # crêtes pointues, creux plus plats
        for s in self.splashes:
            d += s.disp(x)
        return clamp(self.surface_y + 0.5 - d, 0.3, self.surface_y + 1.92)

    def level_at(self, x):
        lv = self.levels
        return lv[min(len(lv) - 1, max(0, int(x)))]

    def splash(self, x, big=1.0):
        """Quelqu'un entre dans l'eau, ou en sort."""
        self.splashes.append(Splash(x, self.level_at(x), self.rng, big))

    def add_fish(self, bodies, onscreen=False, species=None):
        """Ajoute un poisson à un endroit libre ; False s'il n'y a pas de place pour l'instant."""
        rng = self.rng
        f = Fish(rng, self, onscreen, species)
        for _ in range(30):
            x0, y0, x1, y1 = f.bounds()
            free = all(overlap(b, x0 - 1, y0 - 0.5, x1 + 1, y1 + 0.5) == 0 for b in bodies)
            if free and not onscreen:  # il entre par le bord : la voie doit être dégagée
                free = band_free(bodies, x0, x1, f.vx, y0 - MV, y1 + MV, 3.0, 1.5)
            if free:
                self.fish.append(f)
                bodies.append(f.hitbox)
                return True
            f.y0 = f.y_target = rng.uniform(f.lo, f.hi)
            if onscreen:
                f.x = rng.uniform(0, self.cols - f.w)
            f.refresh()
        return False

    def keep(self, group):
        """Retire ceux qui sont sortis de l'écran (ceux qui les suivaient le verront)."""
        kept = []
        for e in group:
            if e.gone(self.cols):
                e.alive = False
            else:
                kept.append(e)
        return kept

    def attract(self, target, n):
        """Les poissons les plus proches viennent voir (le coffre qui s'ouvre…)."""
        self.bodies = self.collect()
        b = target.hitbox
        cands = sorted((f for f in self.fish if f.mode == "swim" and self.on_screen(f)),
                       key=lambda f: abs(f.hitbox.cx - b.cx) + 2 * abs(f.hitbox.cy - b.cy))
        for f in cands:
            if n <= 0 or abs(f.hitbox.cx - b.cx) > 70:
                break
            if f.start_visit(target, "look", self):
                n -= 1

    def separate_schools(self, dt):
        """Deux bancs ne se mélangent pas : ils s'écartent en hauteur."""
        for i, a in enumerate(self.schools):
            for b in self.schools[i + 1:]:
                if abs(a.cx - b.cx) > a.extent() + b.extent() + 30:
                    continue
                at, ab = a.band()
                bt, bb = b.band()
                if at < bb and bt < ab:
                    s = 3.0 * dt if a.cy0 >= b.cy0 else -3.0 * dt
                    a.cy0 = clamp(a.cy0 + s, a.lo + a.ry, a.hi - a.ry)
                    b.cy0 = clamp(b.cy0 - s, b.lo + b.ry, b.hi - b.ry)

    def layer_schools(self):
        """Si deux bancs se croisent quand même (un banc éparpillé par le requin…),
        celui qui est dessiné en premier passe derrière l'autre."""
        order = [s for s in self.schools if s.far] + [s for s in self.schools if not s.far]
        for i, a in enumerate(order[:-1]):
            front = [b for b in order[i + 1:] if abs(a.cx - b.cx) < a.extent() + b.extent()]
            if front:
                a.hide_under(set().union(*(b.cells(self.t) for b in front)), self.t)

    # --- événements -----------------------------------------------------------
    def can_start(self, name, env):
        if name in VISITORS:
            return not self.visitors  # un seul grand visiteur à la fois
        if name == "baudroie":        # la nuit seulement, et une à la fois
            return env.glow > 0.6 and not any(f.angler for f in self.fish)
        if name == "repas":
            return env.glow < 0.5 and not self.food and self.feed_left == 0
        if name == "banc":
            return len(self.schools) < 2
        if name == "meduse":
            return len(self.jellies) < 4
        return True

    def trigger(self, name, onscreen=False):
        """Déclenche un événement ; renvoie False s'il est déjà en cours, ou si le
        visiteur n'a pas la place d'entrer sans traverser quelqu'un (on réessaiera)."""
        rng = self.rng
        if name == "banc":   # la nuit, souvent des poissons-lanternes
            s = School(rng, self, onscreen, glow=rng.random() < 0.7 * self.glow)
            for _ in range(10):   # pas à la même hauteur qu'un autre banc
                top, bot = s.band()
                if all(bot <= o.band()[0] or o.band()[1] <= top for o in self.schools):
                    break
                s.pick_depth(rng)
            self.schools.append(s)
        elif name == "meduse":
            lead = Jelly(rng, self, onscreen)
            for _ in range(10):
                if self.fits(lead, self.jellies + self.visitors):
                    break
                lead.y0 = lead.y_target = rng.uniform(lead.lo, lead.hi)
                lead.refresh()
            else:
                return False   # pas de place pour entrer : ce sera pour plus tard
            group = [lead]
            for _ in range(rng.randint(0, 2)):
                for _try in range(8):
                    j = Jelly(rng, self, x=lead.x - lead.dir * rng.uniform(10, 24),
                              y=lead.y0 + rng.uniform(-5, 5), direction=lead.dir)
                    if self.fits(j, self.jellies + self.visitors + group):
                        group.append(j)
                        break
            self.jellies.extend(group)
        elif name in VISITORS:
            if any(v.kind == name for v in self.visitors):
                return False
            v = VISITORS[name](rng, self, onscreen)
            if not v.enter(self, rng):   # il n'entre pas par-dessus une méduse
                return False
            self.visitors.append(v)
        elif name == "baudroie":
            if any(f.angler for f in self.fish):
                return False
            return self.add_fish(self.collect(), onscreen, S.ANGLER)
        elif name == "coffre":
            if not self.chest.open():
                return False
            self.attract(self.chest, 3)
        elif name == "repas":
            self.feed_left += rng.randint(18, 28)
            self.feed_x = rng.uniform(self.cols * 0.2, self.cols * 0.8)
        return True

    def eat(self, flake):
        if flake in self.food:
            self.food.remove(flake)

    # --- animation --------------------------------------------------------------
    def update(self, dt, env):
        rng = self.rng
        self.t += dt
        self.glow = env.glow

        # La houle forcit et se calme lentement (un peu plus calme la nuit)
        t = self.t
        self.swell = ((1.0 + 0.22 * math.sin(t * 0.043) + 0.1 * math.sin(t * 0.11 + 1.3))
                      * (0.8 + 0.2 * env.speed))
        for s in self.splashes:
            s.update(dt, self)
        self.splashes = [s for s in self.splashes if not s.gone()]
        self.levels = [self.level(x) for x in range(self.cols)]

        for name in EVENTS:
            rate = 1 + 2 * env.glow if name == "meduse" else 1  # plus de méduses la nuit
            self.timers[name] -= dt * rate
            if self.timers[name] <= 0:
                ok = self.can_start(name, env) and self.trigger(name)
                self.timers[name] = rng.uniform(*EVERY[name]) if ok else rng.uniform(15, 40)

        bodies = self.bodies = self.collect()
        target = max(3, round(self.base_fish * env.density))
        self.spawn_in -= dt
        if len(self.fish) < target and self.spawn_in <= 0:
            self.spawn_in = rng.uniform(0.5, 3.0) if self.add_fish(bodies) else 1.0

        # Les grands visiteurs et les méduses d'abord : les poissons s'écartent ensuite
        for v in self.visitors:
            v.update(dt, self, env, bodies)
        for j in self.jellies:
            j.update(dt, self, env, bodies)
        for f in self.fish:
            f.update(dt, self, env, bodies)
        self.crab.update(dt, self, env, bodies)
        self.separate_schools(dt)
        for s in self.schools:
            s.update(dt, self, env, bodies)
        self.layer_schools()

        # À la tombée du jour, les poissons en trop finissent leur traversée sans être remplacés
        self.fish = self.keep(self.fish)
        self.jellies = self.keep(self.jellies)
        self.visitors = self.keep(self.visitors)
        self.schools = [s for s in self.schools if not s.gone(self.cols)]

        # Repas : les paillettes tombent de la surface
        if self.feed_left > 0:
            self.feed_acc += dt * 10
            while self.feed_acc >= 1 and self.feed_left > 0:
                self.feed_acc -= 1
                self.feed_left -= 1
                fx = min(self.cols - 1, max(0, self.feed_x + rng.gauss(0, 6)))
                self.food.append(Flake(fx, self.level_at(fx) + 0.6, rng))
        for f in self.food:
            f.update(dt, self)
        self.food = [f for f in self.food if not f.gone()]

        self.diffuser_in -= dt * env.bubbles
        if self.diffuser_in <= 0:
            self.bubbles.append(Bubble(self.diffuser_x + rng.randint(1, 3), self.floor_y - 1, rng))
            self.diffuser_in = rng.uniform(0.4, 1.2)
        self.chest.update(dt, self, env)
        for b in self.bubbles:
            b.update(dt, self, env)
        self.bubbles = [b for b in self.bubbles if not b.gone(self)]
        for h in self.effects:
            h.update(dt)
        self.effects = [h for h in self.effects if not h.gone()]

        for p in self.plankton:
            p[0] = (p[0] + p[2] * dt) % self.cols
            p[1] += p[3] * dt
            if p[1] < self.water_top or p[1] > self.floor_y:
                p[3] = -p[3]

    def draw_plankton(self, grid, env, t):
        glow = env.glow
        base = env.shade(S.PLANKTON_COLOR)
        for p in self.plankton:
            x, y = int(p[0]), int(p[1])
            if glow > 0.05:
                tw = (0.5 + 0.5 * math.sin(t * p[5] + p[4])) ** 8
                if tw > 0.1:
                    ch = "*" if tw > 0.75 else ("+" if tw > 0.4 else ".")
                    grid.put(x, y, ch, env.glow_shade(S.GLOW_COLOR, glow * tw))
                    continue
            grid.put(x, y, ".", base)

    def draw_marks(self, grid, env, t):
        """« ? » (curiosité) et « ! » (surprise) au-dessus des têtes, sans rien recouvrir."""
        for e in self.fish + self.visitors:
            m = e.mark
            if m is None:
                continue
            x, y = e.mark_pos(t)
            if grid.free(x, y):
                fade = min(1.0, m[1] / 0.4)
                c = env.glow_shade(S.MARK_COLORS[m[0]], 0.5 * env.glow)
                grid.put(x, y, m[0], env.in_water(c, fade, (y + 0.5) / grid.rows))

    def draw_surface(self, grid, env):
        """La surface : une ligne de vagues sur trois rangées. Le caractère dépend de la
        hauteur de l'eau dans la case (¯ ~ - _) ou de la pente (/ \\) ; écume sur les
        plus hautes crêtes, éclats de lumière, et reflets qui dansent juste dessous."""
        t, lv, cols = self.t, self.levels, self.cols
        base, crest = env.shade(S.WAVE_COLOR), env.shade(S.CREST_COLOR)
        shimmer = env.shade(S.SHIMMER_COLOR)
        glint = env.glow_shade(S.GLINT_COLOR, 0.25)
        rest = self.surface_y + 0.5
        tick = int(t * 3)
        for x in range(cols):
            v = lv[x]
            r = int(v)
            f = v - r
            a = lv[x - 1] if x else v
            b = lv[x + 1] if x < cols - 1 else v
            slope = b - a
            if slope < -0.85:
                ch = "/"
            elif slope > 0.85:
                ch = "\\"
            elif f < 0.25:
                ch = "¯"
            elif f < 0.5:
                ch = "~"
            elif f < 0.75:
                ch = "-"
            else:
                ch = "_"
            high = v < rest - 0.55
            peak = high and v <= a and v <= b
            h = (x * 7919 + tick * 104729) % 101
            if peak and h < 7:
                grid.put(x, r, "*", glint)         # éclat de soleil (ou de lune)
            else:
                grid.put(x, r, ch, crest if high else base)
            if peak and r > 0 and v < rest - 0.95 and h > 70:
                grid.put(x, r - 1, "°" if h > 88 else "'", crest)   # écume
            s = math.sin(x * 0.61 + t * 1.9) * math.sin(x * 0.137 - t * 0.7 + 1.1)
            if s > 0.62:
                grid.put(x, r + 1, "~" if s > 0.8 else "-", shimmer)

    def draw_rays(self, grid, env):
        """Le jour, quelques rayons de soleil descendent en biais dans l'eau."""
        day = 1.0 - env.glow
        if day < 0.05:
            return
        t = self.t
        color = env.shade(S.SUN_COLOR)
        for x0, ph in self.rays:
            x = (x0 + 8 * math.sin(t * 0.04 + ph)) % self.cols
            ang = math.pi / 2 - 0.35 + 0.05 * math.sin(t * 0.11 + ph)
            s = day * (0.17 + 0.07 * math.sin(t * 0.35 + 2 * ph))
            grid.light(x, self.surface_y + 1, 60, color, s, beam=(ang, 0.085, 9))

    def draw(self, grid, env):
        t = self.t
        self.draw_plankton(grid, env, t)
        self.draw_surface(grid, env)
        for s in self.splashes:
            s.draw(grid, env)
        self.draw_rays(grid, env)

        # Arrière-plan
        for s in self.seaweeds:
            if not s.front:
                s.draw(grid, env, t, self.floor_y)
        fish = sorted(self.fish, key=lambda f: f.z)
        for f in fish:
            if f.z < 0.4:
                f.draw(grid, env, t)
        for s in self.schools:
            if s.far:
                s.draw(grid, env, t)
        for j in self.jellies:
            j.draw(grid, env, t)

        # Décor du fond
        for art, x, y, c in self.decor:
            draw_sprite(grid, env, art, x, y, lambda ch, row, c=c: c)
        for c in self.corals:
            c.draw(grid, env, t)
        self.chest.draw(grid, env, t)
        draw_sprite(grid, env, S.DIFFUSER, self.diffuser_x, self.floor_y,
                    lambda ch, row: S.DIFFUSER_COLOR)
        self.crab.draw(grid, env, t, self.floor_y)

        # Premier plan
        for s in self.seaweeds:
            if s.front:
                s.draw(grid, env, t, self.floor_y)
        for f in fish:
            if f.z >= 0.4:
                f.draw(grid, env, t)
        for s in self.schools:
            if not s.far:
                s.draw(grid, env, t)
        for v in self.visitors:
            v.draw(grid, env, t)
        for f in self.food:
            f.draw(grid, env)
        for b in self.bubbles:
            b.draw(grid, env, t)
        self.draw_marks(grid, env, t)
        for h in self.effects:
            h.draw(grid, env)
        for x, y, ch, c in self.sand:
            grid.put(x, y, ch, env.shade(c))
        grid.apply_lights()   # les lumières éclairent ce qui les entoure
