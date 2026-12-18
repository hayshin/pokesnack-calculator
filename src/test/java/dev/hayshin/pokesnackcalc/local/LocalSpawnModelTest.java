package dev.hayshin.pokesnackcalc.local;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.hayshin.pokesnackcalc.calc.BiomeLookup;
import dev.hayshin.pokesnackcalc.calc.BiomeMatcher;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.calc.SnackRecipe;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The selector math and condition checks over a hand-made datapack and hand-made positions. */
class LocalSpawnModelTest {
   private static final double EPSILON = 1e-9;
   private static final SnackConfig CONFIG = SnackConfig.defaults();
   private static final WorldState DAY = new WorldState(6000, 0, false, false, "minecraft:overworld", Set.of(), false);

   @TempDir
   static Path root;
   static DataIndex data;

   @BeforeAll
   static void writeDatapack() throws IOException {
      species("alpha", "\"primaryType\":\"normal\"");
      species("beta", "\"primaryType\":\"dark\"");
      species("gamma", "\"primaryType\":\"normal\",\"hitbox\":{\"width\":3,\"height\":3,\"fixed\":false}");
      species("delta", "\"primaryType\":\"water\"");
      species("epsilon", "\"primaryType\":\"normal\"");
      write("cobblemon/spawn_detail_presets/test_floor.json", "{\"condition\":{\"neededBaseBlocks\":[\"minecraft:grass_block\"]}}");
      write("cobblemon/spawn_detail_presets/test_tree.json", "{\"condition\":{\"neededBaseBlocks\":[\"#minecraft:logs\"]}}");
      write("cobblemon/spawn_pool_world/test.json", """
         {"enabled": true, "spawns": [
           {"id": "alpha-1", "pokemon": "alpha", "type": "pokemon", "spawnablePositionType": "grounded", "bucket": "common", "weight": 10,
            "presets": ["test_floor", "test_tree"], "condition": {"biomes": ["minecraft:plains"]}},
           {"id": "beta-1", "pokemon": "beta", "type": "pokemon", "spawnablePositionType": "grounded", "bucket": "common", "weight": 30,
            "condition": {"timeRange": "night"}},
           {"id": "gamma-1", "pokemon": "gamma", "type": "pokemon", "spawnablePositionType": "grounded", "bucket": "common", "weight": 5,
            "condition": {"canSeeSky": true}},
           {"id": "delta-1", "pokemon": "delta", "type": "pokemon", "spawnablePositionType": "submerged", "bucket": "common", "weight": 20,
            "condition": {"fluid": "#minecraft:water"}},
           {"id": "epsilon-1", "pokemon": "epsilon", "type": "pokemon", "spawnablePositionType": "grounded", "bucket": "uncommon", "weight": 1,
            "condition": {"biomes": ["minecraft:plains"]}, "weightMultiplier": {"multiplier": 3, "condition": {"isPokeSnack": true}}}
         ]}
         """);
      data = DataIndex.fromDataRoots(List.of(root), modId -> false);
   }

   private static void species(String name, String extra) throws IOException {
      write("cobblemon/species/test/" + name + ".json", "{\"name\":\"" + name + "\"," + extra + "}");
   }

   private static void write(String path, String text) throws IOException {
      Path file = root.resolve(path);
      Files.createDirectories(file.getParent());
      Files.writeString(file, text);
   }

   private static BiomeMatcher plains() {
      return BiomeMatcher.create(BiomeLookup.ofTags(Map.of(Identifier.of("minecraft:plains"), Set.of())), "minecraft:plains").orElseThrow();
   }

   private static RegistryRef block(String id, String... tags) {
      Set<Identifier> tagIds = Set.of(tags).stream().map(Identifier::of).collect(Collectors.toSet());
      return new RegistryRef(Identifier.of(id), tagIds::contains);
   }

   private static SpawnPosition grounded(RegistryRef base, boolean roomy) {
      return new SpawnPosition(PositionType.GROUNDED, 0, 64, 0, 15, 15, true, 8, 0, plains(), base, null, false, List.of(base), (width, height) -> roomy);
   }

   private static SpawnPosition submerged() {
      RegistryRef water = block("minecraft:water", "minecraft:water");
      return new SpawnPosition(PositionType.SUBMERGED, 0, 50, 0, 10, 10, false, 4, 4, plains(), block("minecraft:water"), water, true, List.of(), SpawnPosition.SpaceCheck.ALWAYS);
   }

   private static LocalSnapshot snapshot(List<SpawnPosition> positions, WorldState world) {
      return new LocalSnapshot(positions, List.of(), world, List.of());
   }

   private static double chance(LocalSpawnModel.Outcome outcome, String speciesKey) {
      return outcome.bySpecies().stream().filter(chance -> chance.speciesKey().equals(speciesKey)).mapToDouble(LocalSpawnModel.SpeciesChance::chance).sum();
   }

   @Test
   void mirrorsFlatSpawnablePositionWeightedSelector() {
      List<SpawnPosition> positions = List.of(grounded(block("minecraft:oak_log", "minecraft:logs"), true), grounded(block("minecraft:stone"), true), submerged());
      LocalSpawnModel model = LocalSpawnModel.build(data, snapshot(positions, DAY), CONFIG);
      LocalSpawnModel.Outcome outcome = model.evaluate(SnackRecipe.of(List.of(Seasoning.NONE, Seasoning.NONE, Seasoning.NONE), CONFIG));

      // Common: grounded holds alpha and gamma (beta is night only), submerged holds delta.
      double common = 0.8325;
      double grounded = 2.0 / (2.0 + 0.99);
      assertEquals(common * grounded * 10.0 / 15.0, chance(outcome, "alpha"), EPSILON);
      assertEquals(common * grounded * 5.0 / 15.0, chance(outcome, "gamma"), EPSILON);
      assertEquals(common * 0.99 / 2.99, chance(outcome, "delta"), EPSILON);
      assertEquals(0.0, chance(outcome, "beta"), EPSILON);
      // Uncommon holds only epsilon; rare and ultra-rare are empty.
      assertEquals(0.1125, chance(outcome, "epsilon"), EPSILON);
      assertEquals(0.04125 + 0.01375, outcome.emptyChance(), EPSILON);
   }

   @Test
   void presetBaseBlocksAreAlternatives() {
      // Cobblemon unions the two presets' base blocks, so a log floor alone is enough for alpha.
      LocalSpawnModel model = LocalSpawnModel.build(data, snapshot(List.of(grounded(block("minecraft:oak_log", "minecraft:logs"), true)), DAY), CONFIG);
      assertTrue(model.candidates().stream().anyMatch(candidate -> candidate.entry().id.equals("alpha-1")));
   }

   @Test
   void bigSpawnsNeedRoom() {
      LocalSpawnModel model = LocalSpawnModel.build(data, snapshot(List.of(grounded(block("minecraft:stone"), false)), DAY), CONFIG);
      assertFalse(model.candidates().stream().anyMatch(candidate -> candidate.entry().id.equals("gamma-1")));
   }

   @Test
   void snackOnlyWeightMultiplierApplies() {
      LocalSpawnModel model = LocalSpawnModel.build(data, snapshot(List.of(grounded(block("minecraft:stone"), true)), DAY), CONFIG);
      LocalSpawnModel.Candidate epsilon = model.candidates().stream().filter(candidate -> candidate.entry().id.equals("epsilon-1")).findFirst().orElseThrow();
      assertEquals(3.0, epsilon.highestBaseWeight(), EPSILON);
   }

   @Test
   void nightSpawnAppearsAtNight() {
      WorldState night = new WorldState(18000, 0, false, false, "minecraft:overworld", Set.of(), false);
      LocalSpawnModel model = LocalSpawnModel.build(data, snapshot(List.of(grounded(block("minecraft:stone"), true)), night), CONFIG);
      assertTrue(model.candidates().stream().anyMatch(candidate -> candidate.entry().id.equals("beta-1")));
   }

   @Test
   void conditionKeys() {
      SpawnPosition position = grounded(block("minecraft:stone"), true);
      assertTrue(fits("{\"moonPhase\":\"0,4\"}", position, DAY));
      assertFalse(fits("{\"moonPhase\":\"1-3\"}", position, DAY));
      assertTrue(fits("{\"moonPhase\":\"full\"}", position, DAY));
      assertTrue(fits("{\"timeRange\":\"day\"}", position, DAY));
      assertFalse(fits("{\"timeRange\":\"night\"}", position, DAY));
      assertFalse(fits("{\"isPokeSnack\":false}", position, DAY));
      assertTrue(fits("{\"isSlimeChunk\":false}", position, DAY));
      assertFalse(fits("{\"isSlimeChunk\":true}", position, DAY));
      assertFalse(fits("{\"structures\":[\"minecraft:village_plains\"]}", position, DAY));
      WorldState village = new WorldState(6000, 0, false, false, "minecraft:overworld", Set.of("minecraft:village_plains"), false);
      assertTrue(fits("{\"structures\":[\"minecraft:village_plains\"]}", position, village));
      assertFalse(fits("{\"dimensions\":[\"minecraft:the_nether\"]}", position, DAY));
      // A grounded condition has no fluid field.
      assertTrue(fits("{\"fluid\":\"#minecraft:lava\"}", position, DAY));
      assertFalse(fits("{\"fluid\":\"#minecraft:lava\"}", submerged(), DAY));
      assertTrue(fits("{\"neededNearbyBlocks\":[\"minecraft:stone\"]}", position, DAY));
      assertFalse(fits("{\"neededNearbyBlocks\":[\"minecraft:iron_block\"]}", position, DAY));
   }

   private static boolean fits(String condition, SpawnPosition position, WorldState world) {
      return ConditionMatcher.fits(SpawnCondition.from(JsonParser.parseString(condition).getAsJsonObject()), position, world);
   }

   /** Cobblemon reads dimension ids as resource ids, so a bare {@code overworld} is {@code minecraft:overworld}. */
   @Test
   void dimensionWithoutNamespaceMatchesTheOverworld() {
      SpawnPosition position = grounded(block("minecraft:stone"), true);
      SpawnCondition bare = SpawnCondition.from(JsonParser.parseString("{\"dimensions\":[\"overworld\"]}").getAsJsonObject());
      SpawnCondition nether = SpawnCondition.from(JsonParser.parseString("{\"dimensions\":[\"the_nether\"]}").getAsJsonObject());

      assertTrue(ConditionMatcher.fits(bare, position, DAY));
      assertFalse(ConditionMatcher.fits(nether, position, DAY));
   }
}
