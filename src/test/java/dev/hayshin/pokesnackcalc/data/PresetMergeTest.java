package dev.hayshin.pokesnackcalc.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PresetMergeTest {
   private static JsonObject json(String text) {
      return JsonParser.parseString(text).getAsJsonObject();
   }

   @Test
   void presetListsAreAddedToTheSpawnsOwnLists() {
      List<JsonObject> conditions = new ArrayList<>(List.of(json("{\"biomes\":[\"#cobblemon:is_savanna\"],\"neededBaseBlocks\":[\"#cobblemon:natural\"]}")));
      PresetMerge.applyCondition(conditions, json("{\"neededBaseBlocks\":[\"#cobblemon:trees\"],\"biomes\":[\"minecraft:plains\"]}"), "grounded");

      SpawnCondition merged = SpawnCondition.from(conditions.get(0));
      assertEquals(List.of("#cobblemon:natural", "#cobblemon:trees"), merged.neededBaseBlocks);
      assertEquals(List.of("#cobblemon:is_savanna", "minecraft:plains"), merged.biomes);
   }

   @Test
   void spawnKeepsItsOwnSingleValuesAndPresetFillsTheRest() {
      List<JsonObject> conditions = new ArrayList<>(List.of(json("{\"minY\":40}")));
      PresetMerge.applyCondition(conditions, json("{\"minY\":62,\"maxY\":120,\"canSeeSky\":false}"), "grounded");

      SpawnCondition merged = SpawnCondition.from(conditions.get(0));
      assertEquals(40, merged.minY);
      assertEquals(120, merged.maxY);
      assertEquals(Boolean.FALSE, merged.canSeeSky);
   }

   @Test
   void fieldsCobblemonDoesNotCopyAreDropped() {
      List<JsonObject> conditions = new ArrayList<>(List.of(json("{\"biomes\":[\"#cobblemon:is_savanna\"]}")));
      PresetMerge.applyCondition(conditions, json("{\"isRaining\":true,\"isPokeSnack\":true}"), "grounded");

      SpawnCondition merged = SpawnCondition.from(conditions.get(0));
      assertEquals(null, merged.isRaining);
      assertEquals(null, merged.isPokeSnack);
   }

   @Test
   void conditionClassDecidesWhichTypeFieldsMerge() {
      List<JsonObject> grounded = new ArrayList<>(List.of(json("{}")));
      PresetMerge.applyCondition(grounded, json("{\"fluid\":\"#minecraft:water\",\"neededBaseBlocks\":[\"minecraft:sand\"]}"), "grounded");
      assertFalse(grounded.get(0).has("fluid"));
      assertEquals(List.of("minecraft:sand"), SpawnCondition.from(grounded.get(0)).neededBaseBlocks);

      List<JsonObject> submerged = new ArrayList<>(List.of(json("{}")));
      PresetMerge.applyCondition(submerged, json("{\"fluid\":\"#minecraft:water\",\"neededBaseBlocks\":[\"minecraft:sand\"]}"), "submerged");
      assertEquals(List.of("#minecraft:water"), SpawnCondition.from(submerged.get(0)).fluid);
      assertFalse(submerged.get(0).has("neededBaseBlocks"));
   }

   @Test
   void presetBecomesTheConditionWhenTheSpawnHasNone() {
      List<JsonObject> conditions = new ArrayList<>();
      PresetMerge.applyCondition(conditions, json("{\"isRaining\":true}"), "grounded");

      assertEquals(1, conditions.size());
      assertEquals(Boolean.TRUE, SpawnCondition.from(conditions.get(0)).isRaining);
   }
}
