package dev.hayshin.pokesnackcalc.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public final class SpawnCondition {
   private static final Set<String> KNOWN_KEYS = Set.of(
      "dimensions",
      "biomes",
      "structures",
      "moonPhase",
      "canSeeSky",
      "minX",
      "minY",
      "minZ",
      "maxX",
      "maxY",
      "maxZ",
      "minLight",
      "maxLight",
      "minSkyLight",
      "maxSkyLight",
      "timeRange",
      "isRaining",
      "isThundering",
      "isSlimeChunk",
      "labels",
      "labelMode",
      "minWidth",
      "maxWidth",
      "minHeight",
      "maxHeight",
      "neededNearbyBlocks",
      "neededBaseBlocks",
      "minDepth",
      "maxDepth",
      "fluidIsSource",
      "fluid",
      "minLureLevel",
      "maxLureLevel",
      "bobber",
      "bait",
      "rodType"
   );
   public final List<String> dimensions;
   public final List<String> biomes;
   public final List<String> structures;
   public final Integer moonPhase;
   public final Boolean canSeeSky;
   public final Integer minX;
   public final Integer minY;
   public final Integer minZ;
   public final Integer maxX;
   public final Integer maxY;
   public final Integer maxZ;
   public final Integer minLight;
   public final Integer maxLight;
   public final Integer minSkyLight;
   public final Integer maxSkyLight;
   public final String timeRange;
   public final Boolean isRaining;
   public final Boolean isThundering;
   public final Boolean isSlimeChunk;
   public final List<String> labels;
   public final String labelMode;
   public final Integer minWidth;
   public final Integer maxWidth;
   public final Integer minHeight;
   public final Integer maxHeight;
   public final List<String> neededNearbyBlocks;
   public final List<String> neededBaseBlocks;
   public final Integer minDepth;
   public final Integer maxDepth;
   public final Boolean fluidIsSource;
   public final List<String> fluid;
   public final Integer minLureLevel;
   public final Integer maxLureLevel;
   public final List<String> bobbers;
   public final List<String> bait;
   public final List<String> rodTypes;
   public final Set<String> unknownKeys;

   private SpawnCondition(JsonObject json) {
      this.dimensions = stringList(json.get("dimensions"));
      this.biomes = stringList(json.get("biomes"));
      this.structures = stringList(json.get("structures"));
      this.moonPhase = integer(json, "moonPhase");
      this.canSeeSky = bool(json, "canSeeSky");
      this.minX = integer(json, "minX");
      this.minY = integer(json, "minY");
      this.minZ = integer(json, "minZ");
      this.maxX = integer(json, "maxX");
      this.maxY = integer(json, "maxY");
      this.maxZ = integer(json, "maxZ");
      this.minLight = integer(json, "minLight");
      this.maxLight = integer(json, "maxLight");
      this.minSkyLight = integer(json, "minSkyLight");
      this.maxSkyLight = integer(json, "maxSkyLight");
      this.timeRange = string(json, "timeRange");
      this.isRaining = bool(json, "isRaining");
      this.isThundering = bool(json, "isThundering");
      this.isSlimeChunk = bool(json, "isSlimeChunk");
      this.labels = stringList(json.get("labels"));
      this.labelMode = string(json, "labelMode");
      this.minWidth = integer(json, "minWidth");
      this.maxWidth = integer(json, "maxWidth");
      this.minHeight = integer(json, "minHeight");
      this.maxHeight = integer(json, "maxHeight");
      this.neededNearbyBlocks = stringList(json.get("neededNearbyBlocks"));
      this.neededBaseBlocks = stringList(json.get("neededBaseBlocks"));
      this.minDepth = integer(json, "minDepth");
      this.maxDepth = integer(json, "maxDepth");
      this.fluidIsSource = bool(json, "fluidIsSource");
      this.fluid = stringList(json.get("fluid"));
      this.minLureLevel = integer(json, "minLureLevel");
      this.maxLureLevel = integer(json, "maxLureLevel");
      this.bobbers = stringList(json.get("bobber"));
      this.bait = stringList(json.get("bait"));
      this.rodTypes = stringList(json.get("rodType"));
      LinkedHashSet linkedHashSet = new LinkedHashSet();

      for (String text : json.keySet()) {
         if (!KNOWN_KEYS.contains(text)) {
            linkedHashSet.add(text);
         }
      }

      this.unknownKeys = Collections.unmodifiableSet(linkedHashSet);
   }

   public static SpawnCondition from(JsonObject json) {
      return json == null ? null : new SpawnCondition(json);
   }

   public static boolean isKnownKey(String text) {
      return text != null && KNOWN_KEYS.contains(text);
   }

   public boolean hasBiomeConstraint() {
      return !this.biomes.isEmpty();
   }

   public boolean hasNonBiomeConstraint() {
      return !this.dimensions.isEmpty()
         || !this.structures.isEmpty()
         || this.moonPhase != null
         || this.canSeeSky != null
         || this.minX != null
         || this.minY != null
         || this.minZ != null
         || this.maxX != null
         || this.maxY != null
         || this.maxZ != null
         || this.minLight != null
         || this.maxLight != null
         || this.minSkyLight != null
         || this.maxSkyLight != null
         || this.timeRange != null
         || this.isRaining != null
         || this.isThundering != null
         || this.isSlimeChunk != null
         || !this.labels.isEmpty()
         || this.labelMode != null
         || this.minWidth != null
         || this.maxWidth != null
         || this.minHeight != null
         || this.maxHeight != null
         || !this.neededNearbyBlocks.isEmpty()
         || !this.neededBaseBlocks.isEmpty()
         || this.minDepth != null
         || this.maxDepth != null
         || this.fluidIsSource != null
         || !this.fluid.isEmpty()
         || this.minLureLevel != null
         || this.maxLureLevel != null
         || !this.bobbers.isEmpty()
         || !this.bait.isEmpty()
         || !this.rodTypes.isEmpty()
         || !this.unknownKeys.isEmpty();
   }

   public boolean isBiomeOnly() {
      return this.hasBiomeConstraint() && !this.hasNonBiomeConstraint();
   }

   public boolean hasSupportedEnvironmentConstraint() {
      return this.canSeeSky != null
         || this.minY != null
         || this.maxY != null
         || this.minLight != null
         || this.maxLight != null
         || this.minSkyLight != null
         || this.maxSkyLight != null
         || this.timeRange != null
         || this.isRaining != null
         || this.isThundering != null
         || this.minWidth != null
         || this.maxWidth != null
         || this.minHeight != null
         || this.maxHeight != null
         || this.minDepth != null
         || this.maxDepth != null
         || this.fluidIsSource != null
         || !this.fluid.isEmpty()
         || this.minLureLevel != null
         || this.maxLureLevel != null
         || !this.bobbers.isEmpty()
         || !this.bait.isEmpty()
         || !this.rodTypes.isEmpty();
   }

   /**
    * These fields describe a real world state that a biome name cannot prove on its own.
    * They are retained and shown, but calculations should not assume they are automatically true.
    */
   public boolean hasSpecialWorldRequirement() {
      return this.moonPhase != null
         || this.isSlimeChunk != null
         || this.minX != null
         || this.maxX != null
         || this.minZ != null
         || this.maxZ != null
         || !this.labels.isEmpty()
         || this.labelMode != null;
   }

   public boolean hasFishingRequirement() {
      return this.minLureLevel != null || this.maxLureLevel != null || !this.bobbers.isEmpty() || !this.bait.isEmpty() || !this.rodTypes.isEmpty();
   }

   public List<String> conciseSummaryParts() {
      ArrayList arrayList = new ArrayList();
      if (this.canSeeSky != null) {
         arrayList.add(this.canSeeSky ? "Sky visible" : "No sky visibility");
      }

      if (this.moonPhase != null) {
         arrayList.add("Moon: " + friendlyMoonPhase(this.moonPhase));
      }

      addRange(arrayList, "Sky light", this.minSkyLight, this.maxSkyLight);
      addRange(arrayList, "Light", this.minLight, this.maxLight);
      addRange(arrayList, "X", this.minX, this.maxX);
      addRange(arrayList, "Y", this.minY, this.maxY);
      addRange(arrayList, "Z", this.minZ, this.maxZ);
      if (this.timeRange != null && !this.timeRange.isBlank()) {
         arrayList.add("Time: " + this.timeRange);
      }

      if (Boolean.TRUE.equals(this.isThundering)) {
         arrayList.add("Thunder");
      } else if (Boolean.FALSE.equals(this.isThundering)) {
         arrayList.add("No thunder");
      }

      if (Boolean.TRUE.equals(this.isRaining)) {
         arrayList.add("Rain");
      } else if (Boolean.FALSE.equals(this.isRaining)) {
         arrayList.add("No rain");
      }

      if (!this.neededBaseBlocks.isEmpty()) {
         arrayList.add("On: " + shortList(this.neededBaseBlocks));
      }

      if (!this.neededNearbyBlocks.isEmpty()) {
         arrayList.add("Near: " + shortList(this.neededNearbyBlocks));
      }

      if (!this.structures.isEmpty()) {
         arrayList.add("Structure: " + shortList(this.structures));
      }

      if (!this.fluid.isEmpty()) {
         arrayList.add("Fluid: " + shortList(this.fluid));
      }

      if (Boolean.TRUE.equals(this.isSlimeChunk)) {
         arrayList.add("Slime chunk");
      } else if (Boolean.FALSE.equals(this.isSlimeChunk)) {
         arrayList.add("Not a slime chunk");
      }

      if (!this.labels.isEmpty()) {
         arrayList.add("Special area: " + shortList(this.labels));
      }

      addRange(arrayList, "Space width", this.minWidth, this.maxWidth);
      addRange(arrayList, "Space height", this.minHeight, this.maxHeight);

      if (!this.rodTypes.isEmpty()) {
         arrayList.add("Needs a " + this.rodTypes.stream().map(SpawnCondition::friendlyItemName).collect(Collectors.joining(" or ")));
      }

      if (!this.bait.isEmpty()) {
         arrayList.add("Needs bait: " + this.bait.stream().map(SpawnCondition::friendlyItemName).collect(Collectors.joining(" or ")));
      }

      addRange(arrayList, "Lure level", this.minLureLevel, this.maxLureLevel);
      if (!this.bobbers.isEmpty()) {
         arrayList.add("Needs bobber: " + this.bobbers.stream().map(SpawnCondition::friendlyItemName).collect(Collectors.joining(" or ")));
      }

      addRange(arrayList, "Depth", this.minDepth, this.maxDepth);
      if (!this.dimensions.isEmpty()) {
         arrayList.add("Dimension: " + shortList(this.dimensions));
      }

      if (!this.unknownKeys.isEmpty()) {
         arrayList.add("Other: " + String.join(", ", this.unknownKeys));
      }

      return arrayList;
   }

   public List<String> conciseAvoidSummaryParts() {
      ArrayList<String> texts = new ArrayList<>();
      if (Boolean.TRUE.equals(this.isSlimeChunk)) {
         texts.add("Not a slime chunk");
      } else if (Boolean.FALSE.equals(this.isSlimeChunk)) {
         texts.add("Slime chunk only");
      }

      if (this.moonPhase != null) {
         texts.add("Avoid moon: " + friendlyMoonPhase(this.moonPhase));
      }

      if (this.minX != null || this.maxX != null) {
         texts.add("Avoid X " + rangeText(this.minX, this.maxX));
      }

      if (this.minZ != null || this.maxZ != null) {
         texts.add("Avoid Z " + rangeText(this.minZ, this.maxZ));
      }

      if (!this.labels.isEmpty()) {
         texts.add("Avoid special area: " + shortList(this.labels));
      }

      return texts;
   }

   private static void addRange(List<String> texts, String text, Integer number, Integer value) {
      if (number != null || value != null) {
         texts.add(text + " " + rangeText(number, value));
      }
   }

   private static String rangeText(Integer number, Integer value) {
      if (number != null && value != null) {
         if (number.equals(value)) {
            return String.valueOf(number);
         }

         return number + "-" + value;
      } else {
         return number != null ? ">=" + number : "<=" + value;
      }
   }

   public static String shortList(List<String> texts) {
      if (texts != null && !texts.isEmpty()) {
         int min = Math.min(2, texts.size());
         String text = String.join(", ", texts.subList(0, min));
         return texts.size() > min ? text + " +" + (texts.size() - min) : text;
      } else {
         return "";
      }
   }

   private static String friendlyItemName(String text) {
      if (text != null && !text.isBlank()) {
         String trimmed = text.trim();
         int index = trimmed.indexOf(58);
         if (index >= 0 && index + 1 < trimmed.length()) {
            trimmed = trimmed.substring(index + 1);
         }

         StringBuilder builder = new StringBuilder();

         for (String value : trimmed.replace('-', '_').split("_+")) {
            if (!value.isBlank()) {
               if (!builder.isEmpty()) {
                  builder.append(' ');
               }

               builder.append(Character.toUpperCase(value.charAt(0))).append(value.substring(1).toLowerCase(Locale.ROOT));
            }
         }

         return builder.isEmpty() ? "special rod" : builder.toString();
      } else {
         return "special rod";
      }
   }

   private static String friendlyMoonPhase(int number) {
      return switch (Math.floorMod(number, 8)) {
         case 0 -> "Full";
         case 1 -> "Waning gibbous";
         case 2 -> "Last quarter";
         case 3 -> "Waning crescent";
         case 4 -> "New";
         case 5 -> "Waxing crescent";
         case 6 -> "First quarter";
         default -> "Waxing gibbous";
      };
   }

   private static List<String> stringList(JsonElement element) {
      if (element != null && !element.isJsonNull()) {
         ArrayList arrayList = new ArrayList();
         if (!element.isJsonArray()) {
            if (element.isJsonPrimitive()) {
               try {
                  arrayList.add(element.getAsString());
               } catch (Exception error) {
               }
            }
         } else {
            for (JsonElement value : element.getAsJsonArray()) {
               if (value.isJsonPrimitive()) {
                  try {
                     arrayList.add(value.getAsString());
                  } catch (Exception error) {
                  }
               }
            }
         }

         return Collections.unmodifiableList(arrayList);
      } else {
         return List.of();
      }
   }

   private static Integer integer(JsonObject json, String text) {
      if (json != null && json.has(text) && !json.get(text).isJsonNull()) {
         try {
            return json.get(text).getAsInt();
         } catch (Exception error) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static Boolean bool(JsonObject json, String text) {
      if (json != null && json.has(text) && !json.get(text).isJsonNull()) {
         try {
            return json.get(text).getAsBoolean();
         } catch (Exception error) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static String string(JsonObject json, String text) {
      if (json != null && json.has(text) && !json.get(text).isJsonNull()) {
         try {
            return json.get(text).getAsString();
         } catch (Exception error) {
            return null;
         }
      } else {
         return null;
      }
   }
}
