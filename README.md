<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHTab

*Liste des joueurs, tableau sur le côté de l'écran et barres de boss : textes animés, conditions, tri par grade.*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale%20%C2%B7%20Lobby-3aa655?style=for-the-badge" alt="SkyHand Opale · Lobby">

</div>

---

## Présentation

SHTab affiche, pour chaque joueur :

- l'**en-tête et le pied de la liste des joueurs**, choisis parmi des designs selon une condition ;
- le **nom de chaque joueur dans la liste** : préfixe, nom et suffixe de `groups.yml` (par groupe, par monde) ;
- une **équipe par joueur** : ordre de la liste (grade puis pseudo), pseudo au-dessus de la tête caché si voulu, pas de collision entre joueurs, couleur du contour lumineux tirée du préfixe ;
- des **barres de boss**, chacune avec son texte, sa couleur, son avancement et sa condition ;
- un **tableau sur le côté de l'écran**, le premier de la liste dont la condition est vraie, avec des lignes `gauche||droite` (le texte de droite prend la place du score).

Les textes mêlent placeholders (PlaceholderAPI et internes), animations, conditions, codes `&`, couleurs hexadécimales, dégradés `<#RRGGBB>texte</#RRGGBB>` et MiniMessage.

Utilisé sur : **Opale · Lobby**.

## Fonctionnement

- **Rien n'est fait pour rien.** Chaque valeur de placeholder est gardée jusqu'à la fin de son intervalle (`placeholder-refresh-intervals`) et n'est relue que si un texte affiché s'en sert. Un texte n'est refait que si une de ses valeurs a changé (ou l'image d'une animation) ; un paquet ne part que si le texte rendu est différent. Un joueur dont rien ne peut changer ne coûte rien.
- **Hors des fils du jeu.** Les fils de SHTab (`refresh-threads`, 1 par défaut) repèrent toutes les 50 ms les joueurs dont un texte peut avoir changé, lisent les placeholders, refont les textes et envoient les paquets (équipes, tableau, en-tête et pied, barres de boss). Chaque joueur a toujours le même fil. Seuls le nom dans la liste (qui parcourt les joueurs du serveur) et les placeholders de `sync-placeholders` passent par le fil du joueur, au tick suivant. Les animations sont décalées d'un joueur à l'autre pour étaler le travail.
- **Conditions paresseuses.** Dans un `;` (tous vrais), les tests s'arrêtent au premier faux : les placeholders des suivants ne sont pas lus.
- **Placeholders globaux.** Ceux de `global-placeholders` (même valeur pour tous) sont lus une fois par intervalle pour tout le serveur.
- **Grades sans relecture inutile.** Avec LuckPerms, groupe principal, préfixe et permissions des conditions sont relus dès que LuckPerms annonce un changement (et au plus tard toutes les 10 secondes) ; sans lui, toutes les `permission-refresh-interval` ms.
- **Tableau sans clignotement.** Seules les lignes changées partent. Clients 1.20.3 et plus : texte de chaque ligne et texte de droite à la place du score. Clients plus anciens (version lue par ViaVersion) : une équipe par ligne porte le texte (« gauche droite »), les chiffres rouges du jeu restent.
- **Une valeur reste une valeur.** Un placeholder qui rend un texte contenant `%` n'est jamais relu comme un placeholder.
- **Versions acceptées par le réseau.** Un relevé à part, hors des fils du jeu, envoie un ping de statut Minecraft (socket simple, sans NMS) à `versions.source` (`127.0.0.1:25565`, le proxy) toutes les `versions.interval-minutes` minutes et lit les numéros de version du texte de version de la réponse : le premier est le minimum, le dernier le maximum. Si la source ne répond pas ou n'a pas de numéro, la dernière plage connue reste ; avant tout relevé réussi, `fallback-min` et `fallback-max`. Une ligne de console seulement quand la plage change ou quand la source devient injoignable. Les textes écrivent « 1.19 à 26.4 » avec `%versions-min-short% &7à %versions-max-short%` : plus rien à retoucher à chaque version de Minecraft.
- **Rechargement à chaud.** `/shtab reload` relit tout ; barres, tableaux et équipes suivent sans redémarrage (sauf `refresh-threads`, pris au démarrage). Un fichier illisible ne change rien (fichier et ligne donnés).
- **Fautes dites en console** au démarrage et au rechargement : option inconnue ou mal écrite (y compris dans un tableau, une barre, un groupe ou une condition), couleur ou animation qui n'existe pas, tableau de plus de 15 lignes (le jeu ne montre pas les suivantes), animation dans l'en-tête ou le pied (chaque image les renverrait en entier à chaque joueur).

## Équipes et autres plugins

- SHTab envoie ses équipes par paquets standard et n'empêche jamais un autre plugin de ranger un joueur dans son équipe (mini-jeu, `/team`…) : le joueur y reste chez chaque joueur qui le voit ainsi, les paquets de SHTab ne l'en sortent pas (pas de bataille, pas de clignotement). Dès qu'il en sort (retrait, équipe supprimée), il retrouve son équipe SHTab au tick suivant : tri de la liste et pseudo caché reviennent. Aucun réglage à faire dans l'autre plugin.
- `never-yield-to-teams` : débuts de noms d'équipe dont SHTab reprend tout de suite ses joueurs (par défaut `collideRule_`, l'équipe que le serveur donne à chaque joueur quand les collisions entre joueurs sont coupées dans `paper-global.yml`).
- Un paquet d'un autre plugin qui retire un joueur d'une équipe où son client ne l'a pas (le serveur le fait au départ de chaque joueur dans le cas ci-dessus) déconnecterait les clients 1.20.5 et plus : seuls ces pseudos-là en sont ôtés.
- Quand le tableau d'un autre plugin prend le côté de l'écran puis s'en va, celui de SHTab revient.
- **Pseudo vanilla au-dessus de la tête** : c'est SHTab qui le cache, avec ses équipes (`invisible-nametags: true`). Les pseudos sur plusieurs lignes viennent de [SHNametags](https://github.com/CryLegende/SHNametags), qui n'envoie aucune équipe : un seul plugin décide, quel que soit l'ordre de démarrage, et rien ne clignote.
- **API**, facultative, pour un plugin qui veut retirer l'équipe SHTab d'un joueur chez tout le monde :

```java
SHTabAPI api = SHTabAPI.get();       // null si SHTab n'est pas activé
api.pauseTeams(player);              // équipe SHTab retirée chez tous tout de suite, plus renvoyée
api.resumeTeams(player);             // renvoyée à tous
api.isTeamsPaused(player);
```

## Choix des joueurs

`/shtab scoreboard|bossbar on|off|toggle <joueur>` (console ou staff, depuis un menu de réglages par exemple) cache ou montre le tableau ou les barres d'un joueur. Avec `remember-toggle-choice`, le choix est gardé dans `bascules.yml` (par uuid). Les menus lisent l'état avec `%shtab_scoreboard_visible%` et `%shtab_bossbar_visible%`.

## Dépendances

- Obligatoire : `packetevents`
- Optionnelles : `PlaceholderAPI` (placeholders), `LuckPerms` ou `Vault` (préfixe, groupe principal), `ViaVersion` (version des clients)

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/shtab reload` | — | Relit `config.yml`, `groups.yml`, `animations.yml` et `messages.yml` ; tout s'applique sans redémarrage. Un fichier illisible ne change rien : le message donne le fichier et l'erreur. | `shtab.admin.reload` |
| `/shtab scoreboard <on\|off\|toggle> [joueur] [-s]` | — | Affiche ou cache le tableau du joueur (`-s` : sans message au joueur). | `shtab.admin.scoreboard` |
| `/shtab bossbar <on\|off\|toggle> [joueur] [-s]` | — | Affiche ou cache les barres de boss du joueur. | `shtab.admin.bossbar` |
| `/shtab stats [placeholders]` | — | Coût depuis l'appel précédent, séparé entre le fil de SHTab et les fils du jeu : µs (dont la lecture des placeholders), paquets, passages et lectures de placeholder par joueur et par seconde, estimation pour 200 joueurs. Avec `placeholders` : les placeholders les plus coûteux (lectures, µs par lecture). | `shtab.admin.stats` |

`/shtab` marche aussi depuis la console. Sans argument, il rappelle les sous-commandes que l'on a le droit d'utiliser.

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shtab.admin` | Toute l'administration (parent des quatre permissions suivantes). | `op` |
| `shtab.admin.reload` | `/shtab reload`. | `op` |
| `shtab.admin.scoreboard` | `/shtab scoreboard`. | `op` |
| `shtab.admin.bossbar` | `/shtab bossbar`. | `op` |
| `shtab.admin.stats` | `/shtab stats`. | `op` |

## Placeholders

| Placeholder | Valeur |
|---|---|
| `%shtab_versions_min%`, `%shtab_versions_max%` | Plus ancienne et plus récente version de Minecraft acceptées (`1.19.4`, `26.4.1`). |
| `%shtab_versions_min_short%`, `%shtab_versions_max_short%` | Les mêmes sans le dernier nombre (`1.19`, `26.4`). |
| `%shtab_scoreboard_visible%` | `Enabled` ou `Disabled` : choix du joueur pour le tableau. |
| `%shtab_bossbar_visible%` | `Enabled` ou `Disabled` : choix du joueur pour les barres de boss. |

Dans les textes de SHTab : `%player%`, `%world%`, `%health%`, `%online%` (joueurs connectés hors vanish), `%versions-min%`, `%versions-max%`, `%versions-min-short%`, `%versions-max-short%` (versions acceptées), `%vault-prefix%`, `%group%`, `%animation:<nom>%`, `%condition:<nom>%`, et tous les placeholders PlaceholderAPI.

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHTab/
├── <a href="src/main/resources/config.yml">config.yml</a>       en-tête et pied, noms, équipes, barres, tableaux, conditions, intervalles
├── <a href="src/main/resources/groups.yml">groups.yml</a>       préfixes et suffixes par groupe et par monde
├── <a href="src/main/resources/animations.yml">animations.yml</a>   animations
├── <a href="src/main/resources/messages.yml">messages.yml</a>     messages du plugin
└── bascules.yml     choix des joueurs (créé par le plugin)
</pre>

Les options nouvelles d'une version sont ajoutées seules au `config.yml` du serveur, à côté de leurs voisines ; rien d'autre n'y est touché (valeurs, commentaires, marqueurs). Le fichier n'est jamais réécrit s'il n'y a rien à ajouter.

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le pom parent et les classes communes viennent de [SHSocle](https://github.com/CryLegende/SHSocle) : `mvn install` dans son dossier avant la première compilation.

Le jar est généré dans `target/`. Pour contrôler les vrais fichiers d'un serveur avant de les poser : `mvn test -Dtest=RealFilesTest -Dshtab.configs=<dossier>`, où `<dossier>/<serveur>/plugins/SHTab` les contient.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
