package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

public final class BiomeCatalog {
   private static final Map<String, List<String>> SPECIES_BIOME_CACHE = new ConcurrentHashMap<>();
   private static final Map<String, List<String>> NATURAL_BIOME_CACHE = new ConcurrentHashMap<>();

   private BiomeCatalog() {
   }

   public static int speciesCacheSize() {
      return SPECIES_BIOME_CACHE.size();
   }

   public static void clearCache() {
      SPECIES_BIOME_CACHE.clear();
      NATURAL_BIOME_CACHE.clear();
   }

   public static List<String> allBiomeIds(BiomeLookup biomeLookup) {
      BiomeReplacementPolicy.refreshForCurrentConnection();
      return biomeLookup.ids()
         .stream()
         .map(Object::toString)
         .filter(biomeId -> !BiomeReplacementPolicy.isReplacedSource(biomeLookup, biomeId))
         .sorted(String.CASE_INSENSITIVE_ORDER)
         .toList();
   }

   public static List<String> naturallySupportedBiomeIds(BiomeLookup biomeLookup, DataIndex index) {
      List<String> accessibleBiomes = allBiomeIds(biomeLookup);
      int registeredCount = biomeLookup.ids().size();
      int replacedCount = Math.max(0, registeredCount - accessibleBiomes.size());
      String cacheIdentity = BiomeReplacementPolicy.cacheIdentity();
      String cacheKey = System.identityHashCode(index) + ":" + cacheIdentity + ":" + accessibleBiomes.hashCode();
      List<String> cached = NATURAL_BIOME_CACHE.get(cacheKey);
      if (cached != null) {
         return cached;
      }

      List<SpawnEntry> rankableSpawns = index.spawns().stream().filter(SpawnEntry::isBiomeRankable).toList();
      List<String> supported = new ArrayList<>();
      List<String> unsupported = new ArrayList<>();

      for (String biomeId : accessibleBiomes) {
         boolean specialBiome = isSpecialSpawnBiome(biomeId);
         boolean hasNaturalRoute = BiomeMatcher.create(biomeLookup, biomeId)
            .map(biome -> rankableSpawns.stream().anyMatch(entry -> biome.satisfiesEntryBiome(entry) && (!specialBiome || entry.explicitlyTargetsBiome(biomeId))))
            .orElse(false);
         (hasNaturalRoute ? supported : unsupported).add(biomeId);
      }

      List<String> result = List.copyOf(supported);
      NATURAL_BIOME_CACHE.put(cacheKey, result);
      SessionDiagnostics.event(
         "biome-coverage",
         "registry="
            + registeredCount
            + " accessible="
            + accessibleBiomes.size()
            + " replaced="
            + replacedCount
            + " supported="
            + result.size()
            + " noNaturalRoutes="
            + unsupported.size()
            + " ids="
            + String.join(",", unsupported)
      );
      SessionDiagnostics.event(
         "biome-labels", "count=" + result.size() + " ids=" + result.stream().map(biomeId -> biomeId + "=" + friendlyName(biomeId)).collect(Collectors.joining("|"))
      );
      return result;
   }

   private static boolean isSpecialSpawnBiome(String biomeId) {
      String lower = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
      return lower.contains("ultrabeast") || lower.contains("ultra_void");
   }

   public static List<String> possibleBiomesForSpecies(BiomeLookup biomeLookup, DataIndex index, SpeciesInfo species) {
      return possibleBiomesForSpecies(biomeLookup, index, species, null, true);
   }

   public static List<String> possibleBiomesForSpecies(BiomeLookup biomeLookup, DataIndex index, SpeciesInfo species, String formFilter) {
      return possibleBiomesForSpecies(biomeLookup, index, species, formFilter, true);
   }

   public static List<String> possibleBiomesForSpecies(BiomeLookup biomeLookup, DataIndex index, SpeciesInfo species, String formFilter, boolean practicalHabitats) {
      if (species == null) {
         return allBiomeIds(biomeLookup);
      }

      List<String> candidateBiomes = naturallySupportedBiomeIds(biomeLookup, index);
      String normalizedForm = formFilter == null ? "" : SpeciesInfo.normalize(formFilter);
      String cacheKey = System.identityHashCode(index)
         + ":"
         + BiomeReplacementPolicy.cacheIdentity()
         + ":"
         + species.key()
         + ":form="
         + normalizedForm
         + ":habitat="
         + practicalHabitats
         + ":"
         + candidateBiomes.hashCode();
      List<String> cached = SPECIES_BIOME_CACHE.get(cacheKey);
      if (cached != null) {
         return cached;
      }

      List<SpawnEntry> speciesSpawns = index.spawnsForSpecies(species.key(), formFilter);
      if (speciesSpawns.isEmpty()) {
         return List.of();
      }

      LinkedHashSet<String> matching = new LinkedHashSet<>();

      for (String biomeId : candidateBiomes) {
         BiomeMatcher.create(biomeLookup, biomeId).ifPresent(biome -> {
            for (SpawnEntry entry : speciesSpawns) {
               if (entry.isBiomeRankable() && biome.satisfiesEntryBiome(entry) && HabitatPolicy.allows(biome, entry, practicalHabitats)) {
                  matching.add(biomeId);
                  break;
               }
            }
         });
      }

      List<String> sorted = new ArrayList<>(matching);
      sorted.sort(Comparator.comparing(BiomeCatalog::friendlyName, String.CASE_INSENSITIVE_ORDER));
      List<String> result = List.copyOf(sorted);
      SPECIES_BIOME_CACHE.put(cacheKey, result);
      return result;
   }

   public static String friendlyName(String biomeId) {
      if (biomeId != null && !biomeId.isBlank()) {
         try {
            Identifier id = Identifier.of(biomeId);
            String translationKey = Util.createTranslationKey("biome", id);
            if (I18n.hasTranslation(translationKey)) {
               return I18n.translate(translationKey);
            }
         } catch (Throwable error) {
         }

         String path = biomeId;
         int namespaceEnd = path.indexOf(':');
         if (namespaceEnd >= 0 && namespaceEnd + 1 < path.length()) {
            path = path.substring(namespaceEnd + 1);
         }

         String[] words = path.replace('-', '_').split("_");
         StringBuilder builder = new StringBuilder();

         for (String word : words) {
            if (!word.isBlank()) {
               if (!builder.isEmpty()) {
                  builder.append(' ');
               }

               builder.append(word.substring(0, 1).toUpperCase(Locale.ROOT));
               if (word.length() > 1) {
                  builder.append(word.substring(1));
               }
            }
         }

         return builder.isEmpty() ? biomeId : builder.toString();
      } else {
         return "Unknown biome";
      }
   }
}
