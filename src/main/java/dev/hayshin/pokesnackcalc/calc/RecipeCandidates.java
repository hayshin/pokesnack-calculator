package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/** Lists the snacks worth evaluating for a target, so the optimizers don't try every possible triple. */
public final class RecipeCandidates {
   private RecipeCandidates() {
   }

   /**
    * What the user asked the optimizer for.
    *
    * @param practicalHabitats prefer routes that match the biome's main habitat
    * @param shinyMode rank by shiny targets per hour instead of targets per hour
    * @param excludedItems ingredient item ids never to use
    * @param onlyItems when non-null, only these ingredient item ids may be used (for "only ingredients I own")
    */
   public record Options(boolean practicalHabitats, boolean shinyMode, Set<String> excludedItems, Set<String> onlyItems) {
      public Options {
         excludedItems = excludedItems == null ? Set.of() : Set.copyOf(excludedItems);
         onlyItems = onlyItems == null ? null : Set.copyOf(onlyItems);
      }

      public static Options defaults() {
         return new Options(true, false, Set.of(), null);
      }

      public boolean allows(Seasoning seasoning) {
         if (seasoning == Seasoning.NONE) {
            return true;
         }

         return !this.excludedItems.contains(seasoning.itemId()) && (this.onlyItems == null || this.onlyItems.contains(seasoning.itemId()));
      }

      /** A stable string for cache keys. */
      public String cacheKey() {
         return "habitat=" + this.practicalHabitats
            + ":shiny=" + this.shinyMode
            + ":exclude=" + this.excludedItems.stream().sorted().toList()
            + ":only=" + (this.onlyItems == null ? "*" : this.onlyItems.stream().sorted().toList().toString());
      }
   }

   /**
    * Every useful multiset of three ingredients (empty slots allowed) for a target with any of these traits.
    *
    * <p>An ingredient is useful when it raises the rarity tier, favors the target (EV, typing or egg group), speeds
    * up bites, or (in shiny mode) adds shiny rerolls. Recipes keep at most one EV and one typing ingredient: only the
    * first of each counts in game, and a second one could only replace the first. Among ingredients that only speed
    * up bites, just the fastest is kept, since a slower one in the same snack only dilutes it.
    */
   public static List<List<Seasoning>> forTraits(Collection<SpeciesInfo.ResolvedTraits> traits, Options options) {
      return forTraits(traits, options, Seasoning::biteSpeedup, false);
   }

   /**
    * Candidates for Poké Bait: bite speed is measured on the Poké Rod's wait instead of the snack's, and ingredients
    * that raise the chance a bite is a Pokémon count as useful.
    */
   public static List<List<Seasoning>> forFishing(
      Collection<SpeciesInfo.ResolvedTraits> traits, Options options, ToDoubleFunction<List<Seasoning>> biteSpeedup
   ) {
      return forTraits(traits, options, biteSpeedup, true);
   }

   private static List<List<Seasoning>> forTraits(
      Collection<SpeciesInfo.ResolvedTraits> traits, Options options, ToDoubleFunction<List<Seasoning>> biteSpeedup, boolean fishing
   ) {
      List<Seasoning> pool = new ArrayList<>();
      pool.add(Seasoning.NONE);
      Seasoning fastestBite = null;
      double fastestSpeedup = 0.0;
      // Ingredients with identical effects (golden carrot and glistering melon) are interchangeable; keep the first.
      Set<List<dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect>> seenEffects = new java.util.HashSet<>();

      for (Seasoning seasoning : Seasoning.values()) {
         if (seasoning == Seasoning.NONE || !options.allows(seasoning)) {
            continue;
         }

         if (seasoning.onlySpeedsUpBites()) {
            double speedup = biteSpeedup.applyAsDouble(List.of(seasoning));
            if (speedup > fastestSpeedup) {
               fastestBite = seasoning;
               fastestSpeedup = speedup;
            }

            continue;
         }

         boolean favorsTarget = traits.stream().anyMatch(seasoning::matches);
         boolean filtersOthers = seasoning.has(SnackMechanics.EV) || seasoning.has(SnackMechanics.TYPING) || seasoning.has(SnackMechanics.EGG_GROUP);
         boolean useful = favorsTarget
            || seasoning.has(SnackMechanics.RARITY_BUCKET)
            || options.shinyMode() && seasoning.has(SnackMechanics.SHINY_REROLL)
            || fishing && seasoning.has(FishingMechanics.POKEMON_CHANCE)
            || !filtersOthers && seasoning.has(SnackMechanics.BITE_TIME) && biteSpeedup.applyAsDouble(List.of(seasoning)) > 0.0;
         if (useful && (favorsTarget || !filtersOthers) && seenEffects.add(seasoning.effects())) {
            pool.add(seasoning);
         }
      }

      if (fastestBite != null) {
         pool.add(fastestBite);
      }

      Map<String, List<Seasoning>> recipes = new LinkedHashMap<>();
      for (int i = 0; i < pool.size(); i++) {
         for (int j = i; j < pool.size(); j++) {
            for (int k = j; k < pool.size(); k++) {
               List<Seasoning> recipe = List.of(pool.get(i), pool.get(j), pool.get(k));
               if (count(recipe, SnackMechanics.EV) <= 1 && count(recipe, SnackMechanics.TYPING) <= 1) {
                  recipes.putIfAbsent(SnackRecipe.key(recipe), SnackRecipe.normalize(recipe));
               }
            }
         }
      }

      List<List<Seasoning>> sorted = new ArrayList<>(recipes.values());
      sorted.sort(Comparator.comparing(SnackRecipe::key));
      return sorted;
   }

   private static int count(List<Seasoning> recipe, String effectType) {
      int count = 0;
      for (Seasoning seasoning : recipe) {
         if (seasoning.has(effectType)) {
            count++;
         }
      }

      return count;
   }
}
