package dev.hayshin.pokesnackcalc.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Cobblemon settings that change snack results, read from this instance's config folder. On a server these come
 * from the server's own config; a player using the same modpack normally has identical files, which is the
 * assumption made here.
 *
 * @param pokeSnackBuckets base rarity-bucket weights (best-spawner-config.json {@code pokeSnackBuckets})
 * @param shinyRate 1 in N natural shiny odds (main.json {@code shinyRate})
 * @param pokemonPerChunk snack spawn cap (main.json {@code pokeSnackPokemonPerChunk})
 * @param nearbyBlocksHorizontal radius for neededNearbyBlocks (main.json {@code maxNearbyBlocksHorizontalRange})
 * @param nearbyBlocksVertical radius for neededNearbyBlocks (main.json {@code maxNearbyBlocksVerticalRange})
 * @param positionTypeWeights spawnable-position-type weights (best-spawner-config.json)
 * @param minimumDistanceBetweenEntities no spawn spot closer than this to a living entity (main.json)
 * @param maxVerticalSpace cap on a spawn spot's measured free height (main.json {@code maxVerticalSpace})
 * @param maxVerticalCorrectionBlocks how far the spawn zone may shift up or down to find its centre (main.json)
 * @param fishingBuckets base rarity-bucket weights for Poké Rod fishing (best-spawner-config.json {@code fishingBuckets})
 */
public record SnackConfig(
   Map<String, Double> pokeSnackBuckets,
   double shinyRate,
   double pokemonPerChunk,
   int nearbyBlocksHorizontal,
   int nearbyBlocksVertical,
   Map<String, Double> positionTypeWeights,
   double minimumDistanceBetweenEntities,
   int maxVerticalSpace,
   int maxVerticalCorrectionBlocks,
   Map<String, Double> fishingBuckets
) {
   private static volatile SnackConfig current;

   public SnackConfig {
      pokeSnackBuckets = Collections.unmodifiableMap(new LinkedHashMap<>(pokeSnackBuckets));
      positionTypeWeights = Collections.unmodifiableMap(new LinkedHashMap<>(positionTypeWeights));
      fishingBuckets = Collections.unmodifiableMap(new LinkedHashMap<>(fishingBuckets));
   }

   /** Cobblemon 1.8.4 defaults (BestSpawnerConfig, CobblemonConfig). */
   public static SnackConfig defaults() {
      Map<String, Double> buckets = new LinkedHashMap<>();
      buckets.put("common", 83.25);
      buckets.put("uncommon", 11.25);
      buckets.put("rare", 4.125);
      buckets.put("ultra-rare", 1.375);
      Map<String, Double> positionTypeWeights = new LinkedHashMap<>();
      positionTypeWeights.put("grounded", 1.0);
      positionTypeWeights.put("submerged", 0.99);
      positionTypeWeights.put("surface", 0.01);
      positionTypeWeights.put("seafloor", 1.0);
      // BestSpawnerConfig.fishingBuckets has the same defaults as pokeSnackBuckets.
      return new SnackConfig(buckets, 8192.0, 2.0, 4, 2, positionTypeWeights, 8.0, 8, 64, buckets);
   }

   public static SnackConfig current() {
      SnackConfig config = current;
      if (config == null) {
         try {
            config = load(FabricLoader.getInstance().getConfigDir().resolve("cobblemon"));
         } catch (Throwable error) {
            config = defaults();
         }

         current = config;
      }

      return config;
   }

   public static void install(SnackConfig config) {
      current = config;
   }

   /** Reads {@code main.json} and {@code spawning/best-spawner-config.json} from a Cobblemon config directory. */
   public static SnackConfig load(Path cobblemonConfigDir) {
      SnackConfig defaults = defaults();
      JsonObject main = readJson(cobblemonConfigDir.resolve("main.json"));
      JsonObject spawner = readJson(cobblemonConfigDir.resolve("spawning").resolve("best-spawner-config.json"));

      Map<String, Double> buckets = bucketWeights(spawner, "pokeSnackBuckets");
      Map<String, Double> fishingBuckets = bucketWeights(spawner, "fishingBuckets");

      Map<String, Double> positionWeights = new LinkedHashMap<>();
      JsonElement positionJson = spawner == null ? null : spawner.get("spawnablePositionTypeWeights");
      if (positionJson == null && spawner != null) {
         positionJson = spawner.get("contextWeights");
      }

      if (positionJson != null && positionJson.isJsonObject()) {
         positionJson.getAsJsonObject().entrySet().forEach(entry -> positionWeights.put(entry.getKey(), entry.getValue().getAsDouble()));
      }

      return new SnackConfig(
         buckets.isEmpty() ? defaults.pokeSnackBuckets() : buckets,
         number(main, "shinyRate", defaults.shinyRate()),
         number(main, "pokeSnackPokemonPerChunk", defaults.pokemonPerChunk()),
         (int)number(main, "maxNearbyBlocksHorizontalRange", defaults.nearbyBlocksHorizontal()),
         (int)number(main, "maxNearbyBlocksVerticalRange", defaults.nearbyBlocksVertical()),
         positionWeights.isEmpty() ? defaults.positionTypeWeights() : positionWeights,
         number(main, "minimumDistanceBetweenEntities", defaults.minimumDistanceBetweenEntities()),
         (int)number(main, "maxVerticalSpace", defaults.maxVerticalSpace()),
         (int)number(main, "maxVerticalCorrectionBlocks", defaults.maxVerticalCorrectionBlocks()),
         fishingBuckets.isEmpty() ? defaults.fishingBuckets() : fishingBuckets
      );
   }

   /** SpawnablePositionType.getWeight: unlisted types (lavafloor, fishing) weigh 1. */
   public double positionTypeWeight(String positionType) {
      return this.positionTypeWeights.getOrDefault(positionType, 1.0);
   }

   private static Map<String, Double> bucketWeights(JsonObject spawner, String key) {
      Map<String, Double> buckets = new LinkedHashMap<>();
      JsonElement bucketJson = spawner == null ? null : spawner.get(key);
      if (bucketJson != null && bucketJson.isJsonObject()) {
         bucketJson.getAsJsonObject().entrySet().forEach(entry -> buckets.put(entry.getKey(), entry.getValue().getAsDouble()));
      }

      return buckets;
   }

   private static JsonObject readJson(Path file) {
      if (!Files.isRegularFile(file)) {
         return null;
      }

      try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
         JsonElement element = JsonParser.parseReader(reader);
         return element.isJsonObject() ? element.getAsJsonObject() : null;
      } catch (Exception error) {
         return null;
      }
   }

   private static double number(JsonObject json, String key, double fallback) {
      if (json == null || !json.has(key)) {
         return fallback;
      }

      try {
         return json.get(key).getAsDouble();
      } catch (Exception error) {
         return fallback;
      }
   }
}
