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
      "rodType",
      "isPokeSnack",
      "markers"
   );
   public final List<String> dimensions;
   public final List<String> biomes;
   public final List<String> structures;
   public final Integer moonPhase;
   /** The raw moon phase selector, such as {@code 0,4}, {@code 1-3} or {@code full}. */
   public final String moonPhaseRange;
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
   public final Boolean isPokeSnack;
   public final List<String> markers;
   public final Set<String> unknownKeys;
   private final JsonObject json;
   private SpawnCondition withoutRodRequirement;

   private SpawnCondition(JsonObject json) {
      this.dimensions = stringList(json.get("dimensions"));
      this.biomes = stringList(json.get("biomes"));
      this.structures = stringList(json.get("structures"));
      this.moonPhase = integer(json, "moonPhase");
      this.moonPhaseRange = string(json, "moonPhase");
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
      this.isPokeSnack = bool(json, "isPokeSnack");
      this.markers = stringList(json.get("markers"));
      this.json = json.deepCopy();
      Set<String> unknown = new LinkedHashSet<>();

      for (String key : json.keySet()) {
         if (!KNOWN_KEYS.contains(key)) {
            unknown.add(key);
         }
      }

      this.unknownKeys = Collections.unmodifiableSet(unknown);
   }

   public static SpawnCondition from(JsonObject json) {
      return json == null ? null : new SpawnCondition(json);
   }

   /** A copy of the JSON this condition was read from. */
   public JsonObject json() {
      return this.json.deepCopy();
   }

   /** Whether this condition asks for a rod type or a Lure level, which FishingSpawningCondition checks on the rod. */
   public boolean hasRodRequirement() {
      return this.minLureLevel != null || this.maxLureLevel != null || !this.rodTypes.isEmpty();
   }

   /** This condition without its rodType and Lure levels, for a caller that has checked those against a rod. */
   public SpawnCondition withoutRodRequirement() {
      SpawnCondition stripped = this.withoutRodRequirement;
      if (stripped == null) {
         JsonObject copy = this.json.deepCopy();
         copy.remove("rodType");
         copy.remove("minLureLevel");
         copy.remove("maxLureLevel");
         stripped = new SpawnCondition(copy);
         this.withoutRodRequirement = stripped;
      }

      return stripped;
   }

   /** Whether a Poké Snack spawn can meet this condition's {@code isPokeSnack} requirement. */
   public boolean allowsPokeSnack() {
      return !Boolean.FALSE.equals(this.isPokeSnack);
   }

   /**
    * A dimension id as Cobblemon reads it: a resource id, so {@code overworld} means {@code minecraft:overworld}.
    */
   public static String dimensionId(String dimension) {
      String id = dimension.trim().toLowerCase(Locale.ROOT);
      return id.contains(":") ? id : "minecraft:" + id;
   }

   public static boolean isKnownKey(String key) {
      return key != null && KNOWN_KEYS.contains(key);
   }

   public boolean hasBiomeConstraint() {
      return !this.biomes.isEmpty();
   }

   public boolean hasNonBiomeConstraint() {
      return !this.dimensions.isEmpty()
         || !this.structures.isEmpty()
         || this.moonPhaseRange != null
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
         || !this.allowsPokeSnack()
         || !this.markers.isEmpty()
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
      return this.moonPhaseRange != null
         || this.isSlimeChunk != null
         || !this.markers.isEmpty()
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
      List<String> parts = new ArrayList<>();
      if (this.canSeeSky != null) {
         parts.add(this.canSeeSky ? "Sky visible" : "No sky visibility");
      }

      if (this.moonPhaseRange != null) {
         parts.add("Moon: " + this.moonPhaseText());
      }

      addRange(parts, "Sky light", this.minSkyLight, this.maxSkyLight);
      addRange(parts, "Light", this.minLight, this.maxLight);
      addRange(parts, "X", this.minX, this.maxX);
      addRange(parts, "Y", this.minY, this.maxY);
      addRange(parts, "Z", this.minZ, this.maxZ);
      if (this.timeRange != null && !this.timeRange.isBlank()) {
         parts.add("Time: " + this.timeRange);
      }

      if (Boolean.TRUE.equals(this.isThundering)) {
         parts.add("Thunder");
      } else if (Boolean.FALSE.equals(this.isThundering)) {
         parts.add("No thunder");
      }

      if (Boolean.TRUE.equals(this.isRaining)) {
         parts.add("Rain");
      } else if (Boolean.FALSE.equals(this.isRaining)) {
         parts.add("No rain");
      }

      if (!this.neededBaseBlocks.isEmpty()) {
         parts.add("On: " + shortList(this.neededBaseBlocks));
      }

      if (!this.neededNearbyBlocks.isEmpty()) {
         parts.add("Near: " + shortList(this.neededNearbyBlocks));
      }

      if (!this.structures.isEmpty()) {
         parts.add("Structure: " + shortList(this.structures));
      }

      if (!this.fluid.isEmpty()) {
         parts.add("Fluid: " + shortList(this.fluid));
      }

      if (Boolean.TRUE.equals(this.isSlimeChunk)) {
         parts.add("Slime chunk");
      } else if (Boolean.FALSE.equals(this.isSlimeChunk)) {
         parts.add("Not a slime chunk");
      }

      if (!this.labels.isEmpty()) {
         parts.add("Special area: " + shortList(this.labels));
      }

      addRange(parts, "Space width", this.minWidth, this.maxWidth);
      addRange(parts, "Space height", this.minHeight, this.maxHeight);

      if (!this.rodTypes.isEmpty()) {
         parts.add("Needs a " + this.rodTypes.stream().map(SpawnCondition::friendlyItemName).collect(Collectors.joining(" or ")));
      }

      if (!this.bait.isEmpty()) {
         parts.add("Needs bait: " + this.bait.stream().map(SpawnCondition::friendlyItemName).collect(Collectors.joining(" or ")));
      }

      addRange(parts, "Lure level", this.minLureLevel, this.maxLureLevel);
      if (!this.bobbers.isEmpty()) {
         parts.add("Needs bobber: " + this.bobbers.stream().map(SpawnCondition::friendlyItemName).collect(Collectors.joining(" or ")));
      }

      addRange(parts, "Depth", this.minDepth, this.maxDepth);
      if (!this.dimensions.isEmpty()) {
         parts.add("Dimension: " + shortList(this.dimensions));
      }

      if (!this.unknownKeys.isEmpty()) {
         parts.add("Other: " + String.join(", ", this.unknownKeys));
      }

      return parts;
   }

   public List<String> conciseAvoidSummaryParts() {
      List<String> parts = new ArrayList<>();
      if (Boolean.TRUE.equals(this.isSlimeChunk)) {
         parts.add("Not a slime chunk");
      } else if (Boolean.FALSE.equals(this.isSlimeChunk)) {
         parts.add("Slime chunk only");
      }

      if (this.moonPhaseRange != null) {
         parts.add("Avoid moon: " + this.moonPhaseText());
      }

      if (this.minX != null || this.maxX != null) {
         parts.add("Avoid X " + rangeText(this.minX, this.maxX));
      }

      if (this.minZ != null || this.maxZ != null) {
         parts.add("Avoid Z " + rangeText(this.minZ, this.maxZ));
      }

      if (!this.labels.isEmpty()) {
         parts.add("Avoid special area: " + shortList(this.labels));
      }

      return parts;
   }

   private static void addRange(List<String> parts, String label, Integer min, Integer max) {
      if (min != null || max != null) {
         parts.add(label + " " + rangeText(min, max));
      }
   }

   private static String rangeText(Integer min, Integer max) {
      if (min != null && max != null) {
         if (min.equals(max)) {
            return String.valueOf(min);
         }

         return min + "-" + max;
      } else {
         return min != null ? ">=" + min : "<=" + max;
      }
   }

   public static String shortList(List<String> values) {
      if (values != null && !values.isEmpty()) {
         int shown = Math.min(2, values.size());
         String joined = String.join(", ", values.subList(0, shown));
         return values.size() > shown ? joined + " +" + (values.size() - shown) : joined;
      } else {
         return "";
      }
   }

   private static String friendlyItemName(String itemId) {
      if (itemId != null && !itemId.isBlank()) {
         String path = itemId.trim();
         int namespaceEnd = path.indexOf(':');
         if (namespaceEnd >= 0 && namespaceEnd + 1 < path.length()) {
            path = path.substring(namespaceEnd + 1);
         }

         StringBuilder builder = new StringBuilder();

         for (String word : path.replace('-', '_').split("_+")) {
            if (!word.isBlank()) {
               if (!builder.isEmpty()) {
                  builder.append(' ');
               }

               builder.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1).toLowerCase(Locale.ROOT));
            }
         }

         return builder.isEmpty() ? "special rod" : builder.toString();
      } else {
         return "special rod";
      }
   }

   private String moonPhaseText() {
      return this.moonPhase != null ? friendlyMoonPhase(this.moonPhase) : this.moonPhaseRange;
   }

   private static String friendlyMoonPhase(int moonPhase) {
      return switch (Math.floorMod(moonPhase, 8)) {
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
         List<String> values = new ArrayList<>();
         if (!element.isJsonArray()) {
            if (element.isJsonPrimitive()) {
               try {
                  values.add(element.getAsString());
               } catch (Exception error) {
               }
            }
         } else {
            for (JsonElement item : element.getAsJsonArray()) {
               if (item.isJsonPrimitive()) {
                  try {
                     values.add(item.getAsString());
                  } catch (Exception error) {
                  }
               }
            }
         }

         return Collections.unmodifiableList(values);
      } else {
         return List.of();
      }
   }

   private static Integer integer(JsonObject json, String key) {
      if (json != null && json.has(key) && !json.get(key).isJsonNull()) {
         try {
            return json.get(key).getAsInt();
         } catch (Exception error) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static Boolean bool(JsonObject json, String key) {
      if (json != null && json.has(key) && !json.get(key).isJsonNull()) {
         try {
            return json.get(key).getAsBoolean();
         } catch (Exception error) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static String string(JsonObject json, String key) {
      if (json != null && json.has(key) && !json.get(key).isJsonNull()) {
         try {
            return json.get(key).getAsString();
         } catch (Exception error) {
            return null;
         }
      } else {
         return null;
      }
   }
}
