package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Cobblemon 1.8's Poké Snack math, ported one-to-one so results match the game. Each method names the Cobblemon
 * source it mirrors.
 */
public final class SnackMechanics {
   public static final String EV = "cobblemon:ev";
   public static final String TYPING = "cobblemon:typing";
   public static final String EGG_GROUP = "cobblemon:egg_group";
   public static final String RARITY_BUCKET = "cobblemon:rarity_bucket";
   public static final String SHINY_REROLL = "cobblemon:shiny_reroll";
   public static final String BITE_TIME = "cobblemon:bite_time";

   /** PokeSnackBlockEntity.RANDOM_TICKS_BETWEEN_SPAWNS. */
   public static final double RANDOM_TICKS_BETWEEN_SPAWNS = 2.0;
   /** PokeSnackBlockEntity.RADIUS: spawn positions are searched this far from the snack in every direction. */
   public static final int SNACK_RADIUS = 8;
   /** Average game ticks between two random ticks of one block at the default randomTickSpeed of 3. */
   public static final double GAME_TICKS_PER_RANDOM_TICK = 4096.0 / 3.0;

   /** PokeSnackSpawnerFactory: BucketNormalizingInfluence(firstTier = 1.2, gradient = 0.2). */
   private static final double FIRST_TIER = 1.2;
   private static final double GRADIENT = 0.2;

   private SnackMechanics() {
   }

   /** SpawnBaitUtils.mergeEffects: group by (type, subcategory), sum chance (max 1) and value (rounded up). */
   public static List<BaitEffect> merge(List<BaitEffect> effects) {
      Map<List<String>, double[]> totals = new LinkedHashMap<>();
      Map<List<String>, BaitEffect> first = new LinkedHashMap<>();
      for (BaitEffect effect : effects) {
         List<String> key = new ArrayList<>(2);
         key.add(effect.type());
         key.add(effect.subcategory());
         double[] sum = totals.computeIfAbsent(key, k -> new double[2]);
         sum[0] += effect.chance();
         sum[1] += effect.value();
         first.putIfAbsent(key, effect);
      }

      List<BaitEffect> merged = new ArrayList<>();
      totals.forEach((key, sum) -> merged.add(new BaitEffect(key.get(0), key.get(1), Math.min(1.0, sum[0]), Math.ceil(sum[1]))));
      return merged;
   }

   /** PokeSnackSpawnerFactory: the lure tier is the plain sum of every rarity_bucket value in the snack. */
   public static int rarityTier(List<BaitEffect> effects) {
      return (int)effects.stream().filter(effect -> RARITY_BUCKET.equals(effect.type())).mapToDouble(BaitEffect::value).sum();
   }

   /**
    * BucketNormalizingInfluence.affectBucketWeights: each bucket weight w becomes w^(1/f) with
    * f = 1.2 + 0.2·(tier − 1), then the weights are normalized. Tier 0 leaves the base weights unchanged.
    *
    * @return bucket name to probability (sums to 1), in the order of {@code baseWeights}
    */
   public static Map<String, Double> bucketOdds(Map<String, Double> baseWeights, int tier) {
      return bucketOdds(baseWeights, tier, FIRST_TIER, GRADIENT);
   }

   /** {@link #bucketOdds(Map, int)} with the influence's own firstTier and gradient. */
   static Map<String, Double> bucketOdds(Map<String, Double> baseWeights, int tier, double firstTier, double gradient) {
      Map<String, Double> weights = new LinkedHashMap<>();
      double factor = firstTier + gradient * (tier - 1);
      baseWeights.forEach((bucket, weight) -> weights.put(bucket, tier <= 0 ? weight : Math.pow(weight, 1.0 / factor)));
      double total = weights.values().stream().mapToDouble(Double::doubleValue).sum();
      Map<String, Double> odds = new LinkedHashMap<>();
      weights.forEach((bucket, weight) -> odds.put(bucket, total <= 0.0 ? 0.0 : weight / total));
      return odds;
   }

   /**
    * SpawnBaitInfluence.affectWeight: the factor a snack applies to one spawn's weight.
    *
    * <ul>
    *   <li>EV: uses the first EV effect; a Pokémon that yields none of that stat gets weight 0.</li>
    *   <li>Typing: uses the first typing effect; a matching Pokémon's weight is multiplied by its value.</li>
    *   <li>Egg group: the first egg-group effect whose group the Pokémon has multiplies by its value.</li>
    * </ul>
    * Typing and egg group only apply while the weight is still above zero.
    */
   public static double weightFactor(List<BaitEffect> effects, SpeciesInfo.ResolvedTraits traits) {
      return WeightBias.of(effects).factor(traits);
   }

   /**
    * {@link #weightFactor}'s inputs, read from a snack's effects once so the per-spawn check only compares strings.
    *
    * @param evStat the first EV effect's stat; null with {@code evRequired} means the stat is unknown and every spawn gets 0
    * @param type the first typing effect's type, lowercased, or null
    * @param eggGroups egg-group keys in effect order, each with its multiplier
    */
   public record WeightBias(boolean evRequired, String evStat, String type, double typeMultiplier, List<Map.Entry<String, Double>> eggGroups) {
      public static WeightBias of(List<BaitEffect> effects) {
         BaitEffect ev = first(effects, EV);
         BaitEffect typing = first(effects, TYPING);
         boolean hasType = typing != null && typing.subcategoryPath() != null;
         List<Map.Entry<String, Double>> eggGroups = new ArrayList<>();
         for (BaitEffect effect : effects) {
            if (EGG_GROUP.equals(effect.type()) && effect.subcategoryPath() != null) {
               eggGroups.add(Map.entry(eggGroupKey(effect.subcategoryPath()), effect.value()));
            }
         }

         return new WeightBias(
            ev != null,
            ev == null ? null : statFromBaitKey(ev.subcategoryPath()),
            hasType ? typing.subcategoryPath().toLowerCase(Locale.ROOT) : null,
            hasType ? typing.value() : 1.0,
            List.copyOf(eggGroups)
         );
      }

      public double factor(SpeciesInfo.ResolvedTraits traits) {
         if (traits == null) {
            return this.evRequired ? 0.0 : 1.0;
         }

         if (this.evRequired && (this.evStat == null || traits.evYieldFor(this.evStat) <= 0)) {
            return 0.0;
         }

         double factor = this.type != null && traits.hasType(this.type) ? this.typeMultiplier : 1.0;
         if (factor > 0.0) {
            for (Map.Entry<String, Double> eggGroup : this.eggGroups) {
               if (traits.hasEggGroup(eggGroup.getKey())) {
                  factor *= eggGroup.getValue();
                  break;
               }
            }
         }

         return factor;
      }
   }

   /**
    * Chance that a snack spawn is shiny: the natural roll (1/shinyRate) or FishingSpawnCause.shinyReroll, which
    * fires with the merged effect's chance and succeeds when nextInt(0, shinyRate + 1) ≤ value.
    */
   public static double shinyChance(List<BaitEffect> effects, double shinyRate) {
      if (shinyRate <= 0.0) {
         return 0.0;
      }

      double natural = Math.min(1.0, 1.0 / shinyRate);
      double reroll = 0.0;
      for (BaitEffect effect : merge(effects)) {
         if (SHINY_REROLL.equals(effect.type())) {
            double rerollHits = Math.min(1.0, (Math.floor(effect.value()) + 1.0) / (Math.floor(shinyRate) + 1.0));
            reroll = effect.chance() * rerollHits;
         }
      }

      return 1.0 - (1.0 - natural) * (1.0 - reroll);
   }

   /**
    * PokeSnackBlockEntity.getRandomTicksBetweenSpawns: one bite_time effect (from the unmerged list) is picked at
    * random each time; when its chance passes the threshold is 2·(1 − value) random ticks, never below 1.
    *
    * <p>randomTick() decrements the countdown by one and spawns once it is ≤ 0, so the real wait is the threshold
    * rounded up: any value below 0.5 (threshold above 1) still waits 2 random ticks and gives no speed-up.
    */
   public static double expectedRandomTicksBetweenAttempts(List<BaitEffect> effects) {
      List<BaitEffect> biteEffects = effects.stream().filter(effect -> BITE_TIME.equals(effect.type())).toList();
      if (biteEffects.isEmpty()) {
         return RANDOM_TICKS_BETWEEN_SPAWNS;
      }

      double total = 0.0;
      for (BaitEffect effect : biteEffects) {
         double chance = Math.max(0.0, Math.min(1.0, effect.chance()));
         total += chance * randomTicksWaited(1.0F - (float)effect.value()) + (1.0 - chance) * randomTicksWaited(1.0F);
      }

      return total / biteEffects.size();
   }

   /** Whole random ticks until the countdown started at max(1, 2·multiplier) reaches zero (Float math, as in game). */
   static int randomTicksWaited(float biteTimeMultiplier) {
      float threshold = Math.max(1.0F, (float)RANDOM_TICKS_BETWEEN_SPAWNS * biteTimeMultiplier);
      return (int)Math.ceil(threshold);
   }

   /** Average real seconds between spawn attempts at 20 game ticks per second. */
   public static double secondsBetweenAttempts(List<BaitEffect> effects) {
      return expectedRandomTicksBetweenAttempts(effects) * GAME_TICKS_PER_RANDOM_TICK / 20.0;
   }

   /** Cobblemon's Stats.getStat keys (hp, atk, def, spa, spd, spe and full names) to SpeciesInfo stat names. */
   public static String statFromBaitKey(String key) {
      if (key == null) {
         return null;
      }

      return switch (key.toLowerCase(Locale.ROOT)) {
         case "hp" -> "hp";
         case "atk", "attack" -> "attack";
         case "def", "defense", "defence" -> "defence";
         case "spa", "special_attack" -> "special_attack";
         case "spd", "special_defence", "special_defense" -> "special_defence";
         case "spe", "speed" -> "speed";
         default -> null;
      };
   }

   /** EggGroup.fromIdentifier normalization: lowercase, spaces and hyphens to underscores. */
   public static String eggGroupKey(String identifier) {
      return identifier.toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
   }

   public static BaitEffect first(List<BaitEffect> effects, String type) {
      for (BaitEffect effect : effects) {
         if (Objects.equals(type, effect.type())) {
            return effect;
         }
      }

      return null;
   }
}
