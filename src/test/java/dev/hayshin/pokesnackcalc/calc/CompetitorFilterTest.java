package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hayshin.pokesnackcalc.testing.Fixtures;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Which spawns compete with the target in biome mode. */
class CompetitorFilterTest {
   /** The user's report: structure-only Entei, Falinks and Golett topped the list for Okidogi in open savanna. */
   @Test
   void okidogiInSavannaHasNoStructureOnlyCompetitors() {
      SpawnCalculator.TargetedSimulationResult result = new SpawnCalculator(Fixtures.index())
         .simulateForTarget(Fixtures.biome("savanna"), List.of(Seasoning.NONE, Seasoning.NONE, Seasoning.NONE), "okidogi");

      assertNotNull(result.simulation());
      Set<String> species = result.simulation().results().stream().map(SpawnCalculator.SpeciesChance::speciesKey).collect(Collectors.toSet());
      assertTrue(species.contains("okidogi"), species.toString());
      assertFalse(species.contains("entei"), "Entei only spawns in a structure: " + species);
      assertFalse(species.contains("falinks"), "This Falinks route only spawns in a structure: " + species);
      assertFalse(species.contains("golett"), "Golett only spawns in a structure: " + species);
   }

   /** Like Cobbleverse's Meltan (iron block nearby) or pyramid Darmanitan: needs blocks a plain savanna lacks. */
   @Test
   void spawnsNeedingSpecialNearbyBlocksDoNotCompete() {
      SpawnCalculator.TargetedSimulationResult result = new SpawnCalculator(Fixtures.index())
         .simulateForTarget(Fixtures.biome("savanna"), List.of(Seasoning.NONE, Seasoning.NONE, Seasoning.NONE), "okidogi");
      Set<String> species = result.simulation().results().stream().map(SpawnCalculator.SpeciesChance::speciesKey).collect(Collectors.toSet());
      assertFalse(species.contains("terrakion"), "the synthetic Terrakion route needs an iron block nearby: " + species);
   }

   @Test
   void plainSimulationLeavesStructureSpawnsOut() {
      SpawnCalculator.SimulationResult result = new SpawnCalculator(Fixtures.index())
         .simulate(Fixtures.biome("savanna"), List.of(Seasoning.NONE, Seasoning.NONE, Seasoning.NONE));
      Set<String> species = result.results().stream().map(SpawnCalculator.SpeciesChance::speciesKey).collect(Collectors.toSet());
      assertFalse(species.contains("entei"), species.toString());
   }

   @Test
   void chancesAndEmptyAttemptsAddUpToOne() {
      SpawnCalculator.SimulationResult result = new SpawnCalculator(Fixtures.index())
         .simulate(Fixtures.biome("savanna"), List.of(Seasoning.valueOf("ENCHANTED_GOLDEN_APPLE"), Seasoning.NONE, Seasoning.NONE));
      double total = result.results().stream().mapToDouble(SpawnCalculator.SpeciesChance::chance).sum() + result.emptyAttemptChance();
      assertEquals(1.0, total, 1e-9);
   }
}
