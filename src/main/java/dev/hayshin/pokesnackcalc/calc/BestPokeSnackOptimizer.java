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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds, for each biome the target can spawn in, the snack with the most target spawns per hour, and ranks the
 * biomes by it. Uses the same model as {@link SpawnCalculator}.
 */
public final class BestPokeSnackOptimizer {
   private static final Map<String, OptimizationResult> CACHE = new ConcurrentHashMap<>();
   private static volatile DataIndex preparedData;
   private static volatile SpawnIndex preparedIndex;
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

   public OptimizationResult optimizeAllBiomes(BiomeLookup biomeLookup, String pokemonQuery, int limit) {
      return this.optimizeAllBiomes(biomeLookup, pokemonQuery, null, limit, RecipeCandidates.Options.defaults());
   }

   public OptimizationResult optimizeAllBiomes(BiomeLookup biomeLookup, String pokemonQuery, String spawnFilter, int limit, RecipeCandidates.Options options) {
      long startNanos = System.nanoTime();
      SpeciesInfo target = this.data.findSpecies(pokemonQuery);
      if (target == null) {
         return new OptimizationResult(null, List.of(), 0, 0);
      }

      List<String> biomeIds = BiomeCatalog.possibleBiomesForSpecies(biomeLookup, this.data, target, spawnFilter, options.practicalHabitats());
      if (biomeIds.isEmpty()) {
         return new OptimizationResult(target, List.of(), 0, 0);
      }

      String cacheKey = System.identityHashCode(this.data)
         + ":" + BiomeReplacementPolicy.cacheIdentity()
         + ":" + System.identityHashCode(Seasoning.values()[0])
         + ":" + target.key()
         + ":form=" + (spawnFilter == null ? "" : SpeciesInfo.normalize(spawnFilter))
         + ":" + biomeIds.hashCode()
         + ":" + limit
         + ":" + options.cacheKey();
      OptimizationResult cached = CACHE.get(cacheKey);
      if (cached != null) {
         SessionDiagnostics.event("optimizer-cache-hit", "pokemon=" + target.key() + " biomes=" + biomeIds.size());
         return cached;
      }

      Set<SpawnEntry> targetRoutes = new HashSet<>(this.data.spawnsForSpecies(target.key(), spawnFilter).stream().filter(SpawnEntry::isBiomeRankable).toList());
      List<SnackRecipe> recipes = this.candidateRecipes(target, spawnFilter, options).stream().map(SnackRecipe::of).toList();
      List<RouteCompetitors> routeCompetitors = this.routeCompetitors(targetRoutes);
      Map<String, GlobalCombinationResult> bestByBiome = new LinkedHashMap<>();
      int preparedRouteCount = 0;

      for (String biomeId : biomeIds) {
         BiomeMatcher biome = BiomeMatcher.create(biomeLookup, biomeId).orElse(null);
         if (biome == null) {
            continue;
         }

         List<BiomeRoute> routes = new ArrayList<>(routeCompetitors.size());
         for (RouteCompetitors competitors : routeCompetitors) {
            BiomeRoute route = prepareRoute(biome, competitors, target, targetRoutes, options.practicalHabitats());
            if (route != null) {
               routes.add(route);
            }
         }

         preparedRouteCount += routes.size();
         GlobalCombinationResult best = null;
         for (SnackRecipe recipe : recipes) {
            GlobalCombinationResult candidate = bestRouteFor(recipe, routes, biomeId, options);
            if (candidate != null && (best == null || compareInBiome(candidate, best, options) < 0)) {
               best = candidate;
            }
         }

         if (best != null) {
            bestByBiome.put(biomeId, best);
         }
      }

      Comparator<GlobalCombinationResult> ranking = Comparator.comparingInt((GlobalCombinationResult result) -> options.practicalHabitats() ? result.habitatRank() : 0)
         .thenComparing(Comparator.comparingDouble(GlobalCombinationResult::spawnsPerHour).reversed())
         .thenComparing(GlobalCombinationResult::biomeId)
         .thenComparing(result -> SnackRecipe.key(result.seasonings()));
      List<GlobalCombinationResult> ranked = bestByBiome.values().stream().sorted(ranking).limit(limit).toList();
      OptimizationResult result = new OptimizationResult(target, ranked, biomeIds.size(), preparedRouteCount);
      CACHE.put(cacheKey, result);
      SessionDiagnostics.event(
         "optimizer-run",
         "pokemon=" + target.key()
            + " biomes=" + biomeIds.size()
            + " targetRoutes=" + routeCompetitors.size()
            + " preparedRoutes=" + preparedRouteCount
            + " recipes=" + recipes.size()
            + " " + options.cacheKey()
            + " elapsedMs=" + (System.nanoTime() - startNanos) / 1000000L
      );
      return result;
   }

   /** The recipe's best route in one biome: best habitat first (in practical mode), then most spawns per hour. */
   private static GlobalCombinationResult bestRouteFor(SnackRecipe recipe, List<BiomeRoute> routes, String biomeId, RecipeCandidates.Options options) {
      BiomeRoute bestRoute = null;
      double bestChance = 0.0;
      for (BiomeRoute route : routes) {
         double chance = route.chanceFor(recipe);
         if (chance <= 0.0) {
            continue;
         }

         boolean better = bestRoute == null
            || (options.practicalHabitats() && route.habitatRank != bestRoute.habitatRank ? route.habitatRank < bestRoute.habitatRank : chance > bestChance);
         if (better) {
            bestRoute = route;
            bestChance = chance;
         }
      }

      if (bestRoute == null) {
         return null;
      }

      return new GlobalCombinationResult(
         recipe.seasonings(),
         bestChance,
         recipe.spawnsPerHour(bestChance, options.shinyMode()),
         recipe.shinyChance(),
         recipe.secondsBetweenAttempts(),
         biomeId,
         bestRoute.profile.summary(),
         bestRoute.habitatRank
      );
   }

   /** Negative when {@code first} is the better snack for the same biome. */
   private static int compareInBiome(GlobalCombinationResult first, GlobalCombinationResult second, RecipeCandidates.Options options) {
      if (options.practicalHabitats() && first.habitatRank() != second.habitatRank()) {
         return Integer.compare(first.habitatRank(), second.habitatRank());
      }

      int byRate = Double.compare(second.spawnsPerHour(), first.spawnsPerHour());
      if (byRate != 0) {
         return byRate;
      }

      int byChance = Double.compare(second.chance(), first.chance());
      return byChance != 0 ? byChance : SnackRecipe.key(first.seasonings()).compareTo(SnackRecipe.key(second.seasonings()));
   }

   private List<List<Seasoning>> candidateRecipes(SpeciesInfo target, String spawnFilter, RecipeCandidates.Options options) {
      Set<SpeciesInfo.ResolvedTraits> traits = new java.util.LinkedHashSet<>();
      for (SpawnEntry route : this.data.spawnsForSpecies(target.key(), spawnFilter)) {
         traits.add(target.resolveForSpawnString(route.pokemonExpression));
      }

      if (traits.isEmpty()) {
         traits.add(target.resolveForSpawnString(target.key()));
      }

      return RecipeCandidates.forTraits(traits, options);
   }

   /** Every non-fishing, non-structure spawn with a known species and snack bucket, grouped by position type. */
   private SpawnIndex spawnIndex() {
      SpawnIndex index = preparedIndex;
      if (index != null && preparedData == this.data) {
         return index;
      }

      synchronized (BestPokeSnackOptimizer.class) {
         index = preparedIndex;
         if (index != null && preparedData == this.data) {
            return index;
         }

         long startNanos = System.nanoTime();
         Map<String, List<IndexedSpawn>> byContext = new LinkedHashMap<>();
         int rows = 0;
         for (SpawnEntry entry : this.data.spawns()) {
            int bucket = SnackBuckets.indexOf(entry.bucket);
            if (entry.isFishingRoute() || entry.hasStructureConstraint() || bucket < 0) {
               continue;
            }

            SpeciesInfo species = this.data.species().get(entry.speciesKey);
            if (species == null) {
               species = this.data.findSpecies(entry.speciesKey);
            }

            if (species != null) {
               byContext.computeIfAbsent(contextKey(entry.context), key -> new ArrayList<>())
                  .add(new IndexedSpawn(entry, bucket, species.key(), species.resolveForSpawnString(entry.pokemonExpression)));
               rows++;
            }
         }

         Map<String, List<IndexedSpawn>> frozen = new LinkedHashMap<>();
         byContext.forEach((context, spawns) -> frozen.put(context, List.copyOf(spawns)));
         index = new SpawnIndex(Map.copyOf(frozen));
         preparedData = this.data;
         preparedIndex = index;
         SessionDiagnostics.event("optimizer-spawn-index", "rows=" + rows + " contexts=" + frozen.size() + " elapsedMs=" + (System.nanoTime() - startNanos) / 1000000L);
         return index;
      }
   }

   /** For each target route, the spawns that could share its spot (biome not yet applied). */
   private List<RouteCompetitors> routeCompetitors(Set<SpawnEntry> targetRoutes) {
      if (targetRoutes.isEmpty()) {
         return List.of();
      }

      SpawnIndex index = this.spawnIndex();
      List<RouteCompetitors> result = new ArrayList<>();
      for (SpawnEntry route : targetRoutes) {
         SpawnEnvironmentProfile profile = SpawnEnvironmentProfile.fromTarget(route);
         List<IndexedSpawn> compatible = index.byContext.getOrDefault(contextKey(profile.context), List.of())
            .stream()
            .filter(spawn -> profile.isCompatible(spawn.entry))
            .toList();
         if (!compatible.isEmpty()) {
            result.add(new RouteCompetitors(profile, compatible));
         }
      }

      return result;
   }

   private static BiomeRoute prepareRoute(BiomeMatcher biome, RouteCompetitors competitors, SpeciesInfo target, Set<SpawnEntry> targetRoutes, boolean practicalHabitats) {
      SpawnEntry route = competitors.profile.targetEntry;
      if (!biome.satisfiesEntryBiome(route) || !HabitatPolicy.allows(biome, route, practicalHabitats)) {
         return null;
      }

      List<WeightedSpawn> spawns = new ArrayList<>();
      for (IndexedSpawn spawn : competitors.compatible) {
         if (!biome.satisfiesEntryBiome(spawn.entry)) {
            continue;
         }

         double weight = SpawnCalculator.baseWeight(biome, spawn.entry, competitors.profile);
         if (weight > 0.0) {
            boolean isTarget = spawn.speciesKey.equals(target.key()) && targetRoutes.contains(spawn.entry);
            spawns.add(new WeightedSpawn(spawn.bucket, weight, isTarget, spawn.traits));
         }
      }

      return spawns.isEmpty() ? null : new BiomeRoute(competitors.profile, spawns, HabitatPolicy.rank(biome, route));
   }

   private static String contextKey(String context) {
      return context == null ? "<null>" : context;
   }

   /**
    * @param chance target chance per spawn attempt
    * @param spawnsPerHour the ranking objective: targets (or shiny targets in shiny mode) per hour
    */
   public record GlobalCombinationResult(
      List<Seasoning> seasonings,
      double chance,
      double spawnsPerHour,
      double shinyChance,
      double secondsBetweenAttempts,
      String biomeId,
      String routeSummary,
      int habitatRank
   ) {
   }

   public record OptimizationResult(SpeciesInfo target, List<GlobalCombinationResult> combinations, int biomeCount, int preparedRouteCount) {
   }

   /** A target route in one biome with its competitors' base weights. */
   private static final class BiomeRoute {
      final SpawnEnvironmentProfile profile;
      final List<WeightedSpawn> spawns;
      final int habitatRank;

      BiomeRoute(SpawnEnvironmentProfile profile, List<WeightedSpawn> spawns, int habitatRank) {
         this.profile = profile;
         this.spawns = List.copyOf(spawns);
         this.habitatRank = habitatRank;
      }

      double chanceFor(SnackRecipe recipe) {
         int bucketCount = SnackBuckets.count();
         double[] totalWeights = new double[bucketCount];
         double[] targetWeights = new double[bucketCount];
         Map<SpeciesInfo.ResolvedTraits, Double> factors = new java.util.IdentityHashMap<>();
         for (WeightedSpawn spawn : this.spawns) {
            double weight = spawn.baseWeight * factors.computeIfAbsent(spawn.traits, recipe::weightFactor);
            if (weight > 0.0) {
               totalWeights[spawn.bucket] += weight;
               if (spawn.target) {
                  targetWeights[spawn.bucket] += weight;
               }
            }
         }

         return recipe.chancePerAttempt(totalWeights, targetWeights);
      }
   }

   private record RouteCompetitors(SpawnEnvironmentProfile profile, List<IndexedSpawn> compatible) {
   }

   private record WeightedSpawn(int bucket, double baseWeight, boolean target, SpeciesInfo.ResolvedTraits traits) {
   }

   private record SpawnIndex(Map<String, List<IndexedSpawn>> byContext) {
   }

   private record IndexedSpawn(SpawnEntry entry, int bucket, String speciesKey, SpeciesInfo.ResolvedTraits traits) {
   }
}
