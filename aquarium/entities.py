"""Habitants, visiteurs et décor de l'aquarium, et leurs interactions."""
import math

from . import sprites as S
from .physics import Body, Swimmer, MV, STOP_GAP, approach, band_free, clamp, iround, overlap


def draw_sprite(grid, env, lines, x0, y0, color_of, dim=1.0, glow=0.0, glow_chars=None, cmap=None):
    """Dessine un sprite ; les espaces intérieurs masquent ce qui est derrière.
    color_of(ch, ligne) donne la couleur de base. glow (0..1) rend lumineux
    tous les caractères, ou seulement ceux de glow_chars. Avec une carte de
    couleurs (cmap, mêmes dimensions que le dessin), color_of reçoit la lettre
    de la carte au lieu du caractère."""
    for dy, line in enumerate(lines):
        s = line.rstrip()
        first = len(s) - len(s.lstrip())
        y = y0 + dy
        m = cmap[dy] if cmap else None
        for dx in range(first, len(s)):
            ch = s[dx]
            if ch == " ":
                grid.block(x0 + dx, y)
                continue
            c = color_of(m[dx] if m else ch, dy)
            if glow > 0 and (glow_chars is None or ch in glow_chars):
                grid.put(x0 + dx, y, ch, env.glow_shade(c, glow, dim))
            else:
                grid.put(x0 + dx, y, ch, env.shade(c, dim))


# --- Poissons ----------------------------------------------------------------

# Dandinement : une petite onde parcourt le corps du poisson, de la tête vers la queue
# (chaque colonne du dessin monte et descend d'un peu moins d'un quart de ligne),
# et la nage pulse légèrement, comme des coups de nageoire.
WIGGLE = True
WIGGLE_AMP = 0.18      # en fraction de ligne
WIGGLE_SPEED = 5.6     # radians par seconde
WIGGLE_SPACING = 0.85  # déphasage d'une colonne à la suivante
SURGE = 0.18           # la vitesse varie de ±18 %
SURGE_RATE = 3.2


def wiggle(grid, lines, x0, y0, face, t, phase, amp=WIGGLE_AMP):
    """Décale chaque colonne déjà dessinée du sprite selon l'onde."""
    if not WIGGLE:
        return
    w = max(len(l) for l in lines)
    base = t * WIGGLE_SPEED + phase
    for c in range(w):
        k = c if face > 0 else w - 1 - c   # l'onde file vers la queue
        off = amp * math.sin(base + k * WIGGLE_SPACING)
        for r, line in enumerate(lines):
            if c < len(line) and line[c] != " ":
                grid.shift(x0 + c, y0 + r, off)


class Fish(Swimmer):
    """Poisson. Il nage sans traverser les autres, fuit le requin, mange, et va voir de
    plus près ce qui l'intrigue : tortue, sous-marin, plongeur, méduse, crabe, coffre
    ouvert, gros poisson, lumière d'une baudroie, ou un poisson de son espèce avec qui
    il fait un bout de chemin.

    La baudroie (la nuit seulement) rôde au fond ; sa lumière attire les petits
    poissons, qui sursautent quand elle s'allume d'un coup.

    Modes : swim (nage), flee (fuit le requin), startle (sursaut), food (repas),
    visit (curiosité), meet (rencontre face à face), pair (nage à deux)."""

    def __init__(self, rng, scene, onscreen=False, species=None):
        if species is None:
            species = rng.choices(range(len(S.FISH_SPECIES)),
                                  weights=[s[3] for s in S.FISH_SPECIES])[0]
        self.species = species
        self.angler = species == S.ANGLER
        art, vmin, vmax, _ = S.FISH_SPECIES[species]
        (self.right,), (self.left,), self.w = S.orient([art])
        self.h = len(art)
        self.mrow = S.mouth_row(art)
        self.rng = rng
        self.dir = rng.choice((-1, 1))   # sens de nage voulu
        self.face = self.dir             # sens dans lequel il est dessiné
        self.z = rng.uniform(0.5, 1.0) if self.angler else rng.random()
        far = self.z < 0.4
        self.dim = 0.6 if far else 1.0
        self.speed = rng.uniform(vmin, vmax) * (0.7 if far else 1.0)
        self.body = rng.choice(S.FISH_COLORS)
        self.accent = rng.choice(S.FISH_COLORS)
        self.amp = rng.uniform(0.2, 0.8)          # ondulation verticale
        self.bob_f = rng.uniform(0.3, 0.9)
        self.phase = rng.uniform(0, 6.28)
        self.top_off, self.bot_off = -self.amp, self.h + self.amp
        self.lo = scene.water_top + 1 + self.amp
        self.hi = max(self.lo, scene.floor_y - self.h - self.amp)
        if self.angler:   # elle reste dans la moitié basse, et garde ses couleurs sombres
            self.lo = min(self.hi, max(self.lo, (scene.water_top + scene.floor_y) / 2 - 2))
            self.body = self.accent = S.ANGLER_COLOR
            self.lure = next((r, l.index("*")) for r, l in enumerate(self.right) if "*" in l)
            self.flash = 0.0
        self.y0 = self.y_target = rng.uniform(self.lo, self.hi)
        if onscreen:
            self.x = rng.uniform(0, scene.cols - self.w)
        else:
            self.x = -self.w - rng.uniform(1, 10) if self.dir > 0 else scene.cols + rng.uniform(1, 10)
        self.vx, self.vy = self.dir * self.speed, 0.0
        self.mode, self.mode_t = "swim", 0.0
        self.target = None      # ce qu'il va voir, ou son partenaire
        self.goal = None        # où se placer par rapport à la cible
        self.arrived = False
        self.leader = False
        self.timer = 0.0
        self.kiss = 0.0
        self.detour = None
        self.blocked = 0.0
        self.face_want = None
        self.curious_in = rng.uniform(10, 40)
        self.social_in = rng.uniform(20, 60)
        self.mark = None        # bulle de pensée : [caractère, temps restant]
        self.food = None
        self.bubble_in = rng.uniform(2, 8)
        self.turn_in = rng.uniform(8, 30)
        self.flee = 0.0         # temps de fuite restant (requin)
        self.full = 0.0         # temps de satiété restant (repas)
        self.eaten = 0
        self.alive = True
        self.hitbox = Body(self, "fish")
        self.refresh()

    # --- apparence ---------------------------------------------------------------
    def color_of(self, ch, row):
        if ch in S.EYE_CHARS:
            return S.EYE_COLOR
        if self.angler:
            if ch == "*":
                return S.ZAP_COLOR if self.flash > 0 else S.LURE_COLOR
            if ch in "V^":
                return S.ANGLER_TEETH
        return self.accent if ch in S.ACCENT_CHARS else self.body

    def y(self, t):
        return iround(self.y0 + math.sin(t * self.bob_f + self.phase) * self.amp)

    def mouth(self):
        return (self.x + self.w if self.face > 0 else self.x - 1), self.y0 + self.mrow

    def focus_row(self):
        """Ligne que l'on vient regarder : la lumière de la baudroie, sinon la bouche."""
        return self.y0 + (self.lure[0] if self.angler else self.mrow)

    def lure_pos(self, t):
        r, c = self.lure
        return iround(self.x) + (c if self.face > 0 else self.w - 1 - c), self.y(t) + r

    def mark_pos(self, t):
        return iround(self.x) + (self.w - 1 if self.face > 0 else 0), self.y(t) - 1

    def set_mark(self, ch, duration=1.8):
        self.mark = [ch, duration]

    def gone(self, cols):
        return (self.dir > 0 and self.x > cols + 1) or (self.dir < 0 and self.x < -self.w - 1)

    def draw(self, grid, env, t):
        lines = self.right if self.face > 0 else self.left
        x0, y0 = iround(self.x), self.y(t)
        if not self.angler:
            draw_sprite(grid, env, lines, x0, y0, self.color_of, self.dim)
            wiggle(grid, lines, x0, y0, self.face, t, self.phase)
            return
        # la baudroie : seule sa lumière brille, et elle éclaire sa propre tête
        draw_sprite(grid, env, lines, x0, y0, self.color_of, self.dim,
                    glow=1.0, glow_chars={"*"})
        wiggle(grid, lines, x0, y0, self.face, t * 0.6, self.phase, WIGGLE_AMP * 0.7)
        lx, ly = self.lure_pos(t)
        if self.flash > 0:
            grid.light(lx, ly, 11, S.ZAP_COLOR, 1.0)
        else:
            pulse = 0.8 + 0.2 * math.sin(t * 1.7 + self.phase)
            grid.light(lx, ly, 8.5, S.LURE_COLOR, 0.6 * pulse * max(0.35, env.glow))

    # --- boucle ------------------------------------------------------------------
    def update(self, dt, scene, env, bodies):
        speed = self.speed * env.speed
        if WIGGLE:   # coups de nageoire
            speed *= 1 + SURGE * math.sin(scene.t * SURGE_RATE + self.phase)
        self.flee -= dt
        self.full -= dt
        self.mode_t += dt
        self.social_in -= dt
        if self.angler:
            self.flash -= dt
        if self.mark is not None:
            self.mark[1] -= dt
            if self.mark[1] <= 0:
                self.mark = None
        near = self.around(bodies, 50)

        self.watch_shark(scene)
        if self.mode not in ("flee", "startle") and not self.angler:
            self.look_for_food(scene)
        if self.mode == "swim" and not self.angler:
            self.curious_in -= dt * env.speed
            if self.curious_in <= 0:
                self.get_curious(scene, env)

        self.face_want = None
        vx, vy_max, acc = getattr(self, "do_" + self.mode)(dt, scene, env, near, speed)

        # Mouvement : accélération douce, puis déplacement sans chevaucher personne
        self.vx = approach(self.vx, vx, acc * dt)
        if self.hurry:
            vy_max = max(vy_max, 2.5)
            if abs(self.y_target - self.y0) < 0.1:
                self.hurry = False
        vy = clamp((self.y_target - self.y0) * 2.0, -vy_max, vy_max)
        self.vy = approach(self.vy, vy, 10.0 * dt)
        if not self.unstick(near, dt):
            moved_x, moved_y = self.move_to(self.x + self.vx * dt, self.y0 + self.vy * dt, near)
            if not moved_x:
                self.vx = 0.0
            if not moved_y:
                self.vy = 0.0
        self.refresh()

        if self.face_want is not None:
            self.face = self.face_want
        elif abs(self.vx) > 0.8:
            self.face = 1 if self.vx > 0 else -1

        self.bubble_in -= dt * env.bubbles
        if self.bubble_in <= 0:
            self.bubble_in = self.rng.uniform(3, 9)
            mx, my = self.mouth()
            scene.bubbles.append(Bubble(iround(mx), iround(my), self.rng))

    def end_mode(self, cooldown=None):
        """Revient à la nage normale et libère le partenaire éventuel."""
        p = self.target
        if self.mode in ("meet", "pair"):
            self.social_in = self.rng.uniform(90, 200)
            if isinstance(p, Fish) and p.target is self and p.mode in ("meet", "pair"):
                p.target = p.goal = p.detour = None
                p.leader = False
                p.kiss = 0.0
                p.mode, p.mode_t = "swim", 0.0
                p.dir = p.face
                p.social_in = p.rng.uniform(90, 200)
                p.curious_in = max(p.curious_in, p.rng.uniform(30, 80))
        self.mode, self.mode_t = "swim", 0.0
        self.target = self.goal = self.detour = self.food = None
        self.arrived = self.leader = False
        self.kiss = 0.0
        self.dir = self.face
        if cooldown is not None:
            self.curious_in = self.rng.uniform(*cooldown)

    # --- danger et repas -----------------------------------------------------------
    def watch_shark(self, scene):
        shark = scene.shark
        if shark is None:
            return
        dx = (self.x + self.w / 2) - (shark.x + shark.w / 2)
        dy = (self.y0 + self.h / 2) - (shark.y0 + shark.h / 2)
        if abs(dx) < 28 and abs(dy) < 8:
            if self.mode != "flee":  # « ! » et esquive vers le haut ou le bas
                self.end_mode()
                self.mode = "flee"
                self.set_mark("!")
                self.y_target = clamp(self.y0 + (6 if dy >= 0 else -6), self.lo, self.hi)
                self.hurry = True
            self.flee = 2.5
            self.dir = 1 if dx >= 0 else -1

    def look_for_food(self, scene):
        if self.mode == "food":
            f = self.food
            if self.full <= 0 and f in scene.food and f.rest <= 0 and self.mode_t < 8:
                return
            timeout = self.mode_t >= 8
            self.end_mode()
            self.full = max(self.full, 3.0 if timeout else 0.4)
            return
        if self.full > 0:
            return
        f = self.nearest_food(scene)
        if f is not None:
            self.end_mode()
            self.mode, self.food = "food", f

    def nearest_food(self, scene):
        """Paillette la plus proche qui tombe encore (celles posées sont pour le crabe)."""
        if not scene.food:
            return None
        mx, my = self.mouth()
        best, best_d = None, 45.0 ** 2
        for f in scene.food:
            if f.rest > 0:
                continue
            d = (f.x - mx) ** 2 + ((f.y - my) * 2.2) ** 2
            if d < best_d:
                best, best_d = f, d
        return best

    # --- comportements (renvoient vitesse voulue, vitesse verticale max, accélération)
    def do_swim(self, dt, scene, env, near, speed):
        rng = self.rng
        self.turn_in -= dt
        if self.turn_in <= 0:  # demi-tour ou changement de profondeur
            self.turn_in = rng.uniform(10, 35)
            # au lever du jour, la baudroie ne fait plus demi-tour : elle s'en va
            leaving = self.angler and env.glow < 0.4
            if 4 < self.x < scene.cols - self.w - 4 and rng.random() < 0.4 and not leaving:
                self.dir = -self.dir
            y = rng.uniform(self.lo, self.hi)
            if band_free(near, self.x, self.x + self.w, self.dir * speed,
                         y + self.top_off - MV, y + self.bot_off + MV, 2.5, 1.5):
                self.y_target = y
        return self.steer(dt, near, self.dir * speed), 0.8, 10.0

    def do_flee(self, dt, scene, env, near, speed):
        if self.flee <= 0:
            self.end_mode()
        return self.steer(dt, near, self.dir * speed * 2.4, 1.5), 3.0, 30.0

    def do_startle(self, dt, scene, env, near, speed):
        self.timer -= dt
        if self.timer <= 0:
            self.end_mode()
        return self.steer(dt, near, self.dir * max(speed * 2.2, 9.0), 1.5), 3.0, 40.0

    def do_food(self, dt, scene, env, near, speed):
        f = self.food
        want = 1 if f.x >= self.x + self.w / 2 else -1
        gx = f.x - self.w if want > 0 else f.x + 1
        vx = self.seek(near, gx, f.y - self.mrow, 0.0, max(speed, 4.0) * 1.5, dt)
        if abs(gx - self.x) < 3:
            self.face_want = want
        mx, my = (self.x + self.w if want > 0 else self.x - 1), self.y0 + self.mrow
        if abs(f.x - mx) < 1.0 and abs(f.y - my) < 1.0:
            scene.eat(f)
            self.eaten += 1
            self.end_mode()
            self.y_target = self.y0
            if self.eaten >= self.rng.randint(3, 6):
                self.full = self.rng.uniform(40, 90)
                self.eaten = 0
        return vx, 4.0, 25.0

    def do_visit(self, dt, scene, env, near, speed):
        T = self.target
        kind = self.goal[0]
        if not T.alive or self.visit_over(T, scene):
            self.end_mode((30, 90))
            return self.dir * speed, 0.8, 10.0
        gx, gy, gvx, look = self.visit_goal()
        vx = self.seek(near, gx, gy, gvx, max(speed * 1.4, 4.0), dt)
        if not self.arrived:
            if abs(gx - self.x) < 1.5 and abs(clamp(gy, self.lo, self.hi) - self.y0) < 1.0:
                self.arrived = True
                if T is scene.crab:   # le crabe n'aime pas qu'on le regarde de si près
                    T.snap = 1.6
                    self.timer = 1.1
            elif self.mode_t > 15:    # trop loin, ou chemin bloqué : il laisse tomber
                self.end_mode((20, 60))
            return vx, 2.0, 12.0
        if look is not None:
            self.face_want = look
        self.timer -= dt
        if self.timer <= 0:
            if T is scene.crab:
                self.startle(T.hitbox.cx)          # clac ! il file
            elif getattr(T, "angler", False):
                T.flash = 0.7                      # la lumière s'allume d'un coup : sursaut !
                self.startle(T.hitbox.cx)
            elif kind == "look" and isinstance(T, Jelly) and self.rng.random() < 0.5:
                T.zap = 0.6                        # piqué par la méduse
                self.startle(T.hitbox.cx)
            else:
                self.end_mode((30, 90))
                if kind == "look" and look is not None:
                    self.dir = -look               # il repart dans l'autre sens
                elif self.rng.random() < 0.5:
                    self.dir = -self.dir
        return vx, 2.0, 12.0

    def do_meet(self, dt, scene, env, near, speed):
        p = self.target
        if p is None or not p.alive or p.mode != "meet" or p.target is not self or self.mode_t > 15:
            self.end_mode((30, 90))
            return self.dir * speed, 0.8, 10.0
        gx, gy, face = self.goal
        if self.kiss > 0:   # face à face : petit cœur
            self.kiss -= dt
            self.face_want = face
            if self.leader and self.kiss <= 0:
                self.start_pair()
            return clamp((gx - self.x) * 1.5, -1.0, 1.0), 0.8, 8.0
        vx = self.seek(near, gx, gy, 0.0, max(speed, 3.0), dt)
        if abs(gx - self.x) < 4:
            self.face_want = face
        self.arrived = abs(gx - self.x) < 1.2 and abs(gy - self.y0) < 0.8
        if self.leader and self.arrived and p.arrived:
            self.kiss = p.kiss = 2.6
            left = self if face > 0 else p
            hx = iround(left.x + left.w)          # entre les deux bouches
            hy = iround(min(self.y0 + self.mrow, p.y0 + p.mrow)) - 1
            scene.effects.append(Heart(hx, hy))
            scene.effects.append(Heart(hx + 1, hy, delay=0.8))
        return vx, 1.5, 12.0

    def do_pair(self, dt, scene, env, near, speed):
        p = self.target
        if p is None or not p.alive or p.mode != "pair" or p.target is not self:
            self.end_mode((30, 90))
            return self.dir * speed, 0.8, 10.0
        if self.leader:
            self.timer -= dt
            if self.timer <= 0:        # chacun reprend sa route
                self.end_mode((40, 120))
                return self.dir * speed, 0.8, 10.0
            v = min(self.speed, p.speed) * env.speed * 0.9
            return self.steer(dt, near, self.dir * v), 0.8, 10.0
        # le suiveur se tient juste derrière le meneur
        gx = p.x - self.w - 2.5 if p.face > 0 else p.x + p.w + 2.5
        gy = p.y0 + p.mrow - self.mrow + self.goal
        vx = self.seek(near, gx, gy, p.vx, max(speed * 1.6, 5.0), dt)
        if abs(gx - self.x) < 4:
            self.face_want = p.face
        self.dir = p.dir
        return vx, 1.5, 14.0

    # --- curiosité -----------------------------------------------------------------
    def get_curious(self, scene, env):
        """Regarde autour de lui et va voir ce qui l'intrigue (ou rien du tout)."""
        rng = self.rng
        self.curious_in = rng.uniform(15, 40)
        if not scene.on_screen(self):
            return
        cx, cy = self.x + self.w / 2, self.y0 + self.h / 2
        options = [(2.0, None, None)]   # souvent, rien ne l'intéresse

        def add(weight, kind, T):
            b = T.hitbox
            dist = abs(b.cx - cx) + 2.0 * abs(b.cy - cy)
            if dist < 100:
                options.append((weight * 40.0 / (40.0 + dist), kind, T))

        for v in scene.visitors:
            if v.kind in ("tortue", "sousmarin") and scene.on_screen(v):
                if scene.fans(v) < (3 if v.kind == "tortue" else 3 + (env.glow > 0.5)):
                    # le sous-marin attire surtout la nuit, avec ses hublots allumés
                    add(4.0 if v.kind == "tortue" else 2.5 + 4.0 * env.glow, "escort", v)
            elif v.kind == "plongeur" and v.state == "explore" and scene.on_screen(v):
                if scene.fans(v) < 3:   # la nuit, sa lampe en attire davantage
                    add(3.5 + 2.5 * env.glow, "escort", v)
        for j in scene.jellies:
            if scene.on_screen(j) and j.scared <= 0 and scene.fans(j) == 0:
                add(2.0, "look", j)
        chest = scene.chest
        if chest.is_open and scene.fans(chest) < 3:
            add(4.0, "look", chest)
        crab = scene.crab
        if self.h <= 3 and crab.snap <= 0 and scene.fans(crab) == 0:
            add(1.2, "look", crab)
        for f in scene.fish:
            if f is self or f.mode != "swim" or not scene.on_screen(f):
                continue
            if f.angler:   # la petite lumière dans le noir intrigue les petits poissons
                if self.h <= 3 and env.glow > 0.5 and scene.fans(f) == 0:
                    add(4.0, "look", f)
                continue
            if f.species == self.species and self.social_in <= 0 and f.social_in <= 0:
                add(2.5, "meet", f)
            elif f.w >= self.w + 6 and scene.fans(f) == 0:
                add(1.0, "escort", f)
        r = rng.uniform(0, sum(o[0] for o in options))
        for weight, kind, T in options:
            r -= weight
            if r <= 0:
                break
        if kind == "meet":
            self.start_meet(T, scene)
        elif kind is not None:
            self.start_visit(T, kind, scene)

    def start_visit(self, T, kind, scene):
        """Part voir T de plus près : « escort » nage au-dessus ou au-dessous de lui,
        « look » s'arrête à côté pour le regarder. False s'il n'y a pas de place."""
        rng = self.rng
        b = T.hitbox
        mid = self.y0 + self.h / 2
        old_target, old_goal = self.target, self.goal
        self.target = T
        if kind == "escort":
            off = rng.uniform(0.1, 0.9) * max(0.0, (b.x1 - b.x0) - self.w)
            sides = (-1, 1) if mid < b.cy else (1, -1)
        elif getattr(T, "angler", False):
            off, sides = 0.0, (T.face,)   # devant sa tête, face à la lumière
        else:
            off = 0.0
            sides = ((-1, 1) if self.x + self.w / 2 < b.cx else (1, -1)) + (0,)
        goal = None
        for side in sides:
            self.goal = (kind, side, off)
            gx, gy, _, _ = self.visit_goal()
            if self.lo <= gy <= self.hi and (kind == "escort" or
                                             scene.place_free(self, gx, gy, ignore=(T,))):
                goal = self.goal
                break
        self.target, self.goal = old_target, old_goal
        if goal is None:
            return False
        self.end_mode()
        self.mode, self.target, self.goal = "visit", T, goal
        self.timer = rng.uniform(10, 25) if kind == "escort" else rng.uniform(3.5, 6.0)
        if T is scene.chest:
            self.timer = 99.0   # il reste jusqu'à ce que le coffre se referme
        self.set_mark("?")
        return True

    def visit_goal(self):
        """Position visée près de la cible : (x, y, vitesse de la cible, sens du regard)."""
        kind, side, off = self.goal
        T = self.target
        b = T.hitbox
        if kind == "escort":   # au-dessus ou au-dessous, dans le même sens
            gy = b.y0 - 0.4 - self.bot_off if side < 0 else b.y1 + 0.4 - self.top_off
            return b.x0 + off, gy, b.vx, T.face
        if side == 0:          # au-dessus (quand les côtés sont encombrés)
            return b.cx - self.w / 2, b.y0 - 0.4 - self.bot_off, b.vx, None
        gx = b.x0 - STOP_GAP - 0.3 - self.w if side < 0 else b.x1 + STOP_GAP + 0.3
        return gx, T.focus_row() - self.mrow, b.vx, -side

    def visit_over(self, T, scene):
        """La visite s'arrête d'elle-même : coffre refermé, cible qui s'en va…"""
        if T is scene.chest:
            return not T.is_open
        if isinstance(T, Jelly):
            return T.scared > 0
        if getattr(T, "angler", False):
            return T.mode != "swim"
        if getattr(T, "kind", None) == "plongeur" and T.state != "explore":
            return True        # il remonte : on ne le suit pas jusqu'à la surface
        if self.goal[0] == "escort":
            b = T.hitbox
            if (b.vx > 0 and b.x1 > scene.cols - 2) or (b.vx < 0 and b.x0 < 2):
                return True
            if isinstance(T, Fish) and T.mode in ("flee", "startle", "food"):
                return True
        return False

    def start_meet(self, other, scene):
        """Rencontre avec un poisson de la même espèce : ils se rejoignent face à face."""
        a, b = (self, other) if self.x <= other.x else (other, self)
        mx = (a.x + a.w + b.x) / 2
        mouth = (a.y0 + a.mrow + b.y0 + b.mrow) / 2
        ga = (mx - 1.0 - a.w, clamp(mouth - a.mrow, a.lo, a.hi), 1)
        gb = (mx + 1.0, clamp(mouth - b.mrow, b.lo, b.hi), -1)
        if not (scene.place_free(a, ga[0], ga[1], ignore=(b,))
                and scene.place_free(b, gb[0], gb[1], ignore=(a,))):
            return False
        for f, g, p in ((a, ga, b), (b, gb, a)):
            f.end_mode()
            f.mode, f.target, f.goal = "meet", p, g
        self.leader = True
        self.set_mark("?")
        return True

    def start_pair(self):
        """Après la rencontre, ils nagent ensemble un moment ; l'initiateur mène."""
        p = self.target
        self.mode = p.mode = "pair"
        self.mode_t = p.mode_t = 0.0
        self.leader, p.leader = True, False
        self.dir = -self.goal[2]      # il se retourne et part ; l'autre le suit
        p.dir = self.dir
        self.goal = None
        p.goal = self.rng.choice((-1.0, 0.0, 1.0))   # léger décalage vertical du suiveur
        self.timer = self.rng.uniform(15, 40)

    def startle(self, from_x, up=True):
        """Sursaut : « ! » et il file à toute allure."""
        self.end_mode((40, 100))
        self.mode, self.timer = "startle", self.rng.uniform(1.0, 1.5)
        self.dir = self.face = 1 if self.x + self.w / 2 >= from_x else -1
        self.y_target = clamp(self.y0 + (-5 if up else 5), self.lo, self.hi)
        self.hurry = True
        self.set_mark("!")

    # --- pilotage ------------------------------------------------------------------
    def steer(self, dt, near, vx, horizon=2.5):
        """Nage en couloir ; demi-tour si l'on reste coincé trop longtemps."""
        out, b = self.cruise(near, vx, horizon, 2.5)
        if b is not None and abs(out) < 0.3 * abs(vx):
            self.blocked += dt
            if self.blocked > 2.5:
                self.dir = -self.dir
                self.blocked = 0.0
        else:
            self.blocked = max(0.0, self.blocked - dt)
        return out

    def seek(self, near, gx, gy, gvx, vmax, dt, horizon=1.5):
        """Va vers (gx, gy) en suivant une cible qui avance à gvx, et contourne par
        au-dessus ou au-dessous ce qui se trouve entre le but et lui."""
        vx = clamp((gx - self.x) * 1.8 + gvx, -vmax, vmax)
        gy = clamp(gy, self.lo, self.hi)
        mid, goal_mid = self.x + self.w * 0.5, gx + self.w * 0.5
        d = self.detour
        if d is not None:
            ob = d[0]
            d[2] -= dt
            gone = ob.ent is not None and not getattr(ob.ent, "alive", True)
            if goal_mid > ob.cx:
                passed = self.x >= ob.x1 + 1.0
            else:
                passed = self.x + self.w <= ob.x0 - 1.0
            between = (goal_mid - ob.cx) * (ob.cx - mid) > 0
            if gone or passed or not between or d[2] <= 0:
                self.detour = d = None
        b, _ = self.first_contact(near, vx, horizon)
        if b is not None and d is None:
            in_way = gy + self.top_off < b.y1 and b.y0 < gy + self.bot_off
            between = (goal_mid - b.cx) * (b.cx - mid) > 0
            if in_way and between:
                y = self.pick_lane(b, near, vx, horizon, 2.5, prefer=gy)
                if y is not None:
                    self.detour = d = [b, -1 if y < b.cy else 1, 6.0]
        if d is not None:
            ob = d[0]
            y = ob.y0 - MV - self.bot_off - 0.01 if d[1] < 0 else ob.y1 + MV - self.top_off + 0.01
            if self.lo <= y <= self.hi:
                gy = y
                self.hurry = True
            else:
                self.detour = None
        self.y_target = gy
        if b is not None:
            vx = self.brake(b, vx)
        return vx


class School:
    """Banc de petits poissons qui nagent ensemble en ondulant. Les membres
    s'écartent pour laisser passer les autres habitants, comme un rideau.
    La nuit, ce peut être un banc de poissons-lanternes qui scintillent."""

    def __init__(self, rng, scene, onscreen=False, glow=False):
        self.glow = glow
        art = S.LANTERN_ART if glow else rng.choice(S.SCHOOL_ARTS)
        (self.right,), (self.left,), self.fw = S.orient([art])
        self.spot = art[0].index("°") if glow else 0   # point lumineux (vers la droite)
        n = rng.randint(10, 22)
        base = rng.choice(S.LANTERN_COLORS if glow else S.SCHOOL_COLORS)
        self.rx = 4 + n * 1.2
        self.ry = max(2.0, n / 4)
        self.members = []
        for _ in range(400):
            if len(self.members) >= n:
                break
            a = rng.uniform(0, 2 * math.pi)
            r = math.sqrt(rng.random())
            dx = math.cos(a) * r * self.rx
            dy = round(math.sin(a) * r * self.ry)
            # assez d'écart, même avec l'ondulation de chacun, entre voisins de même ligne
            # ou de lignes voisines : deux membres ne se dessinent jamais l'un sur l'autre
            if all(abs(dy - m[1]) > 1 or abs(dx - m[0]) >= self.fw + 2.6 for m in self.members):
                if glow:   # chaque poisson-lanterne a sa nuance
                    base = rng.choice(S.LANTERN_COLORS)
                col = tuple(clamp(c + rng.randint(-18, 18), 0, 255) for c in base)
                self.members.append((dx, dy, rng.uniform(0, 6.28), rng.uniform(0.6, 1.4), col))
        self.offs = [0.0] * len(self.members)   # écart vertical pour laisser passer
        self.hidden = [None] * len(self.members)  # colonnes cachées derrière un autre
        self.dir = rng.choice((-1, 1))
        self.speed = rng.uniform(7.0, 10.0)
        self.lo = scene.water_top + 1
        self.hi = scene.floor_y - 1
        self.pick_depth(rng)
        self.amp = rng.uniform(1.0, 3.0)
        self.wf = rng.uniform(0.25, 0.5)
        self.ph = rng.uniform(0, 6.28)
        if onscreen:
            self.cx = rng.uniform(self.rx, max(self.rx, scene.cols - self.rx - self.fw))
        else:
            self.cx = -self.rx - self.fw - 2 if self.dir > 0 else scene.cols + self.rx + 2
        self.spread = 1.0
        self.boost = 1.0
        self.far = rng.random() < 0.35 and not glow
        self.dim = 0.65 if self.far else 1.0
        if glow:
            self.speed = rng.uniform(5.0, 7.5)

    def pick_depth(self, rng):
        lo_c, hi_c = self.lo + self.ry + 2, self.hi - self.ry - 2
        self.cy0 = rng.uniform(lo_c, max(lo_c, hi_c))

    def band(self):
        """Hauteur occupée par le banc (deux bancs ne se mélangent pas)."""
        r = self.ry * self.spread + self.amp + 1.0
        return self.cy0 - r, self.cy0 + r + 1.0

    def extent(self):
        return self.rx * self.spread + self.fw + 2

    def positions(self, t):
        """Position de chaque membre, sans l'écart pour laisser passer."""
        cy = self.cy0 + self.amp * math.sin(t * self.wf + self.ph)
        sp, lo, hi = self.spread, self.lo, self.hi
        return [(self.cx + dx * sp + 0.8 * math.sin(t * f + ph),
                 clamp(cy + dy * sp + 0.35 * math.sin(t * f * 1.3 + ph), lo, hi))
                for dx, dy, ph, f, _ in self.members]

    def update(self, dt, scene, env, bodies):
        threat = False
        shark = scene.shark
        if shark is not None:
            dx = self.cx - (shark.x + shark.w / 2)
            dy = self.cy0 - (shark.y0 + shark.h / 2)
            if abs(dx) < 45 and abs(dy) < 12 and dx * shark.dir > -10:
                threat = True  # le banc s'éparpille et file devant le requin
                self.dir = shark.dir
                self.cy0 = clamp(self.cy0 + (3 if dy >= 0 else -3) * dt,
                                 self.lo + self.ry, self.hi - self.ry)
        k = min(1.0, dt * 2.5)
        self.spread += ((2.2 if threat else 1.0) - self.spread) * k
        self.boost += ((1.9 if threat else 1.0) - self.boost) * k
        vx = self.dir * self.speed * self.boost * env.speed
        self.cx += vx * dt
        self.part(dt, scene.t, bodies, vx)

    def part(self, dt, t, bodies, vx):
        """Chaque membre s'écarte, au-dessus ou au-dessous, de ce qui traverse le banc,
        puis reprend sa place une fois la voie libre. Il ne passe jamais à travers
        quelqu'un pour rejoindre une place libre : coincé entre deux, il se faufile."""
        ext = self.extent() + 20
        near = [b for b in bodies if b.x0 < self.cx + ext and self.cx - ext < b.x1]
        fw, lo, hi = self.fw, self.lo, self.hi
        pos = self.positions(t)
        if near or any(self.offs):
            self.dodge(dt, pos, near, vx)

        # Sans aucun passage (foule autour d'un repas, mur de méduses…), il passe
        # derrière : on ne dessine pas ce qui tombe dans le dessin d'un autre,
        # ni un membre qui se retrouverait sur un autre membre du banc.
        self.hidden = []
        taken = set()
        for (x, y), off in zip(pos, self.offs):
            r = clamp(iround(y + off), lo, hi)
            x0 = iround(x)
            mine = [(x0 + k, r) for k in range(fw)]
            if any(c in taken for c in mine):
                self.hidden.append(set(range(fw)))
                continue
            taken.update(mine)
            cut = None
            for b in near:
                if b.y0 < r + 0.5 <= b.y1:
                    for k in range(fw):
                        if b.x0 < x0 + k + 0.5 <= b.x1:
                            cut = cut or set()
                            cut.add(k)
            self.hidden.append(cut)

    def dodge(self, dt, pos, near, vx):
        """Décale verticalement (offs) les membres gênés, sans qu'ils traversent personne
        ni ne viennent se poser sur un autre membre du banc."""
        # plus ça arrive vite, plus on s'écarte tôt
        margin = [2.5 + abs(b.vx - vx) * 0.35 for b in near]
        fw, lo, hi = self.fw, self.lo, self.hi
        rows = [clamp(iround(y + o), lo, hi) for (x, y), o in zip(pos, self.offs)]
        xs = [iround(x) for x, _ in pos]

        def hits(x, yy, loose):
            """Corps que toucherait un membre placé en (x, yy) ; avec de la marge si loose."""
            return [b for b, m in zip(near, margin)
                    if x + fw + (m if loose else 1.0) > b.x0 and x - (m if loose else 1.0) < b.x1
                    and yy + 1.6 > b.y0 and yy - 0.6 < b.y1]

        def crowded(i, x, yy):
            """Un autre membre du banc est déjà là (en laissant une colonne d'écart) ?"""
            r, c = clamp(iround(yy), lo, hi), iround(x)
            return any(j != i and rows[j] == r and abs(xs[j] - c) <= fw for j in range(len(rows)))

        def escape(i, x, cur, order, loose):
            """Place libre la plus proche qu'il peut rejoindre sans traverser personne."""
            inside = hits(x, cur, False)        # ceux qu'il touche déjà : il peut en sortir
            best = None
            for s in order:
                for k in range(1, 41):
                    yy = cur + s * k * 0.5
                    if yy < lo or yy > hi or (best is not None and k >= best[0]):
                        break
                    tight = hits(x, yy, False)
                    if any(b not in inside for b in tight):
                        break                   # un autre lui barre le chemin
                    if not tight and (not loose or not hits(x, yy, True)) and not crowded(i, x, yy):
                        best = (k, yy)
                        break
            return None if best is None else best[1]

        for i, (x, y) in enumerate(pos):
            off = self.offs[i]
            cur = y + off
            ahead = hits(x, cur, True)
            # écarté de sa place, il ne reste pas collé à un autre membre (l'ondulation de
            # chacun les rapprocherait jusqu'à se chevaucher) : il se décale encore
            jammed = bool(off) and crowded(i, x, cur)
            if not ahead and not jammed:
                # bien placé : il regagne doucement sa place dans le banc, si elle est libre
                if off and not hits(x, y, True):
                    new = approach(off, 0.0, 3.0 * dt)
                    r = clamp(iround(y + new), lo, hi)
                    if not hits(x, y + new, True) and (r == rows[i] or not crowded(i, x, y + new)):
                        self.offs[i] = new
                        rows[i] = r
                continue
            if ahead:
                order = (-1, 1) if cur + 0.5 < ahead[0].cy else (1, -1)
            else:
                order = (-1, 1) if off > 0 else (1, -1)   # plutôt vers sa place
            yy = escape(i, x, cur, order, True)
            if yy is None:
                if not hits(x, cur, False):
                    continue                    # pas de place large : il se faufile où il est
                yy = escape(i, x, cur, order, False)
            if yy is None:                      # cerné : la place libre la plus proche
                for k in range(1, 41):
                    for s in order:
                        c = cur + s * k * 0.5
                        if lo <= c <= hi and not hits(x, c, False) and not crowded(i, x, c):
                            yy = c
                            break
                    if yy is not None:
                        break
            if yy is not None:
                self.offs[i] = approach(off, yy - y, 15.0 * dt)
                rows[i] = clamp(iround(y + self.offs[i]), lo, hi)

    def cells(self, t):
        """Cases où le banc dessine un caractère."""
        line = (self.right if self.dir > 0 else self.left)[0]
        out = set()
        for (x, y), off, cut in zip(self.positions(t), self.offs, self.hidden):
            r, x0 = clamp(iround(y + off), self.lo, self.hi), iround(x)
            out.update((x0 + k, r) for k, ch in enumerate(line) if ch != " " and not (cut and k in cut))
        return out

    def hide_under(self, cells, t):
        """Là où un autre banc, dessiné par-dessus, le croise : il passe derrière."""
        line = (self.right if self.dir > 0 else self.left)[0]
        for i, ((x, y), off) in enumerate(zip(self.positions(t), self.offs)):
            r, x0 = clamp(iround(y + off), self.lo, self.hi), iround(x)
            for k, ch in enumerate(line):
                if ch != " " and (x0 + k, r) in cells:
                    if not self.hidden[i]:
                        self.hidden[i] = set()
                    self.hidden[i].add(k)

    def gone(self, cols):
        ext = self.rx * self.spread + self.fw + 2
        return (self.dir > 0 and self.cx - ext > cols) or (self.dir < 0 and self.cx + ext < 0)

    def draw(self, grid, env, t):
        lines = self.right if self.dir > 0 else self.left
        spot = self.spot if self.dir > 0 else self.fw - 1 - self.spot
        for (x, y), off, m, cut in zip(self.positions(t), self.offs, self.members, self.hidden):
            yy = clamp(iround(y + off), self.lo, self.hi)
            g = 0.0
            if self.glow:   # chacun scintille à son rythme
                g = env.glow * (0.55 + 0.45 * math.sin(t * m[3] * 2.3 + m[2] * 3.0))
                grid.light(iround(x) + spot, yy, 3.0, m[4], 0.32 * g)
            if not cut:
                draw_sprite(grid, env, lines, iround(x), yy, lambda ch, row, c=m[4]: c, self.dim,
                            glow=g)
                wiggle(grid, lines, iround(x), yy, self.dir, t, m[2] * 3.0)
                continue
            c = env.glow_shade(m[4], g, self.dim)
            for k, ch in enumerate(lines[0]):
                if ch != " " and k not in cut:
                    grid.put(iround(x) + k, yy, ch, c)


class Jelly(Swimmer):
    """Méduse qui dérive en pulsant ; elle brille la nuit. Un poisson trop curieux
    peut se faire piquer ; la tortue, elle, la fait fuir."""
    W = 9

    def __init__(self, rng, scene, onscreen=False, x=None, y=None, direction=None):
        self.rng = rng
        self.color = rng.choice(S.JELLY_COLORS)
        self.tcolor = tuple(min(255, int(v * 0.85 + 40)) for v in self.color)
        self.dir = direction if direction is not None else rng.choice((-1, 1))
        self.speed = rng.uniform(0.8, 1.5)
        self.rate = rng.uniform(0.35, 0.55)
        self.pulse = rng.uniform(0, 1)
        self.sway = rng.uniform(0, 7)
        self.tentacles = [(2, rng.randint(3, 5)), (4, rng.randint(4, 6)), (6, rng.randint(3, 5))]
        self.w = self.W
        # place prise : l'ombrelle remonte de 1,6 ligne en se contractant
        self.top_off = -1.6
        self.bot_off = len(S.JELLY_FRAMES[0]) + max(n for _, n in self.tentacles)
        self.lo = scene.water_top + 3
        self.hi = max(self.lo, scene.floor_y - 3 - self.bot_off)  # au-dessus du décor
        self.y0 = clamp(y if y is not None else rng.uniform(self.lo, self.hi), self.lo, self.hi)
        self.y_target = self.y0
        if x is not None:
            self.x = x
        elif onscreen:
            self.x = rng.uniform(0, scene.cols - self.W)
        else:
            self.x = -self.W - 1 if self.dir > 0 else scene.cols + 1
        self.vx, self.vy = self.dir * self.speed, 0.0
        self.zap = 0.0       # éclair quand elle pique
        self.scared = 0.0    # fuite quand la tortue s'approche
        self.alive = True
        self.hitbox = Body(self, "jelly", pushy=True)
        self.refresh()

    @property
    def face(self):
        return self.dir

    def focus_row(self):
        return self.y0 + 1

    def scare(self, other):
        """Elle file en pulsant vite, vers le haut ou vers le bas."""
        self.scared, self.zap = 3.0, 0.4
        up = self.y0 + 1.5 <= other.cy
        if up and self.y0 - 9 < self.lo:
            up = False
        elif not up and self.y0 + 9 > self.hi:
            up = True
        self.y_target = clamp(self.y0 + (-10 if up else 10), self.lo, self.hi)

    def update(self, dt, scene, env, bodies):
        self.zap -= dt
        self.scared -= dt
        scared = self.scared > 0
        self.pulse += dt * self.rate * (2.5 if scared else 1.0)
        near = [b for b in self.around(bodies, 40) if b.kind in ("jelly", "static", "visitor")]
        fish = [b for b in self.around(bodies, 12) if b.kind == "fish"]
        vx = self.dir * self.speed * env.speed * (1.6 if scared else 1.0)
        vx, _ = self.cruise(near, vx, 6.0, 0.7)
        # elle ne pousse pas les poissons : elle ralentit derrière celui qui lui barre la route
        b, _ = self.first_contact(fish, vx, 2.0)
        if b is not None:
            vx = self.brake(b, vx)
        self.vx = approach(self.vx, vx, 1.5 * dt)
        vy_max = 2.2 if scared else 0.7
        vy = clamp((self.y_target - self.y0) * 1.2, -vy_max, vy_max)
        self.vy = approach(self.vy, vy, 3.0 * dt)
        if not self.unstick(near, dt, 3.0):
            # ni de côté, ni en montant ou en descendant, elle n'entre dans un poisson
            if not self.nudge(self.x + self.vx * dt, self.y0, near, fish):
                self.vx = 0.0
            if self.vy and not self.nudge(self.x, self.y0 + self.vy * dt, near, fish):
                self.vy = 0.0
        self.refresh()

    def gone(self, cols):
        return (self.dir > 0 and self.x > cols + 1) or (self.dir < 0 and self.x < -self.W - 1)

    def draw(self, grid, env, t):
        p = self.pulse % 1.0
        if p < 0.25:  # contraction : la méduse remonte d'un coup
            lift, frame = 1.6 * (p / 0.25), S.JELLY_FRAMES[1]
        else:         # relâchement : elle redescend doucement
            lift, frame = 1.6 * (1 - (p - 0.25) / 0.75), S.JELLY_FRAMES[0]
        x0, y0 = iround(self.x), iround(self.y0 - lift)
        flash = self.zap > 0 and int(t * 14) % 2 == 0
        glow = 1.0 if self.zap > 0 else 0.15 + 0.85 * env.glow
        color = S.ZAP_COLOR if flash else self.color
        tcolor = S.ZAP_COLOR if flash else self.tcolor
        draw_sprite(grid, env, frame, x0, y0, lambda ch, row: color, 0.9, glow)
        k = int(t * 2.2 + self.sway)
        top = y0 + len(frame)
        for dx, n in self.tentacles:
            for i in range(n):
                sway = (i + k + dx) % 2
                c = env.glow_shade(tcolor, glow * (1 - i / (n + 2)), 0.8)
                grid.put(x0 + dx + sway, top + i, "(" if sway == 0 else ")", c)
        if flash:     # l'éclair de la piqûre illumine les alentours
            grid.light(x0 + 4, y0 + 1, 9, S.ZAP_COLOR, 0.9)
        elif env.glow > 0.05:
            grid.light(x0 + 4, y0 + 1, 6.5, self.color, 0.3 * env.glow)


# --- Grands visiteurs ---------------------------------------------------------

class Visitor(Swimmer):
    """Créature ou engin qui traverse l'aquarium d'un bord à l'autre. Il contourne les
    méduses et le décor ; les poissons, eux, s'écartent sur son passage."""
    kind = "visiteur"
    FRAMES = None
    SPEED = (2.0, 3.0)
    ANIM = 0.0   # images par seconde
    BOB = 0.4
    VY = 1.2     # vitesse verticale max pour changer de couloir

    def __init__(self, rng, scene, onscreen=False):
        self.rng = rng
        self.right, self.left, self.w = S.orient(self.FRAMES)
        self.h = max(len(f) for f in self.FRAMES)
        self.dir = rng.choice((-1, 1))
        self.speed = rng.uniform(*self.SPEED)
        self.top_off, self.bot_off = -self.BOB, self.h + self.BOB
        self.lo = scene.water_top + 1 + self.BOB
        self.hi = max(self.lo, scene.floor_y - 2 - self.bot_off)   # au-dessus du crabe
        self.y0 = self.y_target = self.pick_y(rng, self.lo, self.hi)
        if onscreen:
            self.x = rng.uniform(0, max(0, scene.cols - self.w))
        else:
            self.x = -self.w - 1 if self.dir > 0 else scene.cols + 1
        self.phase = rng.uniform(0, 6.28)
        self.vx, self.vy = self.dir * self.speed, 0.0
        self.mark = None
        self.alive = True
        self.hitbox = Body(self, "visitor", pushy=True)
        self.refresh()

    @property
    def face(self):
        return self.dir

    def pick_y(self, rng, lo, hi):
        return rng.uniform(lo, hi)

    def enter(self, scene, rng):
        """Choisit une hauteur d'entrée qui ne touche ni méduse ni autre visiteur
        (False s'il n'y en a pas pour l'instant)."""
        for _ in range(10):
            if scene.fits(self, scene.jellies + scene.visitors):
                return True
            self.y0 = self.y_target = self.pick_y(rng, self.lo, self.hi)
            self.refresh()
        return False

    def y(self, t):
        return iround(self.y0 + math.sin(t * 0.4 + self.phase) * self.BOB)

    def mark_pos(self, t):
        return iround(self.x + self.w / 2), self.y(t) - 1

    def update(self, dt, scene, env, bodies):
        if self.mark is not None:
            self.mark[1] -= dt
            if self.mark[1] <= 0:
                self.mark = None
        near = [b for b in self.around(bodies, 60) if b.kind in ("jelly", "static", "visitor")]
        vx = self.steer(dt, scene, near, self.dir * self.speed * env.speed)
        self.vx = approach(self.vx, vx, 3.0 * dt)
        vy = clamp((self.y_target - self.y0) * 1.2, -self.VY, self.VY)
        self.vy = approach(self.vy, vy, 2.0 * dt)
        moved_x, _ = self.move_to(self.x + self.vx * dt, self.y0, near)
        if not moved_x:
            self.vx = 0.0
        # en hauteur, il ne monte pas sur les poissons : il attend qu'ils se poussent
        if self.vy:
            fish = [b for b in self.around(bodies, 2) if b.kind == "fish"]
            if not self.nudge(self.x, self.y0 + self.vy * dt, near, fish):
                self.vy = 0.0
        self.refresh()

    def steer(self, dt, scene, near, vx):
        return self.cruise(near, vx, 5.0, self.VY)[0]

    def gone(self, cols):
        return (self.dir > 0 and self.x > cols + 1) or (self.dir < 0 and self.x < -self.w - 1)

    def frame(self, t):
        frames = self.right if self.dir > 0 else self.left
        return frames[int(t * self.ANIM) % len(frames)] if self.ANIM else frames[0]

    def color_of(self, ch, row):
        return (200, 200, 200)

    def draw(self, grid, env, t):
        draw_sprite(grid, env, self.frame(t), iround(self.x), self.y(t), self.color_of)


class Shark(Visitor):
    kind = "requin"
    FRAMES = [S.SHARK]
    SPEED = (8.0, 11.0)
    VY = 2.5

    def color_of(self, ch, row):
        return S.EYE_COLOR if ch in S.EYE_CHARS else S.SHARK_COLOR


class Turtle(Visitor):
    """Tortue de mer. Elle adore les méduses : elle va en voir une de près,
    et la méduse s'enfuit en pulsant."""
    kind = "tortue"
    FRAMES = S.TURTLE_FRAMES
    SPEED = (2.0, 3.0)
    ANIM = 1.2
    BOB = 0.6
    HEAD = 2   # ligne de la tête dans le dessin

    def __init__(self, rng, scene, onscreen=False):
        super().__init__(rng, scene, onscreen)
        self.prey = None
        self.nibble = 0.0
        self.curious_in = rng.uniform(1, 4)

    def pick_y(self, rng, lo, hi):
        return rng.uniform((lo + hi) / 2, hi)

    def mark_pos(self, t):
        return iround(self.x) + (self.w - 2 if self.dir > 0 else 1), self.y(t)

    def steer(self, dt, scene, near, vx):
        self.curious_in -= dt
        mid = self.x + self.w / 2
        j = self.prey
        if j is None and self.curious_in <= 0:
            self.curious_in = self.rng.uniform(3, 6)
            ahead = [j for j in scene.jellies if j.alive and j.scared <= 0 and scene.on_screen(j)
                     and 0 < (j.hitbox.cx - mid) * self.dir < 80]
            if ahead:
                self.prey = j = min(ahead, key=lambda j: abs(j.hitbox.cx - mid))
                self.mark = ["?", 2.0]
        if j is None:
            return super().steer(dt, scene, near, vx)
        if not j.alive or j.scared > 0 or (j.hitbox.cx - mid) * self.dir < 0:
            self.prey, self.nibble = None, 0.0
            return super().steer(dt, scene, near, vx)
        # tête à la hauteur de l'ombrelle, puis on s'approche tout doucement
        # (on freine devant elle même avant d'être aligné, pour ne pas lui rentrer dedans)
        self.y_target = clamp(j.y0 + 1 - self.HEAD, self.lo, self.hi)
        jb = j.hitbox
        b, _ = self.first_contact(near, vx, 5.0)
        if b is not None:
            vx = self.brake(b, vx)
        vx = self.brake(jb, vx)
        gap = jb.x0 - (self.x + self.w) if self.dir > 0 else self.x - jb.x1
        top, bot = self.band()
        if gap < STOP_GAP + 1.5 and top < jb.y1 and jb.y0 < bot and abs(self.y0 - self.y_target) < 1.0:
            self.nibble += dt
            if self.nibble > 1.0:
                j.scare(self.hitbox)
                self.prey, self.nibble = None, 0.0
                self.curious_in = self.rng.uniform(25, 50)
        return vx

    def color_of(self, ch, row):
        if ch == "o":
            return S.EYE_COLOR
        if ch in "()=" or row == 3 or (row == 1 and ch in ".-"):
            return S.TURTLE_SKIN
        if row == 1 and ch in "/\\":
            return S.TURTLE_PATTERN
        return S.TURTLE_SHELL


class Submarine(Visitor):
    """Petit sous-marin aux hublots éclairés, qui émet des « pings » sonar."""
    kind = "sousmarin"
    FRAMES = [S.SUB]
    SPEED = (3.0, 4.2)
    BOB = 0.3
    VY = 0.8

    def __init__(self, rng, scene, onscreen=False):
        super().__init__(rng, scene, onscreen)
        self.nose = S.mouth_row(S.SUB)
        self.pings = []
        self.ping_in = 1.0
        self.surface_y = scene.surface_y
        # hublots (vers la droite) : ils éclairent l'eau autour d'eux la nuit
        self.ports = [(r, c) for r, l in enumerate(self.right[0]) for c, ch in enumerate(l) if ch == "o"]

    def update(self, dt, scene, env, bodies):
        super().update(dt, scene, env, bodies)
        self.ping_in -= dt
        if self.ping_in <= 0:
            self.ping_in = 3.0
            nx = self.x + self.w if self.dir > 0 else self.x - 1
            self.pings.append([nx, self.y0 + self.nose, 0.0, self.dir])
        for p in self.pings:
            p[2] += dt
        self.pings = [p for p in self.pings if p[2] < 2.4]

    def color_of(self, ch, row):
        return S.SUB_LIGHT if ch == "o" else S.SUB_COLOR

    def draw(self, grid, env, t):
        x0, y0 = iround(self.x), self.y(t)
        draw_sprite(grid, env, self.frame(t), x0, y0, self.color_of,
                    glow=0.4 + 0.6 * env.glow, glow_chars={"o"})
        if env.glow > 0.05:
            for r, c in self.ports:
                grid.light(x0 + (c if self.dir > 0 else self.w - 1 - c), y0 + r, 4.0, S.SUB_LIGHT,
                           0.28 * env.glow)
            # projecteur à l'avant, un peu vers le bas
            nx = x0 + self.w if self.dir > 0 else x0 - 1
            ang = 0.2 if self.dir > 0 else math.pi - 0.2
            grid.light(nx, y0 + self.nose, 26, S.LAMP_LIGHT, 0.7 * env.glow, beam=(ang, 0.3))
        base = env.glow_shade(S.SONAR_COLOR, 0.5)
        ch_ring = {1: ")", -1: "("}
        for px, py, age, d in self.pings:
            fade = 1 - age / 2.4
            # deux anneaux concentriques : l'onde principale et son écho plus pâle
            for r, k in ((2 + age * 16, 1.0), (age * 16 - 2, 0.5)):
                if r <= 1:
                    continue
                ry = int(r / 2.2)
                for dy in range(-ry, ry + 1):
                    inside = r * r - (dy * 2.2) ** 2
                    y = int(round(py)) + dy
                    if inside < 0 or y <= self.surface_y:
                        continue
                    x = int(round(px + d * math.sqrt(inside)))
                    if grid.free(x, y):   # l'onde passe derrière les animaux et le décor
                        grid.put(x, y, ch_ring[d],
                                 env.in_water(base, fade * k, (y + 0.5) / grid.rows))


def _cmaps(cmaps, w):
    """Cartes de couleurs vers la droite et vers la gauche (simple miroir)."""
    right = [[l.ljust(w) for l in m] for m in cmaps]
    return right, [[l[::-1] for l in m] for m in right]


class Diver(Visitor):
    """Plongeur. Il saute à l'eau (éclaboussure), descend debout, nage en explorant
    (il ouvre parfois le coffre au trésor), puis remonte et ressort. Il souffle des
    bulles ; les poissons curieux l'escortent, les timides sursautent devant lui.
    La nuit, sa lampe éclaire ce qu'elle vise.

    États : chute (le saut), descente, explore, remontee, sortie."""
    kind = "plongeur"
    FRAMES = S.DIVER_SWIM
    SPEED = (2.2, 3.2)
    ANIM = 2.4
    BOB = 0.3
    VY = 1.0

    def __init__(self, rng, scene, onscreen=False):
        super().__init__(rng, scene, onscreen)
        w = self.w
        vr, vl, vw = S.orient(S.DIVER_VERT)
        self.poses = {
            "nage": (self.right, self.left, w, self.h) + _cmaps(S.DIVER_SWIM_CMAP, w),
            "debout": (vr, vl, vw, max(len(f) for f in S.DIVER_VERT)) + _cmaps(S.DIVER_VERT_CMAP, vw),
        }
        self.lamp = next((r, l.index("l")) for r, l in enumerate(self.poses["nage"][4][0]) if "l" in l)
        self.water_top, self.floor_y = scene.water_top, scene.floor_y
        self.state_t = 0.0
        self.bubble_in = rng.uniform(0.8, 2.0)
        self.scare_in = rng.uniform(3, 6)
        self.wander_in = rng.uniform(6, 12)
        self.goal = None          # place visée : au-dessus du coffre
        self.hover = 0.0
        self.chest_done = False
        self.splashed = False     # entré dans l'eau
        self.out = False          # ressorti de l'eau
        self.sweep = rng.uniform(0, 6.28)
        self.done = False
        self.pose = "nage"
        self.set_pose("nage")
        if onscreen:
            self.state = "explore"
            self.explore_t = rng.uniform(35, 60)
        else:
            self.state = "chute"
            self.explore_t = rng.uniform(35, 70)
            self.set_pose("debout")
            self.depth = rng.uniform((self.lo + self.hi) / 2, self.hi)
            self.x = rng.uniform(11, max(12, scene.cols - self.w - 16))
            self.y0 = self.y_target = -self.h - 0.5      # encore hors de l'eau, hors de l'écran
            self.vx, self.vy = 0.0, 8.0
        self.refresh()

    # --- posture --------------------------------------------------------------
    def set_pose(self, pose):
        """Nage à l'horizontale, ou debout pour descendre et remonter (même centre)."""
        cx, cy = self.x + self.w / 2, self.y0 + self.h / 2
        self.pose = pose
        self.right, self.left, self.w, self.h, self.cmap_r, self.cmap_l = self.poses[pose]
        self.top_off, self.bot_off = -self.BOB, self.h + self.BOB
        self.lo = self.water_top + 1 + self.BOB
        self.hi = max(self.lo, self.floor_y - 2 - self.bot_off)
        self.x, self.y0 = cx - self.w / 2, cy - self.h / 2

    def try_pose(self, pose, bodies, cols):
        """Change de posture seulement si la nouvelle place est libre."""
        old = (self.pose, self.x, self.y0)
        self.set_pose(pose)
        ok = (self.lo <= self.y0 <= self.hi and 1 <= self.x and self.x + self.w <= cols - 1
              and self.penetration(self.x, self.y0, self.around(bodies, 4)) == 0)
        if ok:
            self.y_target = self.y0
        else:
            self.set_pose(old[0])
            self.x, self.y0 = old[1], old[2]
        return ok

    def enter(self, scene, rng):
        """Avant de sauter, il choisit un endroit où rien ne gêne sa descente."""
        if self.state != "chute":
            return super().enter(scene, rng)
        others = [o.hitbox for o in scene.jellies + scene.visitors] + scene.static
        for _ in range(15):
            x = rng.uniform(11, max(12, scene.cols - self.w - 16))
            box = (x - 2, scene.water_top, x + self.w + 2, self.depth + self.bot_off + 1.5)
            if all(overlap(b, *box, 2.0) == 0 for b in others):
                self.x = x
                self.refresh()
                return True
        return False

    # --- boucle ---------------------------------------------------------------
    def update(self, dt, scene, env, bodies):
        if self.mark is not None:
            self.mark[1] -= dt
            if self.mark[1] <= 0:
                self.mark = None
        self.state_t += dt
        getattr(self, "do_" + self.state)(dt, scene, env, bodies)
        self.breathe(dt, scene)
        self.refresh()

    def set_state(self, state):
        self.state, self.state_t = state, 0.0

    def do_chute(self, dt, scene, env, bodies):
        """Le saut : il tombe dans l'eau en éclaboussant, puis l'eau le freine."""
        if not self.splashed and self.y0 + self.h >= scene.level_at(self.x + self.w / 2):
            self.splashed = True
            scene.splash(self.x + self.w / 2, 1.0)
        if self.splashed:
            self.vy = approach(self.vy, 1.2, 10.0 * dt)
        near = self.around(bodies, 3)
        ny = self.y0 + self.vy * dt
        if self.penetration(self.x, ny, near) <= self.penetration(self.x, self.y0, near) + 1e-9:
            self.y0 = ny
        else:
            self.vy = 0.0       # un poisson juste dessous : il attend qu'il se pousse
        if self.y0 >= self.lo:
            self.set_state("descente")

    def do_descente(self, dt, scene, env, bodies):
        near = self.around(bodies, 3)
        if self.y0 < self.depth - 0.05:
            self.vy = approach(self.vy, min(1.3, (self.depth - self.y0) * 1.5 + 0.2), 2.0 * dt)
            if not self.nudge(self.x, min(self.depth, self.y0 + self.vy * dt), near):
                self.vy = 0.0
        elif self.try_pose("nage", bodies, scene.cols):
            self.vy = 0.0
            self.set_state("explore")
        elif self.state_t > 6:   # pas la place de s'allonger ici : un peu plus haut ou plus bas
            self.depth = clamp(self.depth + self.rng.choice((-3, 3)), self.lo, self.hi)
            self.state_t = 0.0

    def do_explore(self, dt, scene, env, bodies):
        self.explore_t -= dt
        rng = self.rng
        near = [b for b in self.around(bodies, 60) if b.kind in ("jelly", "static", "visitor")]
        if self.goal is None:
            self.look_for_chest(scene)
        if self.goal is not None:
            vx = self.visit_chest(dt, scene, near)
        else:
            vx = self.cruise(near, self.dir * self.speed * env.speed, 5.0, self.VY)[0]
            if (self.dir > 0 and self.x + self.w > scene.cols - 3) or (self.dir < 0 and self.x < 3):
                self.dir = -self.dir       # demi-tour au bord de l'aquarium
            self.wander_in -= dt
            if self.wander_in <= 0:        # il change de profondeur de temps en temps
                self.wander_in = rng.uniform(7, 14)
                y = rng.uniform(self.lo, self.hi)
                if band_free(near, self.x, self.x + self.w, self.vx,
                             y + self.top_off - MV, y + self.bot_off + MV, 3.0, 1.5):
                    self.y_target = y
        self.vx = approach(self.vx, vx, 3.0 * dt)
        vy = clamp((self.y_target - self.y0) * 1.2, -self.VY, self.VY)
        self.vy = approach(self.vy, vy, 2.0 * dt)
        moved_x, _ = self.move_to(self.x + self.vx * dt, self.y0, near)
        if not moved_x:
            self.vx = 0.0
        if self.vy:   # il ne monte ni ne descend sur un poisson : il attend qu'il se pousse
            fish = [b for b in self.around(bodies, 2) if b.kind == "fish"]
            if not self.nudge(self.x, self.y0 + self.vy * dt, near, fish):
                self.vy = 0.0
        self.scare_fish(dt, scene)
        if self.explore_t <= 0 and self.goal is None and self.try_pose("debout", bodies, scene.cols):
            self.vx = self.vy = 0.0
            self.set_state("remontee")

    def look_for_chest(self, scene):
        chest = scene.chest
        if self.chest_done or chest.is_open or self.explore_t < 15:
            return
        cb = chest.hitbox
        ahead = (cb.cx - (self.x + self.w / 2)) * self.dir
        gx, gy = cb.cx - self.w / 2, cb.y0 - 1.0 - self.bot_off
        if 0 < ahead < 50 and self.lo <= gy <= self.hi and 1 <= gx <= scene.cols - self.w - 1:
            self.goal = (gx, gy)
            self.hover = 0.0
            self.state_t = 0.0

    def visit_chest(self, dt, scene, near):
        """Il vient flotter au-dessus du coffre, l'ouvre, admire le trésor, puis repart."""
        gx, gy = self.goal
        chest = scene.chest
        self.y_target = gy
        vx = clamp(gx - self.x, -self.speed, self.speed)
        if abs(gx - self.x) > 1.0:
            self.dir = 1 if gx > self.x else -1
        b, _ = self.first_contact(near, vx, 3.0)
        if b is not None:
            vx = self.brake(b, vx)
        if abs(gx - self.x) < 1.0 and abs(gy - self.y0) < 0.5:
            self.hover += dt
            if self.hover > 1.0 and not self.chest_done:
                self.chest_done = True
                if chest.open():
                    scene.attract(chest, 2)
                    self.mark = ["!", 2.5]
            if self.hover > 7.0:
                self.goal = None
        elif self.state_t > 25:      # il n'y arrive pas : tant pis
            self.goal, self.chest_done = None, True
        return vx

    def scare_fish(self, dt, scene):
        """Un poisson timide, juste devant lui, sursaute et file."""
        self.scare_in -= dt
        if self.scare_in > 0:
            return
        self.scare_in = self.rng.uniform(3.0, 6.0)
        mid = self.x + self.w / 2
        for f in scene.fish:
            if f.mode != "swim" or f.angler:
                continue
            fb = f.hitbox
            ahead = (fb.cx - mid) * self.dir
            if self.w / 2 < ahead < self.w / 2 + 12 and fb.y0 < self.y0 + self.h + 2 and self.y0 - 2 < fb.y1:
                if self.rng.random() < 0.5:
                    f.startle(mid, up=fb.cy < self.y0 + self.h / 2)
                return

    def do_remontee(self, dt, scene, env, bodies):
        near = self.around(bodies, 3)
        if self.y0 > self.lo + 0.02:
            self.vy = approach(self.vy, -1.3, 2.0 * dt)
            if not self.nudge(self.x, max(self.lo, self.y0 + self.vy * dt), near):
                self.vy = 0.0
        else:   # tout en haut, il n'y a plus personne au-dessus de lui
            self.set_state("sortie")

    def do_sortie(self, dt, scene, env, bodies):
        """Il sort de l'eau (petite éclaboussure) et disparaît par le haut."""
        self.vy = approach(self.vy, -3.0, 4.0 * dt)
        self.y0 += self.vy * dt
        if not self.out and self.y0 + self.h < scene.level_at(self.x + self.w / 2):
            self.out = True
            scene.splash(self.x + self.w / 2, 0.6)
        if self.y0 + self.h < -0.5:
            self.done = True

    def head(self):
        if self.pose == "nage":
            return iround(self.x) + (self.w - 2 if self.dir > 0 else 1), self.y0 + 0.5
        return iround(self.x) + 2, self.y0 - 0.5

    def breathe(self, dt, scene):
        """Toutes les quelques secondes, une colonne de bulles s'échappe du détendeur."""
        hx, hy = self.head()
        if hy < scene.level_at(hx) + 1.0:
            return            # la tête est hors de l'eau
        self.bubble_in -= dt
        if self.bubble_in <= 0:
            self.bubble_in = self.rng.uniform(2.5, 4.0)
            # deux ou trois bulles en chapelet, jamais côte à côte
            for k in range(self.rng.randint(2, 3)):
                scene.bubbles.append(Bubble(hx + k % 2, hy - k * 1.4, self.rng))

    def gone(self, cols):
        return self.done

    def draw(self, grid, env, t):
        right = self.dir > 0
        frames = self.right if right else self.left
        cmaps = self.cmap_r if right else self.cmap_l
        moving = abs(self.vx) > 0.4 or abs(self.vy) > 0.4
        k = int(t * (self.ANIM if moving else 0.7)) % len(frames)
        x0, y0 = iround(self.x), self.y(t)
        draw_sprite(grid, env, frames[k], x0, y0, lambda key, row: S.DIVER_COLORS[key], cmap=cmaps[k])
        # la lampe : discrète le jour, elle fait un vrai faisceau la nuit
        s = 0.12 + 0.68 * env.glow
        if self.pose == "nage":
            r, c = self.lamp
            lx = x0 + (c + 1 if right else self.w - 2 - c)
            tilt = 0.3 + 0.2 * math.sin(t * 0.45 + self.sweep)   # il balaie lentement
            grid.light(lx, y0 + r, 24, S.LAMP_LIGHT, s, beam=(tilt if right else math.pi - tilt, 0.32))
        elif self.state in ("descente", "remontee"):
            down = self.state == "descente"
            grid.light(x0 + 2, y0 + (self.h if down else -1), 18, S.LAMP_LIGHT, 0.8 * s,
                       beam=(math.pi / 2 if down else -math.pi / 2, 0.3))


# --- Petits éléments ------------------------------------------------------------

class Bubble:
    def __init__(self, x, y, rng):
        self.x = x
        self.y = float(y)
        self.y_start = y
        self.vy = rng.uniform(2.5, 4.5)
        self.phase = rng.uniform(0, 6.28)

    def update(self, dt, scene, env):
        self.y -= self.vy * dt

    def gone(self, scene):
        return self.y <= scene.level_at(self.x)   # elle éclate en atteignant la vague

    def draw(self, grid, env, t):
        risen = self.y_start - self.y
        ch = "." if risen < 2 else ("o" if risen < 10 else "O")
        x = int(self.x) + (1 if math.sin(t * 2.5 + self.phase + self.y * 0.4) > 0.85 else 0)
        y = int(self.y)
        # elle passe derrière les animaux, et ne se colle pas à une autre bulle (pas de « OOO »)
        if grid.free(x, y) and not (grid.char(x - 1, y) in "oO" or grid.char(x + 1, y) in "oO"):
            grid.put(x, y, ch, env.shade(S.BUBBLE_COLOR))


class Flake:
    """Paillette de nourriture qui coule doucement."""

    def __init__(self, x, y, rng):
        self.x = float(x)
        self.y = float(y)
        self.vy = rng.uniform(0.9, 1.6)
        self.phase = rng.uniform(0, 6.28)
        self.ch = rng.choice(S.FOOD_CHARS)
        self.rest = 0.0  # temps passé posée sur le sable

    def update(self, dt, scene):
        if self.y < scene.floor_y:
            self.y = min(scene.floor_y, self.y + self.vy * dt)
            self.x += math.sin(scene.t * 1.3 + self.phase) * 0.6 * dt
        else:
            self.rest += dt

    def gone(self):
        return self.rest > 15

    def draw(self, grid, env):
        if grid.free(iround(self.x), int(self.y)):   # elle passe derrière les animaux
            grid.put(iround(self.x), int(self.y), self.ch, env.shade(S.FOOD_COLOR))


class Heart:
    """Petit cœur qui s'élève quand deux poissons se rencontrent."""
    LIFE = 2.4

    def __init__(self, x, y, delay=0.0):
        self.x, self.y, self.age = x, y, -delay

    def update(self, dt):
        self.age += dt

    def gone(self):
        return self.age >= self.LIFE

    def draw(self, grid, env):
        if self.age < 0:
            return
        y = self.y - int(self.age * 0.9)
        fade = min(1.0, (self.LIFE - self.age) / 0.8)
        c = env.glow_shade(S.HEART_COLOR, 0.6 * env.glow)
        if grid.free(self.x, y):
            grid.put(self.x, y, S.HEART, env.in_water(c, fade, (y + 0.5) / grid.rows))


class Splash:
    """Éclaboussure à la surface (un plongeur qui saute ou ressort) : des gouttes
    jaillissent et retombent, et des rides s'éloignent sur l'eau."""
    LIFE = 3.5

    def __init__(self, x, y, rng, big=1.0):
        self.x, self.y, self.big, self.age = x, y, big, 0.0
        self.drops = [[x + rng.uniform(-2.0, 2.0), y - 0.3, rng.uniform(-6, 6) * big,
                       -rng.uniform(5, 10) * big] for _ in range(int(14 * big))]

    def update(self, dt, scene):
        self.age += dt
        for d in self.drops:
            d[3] += 24 * dt          # elles retombent
            d[0] += d[2] * dt
            d[1] += d[3] * dt
        self.drops = [d for d in self.drops if d[3] < 0 or d[1] < scene.level_at(d[0])]

    def disp(self, x):
        """Soulèvement de l'eau en x (en lignes) : une gerbe, puis des rides qui s'étalent."""
        r, a = abs(x - self.x), self.age
        if r > 3 + 16 * a:
            return 0.0
        return self.big * 1.1 * math.exp(-1.1 * a - 0.05 * r) * math.cos(0.8 * r - 7.0 * a)

    def gone(self):
        return self.age > self.LIFE and not self.drops

    def draw(self, grid, env):
        c = env.shade(S.SPRAY_COLOR)
        for x, y, vx, vy in self.drops:
            gx, gy = iround(x), int(y)
            if grid.free(gx, gy):
                grid.put(gx, gy, "'" if vy < -3 else ("." if vy > 3 else "°"), c)


class Seaweed:
    """Algue qui ondule. Certaines sont phosphorescentes : la nuit, une onde de
    lumière remonte le long de leur tige de temps en temps."""

    def __init__(self, x, height, rng):
        self.x = x
        self.h = height
        self.color = rng.choice(S.SEAWEED_COLORS)
        self.rate = rng.uniform(0.8, 1.6)
        self.phase = rng.uniform(0, 10)
        self.front = rng.random() < 0.5
        self.lum = rng.random() < 0.4
        self.lum_period = rng.uniform(5.0, 11.0)
        self.lum_phase = rng.uniform(0, 11.0)

    def draw(self, grid, env, t, base_y):
        k = int(t * self.rate + self.phase)
        dim = 1.0 if self.front else 0.7
        c = env.shade(self.color, dim)
        glow = env.glow if self.lum else 0.0
        head = None
        if glow > 0.05:   # l'onde de lumière monte d'environ 5 lignes par seconde
            head = ((t + self.lum_phase) % self.lum_period) * 5.0
            if head > self.h + 2:
                head = None
        for i in range(self.h):
            sway = (i + k) % 2
            ci = c
            if head is not None:
                a = 1 - abs(i - head) / 2.5
                if a > 0:
                    ci = env.glow_shade(S.SEAWEED_GLOW, glow * a, dim)
            grid.put(self.x + sway, base_y - i, "(" if sway == 0 else ")", ci)
        if head is not None and head < self.h:
            grid.light(self.x, base_y - head, 3.5, S.SEAWEED_GLOW, 0.4 * glow * dim)


class Coral:
    """Corail ou anémone posé sur le sable : coloré le jour, il luit doucement la nuit,
    chacun à son rythme. Les tentacules de l'anémone ondulent."""

    def __init__(self, frames, x, base_y, color, rng):
        self.frames = [S.pad(f) for f in frames]
        self.w = max(len(l) for f in self.frames for l in f)
        self.h = len(self.frames[0])
        self.x, self.y = x, base_y - self.h + 1
        self.color = color
        self.rate = rng.uniform(0.4, 0.9)
        self.phase = rng.uniform(0, 6.28)
        self.anim = rng.uniform(0.8, 1.3)

    def draw(self, grid, env, t):
        frame = self.frames[int(t * self.anim + self.phase) % len(self.frames)]
        g = env.glow * (0.55 + 0.45 * math.sin(t * self.rate + self.phase))
        draw_sprite(grid, env, frame, self.x, self.y, lambda ch, row: self.color, 1.0, g)
        if g > 0.03:
            grid.light(self.x + self.w // 2, self.y + self.h // 2, 6.5, self.color, 0.5 * g)


class Crab:
    """Crabe qui se promène sur le sable et ramasse les restes du repas.
    Si un poisson vient le regarder de trop près, il claque des pinces."""

    def __init__(self, rng, scene):
        self.rng = rng
        self.frames = [S.pad(f) for f in S.CRAB_FRAMES]
        self.w = max(len(l) for l in self.frames[0])
        self.h = len(self.frames[0])
        self.snap_frame = [S.CRAB_SNAP.ljust(self.w)] + self.frames[0][1:]
        self.base = scene.floor_y
        self.x = rng.uniform(5, max(6, scene.cols - self.w - 5))
        self.min_x, self.max_x = 1.0, scene.cols - self.w - 1.0
        self.dir = 1
        self.vx = 0.0
        self.pause = 0.0
        self.eating = 0.0
        self.snap = 0.0
        self.walk = rng.uniform(3, 8)
        self.alive = True
        self.hitbox = Body(self, "crab")
        self.refresh()

    @property
    def face(self):
        return self.dir

    def bounds(self):
        return self.x, self.base - self.h + 1, self.x + self.w, self.base + 1

    def refresh(self):
        b = self.hitbox
        b.x0, b.y0, b.x1, b.y1 = self.bounds()
        b.vx = self.vx

    def focus_row(self):
        return self.base - 1

    def settle(self, rng, statics, cols, span=None):
        """Le crabe vit entre deux rochers : on le pose dans le plus grand espace libre du sol
        (au plus span colonnes de promenade, pour laisser de la place aux coraux)."""
        _, y0, _, y1 = self.bounds()
        walls = sorted((b.x0, b.x1) for b in statics if b.y0 < y1 and y0 < b.y1)
        gaps, left = [], 1.0
        for x0, x1 in walls:
            gaps.append((left, x0 - 1.0))
            left = max(left, x1 + 1.0)
        gaps.append((left, cols - 1.0))
        a, b = max(gaps, key=lambda g: g[1] - g[0])
        self.min_x, self.max_x = a, max(a, b - self.w)
        if span is not None and self.max_x - self.min_x > span:
            self.min_x = rng.uniform(self.min_x, self.max_x - span)
            self.max_x = self.min_x + span
        self.x = rng.uniform(self.min_x, self.max_x)
        self.refresh()

    def update(self, dt, scene, env, bodies):
        self.vx = 0.0
        if self.snap > 0:
            self.snap -= dt
            return
        if self.eating > 0:
            self.eating -= dt
            return
        # Le crabe ramasse la nourriture tombée sur le sable (de son côté des rochers)
        cx = self.x + self.w / 2
        lo_f, hi_f = self.min_x + self.w / 2 - 1.4, self.max_x + self.w / 2 + 1.4
        resting = [f for f in scene.food if f.rest > 0 and lo_f <= f.x <= hi_f]
        if resting:
            f = min(resting, key=lambda f: abs(f.x - cx))
            if abs(f.x - cx) < 1.5:
                scene.eat(f)
                self.eating = 0.8
                return
            self.dir = 1 if f.x > cx else -1
            self.pause = 0.0
            self.walk = max(self.walk, 1.0)
        if self.pause > 0:
            self.pause -= dt
            return
        speed = 2.2 * env.speed
        nx = self.x + self.dir * speed * dt
        _, y0, _, y1 = self.bounds()
        for b in bodies:   # un poisson posé devant lui : il attend ou fait demi-tour
            if b.kind == "fish" and overlap(b, nx, y0, nx + self.w, y1) > 0:
                self.pause = self.rng.uniform(0.5, 1.5)
                if self.rng.random() < 0.5:
                    self.dir = -self.dir
                return
        self.x, self.vx = nx, self.dir * speed
        self.walk -= dt
        if self.x < self.min_x or self.x > self.max_x:   # un rocher, le coffre : demi-tour
            self.dir *= -1
            self.x = min(max(self.x, self.min_x), self.max_x)
        if self.walk <= 0:
            self.pause = self.rng.uniform(2, 7)
            self.walk = self.rng.uniform(3, 10)
            if self.rng.random() < 0.5:
                self.dir *= -1

    def draw(self, grid, env, t, base_y):
        if self.snap > 0:
            frame = self.snap_frame if int(t * 8) % 2 else self.frames[0]
        else:
            frame = self.frames[int(t * 4) % 2] if self.vx else self.frames[0]
        y0 = base_y - len(frame) + 1
        draw_sprite(grid, env, frame, iround(self.x), y0,
                    lambda ch, row: S.EYE_COLOR if ch == "o" else S.CRAB_COLOR)


class Chest:
    """Coffre au trésor qui s'ouvre de temps en temps dans un nuage de bulles."""
    DURATION = 12.0

    def __init__(self, x, floor_y):
        self.x = x
        self.base = floor_y
        self.frames = [S.pad(S.CHEST_CLOSED), S.pad(S.CHEST_OPEN)]
        self.w = max(len(l) for f in self.frames for l in f)
        self.h = len(self.frames[0])
        self.open_t = 0.0
        self.acc = 0.0
        self.alive = True
        self.hitbox = Body(self, "static", (x, floor_y - self.h + 1, x + self.w, floor_y + 1))

    @property
    def is_open(self):
        return self.open_t > 0

    def focus_row(self):
        return self.base - 1   # la rangée de pièces d'or

    def open(self):
        if self.open_t > 0:
            return False
        self.open_t = self.DURATION
        return True

    def update(self, dt, scene, env):
        if self.open_t <= 0:
            return
        self.open_t -= dt
        elapsed = self.DURATION - self.open_t
        if 0.4 < elapsed < 3.0:
            self.acc += dt * 9 * max(0.4, env.bubbles)
            while self.acc >= 1:
                self.acc -= 1
                bx = self.x + scene.rng.randint(2, self.w - 3)
                scene.bubbles.append(Bubble(bx, self.base - self.h, scene.rng))

    def draw(self, grid, env, t):
        is_open = self.open_t > 0
        frame = self.frames[1 if is_open else 0]
        sparkle = int(t * 5) % 2

        def color_of(ch, row):
            if ch == "*" and sparkle:
                return (255, 250, 215)
            return S.GOLD if ch in "$*[]" else S.WOOD

        draw_sprite(grid, env, frame, self.x, self.base - self.h + 1, color_of,
                    glow=(0.8 if is_open else 0.3) * env.glow, glow_chars=set("$*[]"))
        if is_open:   # le trésor jette une lueur dorée
            grid.light(self.x + self.w // 2, self.base - 1, 7.5, S.GOLD,
                       (0.2 + 0.5 * env.glow) * (0.85 + 0.15 * sparkle))
