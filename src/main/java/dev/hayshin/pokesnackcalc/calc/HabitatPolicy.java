package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.Locale;

public final class HabitatPolicy {
   private HabitatPolicy() {
   }

   public static boolean allows(BiomeMatcher biome, SpawnEntry entry, boolean flag) {
      if (!flag || biome == null || entry == null) {
         return true;
      }

      return rank(biome, entry) < 3
         && !hasGroundedOceanConflict(biome.isOceanBiome(), entry.context)
         && !hasCaveSkyConflict(biome.isCaveLike(), entry);
   }

   static boolean hasGroundedOceanConflict(boolean flag, String text) {
      return flag && "grounded".equals(normalizeContext(text));
   }

   static boolean hasCaveSkyConflict(boolean flag, SpawnEntry entry) {
      if (!flag || entry == null) {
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

   static boolean allows(boolean flag, String text, boolean value) {
      return !flag || !"grounded".equals(normalizeContext(text)) || value;
   }

   static int rankForSignals(boolean flag, boolean value, boolean flag2, boolean value2, boolean flag3, String text, boolean value3, boolean flag4) {
      String normalizeContext = normalizeContext(text);
      if ("grounded".equals(normalizeContext)) {
         if (flag) {
            return flag3 ? 0 : 3;
         } else {
            return flag3 ? 0 : 1;
         }
      } else if (!isAquaticContext(normalizeContext)) {
         return 1;
      } else if (flag4) {
         return !flag2 && !value2 ? 2 : 0;
      } else {
         return !value && !value2 ? 2 : 0;
      }
   }

   static boolean isAquaticContext(String text) {
      return switch (normalizeContext(text)) {
         case "submerged", "surface", "seafloor" -> true;
         default -> false;
      };
   }

   private static boolean hasMatchedSpecificBiomeSelector(BiomeMatcher biome, SpawnEntry entry) {
      for (SpawnCondition condition : entry.conditions) {
         for (String text : condition.biomes) {
            if (!isBroadBiomeSelector(text) && biome.matchesSelector(text)) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean hasMatchedAquaticSelector(BiomeMatcher biome, SpawnEntry entry) {
      for (SpawnCondition condition : entry.conditions) {
         for (String text : condition.biomes) {
            String value = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            if (biome.matchesSelector(text)
               && containsAny(
                  value,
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

   private static boolean isBroadBiomeSelector(String text) {
      if (text == null) {
         return true;
      }

      String lower = text.trim().toLowerCase(Locale.ROOT);
      return lower.isBlank() || lower.equals("#is_overworld") || lower.endsWith(":is_overworld");
   }

   private static boolean requiresFluid(SpawnEntry entry, String text) {
      for (SpawnCondition condition : entry.conditions) {
         for (String value : condition.fluid) {
            if (value != null && value.toLowerCase(Locale.ROOT).contains(text)) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean containsAny(String text, String... value) {
      for (String text2 : value) {
         if (text.contains(text2)) {
            return true;
         }
      }

      return false;
   }

   private static String normalizeContext(String text) {
      return text == null ? "grounded" : text.trim().toLowerCase(Locale.ROOT);
   }
}
