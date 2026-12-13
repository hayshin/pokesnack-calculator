package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import dev.hayshin.pokesnackcalc.testing.Fixtures;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SeasoningTest {
   @BeforeAll
   static void loadFixtures() {
      Fixtures.index();
   }

   @Test
   void ingredientsComeFromDataAndKeepLegacyNames() {
      Seasoning kelpsy = Seasoning.valueOf("cobblemon:kelpsy_berry");
      assertSame(kelpsy, Seasoning.valueOf("KELPSY"), "CobbleSnack saved enum names; they must still load");
      assertSame(Seasoning.valueOf("minecraft:glistering_melon_slice"), Seasoning.valueOf("GLISTERING_MELON"));
      assertSame(Seasoning.NONE, Seasoning.valueOf("NONE"));
      assertSame(Seasoning.NONE, Seasoning.values()[0]);
      assertNull(Seasoning.find("not_an_ingredient"));
      assertEquals(Seasoning.Kind.EV_FILTER, kelpsy.kind);
      assertEquals(Seasoning.Kind.RARITY, Seasoning.valueOf("ENCHANTED_GOLDEN_APPLE").kind);
   }

   @Test
   void eggantFavorsDitto() {
      Seasoning eggant = Seasoning.valueOf("EGGANT");
      SpeciesInfo ditto = Fixtures.index().findSpecies("ditto");
      assertEquals(Seasoning.Kind.EGG_GROUP, eggant.kind);
      assertTrue(eggant.matches(ditto.resolveForSpawnString("ditto")));
      assertEquals(10.0, SnackMechanics.weightFactor(eggant.effects(), ditto.resolveForSpawnString("ditto")));
   }

   @Test
   void weakBiteTimeIngredientsGiveNoSpeedup() {
      Seasoning apple = Seasoning.valueOf("minecraft:apple");
      Seasoning glowBerries = Seasoning.valueOf("minecraft:glow_berries");
      assertTrue(apple.reducesBiteTime(), "Apple's bite_time 0.5 halves the wait");
      assertFalse(glowBerries.reducesBiteTime(), "bite_time 0.25 rounds back up to 2 random ticks");
      assertTrue(Seasoning.hasIneffectiveBiteEffects(List.of(glowBerries)));
      assertTrue(Seasoning.biteSpeedup(List.of(apple, glowBerries)) < Seasoning.biteSpeedup(List.of(apple)), "a weak bite effect dilutes a strong one");
   }

   @Test
   void candidatesRespectExclusionsAndOwnedItems() {
      SpeciesInfo okidogi = Fixtures.index().findSpecies("okidogi");
      List<SpeciesInfo.ResolvedTraits> traits = List.of(okidogi.resolveForSpawnString("okidogi"));

      List<List<Seasoning>> all = RecipeCandidates.forTraits(traits, RecipeCandidates.Options.defaults());
      assertTrue(contains(all, "minecraft:enchanted_golden_apple"));

      RecipeCandidates.Options noApple = new RecipeCandidates.Options(true, false, Set.of("minecraft:enchanted_golden_apple"), null);
      assertFalse(contains(RecipeCandidates.forTraits(traits, noApple), "minecraft:enchanted_golden_apple"));

      RecipeCandidates.Options ownsOnlyKelpsy = new RecipeCandidates.Options(true, false, Set.of(), Set.of("cobblemon:kelpsy_berry"));
      List<List<Seasoning>> owned = RecipeCandidates.forTraits(traits, ownsOnlyKelpsy);
      assertTrue(owned.stream().flatMap(List::stream).allMatch(s -> s == Seasoning.NONE || s.itemId().equals("cobblemon:kelpsy_berry")), owned.toString());
   }

   @Test
   void candidatesNeverStackTwoTypingIngredients() {
      SpeciesInfo okidogi = Fixtures.index().findSpecies("okidogi");
      for (List<Seasoning> recipe : RecipeCandidates.forTraits(List.of(okidogi.resolveForSpawnString("okidogi")), RecipeCandidates.Options.defaults())) {
         assertTrue(recipe.stream().filter(s -> s.has(SnackMechanics.TYPING)).count() <= 1, recipe.toString());
         assertTrue(recipe.stream().filter(s -> s.has(SnackMechanics.EV)).count() <= 1, recipe.toString());
      }
   }

   private static boolean contains(List<List<Seasoning>> recipes, String itemId) {
      return recipes.stream().flatMap(List::stream).anyMatch(s -> itemId.equals(s.itemId()));
   }

   @Test
   void everyIngredientHasALabel() {
      assertTrue(Arrays.stream(Seasoning.values()).allMatch(s -> !s.displayName.isBlank()));
      assertEquals("Kelpsy Berry (Attack EV only)", Seasoning.valueOf("KELPSY").displayName);
   }
}
