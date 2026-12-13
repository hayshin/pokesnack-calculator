package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A snack's seasonings with everything the spawn math needs precomputed: the raw effect list, the rarity tier,
 * the bucket odds, the shiny chance and the average time between spawn attempts.
 */
public final class SnackRecipe {
   private final List<Seasoning> seasonings;
   private final List<BaitEffect> effects;
   private final int rarityTier;
   private final double[] bucketOdds;
   private final double shinyChance;
   private final double secondsBetweenAttempts;

   private SnackRecipe(List<Seasoning> seasonings, SnackConfig config) {
      this.seasonings = List.copyOf(seasonings);
      this.effects = Seasoning.effectsOf(this.seasonings);
      this.rarityTier = SnackMechanics.rarityTier(this.effects);
      Map<String, Double> odds = SnackMechanics.bucketOdds(config.pokeSnackBuckets(), this.rarityTier);
      this.bucketOdds = odds.values().stream().mapToDouble(Double::doubleValue).toArray();
      this.shinyChance = SnackMechanics.shinyChance(this.effects, config.shinyRate());
      this.secondsBetweenAttempts = SnackMechanics.secondsBetweenAttempts(this.effects);
   }

   public static SnackRecipe of(List<Seasoning> seasonings) {
      return new SnackRecipe(seasonings, SnackConfig.current());
   }

   public static SnackRecipe of(List<Seasoning> seasonings, SnackConfig config) {
      return new SnackRecipe(seasonings, config);
   }

   public List<Seasoning> seasonings() {
      return this.seasonings;
   }

   public List<BaitEffect> effects() {
      return this.effects;
   }

   public int rarityTier() {
      return this.rarityTier;
   }

   /** Probability of each rarity bucket, in {@link SnackBuckets} order. */
   public double bucketOdds(int bucketIndex) {
      return this.bucketOdds[bucketIndex];
   }

   public double shinyChance() {
      return this.shinyChance;
   }

   public double secondsBetweenAttempts() {
      return this.secondsBetweenAttempts;
   }

   /** SpawnBaitInfluence's factor on a spawn's weight for a Pokémon with these traits. */
   public double weightFactor(SpeciesInfo.ResolvedTraits traits) {
      return SnackMechanics.weightFactor(this.effects, traits);
   }

   /**
    * Chance that one spawn attempt produces the target. A bucket picked with no spawn left in it produces nothing,
    * so those buckets count as failed attempts rather than being renormalized away.
    *
    * @param totalWeights summed weight of every eligible spawn per bucket
    * @param targetWeights summed weight of the target's spawns per bucket
    */
   public double chancePerAttempt(double[] totalWeights, double[] targetWeights) {
      double chance = 0.0;
      for (int bucket = 0; bucket < this.bucketOdds.length; bucket++) {
         if (totalWeights[bucket] > 0.0 && targetWeights[bucket] > 0.0) {
            chance += this.bucketOdds[bucket] * targetWeights[bucket] / totalWeights[bucket];
         }
      }

      return chance;
   }

   /** Chance that one attempt spawns nothing because the picked bucket has no eligible spawn. */
   public double emptyAttemptChance(double[] totalWeights) {
      double empty = 0.0;
      for (int bucket = 0; bucket < this.bucketOdds.length; bucket++) {
         if (totalWeights[bucket] <= 0.0) {
            empty += this.bucketOdds[bucket];
         }
      }

      return empty;
   }

   /**
    * The ranking objective: expected wanted spawns per hour. A wanted spawn is the target, or a shiny target in
    * shiny mode.
    */
   public double spawnsPerHour(double chancePerAttempt, boolean shinyMode) {
      double perAttempt = shinyMode ? chancePerAttempt * this.shinyChance : chancePerAttempt;
      return this.secondsBetweenAttempts <= 0.0 ? 0.0 : perAttempt * 3600.0 / this.secondsBetweenAttempts;
   }

   /** Ingredients sorted for display and as a stable identity: EV, typing, egg group, rarity, shiny, bite, rest. */
   public static List<Seasoning> normalize(List<Seasoning> seasonings) {
      List<Seasoning> sorted = new ArrayList<>(seasonings);
      sorted.sort(Comparator.comparingInt((Seasoning seasoning) -> seasoning.kind == Seasoning.Kind.NONE ? Integer.MAX_VALUE : seasoning.kind.ordinal())
         .thenComparing(Seasoning::name));
      return List.copyOf(sorted);
   }

   /** An order-independent key for a multiset of ingredients. */
   public static String key(List<Seasoning> seasonings) {
      return seasonings.stream().map(Seasoning::name).sorted().collect(Collectors.joining("+"));
   }

   @Override
   public String toString() {
      return String.format(Locale.ROOT, "%s tier=%d", this.seasonings, this.rarityTier);
   }
}
