package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FishingMechanicsTest {
   private static final Map<String, Double> BUCKETS = SnackConfig.defaults().fishingBuckets();

   private static BaitEffect effect(String type, double chance, double value) {
      return new BaitEffect(type, null, chance, value);
   }

   @Test
   void fishingBucketsDefaultToSnackWeights() {
      assertEquals(List.of("common", "uncommon", "rare", "ultra-rare"), List.copyOf(BUCKETS.keySet()));
      assertEquals(83.25, BUCKETS.get("common"), 1e-9);
   }

   @Test
   void tierZeroKeepsBaseBuckets() {
      assertEquals(0.8325, FishingMechanics.bucketOdds(BUCKETS, 0).get("common"), 1e-9);
   }

   @Test
   void fishingUsesFirstTier129() {
      Map<String, Double> tierOne = FishingMechanics.bucketOdds(BUCKETS, 1);
      assertEquals(0.740283, tierOne.get("common"), 1e-6);
      assertEquals(0.030757, tierOne.get("ultra-rare"), 1e-6);
      Map<String, Double> tierThree = FishingMechanics.bucketOdds(BUCKETS, 3);
      assertEquals(0.639735, tierThree.get("common"), 1e-6);
      assertEquals(0.056431, tierThree.get("ultra-rare"), 1e-6);
   }

   @Test
   void luckOfTheSeaAddsTiers() {
      List<BaitEffect> rarity = List.of(effect(SnackMechanics.RARITY_BUCKET, 1.0, 1.0));
      assertEquals(0, FishingMechanics.bucketTier(List.of(), 0));
      assertEquals(3, FishingMechanics.bucketTier(List.of(), 3));
      assertEquals(4, FishingMechanics.bucketTier(rarity, 3));
   }

   @Test
   void defaultPokemonChanceIs85Of101() {
      assertEquals(85.0 / 101.0, FishingMechanics.pokemonChance(List.of()), 1e-12);
   }

   @Test
   void pokemonChanceEffectReplacesDefault() {
      assertEquals(50.0 / 101.0, FishingMechanics.pokemonChance(List.of(effect(FishingMechanics.POKEMON_CHANCE, 0.5, 0.0))), 1e-12);
      // Mth.nextInt(0, 100) is inclusive, so even a threshold of 100 misses once in 101 rolls.
      assertEquals(100.0 / 101.0, FishingMechanics.pokemonChance(List.of(effect(FishingMechanics.POKEMON_CHANCE, 1.0, 0.0))), 1e-12);
   }

   @Test
   void plainWaitIsMeanCountdownPlusTravel() {
      assertEquals(400.0, FishingMechanics.expectedTicksPerBite(List.of(), 0), 1e-9);
      assertEquals(20.0, FishingMechanics.secondsPerBite(List.of(), 0), 1e-9);
   }

   @Test
   void lureRemovesMoreTicksPerTick() {
      assertEquals(137.874251, FishingMechanics.expectedTicksPerBite(List.of(), 3), 1e-6);
   }

   @Test
   void biteTimeEffectShortensCountdown() {
      assertEquals(224.750499, FishingMechanics.expectedTicksPerBite(List.of(effect(SnackMechanics.BITE_TIME, 1.0, 0.5)), 0), 1e-6);
      // Half the time the countdown drops to 1 tick, otherwise it is untouched.
      assertEquals(225.5, FishingMechanics.expectedTicksPerBite(List.of(effect(SnackMechanics.BITE_TIME, 0.5, 1.0)), 0), 1e-9);
      assertTrue(FishingMechanics.biteSpeedup(List.of(effect(SnackMechanics.BITE_TIME, 1.0, 0.1)), 0) > 0.0);
   }

   @Test
   void rodFitsChecksRodTypeAndLure() {
      SpawnCondition condition = SpawnCondition.from(JsonParser.parseString("{\"rodType\":\"cobblemon:ultra_rod\",\"minLureLevel\":1,\"maxLureLevel\":2}").getAsJsonObject());
      assertTrue(SpawnEnvironmentProfile.rodFits(condition, "cobblemon:ultra_rod", 1));
      assertTrue(SpawnEnvironmentProfile.rodFits(condition, "ultra_rod", 2));
      assertFalse(SpawnEnvironmentProfile.rodFits(condition, "cobblemon:ultra_rod", 0));
      assertFalse(SpawnEnvironmentProfile.rodFits(condition, "cobblemon:ultra_rod", 3));
      assertFalse(SpawnEnvironmentProfile.rodFits(condition, "cobblemon:poke_rod", 1));
   }

   @Test
   void maxLureOnlyCheckedWithMinLure() {
      SpawnCondition condition = SpawnCondition.from(JsonParser.parseString("{\"maxLureLevel\":0}").getAsJsonObject());
      assertTrue(SpawnEnvironmentProfile.rodFits(condition, "cobblemon:poke_rod", 3));
   }
}
