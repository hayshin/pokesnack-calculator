#!/usr/bin/env python3
"""Copy a small, real slice of Cobblemon data into src/test/resources/fixtures/cobblemon.

Usage:
    python3 tools/make_test_fixtures.py <cobblemon-repo>

<cobblemon-repo> is a checkout of the Cobblemon source (release 1.8.4). Cobblemon data is MPL-2.0, so the copied
files may be committed (see fixtures/cobblemon/LICENSE-NOTICE.txt).

Cobbleverse data is NOT copied: its license forbids redistribution. Cobbleverse-shaped cases live in the
hand-written fixtures/synthetic root, and the real pack is only read by the opt-in integration test
(COBBLEVERSE_DIR).
"""

import json
import shutil
import sys
from pathlib import Path

SPECIES = [
    # Savanna ultra-rare / rare / uncommon / common competitors in Cobbleverse.
    "okidogi", "tapukoko", "terrakion", "ragingbolt",
    "kangaskhan", "lokix",
    "dedenne", "luxio",
    "purrloin", "blitzle", "litleo", "phanpy", "donphan", "poochyena",
    # Structure-only spawns (in Cobbleverse) that CobbleSnack wrongly counted in open savanna.
    "entei", "falinks", "golett",
    # Needs the Eggant Berry (Ditto egg group).
    "ditto",
]

BAIT_EFFECT_DIRS = ["spawn_bait_effects"]


def main() -> None:
    cobblemon_repo = Path(sys.argv[1])
    out = Path(__file__).resolve().parent.parent / "src/test/resources/fixtures/cobblemon"
    if out.exists():
        shutil.rmtree(out)

    base = cobblemon_repo / "common/src/main/resources/data/cobblemon"
    base_out = out / "cobblemon"

    species_files = {p.stem: p for p in (base / "species").rglob("*.json")}
    for name in SPECIES:
        source = species_files[name]
        target = base_out / "species" / source.parent.name / source.name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(source, target)

        for spawn in (base / "spawn_pool_world").glob(f"*_{name}.json"):
            dest = base_out / "spawn_pool_world" / spawn.name
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(spawn, dest)

    shutil.copytree(base / "spawn_detail_presets", base_out / "spawn_detail_presets")
    for directory in BAIT_EFFECT_DIRS:
        shutil.copytree(base / directory, base_out / directory)
    shutil.copytree(base / "seasonings", base_out / "seasonings")
    tag = base / "tags/item/recipe_filters/bait_seasoning.json"
    (base_out / "tags/item/recipe_filters").mkdir(parents=True)
    shutil.copy(tag, base_out / "tags/item/recipe_filters" / tag.name)

    manifest = {"species": SPECIES, "source": "Cobblemon 1.8.4 (common/src/main/resources/data/cobblemon)"}
    (out / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
    (out / "LICENSE-NOTICE.txt").write_text(
        "Files under this directory are copied from Cobblemon (https://gitlab.com/cable-mc/cobblemon)\n"
        "and are licensed under the Mozilla Public License 2.0: https://mozilla.org/MPL/2.0/\n"
    )
    print(f"wrote fixtures to {out}")


if __name__ == "__main__":
    main()
