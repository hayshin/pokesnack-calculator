package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.List;
import org.junit.jupiter.api.Test;

class HabitatPolicyTest {
   @Test
   void rejectsVisibleSkyInCaveBiomes() {
      assertTrue(HabitatPolicy.hasCaveSkyConflict(true, entryWith("canSeeSky", true)));
      assertFalse(HabitatPolicy.hasCaveSkyConflict(false, entryWith("canSeeSky", true)));
      assertFalse(HabitatPolicy.hasCaveSkyConflict(true, entryWith("canSeeSky", false)));
   }

   @Test
   void rejectsBrightSkyLightButNotOrdinaryBlockLight() {
      assertTrue(HabitatPolicy.hasCaveSkyConflict(true, entryWith("minSkyLight", 8)));
      assertFalse(HabitatPolicy.hasCaveSkyConflict(true, entryWith("minSkyLight", 7)));
      assertFalse(HabitatPolicy.hasCaveSkyConflict(true, entryWith("minLight", 8)));
   }

   @Test
   void rejectsOnlyGroundedRoutesFromOceanBiomes() {
      assertTrue(HabitatPolicy.hasGroundedOceanConflict(true, "grounded"));
      assertFalse(HabitatPolicy.hasGroundedOceanConflict(true, "seafloor"));
      assertFalse(HabitatPolicy.hasGroundedOceanConflict(true, "submerged"));
      assertFalse(HabitatPolicy.hasGroundedOceanConflict(false, "grounded"));

      assertEquals(0, HabitatPolicy.rankForSignals(true, true, false, true, true, "grounded", false, false));
      assertEquals(0, HabitatPolicy.rankForSignals(true, true, false, true, true, "seafloor", true, false));
      assertEquals(0, HabitatPolicy.rankForSignals(true, true, false, true, true, "submerged", true, false));
   }

   private static SpawnEntry entryWith(String text, boolean flag) {
      JsonObject json = new JsonObject();
      json.addProperty(text, flag);
      return entryWith(json);
   }

   private static SpawnEntry entryWith(String text, int number) {
      JsonObject json = new JsonObject();
      json.addProperty(text, number);
      return entryWith(json);
   }

   private static SpawnEntry entryWith(JsonObject json) {
      return new SpawnEntry(
         "test-route",
         "testmon",
         "testmon",
         "grounded",
         "common",
         1.0,
         List.of(SpawnCondition.from(json)),
         List.of(),
         List.of()
      );
   }
}
