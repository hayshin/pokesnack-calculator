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

   public static void clearCache() {
      SPECIES_BIOME_CACHE.clear();
      NATURAL_BIOME_CACHE.clear();
   }

   public static List<String> allBiomeIds(BiomeLookup biomeLookup) {
      BiomeReplacementPolicy.refreshForCurrentConnection();
      return biomeLookup.ids()
         .stream()
         .map(Object::toString)
         .filter(text -> !BiomeReplacementPolicy.isReplacedSource(biomeLookup, text))
         .sorted(String.CASE_INSENSITIVE_ORDER)
         .toList();
   }

   public static List<String> naturallySupportedBiomeIds(BiomeLookup biomeLookup, DataIndex index) {
      List<String> allBiomeIds = allBiomeIds(biomeLookup);
      int size = biomeLookup.ids().size();
      int max = Math.max(0, size - allBiomeIds.size());
      String cacheIdentity = BiomeReplacementPolicy.cacheIdentity();
      String text = System.identityHashCode(index) + ":" + cacheIdentity + ":" + allBiomeIds.hashCode();
      List<String> texts = NATURAL_BIOME_CACHE.get(text);
      if (texts != null) {
         return texts;
      }

      List<SpawnEntry> entries = index.spawns().stream().filter(SpawnEntry::isBiomeRankable).toList();
      List<String> value = new ArrayList<>();
      List<String> texts2 = new ArrayList<>();

      for (String text2 : allBiomeIds) {
         boolean specialSpawnBiome = isSpecialSpawnBiome(text2);
         boolean flag = BiomeMatcher.create(biomeLookup, text2)
            .map(biome -> entries.stream().anyMatch(entry -> biome.satisfiesEntryBiome(entry) && (!specialSpawnBiome || entry.explicitlyTargetsBiome(text2))))
            .orElse(false);
         (flag ? value : texts2).add(text2);
      }

      List<String> value2 = List.copyOf(value);
      NATURAL_BIOME_CACHE.put(text, value2);
      SessionDiagnostics.event(
         "biome-coverage",
         "registry="
            + size
            + " accessible="
            + allBiomeIds.size()
            + " replaced="
            + max
            + " supported="
            + value2.size()
            + " noNaturalRoutes="
            + texts2.size()
            + " ids="
            + String.join(",", texts2)
      );
      SessionDiagnostics.event(
         "biome-labels", "count=" + value2.size() + " ids=" + value2.stream().map(item -> item + "=" + friendlyName(item)).collect(Collectors.joining("|"))
      );
      return value2;
   }

   private static boolean isSpecialSpawnBiome(String text) {
      String value = text == null ? "" : text.toLowerCase(Locale.ROOT);
      return value.contains("ultrabeast") || value.contains("ultra_void");
   }

   public static List<String> possibleBiomesForSpecies(BiomeLookup biomeLookup, DataIndex index, SpeciesInfo species) {
      return possibleBiomesForSpecies(biomeLookup, index, species, null, true);
   }

   public static List<String> possibleBiomesForSpecies(BiomeLookup biomeLookup, DataIndex index, SpeciesInfo species, String text) {
      return possibleBiomesForSpecies(biomeLookup, index, species, text, true);
   }

   public static List<String> possibleBiomesForSpecies(BiomeLookup biomeLookup, DataIndex index, SpeciesInfo species, String text, boolean flag) {
      if (species == null) {
         return allBiomeIds(biomeLookup);
      }

      List<String> naturallySupportedBiomeIds = naturallySupportedBiomeIds(biomeLookup, index);
      String value = text == null ? "" : SpeciesInfo.normalize(text);
      String text2 = System.identityHashCode(index)
         + ":"
         + BiomeReplacementPolicy.cacheIdentity()
         + ":"
         + species.key()
         + ":form="
         + value
         + ":habitat="
         + flag
         + ":"
         + naturallySupportedBiomeIds.hashCode();
      List<String> texts = SPECIES_BIOME_CACHE.get(text2);
      if (texts != null) {
         return texts;
      }

      List<SpawnEntry> spawnsForSpecies = index.spawnsForSpecies(species.key(), text);
      if (spawnsForSpecies.isEmpty()) {
         return List.of();
      }

      LinkedHashSet<String> texts2 = new LinkedHashSet<>();

      for (String text3 : naturallySupportedBiomeIds) {
         BiomeMatcher.create(biomeLookup, text3).ifPresent(item -> {
            for (SpawnEntry entry : spawnsForSpecies) {
               if (entry.isBiomeRankable() && item.satisfiesEntryBiome(entry) && HabitatPolicy.allows(item, entry, flag)) {
                  texts2.add(text3);
                  break;
               }
            }
         });
      }

      List<String> value2 = new ArrayList<>(texts2);
      value2.sort(Comparator.comparing(BiomeCatalog::friendlyName, String.CASE_INSENSITIVE_ORDER));
      List<String> texts3 = List.copyOf(value2);
      SPECIES_BIOME_CACHE.put(text2, texts3);
      return texts3;
   }

   public static String friendlyName(String text) {
      if (text != null && !text.isBlank()) {
         try {
            Identifier id = Identifier.of(text);
            String translationKey = Util.createTranslationKey("biome", id);
            if (I18n.hasTranslation(translationKey)) {
               return I18n.translate(translationKey);
            }
         } catch (Throwable error) {
         }

         String value = text;
         int index = value.indexOf(58);
         if (index >= 0 && index + 1 < value.length()) {
            value = value.substring(index + 1);
         }

         String[] parts = value.replace('-', '_').split("_");
         StringBuilder builder = new StringBuilder();

         for (String text2 : parts) {
            if (!text2.isBlank()) {
               if (!builder.isEmpty()) {
                  builder.append(' ');
               }

               builder.append(text2.substring(0, 1).toUpperCase(Locale.ROOT));
               if (text2.length() > 1) {
                  builder.append(text2.substring(1));
               }
            }
         }

         return (String)(builder.isEmpty() ? text : builder.toString());
      } else {
         return "Unknown biome";
      }
   }
}
