package dev.hayshin.pokesnackcalc.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.Ingredient;
import dev.hayshin.pokesnackcalc.testing.Fixtures;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SeasoningCatalogTest {
   @Test
   void cobblemonFixturesIncludeEggantWithDittoBoost() {
      SeasoningCatalog catalog = SeasoningCatalog.fromDataRoots(List.of(Fixtures.resource("fixtures/cobblemon")));
      Ingredient eggant = catalog.ingredient("cobblemon:eggant_berry");
      assertNotNull(eggant, "Eggant comes in through #cobblemon:berries nested in the bait_seasoning tag");
      assertEquals(List.of(new BaitEffect("cobblemon:egg_group", "minecraft:ditto", 1.0, 10.0)), eggant.effects());
      assertTrue(catalog.warnings().isEmpty(), catalog.warnings().toString());
   }

   @Test
   void itemsOutsideTheSeasoningTagAreExcluded() {
      SeasoningCatalog catalog = SeasoningCatalog.fromDataRoots(List.of(Fixtures.resource("fixtures/cobblemon")));
      assertNull(catalog.ingredient("cobblemon:sweet_heart"), "Sweet Heart has bait effects but does not fit in a snack");
      assertNotNull(catalog.ingredient("minecraft:enchanted_golden_apple"));
   }

   @Test
   void resolvesTagSourcesSeasoningEffectsAndNestedTags(@TempDir Path root) throws IOException {
      write(root, "cobblemon/tags/item/recipe_filters/bait_seasoning.json", "{\"values\": [\"#test:fruit\", {\"id\": \"test:solo\", \"required\": false}]}");
      write(root, "test/tags/item/fruit.json", "{\"values\": [\"test:pear\", \"#test:fruit\"]}");
      write(root, "test/spawn_bait_effects/fruit.json",
         "{\"item\": \"#test:fruit\", \"effects\": [{\"type\": \"cobblemon:rarity_bucket\", \"chance\": 1.0, \"value\": 1}]}");
      write(root, "test/seasonings/solo.json",
         "{\"ingredient\": \"test:solo\", \"baitEffects\": [{\"type\": \"bite_time\", \"chance\": 0.5, \"value\": 0.5}]}");
      write(root, "test/seasonings/plain.json", "{\"ingredient\": \"test:pear\", \"colour\": \"red\"}");

      SeasoningCatalog catalog = SeasoningCatalog.fromDataRoots(List.of(root));

      assertEquals(List.of("test:pear", "test:solo"), catalog.ingredients().stream().map(Ingredient::itemId).toList());
      assertEquals(List.of(new BaitEffect("cobblemon:rarity_bucket", null, 1.0, 1.0)), catalog.ingredient("test:pear").effects());
      assertEquals(List.of(new BaitEffect("minecraft:bite_time", null, 0.5, 0.5)), catalog.ingredient("test:solo").effects());
   }

   @Test
   void warnsWhenTheSeasoningTagIsMissing(@TempDir Path root) throws IOException {
      write(root, "test/spawn_bait_effects/pear.json",
         "{\"item\": \"test:pear\", \"effects\": [{\"type\": \"cobblemon:rarity_bucket\", \"chance\": 1.0, \"value\": 1}]}");
      SeasoningCatalog catalog = SeasoningCatalog.fromDataRoots(List.of(root));
      assertTrue(catalog.ingredients().isEmpty());
      assertFalse(catalog.warnings().isEmpty());
   }

   private static void write(Path root, String relative, String json) throws IOException {
      Path file = root.resolve(relative);
      Files.createDirectories(file.getParent());
      Files.writeString(file, json);
   }
}
