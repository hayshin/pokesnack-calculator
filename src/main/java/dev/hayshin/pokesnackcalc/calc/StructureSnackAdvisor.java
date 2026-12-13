package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * A rule-of-thumb snack for structure routes when {@link StructureEstimateOptimizer} has no biome to evaluate.
 * It can't weigh competitors, so it stacks the ingredients that favor the target and fills the rest with rarity
 * (rare targets), shiny rerolls (shiny mode) or the fastest bite ingredient.
 */
public final class StructureSnackAdvisor {
   private StructureSnackAdvisor() {
   }

   public static List<Seasoning> recommend(SpeciesInfo species, List<SpawnEntry> routes, RecipeCandidates.Options options) {
      if (species == null || routes == null || routes.isEmpty()) {
         return List.of();
      }

      SpeciesInfo.ResolvedTraits traits = species.resolveForSpawnString(routes.get(0).pokemonExpression);
      List<Seasoning> allowed = new ArrayList<>();
      for (Seasoning seasoning : Seasoning.values()) {
         if (seasoning != Seasoning.NONE && options.allows(seasoning)) {
            allowed.add(seasoning);
         }
      }

      List<Seasoning> recipe = new ArrayList<>(3);
      Seasoning typing = best(allowed, s -> s.has(SnackMechanics.TYPING) && s.matches(traits), s -> typingScore(s, traits));
      Seasoning eggGroup = best(allowed, s -> s.has(SnackMechanics.EGG_GROUP) && !s.has(SnackMechanics.TYPING) && s.matches(traits), s -> maxValue(s, SnackMechanics.EGG_GROUP));
      Seasoning ev = best(allowed, s -> s.has(SnackMechanics.EV) && s.matches(traits), s -> evYield(s, traits));
      Seasoning shiny = best(allowed, s -> s.has(SnackMechanics.SHINY_REROLL), s -> Seasoning.shinyChance(List.of(s)));
      Seasoning rarity = best(allowed, s -> s.has(SnackMechanics.RARITY_BUCKET), s -> SnackMechanics.rarityTier(s.effects()));
      Seasoning bite = best(allowed, Seasoning::onlySpeedsUpBites, s -> Seasoning.biteSpeedup(List.of(s)));
      boolean rareTarget = routes.stream().anyMatch(route -> SnackBuckets.indexOf(route.bucket) > 0);

      add(recipe, typing != null ? typing : eggGroup);
      if (options.shinyMode()) {
         add(recipe, shiny);
         add(recipe, shiny);
      } else {
         add(recipe, eggGroup);
         add(recipe, ev);
      }

      add(recipe, rareTarget ? rarity : bite);
      add(recipe, rareTarget ? bite : rarity);
      while (recipe.size() < 3) {
         recipe.add(Seasoning.NONE);
      }

      return SnackRecipe.normalize(recipe);
   }

   /** Adds the ingredient if there is room; shiny ingredients may repeat, others may not. */
   private static void add(List<Seasoning> recipe, Seasoning seasoning) {
      if (seasoning != null && recipe.size() < 3 && (seasoning.has(SnackMechanics.SHINY_REROLL) || !recipe.contains(seasoning))) {
         recipe.add(seasoning);
      }
   }

   private static Seasoning best(List<Seasoning> seasonings, java.util.function.Predicate<Seasoning> eligible, ToDoubleFunction<Seasoning> score) {
      return seasonings.stream()
         .filter(eligible)
         .max(Comparator.comparingDouble(score).thenComparing(Seasoning::name, Comparator.reverseOrder()))
         .orElse(null);
   }

   /** A typing ingredient for the primary type beats one for the secondary type at the same multiplier. */
   private static double typingScore(Seasoning seasoning, SpeciesInfo.ResolvedTraits traits) {
      BaitEffect effect = SnackMechanics.first(seasoning.effects(), SnackMechanics.TYPING);
      boolean primary = effect != null && effect.subcategoryPath() != null && effect.subcategoryPath().equalsIgnoreCase(traits.primaryType());
      return maxValue(seasoning, SnackMechanics.TYPING) + (primary ? 0.5 : 0.0);
   }

   private static double evYield(Seasoning seasoning, SpeciesInfo.ResolvedTraits traits) {
      BaitEffect effect = SnackMechanics.first(seasoning.effects(), SnackMechanics.EV);
      String stat = effect == null ? null : SnackMechanics.statFromBaitKey(effect.subcategoryPath());
      return stat == null ? 0.0 : traits.evYieldFor(stat);
   }

   private static double maxValue(Seasoning seasoning, String effectType) {
      return seasoning.effects().stream().filter(effect -> effectType.equals(effect.type())).mapToDouble(BaitEffect::value).max().orElse(0.0);
   }
}
