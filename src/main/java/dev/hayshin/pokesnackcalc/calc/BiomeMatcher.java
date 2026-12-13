package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.util.Identifier;

/** Answers biome questions for a single biome: does it match a selector like {@code #cobblemon:is_savanna}? */
public final class BiomeMatcher {
   private final Identifier biomeId;
   private final Predicate<Identifier> tagMembership;
   /** A biome's answer to a selector never changes, and spawn scans ask the same few selectors many times. */
   private final Map<String, Boolean> selectorMatches = new ConcurrentHashMap<>();

   private BiomeMatcher(Identifier biomeId, Predicate<Identifier> tagMembership) {
      this.biomeId = biomeId;
      this.tagMembership = tagMembership;
   }

   /**
    * Creates a matcher for a biome id such as {@code savanna} or {@code terralith:shrubland}. Ids without a
    * namespace default to {@code minecraft}. Returns empty when the id is invalid or the biome is unknown.
    */
   public static Optional<BiomeMatcher> create(BiomeLookup biomes, String rawBiomeId) {
      String normalized = rawBiomeId == null ? "" : rawBiomeId.trim().toLowerCase(Locale.ROOT);
      if (normalized.isBlank()) {
         return Optional.empty();
      }

      if (!normalized.contains(":")) {
         normalized = "minecraft:" + normalized;
      }

      Identifier biomeId = Identifier.tryParse(normalized);
      if (biomeId == null) {
         return Optional.empty();
      }

      return biomes.tagMembership(biomeId).map(tags -> new BiomeMatcher(biomeId, tags));
   }

   public Identifier biomeId() {
      return this.biomeId;
   }

   /**
    * Matches a spawn-file biome selector. Tag selectors start with {@code #} and default to the {@code cobblemon}
    * namespace; plain ids default to {@code minecraft}.
    */
   public boolean matchesSelector(String selector) {
      return selector != null && this.selectorMatches.computeIfAbsent(selector, this::parseAndMatch);
   }

   private boolean parseAndMatch(String selector) {
      if (selector.isBlank()) {
         return false;
      }

      String normalized = selector.trim().toLowerCase(Locale.ROOT);
      if (normalized.startsWith("#")) {
         String tag = normalized.substring(1);
         if (!tag.contains(":")) {
            tag = "cobblemon:" + tag;
         }

         Identifier tagId = Identifier.tryParse(tag);
         return tagId != null && this.tagMembership.test(tagId);
      }

      if (!normalized.contains(":")) {
         normalized = "minecraft:" + normalized;
      }

      Identifier selectedId = Identifier.tryParse(normalized);
      return selectedId != null && this.biomeId.equals(selectedId);
   }

   public boolean satisfiesEntryBiome(SpawnEntry entry) {
      return this.satisfiesConditionsBiomeOnly(entry.conditions, entry.antiConditions);
   }

   /**
    * Checks only the biome part of the conditions: every condition that lists biomes must include this one, and no
    * biome-only anticondition may include it.
    */
   public boolean satisfiesConditionsBiomeOnly(List<SpawnCondition> conditions, List<SpawnCondition> antiConditions) {
      for (SpawnCondition condition : conditions) {
         if (!condition.biomes.isEmpty() && condition.biomes.stream().noneMatch(this::matchesSelector)) {
            return false;
         }
      }

      for (SpawnCondition antiCondition : antiConditions) {
         if (antiCondition.isBiomeOnly() && antiCondition.biomes.stream().anyMatch(this::matchesSelector)) {
            return false;
         }
      }

      return true;
   }

   public boolean isAquaticDominant() {
      String path = this.biomeId.getPath().toLowerCase(Locale.ROOT);
      if (path.contains("ocean") || path.contains("river")) {
         return true;
      }

      return this.matchesSelector("#minecraft:is_ocean")
         || this.matchesSelector("#minecraft:is_river")
         || this.matchesSelector("#cobblemon:is_ocean")
         || this.matchesSelector("#cobblemon:is_river");
   }

   public boolean isOceanBiome() {
      String path = this.biomeId.getPath().toLowerCase(Locale.ROOT);
      return path.contains("ocean")
         || this.matchesSelector("#minecraft:is_ocean")
         || this.matchesSelector("#cobblemon:is_ocean");
   }

   public boolean isAquaticFriendly() {
      if (this.isAquaticDominant()) {
         return true;
      }

      String path = this.biomeId.getPath().toLowerCase(Locale.ROOT);
      for (String fragment : List.of("beach", "coast", "swamp", "marsh", "wetland", "lake", "mangrove", "bayou", "reef", "lagoon", "freshwater", "waterway")) {
         if (path.contains(fragment)) {
            return true;
         }
      }

      return this.matchesSelector("#cobblemon:is_beach")
         || this.matchesSelector("#cobblemon:is_coast")
         || this.matchesSelector("#cobblemon:is_swamp")
         || this.matchesSelector("#cobblemon:is_freshwater")
         || this.matchesSelector("#cobblemon:is_warm_ocean")
         || this.matchesSelector("#cobblemon:is_lukewarm_ocean")
         || this.matchesSelector("#cobblemon:is_cold_ocean")
         || this.matchesSelector("#cobblemon:is_deep_ocean");
   }

   public boolean isLavaFriendly() {
      String path = this.biomeId.getPath().toLowerCase(Locale.ROOT);
      for (String fragment : List.of("volcan", "lava", "magma", "basalt", "infernal")) {
         if (path.contains(fragment)) {
            return true;
         }
      }

      return this.matchesSelector("#minecraft:is_nether") || this.matchesSelector("#cobblemon:is_nether") || this.matchesSelector("#cobblemon:is_volcanic");
   }

   public boolean isCaveLike() {
      String path = this.biomeId.getPath().toLowerCase(Locale.ROOT);
      for (String fragment : List.of("cave", "cavern", "grotto", "underground", "subterranean", "deep_dark", "deepdark")) {
         if (path.contains(fragment)) {
            return true;
         }
      }

      return this.matchesSelector("#c:is_cave")
         || this.matchesSelector("#forge:is_cave")
         || this.matchesSelector("#minecraft:is_cave")
         || this.matchesSelector("#cobblemon:is_cave");
   }
}
