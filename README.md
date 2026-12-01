# Aquarium ASCII

Aquarium animé en caractères colorés, pour décorer un écran ou une télé (Windows, Python + pygame-ce).
Une version Android TV se trouve dans [`android-tv/`](android-tv/LISEZMOI.md).

| Le jour | La nuit |
|---|---|
| ![L'aquarium le jour : vagues, rayons de soleil, coffre ouvert et plongeur](docs/images/jour.png) | ![L'aquarium la nuit : poissons-lanternes, baudroie, coraux lumineux et plongeur à la lampe](docs/images/nuit.png) |

## Téléchargement

Les fichiers prêts à l'emploi sont dans les [Releases](https://github.com/loisgoncalves/aquarium-ascii/releases/latest) :
`Aquarium.exe` (Windows), `Aquarium.scr` (écran de veille) et `Aquarium-AndroidTV.apk`.

## Installation depuis le code

Avec Python 3.13 installé, dans PowerShell :

```powershell
.\build.ps1
```

Le script crée un environnement Python, installe les dépendances et produit `dist\Aquarium.exe`
(et `dist\Aquarium.scr` pour l'écran de veille). Double-cliquez sur `dist\Aquarium.exe` : il s'ouvre
en plein écran, avec une petite animation de démarrage.

Pour le lancer sans construire l'exe : `python -m pip install -r requirements.txt` puis `python run_aquarium.py`.

## Touches

| Touche | Action |
|---|---|
| Échap / Q | quitter |
| F | plein écran / fenêtre |
| N | ambiance : auto (heure réelle), jour, crépuscule, nuit |
| Espace | nourrir les poissons |
| E | événement surprise |
| S | appeler le requin |
| P | appeler un plongeur |
| D | dandinement des poissons : oui / non |
| H | afficher / masquer l'aide |

## Ce qui se passe tout seul

- **Jour / nuit** : l'ambiance suit l'heure de l'ordinateur. La nuit, l'eau s'assombrit et tout ce qui brille s'allume (voir plus bas).
- **Vagues** : la houle roule à la surface, forcit et se calme lentement, avec un peu d'écume sur les crêtes et des reflets juste dessous. Le jour, des rayons de soleil descendent en biais dans l'eau.
- **Bancs de poissons** : toutes les 1 à 2 minutes et demie environ.
- **Méduses** : de temps en temps, plus souvent la nuit.
- **Coffre au trésor** : il s'ouvre régulièrement dans un nuage de bulles.
- **Repas** : en journée, environ toutes les 10 à 18 minutes, des paillettes tombent. Les poissons viennent les manger, et le crabe ramasse ce qui tombe sur le sable.
- **Visiteurs rares** : requin (les poissons s'enfuient), tortue, sous-marin avec sonar.
- **Plongeurs** : toutes les 5 à 12 minutes environ, un plongeur saute dans l'eau (éclaboussures), descend, explore avec sa lampe en laissant filer ses bulles, va parfois ouvrir le coffre, puis remonte et ressort. Les poissons curieux l'escortent, les timides sursautent quand il arrive sur eux.
- Les poissons font parfois demi-tour et changent de profondeur.

## Les animaux interagissent

- **Personne ne traverse personne** : poissons, méduses, tortue, sous-marin, requin, plongeur et crabe se contournent, ou s'attendent poliment quand le passage est encombré. Les petits poissons d'un banc s'écartent comme un rideau ; s'il n'y a vraiment pas de place, ils passent derrière.
- **Curiosité** : un poisson va voir de plus près ce qui l'intrigue (tortue, sous-marin, méduse, crabe, coffre ouvert, gros poisson), avec un « ? » au-dessus de la tête, et l'escorte parfois un moment.
- **Rencontres** : deux poissons de la même espèce se font face, un petit cœur ♥ s'élève, puis ils nagent souvent un bout de chemin ensemble.
- **Surprises** : le crabe claque des pinces si on s'approche trop, une méduse pique d'un petit éclair ; le poisson sursaute (« ! ») et file.
- **La tortue** grignote les méduses, qui s'enfuient.
- **Le coffre** ouvert attire les poissons autour du trésor.
- Les bulles, les paillettes et les ondes sonar passent derrière les animaux.

## La nuit, ça brille

- **Baudroie des abysses** : la nuit, elle croise dans le bas de l'aquarium, sa lanterne au bout du nez. Un poisson curieux vient la regarder de près… et la lanterne lance un éclair qui le fait fuir.
- **Poissons-lanternes** : la nuit, la plupart des bancs sont des poissons lumineux qui scintillent chacun à leur rythme.
- **Coraux et anémones** : colorés le jour, ils luisent doucement la nuit.
- **Algues phosphorescentes** : sur certaines, une onde de lumière remonte la tige de temps en temps.
- **Lampes** : le faisceau du plongeur, le projecteur et les hublots du sous-marin, les méduses, le coffre ouvert qui jette une lueur dorée, le plancton qui scintille.

## En images

| | |
|---|---|
| ![La baudroie allume sa lanterne : le poisson curieux sursaute](docs/images/baudroie.png) | ![Un banc de poissons-lanternes passe au-dessus de la baudroie](docs/images/poissons-lanternes.png) |
| *La baudroie fait un éclair : le curieux s'enfuit (« ! »).* | *Un banc de poissons-lanternes, la nuit.* |
| ![Un plongeur explore à la lampe, la nuit](docs/images/plongeur-nuit.png) | ![Un plongeur ouvre le coffre au trésor](docs/images/plongeur-coffre.png) |
| *Un plongeur explore à la lampe.* | *Le plongeur ouvre le coffre ; les poissons accourent.* |
| ![Un plongeur saute dans l'eau](docs/images/plongeon.png) | |
| *Le plongeon, avec ses éclaboussures.* | |

## Écran de veille Windows

`dist\Aquarium.scr` est le même programme, utilisable comme écran de veille :

1. Clic droit sur `Aquarium.scr`, puis **Installer** (sur Windows 11 : *Afficher d'autres options* > *Installer*).
2. La fenêtre des paramètres d'écran de veille s'ouvre avec l'aquarium sélectionné. Choisissez le délai et validez.

En mode écran de veille, bouger la souris ou appuyer sur une touche le ferme. La petite fenêtre d'aperçu des paramètres reste vide : c'est normal.

## Options (ligne de commande)

- `--cols 110` : caractères plus gros (moins de colonnes, 140 par défaut)
- `--windowed` : démarrer en fenêtre
- `--no-boot` : passer l'animation de démarrage
- `--mode nuit` : forcer une ambiance (`jour`, `crépuscule`, `nuit`)

## Sur la télé (Android TV)

Une version pour la Mi TV Stick est dans `android-tv\` : voir `android-tv\LISEZMOI.md`.

## Reconstruire après une modification

```powershell
.\build.ps1
```

## Crédits

L'idée du dandinement des poissons vient de [ASCII Aquarium](https://github.com/POWER-PILL/ASCII-Aquarium) de POWER-PILL ; le code de ce projet est écrit indépendamment.

Code sous licence [MIT](LICENSE).
