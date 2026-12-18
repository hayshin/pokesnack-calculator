package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.testing.Fixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Biome mode applies weight multipliers the way Cobblemon's WeightMultiplier does: any condition, no anticondition. */
class WeightMultiplierTest {
   private static final double EPSILON = 1e-9;

   private static SpawnCondition condition(String json) {
      return SpawnCondition.from(JsonParser.parseString(json).getAsJsonObject());
   }

   private static SpawnEntry entry(SpawnEntry.WeightMultiplier multiplier) {
      return new SpawnEntry("test-1", "test", "test", "grounded", "common", 10.0, List.of(), List.of(), List.of(multiplier));
   }

   private static SpawnEnvironmentProfile profile(SpawnEntry target) {
      return SpawnEnvironmentProfile.fromTarget(target);
   }

   @Test
   void anyMatchingConditionAppliesTheMultiplier() {
      SpawnEntry entry = entry(new SpawnEntry.WeightMultiplier(
         3.0, List.of(condition("{\"biomes\":[\"#cobblemon:is_jungle\"]}"), condition("{\"biomes\":[\"#cobblemon:is_savanna\"]}")), List.of()
      ));

      assertEquals(30.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, null), EPSILON);
      assertEquals(30.0, SpawnCalculator.baseWeight(Fixtures.biome("jungle"), entry, null), EPSILON);
      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("desert"), entry, null), EPSILON);
   }

   /** Like Cobblemon's Skelly Magikarp, ×5 in spooky biomes: a target route must not hide a biome-gated multiplier. */
   @Test
   void biomeGatedMultiplierAppliesWithATargetRoute() {
      SpawnEntry entry = entry(new SpawnEntry.WeightMultiplier(5.0, List.of(condition("{\"biomes\":[\"#cobblemon:is_savanna\"]}")), List.of()));

      assertEquals(50.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry)), EPSILON);
      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("jungle"), entry, profile(entry)), EPSILON);
   }

   @Test
   void anticonditionInThisBiomeBlocksTheMultiplier() {
      SpawnEntry entry = entry(new SpawnEntry.WeightMultiplier(2.0, List.of(), List.of(condition("{\"biomes\":[\"#cobblemon:is_arid\"]}"))));

      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, null), EPSILON);
      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry)), EPSILON);
      assertEquals(20.0, SpawnCalculator.baseWeight(Fixtures.biome("jungle"), entry, null), EPSILON);
      assertEquals(20.0, SpawnCalculator.baseWeight(Fixtures.biome("jungle"), entry, profile(entry)), EPSILON);
   }

   /** Without a target route the weather is unknown, so a weather condition can't be counted on. */
   @Test
   void uncertainConditionIsLeftOutWithoutATargetRoute() {
      SpawnEntry entry = entry(new SpawnEntry.WeightMultiplier(4.0, List.of(condition("{\"isRaining\":true}")), List.of()));

      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, null), EPSILON);
   }

   @Test
   void dimensionIdsWithoutNamespaceMeanMinecraft() {
      assertEquals("minecraft:the_nether", SpawnCondition.dimensionId("the_nether"));
      assertEquals("minecraft:overworld", SpawnCondition.dimensionId(" Overworld "));
      assertEquals("aether:the_aether", SpawnCondition.dimensionId("aether:the_aether"));
   }

   private static SpawnEntry fishing(SpawnEntry.WeightMultiplier multiplier) {
      return new SpawnEntry("fish-1", "fish", "fish", "fishing", "common", 10.0, List.of(), List.of(), List.of(multiplier));
   }

   private static BaitRecipe.RodSetup rod(int lure) {
      return new BaitRecipe.RodSetup(BestBaitOptimizer.DEFAULT_ROD_ID, lure, 0);
   }

   /** Like Cobblemon's ×5 at Lure III and up: checked against the rod's Lure level, as FishingSpawningCondition does. */
   @Test
   void lureLevelMultiplierFollowsTheRod() {
      SpawnEntry entry = fishing(new SpawnEntry.WeightMultiplier(5.0, List.of(condition("{\"minLureLevel\":3}")), List.of()));

      assertEquals(50.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry), rod(3)), EPSILON);
      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry), rod(2)), EPSILON);
      assertEquals(50.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, null, rod(3)), EPSILON);
      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry)), EPSILON);
   }

   /** maxLureLevel counts only together with minLureLevel, as in Cobblemon. */
   @Test
   void lureRangeMultiplierAppliesInsideTheRange() {
      SpawnEntry entry = fishing(new SpawnEntry.WeightMultiplier(0.6, List.of(condition("{\"minLureLevel\":0,\"maxLureLevel\":1}")), List.of()));

      assertEquals(6.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry), rod(0)), EPSILON);
      assertEquals(6.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry), rod(1)), EPSILON);
      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry), rod(2)), EPSILON);
   }

   /** A Lure condition that also asks for rain still needs the rain to be certain. */
   @Test
   void lureMultiplierWithAnotherRequirementStillChecksTheRest() {
      SpawnEntry entry = fishing(new SpawnEntry.WeightMultiplier(5.0, List.of(condition("{\"minLureLevel\":1,\"isRaining\":true}")), List.of()));

      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), entry, profile(entry), rod(3)), EPSILON);
   }

   private static SpawnEntry timed(String targetTime, SpawnEntry.WeightMultiplier multiplier) {
      List<SpawnCondition> conditions = targetTime == null ? List.of() : List.of(condition("{\"timeRange\":\"" + targetTime + "\"}"));
      return new SpawnEntry("timed-1", "timed", "timed", "grounded", "common", 10.0, conditions, List.of(), List.of(multiplier));
   }

   /** Like Phanpy's ×0.25 at night: a target that spawns at any time can't count on it being night. */
   @Test
   void timeMultiplierAppliesOnlyWhenTheTargetsTimeLiesInside() {
      SpawnEntry.WeightMultiplier night = new SpawnEntry.WeightMultiplier(0.25, List.of(condition("{\"timeRange\":\"night\"}")), List.of());

      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), timed(null, night), profile(timed(null, night))), EPSILON);
      assertEquals(2.5, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), timed("night", night), profile(timed("night", night))), EPSILON);
      assertEquals(2.5, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), timed("midnight", night), profile(timed("midnight", night))), EPSILON);
      assertEquals(10.0, SpawnCalculator.baseWeight(Fixtures.biome("savanna"), timed("twilight", night), profile(timed("twilight", night))), EPSILON);
   }
}
