package dev.hayshin.pokesnackcalc.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Poké Snack ingredients available in this game instance, read from the same data Cobblemon loads:
 *
 * <ul>
 *   <li>{@code spawn_bait_effects/**}: an item (or item tag) and the bait effects it gives;</li>
 *   <li>{@code seasonings/*.json} entries with {@code baitEffects};</li>
 *   <li>the {@code cobblemon:recipe_filters/bait_seasoning} item tag, which decides what fits in the snack's
 *       seasoning slots.</li>
 * </ul>
 *
 * Only items that fit in the snack and carry at least one bait effect are listed.
 */
public final class SeasoningCatalog {
   public static final String BAIT_SEASONING_TAG = "cobblemon:recipe_filters/bait_seasoning";
   private static volatile SeasoningCatalog current;
   private static final java.util.concurrent.atomic.AtomicInteger GENERATIONS = new java.util.concurrent.atomic.AtomicInteger();

   /** Unique to this catalog in the session, for keying caches that depend on the ingredients. */
   private final int generation = GENERATIONS.incrementAndGet();
   private final List<Ingredient> ingredients;
   private final Map<String, Ingredient> byItem;
   private final List<String> warnings;

   /** One bait effect, exactly as written in Cobblemon's data ({@code SpawnBait.Effect}). */
   public record BaitEffect(String type, String subcategory, double chance, double value) {
      /** The effect type without its namespace, for example {@code typing}. */
      public String kind() {
         int namespaceEnd = this.type.indexOf(':');
         return namespaceEnd >= 0 ? this.type.substring(namespaceEnd + 1) : this.type;
      }

      /** The subcategory path without namespace (for example {@code steel}, {@code spd}), or null. */
      public String subcategoryPath() {
         if (this.subcategory == null) {
            return null;
         }

         int namespaceEnd = this.subcategory.indexOf(':');
         return namespaceEnd >= 0 ? this.subcategory.substring(namespaceEnd + 1) : this.subcategory;
      }
   }

   /** A snack-compatible item and its bait effects, in the order Cobblemon applies them. */
   public record Ingredient(String itemId, List<BaitEffect> effects) {
      public Ingredient {
         effects = List.copyOf(effects);
      }
   }

   private SeasoningCatalog(List<Ingredient> ingredients, List<String> warnings) {
      this.ingredients = List.copyOf(ingredients);
      Map<String, Ingredient> index = new LinkedHashMap<>();
      for (Ingredient ingredient : this.ingredients) {
         index.put(ingredient.itemId(), ingredient);
      }

      this.byItem = Collections.unmodifiableMap(index);
      this.warnings = List.copyOf(warnings);
   }

   public List<Ingredient> ingredients() {
      return this.ingredients;
   }

   public Ingredient ingredient(String itemId) {
      return this.byItem.get(itemId);
   }

   public List<String> warnings() {
      return this.warnings;
   }

   /** The catalog for the running game, scanned on first use. */
   public static SeasoningCatalog current() {
      SeasoningCatalog catalog = current;
      if (catalog == null) {
         synchronized (SeasoningCatalog.class) {
            catalog = current;
            if (catalog == null) {
               List<String> warnings = new ArrayList<>();
               catalog = fromResources(DataIndex.collectResources(SeasoningCatalog::isCategory, warnings), warnings);
               current = catalog;
            }
         }
      }

      return catalog;
   }

   public int generation() {
      return this.generation;
   }

   /** Replaces the current catalog; used by tests and by "Reload data". */
   public static synchronized void install(SeasoningCatalog catalog) {
      current = catalog;
   }

   public static synchronized void invalidate() {
      current = null;
   }

   public static SeasoningCatalog fromDataRoots(List<Path> dataRoots) {
      List<String> warnings = new ArrayList<>();
      return fromResources(DataIndex.collectResources(dataRoots, SeasoningCatalog::isCategory, warnings), warnings);
   }

   static boolean isCategory(String category) {
      return category.equals("spawn_bait_effects") || category.equals("seasonings") || category.equals("tags");
   }

   private static SeasoningCatalog fromResources(Map<String, DataIndex.ResourceJson> resources, List<String> warnings) {
      Map<String, List<String>> itemTags = new HashMap<>();
      List<BaitSource> baitSources = new ArrayList<>();

      for (Map.Entry<String, DataIndex.ResourceJson> entry : resources.entrySet()) {
         DataIndex.ResourceJson resource = entry.getValue();
         String path = entry.getKey().substring(entry.getKey().indexOf(':') + 1);
         switch (resource.category()) {
            case "tags" -> {
               if (path.startsWith("tags/item/")) {
                  String tagId = resource.namespace() + ":" + path.substring("tags/item/".length()).replaceFirst("\\.json$", "");
                  itemTags.put(tagId, tagValues(resource.json()));
               }
            }
            case "spawn_bait_effects" -> {
               String item = string(resource.json(), "item");
               if (item != null) {
                  baitSources.add(new BaitSource(item, effects(resource.json().get("effects"))));
               }
            }
            case "seasonings" -> {
               String ingredient = string(resource.json(), "ingredient");
               List<BaitEffect> effects = effects(resource.json().get("baitEffects"));
               if (ingredient != null && !effects.isEmpty()) {
                  baitSources.add(new BaitSource(ingredient, effects));
               }
            }
            default -> {
            }
         }
      }

      Set<String> allowed = resolveTag(BAIT_SEASONING_TAG, itemTags, new LinkedHashSet<>());
      if (allowed.isEmpty()) {
         warnings.add("Item tag #" + BAIT_SEASONING_TAG + " was not found; no Poké Snack ingredients are available.");
      }

      List<Ingredient> ingredients = new ArrayList<>();
      for (String itemId : allowed) {
         List<BaitEffect> effects = new ArrayList<>();
         for (BaitSource source : baitSources) {
            if (source.matches(itemId, itemTags)) {
               effects.addAll(source.effects());
            }
         }

         if (!effects.isEmpty()) {
            ingredients.add(new Ingredient(itemId, effects));
         }
      }

      ingredients.sort(Comparator.comparing(Ingredient::itemId));
      return new SeasoningCatalog(ingredients, warnings);
   }

   private record BaitSource(String item, List<BaitEffect> effects) {
      boolean matches(String itemId, Map<String, List<String>> itemTags) {
         if (this.item.startsWith("#")) {
            return resolveTag(normalizeId(this.item.substring(1)), itemTags, new LinkedHashSet<>()).contains(itemId);
         }

         return normalizeId(this.item).equals(itemId);
      }
   }

   private static Set<String> resolveTag(String tagId, Map<String, List<String>> itemTags, Set<String> visiting) {
      Set<String> items = new LinkedHashSet<>();
      if (!visiting.add(tagId)) {
         return items;
      }

      for (String value : itemTags.getOrDefault(tagId, List.of())) {
         if (value.startsWith("#")) {
            items.addAll(resolveTag(normalizeId(value.substring(1)), itemTags, visiting));
         } else {
            items.add(normalizeId(value));
         }
      }

      return items;
   }

   private static List<String> tagValues(JsonObject json) {
      List<String> values = new ArrayList<>();
      JsonElement array = json.get("values");
      if (array != null && array.isJsonArray()) {
         for (JsonElement value : array.getAsJsonArray()) {
            if (value.isJsonPrimitive()) {
               values.add(value.getAsString());
            } else if (value.isJsonObject() && value.getAsJsonObject().has("id")) {
               values.add(value.getAsJsonObject().get("id").getAsString());
            }
         }
      }

      return values;
   }

   private static List<BaitEffect> effects(JsonElement element) {
      List<BaitEffect> effects = new ArrayList<>();
      if (element == null || !element.isJsonArray()) {
         return effects;
      }

      for (JsonElement item : element.getAsJsonArray()) {
         if (item.isJsonObject()) {
            JsonObject effect = item.getAsJsonObject();
            String type = string(effect, "type");
            if (type != null) {
               String subcategory = string(effect, "subcategory");
               // SpawnBaitEffects parses both with ResourceLocation.parse, which defaults to the minecraft namespace.
               effects.add(new BaitEffect(normalizeId(type), subcategory == null ? null : normalizeId(subcategory), number(effect, "chance"), number(effect, "value")));
            }
         }
      }

      return effects;
   }

   private static String normalizeId(String id) {
      String trimmed = id.trim().toLowerCase(Locale.ROOT);
      return trimmed.contains(":") ? trimmed : "minecraft:" + trimmed;
   }

   private static String string(JsonObject json, String key) {
      JsonElement value = json.get(key);
      return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
   }

   private static double number(JsonObject json, String key) {
      JsonElement value = json.get(key);
      try {
         return value != null && value.isJsonPrimitive() ? value.getAsDouble() : 0.0;
      } catch (NumberFormatException error) {
         return 0.0;
      }
   }
}
