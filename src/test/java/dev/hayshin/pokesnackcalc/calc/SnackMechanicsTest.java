package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog;
import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo.ResolvedTraits;
import dev.hayshin.pokesnackcalc.testing.Fixtures;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SnackMechanicsTest {
   private static final Map<String, Double> BUCKETS = SnackConfig.defaults().pokeSnackBuckets();

   @Test
   void tierZeroKeepsBaseBuckets() {
      Map<String, Double> odds = SnackMechanics.bucketOdds(BUCKETS, 0);
      assertEquals(List.of("common", "uncommon", "rare", "ultra-rare"), List.copyOf(odds.keySet()));
      assertEquals(0.8325, odds.get("common"), 1e-9);
      assertEquals(0.01375, odds.get("ultra-rare"), 1e-9);
   }

   @Test
   void tierThreeMatchesCobblewiki() {
      Map<String, Double> odds = SnackMechanics.bucketOdds(BUCKETS, 3);
      assertEquals(0.6596, odds.get("common"), 1e-4);
      assertEquals(0.1888, odds.get("uncommon"), 1e-4);
      assertEquals(0.1009, odds.get("rare"), 1e-4);
      assertEquals(0.0508, odds.get("ultra-rare"), 1e-4);
   }

   @Test
   void tierTenUltraRare() {
      assertEquals(0.1193, SnackMechanics.bucketOdds(BUCKETS, 10).get("ultra-rare"), 1e-4);
   }

   @Test
   void rarityTierSumsRawValues() {
      List<BaitEffect> effects = List.of(rarity(1), rarity(2), typing("fire", 2));
      assertEquals(3, SnackMechanics.rarityTier(effects));
   }

   @Test
   void mergeSumsChanceCappedAndCeilsValue() {
      List<BaitEffect> merged = SnackMechanics.merge(List.of(
         new BaitEffect(SnackMechanics.TYPING, "cobblemon:fire", 0.5, 1.5),
         new BaitEffect(SnackMechanics.TYPING, "cobblemon:water", 0.3, 2.0),
         new BaitEffect(SnackMechanics.TYPING, "cobblemon:fire", 0.7, 2.2)
      ));
      assertEquals(List.of(
         new BaitEffect(SnackMechanics.TYPING, "cobblemon:fire", 1.0, 4.0),
         new BaitEffect(SnackMechanics.TYPING, "cobblemon:water", 0.3, 2.0)
      ), merged);
   }

   @Test
   void typingUsesOnlyTheFirstTypingEffect() {
      List<BaitEffect> effects = List.of(typing("fire", 2), typing("water", 10));
      assertEquals(2.0, SnackMechanics.weightFactor(effects, traits("fire", List.of("field"), Map.of())), 1e-9);
      assertEquals(1.0, SnackMechanics.weightFactor(effects, traits("water", List.of("field"), Map.of())), 1e-9);
   }

   @Test
   void evEffectFiltersOutPokemonWithoutThatYield() {
      List<BaitEffect> effects = List.of(new BaitEffect(SnackMechanics.EV, "cobblemon:atk", 1.0, 1.0), typing("fire", 5));
      assertEquals(0.0, SnackMechanics.weightFactor(effects, traits("fire", List.of(), Map.of("speed", 2))), 1e-9);
      assertEquals(5.0, SnackMechanics.weightFactor(effects, traits("fire", List.of(), Map.of("attack", 1))), 1e-9);
   }

   @Test
   void firstMatchingEggGroupMultiplies() {
      List<BaitEffect> effects = List.of(eggGroup("monster", 3), eggGroup("field", 5), eggGroup("dragon", 7));
      assertEquals(5.0, SnackMechanics.weightFactor(effects, traits("normal", List.of("field", "dragon"), Map.of())), 1e-9);
      assertEquals(1.0, SnackMechanics.weightFactor(effects, traits("normal", List.of("water_1"), Map.of())), 1e-9);
   }

   @Test
   void eggantBoostsDittoTenfold() {
      SeasoningCatalog catalog = SeasoningCatalog.fromDataRoots(List.of(Fixtures.resource("fixtures/cobblemon")));
      List<BaitEffect> eggant = catalog.ingredient("cobblemon:eggant_berry").effects();
      SpeciesInfo ditto = Fixtures.index().findSpecies("ditto");
      SpeciesInfo kangaskhan = Fixtures.index().findSpecies("kangaskhan");
      assertEquals(10.0, SnackMechanics.weightFactor(eggant, ditto.resolveForSpawnString("ditto")), 1e-9);
      assertEquals(1.0, SnackMechanics.weightFactor(eggant, kangaskhan.resolveForSpawnString("kangaskhan")), 1e-9);
   }

   @Test
   void shinyChanceCombinesNaturalRollAndReroll() {
      assertEquals(1.0 / 2048.0, SnackMechanics.shinyChance(List.of(), 2048), 1e-12);

      // Two half-chance rerolls of value 4 merge into one certain reroll of value 8: hits on 0..8 of 0..2048.
      List<BaitEffect> effects = List.of(shiny(0.5, 4), shiny(0.5, 4));
      double expected = 1.0 - (1.0 - 1.0 / 2048.0) * (1.0 - 9.0 / 2049.0);
      assertEquals(expected, SnackMechanics.shinyChance(effects, 2048), 1e-12);

      assertEquals(0.0, SnackMechanics.shinyChance(effects, 0), 1e-12);
   }

   @Test
   void biteTimeRoundsTheCountdownUp() {
      assertEquals(2.0, SnackMechanics.expectedRandomTicksBetweenAttempts(List.of()), 1e-9);
      assertEquals(1.0, SnackMechanics.expectedRandomTicksBetweenAttempts(List.of(bite(1.0, 1.0))), 1e-9);
      assertEquals(1.0, SnackMechanics.expectedRandomTicksBetweenAttempts(List.of(bite(1.0, 0.5))), 1e-9);
      // 2·(1 − 0.33) = 1.34 random ticks: the countdown still needs two decrements to reach zero.
      assertEquals(2.0, SnackMechanics.expectedRandomTicksBetweenAttempts(List.of(bite(1.0, 0.33))), 1e-9);
      assertEquals(2.0, SnackMechanics.expectedRandomTicksBetweenAttempts(List.of(bite(1.0, 0.25))), 1e-9);
   }

   @Test
   void biteTimePicksOneEffectAtRandomAndRollsItsChance() {
      assertEquals(1.5, SnackMechanics.expectedRandomTicksBetweenAttempts(List.of(bite(0.5, 1.0))), 1e-9);
      assertEquals(1.5, SnackMechanics.expectedRandomTicksBetweenAttempts(List.of(bite(1.0, 1.0), bite(1.0, 0.25))), 1e-9);
      assertEquals(2.0 * 4096.0 / 3.0 / 20.0, SnackMechanics.secondsBetweenAttempts(List.of()), 1e-9);
   }

   private static ResolvedTraits traits(String type, List<String> eggGroups, Map<String, Integer> evYield) {
      return new ResolvedTraits(type, null, eggGroups, evYield);
   }

   private static BaitEffect typing(String type, double value) {
      return new BaitEffect(SnackMechanics.TYPING, "cobblemon:" + type, 1.0, value);
   }

   private static BaitEffect eggGroup(String group, double value) {
      return new BaitEffect(SnackMechanics.EGG_GROUP, group, 1.0, value);
   }

   private static BaitEffect rarity(double value) {
      return new BaitEffect(SnackMechanics.RARITY_BUCKET, null, 1.0, value);
   }

   private static BaitEffect shiny(double chance, double value) {
      return new BaitEffect(SnackMechanics.SHINY_REROLL, null, chance, value);
   }

   private static BaitEffect bite(double chance, double value) {
      return new BaitEffect(SnackMechanics.BITE_TIME, null, chance, value);
   }
}
