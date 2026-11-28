# Tricératops V10 — rapport d'intégration (28/11/2026)

## Fait
- Assets V10 importés, identiques octet par octet à `references/Triceratops_V10_original.zip`.
  Géométrie et animations déplacées vers les chemins lus par GeckoLib 5 :
  `assets/azerya_worldgen/geckolib/models/entity/` et `geckolib/animations/entity/`
  (GeckoLib 5 ignore les anciens dossiers `geo/` et `animations/`). Contenu inchangé.
- Contrôle statique du modèle : 15 os, 196 cubes, UV tous dans la texture 1024², les 7 clips ne visent que des os existants.
- GeckoLib 5.5.7 pour Fabric 26.3 (dépendances : Fabric API ≥ 0.160.5+26.3, Java 25), via le Maven Modrinth
  (`maven.modrinth:geckolib:kSxHvs99`) : le dépôt Cloudsmith historique s'arrête à 1.21.11.
- Entité `azerya_worldgen:triceratops` adulte : 80 PV, hitbox 2,0 × 2,2, œuf d'apparition (onglet œufs, icône vanilla provisoire).
- IA : troupeaux (1–3 mâles dont 1 dominant, ≤ 5 femelles, dispersion en surnombre), défis quotidiens 5/15/35 %
  avec cooldowns, abandon à 20 %, blessures, blessure mortelle rare et progressive, faim/soif, fuite ou défense.
  État sauvegardé : sexe, troupeau, dominance, blessures, besoins, cooldowns.
- Réglages : `config/azerya_triceratops.json` (créé au premier lancement).

## Tests exécutés
- `./gradlew build` : OK. `GeographyChecks` (worldgen) OK, `TriceratopsChecks` 50/50 OK.
- `scripts/triceratops_scenarios.py` sur serveur dédié : 11/11 OK — formation de troupeaux (12 adultes → 3M+5F et 2M+2F),
  duel terminé sans mort (perdant à 15,4 PV), fuite d'une femelle seule blessée face à 3 zombies, défense du troupeau
  face à un ravageur, troupeaux restaurés après redémarrage, ~50 adultes à 1,2 ms/tick.

## Non testé (à faire en jeu)
- **Rendu et animations côté client jamais observés** (test visuel abandonné à la demande). Le code client a seulement été relu.
- Changement de dominant par duel non observé (le dominant a gagné le duel testé) ; l'issue d'un combat contre prédateur n'a pas été jugée.
- Pas d'apparition naturelle dans les biomes : uniquement œuf, `/summon` ou `/triceratops`.

## Commandes (opérateur)
`/summon azerya_worldgen:triceratops` · `/triceratops spawn male|female [n]` · `/triceratops group <mâles> <femelles>` ·
`/triceratops info` · `/triceratops herds` · `/triceratops challenge` · `/triceratops duel` ·
`/triceratops wound none|light|severe|mortal` · `/triceratops needs <faim> <soif>` ·
`/triceratops predator zombie|ravager|wolf|vindicator <n>` · `/triceratops anim <clip>|none` · `/triceratops debug on|off`
