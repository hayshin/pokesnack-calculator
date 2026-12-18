# PokeSnack Calculator Cobblemon

PokeSnack Calculator is a client-side Poké Snack and Poké Bait calculator for Cobblemon. It reads the Pokémon, forms, spawn routes, biomes, structures, and seasonings available in your installed files, then helps you choose a useful snack and location.

It is a fork of [CobbleSnack](https://github.com/Arseeus2/CobbleSnack) by Arseeus2, and ranks snacks with Cobblemon's own spawn and snack mechanics.

Press **K** in game to open the calculator. The key can be changed in Minecraft's Controls menu.

In a Campfire Pot, click the Poké Snack button under the recipe book button. A panel opens in the recipe book's place: search for a Pokémon, then click a result to see its ingredients as ghost items in the pot's slots. Press **K** on the pot for the full calculator.

## What it does

- Calculates a Poké Snack and an accessible location for the selected Pokémon and form.
- Ranks snacks by the expected target spawns per hour, using Cobblemon's spawn buckets, weight multipliers, bite time, and shiny rerolls.
- Simulates a snack at the block you're looking at: which Pokémon can spawn there, and which mobs nearby block spawn spots.
- Uses spawn data from currently installed mods, enabled combined resource/data packs, configured data packs, and resources downloaded by AutoModpack instead of relying on one fixed Pokémon list.
- Handles ordinary biome routes, structure routes, water routes, and fishing-only routes.
- Calculates the best Poké Bait for Pokémon you can fish: where to cast, what to cook (or put straight on the rod), and the odds per bite. It reads Lure and Luck of the Sea from the Poké Rod in your hand or hotbar.
- Draws Pokémon with Cobblemon's own models, like the PC does, including forms, and can animate them and cycle through forms in the Pokémon browser.
- Filters out Pokémon, forms, biomes, and structures that are not available in the current environment.
- Offers calculation options for habitat fit, bite-reducer use, excluded ingredients, and prioritizing shiny odds.
- Shows the blocks, fluids, structures, light, weather, height, and other conditions used by a route.
- Previews the resulting snack and can give or copy it when the current game allows it.
- Includes optional integration with Tom's Simple Storage terminals: press the calculator key (K by default) while a terminal is open to count stored ingredients and pull them into your inventory.
- Writes a detailed diagnostic report for troubleshooting.

The calculator does not change Pokémon spawns or Poké Snack mechanics. It explains and calculates from the data available in your Minecraft profile.

## Server data and accuracy

The calculator can only read resources that are installed or downloaded on your client. This includes compatible resources downloaded by AutoModpack. It cannot read private server-only data packs that the server has not provided to your Minecraft profile, so routes found only in private server files may be missing from its results.

## Requirements

- Minecraft 1.21.1
- Fabric Loader 0.16.0 or newer
- Fabric API
- Cobblemon 1.8.0 or newer
- Java 21

Tom's Simple Storage is optional.

## Installation

1. Install Fabric Loader, Fabric API, and Cobblemon for Minecraft 1.21.1.
2. Put the PokeSnack Calculator JAR in the profile's `mods` folder.
3. Start the game and press **K**.

Install it on the client only. A server does not need the JAR for players to use the calculator.

### Switching from CobbleSnack

Remove the CobbleSnack JAR first: both mods use the K key and add a button to the Campfire Pot. On first launch, PokeSnack Calculator copies your CobbleSnack settings and favourites from `config/cobblesnack.json`.

## Reporting a problem

Open an issue at <https://github.com/hayshin/pokesnack-calculator/issues>. Explain which modpack or server you used, what you selected, what the calculator showed, and what you expected.

After reproducing the problem, attach:

`config/pokesnack_calculator/diagnostics/session.log`

You can drag the log file into the issue text box. Restarting Minecraft replaces the session log, so copy it before starting another test session.

## Building from source

The included Gradle wrapper downloads the matching build tools automatically. A Java 21 JDK is required.

On Windows:

```text
gradlew.bat build
```

On Linux or macOS:

```text
./gradlew build
```

The finished mod is written to `build/libs/pokesnack-calculator-<version>.jar`.

## License

PokeSnack Calculator is available under the MIT License. See `LICENSE` and `NOTICE`.

It is a fork of [CobbleSnack](https://github.com/Arseeus2/CobbleSnack) ([Modrinth](https://modrinth.com/mod/cobblesnack)) by Arseeus2, also MIT-licensed. Releases up to 1.0.5 in `CHANGELOG.md` are CobbleSnack's.
