package dev.hayshin.pokesnackcalc.local;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a snack at one spot would see: its spawn positions and the world state.
 *
 * @param positions spawn positions in the snack's zone
 * @param blockedPositions positions Cobblemon skips because a living entity is within its minimum distance
 * @param blockers the entities that blocked at least one position, most positions first
 */
public record LocalSnapshot(List<SpawnPosition> positions, List<SpawnPosition> blockedPositions, WorldState world, List<Blocker> blockers) {
   /** The zone scan order (x, then y, then z), which Cobblemon's resolver also uses. */
   private static final Comparator<SpawnPosition> SCAN_ORDER = Comparator.comparingInt(SpawnPosition::x)
      .thenComparingInt(SpawnPosition::y)
      .thenComparingInt(SpawnPosition::z);

   public LocalSnapshot {
      positions = List.copyOf(positions);
      blockedPositions = List.copyOf(blockedPositions);
      blockers = List.copyOf(blockers);
   }

   /** One blocking entity: its name, distance from the snack and how many spawn spots it alone or jointly blocks. */
   public record Blocker(String name, double distance, int spots) {
   }

   public int blockedByEntities() {
      return this.blockedPositions.size();
   }

   /** True when there were spawn spots but nearby entities blocked every one. */
   public boolean fullyBlocked() {
      return this.positions.isEmpty() && !this.blockedPositions.isEmpty();
   }

   /** The same zone once the blocking entities are gone. */
   public LocalSnapshot withoutEntityGap() {
      List<SpawnPosition> all = new ArrayList<>(this.positions);
      all.addAll(this.blockedPositions);
      all.sort(SCAN_ORDER);
      return new LocalSnapshot(all, List.of(), this.world, List.of());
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
