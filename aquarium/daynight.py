"""Ambiance jour / aube / crépuscule / nuit selon l'heure locale."""
import datetime

# glow : intensité de la bioluminescence (plancton, méduses, hublots…)
PRESETS = {
    "jour": dict(bright=1.0, tint=(1.0, 1.0, 1.0), top=(14, 52, 96), bot=(2, 10, 30),
                 density=1.0, speed=1.0, bubbles=1.0, glow=0.0),
    "aube": dict(bright=0.8, tint=(1.05, 0.85, 0.95), top=(60, 42, 82), bot=(6, 8, 30),
                 density=0.8, speed=0.85, bubbles=0.7, glow=0.25),
    "crépuscule": dict(bright=0.75, tint=(1.12, 0.8, 0.72), top=(72, 36, 52), bot=(10, 6, 24),
                       density=0.7, speed=0.8, bubbles=0.6, glow=0.35),
    "nuit": dict(bright=0.42, tint=(0.75, 0.85, 1.15), top=(4, 10, 26), bot=(0, 2, 8),
                 density=0.5, speed=0.55, bubbles=0.35, glow=1.0),
}

# (heure, préréglage) — interpolation linéaire entre deux points
KEYFRAMES = [
    (0.0, "nuit"), (5.5, "nuit"), (7.0, "aube"), (8.5, "jour"),
    (18.5, "jour"), (20.0, "crépuscule"), (21.5, "nuit"), (24.0, "nuit"),
]

MODES = ["auto", "jour", "crépuscule", "nuit"]


def _lerp(a, b, t):
    if isinstance(a, tuple):
        return tuple(x + (y - x) * t for x, y in zip(a, b))
    return a + (b - a) * t


def _blend(pa, pb, t):
    return {k: _lerp(pa[k], pb[k], t) for k in pa}


class Environment:
    def __init__(self, fixed_hour=None, mode="auto"):
        self.fixed_hour = fixed_hour
        self.mode = mode
        self.p = dict(PRESETS["jour"])
        self.update()

    def hour(self):
        if self.fixed_hour is not None:
            return self.fixed_hour
        now = datetime.datetime.now()
        return now.hour + now.minute / 60 + now.second / 3600

    def label(self):
        """Nom de l'ambiance en cours, pour l'affichage."""
        if self.mode != "auto":
            return self.mode
        h = self.hour() % 24
        if 6 <= h < 8.5:
            return "aube"
        if 8.5 <= h < 18.5:
            return "jour"
        if 18.5 <= h < 21.5:
            return "crépuscule"
        return "nuit"

    def target(self):
        if self.mode != "auto":
            return PRESETS[self.mode]
        h = self.hour() % 24
        for (h0, a), (h1, b) in zip(KEYFRAMES, KEYFRAMES[1:]):
            if h0 <= h <= h1:
                t = 0 if h1 == h0 else (h - h0) / (h1 - h0)
                return _blend(PRESETS[a], PRESETS[b], t)
        return PRESETS["nuit"]

    def update(self, dt=None):
        """dt=None : saut immédiat ; sinon fondu doux vers la cible (~2 s)."""
        tgt = self.target()
        k = 1.0 if dt is None else min(1.0, dt * 0.6)
        self.p = _blend(self.p, tgt, k)

    def cycle_mode(self):
        self.mode = MODES[(MODES.index(self.mode) + 1) % len(MODES)]
        return self.mode

    def __getattr__(self, name):
        p = self.__dict__.get("p")
        if p is not None and name in p:
            return p[name]
        raise AttributeError(name)

    def shade(self, color, dim=1.0):
        b = self.p["bright"] * dim
        tr, tg, tb = self.p["tint"]
        r, g, bl = color
        return (min(255, int(r * tr * b)), min(255, int(g * tg * b)), min(255, int(bl * tb * b)))

    def water(self, frac):
        """Couleur de l'eau (le dégradé du fond) à cette hauteur : 0 = surface, 1 = fond."""
        f = max(0.0, min(1.0, frac))
        return tuple(a + (b - a) * f for a, b in zip(self.p["top"], self.p["bot"]))

    def in_water(self, color, alpha, frac):
        """La couleur s'estompe dans l'eau (alpha=0 : invisible) au lieu de virer au noir."""
        a = max(0.0, min(1.0, alpha))
        return tuple(int(w + (c - w) * a) for c, w in zip(color, self.water(frac)))

    def glow_shade(self, color, amount, dim=1.0):
        """Couleur d'un objet qui émet sa propre lumière : amount=0 suit
        l'ambiance, amount=1 garde sa pleine couleur même la nuit."""
        a = max(0.0, min(1.0, amount))
        base = self.shade(color, dim)
        return tuple(min(255, int(b + (c * dim - b) * a)) for b, c in zip(base, color))
