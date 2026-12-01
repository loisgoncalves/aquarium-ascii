"""Collisions et pilotage : les habitants de l'aquarium ne se traversent pas.

Chaque créature (et chaque objet du décor) a une boîte de collision, en colonnes
et en lignes, qui englobe toute la place que son dessin peut prendre (ondulation
comprise). Une créature regarde devant elle : elle freine derrière un obstacle,
ou change de couloir de nage pour le contourner. En dernier recours, un
déplacement qui ferait se chevaucher deux boîtes est refusé.
"""
import math

GAP = 1.0        # colonnes vides minimales entre deux créatures côte à côte
STOP_GAP = 2.0   # écart auquel on s'arrête derrière un obstacle
MV = 0.6         # marge verticale quand on choisit un couloir de nage


def clamp(v, lo, hi):
    return lo if v < lo else hi if v > hi else v


def approach(v, target, step):
    if abs(target - v) <= step:
        return target
    return v + step if target > v else v - step


def iround(v):
    """Arrondi qui conserve les écarts : deux boîtes disjointes restent disjointes à l'écran."""
    return math.floor(v + 0.5)


class Body:
    """Boîte [x0, x1) x [y0, y1) et vitesse horizontale d'une créature ou d'un objet du décor.
    Un corps « pushy » (grand visiteur, méduse) ne s'écarte pas pour les poissons :
    c'est à eux de lui laisser la place."""
    __slots__ = ("ent", "kind", "x0", "y0", "x1", "y1", "vx", "pushy")

    def __init__(self, ent, kind, box=(0.0, 0.0, 0.0, 0.0), pushy=False):
        self.ent, self.kind, self.pushy = ent, kind, pushy
        self.x0, self.y0, self.x1, self.y1 = box
        self.vx = 0.0

    @property
    def cx(self):
        return (self.x0 + self.x1) * 0.5

    @property
    def cy(self):
        return (self.y0 + self.y1) * 0.5


def overlap(b, x0, y0, x1, y1, gap=GAP):
    """Profondeur du chevauchement entre b et une boîte (0 s'il reste au moins gap colonnes)."""
    ox = min(x1, b.x1) - max(x0, b.x0) + gap
    if ox <= 0:
        return 0.0
    oy = min(y1, b.y1) - max(y0, b.y0)
    return min(ox, oy) if oy > 0 else 0.0


def overlap_area(b, x0, y0, x1, y1, gap=GAP):
    """Surface du chevauchement (marge de gap colonnes comprise) : elle grandit dès qu'on
    s'enfonce, dans un sens comme dans l'autre."""
    ox = min(x1, b.x1) - max(x0, b.x0) + gap
    if ox <= 0:
        return 0.0
    oy = min(y1, b.y1) - max(y0, b.y0)
    return ox * oy if oy > 0 else 0.0


def contact_time(x0, x1, vx, b, horizon, gap=GAP):
    """Dans combien de secondes [x0, x1), qui avance à vx, arrive à moins de gap colonnes de b.
    0 si c'est déjà le cas, None si cela n'arrive pas avant horizon."""
    c1 = b.x0 - x1 - gap     # >= 0 : b est à droite
    c2 = x0 - b.x1 - gap     # >= 0 : b est à gauche
    if c1 < 0 and c2 < 0:
        return 0.0
    r = b.vx - vx
    if c1 >= 0:
        t = c1 / -r if r < -1e-6 else None
    else:
        t = c2 / r if r > 1e-6 else None
    return t if t is not None and t <= horizon else None


def band_free(bodies, x0, x1, vx, top, bot, horizon, gap=GAP, skip=None):
    """Personne n'entrera dans la bande [top, bot) autour de [x0, x1) avant horizon secondes."""
    for b in bodies:
        if b is skip or b.y0 >= bot or top >= b.y1:
            continue
        if contact_time(x0, x1, vx, b, horizon, gap) is not None:
            return False
    return True


class Swimmer:
    """Pilotage commun aux poissons, méduses et grands visiteurs.

    Attend : x, y0 (haut du couloir), w, top_off / bot_off (bande occupée autour de y0),
    lo / hi (limites de y0), y_target, vx et hitbox (Body)."""
    hurry = False   # changement de couloir pressé (pour contourner un obstacle)

    def band(self, y=None):
        y = self.y0 if y is None else y
        return y + self.top_off, y + self.bot_off

    def bounds(self):
        top, bot = self.band()
        return self.x, top, self.x + self.w, bot

    def refresh(self):
        b = self.hitbox
        b.x0, b.y0, b.x1, b.y1 = self.bounds()
        b.vx = self.vx

    def around(self, bodies, reach):
        """Les autres corps à moins de reach colonnes."""
        x0, x1, me = self.x - reach, self.x + self.w + reach, self.hitbox
        return [b for b in bodies if b is not me and b.x0 < x1 and x0 < b.x1]

    def first_contact(self, bodies, vx, horizon):
        """Premier obstacle rencontré en continuant tout droit dans la bande actuelle."""
        top, bot = self.band()
        mid = self.x + self.w * 0.5
        best, best_t = None, horizon
        for b in bodies:
            if b.y0 >= bot or top >= b.y1:
                continue
            if abs(vx) > 0.2 and (b.cx - mid) * vx < 0 and not b.pushy:
                continue  # derrière nous : c'est à lui de faire attention
            t = contact_time(self.x, self.x + self.w, vx, b, horizon)
            if t is not None and t <= best_t:
                best, best_t = b, t
        return best, best_t

    def brake(self, b, vx):
        """Vitesse à ne pas dépasser pour s'arrêter à STOP_GAP de b, ou rester derrière lui."""
        if b.cx >= self.x + self.w * 0.5:
            room = b.x0 - (self.x + self.w) - STOP_GAP
            return min(vx, b.vx + max(0.0, room) * 1.5)
        room = self.x - b.x1 - STOP_GAP
        return max(vx, b.vx - max(0.0, room) * 1.5)

    def pick_lane(self, b, bodies, vx, horizon, vy, prefer=None):
        """Couloir libre le plus proche pour passer au-dessus ou au-dessous de b (None si aucun)."""
        up = b.y0 - MV - self.bot_off - 0.01
        down = b.y1 + MV - self.top_off + 0.01
        ref = self.y0 if prefer is None else prefer
        cands = [y for k in (0.0, 1.5, 3.0, 5.0, 8.0) for y in (up - k, down + k)
                 if self.lo <= y <= self.hi]
        cands.sort(key=lambda y: abs(y - self.y0) + 0.5 * abs(y - ref))
        x0, x1 = self.x, self.x + self.w
        top0, bot0 = self.band()
        for y in cands:
            top, bot = y + self.top_off, y + self.bot_off
            if not band_free(bodies, x0, x1, vx, top - MV, bot + MV, horizon, 1.5):
                continue
            # le trajet vertical doit être dégagé (l'obstacle contourné mis à part)
            s_top, s_bot = (top, top0) if y < self.y0 else (bot0, bot)
            if s_top < s_bot and not band_free(bodies, x0, x1, vx, s_top, s_bot,
                                               abs(y - self.y0) / vy + 0.3, GAP, skip=b):
                continue
            return y
        return None

    def cruise(self, bodies, vx, horizon, vy_fast):
        """Nage droit devant : freine derrière ce qui barre le couloir et, si possible,
        en change pour le contourner. Renvoie (vitesse permise, obstacle ou None)."""
        b, _ = self.first_contact(bodies, vx, horizon)
        if b is None:
            return vx, None
        y = self.y_target
        if abs(y - self.y0) < 0.05 or not band_free(
                bodies, self.x, self.x + self.w, vx,
                y + self.top_off - MV, y + self.bot_off + MV, horizon, 1.5):
            y = self.pick_lane(b, bodies, vx, horizon, vy_fast)
            if y is not None:
                self.y_target, self.hurry = y, True
        return self.brake(b, vx), b

    def penetration(self, px, py, bodies):
        """Chevauchement total avec bodies si l'on était en (px, py) : on ne peut pas
        s'enfoncer davantage, même en glissant le long d'un bord déjà touché."""
        top, bot, w = py + self.top_off, py + self.bot_off, self.w
        return sum(overlap_area(b, px, top, px + w, bot) for b in bodies)

    def move_to(self, nx, ny, bodies):
        """Se déplace vers (nx, ny) sans entrer dans une autre boîte : si le chemin est pris,
        glisse le long de l'obstacle. Renvoie (a bougé en x, a bougé en y)."""
        ny = clamp(ny, self.lo, self.hi)
        x, y = self.x, self.y0
        p0 = self.penetration(x, y, bodies)
        for px, py in ((nx, ny), (nx, y), (x, ny)):
            if (px != x or py != y) and self.penetration(px, py, bodies) <= p0 + 1e-9:
                self.x, self.y0 = px, py
                return px != x, py != y
        return False, False

    def nudge(self, nx, ny, *groups):
        """Va en (nx, ny) sans s'enfoncer davantage dans aucun des groupes de corps
        (le décor d'un côté, les poissons de l'autre…). Renvoie True si c'est fait."""
        ny = clamp(ny, self.lo, self.hi)
        x, y = self.x, self.y0
        if all(self.penetration(nx, ny, g) <= self.penetration(x, y, g) + 1e-9 for g in groups):
            self.x, self.y0 = nx, ny
            return True
        return False

    def unstick(self, bodies, dt, speed=8.0):
        """Si une boîte nous chevauche (un grand visiteur ou une méduse nous a rattrapés),
        on en sort par la sortie la plus proche qui mène à une place libre (coincé entre
        deux méduses, on ne recule pas dans l'autre). Renvoie True si c'était le cas."""
        x0, y0, x1, y1 = self.bounds()
        worst, depth = None, 0.0
        for b in bodies:
            d = overlap(b, x0, y0, x1, y1)
            if d > depth:
                worst, depth = b, d
        if worst is None:
            return False
        b = worst
        # (coût, x, y) : une ligne est environ deux fois plus haute qu'une colonne n'est large
        exits = [((x1 + GAP - b.x0) * 0.5, b.x0 - GAP - self.w - 0.01, self.y0),
                 ((b.x1 + GAP - x0) * 0.5, b.x1 + GAP + 0.01, self.y0),
                 (y1 - b.y0, self.x, b.y0 - self.bot_off - 0.01),
                 (b.y1 - y0, self.x, b.y1 - self.top_off + 0.01)]
        exits = [e for e in exits if self.lo <= e[2] <= self.hi]
        exits.sort(key=lambda e: (self.penetration(e[1], e[2], bodies) > 0, e[0]))
        step = speed * dt
        for _, tx, ty in exits:
            moved = self.move_to(approach(self.x, tx, 2 * step), approach(self.y0, ty, step), bodies)
            if moved != (False, False):
                if moved[1]:
                    self.y_target = self.y0
                break
        return True
