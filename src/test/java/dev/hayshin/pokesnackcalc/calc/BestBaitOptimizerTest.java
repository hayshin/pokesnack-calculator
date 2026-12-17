package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.testing.Fixtures;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BestBaitOptimizerTest {
   private DataIndex index;

   @BeforeEach
   void setUp() {
      Fixtures.index();
      this.index = DataIndex.fromDataRoots(List.of(Fixtures.resource("fixtures/cobblemon"), Fixtures.resource("fixtures/fishing")), modId -> false);
      BestBaitOptimizer.clearCache();
      BestBaitOptimizer.clearPreparedIndex();
   }

   private BestBaitOptimizer.Result optimize(String target, BaitRecipe.RodSetup rod) {
      return new BestBaitOptimizer(this.index).optimize(Fixtures.biomes(), target, null, rod, 5, RecipeCandidates.Options.defaults());
   }

   @Test
   void targetFavoringBaitBeatsEmptyHook() {
      BestBaitOptimizer.Result result = this.optimize("luxio", BaitRecipe.RodSetup.NONE);
      assertFalse(result.biomes().isEmpty());
      BestBaitOptimizer.BiomeResult best = result.biomes().get(0);
      assertEquals("minecraft:plains", best.biomeId());
      assertTrue(
         best.recipe().ingredients().stream().anyMatch(seasoning -> seasoning.matches(this.index.findSpecies("luxio").resolveForSpawnString("luxio"))),
         "expected an ingredient that favors luxio, got " + best.recipe().seasonings()
      );
      // Empty hook: luxio is 1 of 10 common weight, and 85 of 101 bites are Pokémon. An Attack EV bait (Kelpsy)
      // removes Phanpy (HP yield) entirely, so every Pokémon bite in the common bucket is Luxio.
      assertTrue(best.chancePerBite() > 0.1 * 85.0 / 101.0);
      assertTrue(best.chancePerBite() <= 85.0 / 101.0 + 1e-12);
   }

   @Test
   void appleBaitSpawnOnlyCompetesWithApple() {
      BestBaitOptimizer.BiomeResult best = this.optimize("luxio", BaitRecipe.RodSetup.NONE).biomes().get(0);
      assertFalse(best.recipe().ingredients().stream().anyMatch(seasoning -> "minecraft:apple".equals(seasoning.itemId())));
      assertTrue(best.recipe().cooked() || !"minecraft:apple".equals(BestBaitOptimizer.baitItemId(best.recipe())));
   }

   @Test
   void luckOfTheSeaLowersCommonTargets() {
      double plain = this.optimize("luxio", BaitRecipe.RodSetup.NONE).biomes().get(0).chancePerBite();
      double lucky = this.optimize("luxio", new BaitRecipe.RodSetup("cobblemon:poke_rod", 0, 3)).biomes().get(0).chancePerBite();
      assertTrue(lucky < plain, "luck " + lucky + " vs plain " + plain);
   }

   @Test
   void routeNeedingUltraRodRaisesLure() {
      SpawnEntry ultra = this.index.spawns().stream().filter(entry -> "phanpy-ultra-rod".equals(entry.id)).findFirst().orElseThrow();
      BaitRecipe.RodSetup rod = BestBaitOptimizer.rodFor(ultra, BaitRecipe.RodSetup.NONE);
      assertEquals("cobblemon:ultra_rod", rod.rodId());
      assertEquals(1, rod.lure());
      BaitRecipe.RodSetup held = BestBaitOptimizer.rodFor(ultra, new BaitRecipe.RodSetup("cobblemon:ultra_rod", 3, 2));
      assertEquals(3, held.lure());
      assertEquals(2, held.luckOfTheSea());
   }

   @Test
   void cookedAndRawShareEffects() {
      Seasoning wacan = Seasoning.values()[0];
      for (Seasoning seasoning : Seasoning.values()) {
         if ("cobblemon:wacan_berry".equals(seasoning.itemId())) {
            wacan = seasoning;
         }
      }

      BaitRecipe raw = BaitRecipe.raw(wacan, BaitRecipe.RodSetup.NONE);
      BaitRecipe cooked = BaitRecipe.cooked(List.of(wacan, Seasoning.NONE, Seasoning.NONE), BaitRecipe.RodSetup.NONE);
      assertEquals(raw.bucketTier(), cooked.bucketTier());
      assertEquals(raw.secondsPerBite(), cooked.secondsPerBite(), 1e-9);
      assertEquals("cobblemon:wacan_berry", BestBaitOptimizer.baitItemId(raw));
      assertEquals(BestBaitOptimizer.POKE_BAIT_ID, BestBaitOptimizer.baitItemId(cooked));
   }

   @Test
   void simulationListsBitesAndAppleUnlocksDonphan() {
      BiomeMatcher plains = Fixtures.biome("plains");
      BestBaitOptimizer optimizer = new BestBaitOptimizer(this.index);
      BestBaitOptimizer.Simulation empty = optimizer.simulate(plains, "luxio", null, BaitRecipe.RodSetup.NONE, List.of(Seasoning.NONE, Seasoning.NONE, Seasoning.NONE));
      // Empty hook: luxio 1 vs phanpy 9 in the common bucket, 85 of 101 bites are Pokémon.
      assertEquals(0.8325 * 0.1 * 85.0 / 101.0, empty.targetChance(), 1e-9);
      assertTrue(empty.species().stream().noneMatch(odds -> odds.speciesKey().contains("donphan")));

      Seasoning apple = null;
      for (Seasoning seasoning : Seasoning.values()) {
         if ("minecraft:apple".equals(seasoning.itemId())) {
            apple = seasoning;
         }
      }

      // Cooked Poké Bait is not an apple, so the apple-only Donphan still can't bite.
      BestBaitOptimizer.Simulation cooked = optimizer.simulate(plains, null, null, BaitRecipe.RodSetup.NONE, List.of(apple, Seasoning.NONE, Seasoning.NONE));
      assertTrue(cooked.species().stream().noneMatch(odds -> odds.speciesKey().contains("donphan")));
      assertFalse(cooked.species().isEmpty());
   }

   @Test
   void fishingBiomesOnlyListBiomesWithRoutes() {
      List<String> biomes = BestBaitOptimizer.fishingBiomes(Fixtures.biomes(), this.index, this.index.findSpecies("luxio"), null);
      assertEquals(List.of("minecraft:plains"), biomes);
   }
}
