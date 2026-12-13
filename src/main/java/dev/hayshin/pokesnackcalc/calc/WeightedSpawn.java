package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.List;

/**
 * One competing spawn in a scenario: its bucket, its weight before the snack's bias, whether it's the target, and
 * the traits the snack's bias reads.
 */
record WeightedSpawn(int bucket, double baseWeight, boolean target, SpeciesInfo.ResolvedTraits traits) {
   /** Chance per attempt that {@code recipe} spawns the target among {@code spawns}. */
   static double chanceFor(SnackRecipe recipe, List<WeightedSpawn> spawns) {
      int bucketCount = SnackBuckets.count();
      double[] totalWeights = new double[bucketCount];
      double[] targetWeights = new double[bucketCount];
      for (WeightedSpawn spawn : spawns) {
         double weight = spawn.baseWeight * recipe.weightFactor(spawn.traits);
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
