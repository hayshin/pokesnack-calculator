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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class StructureEstimateOptimizer {
   private static final List<String> BUCKETS = List.of("common", "uncommon", "rare", "ultrarare");
   private final DataIndex data;

   public StructureEstimateOptimizer(DataIndex data) {
      this.data = data;
   }

   public StructureEstimateOptimizer.Result optimize(BiomeLookup biomeLookup, String text, String value, boolean flag, boolean flag2, boolean value2, boolean flag3) {
      long startNanos = System.nanoTime();
      SpeciesInfo species = this.data.findSpecies(text);
      if (species == null) {
         return StructureEstimateOptimizer.Result.empty();
      }

      List<SpawnEntry> entries = this.data
         .spawnsForSpecies(species.key(), value)
         .stream()
         .filter(entry -> !"fishing".equals(entry.context))
         .filter(SpawnEntry::hasStructureConstraint)
         .filter(StructureSelectorPolicy::routeIsUsable)
         .toList();
      if (entries.isEmpty()) {
         return StructureEstimateOptimizer.Result.empty();
      }

      Set<SpawnEntry> entries2 = new HashSet<>(entries);
      List<List<Seasoning>> candidateRecipes = candidateRecipes(species, entries, flag, value2, flag3);
      if (candidateRecipes.isEmpty()) {
         return StructureEstimateOptimizer.Result.empty();
      }

      List<String> naturallySupportedBiomeIds = BiomeCatalog.naturallySupportedBiomeIds(biomeLookup, this.data);
      List<StructureEstimateOptimizer.Scenario> scenarios = new ArrayList<>();
      Map<String, List<SpawnEntry>> entriesByKey = new LinkedHashMap<>();

      for (SpawnEntry entry : this.data.spawns()) {
         if (!"fishing".equals(entry.context) && StructureSelectorPolicy.routeIsAvailable(entry)) {
            entriesByKey.computeIfAbsent(entry.context, item -> new ArrayList<>()).add(entry);
         }
      }

      for (String text2 : naturallySupportedBiomeIds) {
         BiomeMatcher biome = BiomeMatcher.create(biomeLookup, text2).orElse(null);
         if (biome != null) {
            for (SpawnEntry entry : entries) {
               if (biome.satisfiesEntryBiome(entry) && HabitatPolicy.allows(biome, entry, flag2)) {
                  SpawnEnvironmentProfile fromTarget = SpawnEnvironmentProfile.fromTarget(entry);
                  List<StructureEstimateOptimizer.PreparedSpawn> preparedSpawns = new ArrayList<>();

                  for (SpawnEntry entry2 : entriesByKey.getOrDefault(entry.context, List.of())) {
                     if (biome.satisfiesEntryBiome(entry2)
                        && fromTarget.isCompatible(entry2)
                        && (!entry2.hasStructureConstraint() || StructureSelectorPolicy.routesMayOverlap(entry, entry2))) {
                        int index = BUCKETS.indexOf(BucketOdds.normalizeBucket(entry2.bucket));
                        if (index >= 0) {
                           SpeciesInfo species2 = this.data.species().get(entry2.speciesKey);
                           if (species2 == null) {
                              species2 = this.data.findSpecies(entry2.speciesKey);
                           }

                           if (species2 != null) {
                              double amount = entry2.weight;

                              for (SpawnEntry.WeightMultiplier multiplier : entry2.weightMultipliers) {
                                 if (biome.satisfiesConditionsBiomeOnly(multiplier.conditions(), multiplier.antiConditions())) {
                                    boolean value3 = multiplier.conditions().stream().allMatch(fromTarget::definitelySatisfies);
                                    boolean flag4 = multiplier.antiConditions().stream().anyMatch(fromTarget::definitelySatisfies);
                                    if (value3 && !flag4) {
                                       amount *= multiplier.multiplier();
                                    }
                                 }
                              }

                              if (!(amount <= 0.0)) {
                                 preparedSpawns.add(
                                    new StructureEstimateOptimizer.PreparedSpawn(
                                       index, amount, entries2.contains(entry2), species2.resolveForSpawnString(entry2.pokemonExpression)
                                    )
                                 );
                              }
                           }
                        }
                     }
                  }

                  if (preparedSpawns.stream().anyMatch(StructureEstimateOptimizer.PreparedSpawn::target)) {
                     scenarios.add(new StructureEstimateOptimizer.Scenario(text2, List.copyOf(preparedSpawns)));
                  }
               }
            }
         }
      }

      if (scenarios.isEmpty()) {
         return StructureEstimateOptimizer.Result.empty();
      }

      StructureEstimateOptimizer.Candidate candidate = null;

      for (List<Seasoning> seasonings : candidateRecipes) {
         Map<String, Double> amountByKey = new LinkedHashMap<>();

         for (StructureEstimateOptimizer.Scenario scenario : scenarios) {
            double chanceFor = chanceFor(scenario.spawns(), seasonings);
            if (!(chanceFor <= 0.0)) {
               amountByKey.merge(scenario.biomeId(), chanceFor, Math::max);
            }
         }

         if (!amountByKey.isEmpty()) {
            List<Double> amounts = new ArrayList<>(amountByKey.values());
            amounts.sort(Double::compareTo);
            double amount = (Double)amounts.get(0);
            double amount2 = (Double)amounts.get(amounts.size() - 1);
            double median = median(amounts);
            StructureEstimateOptimizer.Candidate candidate2 = new StructureEstimateOptimizer.Candidate(seasonings, amount, median, amount2, amounts.size());
            if (candidate == null || better(candidate2, candidate, flag, flag3)) {
               candidate = candidate2;
            }
         }
      }

      if (candidate == null) {
         return StructureEstimateOptimizer.Result.empty();
      }

      long number = (System.nanoTime() - startNanos) / 1000000L;
      SessionDiagnostics.event(
         "structure-estimate-run",
         String.format(
            Locale.ROOT,
            "pokemon=%s routes=%d scenarios=%d biomes=%d recipes=%d low=%.4f%% typical=%.4f%% high=%.4f%% recipe=%s bite=%s noEnchantedApple=%s shiny=%s elapsedMs=%d",
            species.key(),
            entries.size(),
            scenarios.size(),
            candidate.biomeCount(),
            candidateRecipes.size(),
            candidate.low() * 100.0,
            candidate.typical() * 100.0,
            candidate.high() * 100.0,
            candidate.recipe().stream().map(Enum::name).collect(Collectors.joining(",")),
            flag,
            value2,
            flag3,
            number
         )
      );
      return new StructureEstimateOptimizer.Result(candidate.recipe(), candidate.low(), candidate.typical(), candidate.high(), candidate.biomeCount(), entries.size(), candidateRecipes.size());
   }

   private static double chanceFor(List<StructureEstimateOptimizer.PreparedSpawn> preparedSpawns, List<Seasoning> seasonings) {
      int total = seasonings.stream().mapToInt(item -> item.rarityTierBoost).sum();
      Seasoning seasoning = seasonings.stream().filter(item -> item.kind == Seasoning.Kind.EV_FILTER).findFirst().orElse(null);
      Seasoning value = seasonings.stream().filter(item -> item.kind == Seasoning.Kind.TYPE).findFirst().orElse(null);
      List<Seasoning> seasonings2 = seasonings.stream().filter(item -> item.kind == Seasoning.Kind.EGG_GROUP).toList();
      double[] amounts = new double[BUCKETS.size()];
      double[] amounts2 = new double[BUCKETS.size()];

      for (StructureEstimateOptimizer.PreparedSpawn preparedSpawn : preparedSpawns) {
         double weight2 = preparedSpawn.weight();
         if (seasoning != null && !seasoning.matches(preparedSpawn.traits())) {
            weight2 = 0.0;
         }

         if (weight2 > 0.0 && value != null && value.matches(preparedSpawn.traits())) {
            weight2 *= 10.0;
         }

         if (weight2 > 0.0 && seasonings2.stream().anyMatch(item -> item.matches(preparedSpawn.traits()))) {
            weight2 *= 10.0;
         }

         if (!(weight2 <= 0.0)) {
            amounts[preparedSpawn.bucketIndex()] += weight2;
            if (preparedSpawn.target()) {
               amounts2[preparedSpawn.bucketIndex()] += weight2;
            }
         }
      }

      double amount = 0.0;

      for (int i = 0; i < BUCKETS.size(); i++) {
         if (amounts[i] > 0.0) {
            amount += BucketOdds.oddsFor(BUCKETS.get(i), total);
         }
      }

      if (amount <= 0.0) {
         return 0.0;
      }

      double amount2 = 0.0;

      for (int i = 0; i < BUCKETS.size(); i++) {
         if (!(amounts[i] <= 0.0) && !(amounts2[i] <= 0.0)) {
            amount2 += BucketOdds.oddsFor(BUCKETS.get(i), total) / amount * amounts2[i] / amounts[i];
         }
      }

      return amount2;
   }

   private static List<List<Seasoning>> candidateRecipes(SpeciesInfo species, List<SpawnEntry> entries, boolean flag, boolean value, boolean flag2) {
      List<SpeciesInfo.ResolvedTraits> traitses = entries.stream().map(entry -> species.resolveForSpawnString(entry.pokemonExpression)).distinct().toList();
      List<Seasoning> seasonings = new ArrayList<>();

      for (Seasoning seasoning : Seasoning.values()) {
         if (seasoning != Seasoning.NONE && (!value || seasoning != Seasoning.ENCHANTED_GOLDEN_APPLE)) {
            boolean value2 = traitses.stream().anyMatch(seasoning::matches);
            boolean flag3 = value2 || seasoning.kind == Seasoning.Kind.RARITY || seasoning == Seasoning.APPLE || flag2 && seasoning.shinyBoost() > 0;
            if (flag3) {
               seasonings.add(seasoning);
            }
         }
      }

      Map<String, List<Seasoning>> seasoningsByKey = new LinkedHashMap<>();

      for (int i = 0; i < seasonings.size(); i++) {
         for (int j = i; j < seasonings.size(); j++) {
            for (int k = j; k < seasonings.size(); k++) {
               List<Seasoning> seasonings2 = List.of(seasonings.get(i), seasonings.get(j), seasonings.get(k));
               if (usefulCategoryCounts(seasonings2)
                  && (!flag || !seasonings2.stream().noneMatch(Seasoning::reducesBiteTime))
                  && !seasonings2.stream().noneMatch(seasoning -> traitses.stream().anyMatch(seasoning::matches))) {
                  List<Seasoning> normalizeRecipe = normalizeRecipe(seasonings2);
                  seasoningsByKey.putIfAbsent(recipeKey(normalizeRecipe), normalizeRecipe);
               }
            }
         }
      }

      return List.copyOf(seasoningsByKey.values());
   }

   private static boolean usefulCategoryCounts(List<Seasoning> seasonings) {
      long count = seasonings.stream().filter(seasoning -> seasoning.kind == Seasoning.Kind.EV_FILTER).count();
      long number = seasonings.stream().filter(seasoning -> seasoning.kind == Seasoning.Kind.TYPE).count();
      long value = seasonings.stream().filter(seasoning -> seasoning.kind == Seasoning.Kind.EGG_GROUP).count();
      long count2 = seasonings.stream().filter(seasoning -> seasoning.kind == Seasoning.Kind.BITE_TIME).count();
      return count <= 1L && number <= 1L && value <= 1L && count2 <= 1L;
   }

   private static List<Seasoning> normalizeRecipe(List<Seasoning> seasonings) {
      List<Seasoning> value = new ArrayList<>(seasonings);
      value.sort(Comparator.comparingInt(StructureEstimateOptimizer::sortRank).thenComparing(Enum::name));
      return List.copyOf(value);
   }

   private static int sortRank(Seasoning seasoning) {
      return switch (seasoning.kind) {
         case EV_FILTER -> 0;
         case TYPE -> 1;
         case EGG_GROUP -> 2;
         case RARITY -> 3;
         case SHINY -> 4;
         case BITE_TIME -> 5;
         default -> 6;
      };
   }

   private static boolean better(StructureEstimateOptimizer.Candidate candidate, StructureEstimateOptimizer.Candidate value, boolean flag, boolean flag2) {
      if (flag2) {
         int number2 = Integer.compare(Seasoning.totalShinyMultiplier(candidate.recipe()), Seasoning.totalShinyMultiplier(value.recipe()));
         if (number2 != 0) {
            return number2 > 0;
         }
      }

      int comparison = Double.compare(candidate.typical(), value.typical());
      if (comparison != 0) {
         return comparison > 0;
      }

      int number = Double.compare(candidate.low(), value.low());
      if (number != 0) {
         return number > 0;
      }

      int comparison2 = Double.compare(Seasoning.expectedBiteTimeReduction(candidate.recipe()), Seasoning.expectedBiteTimeReduction(value.recipe()));
      return comparison2 != 0 && flag ? comparison2 > 0 : recipeKey(candidate.recipe()).compareTo(recipeKey(value.recipe())) < 0;
   }

   private static double median(List<Double> amounts) {
      int number = amounts.size() / 2;
      return amounts.size() % 2 == 1 ? (Double)amounts.get(number) : ((Double)amounts.get(number - 1) + (Double)amounts.get(number)) / 2.0;
   }

   private static String recipeKey(List<Seasoning> seasonings) {
      return seasonings.stream().map(Enum::name).sorted().reduce((item, item2) -> item + "+" + item2).orElse("");
   }

   private record Candidate(List<Seasoning> recipe, double low, double typical, double high, int biomeCount) {
   }

   private record PreparedSpawn(int bucketIndex, double weight, boolean target, SpeciesInfo.ResolvedTraits traits) {
   }

   public record Result(List<Seasoning> recipe, double lowChance, double typicalChance, double highChance, int biomeCount, int routeCount, int recipeCount) {
      public Result {
         recipe = recipe == null ? List.of() : List.copyOf(recipe);
      }

      public boolean available() {
         return this.recipe.size() == 3 && this.typicalChance > 0.0;
      }

      private static StructureEstimateOptimizer.Result empty() {
         return new StructureEstimateOptimizer.Result(List.of(), 0.0, 0.0, 0.0, 0, 0, 0);
      }
   }

   private record Scenario(String biomeId, List<StructureEstimateOptimizer.PreparedSpawn> spawns) {
   }
}
