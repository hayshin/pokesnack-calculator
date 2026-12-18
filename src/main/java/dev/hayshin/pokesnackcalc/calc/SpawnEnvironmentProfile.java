package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.local.IntRanges;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class SpawnEnvironmentProfile {
   public final SpawnEntry targetEntry;
   public final String context;
   private final SpawnEnvironmentProfile.Range skyLight;
   private final SpawnEnvironmentProfile.Range light;
   private final SpawnEnvironmentProfile.Range x;
   private final SpawnEnvironmentProfile.Range y;
   private final SpawnEnvironmentProfile.Range z;
   private final SpawnEnvironmentProfile.Range width;
   private final SpawnEnvironmentProfile.Range height;
   private final SpawnEnvironmentProfile.Range depth;
   private final Boolean canSeeSky;
   private final Boolean isRaining;
   private final Boolean isThundering;
   private final Boolean isSlimeChunk;
   private final Boolean fluidIsSource;
   private final Integer moonPhase;
   private final List<List<String>> fluidGroups;
   private final List<String> timeRanges;

   private SpawnEnvironmentProfile(SpawnEntry targetEntry) {
      this.targetEntry = targetEntry;
      this.context = targetEntry.context;
      SpawnEnvironmentProfile.MutableRange skyLightRange = new SpawnEnvironmentProfile.MutableRange(0, 15);
      SpawnEnvironmentProfile.MutableRange lightRange = new SpawnEnvironmentProfile.MutableRange(0, 15);
      SpawnEnvironmentProfile.MutableRange yRange = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange widthRange = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange heightRange = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange depthRange = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange xRange = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange zRange = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      Boolean needsSky = null;
      Boolean needsRain = null;
      Boolean needsThunder = null;
      Boolean needsSlimeChunk = null;
      Boolean needsSourceFluid = null;
      Integer requiredMoonPhase = null;
      List<List<String>> fluidSelectorGroups = new ArrayList<>();
      List<String> requiredTimeRanges = new ArrayList<>();

      for (SpawnCondition condition : targetEntry.conditions) {
         skyLightRange.apply(condition.minSkyLight, condition.maxSkyLight);
         lightRange.apply(condition.minLight, condition.maxLight);
         yRange.apply(condition.minY, condition.maxY);
         widthRange.apply(condition.minWidth, condition.maxWidth);
         heightRange.apply(condition.minHeight, condition.maxHeight);
         depthRange.apply(condition.minDepth, condition.maxDepth);
         xRange.apply(condition.minX, condition.maxX);
         zRange.apply(condition.minZ, condition.maxZ);
         if (condition.canSeeSky != null) {
            needsSky = mergeBoolean(needsSky, condition.canSeeSky);
         }

         if (condition.isRaining != null) {
            needsRain = mergeBoolean(needsRain, condition.isRaining);
         }

         if (condition.isThundering != null) {
            needsThunder = mergeBoolean(needsThunder, condition.isThundering);
         }

         if (condition.isSlimeChunk != null) {
            needsSlimeChunk = mergeBoolean(needsSlimeChunk, condition.isSlimeChunk);
         }

         if (condition.fluidIsSource != null) {
            needsSourceFluid = mergeBoolean(needsSourceFluid, condition.fluidIsSource);
         }

         if (requiredMoonPhase == null && condition.moonPhase != null) {
            requiredMoonPhase = condition.moonPhase;
         }

         if (!condition.fluid.isEmpty()) {
            fluidSelectorGroups.add(condition.fluid);
         }

         if (condition.timeRange != null && !condition.timeRange.isBlank()) {
            requiredTimeRanges.add(condition.timeRange);
         }
      }

      this.skyLight = skyLightRange.toRange();
      this.light = lightRange.toRange();
      this.x = xRange.toRange();
      this.y = yRange.toRange();
      this.z = zRange.toRange();
      this.width = widthRange.toRange();
      this.height = heightRange.toRange();
      this.depth = depthRange.toRange();
      this.canSeeSky = needsSky;
      this.isRaining = needsRain;
      this.isThundering = needsThunder;
      this.isSlimeChunk = needsSlimeChunk;
      this.fluidIsSource = needsSourceFluid;
      this.moonPhase = requiredMoonPhase;
      this.fluidGroups = List.copyOf(fluidSelectorGroups);
      this.timeRanges = List.copyOf(requiredTimeRanges);
   }

   public static SpawnEnvironmentProfile fromTarget(SpawnEntry entry) {
      return new SpawnEnvironmentProfile(entry);
   }

   public boolean isCompatible(SpawnEntry entry) {
      if (entry == null) {
         return false;
      }

      if ("fishing".equals(entry.context)) {
         return false;
      }

      if (!Objects.equals(this.context, entry.context)) {
         return false;
      }

      // A structure-only spawn competes only when the target route itself is inside an overlapping structure.
      if (entry.hasStructureConstraint()
         && (!this.targetEntry.hasStructureConstraint() || !StructureSelectorPolicy.routesMayOverlap(this.targetEntry, entry))) {
         return false;
      }

      if (!dimensionsMayOverlap(this.targetEntry, entry)) {
         return false;
      }

      if (!blocksMayBeShared(this.targetEntry, entry)) {
         return false;
      }

      for (SpawnCondition condition : entry.conditions) {
         if (!this.compatible(condition)) {
            return false;
         }
      }

      for (SpawnCondition condition : entry.antiConditions) {
         if (condition.hasNonBiomeConstraint() && this.definitelySatisfies(condition)) {
            return false;
         }
      }

      return true;
   }

   public boolean compatible(SpawnCondition condition) {
      if (condition == null) {
         return true;
      }

      return condition.allowsPokeSnack() && this.environmentCompatible(condition);
   }

   /**
    * Whether a fishing spawn can bite at the target fishing route's spot with this rod. Mirrors
    * FishingSpawningCondition.fits for the rod-dependent parts: rodType must be the rod's id, and the rod's Lure level
    * must be at least minLureLevel (maxLureLevel is only checked together with minLureLevel, as in Cobblemon).
    */
   public boolean isFishingCompatible(SpawnEntry entry, String rodId, int lureLevel) {
      if (entry == null || !entry.isFishingRoute()) {
         return false;
      }

      if (entry.hasStructureConstraint()
         && (!this.targetEntry.hasStructureConstraint() || !StructureSelectorPolicy.routesMayOverlap(this.targetEntry, entry))) {
         return false;
      }

      if (!dimensionsMayOverlap(this.targetEntry, entry)) {
         return false;
      }

      for (SpawnCondition condition : entry.conditions) {
         if (!this.environmentCompatible(condition) || !rodFits(condition, rodId, lureLevel)) {
            return false;
         }
      }

      for (SpawnCondition condition : entry.antiConditions) {
         if (condition.hasNonBiomeConstraint() && !condition.hasFishingRequirement() && this.definitelySatisfies(condition)) {
            return false;
         }
      }

      return true;
   }

   /** FishingSpawningCondition.fits: the rodType and lure-level checks. */
   public static boolean rodFits(SpawnCondition condition, String rodId, int lureLevel) {
      if (condition.minLureLevel != null) {
         if (lureLevel < condition.minLureLevel) {
            return false;
         }

         if (condition.maxLureLevel != null && lureLevel > condition.maxLureLevel) {
            return false;
         }
      }

      return condition.rodTypes.isEmpty() || condition.rodTypes.stream().anyMatch(type -> sameRod(type, rodId));
   }

   /** Rod ids compared with Cobblemon's default namespace ({@code asIdentifierDefaultingNamespace}). */
   public static boolean sameRod(String first, String second) {
      return first != null && second != null && rodKey(first).equals(rodKey(second));
   }

   private static String rodKey(String id) {
      String lower = id.trim().toLowerCase(Locale.ROOT);
      return lower.indexOf(':') >= 0 ? lower : "cobblemon:" + lower;
   }

   private boolean environmentCompatible(SpawnCondition condition) {
      if (condition == null) {
         return true;
      } else if (this.canSeeSky != null && condition.canSeeSky != null && !this.canSeeSky.equals(condition.canSeeSky)) {
         return false;
      } else if (this.isRaining != null && condition.isRaining != null && !this.isRaining.equals(condition.isRaining)) {
         return false;
      } else if (this.isThundering != null && condition.isThundering != null && !this.isThundering.equals(condition.isThundering)) {
         return false;
      } else if (this.isSlimeChunk != null && condition.isSlimeChunk != null && !this.isSlimeChunk.equals(condition.isSlimeChunk)) {
         return false;
      } else if (this.moonPhase != null && condition.moonPhase != null && !this.moonPhase.equals(condition.moonPhase)) {
         return false;
      } else if (this.fluidIsSource != null && condition.fluidIsSource != null && !this.fluidIsSource.equals(condition.fluidIsSource)) {
         return false;
      } else if (!this.skyLight.overlaps(condition.minSkyLight, condition.maxSkyLight)) {
         return false;
      } else if (!this.light.overlaps(condition.minLight, condition.maxLight)) {
         return false;
      } else if (!this.x.overlaps(condition.minX, condition.maxX)) {
         return false;
      } else if (!this.y.overlaps(condition.minY, condition.maxY)) {
         return false;
      } else if (!this.z.overlaps(condition.minZ, condition.maxZ)) {
         return false;
      } else if (!this.width.overlaps(condition.minWidth, condition.maxWidth)) {
         return false;
      } else if (!this.height.overlaps(condition.minHeight, condition.maxHeight)) {
         return false;
      } else if (!this.depth.overlaps(condition.minDepth, condition.maxDepth)) {
         return false;
      } else {
         return !this.fluidGroups.isEmpty() && !condition.fluid.isEmpty() && !this.fluidMayOverlap(condition.fluid)
            ? false
            : this.timeRanges.isEmpty() || condition.timeRange == null || this.timeRangesMayOverlap(condition.timeRange);
      }
   }

   public boolean definitelySatisfies(SpawnCondition condition) {
      return condition == null || !condition.hasBiomeConstraint() && this.definitelySatisfiesBesidesBiome(condition);
   }

   /** Like {@link #definitelySatisfies}, for a caller that has already checked the condition's biomes itself. */
   public boolean definitelySatisfiesBesidesBiome(SpawnCondition condition) {
      if (condition == null) {
         return true;
      } else if (!condition.dimensions.isEmpty()
         || !condition.structures.isEmpty()
         || !condition.neededBaseBlocks.isEmpty()
         || !condition.neededNearbyBlocks.isEmpty()
         || !condition.labels.isEmpty()
         || condition.labelMode != null
         || condition.hasFishingRequirement()
         || !condition.allowsPokeSnack()
         || !condition.markers.isEmpty()
         || condition.moonPhase == null && condition.moonPhaseRange != null
         || !condition.unknownKeys.isEmpty()) {
         return false;
      } else if (condition.canSeeSky != null && !Objects.equals(this.canSeeSky, condition.canSeeSky)) {
         return false;
      } else if (condition.isRaining != null && !Objects.equals(this.isRaining, condition.isRaining)) {
         return false;
      } else if (condition.isThundering != null && !Objects.equals(this.isThundering, condition.isThundering)) {
         return false;
      } else if (condition.isSlimeChunk != null && !Objects.equals(this.isSlimeChunk, condition.isSlimeChunk)) {
         return false;
      } else if (condition.moonPhase != null && !Objects.equals(this.moonPhase, condition.moonPhase)) {
         return false;
      } else if (condition.fluidIsSource != null && !Objects.equals(this.fluidIsSource, condition.fluidIsSource)) {
         return false;
      } else if (!this.skyLight.isWithin(condition.minSkyLight, condition.maxSkyLight)) {
         return false;
      } else if (!this.light.isWithin(condition.minLight, condition.maxLight)) {
         return false;
      } else if (!this.x.isWithin(condition.minX, condition.maxX)) {
         return false;
      } else if (!this.y.isWithin(condition.minY, condition.maxY)) {
         return false;
      } else if (!this.z.isWithin(condition.minZ, condition.maxZ)) {
         return false;
      } else if (!this.width.isWithin(condition.minWidth, condition.maxWidth)) {
         return false;
      } else if (!this.height.isWithin(condition.minHeight, condition.maxHeight)) {
         return false;
      } else if (!this.depth.isWithin(condition.minDepth, condition.maxDepth)) {
         return false;
      } else {
         return !condition.fluid.isEmpty() && !this.fluidMayOverlap(condition.fluid) ? false : condition.timeRange == null || this.timeRangesWithin(condition.timeRange);
      }
   }

   public String summary() {
      List<String> parts = this.targetEntry.requirementSummaryParts();
      return parts.isEmpty() ? "No extra conditions" : String.join(" • ", parts);
   }

   /** Spawns limited to dimensions compete only in a matching dimension; a target without one is in the overworld. */
   static boolean dimensionsMayOverlap(SpawnEntry target, SpawnEntry competitor) {
      Set<String> competitorDimensions = dimensions(competitor);
      if (competitorDimensions.isEmpty()) {
         return true;
      }

      Set<String> targetDimensions = dimensions(target);
      if (targetDimensions.isEmpty()) {
         targetDimensions = Set.of(OVERWORLD);
      }

      return targetDimensions.stream().anyMatch(competitorDimensions::contains);
   }

   private static final String OVERWORLD = "minecraft:overworld";

   /**
    * Biome mode assumes nothing special is built or generated next to the snack. A spawn that needs particular
    * nearby blocks (Meltan next to an iron block, Darmanitan next to desert pyramid blocks) competes only when the
    * target route needs matching nearby blocks too. Required base blocks must also be able to match the target's.
    */
   static boolean blocksMayBeShared(SpawnEntry target, SpawnEntry competitor) {
      List<String> targetNearby = new ArrayList<>();
      target.conditions.forEach(condition -> targetNearby.addAll(condition.neededNearbyBlocks));
      for (SpawnCondition condition : competitor.conditions) {
         if (!condition.neededNearbyBlocks.isEmpty() && !anySelectorOverlaps(condition.neededNearbyBlocks, targetNearby)) {
            return false;
         }

         if (!condition.neededBaseBlocks.isEmpty()) {
            for (SpawnCondition targetCondition : target.conditions) {
               if (!targetCondition.neededBaseBlocks.isEmpty() && !anySelectorOverlaps(condition.neededBaseBlocks, targetCondition.neededBaseBlocks)) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   private static boolean anySelectorOverlaps(List<String> first, List<String> second) {
      for (String a : first) {
         for (String b : second) {
            if (selectorMayOverlap(a, b)) {
               return true;
            }
         }
      }

      return false;
   }

   private static Set<String> dimensions(SpawnEntry entry) {
      Set<String> dimensions = new java.util.HashSet<>();
      for (SpawnCondition condition : entry.conditions) {
         for (String dimension : condition.dimensions) {
            dimensions.add(SpawnCondition.dimensionId(dimension));
         }
      }

      return dimensions;
   }

   private boolean fluidMayOverlap(List<String> otherSelectors) {
      for (List<String> group : this.fluidGroups) {
         boolean groupOverlaps = false;

         for (String selector : group) {
            for (String otherSelector : otherSelectors) {
               if (selectorMayOverlap(selector, otherSelector)) {
                  groupOverlaps = true;
               }
            }
         }

         if (!groupOverlaps) {
            return false;
         }
      }

      return true;
   }

   /**
    * Whether the target's time of day is sure to fall in {@code otherRange}: one of the target's own time ranges lies
    * inside it. A target without one can spawn at any time, so nothing is sure.
    */
   private boolean timeRangesWithin(String otherRange) {
      return this.timeRanges.stream().anyMatch(ownRange -> IntRanges.timeWithin(ownRange, otherRange));
   }

   private boolean timeRangesMayOverlap(String otherRange) {
      for (String ownRange : this.timeRanges) {
         if (!simpleTimeOverlap(ownRange, otherRange)) {
            return false;
         }
      }

      return true;
   }

   private static boolean simpleTimeOverlap(String first, String second) {
      String firstRange = first.toLowerCase(Locale.ROOT).trim();
      String secondRange = second.toLowerCase(Locale.ROOT).trim();
      if (firstRange.equals(secondRange)) {
         return true;
      }

      Set<String> daytime = Set.of("day", "morning", "dawn", "noon");
      Set<String> nighttime = Set.of("night", "midnight");
      return daytime.contains(firstRange) && nighttime.contains(secondRange) ? false : !nighttime.contains(firstRange) || !daytime.contains(secondRange);
   }

   private static boolean selectorMayOverlap(String first, String second) {
      if (first != null && second != null) {
         String firstLower = first.toLowerCase(Locale.ROOT);
         String secondLower = second.toLowerCase(Locale.ROOT);
         return firstLower.equals(secondLower) ? true : firstLower.startsWith("#") || secondLower.startsWith("#");
      } else {
         return true;
      }
   }

   private static Boolean mergeBoolean(Boolean current, Boolean next) {
      if (current == null) {
         return next;
      } else {
         return current.equals(next) ? current : current;
      }
   }

   private static final class MutableRange {
      int min;
      int max;

      MutableRange(int min, int max) {
         this.min = min;
         this.max = max;
      }

      void apply(Integer lowerBound, Integer upperBound) {
         if (lowerBound != null) {
            this.min = Math.max(this.min, lowerBound);
         }

         if (upperBound != null) {
            this.max = Math.min(this.max, upperBound);
         }
      }

      SpawnEnvironmentProfile.Range toRange() {
         return new SpawnEnvironmentProfile.Range(this.min, this.max);
      }
   }

   private record Range(int min, int max) {
      boolean overlaps(Integer otherMin, Integer otherMax) {
         int lower = otherMin == null ? Integer.MIN_VALUE : otherMin;
         int upper = otherMax == null ? Integer.MAX_VALUE : otherMax;
         return this.max >= lower && upper >= this.min;
      }

      boolean isWithin(Integer otherMin, Integer otherMax) {
         int lower = otherMin == null ? Integer.MIN_VALUE : otherMin;
         int upper = otherMax == null ? Integer.MAX_VALUE : otherMax;
         return this.min >= lower && this.max <= upper;
      }
   }
}
