# Instructions Claude Code — branche `feat/triceratops-ai`

## Première lecture
1. Lire `README.md`, `docs/TRICERATOPS_AI.md`, `docs/TRICERATOPS_V10.md` et `.claude/project-memory/REPRISE.md`.
2. Confirmer être sur `feat/triceratops-ai` et préserver **tous les fichiers worldgen** issus de `feat/worldgen-v1`.
3. Java 25, Minecraft 26.3, Fabric Loader 0.20.1, Fabric API 0.166.2+26.3. GeckoLib 5.5.7 existe pour Fabric 26.3 ; vérifier sa coordonnée Maven officielle et la version de l'API avant intégration.

## Importer le Tricératops V10
- Localiser le fichier original `Triceratops_V10.zip` (l'archive a été retrouvée dans la bibliothèque ChatGPT le 28/11/2026 ; elle **n'est pas encore présente dans cette branche**).
- À la racine du projet : `python scripts/import_triceratops_v10.py /chemin/Triceratops_V10.zip`.
- Vérifier que les fichiers de géométrie, texture et animation sont sous `src/main/resources/assets/azerya_worldgen/`. Le fichier Blockbench reste éditable dans `art-source/triceratops/V10/`.
- Ne jamais remplacer V10 par V8 ou un modèle généré à la volée sans accord. Le GLB est un aperçu statique, pas un rig animé.

## Lots d'implémentation
1. Import assets + contrôle Blockbench du modèle et des 7 animations. Vérifier UV, pivots, clignotement des surfaces, collisions/z-fighting.
2. Installer correctement GeckoLib ; enregistrer une entité Tricératops adulte, attributs, renderer, animation controller, hitbox, œuf d'apparition ou commande de test.
3. Déplacements, alimentation, eau, suivi et formation de troupeaux (1–3 mâles dont 1 dominant, 2–5 femelles).
4. Mâles dominés : probabilité de défi configurable (5/15/35 % par journée Minecraft suivant santé du dominant), cooldown, abandon vers 20 % de vie, blessures dont une rare mortelle progressive.
5. Défense, combat ou fuite selon santé, alliés, nombre et force des prédateurs ; préserver l'état de groupe / dominance / blessures lors du rechargement.
6. Tests automatiques et trois scénarios en jeu : formation de troupeau, défi de dominance, attaque de prédateur. Contrôle de charge avec plusieurs groupes.

Toujours compiler après chaque incrément ; conserver les règles de worldgen et leurs tests. Les animations V10 sont des ébauches et ne sont **pas encore testées en jeu**. Ne pas déclarer le résultat prêt avant d'avoir testé réellement.
