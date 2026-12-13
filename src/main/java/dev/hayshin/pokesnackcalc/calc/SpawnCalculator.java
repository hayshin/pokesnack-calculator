package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SpawnCalculator {
   private static final List<String> BUCKETS = List.of("common", "uncommon", "rare", "ultrarare");
   private final DataIndex data;

   public SpawnCalculator(DataIndex data) {
      this.data = data;
   }

   public SpawnCalculator.SimulationResult simulate(BiomeMatcher biome, List<Seasoning> seasonings) {
      return this.simulate(biome, seasonings, null);
   }

   public SpawnCalculator.SimulationResult simulate(BiomeMatcher biome, List<Seasoning> seasonings, SpawnEnvironmentProfile value) {
      int total = seasonings.stream().mapToInt(item -> item.rarityTierBoost).sum();
      Map<String, List<SpawnCalculator.WeightedSpawn>> weightedSpawnsByKey = new LinkedHashMap<>();

      for (String text : BUCKETS) {
         weightedSpawnsByKey.put(text, new ArrayList<>());
      }

      int number = 0;
      int number2 = 0;
      int value2 = 0;
      int number3 = 0;
      Seasoning seasoning = seasonings.stream().filter(item -> item.kind == Seasoning.Kind.EV_FILTER).findFirst().orElse(null);
      Seasoning seasoning2 = seasonings.stream().filter(item -> item.kind == Seasoning.Kind.TYPE).findFirst().orElse(null);
      List<Seasoning> seasonings2 = seasonings.stream().filter(item -> item.kind == Seasoning.Kind.EGG_GROUP).toList();

      for (SpawnEntry entry2 : this.data.spawns()) {
         if (!"fishing".equals(entry2.context) && StructureSelectorPolicy.routeIsAvailable(entry2) && biome.satisfiesEntryBiome(entry2)) {
            number++;
            if (entry2.hasNonBiomeConditions()) {
               value2++;
            }

            if (value != null && !value.isCompatible(entry2)) {
               number2++;
            } else {
               SpeciesInfo species = this.data.species().get(entry2.speciesKey);
               if (species == null) {
                  species = this.data.findSpecies(entry2.speciesKey);
               }

               if (species == null) {
                  number3++;
               } else {
                  double weight2 = entry2.weight;

                  for (SpawnEntry.WeightMultiplier multiplier : entry2.weightMultipliers) {
                     if (biome.satisfiesConditionsBiomeOnly(multiplier.conditions(), multiplier.antiConditions())) {
                        if (value == null) {
                           boolean flag = multiplier.conditions().stream().anyMatch(SpawnCondition::hasNonBiomeConstraint)
                              || multiplier.antiConditions().stream().anyMatch(SpawnCondition::hasNonBiomeConstraint);
                           if (!flag) {
                              weight2 *= multiplier.multiplier();
                           }
                        } else {
                           boolean flag = multiplier.conditions().stream().allMatch(value::definitelySatisfies);
                           boolean flag2 = multiplier.antiConditions().stream().anyMatch(value::definitelySatisfies);
                           if (flag && !flag2) {
                              weight2 *= multiplier.multiplier();
                           }
                        }
                     }
                  }

                  SpeciesInfo.ResolvedTraits forSpawnString = species.resolveForSpawnString(entry2.pokemonExpression);
                  if (seasoning != null && !seasoning.matches(forSpawnString)) {
                     weight2 = 0.0;
                  }

                  if (weight2 > 0.0 && seasoning2 != null && seasoning2.matches(forSpawnString)) {
                     weight2 *= 10.0;
                  }

                  if (weight2 > 0.0) {
                     for (Seasoning seasoning3 : seasonings2) {
                        if (seasoning3.matches(forSpawnString)) {
                           weight2 *= 10.0;
                           break;
                        }
                     }
                  }

                  weight2 = Math.max(0.0, weight2);
                  String normalizeBucket = BucketOdds.normalizeBucket(entry2.bucket);
                  if (weightedSpawnsByKey.containsKey(normalizeBucket)) {
                     weightedSpawnsByKey.get(normalizeBucket).add(new SpawnCalculator.WeightedSpawn(entry2, species, weight2));
                  }
               }
            }
         }
      }

      double amount = 0.0;

      for (String text : BUCKETS) {
         if (weightedSpawnsByKey.get(text).stream().anyMatch(weightedSpawn -> weightedSpawn.weight > 0.0)) {
            amount += BucketOdds.oddsFor(text, total);
         }
      }

      Map<String, SpawnCalculator.MutableSpeciesChance> mutableSpeciesChanceByKey = new HashMap<>();
      if (amount > 0.0) {
         for (String text : BUCKETS) {
            List<SpawnCalculator.WeightedSpawn> weightedSpawns = weightedSpawnsByKey.get(text);
            double total2 = weightedSpawns.stream().mapToDouble(SpawnCalculator.WeightedSpawn::weight).sum();
            if (!(total2 <= 0.0)) {
               double amount2 = BucketOdds.oddsFor(text, total) / amount;

               for (SpawnCalculator.WeightedSpawn weightedSpawn : weightedSpawns) {
                  if (!(weightedSpawn.weight <= 0.0)) {
                     double amount3 = amount2 * weightedSpawn.weight / total2;
                     SpawnCalculator.MutableSpeciesChance mutableSpeciesChance = mutableSpeciesChanceByKey.computeIfAbsent(
                        weightedSpawn.info.key(), item -> new SpawnCalculator.MutableSpeciesChance(weightedSpawn.info.displayName(), weightedSpawn.info.key())
                     );
                     mutableSpeciesChance.chance += amount3;
                     mutableSpeciesChance.hasExtraConditions = mutableSpeciesChance.hasExtraConditions | weightedSpawn.entry.hasNonBiomeConditions();
                     mutableSpeciesChance.spawnEntryCount++;
                  }
               }
            }
         }
      }

      List<SpawnCalculator.SpeciesChance> speciesChances = mutableSpeciesChanceByKey.values()
         .stream()
         .map(mutableSpeciesChance -> new SpawnCalculator.SpeciesChance(mutableSpeciesChance.displayName, mutableSpeciesChance.speciesKey, mutableSpeciesChance.chance, mutableSpeciesChance.hasExtraConditions, mutableSpeciesChance.spawnEntryCount))
         .sorted(Comparator.comparingDouble(SpawnCalculator.SpeciesChance::chance).reversed().thenComparing(SpawnCalculator.SpeciesChance::displayName))
         .toList();
      return new SpawnCalculator.SimulationResult(speciesChances, total, number, number2, value2, number3);
   }

   public SpawnCalculator.TargetedSimulationResult simulateForTarget(BiomeMatcher biome, List<Seasoning> seasonings, String text) {
      return this.simulateForTarget(biome, seasonings, text, null, true);
   }

   public SpawnCalculator.TargetedSimulationResult simulateForTarget(BiomeMatcher biome, List<Seasoning> seasonings, String text, String value) {
      return this.simulateForTarget(biome, seasonings, text, value, true);
   }

   public SpawnCalculator.TargetedSimulationResult simulateForTarget(BiomeMatcher biome, List<Seasoning> seasonings, String text, String value, boolean flag) {
      SpeciesInfo species = this.data.findSpecies(text);
      if (species == null) {
         return new SpawnCalculator.TargetedSimulationResult(null, null, null, 0.0);
      }

      SpawnCalculator.TargetedSimulationResult targetResult = null;
      int number = Integer.MAX_VALUE;

      for (SpawnEntry entry2 : this.data.spawnsForSpecies(species.key(), value)) {
         if (!"fishing".equals(entry2.context)
            && StructureSelectorPolicy.routeIsAvailable(entry2)
            && biome.satisfiesEntryBiome(entry2)
            && HabitatPolicy.allows(biome, entry2, flag)) {
            SpawnEnvironmentProfile fromTarget = SpawnEnvironmentProfile.fromTarget(entry2);
            SpawnCalculator.SimulationResult simulate = this.simulate(biome, seasonings, fromTarget);
            double chanceFrom = chanceFrom(simulate, species.key());
            int rank = HabitatPolicy.rank(biome, entry2);
            if (targetResult == null || (flag && rank != number ? rank <= number : chanceFrom > targetResult.targetChance())) {
               targetResult = new SpawnCalculator.TargetedSimulationResult(species, simulate, fromTarget, chanceFrom);
               number = rank;
            }
         }
      }

      return targetResult == null ? new SpawnCalculator.TargetedSimulationResult(species, null, null, 0.0) : targetResult;
   }

   public double chanceForTarget(BiomeMatcher biome, List<Seasoning> seasonings, String text) {
      return this.simulateForTarget(biome, seasonings, text, null, true).targetChance();
   }

   private static double chanceFrom(SpawnCalculator.SimulationResult value, String text) {
      for (SpawnCalculator.SpeciesChance speciesChance : value.results()) {
         if (speciesChance.speciesKey.equals(text)) {
            return speciesChance.chance;
         }
      }

      return 0.0;
   }

   private static final class MutableSpeciesChance {
      final String displayName;
      final String speciesKey;
      double chance;
      boolean hasExtraConditions;
      int spawnEntryCount;

      MutableSpeciesChance(String displayName, String speciesKey) {
         this.displayName = displayName;
         this.speciesKey = speciesKey;
      }
   }

   public record SimulationResult(
      List<SpawnCalculator.SpeciesChance> results,
      int rarityTier,
      int biomeEligibleSpawnEntries,
      int conditionFilteredSpawnEntries,
      int extraConditionSpawnEntries,
      int unknownSpeciesSpawnEntries
   ) {
   }

   public record SpeciesChance(String displayName, String speciesKey, double chance, boolean hasExtraConditions, int spawnEntryCount) {
   }

   public record TargetedSimulationResult(SpeciesInfo target, SpawnCalculator.SimulationResult simulation, SpawnEnvironmentProfile profile, double targetChance) {
   }

   private record WeightedSpawn(SpawnEntry entry, SpeciesInfo info, double weight) {
   }
}
