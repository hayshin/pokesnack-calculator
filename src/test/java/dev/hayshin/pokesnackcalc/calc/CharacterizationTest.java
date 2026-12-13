package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.testing.Fixtures;
import dev.hayshin.pokesnackcalc.testing.Golden;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Snapshots of the calculator's current output on fixed fixture data. These pin behavior during the cleanup pass;
 * later fixes update the golden files deliberately (UPDATE_GOLDEN=1) and the diff shows what changed.
 */
class CharacterizationTest {
   @Test
   void simulateOkidogiInSavannaWithAttackEvAndEnchantedApples() throws Exception {
      SpawnCalculator calculator = new SpawnCalculator(Fixtures.index());
      SpawnCalculator.TargetedSimulationResult result = calculator.simulateForTarget(
         Fixtures.biome("savanna"), List.of(seasoning("KELPSY"), seasoning("ENCHANTED_GOLDEN_APPLE"), seasoning("ENCHANTED_GOLDEN_APPLE")), "okidogi"
      );
      Golden.assertMatches("simulate_okidogi_savanna_kelpsy_ega_ega", format(result));
   }

   @Test
   void simulatePlainSnackInSavanna() throws Exception {
      SpawnCalculator calculator = new SpawnCalculator(Fixtures.index());
      SpawnCalculator.SimulationResult result = calculator.simulate(Fixtures.biome("savanna"), List.of(Seasoning.NONE, Seasoning.NONE, Seasoning.NONE));
      Golden.assertMatches("simulate_savanna_plain", format(result));
   }

   @Test
   void simulateFalinksInBadlandsWithGoldenApple() throws Exception {
      SpawnCalculator calculator = new SpawnCalculator(Fixtures.index());
      SpawnCalculator.TargetedSimulationResult result = calculator.simulateForTarget(
         Fixtures.biome("badlands"), List.of(seasoning("GOLDEN_APPLE"), Seasoning.NONE, Seasoning.NONE), "falinks"
      );
      Golden.assertMatches("simulate_falinks_badlands_golden_apple", format(result));
   }

   @Test
   void optimizeTargets() throws Exception {
      StringBuilder out = new StringBuilder();
      for (String target : List.of("okidogi", "ditto", "purrloin", "kangaskhan", "golett")) {
         BestPokeSnackOptimizer.clearCache();
         BestPokeSnackOptimizer.clearPreparedIndex();
         BestPokeSnackOptimizer.OptimizationResult result = new BestPokeSnackOptimizer(Fixtures.index()).optimizeAllBiomes(Fixtures.biomes(), target, 5);
         out.append("== ").append(target).append(" biomes=").append(result.biomeCount()).append(" routes=").append(result.preparedRouteCount()).append('\n');
         for (BestPokeSnackOptimizer.GlobalCombinationResult combination : result.combinations()) {
            out.append(String.format(
               Locale.ROOT,
               "  %-22s %.6f perHour=%.4f %s rank=%d%n",
               combination.biomeId(),
               combination.chance(),
               combination.spawnsPerHour(),
               combination.seasonings(),
               combination.habitatRank()
            ));
         }
      }

      Golden.assertMatches("optimize_targets", out.toString());
   }

   @Test
   void bucketOddsTable() throws Exception {
      StringBuilder out = new StringBuilder();
      for (int tier : List.of(0, 1, 2, 3, 4, 10, 11, 12, 20, 21, 30)) {
         out.append(tier);
         for (double odds : SnackMechanics.bucketOdds(SnackConfig.defaults().pokeSnackBuckets(), tier).values()) {
            out.append(String.format(Locale.ROOT, " %.6f", odds));
         }

         out.append('\n');
      }

      Golden.assertMatches("bucket_odds", out.toString());
   }

   private static Seasoning seasoning(String legacyName) {
      Fixtures.index();
      return Seasoning.valueOf(legacyName);
   }

   private static String format(SpawnCalculator.TargetedSimulationResult result) {
      return String.format(Locale.ROOT, "target=%s chance=%.6f%n", result.target() == null ? null : result.target().key(), result.targetChance())
         + (result.simulation() == null ? "no simulation\n" : format(result.simulation()));
   }

   private static String format(SpawnCalculator.SimulationResult result) {
      StringBuilder out = new StringBuilder(String.format(
         Locale.ROOT,
         "tier=%d eligible=%d filtered=%d extra=%d unknown=%d empty=%.6f seconds=%.1f shiny=%.6f%n",
         result.rarityTier(),
         result.biomeEligibleSpawnEntries(),
         result.conditionFilteredSpawnEntries(),
         result.extraConditionSpawnEntries(),
         result.unknownSpeciesSpawnEntries(),
         result.emptyAttemptChance(),
         result.secondsBetweenAttempts(),
         result.shinyChance()
      ));
      for (SpawnCalculator.SpeciesChance chance : result.results()) {
         out.append(String.format(Locale.ROOT, "  %-14s %.6f entries=%d extra=%s%n", chance.speciesKey(), chance.chance(), chance.spawnEntryCount(), chance.hasExtraConditions()));
      }

      return out.toString();
   }
}
