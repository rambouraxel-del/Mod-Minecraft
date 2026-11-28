#!/usr/bin/env python3
"""Importe les assets du Tricératops V10 sans modifier le code Java.

Utilisation depuis la racine du dépôt :
  python scripts/import_triceratops_v10.py /chemin/Triceratops_V10.zip
  python scripts/import_triceratops_v10.py /chemin/Triceratops_V10.zip --force
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
from zipfile import ZipFile

REPO = Path(__file__).resolve().parents[1]
RESOURCES = REPO / "src" / "main" / "resources" / "assets" / "azerya_worldgen"
SOURCES = REPO / "art-source" / "triceratops" / "V10"
FILES = {
    "assets/bestiaire/geo/triceratops.geo.json": RESOURCES / "geckolib" / "models" / "entity" / "triceratops.geo.json",
    "assets/bestiaire/animations/triceratops.animation.json": RESOURCES / "geckolib" / "animations" / "entity" / "triceratops.animation.json",
    "assets/bestiaire/textures/entity/triceratops.png": RESOURCES / "textures" / "entity" / "triceratops.png",
    "triceratops.bbmodel": SOURCES / "triceratops.bbmodel",
    "triceratops.glb": SOURCES / "triceratops.glb",
    "README.txt": SOURCES / "README_V10.txt",
}

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, help="Archive originale Triceratops_V10.zip")
    parser.add_argument("--force", action="store_true", help="Écrase les fichiers déjà présents")
    args = parser.parse_args()
    if not args.archive.is_file():
        parser.error(f"Archive introuvable : {args.archive}")
    with ZipFile(args.archive) as z:
        missing = sorted(set(FILES).difference(z.namelist()))
        if missing:
            parser.error("Archive incomplète : " + ", ".join(missing))
        geo = json.loads(z.read("assets/bestiaire/geo/triceratops.geo.json"))
        animation = json.loads(z.read("assets/bestiaire/animations/triceratops.animation.json"))
        names = set(animation["animations"])
        if "geometry.triceratops" != geo["minecraft:geometry"][0]["description"]["identifier"]:
            parser.error("Géométrie inattendue : arrêt de sécurité")
        if len(geo["minecraft:geometry"][0]["bones"]) != 15 or len(names) != 7:
            parser.error("La V10 ne contient pas les 15 os et 7 animations attendus")
        existing = [str(target.relative_to(REPO)) for target in FILES.values() if target.exists()]
        if existing and not args.force:
            parser.error("Fichiers existants, relancez avec --force si souhaité : " + ", ".join(existing))
        for source, target in FILES.items():
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(z.read(source))
            print(f"Importé : {target.relative_to(REPO)}")
        print("V10 importée. Ce script ne compile pas le mod et ne valide pas les animations.")

if __name__ == "__main__":
    main()
