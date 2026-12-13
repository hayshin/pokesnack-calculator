package dev.hayshin.pokesnackcalc.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Copies user settings from the original CobbleSnack mod on first launch, so players switching to this fork keep
 * their favourites and menu state. Caches and diagnostics are not copied; they are rebuilt automatically.
 */
final class LegacyConfigMigration {
   private static final Map<String, String> FILES = Map.of(
      "cobblesnack.json", "pokesnack_calculator.json",
      "cobblesnack-pokemon-sprite-scale.txt", "pokesnack_calculator-pokemon-sprite-scale.txt",
      "cobblesnack-pokemon-box-scale.txt", "pokesnack_calculator-pokemon-box-scale.txt"
   );

   private LegacyConfigMigration() {
   }

   static void run() {
      Path configDir = FabricLoader.getInstance().getConfigDir();
      FILES.forEach((legacyName, newName) -> {
         Path legacy = configDir.resolve(legacyName);
         Path target = configDir.resolve(newName);
         if (Files.isRegularFile(legacy) && !Files.exists(target)) {
            try {
               Files.copy(legacy, target);
            } catch (IOException ignored) {
               // Migration is best effort; defaults are used if the copy fails.
            }
         }
      });
   }
}
