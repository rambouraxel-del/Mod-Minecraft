# Assets Tricératops — V10

Archive source : `Triceratops_V10.zip` créée le 27/11/2026, retrouvée dans la bibliothèque ChatGPT.

**Contenu vérifié** :
- `triceratops.bbmodel` : projet éditable Blockbench, texture intégrée.
- `assets/bestiaire/geo/triceratops.geo.json` : `geometry.triceratops`, 15 os.
- `assets/bestiaire/animations/triceratops.animation.json` : 7 clips `idle`, `walk`, `run`, `graze`, `attack`, `hurt`, `death`.
- `assets/bestiaire/textures/entity/triceratops.png` : RGBA 1024 × 1024.
- `triceratops.glb` : maillage statique d'aperçu ; pas d'animation intégrée.
- Aperçus et script de génération dans le ZIP original (non nécessaires au runtime).

Les animations sont des **premières ébauches non validées dans Blockbench ni Minecraft**. Le modèle V10 reprend la V9 bis avec ajustements du tronc, du cou, des membres et des pieds.

## Import
L'archive n'est pas encore stockée dans cette branche. Depuis la racine du dépôt, avec Python 3 standard :

```bash
python scripts/import_triceratops_v10.py /chemin/Triceratops_V10.zip
```

Le script copie les trois ressources runtime dans `src/main/resources/assets/azerya_worldgen/` (namespace réel du mod worldgen existant), plus le projet éditable et le GLB dans `art-source/triceratops/V10/`.

**À vérifier ensuite** : chargement des animations GeckoLib, pivot des pattes, géométrie, UV, échelle de l'entité et absence de z-fighting, puis compilation et test en jeu avec Java 25 / Minecraft 26.3 / Fabric. Les fichiers présents dans l'archive n'ont pas encore été ajoutés par le script dans cette branche distante.
