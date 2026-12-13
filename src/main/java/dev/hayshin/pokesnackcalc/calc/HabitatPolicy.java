package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.Locale;

public final class HabitatPolicy {
   private HabitatPolicy() {
   }

   public static boolean allows(BiomeMatcher biome, SpawnEntry entry, boolean practicalHabitats) {
      if (!practicalHabitats || biome == null || entry == null) {
         return true;
      }

      return rank(biome, entry) < 3
         && !hasGroundedOceanConflict(biome.isOceanBiome(), entry.context)
         && !hasCaveSkyConflict(biome.isCaveLike(), entry);
   }

   static boolean hasGroundedOceanConflict(boolean oceanBiome, String context) {
      return oceanBiome && "grounded".equals(normalizeContext(context));
   }

   static boolean hasCaveSkyConflict(boolean caveBiome, SpawnEntry entry) {
      if (!caveBiome || entry == null) {
         return false;
      }

      for (SpawnCondition condition : entry.conditions) {
         if (Boolean.TRUE.equals(condition.canSeeSky) || condition.minSkyLight != null && condition.minSkyLight > 7) {
            return true;
         }
      }

      return false;
   }

   public static int rank(BiomeMatcher biome, SpawnEntry entry) {
      return biome != null && entry != null
         ? rankForSignals(
            biome.isAquaticDominant(),
            biome.isAquaticFriendly(),
            biome.isLavaFriendly(),
            hasMatchedSpecificBiomeSelector(biome, entry),
            hasMatchedAquaticSelector(biome, entry),
            entry.context,
            requiresFluid(entry, "water"),
            requiresFluid(entry, "lava")
         )
         : 1;
   }

   static boolean allows(boolean practicalHabitats, String context, boolean groundedAllowed) {
      return !practicalHabitats || !"grounded".equals(normalizeContext(context)) || groundedAllowed;
   }

   static int rankForSignals(boolean aquaticDominant, boolean aquaticFriendly, boolean lavaFriendly, boolean matchedSpecificSelector, boolean matchedAquaticSelector, String context, boolean requiresWater, boolean requiresLava) {
      String normalizedContext = normalizeContext(context);
      if ("grounded".equals(normalizedContext)) {
         if (aquaticDominant) {
            return matchedAquaticSelector ? 0 : 3;
         } else {
            return matchedAquaticSelector ? 0 : 1;
         }
      } else if (!isAquaticContext(normalizedContext)) {
         return 1;
      } else if (requiresLava) {
         return !lavaFriendly && !matchedSpecificSelector ? 2 : 0;
      } else {
         return !aquaticFriendly && !matchedSpecificSelector ? 2 : 0;
      }
   }

   static boolean isAquaticContext(String context) {
      return switch (normalizeContext(context)) {
         case "submerged", "surface", "seafloor" -> true;
         default -> false;
      };
   }

   private static boolean hasMatchedSpecificBiomeSelector(BiomeMatcher biome, SpawnEntry entry) {
      for (SpawnCondition condition : entry.conditions) {
         for (String selector : condition.biomes) {
            if (!isBroadBiomeSelector(selector) && biome.matchesSelector(selector)) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean hasMatchedAquaticSelector(BiomeMatcher biome, SpawnEntry entry) {
      for (SpawnCondition condition : entry.conditions) {
         for (String selector : condition.biomes) {
            String normalizedSelector = selector == null ? "" : selector.trim().toLowerCase(Locale.ROOT);
            if (biome.matchesSelector(selector)
               && containsAny(
                  normalizedSelector,
                  "ocean",
                  "river",
                  "water",
                  "freshwater",
                  "coast",
                  "beach",
                  "swamp",
                  "marsh",
                  "wetland",
                  "lake",
                  "mangrove",
                  "bayou",
                  "reef",
                  "lagoon",
                  "aquatic"
               )) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean isBroadBiomeSelector(String selector) {
      if (selector == null) {
         return true;
      }

      String normalized = selector.trim().toLowerCase(Locale.ROOT);
      return normalized.isBlank() || normalized.equals("#is_overworld") || normalized.endsWith(":is_overworld");
   }

   private static boolean requiresFluid(SpawnEntry entry, String fluidName) {
      for (SpawnCondition condition : entry.conditions) {
         for (String fluid : condition.fluid) {
            if (fluid != null && fluid.toLowerCase(Locale.ROOT).contains(fluidName)) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean containsAny(String haystack, String... needles) {
      for (String needle : needles) {
         if (haystack.contains(needle)) {
            return true;
         }
      }

      return false;
   }

   private static String normalizeContext(String context) {
      return context == null ? "grounded" : context.trim().toLowerCase(Locale.ROOT);
   }
}
