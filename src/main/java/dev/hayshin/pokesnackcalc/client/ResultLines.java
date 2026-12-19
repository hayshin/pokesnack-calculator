package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.BaitRecipe;
import dev.hayshin.pokesnackcalc.calc.BestBaitOptimizer;
import dev.hayshin.pokesnackcalc.calc.FishingMechanics;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.calc.SpawnEnvironmentProfile;
import dev.hayshin.pokesnackcalc.calc.StructureEstimateOptimizer;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Builds the tagged result lines ({@code CARD|...}, {@code STATS|...}, {@code ALT|...}) the results box draws, and the
 * wording that goes in them. {@link ResultsView} reads them back; saved results keep this format, so change it with care.
 */
final class ResultLines {
   private ResultLines() {
   }

   /**
    * The row under a bait card: the bait and rod as icons, then "1.71% per bite · every 7 s · ✦ 1/1639", and a red
    * warning when the held rod doesn't fit.
    *
    * @param chancePerBite null when there is no target
    */
   static String baitStats(BaitRecipe recipe, BaitRecipe.RodSetup rod, BaitRecipe.RodSetup held, Double chancePerBite, boolean shinyMode) {
      List<String> items = new ArrayList<>();
      if (recipe.cooked()) {
         items.add(BestBaitOptimizer.POKE_BAIT_ID);
      }

      items.addAll(recipeItemIds(recipe.ingredients()));
      items.add("");
      items.add(rod.rodId() == null ? BestBaitOptimizer.DEFAULT_ROD_ID : rod.rodId());
      List<String> text = new ArrayList<>();
      List<String> tooltip = new ArrayList<>();
      tooltip.add(baitText(recipe) + " on " + rodText(rod));
      if (chancePerBite != null) {
         text.add(CalcFormat.percent(chancePerBite) + " per bite");
         tooltip.add(CalcFormat.percent(chancePerBite) + ": chance that one bite is this Pokémon. Includes the chance a bite is an item instead.");
      }

      double speedup = FishingMechanics.biteSpeedup(Seasoning.effectsOf(recipe.seasonings()), rod.lure());
      text.add("every " + CalcFormat.duration(recipe.secondsPerBite()));
      tooltip.add("One bite every " + CalcFormat.duration(recipe.secondsPerBite())
         + (speedup > 0.005 ? String.format(Locale.ROOT, " (%.0f%% faster).", speedup * 100.0) : "."));
      addShiny(text, tooltip, recipe.shinyChance(), Seasoning.shinyMultiplier(recipe.seasonings()), shinyMode, "catch");
      String need = rodNeed(rod, held);
      return stats(items, String.join(" · ", text), tooltip, need == null ? "" : "⚠ " + need, need == null ? List.of() : List.of("Use " + rodText(rod) + "."));
   }

   /** "Poké Bait (Oran + Razz)", "Oran Berry on the rod" or "Empty hook". */
   static String baitText(BaitRecipe recipe) {
      if (recipe.cooked()) {
         return recipe.ingredients().isEmpty() ? "Plain Poké Bait" : "Poké Bait (" + comboText(recipe.seasonings()) + ")";
      }

      return recipe.ingredients().isEmpty() ? "Empty hook" : shortName(recipe.ingredients().get(0)) + " on the rod";
   }

   /** "Poké Rod with Luck of the Sea II, Lure I" or "Poké Rod with no enchantments". */
   static String rodText(BaitRecipe.RodSetup rod) {
      String name = rod.rodId() == null || BestBaitOptimizer.DEFAULT_ROD_ID.equals(rod.rodId()) ? "Poké Rod" : FishingRoutePresentation.friendlyRodName(rod.rodId());
      List<String> enchantments = new ArrayList<>();
      if (rod.luckOfTheSea() > 0) {
         enchantments.add("Luck of the Sea " + CalcFormat.roman(rod.luckOfTheSea()));
      }

      if (rod.lure() > 0) {
         enchantments.add("Lure " + CalcFormat.roman(rod.lure()));
      }

      return name + " with " + (enchantments.isEmpty() ? "no enchantments" : String.join(", ", enchantments));
   }

   /** What the held rod lacks for this setup: "no rod in your hotbar", "needs this rod", "needs Lure II"; null when it fits. */
   static String rodNeed(BaitRecipe.RodSetup rod, BaitRecipe.RodSetup held) {
      if (held.rodId() == null) {
         return "no rod in your hotbar";
      } else if (!SpawnEnvironmentProfile.sameRod(held.rodId(), rod.rodId())) {
         return "needs this rod";
      } else if (held.lure() != rod.lure()) {
         return "needs Lure " + CalcFormat.roman(rod.lure());
      }

      return null;
   }

   /** One {@code ALT} line; see {@link ResultsView}. */
   static String altLine(int rank, String rate, String place, String chance, String biomeId, List<Seasoning> recipe, String mode, List<String> tooltip) {
      return "ALT|" + rank + "|" + rate + "|" + place + "|" + chance + "|" + (biomeId == null ? "" : biomeId) + "|" + recipeIds(recipe) + "|" + mode + "|"
         + String.join("\n", tooltip);
   }

   /** Expected spawns of the target per hour: chance per attempt ÷ time between attempts. */
   static double snackPerHour(List<Seasoning> seasonings, double chancePerAttempt) {
      double seconds = Seasoning.secondsBetweenAttempts(seasonings);
      return chancePerAttempt > 0.0 && seconds > 0.0 ? chancePerAttempt * 3600.0 / seconds : 0.0;
   }

   /**
    * The row under a snack card: recipe icons, then "0.31% per try · every 68 s · ✦ 1/1639", with the wording in the
    * tooltip.
    *
    * @param chance "0.31% per try", "~0.34% inside" and so on; null when there is no target
    */
   static String snackStats(List<Seasoning> seasonings, String chance, boolean shinyMode) {
      List<String> text = new ArrayList<>();
      List<String> tooltip = new ArrayList<>();
      if (chance != null) {
         text.add(chance);
         tooltip.add(chance.contains("%") ? chance + ": chance that one spawn attempt is this Pokémon." : "The chance depends on where you place the snack.");
      }

      double seconds = Seasoning.secondsBetweenAttempts(seasonings);
      double speedup = Seasoning.biteSpeedup(seasonings);
      text.add("every " + CalcFormat.duration(seconds));
      tooltip.add("One spawn attempt every " + CalcFormat.duration(seconds)
         + (speedup > 0.0 ? String.format(Locale.ROOT, " (%.0f%% faster).", speedup * 100.0) : "."));
      if (Seasoning.hasIneffectiveBiteEffects(seasonings)) {
         tooltip.add("Bite effects under 50% (Oran Berry, Glow Berries) don't shorten the wait and weaken stronger ones in the same snack.");
      }

      addShiny(text, tooltip, Seasoning.shinyChance(seasonings), Seasoning.shinyMultiplier(seasonings), shinyMode, "spawn");
      return stats(recipeItemIds(seasonings), String.join(" · ", text), tooltip, "", List.of());
   }

   /** "✦ 1/1639" when shiny odds are raised or shiny mode is on. */
   private static void addShiny(List<String> text, List<String> tooltip, double shinyChance, double multiplier, boolean shinyMode, String per) {
      if (shinyMode || multiplier > 1.0001) {
         long odds = shinyChance <= 0.0 ? 0L : Math.round(1.0 / shinyChance);
         text.add("✦ 1/" + odds);
         tooltip.add(String.format(Locale.ROOT, "Shiny: 1 in %d per %s (×%.1f).", odds, per, multiplier));
      }
   }

   /**
    * {@code CARD|speciesKey|title|rate|tooltip|formKey|formLabel|shiny}: sprite, title and rate; the tooltip covers the
    * whole row. The last three fields, empty or missing in older saved results, pick the sprite's model.
    */
   static String card(SpeciesInfo species, String title, String rate, List<String> tooltip) {
      return "CARD|" + (species == null ? "" : species.key()) + "|" + title + "|" + rate + "|" + String.join("\n", tooltip);
   }

   /** {@code STATS|itemIds|text|tooltip|warning|warningTooltip}: item icons, a gray detail line and an optional red warning. */
   static String stats(List<String> itemIds, String text, List<String> tooltip, String warning, List<String> warningTooltip) {
      return "STATS|" + String.join(",", itemIds) + "|" + text + "|" + String.join("\n", tooltip) + "|" + warning + "|" + String.join("\n", warningTooltip);
   }

   /** The rate tooltip line under a card: per hour, plus the shiny rate in shiny mode. */
   static List<String> rateTooltip(double perHour, double shinyChance, boolean shinyMode) {
      List<String> lines = new ArrayList<>();
      if (perHour > 0.0) {
         lines.add(String.format(Locale.ROOT, "%.2f per hour on average. Real results vary a lot.", perHour));
         if (shinyMode) {
            lines.add("Shiny: " + CalcFormat.shortRate(perHour * shinyChance));
         }
      }

      return lines;
   }

   static List<String> recipeItemIds(List<Seasoning> seasonings) {
      return seasonings.stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).map(Seasoning::itemId).toList();
   }

   static String recipeIds(List<Seasoning> seasonings) {
      return seasonings.stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).map(Seasoning::name).collect(Collectors.joining(","));
   }

   static String comboText(List<Seasoning> seasonings) {
      if (seasonings != null && !seasonings.isEmpty()) {
         ArrayList names = new ArrayList();

         for (Seasoning seasoning : seasonings) {
            if (seasoning != Seasoning.NONE) {
               names.add(shortName(seasoning));
            }
         }

         return names.isEmpty() ? "No seasoning" : String.join(" + ", names);
      } else {
         return "No seasoning";
      }
   }

   static String structureEstimateText(StructureEstimateOptimizer.Result result) {
      double low = result.lowChance() * 100.0;
      double high = result.highChance() * 100.0;
      return Math.abs(high - low) < 0.005
         ? String.format(Locale.ROOT, "About %.2f%% (estimate)", result.typicalChance() * 100.0)
         : String.format(Locale.ROOT, "%.2f%%–%.2f%% estimate", low, high);
   }

   static String shortName(Seasoning seasoning) {
      String displayName = seasoning.displayName;
      int index = displayName.indexOf(" (");
      return index > 0 ? displayName.substring(0, index) : displayName;
   }

   static String trim(String text, int maxLength) {
      if (text == null) {
         return "";
      } else {
         return text.length() <= maxLength ? text : text.substring(0, Math.max(0, maxLength - 3)) + "...";
      }
   }
}
