package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.List;
import java.util.Map;

/**
 * What goes on the Poké Rod, with everything the fishing math needs precomputed for one rod setup.
 *
 * <p>Cooked Poké Bait carries its seasonings' bait effects (same {@code spawn_bait} processor as the snack); a raw
 * item on the rod carries its own effects. Either way the effect list is {@link Seasoning#effectsOf}, so a raw item
 * is a one-seasoning recipe with {@code cooked = false}. No ingredient at all is an empty hook.
 */
public final class BaitRecipe {
   private final List<Seasoning> seasonings;
   private final boolean cooked;
   private final int bucketTier;
   private final double[] bucketOdds;
   private final double pokemonChance;
   private final double shinyChance;
   private final double secondsPerBite;
   private final SnackMechanics.WeightBias weightBias;

   private BaitRecipe(List<Seasoning> seasonings, boolean cooked, RodSetup rod, SnackConfig config) {
      this.seasonings = SnackRecipe.normalize(seasonings);
      this.cooked = cooked;
      List<BaitEffect> effects = Seasoning.effectsOf(this.seasonings);
      this.bucketTier = FishingMechanics.bucketTier(effects, rod.luckOfTheSea());
      Map<String, Double> odds = FishingMechanics.bucketOdds(config.fishingBuckets(), this.bucketTier);
      this.bucketOdds = odds.values().stream().mapToDouble(Double::doubleValue).toArray();
      this.pokemonChance = FishingMechanics.pokemonChance(effects);
      this.shinyChance = SnackMechanics.shinyChance(effects, config.shinyRate());
      this.secondsPerBite = FishingMechanics.secondsPerBite(effects, rod.lure());
      this.weightBias = SnackMechanics.WeightBias.of(effects);
   }

   public static BaitRecipe cooked(List<Seasoning> seasonings, RodSetup rod) {
      return new BaitRecipe(seasonings, true, rod, SnackConfig.current());
   }

   public static BaitRecipe raw(Seasoning item, RodSetup rod) {
      return new BaitRecipe(List.of(item), false, rod, SnackConfig.current());
   }

   public static BaitRecipe of(List<Seasoning> seasonings, boolean cooked, RodSetup rod, SnackConfig config) {
      return new BaitRecipe(seasonings, cooked, rod, config);
   }

   /** Ingredients in display order; NONE fills empty slots of cooked bait. */
   public List<Seasoning> seasonings() {
      return this.seasonings;
   }

   public List<Seasoning> ingredients() {
      return this.seasonings.stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).toList();
   }

   /** True for Poké Bait from the campfire pot, false for a raw item (or nothing) put straight on the rod. */
   public boolean cooked() {
      return this.cooked;
   }

   public boolean isEmptyHook() {
      return !this.cooked && this.ingredients().isEmpty();
   }

   public int bucketTier() {
      return this.bucketTier;
   }

   public double pokemonChance() {
      return this.pokemonChance;
   }

   public double shinyChance() {
      return this.shinyChance;
   }

   public double secondsPerBite() {
      return this.secondsPerBite;
   }

   public double weightFactor(SpeciesInfo.ResolvedTraits traits) {
      return this.weightBias.factor(traits);
   }

   /**
    * Chance that one bite is the target: the bite must be a Pokémon, then the bucket and weight rolls must pick the
    * target. A bucket with nothing eligible in it gives no Pokémon.
    */
   public double chancePerBite(double[] totalWeights, double[] targetWeights) {
      double chance = 0.0;
      for (int bucket = 0; bucket < this.bucketOdds.length; bucket++) {
         if (totalWeights[bucket] > 0.0 && targetWeights[bucket] > 0.0) {
            chance += this.bucketOdds[bucket] * targetWeights[bucket] / totalWeights[bucket];
         }
      }

      return chance * this.pokemonChance;
   }

   /** Expected wanted bites per hour: the target, or a shiny target in shiny mode. */
   public double catchesPerHour(double chancePerBite, boolean shinyMode) {
      double perBite = shinyMode ? chancePerBite * this.shinyChance : chancePerBite;
      return this.secondsPerBite <= 0.0 ? 0.0 : perBite * 3600.0 / this.secondsPerBite;
   }

   public String key() {
      return (this.cooked ? "bait:" : "raw:") + SnackRecipe.key(this.seasonings);
   }

   /**
    * The Poké Rod used for fishing.
    *
    * @param rodId the rod's id, such as {@code cobblemon:poke_rod}; null when no rod is held
    * @param lure Lure enchantment level: shortens the wait and decides minLureLevel/maxLureLevel routes
    * @param luckOfTheSea Luck of the Sea level: adds rarity tiers
    */
   public record RodSetup(String rodId, int lure, int luckOfTheSea) {
      public static final RodSetup NONE = new RodSetup(null, 0, 0);

      public RodSetup {
         lure = Math.max(0, lure);
         luckOfTheSea = Math.max(0, luckOfTheSea);
      }

      public RodSetup withLure(int level) {
         return new RodSetup(this.rodId, level, this.luckOfTheSea);
      }

      public String cacheKey() {
         return this.rodId + ":lure=" + this.lure + ":luck=" + this.luckOfTheSea;
      }
   }
}
