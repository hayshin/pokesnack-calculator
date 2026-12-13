package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Best snack for a target that only spawns inside structures. The biome under a structure isn't known, so every
 * biome the structure route allows is tried and the result is a range: the worst, median and best biome.
 */
public final class StructureEstimateOptimizer {
   private final DataIndex data;

   public StructureEstimateOptimizer(DataIndex data) {
      this.data = data;
   }

   public Result optimize(BiomeLookup biomeLookup, String pokemonQuery, String spawnFilter, RecipeCandidates.Options options) {
      long startNanos = System.nanoTime();
      SpeciesInfo target = this.data.findSpecies(pokemonQuery);
      if (target == null) {
         return Result.empty();
      }

      List<SpawnEntry> structureRoutes = this.data.spawnsForSpecies(target.key(), spawnFilter)
         .stream()
         .filter(entry -> !entry.isFishingRoute())
         .filter(SpawnEntry::hasStructureConstraint)
         .filter(StructureSelectorPolicy::routeIsUsable)
         .toList();
      if (structureRoutes.isEmpty()) {
         return Result.empty();
      }

      Set<SpeciesInfo.ResolvedTraits> traits = new LinkedHashSet<>();
      structureRoutes.forEach(route -> traits.add(target.resolveForSpawnString(route.pokemonExpression)));
      List<SnackRecipe> recipes = RecipeCandidates.forTraits(traits, options).stream().map(SnackRecipe::of).toList();
      List<Scenario> scenarios = this.scenarios(biomeLookup, structureRoutes, options.practicalHabitats());
      if (recipes.isEmpty() || scenarios.isEmpty()) {
         return Result.empty();
      }

      Candidate best = null;
      for (SnackRecipe recipe : recipes) {
         Map<String, Double> bestChanceByBiome = new LinkedHashMap<>();
         for (Scenario scenario : scenarios) {
            double chance = scenario.chanceFor(recipe);
            if (chance > 0.0) {
               bestChanceByBiome.merge(scenario.biomeId(), chance, Math::max);
            }
         }

         if (!bestChanceByBiome.isEmpty()) {
            List<Double> chances = new ArrayList<>(bestChanceByBiome.values());
            chances.sort(Double::compareTo);
            Candidate candidate = new Candidate(recipe, chances.get(0), median(chances), chances.get(chances.size() - 1), chances.size(), options.shinyMode());
            if (best == null || candidate.isBetterThan(best)) {
               best = candidate;
            }
         }
      }

      if (best == null) {
         return Result.empty();
      }

      SessionDiagnostics.event(
         "structure-estimate-run",
         String.format(
            Locale.ROOT,
            "pokemon=%s routes=%d scenarios=%d biomes=%d recipes=%d low=%.4f%% typical=%.4f%% high=%.4f%% recipe=%s %s elapsedMs=%d",
            target.key(),
            structureRoutes.size(),
            scenarios.size(),
            best.biomeCount(),
            recipes.size(),
            best.low() * 100.0,
            best.typical() * 100.0,
            best.high() * 100.0,
            best.recipe().seasonings().stream().map(Seasoning::name).collect(Collectors.joining(",")),
            options.cacheKey(),
            (System.nanoTime() - startNanos) / 1000000L
         )
      );
      SnackRecipe recipe = best.recipe();
      return new Result(
         recipe.seasonings(),
         best.low(),
         best.typical(),
         best.high(),
         recipe.spawnsPerHour(best.typical(), options.shinyMode()),
         recipe.secondsBetweenAttempts(),
         recipe.shinyChance(),
         best.biomeCount(),
         structureRoutes.size(),
         recipes.size()
      );
   }

   /** Every (biome, structure route) pair the target could spawn in, with the spawns that could share the spot. */
   private List<Scenario> scenarios(BiomeLookup biomeLookup, List<SpawnEntry> structureRoutes, boolean practicalHabitats) {
      Set<SpawnEntry> targetRoutes = new HashSet<>(structureRoutes);
      Map<String, List<SpawnEntry>> spawnsByContext = new LinkedHashMap<>();
      for (SpawnEntry entry : this.data.spawns()) {
         if (!entry.isFishingRoute() && StructureSelectorPolicy.routeIsAvailable(entry)) {
            spawnsByContext.computeIfAbsent(entry.context, key -> new ArrayList<>()).add(entry);
         }
      }

      List<Scenario> scenarios = new ArrayList<>();
      for (String biomeId : BiomeCatalog.naturallySupportedBiomeIds(biomeLookup, this.data)) {
         BiomeMatcher biome = BiomeMatcher.create(biomeLookup, biomeId).orElse(null);
         if (biome == null) {
            continue;
         }

         for (SpawnEntry route : structureRoutes) {
            if (!biome.satisfiesEntryBiome(route) || !HabitatPolicy.allows(biome, route, practicalHabitats)) {
               continue;
            }

            SpawnEnvironmentProfile profile = SpawnEnvironmentProfile.fromTarget(route);
            List<WeightedSpawn> spawns = new ArrayList<>();
            for (SpawnEntry entry : spawnsByContext.getOrDefault(route.context, List.of())) {
               int bucket = SnackBuckets.indexOf(entry.bucket);
               SpeciesInfo species = bucket < 0 || !biome.satisfiesEntryBiome(entry) || !profile.isCompatible(entry) ? null : this.speciesOf(entry);
               if (species == null) {
                  continue;
               }

               double weight = SpawnCalculator.baseWeight(biome, entry, profile);
               if (weight > 0.0) {
                  spawns.add(new WeightedSpawn(bucket, weight, targetRoutes.contains(entry), species.resolveForSpawnString(entry.pokemonExpression)));
               }
            }

            if (spawns.stream().anyMatch(WeightedSpawn::target)) {
               scenarios.add(new Scenario(biomeId, List.copyOf(spawns)));
            }
         }
      }

      return scenarios;
   }

   private SpeciesInfo speciesOf(SpawnEntry entry) {
      SpeciesInfo species = this.data.species().get(entry.speciesKey);
      return species != null ? species : this.data.findSpecies(entry.speciesKey);
   }

   private static double median(List<Double> sorted) {
      int middle = sorted.size() / 2;
      return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2.0;
   }

   private record Candidate(SnackRecipe recipe, double low, double typical, double high, int biomeCount, boolean shinyMode) {
      /** Ranks by spawns per hour at the median biome, then in the worst biome, then by recipe key. */
      boolean isBetterThan(Candidate other) {
         int byTypical = Double.compare(this.recipe.spawnsPerHour(this.typical, this.shinyMode), other.recipe.spawnsPerHour(other.typical, other.shinyMode));
         if (byTypical != 0) {
            return byTypical > 0;
         }

         int byLow = Double.compare(this.recipe.spawnsPerHour(this.low, this.shinyMode), other.recipe.spawnsPerHour(other.low, other.shinyMode));
         if (byLow != 0) {
            return byLow > 0;
         }

         return SnackRecipe.key(this.recipe.seasonings()).compareTo(SnackRecipe.key(other.recipe.seasonings())) < 0;
      }
   }

   private record WeightedSpawn(int bucket, double weight, boolean target, SpeciesInfo.ResolvedTraits traits) {
   }

   private record Scenario(String biomeId, List<WeightedSpawn> spawns) {
      double chanceFor(SnackRecipe recipe) {
         int bucketCount = SnackBuckets.count();
         double[] totalWeights = new double[bucketCount];
         double[] targetWeights = new double[bucketCount];
         for (WeightedSpawn spawn : this.spawns) {
            double weight = spawn.weight() * recipe.weightFactor(spawn.traits());
            if (weight > 0.0) {
               totalWeights[spawn.bucket()] += weight;
               if (spawn.target()) {
                  targetWeights[spawn.bucket()] += weight;
               }
            }
         }

         return recipe.chancePerAttempt(totalWeights, targetWeights);
      }
   }

   /**
    * @param lowChance target chance per attempt in the worst biome
    * @param typicalChance in the median biome
    * @param highChance in the best biome
    * @param typicalSpawnsPerHour targets (or shiny targets in shiny mode) per hour in the median biome
    */
   public record Result(
      List<Seasoning> recipe,
      double lowChance,
      double typicalChance,
      double highChance,
      double typicalSpawnsPerHour,
      double secondsBetweenAttempts,
      double shinyChance,
      int biomeCount,
      int routeCount,
      int recipeCount
   ) {
      public Result {
         recipe = recipe == null ? List.of() : List.copyOf(recipe);
      }

      public boolean available() {
         return this.recipe.size() == 3 && this.typicalChance > 0.0;
      }

      private static Result empty() {
         return new Result(List.of(), 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0, 0, 0);
      }
   }
}
