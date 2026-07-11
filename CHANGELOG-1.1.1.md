# OxariaEvolutifs 1.1.1

## Corrections

- Les cultures déclenchent désormais les mécaniques évolutives uniquement avec une houe.
- Une couche de neige (`SNOW`) ne donne plus d'XP évolutive, de récompense Jobs ou de chance de commande avec la pelle évolutive.
- Les blocs de neige complets (`SNOW_BLOCK`) continuent de fonctionner avec la pelle évolutive.
- L'actionbar Jobs attend désormais la fin réelle d'un lot avant d'afficher les gains cumulés.
- Les récoltes 3x3 et les arbres coupés sur plusieurs ticks affichent un total unique au lieu d'un gain partiel.
- Nouveau placeholder d'actionbar disponible : `{blocks}`.

## Performances

- Aucun envoi répété d'actionbar.
- Un seul contrôle léger périodique pour les joueurs ayant une récompense Jobs en attente.
