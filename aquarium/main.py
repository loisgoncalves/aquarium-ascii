"""Point d'entrée : plein écran ou écran de veille, boucle d'animation, touches."""
import argparse
import random
import sys

import pygame

from . import entities
from .daynight import Environment
from .render import Grid, Renderer
from .scene import Scene, EVENTS, EVENT_NAMES

FPS = 30
WINDOWED_SIZE = (1280, 720)
BOOT_TYPE = 2.6   # durée de l'écriture du texte de démarrage (s)
BOOT_FILL = 1.6   # durée du remplissage de l'aquarium (s)
TERM_BG = (3, 6, 10)

HELP = [
    ("Échap / Q", "quitter"),
    ("F", "plein écran / fenêtre"),
    ("N", "ambiance : auto, jour, crépuscule, nuit"),
    ("Espace", "nourrir les poissons"),
    ("E", "événement surprise"),
    ("S", "appeler le requin"),
    ("P", "appeler un plongeur"),
    ("D", "dandinement des poissons : oui / non"),
    ("H", "afficher / masquer cette aide"),
]


def _windows_setup(keep_awake):
    if sys.platform != "win32":
        return
    import ctypes
    try:  # résolution native, sans mise à l'échelle Windows
        ctypes.windll.shcore.SetProcessDpiAwareness(2)
    except Exception:
        try:
            ctypes.windll.user32.SetProcessDPIAware()
        except Exception:
            pass
    if keep_awake:
        try:  # empêche l'écran de se mettre en veille pendant que l'aquarium tourne
            ES_CONTINUOUS, ES_DISPLAY_REQUIRED = 0x80000000, 0x00000002
            ctypes.windll.kernel32.SetThreadExecutionState(ES_CONTINUOUS | ES_DISPLAY_REQUIRED)
        except Exception:
            pass


def _show_saver_config():
    text = ("Aquarium ASCII — écran de veille\n\n"
            "Il n'y a rien à régler : l'ambiance suit l'heure de l'ordinateur.\n\n"
            "Pour la version avec les raccourcis clavier (ambiance, repas, aide…), "
            "lancez Aquarium.exe.")
    try:
        import ctypes
        ctypes.windll.user32.MessageBoxW(None, text, "Aquarium", 0x40)
    except Exception:
        print(text)


def parse_args(argv=None):
    p = argparse.ArgumentParser(description="Aquarium ASCII coloré")
    p.add_argument("--windowed", action="store_true", help="démarrer en fenêtre")
    p.add_argument("--no-boot", action="store_true", help="passer l'animation de démarrage")
    p.add_argument("--hour", type=float, help="heure simulée (ex. 23.5) pour tester l'ambiance")
    p.add_argument("--mode", choices=["auto", "jour", "crépuscule", "nuit"], default="auto")
    p.add_argument("--cols", type=int, default=140, help="nombre de colonnes visé")
    p.add_argument("--screenshot", help="enregistre une image PNG puis quitte")
    p.add_argument("--size", default="1920x1080", help="taille de la capture")
    p.add_argument("--seconds", type=float, default=8.0, help="durée simulée avant la capture")
    p.add_argument("--event", action="append", choices=EVENTS, help="déclenche un événement (capture)")
    p.add_argument("--boot", action="store_true", help="inclut le démarrage dans la capture")
    p.add_argument("--aide", action="store_true", help="affiche l'aide dans la capture")
    p.add_argument("--seed", type=int)
    return p.parse_args(argv)


class App:
    def __init__(self, args, screensaver=False):
        self.args = args
        self.saver = screensaver
        self.env = Environment(args.hour, args.mode)
        self.renderer = Renderer(args.cols)
        self.toast = None
        self.toast_t = 0.0
        self.help = args.aide
        self.fullscreen = True
        self.screen = None
        boot = args.boot if args.screenshot else not args.no_boot
        self.boot_t = 0.0 if boot else BOOT_TYPE + BOOT_FILL

    @property
    def boot_done(self):
        return self.boot_t >= BOOT_TYPE + BOOT_FILL

    def build(self, size):
        cols, rows = self.renderer.setup(size)
        self.grid = Grid(cols, rows, self.renderer.aspect)
        self.scene = Scene(cols, rows, self.args.seed)
        s = self.scene
        s.glow = self.env.glow
        h = self.env.hour() % 24
        self.boot_lines = [
            ("AQUA-OS 2.0  --  terminal aquatique", None),
            ("", None),
            ("Initialisation de l'affichage", f"{cols}x{rows}"),
            ("Génération du sable", f"{len(s.sand)} grains"),
            ("Plantation des algues", f"{len(s.seaweeds)}"),
            ("Mise à l'eau des poissons", f"{len(s.fish)}"),
            ("Réglage de l'ambiance", f"{self.env.label()} {int(h):02d}:{int(h % 1 * 60):02d}"),
            ("Remplissage de l'aquarium", "%"),
            ("", None),
            ("" if self.saver else "H : aide    Échap : quitter", None),
        ]

    # --- dessin ---------------------------------------------------------------
    def say(self, text):
        self.toast, self.toast_t = text, 2.5

    def draw_boot(self, g, fill=0.0, max_row=None):
        t = self.boot_t
        x0, y0 = 3, 2
        cursor_y = y0
        for i, (label, value) in enumerate(self.boot_lines):
            start = i * 0.22
            y = y0 + i
            if t < start or (max_row is not None and y >= max_row):
                break
            cursor_y = y + 1
            if value is None:
                g.text(x0, y, label[: int((t - start) * 90)],
                       (120, 255, 160) if i == 0 else (150, 160, 170))
                continue
            done = t - start > 0.18
            g.text(x0, y, "[ OK ]" if done else "[ .. ]", (90, 255, 140) if done else (210, 210, 120))
            dots = "." * max(2, 34 - len(label))
            g.text(x0 + 7, y, f"{label} {dots}", (190, 200, 210))
            if done:
                shown = f"{int(fill * 100)} %" if value == "%" else value
                g.text(x0 + 9 + len(label) + len(dots), y, shown, (110, 220, 255))
        if max_row is None and int(t * 3) % 2 == 0:  # curseur clignotant
            g.put(x0, cursor_y, "_", (200, 255, 210))

    def draw_help(self, g):
        kw = max(len(k) for k, _ in HELP)
        inner = max(kw + 3 + len(v) for k, v in HELP) + 4
        w, h = inner + 2, len(HELP) + 4
        x0, y0 = (g.cols - w) // 2, (g.rows - h) // 2
        border, keyc, txt = (120, 200, 255), (255, 215, 120), (225, 232, 240)
        g.text(x0, y0, "┌─ AIDE " + "─" * (w - 9) + "┐", border)
        for r in range(1, h - 1):
            g.text(x0, y0 + r, "│" + " " * inner + "│", border)
        for i, (k, v) in enumerate(HELP):
            g.text(x0 + 3, y0 + 2 + i, k, keyc)
            g.text(x0 + 3 + kw + 3, y0 + 2 + i, v, txt)
        g.text(x0, y0 + h - 1, "└" + "─" * (w - 2) + "┘", border)

    def frame(self, surface):
        g = self.grid
        g.clear()
        if self.boot_t < BOOT_TYPE:
            self.draw_boot(g)
            self.renderer.draw(surface, g, TERM_BG, TERM_BG)
            return
        self.scene.draw(g, self.env)
        cover = 0
        if not self.boot_done:  # l'eau monte et recouvre le texte de démarrage
            f = (self.boot_t - BOOT_TYPE) / BOOT_FILL
            f = 1 - (1 - f) ** 2
            cover = max(0, min(g.rows, int(round(g.rows * (1 - f)))))
            g.blank_rows(cover)
            if cover < g.rows:
                for x in range(g.cols):
                    g.put(x, cover, "~", (120, 190, 235))
            self.draw_boot(g, fill=f, max_row=cover)
        if self.help:
            self.draw_help(g)
        if self.toast and self.toast_t > 0:
            s = f" {self.toast} "
            g.text(g.cols - len(s) - 1, 0, s, (230, 235, 245))
        self.renderer.draw(surface, g, self.env.top, self.env.bot, cover, TERM_BG)

    def step(self, dt):
        self.env.update(dt)
        self.scene.update(dt, self.env)
        self.toast_t -= dt
        self.boot_t += dt

    # --- mode capture (sans fenêtre) ---------------------------------------------
    def screenshot(self):
        w, h = (int(v) for v in self.args.size.lower().split("x"))
        surf = pygame.Surface((w, h))
        self.build((w, h))
        for name in self.args.event or []:
            self.scene.trigger(name, onscreen=True)
        for _ in range(int(self.args.seconds * FPS)):
            self.step(1 / FPS)
        self.frame(surf)
        pygame.image.save(surf, self.args.screenshot)

    # --- mode normal / écran de veille ---------------------------------------
    def set_display(self, fullscreen):
        self.fullscreen = fullscreen
        if fullscreen:
            size = pygame.display.get_desktop_sizes()[0]
            self.screen = pygame.display.set_mode(size, pygame.FULLSCREEN)
        else:
            self.screen = pygame.display.set_mode(WINDOWED_SIZE, pygame.RESIZABLE)
        pygame.mouse.set_visible(not fullscreen)
        self.build(self.screen.get_size())

    def surprise(self):
        names = EVENTS[:]
        random.shuffle(names)
        for name in names:
            if self.scene.can_start(name, self.env) and self.scene.trigger(name):
                self.say("ÉVÉNEMENT : " + EVENT_NAMES[name].upper())
                return

    def handle_key(self, key):
        """Renvoie False pour quitter."""
        if key in (pygame.K_ESCAPE, pygame.K_q):
            return False
        if not self.boot_done:  # une touche passe l'animation de démarrage
            self.boot_t = BOOT_TYPE + BOOT_FILL
            return True
        if key == pygame.K_f:
            self.set_display(not self.fullscreen)
        elif key == pygame.K_n:
            mode = self.env.cycle_mode()
            self.say("AMBIANCE : " + ("AUTO (heure réelle)" if mode == "auto" else mode.upper()))
        elif key == pygame.K_SPACE:
            self.scene.trigger("repas")
            self.say("C'EST L'HEURE DU REPAS !")
        elif key == pygame.K_e:
            self.surprise()
        elif key == pygame.K_s:
            self.scene.trigger("requin")
        elif key == pygame.K_p:
            if any(v.kind == "plongeur" for v in self.scene.visitors):
                self.say("UN PLONGEUR EST DÉJÀ DANS L'EAU")
            elif self.scene.trigger("plongeur"):
                self.say("UN PLONGEUR SE JETTE À L'EAU !")
            else:
                self.say("PAS LA PLACE DE PLONGER : RÉESSAIE DANS UN INSTANT")
        elif key == pygame.K_d:
            entities.WIGGLE = not entities.WIGGLE
            self.say("DANDINEMENT : " + ("OUI" if entities.WIGGLE else "NON"))
        elif key == pygame.K_h:
            self.help = not self.help
        return True

    def run(self):
        _windows_setup(keep_awake=not self.saver)
        pygame.display.set_caption("Aquarium")
        self.set_display(self.saver or not self.args.windowed)
        clock = pygame.time.Clock()
        mouse_ref = None
        started = pygame.time.get_ticks()
        while True:
            for ev in pygame.event.get():
                if ev.type == pygame.QUIT:
                    return
                if self.saver:  # écran de veille : la moindre action le ferme
                    if ev.type in (pygame.KEYDOWN, pygame.MOUSEBUTTONDOWN, pygame.MOUSEWHEEL):
                        return
                    if ev.type == pygame.MOUSEMOTION:
                        # La première seconde sert de référence (évite une sortie parasite)
                        if mouse_ref is None or pygame.time.get_ticks() - started < 1000:
                            mouse_ref = ev.pos
                        elif abs(ev.pos[0] - mouse_ref[0]) + abs(ev.pos[1] - mouse_ref[1]) > 12:
                            return
                    continue
                if ev.type == pygame.KEYDOWN and not self.handle_key(ev.key):
                    return
                if ev.type == pygame.WINDOWSIZECHANGED and not self.fullscreen:
                    self.screen = pygame.display.get_surface()
                    self.build(self.screen.get_size())
            dt = min(clock.tick(FPS) / 1000, 0.1)
            self.step(dt)
            self.frame(self.screen)
            pygame.display.flip()


def main(argv=None):
    argv = sys.argv[1:] if argv is None else argv
    # Arguments passés par Windows à un écran de veille (.scr) : /s, /p <hwnd>, /c
    saver = None
    if argv and argv[0][:1] == "/":
        saver = argv[0][1:2].lower()
        argv = []
    if saver == "p":   # pas d'aperçu dans la miniature des paramètres
        return
    if saver == "c":
        _show_saver_config()
        return
    args = parse_args(argv)
    pygame.init()
    app = App(args, screensaver=(saver == "s"))
    try:
        if args.screenshot:
            app.screenshot()
        else:
            app.run()
    finally:
        pygame.quit()


if __name__ == "__main__":
    main()
