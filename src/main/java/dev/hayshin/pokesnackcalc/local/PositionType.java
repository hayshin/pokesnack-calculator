package dev.hayshin.pokesnackcalc.local;

import java.util.Locale;

/** Cobblemon's area spawnable position types, in the order its calculators are tried. */
public enum PositionType {
   GROUNDED,
   SEAFLOOR,
   LAVAFLOOR,
   SUBMERGED,
   SURFACE;

   /** The id used in spawn files and in {@code spawnablePositionTypeWeights}. */
   public String id() {
      return this.name().toLowerCase(Locale.ROOT);
   }

   /** Returns the type for a spawn file id, or null when it is not an area type (fishing, unknown). */
   public static PositionType fromId(String id) {
      if (id == null) {
         return null;
      }

      for (PositionType type : values()) {
         if (type.id().equalsIgnoreCase(id.trim())) {
            return type;
         }
      }

      return null;
   }
}
