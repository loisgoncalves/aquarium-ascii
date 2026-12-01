# Aquarium ASCII pour Android TV

Le même aquarium que la version Windows, réécrit en Java pour la Mi TV Stick : mêmes dessins, mêmes
animaux, mêmes événements, même ambiance qui suit l'heure. Il se lance depuis l'accueil (**Aquarium**
dans la liste des applis, ou dans le dock) et peut aussi servir d'économiseur d'écran.

## Télécommande

| Touche | Action |
|---|---|
| OK | nourrir les poissons |
| Haut / Bas | ambiance : auto (heure réelle), jour, crépuscule, nuit |
| Gauche / Droite | afficher / masquer l'heure (le choix est retenu, aussi pour l'économiseur) |
| Retour | quitter |

Une touche pendant l'animation de démarrage la passe. Tout le reste arrive tout seul : bancs, méduses,
tortue, requin, sous-marin, plongeur, coffre, baudroie la nuit, repas en journée.

Tant que l'aquarium est à l'écran, la TV ne se met pas en veille.

## L'heure

En haut à droite, sous la surface : un panneau de verre dépoli avec l'heure en grands chiffres fins et la
date (« MARDI 1 DÉCEMBRE »). La nuit, elle se teinte d'aqua et se fait plus discrète. Elle apparaît en
fondu après l'animation de démarrage.

## Dandinement

Comme sur Windows, une petite onde parcourt le corps des poissons de la tête à la queue, et leur nage
pulse légèrement (coups de nageoire). Il est toujours actif sur la télé (la touche D de Windows n'a pas
d'équivalent sur la télécommande) ; pour le couper, mettre `WIGGLE = false` dans `Draw.java` et
reconstruire.

## Économiseur d'écran

Paramètres > Préférences de l'appareil > Économiseur d'écran > **Aquarium**. La moindre touche le
ferme. Pour revenir à l'horloge du launcher, choisir à nouveau l'horloge dans ce même menu.

## Ce qu'il consomme (mesuré sur la Mi TV Stick, 1er décembre 2026)

- Appli : 96 Ko. Aucune permission, pas d'Internet, rien en arrière-plan : il ne tourne que quand il est à
  l'écran.
- Mémoire : environ 18 Mo.
- Processeur : environ la moitié d'un des 4 cœurs de la clé (~13 % au total), à 30 images par seconde.

## Reconstruire et réinstaller après une modification

Il faut le débogage USB (ADB) activé sur la clé. Il a été coupé après l'installation du 1er décembre : pour le
rallumer, Paramètres > Préférences de l'appareil > À propos, appuyer 7 fois sur « Build », puis
Options pour les développeurs > Débogage USB (et le recouper après). Dans PowerShell 7, depuis ce dossier :

```powershell
.\build.ps1 -TvHost 192.168.1.XX           # compile, installe et lance (adresse IP de la clé)
.\build.ps1 -Tests                         # compile et fait tourner les tests sur le PC
```

Les tests simulent 20 minutes de jour et de nuit avec tous les événements et écrivent une image en
texte dans `app\build\aquarium-*.txt`.

Le désinstaller : Paramètres > Applis > Aquarium > Désinstaller.

## Où est quoi

- `app\src\main\java\fr\aquarium\tv\` : le code. Il suit les fichiers Python : `Sprites` (dessins),
  `Env` (jour et nuit), `Grid` (grille et lumières), `Phys` / `Swimmer` (collisions), `Fish`, `School`,
  `Jelly`, `Visitor` et ses visiteurs, `Scene`, `Aquarium` (démarrage, touches).
  `Renderer`, `ClockOverlay` (l'heure), `AquariumView`, `MainActivity` et `AquariumDream` sont la
  partie Android. Le dandinement est dans `Draw.wiggle`.
- `app\src\test\` : les tests sur le PC.
- `captures\` : captures d'écran prises sur la TV.
