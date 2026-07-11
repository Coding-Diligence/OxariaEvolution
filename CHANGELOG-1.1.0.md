# OxariaEvolutifs 1.1.0 — correctifs performances

## Récolte 3×3 de la houe
- La maturité de la culture centrale ne bloque plus les huit cultures voisines.
- Chaque culture mûre de la zone est traitée indépendamment.
- Les cultures non mûres restent intactes.
- La replantation est immédiate, sans créer une tâche Bukkit par culture.

## Jobs Reborn
- Les blocs cassés par la houe, la pioche et la hache sont regroupés par matériau.
- Argent, XP et points sont calculés puis attribués une seule fois par métier et par lot.
- La sauvegarde Jobs et l'actionbar ne sont plus exécutées pour chaque bloc.
- Les correspondances métier/matériau sont mises en cache.

## Auto-sell
- Les appels réfléchis vers EconomyShopGUI sont mis en cache.
- Les drops identiques sont regroupés avant le calcul des prix.
- Le paiement et le résumé sont effectués une seule fois par lot.
- Les limites EconomyShopGUI ne sont mises à jour qu'après un prix Vault positif.

## Autres optimisations
- Une seule mise à jour de l'outil évolutif et de son lore par lot de blocs.
- Une seule attribution d'XP à l'outil par lot.
- Suppression d'un log de protection exécuté à chaque bloc.
- Répétition continue de l'actionbar Jobs désactivée par défaut.
