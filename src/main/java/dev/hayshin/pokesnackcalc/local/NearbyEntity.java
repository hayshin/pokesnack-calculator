package dev.hayshin.pokesnackcalc.local;

/**
 * A living entity near the snack zone. Cobblemon's {@code AreaSpawnablePositionResolver} skips every spot whose block
 * corner is closer than {@code minimumDistanceBetweenEntities} to one of these (the cause player excluded).
 *
 * @param name the entity's display name, for telling the player what to move
 */
public record NearbyEntity(String name, double x, double y, double z) {
   /** {@code Vec3.closerThan}: strictly inside the gap, measured from the block's corner. */
   public boolean blocks(int blockX, int blockY, int blockZ, double minimumDistance) {
      return this.distanceSquaredTo(blockX, blockY, blockZ) < minimumDistance * minimumDistance;
   }

   public double distanceTo(double otherX, double otherY, double otherZ) {
      return Math.sqrt(this.distanceSquaredTo(otherX, otherY, otherZ));
   }

   private double distanceSquaredTo(double otherX, double otherY, double otherZ) {
      double dx = this.x - otherX;
      double dy = this.y - otherY;
      double dz = this.z - otherZ;
      return dx * dx + dy * dy + dz * dz;
   }
}
