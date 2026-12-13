package dev.hayshin.pokesnackcalc.local;

import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.List;

/**
 * Evaluates spawn conditions at a scanned position, mirroring Cobblemon's {@code SpawningCondition.fits} and the
 * area, grounded, seafloor, submerged and surface subclasses. The condition class follows the spawn's position
 * type, so a grounded spawn's condition never checks {@code fluid}, for example.
 */
public final class ConditionMatcher {
   private ConditionMatcher() {
   }

   /**
    * {@code SpawnDetail.isSatisfiedBy} for a snack spawner: conditions are alternatives, any anticondition vetoes,
    * and a spawn bigger than one block needs room ({@code AreaSpawnablePosition.postFilter}).
    */
   public static boolean entryFits(SpawnEntry entry, int spawnWidth, int spawnHeight, SpawnPosition position, WorldState world) {
      if (PositionType.fromId(entry.context) != position.type()) {
         return false;
      }

      if (!entry.conditions.isEmpty() && entry.conditions.stream().noneMatch(condition -> fits(condition, position, world))) {
         return false;
      }

      if (entry.antiConditions.stream().anyMatch(condition -> fits(condition, position, world))) {
         return false;
      }

      return spawnWidth <= 1 && spawnHeight <= 1 || position.space().hasSpace(spawnWidth, spawnHeight);
   }

   /** A spawn's weight at a position: its base weight times every weight multiplier that applies there. */
   public static double weightAt(SpawnEntry entry, SpawnPosition position, WorldState world) {
      double weight = entry.weight;
      for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
         if (appliesAt(multiplier.conditions(), multiplier.antiConditions(), position, world)) {
            weight *= multiplier.multiplier();
         }
      }

      return weight;
   }

   private static boolean appliesAt(List<SpawnCondition> conditions, List<SpawnCondition> antiConditions, SpawnPosition position, WorldState world) {
      return (conditions.isEmpty() || conditions.stream().anyMatch(condition -> fits(condition, position, world)))
         && (antiConditions.isEmpty() || antiConditions.stream().noneMatch(condition -> fits(condition, position, world)));
   }

   /** One condition at one position, for a snack spawner. */
   public static boolean fits(SpawnCondition condition, SpawnPosition position, WorldState world) {
      // Lavafloor spawns read their conditions as grounded conditions, which never accept a lavafloor position.
      if (position.type() == PositionType.LAVAFLOOR) {
         return false;
      }

      return fitsBase(condition, position, world) && fitsArea(condition, position) && fitsType(condition, position);
   }

   private static boolean fitsBase(SpawnCondition condition, SpawnPosition position, WorldState world) {
      if (!condition.allowsPokeSnack()) {
         return false;
      } else if (outside(position.x(), condition.minX, condition.maxX)
         || outside(position.y(), condition.minY, condition.maxY)
         || outside(position.z(), condition.minZ, condition.maxZ)) {
         return false;
      } else if (condition.moonPhaseRange != null && !IntRanges.moonContains(condition.moonPhaseRange, world.moonPhase())) {
         return false;
      } else if (outside(position.light(), condition.minLight, condition.maxLight)
         || outside(position.skyLight(), condition.minSkyLight, condition.maxSkyLight)) {
         return false;
      } else if (condition.timeRange != null && !IntRanges.timeContains(condition.timeRange, world.dayTime())) {
         return false;
      } else if (condition.canSeeSky != null && condition.canSeeSky != position.canSeeSky()) {
         return false;
      } else if (condition.isRaining != null && condition.isRaining != world.raining()) {
         return false;
      } else if (condition.isThundering != null && condition.isThundering != world.thundering()) {
         return false;
      } else if (!condition.dimensions.isEmpty() && condition.dimensions.stream().noneMatch(world.dimension()::equals)) {
         return false;
      } else if (!condition.markers.isEmpty()) {
         // Snack positions carry no markers.
         return false;
      } else if (!condition.biomes.isEmpty() && condition.biomes.stream().noneMatch(position.biome()::matchesSelector)) {
         return false;
      } else if (!condition.structures.isEmpty() && condition.structures.stream().noneMatch(world.structures()::contains)) {
         return false;
      } else {
         // Only isSlimeChunk: true is checked; false means "don't care" in Cobblemon.
         return !Boolean.TRUE.equals(condition.isSlimeChunk) || world.slimeChunk();
      }
   }

   private static boolean fitsArea(SpawnCondition condition, SpawnPosition position) {
      if (outside(position.height(), condition.minHeight, condition.maxHeight)) {
         return false;
      }

      return condition.neededNearbyBlocks.isEmpty()
         || position.nearbyBlocks().stream().anyMatch(block -> block.matchesAny(condition.neededNearbyBlocks));
   }

   private static boolean fitsType(SpawnCondition condition, SpawnPosition position) {
      return switch (position.type()) {
         case GROUNDED, SEAFLOOR -> condition.neededBaseBlocks.isEmpty() || position.baseBlock().matchesAny(condition.neededBaseBlocks);
         case SUBMERGED -> !outside(position.depth(), condition.minDepth, condition.maxDepth)
            && (condition.fluidIsSource == null || condition.fluidIsSource == position.fluidIsSource())
            && fluidMatches(condition, position);
         case SURFACE -> !outside(position.depth(), condition.minDepth, condition.maxDepth) && fluidMatches(condition, position);
         case LAVAFLOOR -> false;
      };
   }

   private static boolean fluidMatches(SpawnCondition condition, SpawnPosition position) {
      return position.fluid() != null && (condition.fluid.isEmpty() || position.fluid().matchesAny(condition.fluid));
   }

   private static boolean outside(int value, Integer min, Integer max) {
      return min != null && value < min || max != null && value > max;
   }
}
