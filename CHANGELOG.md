# Changelog

## Unreleased

- Added a Poké Bait tab for fishing next to the PokéSnack tab. It finds the best bait, biome and odds per bite, and Simulate bait lists the likely bites for the chosen ingredients. Each tab keeps its own results, ingredients and biome.
- Calculating a snack for a Pokémon that can only be fished switches to the Poké Bait tab. Pokémon that can also be fished point to it.
- The bait search compares cooked Poké Bait with a single raw item on the rod and says when cooking isn't worth it.
- Fishing odds use the Lure and Luck of the Sea levels on the Poké Rod in your hand or hotbar, and say when a route needs another rod or a higher Lure level.
- Give and Copy hand out the recommended Poké Bait or raw item after a fishing result.
- Simulation results show likely spawns and bites as a grid of Pokémon icons with their chances. Hover a tile for the name.
- The Pokémon browser shows only the icon when names are off, so the sprite fills the tile.
- Removed the calculator button from Tom's Storage terminals. Press the calculator key (K by default) while a terminal is open instead.

## 1.0.5

- Anchored the CobbleSnack launcher to the right side of the Campfire Pot and supported Tom's Storage terminals.
- Kept the launcher visible and correctly positioned when a Tom's Storage terminal changes size.

## 1.0.1

- Fixed valid structure results being hidden when a Pokémon also had an unavailable ordinary route.
- Restored calculations for Spiritomb, Golett, Golurk, Articuno, Zapdos, and Moltres in affected Cobbleverse data.

## 1.0.0

- First public release.
- Added live Pokémon, form, biome, structure, and spawn-route discovery.
- Added biome, structure, water, and fishing-route guidance.
- Added Poké Snack optimization, previews, calculation options, and diagnostic reporting.
- Added responsive browser controls, form-aware sprites, favorites, sorting, filtering, and optional Tom's Simple Storage integration.
- Added compatibility handling for Cobblemon, the official Cobblemon modpack, and Cobbleverse-style packs.
