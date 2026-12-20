# Citizen Minimap

Mini-carte du royaume, en haut à droite de l'écran. Elle ne s'affiche **que dans les zones choisies par les admins** (le spawn et l'Académie) et se retire en glissant dès que le joueur part dans le monde.

- NeoForge 21.1.215, Minecraft 1.21.1, Java 21
- À mettre dans le dossier `mods` du serveur **et** dans Citizen Updater (joueurs PC). Les joueurs sans le mod peuvent se connecter, ils n'ont simplement pas de carte.

## Ce que fait la carte

- Terrain dessiné comme une carte Minecraft (relief, profondeur de l'eau), nord en haut, flèche du joueur qui tourne avec son regard.
- **Entreprises placées automatiquement** : le mod lit la base de Citizen Economy et met chaque entreprise active ou suspendue là où son patron a posé ses coffres d'entreprise. Plusieurs coffres proches = un seul repère.
- Couleur du repère selon l'emblème : FOR orange, MEN bois, TAV/RES rouge, POT violet, POI bleu, BAN jaune, ACA bleu royal.
- Une entreprise hors du cadre apparaît comme une petite pointe sur le bord, dans sa direction.
- Sous la carte : nom de la zone, coordonnées, et les 4 entreprises les plus proches avec leur distance.
- La carte se décale toute seule sous les icônes d'effets de potion, et se cache avec F1 / F3.

## Mise en place (admins, niveau OP 2)

Placez-vous au centre du spawn puis :

```
/cminimap zone rayon 150 Spawn
```

Puis à l'Académie :

```
/cminimap zone rayon 80 Académie
```

Si le spawn ou l'Académie est un monde à part (Citizen Mondes), placez-vous dedans et faites :

```
/cminimap zone monde Spawn
```

## Commandes

| Commande | Effet |
|---|---|
| `/cminimap zone rayon <blocs> <nom>` | Carré autour de vous |
| `/cminimap zone coins <x1> <z1> <x2> <z2> <nom>` | Rectangle précis |
| `/cminimap zone monde <nom>` | Tout le monde où vous êtes |
| `/cminimap zone supprimer <nom>` / `zone liste` | Gérer les zones |
| `/cminimap entreprise ajouter <nom>` | Pose une entreprise à votre position (en plus de la détection auto) |
| `/cminimap entreprise embleme <CODE> <nom>` | Emblème d'une entreprise posée à la main |
| `/cminimap entreprise supprimer <nom>` | Retire / masque une entreprise |
| `/cminimap entreprise afficher <nom>` | Ré-affiche une entreprise masquée |
| `/cminimap entreprise liste` | Toutes les entreprises et leur zone |
| `/cminimap ici` | Dit dans quelle zone vous êtes |
| `/cminimap recharger` | Relit la config et les entreprises |

Un nom de zone peut contenir des espaces et des accents. Une zone rectangle l'emporte sur une zone « monde entier ».

## Fichiers

- `config/citizenminimap.json` : zones, entreprises posées à la main, entreprises masquées, distance de regroupement des coffres (`regroupement`, 48 blocs par défaut).
- Les entreprises détectées sont relues toutes les 30 secondes dans `world/citizeneconomy/citizeneconomy.db` (lecture seule). Sans Citizen Economy, seules les entreprises posées à la main apparaissent.

## Entreprise absente de la carte ?

Une entreprise n'a une position que si son patron a posé au moins un coffre d'entreprise. `/cminimap entreprise liste` affiche en bas les entreprises **sans position** : place-toi devant le bâtiment et clique sur le nom pour la poser (son emblème est repris de Citizen Economy).

## Réglages (chaque joueur)

**Options → Mini-carte...** (bouton en haut à gauche du menu Options), ou **Mods → Citizen Minimap → Configurer**, ou `/minimap`.

- Curseurs : **taille** (64 à 192 px), **zoom** (64 à 256 blocs visibles), **opacité**, **hauteur**
- Position à droite / à gauche, noms sur la carte, liste des entreprises, coordonnées
- Aperçu en direct pendant le réglage, bouton « Par défaut »
- Raccourci : `/minimap taille petite | moyenne | grande | tresgrande | <64-192>`

Les réglages sont gardés sur le PC du joueur (`config/citizenminimap-client.json`).

## WorldGuard

Le mod lit les régions WorldGuard (port NeoForge « WorldGuard Ported » ou plugin sur serveur hybride) directement dans les fichiers `regions.yml`. Il n'a pas besoin de WorldGuard pour fonctionner.

- **Entreprises** : une entreprise sans coffre d'entreprise est placée au centre de la région WorldGuard dont le nom contient son nom ou son matricule (ex. `taverne_du_dragon`, `e-0003`). S'il y en a plusieurs, la plus petite (le bâtiment) est prise.
- Région au nom différent : `/cminimap entreprise region <région> <entreprise>` (et `delier` pour annuler).
- **Zones** : `/cminimap zone region spawn Spawn` affiche la carte dans la région `spawn`, et suit ses limites si elle est redéfinie.
- `/cminimap worldguard` : fichiers trouvés, régions lues et entreprises reliées.
- Pour couper la détection par nom : `"worldguard": false` dans `config/citizenminimap.json`.

## Ordre de détection des entreprises

1. **Bâtiment Citizen Patron** (`/patron`) : relié à l'entreprise par son matricule, l'entreprise est placée au centre du bâtiment.
2. **Coffres d'entreprise** de Citizen Economy.
3. **Région WorldGuard** à son nom ou matricule (ou forcée avec `/cminimap entreprise region`).
4. **Posée à la main** avec `/cminimap entreprise ajouter`.

`/cminimap entreprise liste` indique d'où vient chaque position ; `/cminimap worldguard` montre ce qui est lu.
