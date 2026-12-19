package dev.hayshin.pokesnackcalc.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParser;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.calc.SpawnCalculator;
import dev.hayshin.pokesnackcalc.testing.Fixtures;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Cobblemon accepts a spawn when any one of its conditions holds. */
class SpawnSplitTest {
   private static final String TARGET = """
      { "id": "test-donphan", "pokemon": "donphan", "type": "pokemon", "spawnablePositionType": "grounded",
        "bucket": "common", "weight": 10.0, "condition": { "biomes": ["#cobblemon:is_savanna"] } }""";

   @TempDir
   Path temp;

   @Test
   void aSpawnWithSeveralConditionsBecomesOneEntryPerCondition() throws IOException {
      DataIndex index = index("""
         { "id": "test-phanpy", "pokemon": "phanpy", "type": "pokemon", "spawnablePositionType": "grounded",
           "bucket": "common", "weight": 10.0,
           "conditions": [ { "biomes": ["#cobblemon:is_savanna"], "maxY": 64 }, { "biomes": ["#cobblemon:is_savanna"], "minY": 100 } ] }""");
      List<SpawnEntry> parts = index.spawns().stream().filter(entry -> entry.id.equals("test-phanpy")).toList();

      assertEquals(2, parts.size());
      assertEquals(64, parts.get(0).conditions.get(0).maxY);
      assertEquals(100, parts.get(1).conditions.get(0).minY);
      assertNotNull(parts.get(0).splitGroup);
      assertEquals(parts.get(0).splitGroup, parts.get(1).splitGroup);
      assertNull(index.spawns().stream().filter(entry -> entry.id.equals("test-donphan")).findFirst().orElseThrow().splitGroup);
   }

   /** Both parts of the split Phanpy can share Donphan's spot, but Cobblemon weighs the spawn once. */
   @Test
   void aSplitCompetitorCountsOnce() throws IOException {
      String twoConditions = """
         { "id": "test-phanpy", "pokemon": "phanpy", "type": "pokemon", "spawnablePositionType": "grounded",
           "bucket": "common", "weight": 10.0,
           "conditions": [ { "biomes": ["#cobblemon:is_savanna"] }, { "biomes": ["#cobblemon:is_arid"] } ] }""";
      String oneCondition = """
         { "id": "test-phanpy", "pokemon": "phanpy", "type": "pokemon", "spawnablePositionType": "grounded",
           "bucket": "common", "weight": 10.0, "condition": { "biomes": ["#cobblemon:is_savanna"] } }""";

      assertEquals(donphanChance(index(oneCondition)), donphanChance(index(twoConditions)), 1e-12);
   }

   @Test
   void anEntryRefusesSeveralConditions() {
      SpawnCondition condition = SpawnCondition.from(JsonParser.parseString("{\"minY\":0}").getAsJsonObject());
      assertThrows(
         IllegalArgumentException.class,
         () -> new SpawnEntry("x", "x", "x", "grounded", "common", 1.0, List.of(condition, condition), List.of(), List.of())
      );
   }

   private static double donphanChance(DataIndex index) {
      return new SpawnCalculator(index)
         .simulateForTarget(Fixtures.biome("savanna"), List.of(Seasoning.NONE, Seasoning.NONE, Seasoning.NONE), "donphan")
         .targetChance();
   }

   private DataIndex index(String competitor) throws IOException {
      Fixtures.index();
      Path root = Files.createTempDirectory(this.temp, "data");
      Path pool = Files.createDirectories(root.resolve("cobblemon/spawn_pool_world"));
      Files.writeString(pool.resolve("zz_split_test.json"), "{ \"enabled\": true, \"spawns\": [" + TARGET + "," + competitor + "] }");
      return DataIndex.fromDataRoots(List.of(Fixtures.resource("fixtures/cobblemon"), root), modId -> false);
   }
}
