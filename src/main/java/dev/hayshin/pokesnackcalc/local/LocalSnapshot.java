package dev.hayshin.pokesnackcalc.local;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a snack at one spot would see: its spawn positions and the world state.
 *
 * @param anchorX the snack's block position
 * @param positions spawn positions in the snack's zone
 * @param blockedByEntities positions skipped because a living entity is within Cobblemon's minimum distance
 * @param blockers the entities that blocked at least one position, most positions first
 * @param virtualSnack true when no snack is placed yet and one was assumed at the anchor
 * @param ignoringEntities true when the entity gap was switched off to show what spawns once the area is clear
 */
public record LocalSnapshot(
   int anchorX,
   int anchorY,
   int anchorZ,
   List<SpawnPosition> positions,
   WorldState world,
   int blockedByEntities,
   List<Blocker> blockers,
   boolean virtualSnack,
   boolean ignoringEntities
) {
   public LocalSnapshot {
      positions = List.copyOf(positions);
      blockers = List.copyOf(blockers);
   }

   /** One blocking entity: its name, distance from the snack and how many spawn spots it alone or jointly blocks. */
   public record Blocker(String name, double distance, int spots) {
   }

   /** True when there were spawn spots but nearby entities blocked every one. */
   public boolean fullyBlocked() {
      return this.positions.isEmpty() && this.blockedByEntities > 0;
   }

   public Map<PositionType, Integer> positionCounts() {
      Map<PositionType, Integer> counts = new EnumMap<>(PositionType.class);
      for (SpawnPosition position : this.positions) {
         counts.merge(position.type(), 1, Integer::sum);
      }

      return counts;
   }

   /** Biome ids in range with their position counts, most common first. */
   public Map<String, Integer> biomeCounts() {
      Map<String, Integer> counts = new LinkedHashMap<>();
      for (SpawnPosition position : this.positions) {
         counts.merge(position.biome().biomeId().toString(), 1, Integer::sum);
      }

      Map<String, Integer> sorted = new LinkedHashMap<>();
      counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
      return sorted;
   }
}
