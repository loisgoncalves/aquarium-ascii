"""Grille de caractères colorés et son affichage avec pygame."""
import math
import os
import pygame

FONT_CANDIDATES = [
    r"C:\Windows\Fonts\consola.ttf",
    r"C:\Windows\Fonts\lucon.ttf",
    r"C:\Windows\Fonts\cour.ttf",
]

HALO = 0.22        # intensité de la lueur dans l'eau autour d'une lumière
LIT_GAIN = 1.3     # un caractère éclairé gagne en éclat…
LIT_TINT = 0.32    # … et prend un peu la couleur de la lumière

_KERNELS = {}


def _point_kernel(radius, aspect):
    """Cases éclairées par une lumière ponctuelle : (dx, dy, intensité 0..1)."""
    key = (round(radius * 2) / 2, round(aspect, 1))
    k = _KERNELS.get(key)
    if k is None:
        r, a = key
        k = []
        ry, rx = int(r / a) + 1, int(r) + 1
        for dy in range(-ry, ry + 1):
            for dx in range(-rx, rx + 1):
                d = math.hypot(dx, dy * a) / r
                if d < 1:
                    k.append((dx, dy, (1 - d) ** 2))
        _KERNELS[key] = k
    return k


def _beam_kernel(length, angle, half, aspect, soft=0.0):
    """Cases éclairées par un faisceau (lampe, projecteur, rayon de soleil).
    angle : direction en radians (0 = vers la droite, pi/2 = vers le bas).
    soft : le faisceau naît en douceur sur cette distance (pas de tache à la source)."""
    key = ("faisceau", round(length), round(angle / 0.04), round(half, 2), round(aspect, 1),
           round(soft))
    k = _KERNELS.get(key)
    if k is None:
        L, a, soft = key[1], key[4], key[5]
        ang = key[2] * 0.04
        ca, sa = math.cos(ang), math.sin(ang)
        k = []
        ry = int(L / a) + 1
        for dy in range(-ry, ry + 1):
            for dx in range(-L, L + 1):
                px, py = dx, dy * a
                dist = math.hypot(px, py)
                if dist > L:
                    continue
                if dist < 1.3 and not soft:
                    w = 1.0
                elif dist == 0:
                    continue
                else:
                    off = math.acos(max(-1.0, min(1.0, (px * ca + py * sa) / dist)))
                    if off >= half:
                        continue
                    w = (1 - dist / L) ** 1.3 * (1 - (off / half) ** 2)
                    if soft and dist < soft:
                        u = dist / soft
                        w *= u * u * (3 - 2 * u)
                if w > 0.02:
                    k.append((dx, dy, w))
        if len(_KERNELS) > 400:
            _KERNELS.clear()
        _KERNELS[key] = k
    return k


class Grid:
    def __init__(self, cols, rows, aspect=1.8):
        self.cols, self.rows = cols, rows
        self.aspect = aspect   # hauteur d'une case / largeur (pour des lumières bien rondes)
        self.clear()

    def clear(self):
        n = self.cols * self.rows
        self.ch = [" "] * n
        self.col = [None] * n
        self.solid = bytearray(n)   # intérieur d'un dessin : vide, mais opaque
        self.lights = []
        self.halo = {}
        self.dy = {}    # décalage vertical d'une case (fraction de ligne) : le dandinement

    def light(self, x, y, radius, color, strength=1.0, beam=None):
        """Source de lumière en (x, y) : elle éclaire les caractères autour et donne une
        lueur à l'eau. beam=(angle, demi-ouverture[, douceur]) pour un faisceau de longueur
        radius."""
        if strength > 0.02:
            self.lights.append((int(round(x)), int(round(y)), radius, color, strength, beam))

    def apply_lights(self):
        """Éclaire les caractères proches des lumières et prépare la lueur de l'eau."""
        halo = self.halo = {}
        if not self.lights:
            return
        cols, rows, aspect = self.cols, self.rows, self.aspect
        for lx, ly, radius, (lr, lg, lb), s, beam in self.lights:
            kern = (_point_kernel(radius, aspect) if beam is None
                    else _beam_kernel(radius, beam[0], beam[1], aspect, *beam[2:]))
            for dx, dy, w in kern:
                x, y = lx + dx, ly + dy
                if 0 <= x < cols and 0 <= y < rows:
                    f = s * w
                    i = y * cols + x
                    h = halo.get(i)
                    if h is None:
                        halo[i] = [lr * f, lg * f, lb * f]
                    else:
                        h[0] += lr * f
                        h[1] += lg * f
                        h[2] += lb * f
        ch, col = self.ch, self.col
        for i, (hr, hg, hb) in halo.items():
            c = col[i]
            if c is None or ch[i] == " ":
                continue
            r, g, b = c
            col[i] = (min(255, int(r + r * hr * (LIT_GAIN / 255) + hr * LIT_TINT)),
                      min(255, int(g + g * hg * (LIT_GAIN / 255) + hg * LIT_TINT)),
                      min(255, int(b + b * hb * (LIT_GAIN / 255) + hb * LIT_TINT)))

    def put(self, x, y, ch, color):
        if 0 <= x < self.cols and 0 <= y < self.rows:
            i = y * self.cols + x
            self.ch[i] = ch
            self.col[i] = color
            if self.dy:
                self.dy.pop(i, None)

    def block(self, x, y):
        """Case vide à l'intérieur d'un dessin : elle cache ce qui est derrière."""
        if 0 <= x < self.cols and 0 <= y < self.rows:
            i = y * self.cols + x
            self.ch[i] = " "
            self.col[i] = None
            self.solid[i] = 1
            if self.dy:
                self.dy.pop(i, None)

    def free(self, x, y):
        """Case visible, vide, et hors de tout dessin ?"""
        if 0 <= x < self.cols and 0 <= y < self.rows:
            i = y * self.cols + x
            return self.ch[i] == " " and not self.solid[i]
        return False

    def char(self, x, y):
        """Caractère affiché en (x, y) (une espace hors de l'écran)."""
        if 0 <= x < self.cols and 0 <= y < self.rows:
            return self.ch[y * self.cols + x]
        return " "

    def shift(self, x, y, frac):
        """Décale à l'affichage le caractère de la case (x, y) de frac ligne vers le bas."""
        if 0 <= x < self.cols and 0 <= y < self.rows:
            i = y * self.cols + x
            if self.ch[i] != " ":
                self.dy[i] = frac

    def text(self, x, y, s, color):
        for i, c in enumerate(s):
            self.put(x + i, y, c, color)

    def blank_rows(self, n):
        """Efface les n premières lignes."""
        k = max(0, min(n, self.rows)) * self.cols
        self.ch[:k] = [" "] * k
        self.col[:k] = [None] * k
        self.solid[:k] = bytes(k)


def _load_font(size):
    for path in FONT_CANDIDATES:
        if os.path.exists(path):
            return pygame.font.Font(path, size)
    return pygame.font.SysFont("consolas,couriernew,monospace", size)


class Renderer:
    def __init__(self, target_cols=140):
        self.target_cols = target_cols
        self.cache = {}
        self.bg = None
        self.bg_key = None

    def setup(self, size):
        w, h = size
        self.size = size
        # Taille de police telle que ~target_cols colonnes tiennent dans la largeur
        fs = 20
        for _ in range(4):
            f = _load_font(fs)
            cw = f.size("M")[0]
            fs = max(8, int(fs * (w / self.target_cols) / cw))
        self.font = _load_font(fs)
        self.cw = self.font.size("M")[0]
        self.chh = self.font.get_height()
        self.cols = w // self.cw
        self.rows = h // self.chh
        self.ox = (w - self.cols * self.cw) // 2
        self.oy = (h - self.rows * self.chh) // 2
        self.cache.clear()
        self.bg_key = None
        self.lightmap = pygame.Surface((self.cols, self.rows))
        return self.cols, self.rows

    @property
    def aspect(self):
        return self.chh / self.cw

    def glyph(self, ch, color):
        key = (ch, color[0] & ~3, color[1] & ~3, color[2] & ~3)
        g = self.cache.get(key)
        if g is None:
            if len(self.cache) > 6000:
                self.cache.clear()
            g = self.font.render(ch, True, key[1:])
            if pygame.display.get_surface() is not None:
                g = g.convert_alpha()
            self.cache[key] = g
        return g

    def background(self, top, bot):
        key = tuple(int(v) for v in top + bot)
        if key != self.bg_key:
            grad = pygame.Surface((1, 256))
            for y in range(256):
                t = y / 255
                grad.set_at((0, y), [int(a + (b - a) * t) for a, b in zip(top, bot)])
            self.bg = pygame.transform.smoothscale(grad, self.size)
            self.bg_key = key
        return self.bg

    def draw(self, surface, grid, top, bot, cover_rows=0, cover_color=(0, 0, 0)):
        """cover_rows : nombre de lignes du haut peintes en couleur unie
        (utilisé pendant le remplissage de l'aquarium au démarrage)."""
        surface.blit(self.background(top, bot), (0, 0))
        if grid.halo:
            self.draw_halo(surface, grid)
        if cover_rows > 0:
            surface.fill(cover_color, (0, 0, self.size[0], self.oy + cover_rows * self.chh))
        cols, cw, chh, ox, oy = grid.cols, self.cw, self.chh, self.ox, self.oy
        glyph = self.glyph
        seq = []
        dy = grid.dy
        for i, c in enumerate(grid.ch):
            if c != " ":
                y, x = divmod(i, cols)
                py = oy + y * chh
                if dy:
                    py += int(round(dy.get(i, 0.0) * chh))
                seq.append((glyph(c, grid.col[i]), (ox + x * cw, py)))
        surface.blits(seq, doreturn=False)

    def draw_halo(self, surface, grid):
        """Lueur douce dans l'eau autour des lumières : une image d'un pixel par case,
        agrandie en douceur puis ajoutée au fond (seulement sur la zone éclairée)."""
        cols, rows = grid.cols, grid.rows
        lm = self.lightmap
        if lm.get_size() != (cols, rows):
            lm = self.lightmap = pygame.Surface((cols, rows))
        x0, y0, x1, y1 = cols, rows, 0, 0
        for i in grid.halo:
            y, x = divmod(i, cols)
            if x < x0:
                x0 = x
            if x > x1:
                x1 = x
            if y < y0:
                y0 = y
            if y > y1:
                y1 = y
        x0, y0 = max(0, x0 - 1), max(0, y0 - 1)
        x1, y1 = min(cols, x1 + 2), min(rows, y1 + 2)
        lm.fill((0, 0, 0), (x0, y0, x1 - x0, y1 - y0))
        for i, (r, g, b) in grid.halo.items():
            y, x = divmod(i, cols)
            lm.set_at((x, y), (min(255, int(r * HALO)), min(255, int(g * HALO)), min(255, int(b * HALO))))
        sub = lm.subsurface((x0, y0, x1 - x0, y1 - y0))
        big = pygame.transform.smoothscale(sub, ((x1 - x0) * self.cw, (y1 - y0) * self.chh))
        surface.blit(big, (self.ox + x0 * self.cw, self.oy + y0 * self.chh),
                     special_flags=pygame.BLEND_RGB_ADD)
