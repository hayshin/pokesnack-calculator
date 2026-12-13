package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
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
      SpawnEnvironmentProfile.MutableRange mutableRange = new SpawnEnvironmentProfile.MutableRange(0, 15);
      SpawnEnvironmentProfile.MutableRange value = new SpawnEnvironmentProfile.MutableRange(0, 15);
      SpawnEnvironmentProfile.MutableRange mutableRange2 = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange value2 = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange mutableRange3 = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange value3 = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange mutableRange4 = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      SpawnEnvironmentProfile.MutableRange value4 = new SpawnEnvironmentProfile.MutableRange(Integer.MIN_VALUE, Integer.MAX_VALUE);
      Boolean flag = null;
      Boolean flag2 = null;
      Boolean flag3 = null;
      Boolean flag4 = null;
      Boolean flag5 = null;
      Integer number = null;
      List<List<String>> textses = new ArrayList<>();
      List<String> texts = new ArrayList<>();

      for (SpawnCondition condition : targetEntry.conditions) {
         mutableRange.apply(condition.minSkyLight, condition.maxSkyLight);
         value.apply(condition.minLight, condition.maxLight);
         mutableRange2.apply(condition.minY, condition.maxY);
         value2.apply(condition.minWidth, condition.maxWidth);
         mutableRange3.apply(condition.minHeight, condition.maxHeight);
         value3.apply(condition.minDepth, condition.maxDepth);
         mutableRange4.apply(condition.minX, condition.maxX);
         value4.apply(condition.minZ, condition.maxZ);
         if (condition.canSeeSky != null) {
            flag = mergeBoolean(flag, condition.canSeeSky);
         }

         if (condition.isRaining != null) {
            flag2 = mergeBoolean(flag2, condition.isRaining);
         }

         if (condition.isThundering != null) {
            flag3 = mergeBoolean(flag3, condition.isThundering);
         }

         if (condition.isSlimeChunk != null) {
            flag4 = mergeBoolean(flag4, condition.isSlimeChunk);
         }

         if (condition.fluidIsSource != null) {
            flag5 = mergeBoolean(flag5, condition.fluidIsSource);
         }

         if (number == null && condition.moonPhase != null) {
            number = condition.moonPhase;
         }

         if (!condition.fluid.isEmpty()) {
            textses.add(condition.fluid);
         }

         if (condition.timeRange != null && !condition.timeRange.isBlank()) {
            texts.add(condition.timeRange);
         }
      }

      this.skyLight = mutableRange.toRange();
      this.light = value.toRange();
      this.x = mutableRange4.toRange();
      this.y = mutableRange2.toRange();
      this.z = value4.toRange();
      this.width = value2.toRange();
      this.height = mutableRange3.toRange();
      this.depth = value3.toRange();
      this.canSeeSky = flag;
      this.isRaining = flag2;
      this.isThundering = flag3;
      this.isSlimeChunk = flag4;
      this.fluidIsSource = flag5;
      this.moonPhase = number;
      this.fluidGroups = List.copyOf(textses);
      this.timeRanges = List.copyOf(texts);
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
      if (condition == null) {
         return true;
      } else if (condition.hasBiomeConstraint()
         || !condition.dimensions.isEmpty()
         || !condition.structures.isEmpty()
         || !condition.neededBaseBlocks.isEmpty()
         || !condition.neededNearbyBlocks.isEmpty()
         || !condition.labels.isEmpty()
         || condition.labelMode != null
         || condition.hasFishingRequirement()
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
         return !condition.fluid.isEmpty() && !this.fluidMayOverlap(condition.fluid) ? false : condition.timeRange == null || this.timeRangesMayOverlap(condition.timeRange);
      }
   }

   public String summary() {
      List<String> requirementSummaryParts = this.targetEntry.requirementSummaryParts();
      return requirementSummaryParts.isEmpty() ? "No extra conditions" : String.join(" • ", requirementSummaryParts);
   }

   private boolean fluidMayOverlap(List<String> texts) {
      for (List<String> value : this.fluidGroups) {
         boolean flag = false;

         for (String text : value) {
            for (String text2 : texts) {
               if (selectorMayOverlap(text, text2)) {
                  flag = true;
               }
            }
         }

         if (!flag) {
            return false;
         }
      }

      return true;
   }

   private boolean timeRangesMayOverlap(String text) {
      for (String value : this.timeRanges) {
         if (!simpleTimeOverlap(value, text)) {
            return false;
         }
      }

      return true;
   }

   private static boolean simpleTimeOverlap(String text, String value) {
      String trimmed = text.toLowerCase(Locale.ROOT).trim();
      String trimmed2 = value.toLowerCase(Locale.ROOT).trim();
      if (trimmed.equals(trimmed2)) {
         return true;
      }

      Set set = Set.of("day", "morning", "dawn", "noon");
      Set set2 = Set.of("night", "midnight");
      return set.contains(trimmed) && set2.contains(trimmed2) ? false : !set2.contains(trimmed) || !set.contains(trimmed2);
   }

   private static boolean selectorMayOverlap(String text, String value) {
      if (text != null && value != null) {
         String lower = text.toLowerCase(Locale.ROOT);
         String lower2 = value.toLowerCase(Locale.ROOT);
         return lower.equals(lower2) ? true : lower.startsWith("#") || lower2.startsWith("#");
      } else {
         return true;
      }
   }

   private static Boolean mergeBoolean(Boolean flag, Boolean value) {
      if (flag == null) {
         return value;
      } else {
         return flag.equals(value) ? flag : flag;
      }
   }

   private static final class MutableRange {
      int min;
      int max;

      MutableRange(int min, int max) {
         this.min = min;
         this.max = max;
      }

      void apply(Integer number, Integer value) {
         if (number != null) {
            this.min = Math.max(this.min, number);
         }

         if (value != null) {
            this.max = Math.min(this.max, value);
         }
      }

      SpawnEnvironmentProfile.Range toRange() {
         return new SpawnEnvironmentProfile.Range(this.min, this.max);
      }
   }

   private record Range(int min, int max) {
      boolean overlaps(Integer number, Integer value) {
         int number2 = number == null ? Integer.MIN_VALUE : number;
         int value2 = value == null ? Integer.MAX_VALUE : value;
         return this.max >= number2 && value2 >= this.min;
      }

      boolean isWithin(Integer number, Integer value) {
         int number2 = number == null ? Integer.MIN_VALUE : number;
         int value2 = value == null ? Integer.MAX_VALUE : value;
         return this.min >= number2 && this.max <= value2;
      }
   }
}
