package dev.hayshin.pokesnackcalc.local;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The entity gap Cobblemon's AreaSpawnablePositionResolver applies around living entities. */
class NearbyEntityTest {
   @Test
   void measuresFromTheBlockCornerAndExcludesTheExactDistance() {
      NearbyEntity axolotl = new NearbyEntity("Axolotl", 16.0, 0.0, 0.0);
      assertFalse(axolotl.blocks(0, 0, 0, 16.0), "exactly 16 blocks away is not closer than 16");
      assertTrue(axolotl.blocks(1, 0, 0, 16.0));
      assertFalse(axolotl.blocks(1, 0, 0, 8.0), "Cobblemon's default gap of 8 lets the same spot through");
   }

   @Test
   void cobbleverseGapCoversAWholeSnackZoneFromItsCentre() {
      // A 17x17x17 zone's farthest corner is sqrt(3) * 8.5 ≈ 14.7 blocks from its centre, inside a 16-block gap.
      NearbyEntity bat = new NearbyEntity("Bat", 8.5, 8.5, 8.5);
      for (int x = 0; x < 17; x++) {
         for (int y = 0; y < 17; y++) {
            for (int z = 0; z < 17; z++) {
               assertTrue(bat.blocks(x, y, z, 16.0));
            }
         }
      }

      assertEquals(Math.sqrt(3) * 8.5, bat.distanceTo(0, 0, 0), 1e-9);
   }
}
