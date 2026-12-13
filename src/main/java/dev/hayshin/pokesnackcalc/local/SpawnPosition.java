package dev.hayshin.pokesnackcalc.local;

import dev.hayshin.pokesnackcalc.calc.BiomeMatcher;
import java.util.List;

/**
 * One spot the snack's spawner could use, with what Cobblemon's position calculators record for it.
 *
 * @param light combined block and sky light of the block above, after the time of day's darkening
 * @param skyLight raw sky light of the block above
 * @param canSeeSky whether the block above sees the sky
 * @param height free space above, as the type's calculator measures it
 * @param depth fluid depth for submerged and surface spots, 0 otherwise
 * @param baseBlock the block at this position (the floor, or the fluid block for submerged and surface spots)
 * @param fluid the fluid at this position, or null when there is none
 * @param fluidIsSource whether that fluid is a source block
 * @param nearbyBlocks distinct blocks within Cobblemon's nearby-block range, clipped to the spawn zone
 * @param space answers whether a spawn of a given size fits here ({@code AreaSpawnablePosition.hasSpace})
 */
public record SpawnPosition(
   PositionType type,
   int x,
   int y,
   int z,
   int light,
   int skyLight,
   boolean canSeeSky,
   int height,
   int depth,
   BiomeMatcher biome,
   RegistryRef baseBlock,
   RegistryRef fluid,
   boolean fluidIsSource,
   List<RegistryRef> nearbyBlocks,
   SpaceCheck space
) {
   public SpawnPosition {
      nearbyBlocks = List.copyOf(nearbyBlocks);
   }

   /** Whether a spawn needing this many blocks across and up fits at a position. */
   @FunctionalInterface
   public interface SpaceCheck {
      SpaceCheck ALWAYS = (width, height) -> true;

      boolean hasSpace(int width, int height);
   }
}
