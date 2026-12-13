package dev.hayshin.pokesnackcalc.local;

import java.util.Set;

/**
 * The world-wide facts spawn conditions check.
 *
 * @param timeOfDay the world's day time; conditions use it modulo 24000
 * @param moonPhase 0 (full) to 7
 * @param dimension dimension id, such as {@code minecraft:overworld}
 * @param structures structure selectors the user says the snack is inside, exactly as written in spawn files; the
 *     client cannot see structures, so this is the user's word
 * @param slimeChunk whether the snack's chunk is a slime chunk; the client does not know the seed, so this is
 *     normally false
 */
public record WorldState(long timeOfDay, int moonPhase, boolean raining, boolean thundering, String dimension, Set<String> structures, boolean slimeChunk) {
   public WorldState {
      structures = Set.copyOf(structures);
   }

   public int dayTime() {
      return (int)Math.floorMod(this.timeOfDay, 24000L);
   }
}
