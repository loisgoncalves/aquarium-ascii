"""Dessins ASCII originaux. Tous sont dessinés tournés vers la droite ;
la version tournée vers la gauche est obtenue par miroir automatique."""

_MIRROR = str.maketrans("()<>[]{}/\\", ")(><][}{\\/")


def mirror(lines):
    w = max(len(l) for l in lines)
    return [l.ljust(w)[::-1].translate(_MIRROR) for l in lines]


def pad(lines):
    w = max(len(l) for l in lines)
    return [l.ljust(w) for l in lines]


def orient(frames):
    """Images tournées vers la droite et vers la gauche, à largeur commune."""
    w = max(len(l) for f in frames for l in f)
    right = [[l.ljust(w) for l in f] for f in frames]
    return right, [mirror(f) for f in right], w


def mouth_row(lines):
    """Ligne de la bouche (ou du nez) : celle qui avance le plus vers l'avant."""
    lens = [len(l.rstrip()) for l in lines]
    return lens.index(max(lens))


# --- Poissons ---------------------------------------------------------------
FISH_COLORS = [
    (255, 95, 90), (255, 165, 60), (255, 225, 80), (130, 230, 110),
    (80, 220, 235), (95, 145, 255), (200, 125, 255), (255, 120, 200),
    (240, 240, 240), (255, 200, 150),
]

# Caractères dessinés avec la couleur « accent » (contours, nageoires)
ACCENT_CHARS = set("<>/\\|_-.'`,=")
EYE_CHARS = set("o@")
EYE_COLOR = (250, 250, 250)

# (dessin, vitesse min, vitesse max, poids d'apparition)
FISH_SPECIES = [
    (["><>"], 7.0, 12.0, 5),
    (["><((('>"], 5.0, 9.0, 4),
    ([">-{{{o>"], 5.0, 8.0, 3),
    ([
        "   __",
        "\\_/ o\\",
        "/ \\__/",
    ], 4.0, 7.0, 3),
    ([
        "  .---.",
        ">=(   o)",
        "  `---'",
    ], 2.0, 4.0, 2),
    ([
        "      __",
        "\\  .-'  '-.",
        " >(  ((   o>",
        "/  '-.__.-'",
    ], 3.0, 5.5, 2),
    ([
        "   _/|\\_",
        "><(|||  o>",
        "   `\\|/'",
    ], 3.5, 6.0, 2),
    # Baudroie des abysses : poids nul, elle ne vient que la nuit (voir la scène)
    ([
        "            __   *",
        " |\\    .-''  ''./",
        " | \\_.'  o    /VVV",
        " | /  `-.___  \\^^^",
        " |/         `-'",
    ], 1.4, 2.4, 0),
]
ANGLER = len(FISH_SPECIES) - 1
ANGLER_COLOR = (130, 92, 140)
ANGLER_TEETH = (235, 230, 205)
LURE_COLOR = (150, 255, 215)

# --- Bancs de poissons ------------------------------------------------------
SCHOOL_ARTS = [["><>"], ["><>"], [">=>"], [">)'>"]]
SCHOOL_COLORS = [(205, 222, 238), (95, 175, 255), (255, 208, 95), (120, 240, 205), (255, 135, 115)]
# Poissons-lanternes : petits poissons lumineux, en banc, la nuit
LANTERN_ART = ["><°>"]
LANTERN_COLORS = [(110, 230, 255), (120, 255, 190), (165, 175, 255)]

# --- Visiteurs ---------------------------------------------------------------
SHARK = [
    "              /|",
    "             / |",
    "\\.   _______/  `-------._",
    " >=-'                  o  `-.",
    "/'   `--.___________.------'",
    "           \\/",
]
SHARK_COLOR = (165, 178, 192)

# Tortue : deux images pour le battement des nageoires
TURTLE_FRAMES = [
    [
        "    ,.-''''-.,",
        "   _/\\/\\/\\/\\/\\_   .-.",
        "  <____________>=( o)",
        "     /_/    \\_\\",
    ],
    [
        "    ,.-''''-.,",
        "   _/\\/\\/\\/\\/\\_   .-.",
        "  <____________>=( o)",
        "     \\_\\    /_/",
    ],
]
TURTLE_SHELL = (95, 160, 85)
TURTLE_PATTERN = (155, 210, 110)
TURTLE_SKIN = (190, 212, 145)

SUB = [
    "          __",
    "         |  |",
    "  _______|__|________",
    "=(   o    o    o     )>",
    "  `-----------------'",
]
SUB_COLOR = (140, 185, 178)
SUB_LIGHT = (255, 232, 140)
SONAR_COLOR = (110, 255, 150)

# Plongeur. À l'horizontale il nage (deux images : battement des palmes) ; il se tient
# à la verticale pour descendre et remonter. Les cartes de couleurs donnent la couleur
# de chaque caractère : s combinaison, y bouteille, f palmes, m masque, l lampe.
DIVER_SWIM = [
    [
        "             ___",
        "\\   ______ _[###]_ __",
        " >=(______(_______)(o]",
        "/             \\_\\__=",
    ],
    [
        "             ___",
        "    ______ _[###]_ __",
        "=-=(______(_______)(o]",
        "              \\_\\__=",
    ],
]
DIVER_SWIM_CMAP = [
    [
        "             yyy",
        "f   ssssss syyyyys ss",
        " ffssssssssssssssssmmm",
        "f             sssssl",
    ],
    [
        "             yyy",
        "    ssssss syyyyys ss",
        "fffssssssssssssssssmmm",
        "              sssssl",
    ],
]
DIVER_VERT = [
    [
        "  _",
        " (o)",
        "/[#]\\",
        " | |",
        "_/ \\_",
    ],
    [
        "  _",
        " (o)",
        "/[#]\\",
        " | |",
        "\\_ _/",
    ],
]
DIVER_VERT_CMAP = [
    [
        "  s",
        " sms",
        "syyys",
        " s s",
        "ff ff",
    ],
] * 2
DIVER_COLORS = {"s": (125, 140, 170), "y": (255, 205, 60), "f": (255, 215, 70),
                "m": (140, 225, 255), "l": (255, 250, 225)}
LAMP_LIGHT = (255, 244, 205)

# Méduse : ombrelle ouverte puis contractée
JELLY_FRAMES = [
    [" .-~~~-. ", "(       )", " '-,-,-' "],
    ["  .-~-.  ", " (     ) ", "  ',','  "],
]
JELLY_COLORS = [(240, 140, 225), (140, 215, 255), (190, 160, 255), (255, 170, 200)]

CRAB_FRAMES = [
    [
        "(\\/)    (\\/)",
        "  \\ (oo) /",
        "   /(__)\\",
    ],
    [
        "(\\/)    (\\/)",
        "  \\ (oo) /",
        "   |(__)|",
    ],
]
CRAB_COLOR = (235, 95, 65)
CRAB_SNAP = "(/\\)    (/\\)"   # pinces qui claquent

# --- Bulles de pensée -----------------------------------------------------------
HEART = "♥"
HEART_COLOR = (255, 105, 150)
MARK_COLORS = {"?": (255, 225, 110), "!": (255, 95, 85)}
ZAP_COLOR = (255, 255, 215)

# --- Décor -------------------------------------------------------------------
ROCKS = [
    [
        "   ___",
        " _/   \\_",
        "/       \\",
    ],
    [
        "  __",
        " /  \\__",
        "/      \\",
    ],
    [
        " _",
        "/ \\",
    ],
]
ROCK_COLORS = [(165, 160, 175), (180, 160, 140), (150, 158, 170)]

CHEST_CLOSED = [
    "  ______",
    " /______\\",
    " |__[]__|",
    " |______|",
]
CHEST_OPEN = [
    "  ______",
    " |      |",
    " |$*$$*$|",
    " |______|",
]
WOOD = (170, 110, 60)
GOLD = (255, 210, 80)

DIFFUSER = ["_[=]_"]
DIFFUSER_COLOR = (150, 160, 170)

# Coraux : colorés le jour, ils luisent doucement la nuit
CORALS = [
    [   # corail branchu
        "  \\|/",
        " \\\\|//",
        "  \\|/",
        "   |",
    ],
    [   # gorgone en éventail
        " .:*:.",
        "(:::::)",
        " '\\|/'",
        "   |",
    ],
    [   # corail cerveau
        " .-~~-.",
        "(@@@@@@)",
    ],
    [   # corne de cerf
        " Y  Y",
        "\\|Y/|/",
        " \\|/",
        "  |",
    ],
]
# Anémone : ses tentacules ondulent (deux images)
ANEMONE_FRAMES = [
    ["\\ \\|/ /", " \\\\|//", "  (_)"],
    ["/ /|\\ \\", " //|\\\\", "  (_)"],
]
CORAL_COLORS = [(255, 110, 150), (255, 150, 70), (190, 115, 255), (255, 215, 90), (90, 225, 215)]

SEAWEED_COLORS = [(40, 170, 80), (60, 205, 105), (30, 140, 95), (95, 190, 60), (70, 160, 130)]
SEAWEED_GLOW = (120, 255, 175)   # algues phosphorescentes, la nuit

SAND_COLORS = [(196, 172, 112), (172, 147, 92), (212, 192, 132), (152, 127, 82)]
SAND_TOP_CHARS = ".,_.:,."
SAND_CHARS = "#%@&:;.#%"
SAND_TREASURES = [("*", (255, 140, 60)), ("@", (255, 160, 190)), ("*", (255, 200, 80))]

# --- Effets -----------------------------------------------------------------
BUBBLE_COLOR = (175, 220, 255)
WAVE_COLOR = (120, 190, 235)
CREST_COLOR = (200, 235, 255)     # crêtes et écume
SPRAY_COLOR = (215, 240, 255)     # gouttes d'une éclaboussure
SHIMMER_COLOR = (80, 140, 190)    # reflets qui dansent sous la surface
GLINT_COLOR = (255, 248, 215)     # éclats de soleil (ou de lune) sur les vagues
SUN_COLOR = (255, 240, 190)       # rayons de soleil dans l'eau
PLANKTON_COLOR = (70, 110, 140)
GLOW_COLOR = (90, 255, 220)
FOOD_CHARS = "*°"
FOOD_COLOR = (235, 170, 95)
