package dev.hayshin.pokesnackcalc.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Applies spawn detail presets the way Cobblemon does ({@code SpawnDetailPreset.apply} with the default
 * {@code MergeMode.INSERT}).
 *
 * <p>A preset's condition is merged into every condition the spawn already has, or becomes the only condition when
 * the spawn has none. Merging adds the preset's list entries to the spawn's lists (so {@code natural} plus
 * {@code treetop} accepts either set of base blocks) and keeps the spawn's own single values, taking the preset's
 * only when the spawn leaves them unset. Only the fields Cobblemon's {@code copyFrom} copies take part; a preset's
 * {@code isRaining}, for example, is dropped when the spawn has a condition of its own. A preset's anticondition is
 * always added as a separate anticondition.
 */
final class PresetMerge {
   private static final Set<String> BASE_LISTS = Set.of("dimensions", "biomes", "structures");
   private static final Set<String> BASE_SINGLES = Set.of(
      "moonPhase", "canSeeSky", "minX", "minY", "minZ", "maxX", "maxY", "maxZ", "minLight", "maxLight", "minSkyLight", "maxSkyLight", "timeRange"
   );
   private static final Set<String> AREA_LISTS = Set.of("neededNearbyBlocks");
   private static final Set<String> AREA_SINGLES = Set.of("minHeight", "maxHeight");
   private static final Set<String> FLOORED_LISTS = Set.of("neededBaseBlocks");
   private static final Set<String> SUBMERGED_SINGLES = Set.of("minDepth", "maxDepth", "fluidIsSource", "fluid");
   private static final Set<String> SURFACE_SINGLES = Set.of("minDepth", "maxDepth", "fluid");

   private PresetMerge() {
   }

   /**
    * Applies one preset's condition to a spawn's conditions, in place.
    *
    * @param conditions the spawn's conditions so far
    * @param presetCondition the preset's condition, or null
    * @param positionType the spawn's position type, which decides the condition class and so the merged fields
    */
   static void applyCondition(List<JsonObject> conditions, JsonObject presetCondition, String positionType) {
      if (presetCondition == null) {
         return;
      }

      if (conditions.isEmpty()) {
         conditions.add(presetCondition.deepCopy());
         return;
      }

      for (JsonObject condition : conditions) {
         insert(condition, presetCondition, positionType);
      }
   }

   static void insert(JsonObject base, JsonObject preset, String positionType) {
      String type = positionType == null ? "grounded" : positionType;
      mergeLists(base, preset, BASE_LISTS);
      mergeSingles(base, preset, BASE_SINGLES);
      if (type.equals("fishing")) {
         return;
      }

      mergeLists(base, preset, AREA_LISTS);
      mergeSingles(base, preset, AREA_SINGLES);
      switch (type) {
         // Lavafloor spawns deserialize their conditions as grounded conditions.
         case "grounded", "seafloor", "lavafloor" -> mergeLists(base, preset, FLOORED_LISTS);
         case "submerged" -> mergeSingles(base, preset, SUBMERGED_SINGLES);
         case "surface" -> mergeSingles(base, preset, SURFACE_SINGLES);
         default -> {
         }
      }
   }

   private static void mergeLists(JsonObject base, JsonObject preset, Set<String> keys) {
      for (String key : keys) {
         List<JsonElement> added = elements(preset.get(key));
         if (added == null) {
            continue;
         }

         List<JsonElement> merged = elements(base.get(key));
         JsonArray array = new JsonArray();
         if (merged != null) {
            merged.forEach(array::add);
         }

         added.forEach(element -> array.add(element.deepCopy()));
         base.add(key, array);
      }
   }

   private static void mergeSingles(JsonObject base, JsonObject preset, Set<String> keys) {
      for (String key : keys) {
         JsonElement own = base.get(key);
         JsonElement fallback = preset.get(key);
         if ((own == null || own.isJsonNull()) && fallback != null && !fallback.isJsonNull()) {
            base.add(key, fallback.deepCopy());
         }
      }
   }

   private static List<JsonElement> elements(JsonElement element) {
      if (element == null || element.isJsonNull()) {
         return null;
      }

      List<JsonElement> elements = new ArrayList<>();
      if (element.isJsonArray()) {
         element.getAsJsonArray().forEach(elements::add);
      } else {
         elements.add(element);
      }

      return elements;
   }
}
