package dev.hayshin.pokesnackcalc.calc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpawnEnvironmentProfileTest {
   /** Dawn runs 22300-23999 and night 12542-23459: a night spawn can take a dawn target's spot. */
   @Test
   void nightSpawnsCompeteWithDawnAndMorningTargets() {
      SpawnEntry night = timed("night");

      assertTrue(SpawnEnvironmentProfile.fromTarget(timed("dawn")).isCompatible(night));
      assertTrue(SpawnEnvironmentProfile.fromTarget(timed("morning")).isCompatible(night));
      assertFalse(SpawnEnvironmentProfile.fromTarget(timed("noon")).isCompatible(night));
      assertFalse(SpawnEnvironmentProfile.fromTarget(timed("day")).isCompatible(night));
   }

   private static SpawnEntry timed(String timeRange) {
      SpawnCondition condition = SpawnCondition.from(JsonParser.parseString("{\"timeRange\":\"" + timeRange + "\"}").getAsJsonObject());
      return new SpawnEntry(timeRange, "test", "test", "grounded", "common", 1.0, List.of(condition), List.of(), List.of());
   }
}
