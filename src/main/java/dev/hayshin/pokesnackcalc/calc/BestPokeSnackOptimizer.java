package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class BestPokeSnackOptimizer {
   private static final List<String> BUCKETS = List.of("common", "uncommon", "rare", "ultrarare");
   private static final Map<String, BestPokeSnackOptimizer.OptimizationResult> CACHE = new ConcurrentHashMap<>();
   private static volatile DataIndex preparedData;
   private static volatile BestPokeSnackOptimizer.PreparedSpawnIndex preparedIndex;
   private final DataIndex data;

   public BestPokeSnackOptimizer(DataIndex data) {
      this.data = data;
   }

   public static void clearCache() {
      CACHE.clear();
   }

   public static synchronized void clearPreparedIndex() {
      preparedData = null;
      preparedIndex = null;
   }

   public BestPokeSnackOptimizer.OptimizationResult optimizeAllBiomes(BiomeLookup biomeLookup, String text, int number) {
      return this.optimizeAllBiomes(biomeLookup, text, null, number, false, true);
   }

   public BestPokeSnackOptimizer.OptimizationResult optimizeAllBiomes(BiomeLookup biomeLookup, String text, int number, boolean flag) {
      return this.optimizeAllBiomes(biomeLookup, text, null, number, flag, true);
   }

   public BestPokeSnackOptimizer.OptimizationResult optimizeAllBiomes(BiomeLookup biomeLookup, String text, String value, int number, boolean flag) {
      return this.optimizeAllBiomes(biomeLookup, text, value, number, flag, true);
   }

   public BestPokeSnackOptimizer.OptimizationResult optimizeAllBiomes(BiomeLookup biomeLookup, String text, String value, int number, boolean flag, boolean flag2) {
      return this.optimizeAllBiomes(biomeLookup, text, value, number, flag, flag2, false, false);
   }

   public BestPokeSnackOptimizer.OptimizationResult optimizeAllBiomes(
      BiomeLookup biomeLookup, String text, String value, int number, boolean flag, boolean flag2, boolean value2, boolean flag3
   ) {
      long startNanos = System.nanoTime();
      SpeciesInfo species = this.data.findSpecies(text);
      if (species == null) {
         return new BestPokeSnackOptimizer.OptimizationResult(null, List.of(), 0, 0);
      }

      List<String> possibleBiomesForSpecies = BiomeCatalog.possibleBiomesForSpecies(biomeLookup, this.data, species, value, flag2);
      if (possibleBiomesForSpecies.isEmpty()) {
         return new BestPokeSnackOptimizer.OptimizationResult(species, List.of(), 0, 0);
      }

      String text2 = value == null ? "" : SpeciesInfo.normalize(value);
      String text3 = System.identityHashCode(this.data)
         + ":"
         + BiomeReplacementPolicy.cacheIdentity()
         + ":"
         + species.key()
         + ":form="
         + text2
         + ":"
         + possibleBiomesForSpecies.hashCode()
         + ":"
         + number
         + ":bite="
         + flag
         + ":habitat="
         + flag2
         + ":noEnchantedApple="
         + value2
         + ":shiny="
         + flag3;
      BestPokeSnackOptimizer.OptimizationResult optimization = CACHE.get(text3);
      if (optimization != null) {
         SessionDiagnostics.event("optimizer-cache-hit", "pokemon=" + species.key() + " biomes=" + possibleBiomesForSpecies.size());
         return optimization;
      }

      List<List<Seasoning>> candidateRecipes = this.candidateRecipes(species, value, flag, value2, flag3);
      Map<String, BestPokeSnackOptimizer.GlobalCombinationResult> combinationByKey = new LinkedHashMap<>();
      int number2 = 0;
      Set<SpawnEntry> entries = new HashSet<>(this.data.spawnsForSpecies(species.key(), value).stream().filter(SpawnEntry::isBiomeRankable).toList());
      List<BestPokeSnackOptimizer.PreparedRouteBase> prepareRouteBases = this.prepareRouteBases(entries);

      for (String value3 : possibleBiomesForSpecies) {
         Optional<BiomeMatcher> optionalBiome = BiomeMatcher.create(biomeLookup, value3);
         if (!optionalBiome.isEmpty()) {
            BiomeMatcher biome = (BiomeMatcher)optionalBiome.get();
            List<BestPokeSnackOptimizer.PreparedRoute> routes = new ArrayList<>(prepareRouteBases.size());

            for (BestPokeSnackOptimizer.PreparedRouteBase routeBase : prepareRouteBases) {
               BestPokeSnackOptimizer.PreparedRoute prepareRouteForBiome = this.prepareRouteForBiome(biome, routeBase, species, entries, flag2);
               if (prepareRouteForBiome != null) {
                  routes.add(prepareRouteForBiome);
               }
            }

            number2 += routes.size();
            if (!routes.isEmpty()) {
               BestPokeSnackOptimizer.GlobalCombinationResult combination = null;

               for (List<Seasoning> seasonings2 : candidateRecipes) {
                  double amount = 0.0;
                  BestPokeSnackOptimizer.PreparedRoute route = null;

                  for (BestPokeSnackOptimizer.PreparedRoute route2 : routes) {
                     double chanceFor = route2.chanceFor(seasonings2);
                     if (!(chanceFor <= 0.0)
                        && (route == null || (flag2 && route2.habitatRank != route.habitatRank ? route2.habitatRank <= route.habitatRank : chanceFor > amount))) {
                        amount = chanceFor;
                        route = route2;
                     }
                  }

                  if (route != null && !(amount <= 0.0)) {
                     BestPokeSnackOptimizer.GlobalCombinationResult combination2 = new BestPokeSnackOptimizer.GlobalCombinationResult(
                        seasonings2, amount, value3, route.profile.summary(), route.habitatRank
                     );
                     if (combination == null || betterRecipeInSameBiome(combination2, combination, flag, flag2, flag3)) {
                        combination = combination2;
                     }
                  }
               }

               if (combination != null) {
                  combinationByKey.put(value3, combination);
               }
            }
         }
      }

      Comparator<BestPokeSnackOptimizer.GlobalCombinationResult> comparator = flag2
         ? Comparator.comparingInt(BestPokeSnackOptimizer.GlobalCombinationResult::habitatRank)
         : (item, item2) -> 0;
      if (flag3) {
         comparator = comparator.thenComparing(
            Comparator.<BestPokeSnackOptimizer.GlobalCombinationResult>comparingInt(item -> Seasoning.totalShinyMultiplier(item.seasonings())).reversed()
         );
      }

      comparator = comparator.thenComparing(Comparator.comparingDouble(BestPokeSnackOptimizer.GlobalCombinationResult::chance).reversed());
      if (flag) {
         comparator = comparator.thenComparing(
            Comparator.<BestPokeSnackOptimizer.GlobalCombinationResult>comparingDouble(item -> Seasoning.expectedBiteTimeReduction(item.seasonings()))
               .reversed()
         );
      }

      comparator = comparator.thenComparing(BestPokeSnackOptimizer.GlobalCombinationResult::biomeId).thenComparing(item -> recipeKey(item.seasonings()));
      List<BestPokeSnackOptimizer.GlobalCombinationResult> combinations2 = combinationByKey.values().stream().sorted(comparator).limit(number).toList();
      BestPokeSnackOptimizer.OptimizationResult optimization2 = new BestPokeSnackOptimizer.OptimizationResult(species, combinations2, possibleBiomesForSpecies.size(), number2);
      CACHE.put(text3, optimization2);
      long number3 = (System.nanoTime() - startNanos) / 1000000L;
      SessionDiagnostics.event(
         "optimizer-run",
         "pokemon="
            + species.key()
            + " biomes="
            + possibleBiomesForSpecies.size()
            + " targetRoutes="
            + prepareRouteBases.size()
            + " preparedRoutes="
            + number2
            + " recipes="
            + candidateRecipes.size()
            + " habitat="
            + (flag2 ? "practical" : "raw")
            + " noEnchantedApple="
            + value2
            + " shiny="
            + flag3
            + " elapsedMs="
            + number3
      );
      return optimization2;
   }

   private static boolean betterRecipeInSameBiome(
      BestPokeSnackOptimizer.GlobalCombinationResult combination, BestPokeSnackOptimizer.GlobalCombinationResult value, boolean flag, boolean flag2, boolean value2
   ) {
      if (flag2 && combination.habitatRank() != value.habitatRank()) {
         return combination.habitatRank() < value.habitatRank();
      }

      if (value2) {
         int comparison2 = Integer.compare(Seasoning.totalShinyMultiplier(combination.seasonings()), Seasoning.totalShinyMultiplier(value.seasonings()));
         if (comparison2 != 0) {
            return comparison2 > 0;
         }
      }

      int comparison = Double.compare(combination.chance(), value.chance());
      if (comparison != 0) {
         return comparison > 0;
      }

      int number;
      return flag
            && (number = Double.compare(Seasoning.expectedBiteTimeReduction(combination.seasonings()), Seasoning.expectedBiteTimeReduction(value.seasonings()))) != 0
         ? number > 0
         : recipeKey(combination.seasonings()).compareTo(recipeKey(value.seasonings())) < 0;
   }

   private List<List<Seasoning>> candidateRecipes(SpeciesInfo species, String text, boolean flag, boolean value, boolean flag2) {
      String text2 = this.data.spawnsForSpecies(species.key(), text).stream().map(item -> item.pokemonExpression).findFirst().orElse(species.key());
      SpeciesInfo.ResolvedTraits forSpawnString = species.resolveForSpawnString(text2);
      List<Seasoning> seasonings2 = new ArrayList<>();
      seasonings2.add(Seasoning.NONE);

      for (Seasoning seasoning : Seasoning.values()) {
         if (seasoning != Seasoning.NONE && (!value || seasoning != Seasoning.ENCHANTED_GOLDEN_APPLE)) {
            boolean matched = seasoning.matches(forSpawnString);
            boolean value2 = seasoning.kind == Seasoning.Kind.RARITY || matched || flag && seasoning.kind == Seasoning.Kind.BITE_TIME || flag2 && seasoning.shinyBoost() > 0;
            if (value2) {
               seasonings2.add(seasoning);
            }
         }
      }

      Map<String, List<Seasoning>> seasoningsByKey = new LinkedHashMap<>();

      for (int i = 0; i < seasonings2.size(); i++) {
         for (int j = i; j < seasonings2.size(); j++) {
            for (int k = j; k < seasonings2.size(); k++) {
               List<Seasoning> value2 = List.of(seasonings2.get(i), seasonings2.get(j), seasonings2.get(k));
               if (usefulCategoryCounts(value2)
                  && (!flag || !value2.stream().noneMatch(Seasoning::reducesBiteTime))
                  && (!flag2 || !value2.stream().noneMatch(seasoning -> seasoning.matches(forSpawnString)))) {
                  seasoningsByKey.putIfAbsent(recipeKey(value2), normalizeRecipe(value2));
               }
            }
         }
      }

      return List.copyOf(seasoningsByKey.values());
   }

   private static boolean usefulCategoryCounts(List<Seasoning> value) {
      int number = 0;
      int number2 = 0;
      int value2 = 0;
      int number3 = 0;

      for (Seasoning seasoning : value) {
         if (seasoning.kind == Seasoning.Kind.TYPE) {
            number++;
         } else if (seasoning.kind == Seasoning.Kind.EGG_GROUP) {
            number2++;
         } else if (seasoning.kind == Seasoning.Kind.EV_FILTER) {
            value2++;
         } else if (seasoning.kind == Seasoning.Kind.BITE_TIME) {
            number3++;
         }
      }

      return number <= 1 && number2 <= 1 && value2 <= 1 && number3 <= 1;
   }

   private static List<Seasoning> normalizeRecipe(List<Seasoning> value) {
      List<Seasoning> seasonings2 = new ArrayList<>(value);
      seasonings2.sort(Comparator.comparingInt(BestPokeSnackOptimizer::sortRank).thenComparing(Enum::name));
      return List.copyOf(seasonings2);
   }

   private static int sortRank(Seasoning seasoning) {
      return switch (seasoning.kind) {
         case EV_FILTER -> 0;
         case TYPE -> 1;
         case EGG_GROUP -> 2;
         case RARITY -> 3;
         case BITE_TIME -> 4;
         case NONE -> 6;
         default -> 5;
      };
   }

   private BestPokeSnackOptimizer.PreparedSpawnIndex preparedSpawnIndex() {
      BestPokeSnackOptimizer.PreparedSpawnIndex preparedSpawnIndex = preparedIndex;
      if (preparedSpawnIndex != null && preparedData == this.data) {
         return preparedSpawnIndex;
      }

      Class<BestPokeSnackOptimizer> type = BestPokeSnackOptimizer.class;
      synchronized (BestPokeSnackOptimizer.class) {
         preparedSpawnIndex = preparedIndex;
         if (preparedSpawnIndex != null && preparedData == this.data) {
            return preparedSpawnIndex;
         }

         long startNanos = System.nanoTime();
         Map<String, List<BestPokeSnackOptimizer.PreparedStaticSpawn>> preparedStaticSpawnsByKey = new LinkedHashMap<>();
         int number = 0;

         for (SpawnEntry entry2 : this.data.spawns()) {
            int value2;
            if (!"fishing".equals(entry2.context) && !entry2.hasStructureConstraint() && (value2 = BUCKETS.indexOf(BucketOdds.normalizeBucket(entry2.bucket))) >= 0) {
               SpeciesInfo species = this.data.species().get(entry2.speciesKey);
               if (species == null) {
                  species = this.data.findSpecies(entry2.speciesKey);
               }

               if (species != null) {
                  BestPokeSnackOptimizer.PreparedStaticSpawn preparedStaticSpawn = new BestPokeSnackOptimizer.PreparedStaticSpawn(
                     entry2, value2, species.key(), species.resolveForSpawnString(entry2.pokemonExpression)
                  );
                  preparedStaticSpawnsByKey.computeIfAbsent(contextKey(entry2.context), item -> new ArrayList<>()).add(preparedStaticSpawn);
                  number++;
               }
            }
         }

         Map<String, List<BestPokeSnackOptimizer.PreparedStaticSpawn>> value = new LinkedHashMap<>();
         preparedStaticSpawnsByKey.forEach((item, item2) -> value.put(item, List.copyOf(item2)));
         preparedSpawnIndex = new BestPokeSnackOptimizer.PreparedSpawnIndex(Map.copyOf(value), number);
         preparedData = this.data;
         preparedIndex = preparedSpawnIndex;
         long number2 = (System.nanoTime() - startNanos) / 1000000L;
         SessionDiagnostics.event("optimizer-spawn-index", "rows=" + number + " contexts=" + value.size() + " elapsedMs=" + number2);
         return preparedSpawnIndex;
      }
   }

   private List<BestPokeSnackOptimizer.PreparedRouteBase> prepareRouteBases(Set<SpawnEntry> entries) {
      if (entries.isEmpty()) {
         return List.of();
      }

      BestPokeSnackOptimizer.PreparedSpawnIndex preparedSpawnIndex = this.preparedSpawnIndex();
      List<BestPokeSnackOptimizer.PreparedRouteBase> routeBases = new ArrayList<>();

      for (SpawnEntry value : entries) {
         if (!"fishing".equals(value.context)) {
            SpawnEnvironmentProfile fromTarget = SpawnEnvironmentProfile.fromTarget(value);
         List<BestPokeSnackOptimizer.PreparedStaticSpawn> preparedStaticSpawns = preparedSpawnIndex.byContext.getOrDefault(contextKey(fromTarget.context), List.of());
         List<BestPokeSnackOptimizer.PreparedStaticSpawn> preparedStaticSpawns2 = new ArrayList<>();

            for (BestPokeSnackOptimizer.PreparedStaticSpawn preparedStaticSpawn : preparedStaticSpawns) {
               if (fromTarget.isCompatible(preparedStaticSpawn.entry)) {
                  preparedStaticSpawns2.add(preparedStaticSpawn);
               }
            }

            if (!preparedStaticSpawns2.isEmpty()) {
               routeBases.add(new BestPokeSnackOptimizer.PreparedRouteBase(fromTarget, List.copyOf(preparedStaticSpawns2)));
            }
         }
      }

      return routeBases;
   }

   private BestPokeSnackOptimizer.PreparedRoute prepareRouteForBiome(
      BiomeMatcher biome, BestPokeSnackOptimizer.PreparedRouteBase routeBase, SpeciesInfo species, Set<SpawnEntry> entries, boolean flag
   ) {
      if (biome.satisfiesEntryBiome(routeBase.profile.targetEntry) && HabitatPolicy.allows(biome, routeBase.profile.targetEntry, flag)) {
         List<BestPokeSnackOptimizer.PreparedSpawn> preparedSpawns = new ArrayList<>();

         for (BestPokeSnackOptimizer.PreparedStaticSpawn preparedStaticSpawn : routeBase.compatible) {
            SpawnEntry value = preparedStaticSpawn.entry;
            if (biome.satisfiesEntryBiome(value)) {
               double weight = value.weight;

               for (SpawnEntry.WeightMultiplier multiplier : value.weightMultipliers) {
                  if (biome.satisfiesConditionsBiomeOnly(multiplier.conditions(), multiplier.antiConditions())) {
                     boolean flag2 = multiplier.conditions().stream().allMatch(routeBase.profile::definitelySatisfies);
                     boolean value2 = multiplier.antiConditions().stream().anyMatch(routeBase.profile::definitelySatisfies);
                     if (flag2 && !value2) {
                        weight *= multiplier.multiplier();
                     }
                  }
               }

               if (!(weight <= 0.0)) {
                  preparedSpawns.add(
                     new BestPokeSnackOptimizer.PreparedSpawn(preparedStaticSpawn.bucketIndex, weight, preparedStaticSpawn.speciesKey.equals(species.key()) && entries.contains(value), preparedStaticSpawn.traits)
                  );
               }
            }
         }

         return preparedSpawns.isEmpty() ? null : new BestPokeSnackOptimizer.PreparedRoute(routeBase.profile, preparedSpawns, HabitatPolicy.rank(biome, routeBase.profile.targetEntry));
      } else {
         return null;
      }
   }

   private static String contextKey(String text) {
      return text == null ? "<null>" : text;
   }

   private static String recipeKey(List<Seasoning> value) {
      return value.stream().map(Enum::name).sorted().reduce((item, item2) -> item + "+" + item2).orElse("");
   }

   public record GlobalCombinationResult(List<Seasoning> seasonings, double chance, String biomeId, String routeSummary, int habitatRank) {
   }

   public record OptimizationResult(
      SpeciesInfo target, List<BestPokeSnackOptimizer.GlobalCombinationResult> combinations, int biomeCount, int preparedRouteCount
   ) {
   }

   private static final class PreparedRoute {
      final SpawnEnvironmentProfile profile;
      final List<BestPokeSnackOptimizer.PreparedSpawn> spawns;
      final int habitatRank;

      PreparedRoute(SpawnEnvironmentProfile profile, List<BestPokeSnackOptimizer.PreparedSpawn> preparedSpawns, int habitatRank) {
         this.profile = profile;
         this.spawns = List.copyOf(preparedSpawns);
         this.habitatRank = habitatRank;
      }

      double chanceFor(List<Seasoning> value) {
         int number = 0;
         Seasoning seasoning = null;
         Seasoning seasoning2 = null;
         Seasoning value2 = null;

         for (Seasoning seasoning3 : value) {
            number += seasoning3.rarityTierBoost;
            if (seasoning == null && seasoning3.kind == Seasoning.Kind.EV_FILTER) {
               seasoning = seasoning3;
            }

            if (seasoning2 == null && seasoning3.kind == Seasoning.Kind.TYPE) {
               seasoning2 = seasoning3;
            }

            if (value2 == null && seasoning3.kind == Seasoning.Kind.EGG_GROUP) {
               value2 = seasoning3;
            }
         }

         double[] amounts = new double[BestPokeSnackOptimizer.BUCKETS.size()];
         double[] amounts2 = new double[BestPokeSnackOptimizer.BUCKETS.size()];

         for (BestPokeSnackOptimizer.PreparedSpawn preparedSpawn : this.spawns) {
            double baseWeight2 = preparedSpawn.baseWeight;
            if (seasoning == null || seasoning.matches(preparedSpawn.traits)) {
               if (seasoning2 != null && seasoning2.matches(preparedSpawn.traits)) {
                  baseWeight2 *= 10.0;
               }

               if (value2 != null && value2.matches(preparedSpawn.traits)) {
                  baseWeight2 *= 10.0;
               }

               if (!(baseWeight2 <= 0.0)) {
                  int bucketIndex2 = preparedSpawn.bucketIndex;
                  amounts[bucketIndex2] += baseWeight2;
                  if (preparedSpawn.target) {
                     int number2 = preparedSpawn.bucketIndex;
                     amounts2[number2] += baseWeight2;
                  }
               }
            }
         }

         double amount = 0.0;

         for (int i = 0; i < BestPokeSnackOptimizer.BUCKETS.size(); i++) {
            if (amounts[i] > 0.0) {
               amount += BucketOdds.oddsFor(BestPokeSnackOptimizer.BUCKETS.get(i), number);
            }
         }

         if (amount <= 0.0) {
            return 0.0;
         }

         double amount2 = 0.0;

         for (int i = 0; i < BestPokeSnackOptimizer.BUCKETS.size(); i++) {
            if (!(amounts[i] <= 0.0) && !(amounts2[i] <= 0.0)) {
               double amount3 = BucketOdds.oddsFor(BestPokeSnackOptimizer.BUCKETS.get(i), number) / amount;
               amount2 += amount3 * (amounts2[i] / amounts[i]);
            }
         }

         return amount2;
      }
   }

   private record PreparedRouteBase(SpawnEnvironmentProfile profile, List<BestPokeSnackOptimizer.PreparedStaticSpawn> compatible) {
   }

   private record PreparedSpawn(int bucketIndex, double baseWeight, boolean target, SpeciesInfo.ResolvedTraits traits) {
   }

   private record PreparedSpawnIndex(Map<String, List<BestPokeSnackOptimizer.PreparedStaticSpawn>> byContext, int rows) {
   }

   private record PreparedStaticSpawn(SpawnEntry entry, int bucketIndex, String speciesKey, SpeciesInfo.ResolvedTraits traits) {
   }
}
