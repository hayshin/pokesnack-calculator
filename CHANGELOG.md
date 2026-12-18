# Changelog

## 1.1.0

First release of PokeSnack Calculator, a fork of CobbleSnack 1.0.5.

- Renamed the mod to PokeSnack Calculator Cobblemon (mod id `pokesnack_calculator`). On first launch it copies your CobbleSnack settings and favourites.
- Snacks are ranked with Cobblemon's own snack and spawn mechanics: spawn buckets, bite time, shiny rerolls and weight multipliers, by expected target spawns per hour. Ingredients and their effects are read from the installed data instead of a fixed table.
- Weight multipliers apply the way Cobblemon applies them, including biome-gated, time-of-day, Lure-level and rod-type multipliers. Night-only multipliers no longer apply all day.
- Competitors that need special nearby blocks or a specific structure or dimension only count where they can actually spawn.
- Simulate here: simulates a snack at the block you're looking at, lists what can spawn there, and names nearby mobs that block spawn spots.
- Added a Poké Bait tab for fishing next to the PokéSnack tab. It finds the best bait, biome and odds per bite, and Simulate bait lists the likely bites for the chosen ingredients. Each tab keeps its own results, ingredients and biome.
- Calculating a snack for a Pokémon that can only be fished switches to the Poké Bait tab. Pokémon that can also be fished point to it.
- The bait search compares cooked Poké Bait with a single raw item on the rod and says when cooking isn't worth it.
- Fishing odds use the Lure and Luck of the Sea levels on the Poké Rod in your hand or hotbar, and say when a route needs another rod or a higher Lure level.
- Give and Copy hand out the recommended Poké Bait or raw item after a fishing result.
- Simulation results show likely spawns and bites as a grid of Pokémon icons with their chances. Hover a tile for the name.
- The Pokémon browser shows only the icon when names are off, so the sprite fills the tile.
- The Campfire Pot has a calculator panel in the recipe book's place, opened with the Poké Snack button under the recipe book button. It has Poké Snack and Poké Bait tabs, a Pokémon search and the best seasonings per biome. Clicking a result shows its ingredients as ghost items in the pot's slots. The ✦ next to the Pokémon's name turns shiny priority on or off. Clicking a result fills the pot from your inventory like the recipe book (shift-click fills as many as fit). Seasonings you don't have are marked red, and biomes that share a recipe are grouped into one row. For Pokémon with regional or other spawn forms, click the form under the name to switch forms (right-click goes back). When no biome route exists, the panel suggests a snack to place inside the required structure, with its estimated chance. The Bait tab shows the rod from your hotbar next to the ✦; odds update when you swap rods, and routes that need another rod or Lure level say so. Press K on the pot for the full calculator. This replaces the launcher button beside the pot.
- Pokémon icons are now Cobblemon's own models, drawn like in the PC, instead of bundled minimap sprites. Every species and form Cobblemon or an addon registers gets an icon, the mod is about 10 MB smaller, and it no longer ships files in Xaero's Minimap's namespace. The "Moving Pokémon" button animates the models and cycles forms. Requires Cobblemon 1.8 or newer.
- Removed the calculator button from Tom's Storage terminals. Press the calculator key (K by default) while a terminal is open instead.

## 1.0.5

Releases 1.0.5 and earlier are CobbleSnack by Arseeus2.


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
