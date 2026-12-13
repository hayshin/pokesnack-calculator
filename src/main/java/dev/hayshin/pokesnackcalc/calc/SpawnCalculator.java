package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-attempt spawn odds of a snack placed in one biome.
 *
 * <p>Model: the snack sits fully inside the biome, every nearby spawn position is of the target route's position
 * type, and it is not inside a structure (unless the target route itself is a structure route).
 */
public final class SpawnCalculator {
   private final DataIndex data;

   public SpawnCalculator(DataIndex data) {
      this.data = data;
   }

   public SimulationResult simulate(BiomeMatcher biome, List<Seasoning> seasonings) {
      return this.simulate(biome, seasonings, null);
   }

   /**
    * Odds of every species for one snack.
    *
    * @param profile the target route's conditions; competitors that can't share its spot are left out. Without a
    *     profile, spawns that need a structure or special nearby blocks are left out and conditional weight
    *     multipliers are ignored.
    */
   public SimulationResult simulate(BiomeMatcher biome, List<Seasoning> seasonings, SpawnEnvironmentProfile profile) {
      SnackRecipe recipe = SnackRecipe.of(seasonings);
      int bucketCount = SnackBuckets.count();
      double[] bucketWeights = new double[bucketCount];
      Map<String, SpeciesTally> tallies = new LinkedHashMap<>();
      int biomeEligible = 0;
      int filteredByConditions = 0;
      int withExtraConditions = 0;
      int unknownSpecies = 0;

      for (SpawnEntry entry : this.data.spawns()) {
         if (entry.isFishingRoute() || !biome.satisfiesEntryBiome(entry)) {
            continue;
         }

         biomeEligible++;
         if (entry.hasNonBiomeConditions()) {
            withExtraConditions++;
         }

         boolean compatible = profile == null
            ? !entry.hasStructureConstraint()
               && entry.conditions.stream().allMatch(condition -> condition.neededNearbyBlocks.isEmpty() && condition.allowsPokeSnack())
            : profile.isCompatible(entry) && StructureSelectorPolicy.routeIsAvailable(entry);
         if (!compatible) {
            filteredByConditions++;
            continue;
         }

         SpeciesInfo species = this.speciesOf(entry);
         if (species == null) {
            unknownSpecies++;
            continue;
         }

         int bucket = SnackBuckets.indexOf(entry.bucket);
         if (bucket < 0) {
            continue;
         }

         double weight = baseWeight(biome, entry, profile) * recipe.weightFactor(species.resolveForSpawnString(entry.pokemonExpression));
         if (weight <= 0.0) {
            continue;
         }

         bucketWeights[bucket] += weight;
         SpeciesTally tally = tallies.computeIfAbsent(species.key(), key -> new SpeciesTally(species, bucketCount));
         tally.bucketWeights[bucket] += weight;
         tally.hasExtraConditions |= entry.hasNonBiomeConditions();
         tally.spawnEntryCount++;
      }

      List<SpeciesChance> chances = tallies.values()
         .stream()
         .map(tally -> new SpeciesChance(
            tally.species.displayName(),
            tally.species.key(),
            recipe.chancePerAttempt(bucketWeights, tally.bucketWeights),
            tally.hasExtraConditions,
            tally.spawnEntryCount
         ))
         .sorted(Comparator.comparingDouble(SpeciesChance::chance).reversed().thenComparing(SpeciesChance::displayName))
         .toList();
      return new SimulationResult(
         chances,
         recipe.rarityTier(),
         biomeEligible,
         filteredByConditions,
         withExtraConditions,
         unknownSpecies,
         recipe.emptyAttemptChance(bucketWeights),
         recipe.secondsBetweenAttempts(),
         recipe.shinyChance()
      );
   }

   /**
    * A spawn's weight before the snack's effects: its base weight times every weight multiplier whose conditions
    * the biome and the target route are sure to meet.
    */
   static double baseWeight(BiomeMatcher biome, SpawnEntry entry, SpawnEnvironmentProfile profile) {
      double weight = entry.weight;
      for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
         if (!biome.satisfiesConditionsBiomeOnly(multiplier.conditions(), multiplier.antiConditions())) {
            continue;
         }

         boolean applies;
         if (profile == null) {
            applies = multiplier.conditions().stream().noneMatch(SpawnCondition::hasNonBiomeConstraint)
               && multiplier.antiConditions().stream().noneMatch(SpawnCondition::hasNonBiomeConstraint);
         } else {
            applies = multiplier.conditions().stream().allMatch(profile::definitelySatisfies)
               && multiplier.antiConditions().stream().noneMatch(profile::definitelySatisfies);
         }

         if (applies) {
            weight *= multiplier.multiplier();
         }
      }

      return Math.max(0.0, weight);
   }

   public TargetedSimulationResult simulateForTarget(BiomeMatcher biome, List<Seasoning> seasonings, String pokemonQuery) {
      return this.simulateForTarget(biome, seasonings, pokemonQuery, null, true);
   }

   public TargetedSimulationResult simulateForTarget(BiomeMatcher biome, List<Seasoning> seasonings, String pokemonQuery, String spawnFilter) {
      return this.simulateForTarget(biome, seasonings, pokemonQuery, spawnFilter, true);
   }

   /**
    * Odds for the target's best route in this biome. With practical habitats, routes whose habitat fits the biome
    * best win first; ties go to the higher chance.
    */
   public TargetedSimulationResult simulateForTarget(
      BiomeMatcher biome, List<Seasoning> seasonings, String pokemonQuery, String spawnFilter, boolean practicalHabitats
   ) {
      SpeciesInfo target = this.data.findSpecies(pokemonQuery);
      if (target == null) {
         return new TargetedSimulationResult(null, null, null, 0.0);
      }

      TargetedSimulationResult best = null;
      int bestRank = Integer.MAX_VALUE;
      for (SpawnEntry route : this.data.spawnsForSpecies(target.key(), spawnFilter)) {
         if (route.isFishingRoute()
            || !StructureSelectorPolicy.routeIsAvailable(route)
            || !biome.satisfiesEntryBiome(route)
            || !HabitatPolicy.allows(biome, route, practicalHabitats)) {
            continue;
         }

         SpawnEnvironmentProfile profile = SpawnEnvironmentProfile.fromTarget(route);
         SimulationResult simulation = this.simulate(biome, seasonings, profile);
         double chance = simulation.chanceOf(target.key());
         int rank = HabitatPolicy.rank(biome, route);
         boolean better = best == null || (practicalHabitats && rank != bestRank ? rank < bestRank : chance > best.targetChance());
         if (better) {
            best = new TargetedSimulationResult(target, simulation, profile, chance);
            bestRank = rank;
         }
      }

      return best == null ? new TargetedSimulationResult(target, null, null, 0.0) : best;
   }

   public double chanceForTarget(BiomeMatcher biome, List<Seasoning> seasonings, String pokemonQuery) {
      return this.simulateForTarget(biome, seasonings, pokemonQuery, null, true).targetChance();
   }

   private SpeciesInfo speciesOf(SpawnEntry entry) {
      SpeciesInfo species = this.data.species().get(entry.speciesKey);
      return species != null ? species : this.data.findSpecies(entry.speciesKey);
   }

   private static final class SpeciesTally {
      final SpeciesInfo species;
      final double[] bucketWeights;
      boolean hasExtraConditions;
      int spawnEntryCount;

      SpeciesTally(SpeciesInfo species, int bucketCount) {
         this.species = species;
         this.bucketWeights = new double[bucketCount];
      }
   }

   /**
    * @param results per-species chance per spawn attempt, highest first
    * @param emptyAttemptChance chance an attempt spawns nothing because its rarity bucket has no eligible spawn
    * @param secondsBetweenAttempts average real seconds between attempts
    * @param shinyChance chance a spawn is shiny
    */
   public record SimulationResult(
      List<SpeciesChance> results,
      int rarityTier,
      int biomeEligibleSpawnEntries,
      int conditionFilteredSpawnEntries,
      int extraConditionSpawnEntries,
      int unknownSpeciesSpawnEntries,
      double emptyAttemptChance,
      double secondsBetweenAttempts,
      double shinyChance
   ) {
      public double chanceOf(String speciesKey) {
         for (SpeciesChance chance : this.results) {
            if (chance.speciesKey().equals(speciesKey)) {
               return chance.chance();
            }
         }

         return 0.0;
      }
   }

   public record SpeciesChance(String displayName, String speciesKey, double chance, boolean hasExtraConditions, int spawnEntryCount) {
   }

   public record TargetedSimulationResult(SpeciesInfo target, SimulationResult simulation, SpawnEnvironmentProfile profile, double targetChance) {
   }
}
