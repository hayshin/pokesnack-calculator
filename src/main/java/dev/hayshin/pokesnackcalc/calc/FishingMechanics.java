package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import java.util.List;
import java.util.Map;

/**
 * Cobblemon 1.8's Poké Rod fishing math, ported one-to-one so bait results match the game. Each method names the
 * Cobblemon source it mirrors. Spawn-weight bias and shiny rerolls are shared with the snack and live in
 * {@link SnackMechanics}.
 */
public final class FishingMechanics {
   public static final String POKEMON_CHANCE = "cobblemon:pokemon_chance";

   /** PokeRodFishingBobberEntity.pokemonSpawnChance: percent threshold for a bite to be a Pokémon, not an item. */
   public static final int DEFAULT_POKEMON_SPAWN_CHANCE = 85;
   /** tickFishingLogic: waitCountdown = Mth.nextInt(random, 100, 600) when the bobber settles. */
   static final int MIN_WAIT_TICKS = 100;
   static final int MAX_WAIT_TICKS = 600;
   /** tickFishingLogic: fishTravelCountdown = Mth.nextInt(random, 20, 80) once the wait is over; the mean is 50. */
   static final double MEAN_TRAVEL_TICKS = 50.0;

   /** BucketNormalizingInfluence's default parameters, which FishingSpawnerFactory leaves unchanged. */
   private static final double FIRST_TIER = 1.29;
   private static final double GRADIENT = 0.2;

   private FishingMechanics() {
   }

   /**
    * FishingSpawnerFactory: BucketNormalizingInfluence(tier = lureLevel + luckOfTheSeaLevel), where lureLevel is the
    * bobber's "stackedLureTier", the plain sum of every rarity_bucket value on the bait.
    */
   public static int bucketTier(List<BaitEffect> effects, int luckOfTheSea) {
      return SnackMechanics.rarityTier(effects) + Math.max(0, luckOfTheSea);
   }

   /** BucketNormalizingInfluence.affectBucketWeights with firstTier 1.29 and gradient 0.2. */
   public static Map<String, Double> bucketOdds(Map<String, Double> baseWeights, int tier) {
      return SnackMechanics.bucketOdds(baseWeights, tier, FIRST_TIER, GRADIENT);
   }

   /**
    * PokeRodFishingBobberEntity.getPokemonSpawnChance and the roll {@code Mth.nextInt(random, 0, 100) < chance}: one
    * pokemon_chance effect is picked at random; an effect chance in [0, 100] becomes {@code (int)(chance·100)},
    * otherwise the rod default of 85 is used.
    *
    * @return chance that a bite is a Pokémon rather than an item
    */
   public static double pokemonChance(List<BaitEffect> effects) {
      List<BaitEffect> chanceEffects = effects.stream().filter(effect -> POKEMON_CHANCE.equals(effect.type())).toList();
      if (chanceEffects.isEmpty()) {
         return rollPasses(DEFAULT_POKEMON_SPAWN_CHANCE);
      }

      double total = 0.0;
      for (BaitEffect effect : chanceEffects) {
         double chance = effect.chance();
         int threshold = chance >= 0.0 && chance <= 100.0 ? (int)(chance * 100.0) : DEFAULT_POKEMON_SPAWN_CHANCE;
         total += rollPasses(threshold);
      }

      return total / chanceEffects.size();
   }

   /** P(nextInt(0, 100) inclusive < threshold). */
   private static double rollPasses(int threshold) {
      return Math.max(0, Math.min(101, threshold)) / 101.0;
   }

   /**
    * Mean game ticks from the bobber settling to a bite.
    *
    * <ul>
    *   <li>waitCountdown is uniform in [100, 600];</li>
    *   <li>alterBiteTimeAttempt picks one bite_time effect at random (unmerged list); when its chance passes the
    *       countdown becomes {@code (int)(w − w·value)}, at least 1;</li>
    *   <li>each tick removes {@code 1 + lureLevel} (rain and a covered sky shift the 1, not modelled);</li>
    *   <li>then the fish travels for 20–80 ticks.</li>
    * </ul>
    */
   public static double expectedTicksPerBite(List<BaitEffect> effects, int lureLevel) {
      List<BaitEffect> biteEffects = effects.stream().filter(effect -> SnackMechanics.BITE_TIME.equals(effect.type())).toList();
      int perTick = 1 + Math.max(0, lureLevel);
      double total = 0.0;
      for (int wait = MIN_WAIT_TICKS; wait <= MAX_WAIT_TICKS; wait++) {
         double ticks;
         if (biteEffects.isEmpty()) {
            ticks = ticksToZero(wait, perTick);
         } else {
            ticks = 0.0;
            for (BaitEffect effect : biteEffects) {
               double chance = Math.max(0.0, Math.min(1.0, effect.chance()));
               ticks += chance * ticksToZero(reducedWait(wait, effect.value()), perTick) + (1.0 - chance) * ticksToZero(wait, perTick);
            }

            ticks /= biteEffects.size();
         }

         total += ticks;
      }

      return total / (MAX_WAIT_TICKS - MIN_WAIT_TICKS + 1) + MEAN_TRAVEL_TICKS;
   }

   /** alterBiteTimeAttempt: (int)(w − w·value), or 1 when that is not positive. */
   static int reducedWait(int wait, double value) {
      double reduced = wait - wait * value;
      return reduced <= 0.0 ? 1 : (int)reduced;
   }

   private static int ticksToZero(int wait, int perTick) {
      return (wait + perTick - 1) / perTick;
   }

   /** Mean real seconds per bite at 20 game ticks per second, not counting reeling in and recasting. */
   public static double secondsPerBite(List<BaitEffect> effects, int lureLevel) {
      return expectedTicksPerBite(effects, lureLevel) / 20.0;
   }

   /** Fraction of waiting time a bait saves compared to an empty hook on the same rod. */
   public static double biteSpeedup(List<BaitEffect> effects, int lureLevel) {
      double plain = expectedTicksPerBite(List.of(), lureLevel);
      return plain <= 0.0 ? 0.0 : Math.max(0.0, 1.0 - expectedTicksPerBite(effects, lureLevel) / plain);
   }
}
