package dev.hayshin.pokesnackcalc.testing;

import dev.hayshin.pokesnackcalc.calc.BiomeLookup;
import dev.hayshin.pokesnackcalc.calc.BiomeMatcher;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SeasoningCatalog;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.util.Identifier;

/**
 * Shared test data: Cobblemon fixtures plus hand-written Cobbleverse-shaped spawns, and a fixed biome/tag map.
 * Loading the index also installs the fixture ingredient catalog and the default snack config.
 */
public final class Fixtures {
   private static DataIndex index;

   private Fixtures() {
   }

   public static synchronized DataIndex index() {
      if (index == null) {
         List<Path> roots = List.of(resource("fixtures/cobblemon"), resource("fixtures/synthetic"));
         index = DataIndex.fromDataRoots(roots, modId -> false);
         SeasoningCatalog.install(SeasoningCatalog.fromDataRoots(roots));
         SnackConfig.install(SnackConfig.defaults());
      }

      return index;
   }

   public static BiomeLookup biomes() {
      Map<Identifier, Set<Identifier>> tags = new LinkedHashMap<>();
      tags.put(id("minecraft:savanna"), tagSet("cobblemon:is_savanna", "cobblemon:is_overworld", "cobblemon:is_arid", "cobblemon:is_grassland"));
      tags.put(id("minecraft:badlands"), tagSet("cobblemon:is_badlands", "cobblemon:is_overworld", "cobblemon:is_arid"));
      tags.put(id("minecraft:jungle"), tagSet("cobblemon:is_jungle", "cobblemon:is_overworld", "cobblemon:is_temperate"));
      tags.put(id("minecraft:desert"), tagSet("cobblemon:is_desert", "cobblemon:is_overworld", "cobblemon:is_arid"));
      tags.put(id("minecraft:plains"), tagSet("cobblemon:is_overworld", "cobblemon:is_temperate", "cobblemon:is_grassland"));
      tags.put(id("minecraft:nether_wastes"), tagSet("minecraft:is_nether", "cobblemon:nether/is_wasteland"));
      return BiomeLookup.ofTags(tags);
   }

   public static BiomeMatcher biome(String id) {
      return BiomeMatcher.create(biomes(), id).orElseThrow();
   }

   public static Path resource(String name) {
      try {
         return Path.of(Fixtures.class.getClassLoader().getResource(name).toURI());
      } catch (URISyntaxException e) {
         throw new IllegalStateException(e);
      }
   }

   private static Identifier id(String id) {
      return Identifier.of(id);
   }

   private static Set<Identifier> tagSet(String... ids) {
      return Stream.of(ids).map(Identifier::of).collect(Collectors.toUnmodifiableSet());
   }
}
