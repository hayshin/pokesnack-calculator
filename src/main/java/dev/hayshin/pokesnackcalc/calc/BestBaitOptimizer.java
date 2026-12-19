package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SeasoningCatalog;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds, for each biome where the target can be fished, the bait with the most target bites per hour, and ranks the
 * biomes by it.
 *
 * <p>Model: the bobber sits in the biome's water at a spot that meets the target route's conditions; every fishing
 * spawn whose conditions may hold there, and whose rodType, lure level and bait requirement fit the rod, competes.
 * Weights use the fishing buckets, Luck of the Sea and the bait's rarity tier (FishingSpawnerFactory) and the bait's
 * EV/typing/egg-group bias (SpawnBaitInfluence, shared with the snack).
 */
public final class BestBaitOptimizer {
   public static final String POKE_BAIT_ID = "cobblemon:poke_bait";
   public static final String DEFAULT_ROD_ID = "cobblemon:poke_rod";
   private static final Map<String, Result> CACHE = new ConcurrentHashMap<>();
   private static volatile DataIndex preparedData;
   private static volatile List<IndexedSpawn> preparedIndex;
   private final DataIndex data;

   public BestBaitOptimizer(DataIndex data) {
      this.data = data;
   }

   public static void clearCache() {
      CACHE.clear();
   }

   public static synchronized void clearPreparedIndex() {
      preparedData = null;
      preparedIndex = null;
   }

   /** Biomes where the species has a usable fishing route, in the order of {@link BiomeCatalog#naturallySupportedBiomeIds}. */
   public static List<String> fishingBiomes(BiomeLookup biomeLookup, DataIndex data, SpeciesInfo species, String spawnFilter) {
      List<String> biomeIds = BiomeCatalog.naturallySupportedBiomeIds(biomeLookup, data);
      if (species == null) {
         return biomeIds;
      }

      List<SpawnEntry> routes = data.spawnsForSpecies(species.key(), spawnFilter)
         .stream()
         .filter(SpawnEntry::isFishingRoute)
         .filter(StructureSelectorPolicy::routeIsAvailable)
         .toList();
      return biomeIds.stream()
         .filter(biomeId -> BiomeMatcher.create(biomeLookup, biomeId).map(biome -> routes.stream().anyMatch(biome::satisfiesEntryBiome)).orElse(false))
         .toList();
   }

   public Result optimize(BiomeLookup biomeLookup, String pokemonQuery, String spawnFilter, BaitRecipe.RodSetup heldRod, int limit, RecipeCandidates.Options options) {
      long startNanos = System.nanoTime();
      SpeciesInfo target = this.data.findSpecies(pokemonQuery);
      if (target == null) {
         return new Result(null, List.of(), 0);
      }

      List<SpawnEntry> targetRoutes = this.data.spawnsForSpecies(target.key(), spawnFilter)
         .stream()
         .filter(SpawnEntry::isFishingRoute)
         .filter(StructureSelectorPolicy::routeIsAvailable)
         .toList();
      if (targetRoutes.isEmpty()) {
         return new Result(target, List.of(), 0);
      }

      List<String> biomeIds = BiomeCatalog.naturallySupportedBiomeIds(biomeLookup, this.data);
      String cacheKey = this.data.generation()
         + ":" + BiomeReplacementPolicy.cacheIdentity()
         + ":" + SeasoningCatalog.current().generation()
         + ":" + StructureSelectorPolicy.stateIdentity()
         + ":" + target.key()
         + ":form=" + (spawnFilter == null ? "" : SpeciesInfo.normalize(spawnFilter))
         + ":" + biomeIds.hashCode()
         + ":" + heldRod.cacheKey()
         + ":" + limit
         + ":" + options.cacheKey();
      Result cached = CACHE.get(cacheKey);
      if (cached != null) {
         return cached;
      }

      Set<SpeciesInfo.ResolvedTraits> traits = new LinkedHashSet<>();
      for (SpawnEntry route : targetRoutes) {
         traits.add(target.resolveForSpawnString(route.pokemonExpression));
      }

      List<IndexedSpawn> index = this.spawnIndex();
      Set<SpawnEntry> targetRouteSet = Set.copyOf(targetRoutes);
      Map<BaitRecipe.RodSetup, List<BaitRecipe>> recipesByRod = new LinkedHashMap<>();
      List<RouteSetup> routes = new ArrayList<>();
      for (SpawnEntry route : targetRoutes) {
         BaitRecipe.RodSetup rod = rodFor(route, heldRod);
         SpawnEnvironmentProfile profile = SpawnEnvironmentProfile.fromTarget(route);
         List<IndexedSpawn> compatible = index.stream()
            .filter(spawn -> profile.isFishingCompatible(spawn.entry, rod.rodId(), rod.lure()) && StructureSelectorPolicy.routeIsAvailable(spawn.entry))
            .toList();
         Set<String> requiredBait = requiredBait(route);
         List<BaitRecipe> recipes = recipesByRod.computeIfAbsent(rod, key -> candidates(traits, key, options))
            .stream()
            .filter(recipe -> requiredBait.isEmpty() || requiredBait.contains(baitItemId(recipe)))
            .toList();
         if (!compatible.isEmpty() && !recipes.isEmpty()) {
            routes.add(new RouteSetup(route, profile, rod, compatible, recipes));
         }
      }

      int bucketCount = SnackConfig.current().fishingBuckets().size();
      Map<String, BiomeResult> bestByBiome = new LinkedHashMap<>();
      int preparedRoutes = 0;
      for (String biomeId : biomeIds) {
         BiomeMatcher biome = BiomeMatcher.create(biomeLookup, biomeId).orElse(null);
         if (biome == null) {
            continue;
         }

         BiomeResult best = null;
         for (RouteSetup setup : routes) {
            if (!biome.satisfiesEntryBiome(setup.route)) {
               continue;
            }

            List<WeightedBite> bites = new ArrayList<>();
            for (IndexedSpawn spawn : setup.compatible) {
               if (!biome.satisfiesEntryBiome(spawn.entry)) {
                  continue;
               }

               double weight = SpawnCalculator.baseWeight(biome, spawn.entry, setup.profile, setup.rod);
               if (weight > 0.0) {
                  boolean isTarget = spawn.speciesKey.equals(target.key()) && targetRouteSet.contains(spawn.entry);
                  bites.add(new WeightedBite(spawn.bucket, weight, isTarget, spawn.traits, spawn.baitIds, spawn.entry.splitGroup));
               }
            }

            if (bites.stream().noneMatch(WeightedBite::target)) {
               continue;
            }

            preparedRoutes++;
            Scored bestRecipe = null;
            Scored bestRaw = null;
            for (BaitRecipe recipe : setup.recipes) {
               double chance = chancePerBite(recipe, bites, bucketCount);
               if (chance <= 0.0) {
                  continue;
               }

               Scored scored = new Scored(recipe, chance, recipe.catchesPerHour(chance, options.shinyMode()));
               if (bestRecipe == null || compare(scored, bestRecipe) < 0) {
                  bestRecipe = scored;
               }

               if (!recipe.cooked() && (bestRaw == null || compare(scored, bestRaw) < 0)) {
                  bestRaw = scored;
               }
            }

            if (bestRecipe == null) {
               continue;
            }

            BiomeResult candidate = new BiomeResult(
               biomeId,
               setup.route,
               setup.rod,
               bestRecipe.recipe,
               bestRecipe.chance,
               bestRecipe.perHour,
               bestRaw == null || bestRaw == bestRecipe ? null : bestRaw.recipe,
               bestRaw == null || bestRaw == bestRecipe ? 0.0 : bestRaw.perHour
            );
            if (best == null || candidate.catchesPerHour() > best.catchesPerHour()) {
               best = candidate;
            }
         }

         if (best != null) {
            bestByBiome.put(biomeId, best);
         }
      }

      List<BiomeResult> ranked = bestByBiome.values()
         .stream()
         .sorted(Comparator.comparingDouble(BiomeResult::catchesPerHour).reversed().thenComparing(BiomeResult::biomeId))
         .limit(limit)
         .toList();
      Result result = new Result(target, ranked, routes.size());
      CACHE.put(cacheKey, result);
      SessionDiagnostics.event(
         "bait-optimizer-run",
         "pokemon=" + target.key()
            + " fishingRoutes=" + targetRoutes.size()
            + " usableRoutes=" + routes.size()
            + " biomes=" + biomeIds.size()
            + " preparedRoutes=" + preparedRoutes
            + " heldRod=" + heldRod.cacheKey()
            + " rods=" + recipesByRod.keySet().stream().map(BaitRecipe.RodSetup::cacheKey).toList()
            + " recipes=" + recipesByRod.values().stream().mapToInt(List::size).sum()
            + " " + options.cacheKey()
            + " elapsedMs=" + (System.nanoTime() - startNanos) / 1000000L
      );
      return result;
   }

   /**
    * Likely bites for one bait in one biome. With a target, uses the target's fishing route that gives it the best
    * odds here (so competitors are those that can share that spot); without one, every fishing spawn in the biome
    * that needs no structure and fits the rod.
    *
    * @param seasonings the ingredient slots; any ingredient means cooked Poké Bait, none means an empty hook
    */
   public Simulation simulate(BiomeMatcher biome, String pokemonQuery, String spawnFilter, BaitRecipe.RodSetup heldRod, List<Seasoning> seasonings) {
      boolean anyIngredient = seasonings.stream().anyMatch(seasoning -> seasoning != null && seasoning != Seasoning.NONE);
      List<IndexedSpawn> index = this.spawnIndex();
      int bucketCount = SnackConfig.current().fishingBuckets().size();
      SpeciesInfo target = pokemonQuery == null ? null : this.data.findSpecies(pokemonQuery);
      if (target == null) {
         BaitRecipe.RodSetup rod = heldRod.rodId() == null ? new BaitRecipe.RodSetup(DEFAULT_ROD_ID, heldRod.lure(), heldRod.luckOfTheSea()) : heldRod;
         BaitRecipe recipe = anyIngredient ? BaitRecipe.cooked(seasonings, rod) : BaitRecipe.raw(Seasoning.NONE, rod);
         List<IndexedSpawn> spawns = index.stream()
            .filter(spawn -> biome.satisfiesEntryBiome(spawn.entry) && !spawn.entry.hasStructureConstraint())
            .filter(spawn -> spawn.entry.conditions.stream().allMatch(condition -> SpawnEnvironmentProfile.rodFits(condition, rod.rodId(), rod.lure())))
            .toList();
         return speciesOdds(recipe, rod, null, spawns, null, biome, bucketCount, null);
      }

      Simulation best = null;
      for (SpawnEntry route : this.data.spawnsForSpecies(target.key(), spawnFilter)) {
         if (!route.isFishingRoute() || !StructureSelectorPolicy.routeIsAvailable(route) || !biome.satisfiesEntryBiome(route)) {
            continue;
         }

         BaitRecipe.RodSetup rod = rodFor(route, heldRod);
         BaitRecipe recipe = anyIngredient ? BaitRecipe.cooked(seasonings, rod) : BaitRecipe.raw(Seasoning.NONE, rod);
         SpawnEnvironmentProfile profile = SpawnEnvironmentProfile.fromTarget(route);
         List<IndexedSpawn> spawns = index.stream()
            .filter(spawn -> biome.satisfiesEntryBiome(spawn.entry) && profile.isFishingCompatible(spawn.entry, rod.rodId(), rod.lure()))
            .filter(spawn -> StructureSelectorPolicy.routeIsAvailable(spawn.entry))
            .toList();
         Simulation simulation = speciesOdds(recipe, rod, route, spawns, profile, biome, bucketCount, target.key());
         Set<String> requiredBait = requiredBait(route);
         if (!requiredBait.isEmpty() && !requiredBait.contains(baitItemId(recipe))) {
            simulation = new Simulation(simulation.recipe(), simulation.rod(), route, 0.0, simulation.species());
         }

         if (best == null || simulation.targetChance() > best.targetChance()) {
            best = simulation;
         }
      }

      return best;
   }

   private static Simulation speciesOdds(
      BaitRecipe recipe,
      BaitRecipe.RodSetup rod,
      SpawnEntry route,
      List<IndexedSpawn> spawns,
      SpawnEnvironmentProfile profile,
      BiomeMatcher biome,
      int bucketCount,
      String targetKey
   ) {
      String baitId = baitItemId(recipe);
      double[] totals = new double[bucketCount];
      Map<String, double[]> bySpecies = new LinkedHashMap<>();
      Map<String, String> names = new LinkedHashMap<>();
      SpawnEntry.OncePerSpawn once = new SpawnEntry.OncePerSpawn();
      for (IndexedSpawn spawn : spawns) {
         if (!spawn.baitIds.isEmpty() && (baitId == null || !spawn.baitIds.contains(baitId))) {
            continue;
         }

         double weight = SpawnCalculator.baseWeight(biome, spawn.entry, profile, rod) * recipe.weightFactor(spawn.traits);
         if (weight <= 0.0 || !once.admit(spawn.entry)) {
            continue;
         }

         totals[spawn.bucket] += weight;
         bySpecies.computeIfAbsent(spawn.speciesKey, key -> new double[bucketCount])[spawn.bucket] += weight;
         names.putIfAbsent(spawn.speciesKey, spawn.displayName);
      }

      List<SpeciesOdds> species = new ArrayList<>();
      bySpecies.forEach((key, weights) -> species.add(new SpeciesOdds(names.get(key), key, recipe.chancePerBite(totals, weights))));
      species.sort(Comparator.comparingDouble(SpeciesOdds::chance).reversed().thenComparing(SpeciesOdds::displayName));
      double targetChance = targetKey == null ? 0.0 : species.stream().filter(odds -> odds.speciesKey().equals(targetKey)).mapToDouble(SpeciesOdds::chance).sum();
      return new Simulation(recipe, rod, route, targetChance, List.copyOf(species));
   }

   /** Negative when {@code first} is better: more catches per hour, then the cheaper bait (raw before cooked, fewer items). */
   private static int compare(Scored first, Scored second) {
      int byRate = Double.compare(second.perHour, first.perHour);
      if (byRate != 0) {
         return byRate;
      }

      int byCooked = Boolean.compare(first.recipe.cooked(), second.recipe.cooked());
      if (byCooked != 0) {
         return byCooked;
      }

      int bySize = Integer.compare(first.recipe.ingredients().size(), second.recipe.ingredients().size());
      return bySize != 0 ? bySize : first.recipe.key().compareTo(second.recipe.key());
   }

   /**
    * The bait's chance per bite: spawns that need a different bait item drop out. A split spawn counts once, here
    * rather than when the bites are gathered, since its parts may ask for different bait.
    */
   static double chancePerBite(BaitRecipe recipe, List<WeightedBite> bites, int bucketCount) {
      String baitId = baitItemId(recipe);
      double[] totalWeights = new double[bucketCount];
      double[] targetWeights = new double[bucketCount];
      Set<String> counted = null;
      for (WeightedBite bite : bites) {
         if (!bite.baitIds.isEmpty() && (baitId == null || !bite.baitIds.contains(baitId))) {
            continue;
         }

         double weight = bite.baseWeight * recipe.weightFactor(bite.traits);
         if (weight > 0.0 && bite.splitGroup != null) {
            if (counted == null) {
               counted = new java.util.HashSet<>();
            }

            if (!counted.add(bite.splitGroup)) {
               continue;
            }
         }

         if (weight > 0.0) {
            totalWeights[bite.bucket] += weight;
            if (bite.target) {
               targetWeights[bite.bucket] += weight;
            }
         }
      }

      return recipe.chancePerBite(totalWeights, targetWeights);
   }

   /** The item on the rod, as FishingSpawningCondition's bait check sees it; null for an empty hook. */
   public static String baitItemId(BaitRecipe recipe) {
      if (recipe.cooked()) {
         return POKE_BAIT_ID;
      }

      List<Seasoning> ingredients = recipe.ingredients();
      return ingredients.isEmpty() ? null : normalizeItemId(ingredients.get(0).itemId());
   }

   /** Every cooked Poké Bait worth trying, each of its ingredients on its own, and the empty hook. */
   private static List<BaitRecipe> candidates(Set<SpeciesInfo.ResolvedTraits> traits, BaitRecipe.RodSetup rod, RecipeCandidates.Options options) {
      List<List<Seasoning>> cooked = RecipeCandidates.forFishing(
         traits, options, seasonings -> FishingMechanics.biteSpeedup(Seasoning.effectsOf(seasonings), rod.lure())
      );
      List<BaitRecipe> recipes = new ArrayList<>();
      Set<Seasoning> singles = new LinkedHashSet<>();
      for (List<Seasoning> recipe : cooked) {
         recipes.add(BaitRecipe.cooked(recipe, rod));
         for (Seasoning seasoning : recipe) {
            if (seasoning != null && seasoning != Seasoning.NONE && seasoning.itemId() != null) {
               singles.add(seasoning);
            }
         }
      }

      recipes.add(BaitRecipe.raw(Seasoning.NONE, rod));
      for (Seasoning single : singles) {
         recipes.add(BaitRecipe.raw(single, rod));
      }

      return List.copyOf(recipes);
   }

   /**
    * The rod the route needs: the held rod when its type fits, otherwise the first rodType the route names; the held
    * Lure level, raised to the route's minLureLevel or lowered to its maxLureLevel when it is out of range.
    */
   static BaitRecipe.RodSetup rodFor(SpawnEntry route, BaitRecipe.RodSetup held) {
      String heldRod = held.rodId() == null ? DEFAULT_ROD_ID : held.rodId();
      String rodId = heldRod;
      int lure = held.lure();
      for (SpawnCondition condition : route.conditions) {
         if (!condition.rodTypes.isEmpty() && condition.rodTypes.stream().noneMatch(type -> SpawnEnvironmentProfile.sameRod(type, heldRod))) {
            rodId = normalizeItemId(condition.rodTypes.get(0));
         }

         if (condition.minLureLevel != null) {
            if (lure < condition.minLureLevel) {
               lure = condition.minLureLevel;
            } else if (condition.maxLureLevel != null && lure > condition.maxLureLevel) {
               lure = condition.maxLureLevel;
            }
         }
      }

      return new BaitRecipe.RodSetup(rodId, lure, held.luckOfTheSea());
   }

   private static Set<String> requiredBait(SpawnEntry entry) {
      Set<String> ids = new LinkedHashSet<>();
      for (SpawnCondition condition : entry.conditions) {
         for (String bait : condition.bait) {
            ids.add(normalizeItemId(bait));
         }
      }

      return ids;
   }

   /** Item ids with Minecraft's default namespace, lowercased. */
   static String normalizeItemId(String id) {
      if (id == null) {
         return null;
      }

      String lower = id.trim().toLowerCase(Locale.ROOT);
      return lower.indexOf(':') >= 0 ? lower : "minecraft:" + lower;
   }

   /**
    * Every fishing spawn with a known species and fishing bucket. Which structures exist depends on the world, so
    * callers check {@link StructureSelectorPolicy#routeIsAvailable} themselves; this index outlives a world.
    */
   private List<IndexedSpawn> spawnIndex() {
      List<IndexedSpawn> index = preparedIndex;
      if (index != null && preparedData == this.data) {
         return index;
      }

      synchronized (BestBaitOptimizer.class) {
         index = preparedIndex;
         if (index != null && preparedData == this.data) {
            return index;
         }

         Map<String, Double> buckets = SnackConfig.current().fishingBuckets();
         List<IndexedSpawn> spawns = new ArrayList<>();
         for (SpawnEntry entry : this.data.spawns()) {
            int bucket = SnackBuckets.indexIn(buckets, entry.bucket);
            if (!entry.isFishingRoute() || bucket < 0) {
               continue;
            }

            SpeciesInfo species = this.data.speciesOf(entry);
            if (species != null) {
               spawns.add(new IndexedSpawn(entry, bucket, species.key(), species.displayName(), species.resolveForSpawnString(entry.pokemonExpression), requiredBait(entry)));
            }
         }

         index = List.copyOf(spawns);
         preparedData = this.data;
         preparedIndex = index;
         SessionDiagnostics.event("bait-spawn-index", "rows=" + index.size());
         return index;
      }
   }

   /**
    * The bait's best result in one biome.
    *
    * @param route the target's fishing route used
    * @param rod the rod the result assumes, which may differ from the held one when the route needs another
    * @param chancePerBite chance one bite is the target
    * @param catchesPerHour the ranking objective: targets (or shiny targets in shiny mode) per hour of fishing
    * @param rawAlternative the best raw item (or empty hook) when the best overall is cooked bait, otherwise null
    */
   public record BiomeResult(
      String biomeId,
      SpawnEntry route,
      BaitRecipe.RodSetup rod,
      BaitRecipe recipe,
      double chancePerBite,
      double catchesPerHour,
      BaitRecipe rawAlternative,
      double rawAlternativePerHour
   ) {
   }

   /** @param usableRouteCount fishing routes with a rod and bait that can reach them */
   public record Result(SpeciesInfo target, List<BiomeResult> biomes, int usableRouteCount) {
   }

   public record SpeciesOdds(String displayName, String speciesKey, double chance) {
   }

   /**
    * @param route the target route the odds assume, or null without a target
    * @param targetChance chance one bite is the target (0 when the route needs a different bait item)
    * @param species every species that can bite, most likely first
    */
   public record Simulation(BaitRecipe recipe, BaitRecipe.RodSetup rod, SpawnEntry route, double targetChance, List<SpeciesOdds> species) {
   }

   /** @param splitGroup the bite's {@link SpawnEntry#splitGroup}, so a split spawn is counted once */
   record WeightedBite(int bucket, double baseWeight, boolean target, SpeciesInfo.ResolvedTraits traits, Set<String> baitIds, String splitGroup) {
   }

   private record Scored(BaitRecipe recipe, double chance, double perHour) {
   }

   private record RouteSetup(SpawnEntry route, SpawnEnvironmentProfile profile, BaitRecipe.RodSetup rod, List<IndexedSpawn> compatible, List<BaitRecipe> recipes) {
   }

   private record IndexedSpawn(SpawnEntry entry, int bucket, String speciesKey, String displayName, SpeciesInfo.ResolvedTraits traits, Set<String> baitIds) {
   }
}
