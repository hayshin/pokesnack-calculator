package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SeasoningCatalog;
import dev.hayshin.pokesnackcalc.data.SeasoningCatalog.BaitEffect;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * One Poké Snack ingredient. The set of ingredients and their effects come from the game's data through
 * {@link SeasoningCatalog}, so they follow Cobblemon and datapack updates.
 *
 * <p>{@link #name()} is the item id (for example {@code cobblemon:kelpsy_berry}); {@link #valueOf(String)} also
 * accepts the old enum names (for example {@code KELPSY}) that earlier versions saved.
 */
public final class Seasoning {
   /** An empty slot. Kept as a public field: TomStorageBridge reads it reflectively. */
   public static final Seasoning NONE = new Seasoning("NONE", null, "None", Kind.NONE, List.of());

   private static volatile Function<String, String> itemNameResolver = Seasoning::humanizeItemId;
   private static volatile Registry registry;

   public final String displayName;
   public final Kind kind;
   private final String name;
   private final String itemId;
   private final List<BaitEffect> effects;

   private Seasoning(String name, String itemId, String displayName, Kind kind, List<BaitEffect> effects) {
      this.name = name;
      this.itemId = itemId;
      this.displayName = displayName;
      this.kind = kind;
      this.effects = List.copyOf(effects);
   }

   private static Seasoning fromIngredient(SeasoningCatalog.Ingredient ingredient, Function<String, String> names) {
      String itemName = names.apply(ingredient.itemId());
      String summary = effectSummary(ingredient.effects());
      String displayName = summary.isEmpty() ? itemName : itemName + " (" + summary + ")";
      return new Seasoning(ingredient.itemId(), ingredient.itemId(), displayName, kindOf(ingredient.effects()), ingredient.effects());
   }

   /** The item id, or {@code NONE} for {@link #NONE}. Stable across versions; used in saved state. */
   public String name() {
      return this.name;
   }

   public String itemId() {
      return this.itemId;
   }

   /** The bait effects this ingredient adds to a snack, unmerged and in data order. */
   public List<BaitEffect> effects() {
      return this.effects;
   }

   /** Whether this ingredient's EV, typing or egg-group effect favors a Pokémon with these traits. */
   public boolean matches(SpeciesInfo.ResolvedTraits traits) {
      if (traits == null) {
         return false;
      }

      for (BaitEffect effect : this.effects) {
         String subcategory = effect.subcategoryPath();
         if (subcategory == null) {
            continue;
         }

         switch (effect.type()) {
            case SnackMechanics.EV -> {
               String stat = SnackMechanics.statFromBaitKey(subcategory);
               if (stat != null && traits.evYieldFor(stat) > 0) {
                  return true;
               }
            }
            case SnackMechanics.TYPING -> {
               if (traits.hasType(subcategory.toLowerCase(Locale.ROOT))) {
                  return true;
               }
            }
            case SnackMechanics.EGG_GROUP -> {
               if (traits.hasEggGroup(SnackMechanics.eggGroupKey(subcategory))) {
                  return true;
               }
            }
            default -> {
            }
         }
      }

      return false;
   }

   public boolean has(String effectType) {
      return SnackMechanics.first(this.effects, effectType) != null;
   }

   /** Whether every effect of this ingredient is a bite_time effect. */
   public boolean onlySpeedsUpBites() {
      return !this.effects.isEmpty() && this.effects.stream().allMatch(effect -> SnackMechanics.BITE_TIME.equals(effect.type()));
   }

   /** Whether a snack made of only this ingredient attempts spawns faster than a plain snack. */
   public boolean reducesBiteTime() {
      return this.has(SnackMechanics.BITE_TIME) && biteSpeedup(List.of(this)) > 0.0;
   }

   public PickerGroup pickerGroup() {
      return switch (this.kind) {
         case NONE -> PickerGroup.ALL;
         case EV_FILTER -> PickerGroup.EV;
         case TYPE -> PickerGroup.TYPE;
         case EGG_GROUP -> PickerGroup.EGG_GROUP;
         case NATURE -> PickerGroup.NATURE;
         case RARITY, BITE_TIME, LEVEL, SHINY -> PickerGroup.SPAWN;
         default -> PickerGroup.OTHER;
      };
   }

   public String searchText() {
      StringBuilder builder = new StringBuilder(this.displayName).append(' ').append(this.kind.name());
      if (this.itemId != null) {
         builder.append(' ').append(this.itemId);
      }

      for (BaitEffect effect : this.effects) {
         builder.append(' ').append(effect.kind());
         if (effect.subcategoryPath() != null) {
            builder.append(' ').append(effect.subcategoryPath());
         }
      }

      return builder.toString().toLowerCase(Locale.ROOT).replace('_', ' ');
   }

   @Override
   public String toString() {
      return this.name;
   }

   // ---- registry ----

   /** Every known ingredient, {@link #NONE} first. */
   public static Seasoning[] values() {
      return registry().values.clone();
   }

   /** Looks up an ingredient by item id or legacy enum name. */
   public static Seasoning valueOf(String name) {
      Seasoning seasoning = find(name);
      if (seasoning == null) {
         throw new IllegalArgumentException("Unknown Poké Snack ingredient: " + name);
      }

      return seasoning;
   }

   /** Like {@link #valueOf(String)} but returns null for an unknown name. */
   /** {@link #find}, with {@link #NONE} for unknown names. */
   public static Seasoning findOrNone(String name) {
      Seasoning seasoning = find(name);
      return seasoning == null ? NONE : seasoning;
   }

   public static Seasoning find(String name) {
      if (name == null || name.isBlank()) {
         return null;
      }

      if (name.equalsIgnoreCase(NONE.name)) {
         return NONE;
      }

      Registry current = registry();
      String key = name.trim().toLowerCase(Locale.ROOT);
      Seasoning byItem = current.byItem.get(key.contains(":") ? key : "minecraft:" + key);
      return byItem != null ? byItem : current.byLegacyName.get(name.trim().toUpperCase(Locale.ROOT));
   }

   /**
    * Sets how item ids become display names (the client uses the item's translated name). Takes effect the next
    * time the registry is built.
    */
   public static void setItemNameResolver(Function<String, String> resolver) {
      itemNameResolver = resolver == null ? Seasoning::humanizeItemId : resolver;
      registry = null;
   }

   /** Drops the cached ingredient list so the next use rebuilds it from {@link SeasoningCatalog#current()}. */
   public static void invalidate() {
      registry = null;
   }

   private static Registry registry() {
      SeasoningCatalog catalog = SeasoningCatalog.current();
      Registry current = registry;
      if (current == null || current.catalog != catalog) {
         synchronized (Seasoning.class) {
            current = registry;
            if (current == null || current.catalog != catalog) {
               current = new Registry(catalog, itemNameResolver);
               registry = current;
            }
         }
      }

      return current;
   }

   private static final class Registry {
      final SeasoningCatalog catalog;
      final Seasoning[] values;
      final Map<String, Seasoning> byItem = new LinkedHashMap<>();
      final Map<String, Seasoning> byLegacyName = new LinkedHashMap<>();

      Registry(SeasoningCatalog catalog, Function<String, String> names) {
         this.catalog = catalog;
         List<Seasoning> all = new ArrayList<>();
         all.add(NONE);
         for (SeasoningCatalog.Ingredient ingredient : catalog.ingredients()) {
            Seasoning seasoning = fromIngredient(ingredient, safe(names));
            all.add(seasoning);
            this.byItem.put(seasoning.itemId, seasoning);
            this.byLegacyName.putIfAbsent(legacyName(seasoning.itemId), seasoning);
         }

         this.values = all.toArray(Seasoning[]::new);
      }

      private static Function<String, String> safe(Function<String, String> names) {
         return itemId -> {
            try {
               String name = names.apply(itemId);
               return name == null || name.isBlank() ? humanizeItemId(itemId) : name;
            } catch (RuntimeException error) {
               return humanizeItemId(itemId);
            }
         };
      }
   }

   /** The enum constant name CobbleSnack used for this item, e.g. KELPSY or GLISTERING_MELON. */
   static String legacyName(String itemId) {
      String path = itemId.substring(itemId.indexOf(':') + 1);
      if (path.equals("glistering_melon_slice")) {
         return "GLISTERING_MELON";
      }

      if (itemId.startsWith("cobblemon:") && path.endsWith("_berry")) {
         path = path.substring(0, path.length() - "_berry".length());
      }

      return path.toUpperCase(Locale.ROOT);
   }

   static String humanizeItemId(String itemId) {
      if (itemId == null) {
         return "None";
      }

      String path = itemId.substring(itemId.indexOf(':') + 1);
      StringBuilder out = new StringBuilder();
      for (String word : path.split("[_/]")) {
         if (!word.isEmpty()) {
            if (!out.isEmpty()) {
               out.append(' ');
            }

            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
         }
      }

      return out.toString();
   }

   // ---- effect classification and labels ----

   /** The picker category, from the most snack-relevant effect the ingredient has. */
   static Kind kindOf(List<BaitEffect> effects) {
      Kind best = Kind.OTHER;
      for (BaitEffect effect : effects) {
         Kind kind = switch (effect.type()) {
            case SnackMechanics.EV -> Kind.EV_FILTER;
            case SnackMechanics.TYPING -> Kind.TYPE;
            case SnackMechanics.EGG_GROUP -> Kind.EGG_GROUP;
            case "cobblemon:nature" -> Kind.NATURE;
            case SnackMechanics.RARITY_BUCKET -> Kind.RARITY;
            case SnackMechanics.SHINY_REROLL -> Kind.SHINY;
            case SnackMechanics.BITE_TIME -> Kind.BITE_TIME;
            case "cobblemon:level_raise" -> Kind.LEVEL;
            case "cobblemon:ha_chance" -> Kind.HIDDEN_ABILITY;
            case "cobblemon:friendship" -> Kind.FRIENDSHIP;
            case "cobblemon:gender_chance" -> Kind.GENDER;
            case "cobblemon:drops_reroll" -> Kind.DROP_REROLL;
            case "cobblemon:iv" -> Kind.IV_BOOST;
            default -> Kind.OTHER;
         };
         if (kind.ordinal() < best.ordinal()) {
            best = kind;
         }
      }

      return best;
   }

   /** A short description of what the effects do, e.g. "Bug ×10" or "Rarity +10, Bite −100%, Shiny +9". */
   static String effectSummary(List<BaitEffect> effects) {
      List<String> parts = new ArrayList<>();
      for (BaitEffect effect : effects) {
         String part = effectLabel(effect);
         if (part != null && !parts.contains(part)) {
            parts.add(part);
         }
      }

      return String.join(", ", parts);
   }

   private static String effectLabel(BaitEffect effect) {
      String subject = effect.subcategoryPath() == null ? "" : humanizeItemId(effect.subcategoryPath());
      String chance = effect.chance() >= 1.0 ? "" : " " + percent(effect.chance());
      return switch (effect.type()) {
         case SnackMechanics.EV -> evLabel(effect.subcategoryPath()) + " EV only";
         case SnackMechanics.TYPING -> subject + " ×" + number(effect.value());
         case SnackMechanics.EGG_GROUP -> subject + " egg ×" + number(effect.value());
         case SnackMechanics.RARITY_BUCKET -> "Rarity +" + number(effect.value());
         case SnackMechanics.SHINY_REROLL -> "Shiny +" + number(effect.value()) + chance;
         case SnackMechanics.BITE_TIME -> "Bite −" + percent(effect.value()) + chance;
         case "cobblemon:nature" -> evLabel(effect.subcategoryPath()) + " nature" + chance;
         case "cobblemon:iv" -> evLabel(effect.subcategoryPath()) + " IV +" + number(effect.value()) + chance;
         case "cobblemon:level_raise" -> "Level +" + number(effect.value()) + chance;
         case "cobblemon:ha_chance" -> "Hidden ability" + chance;
         case "cobblemon:friendship" -> "Friendship +" + number(effect.value()) + chance;
         case "cobblemon:gender_chance" -> subject + chance;
         case "cobblemon:drops_reroll" -> "Drops reroll" + chance;
         case "cobblemon:alpha_chance" -> "Alpha" + chance;
         case "cobblemon:mark_chance" -> "Mark" + chance;
         case "cobblemon:size" -> "Size" + chance;
         default -> null;
      };
   }

   private static String evLabel(String key) {
      String stat = SnackMechanics.statFromBaitKey(key);
      if (stat == null) {
         return key == null ? "?" : humanizeItemId(key);
      }

      return switch (stat) {
         case "hp" -> "HP";
         case "attack" -> "Attack";
         case "defence" -> "Defense";
         case "special_attack" -> "Sp. Atk";
         case "special_defence" -> "Sp. Def";
         case "speed" -> "Speed";
         default -> stat;
      };
   }

   private static String number(double value) {
      return value == Math.rint(value) ? Long.toString((long)value) : String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "");
   }

   private static String percent(double fraction) {
      return number(Math.round(fraction * 1000.0) / 10.0) + "%";
   }

   // ---- whole-snack helpers ----

   /** The snack's bait effects in slot order, as PokeSnackBlockEntity.getBaitEffects returns them (unmerged). */
   public static List<BaitEffect> effectsOf(List<Seasoning> seasonings) {
      if (seasonings == null || seasonings.isEmpty()) {
         return List.of();
      }

      List<BaitEffect> effects = new ArrayList<>();
      for (Seasoning seasoning : seasonings) {
         if (seasoning != null) {
            effects.addAll(seasoning.effects);
         }
      }

      return Collections.unmodifiableList(effects);
   }

   /** Chance a spawn from this snack is shiny, using the current Cobblemon shinyRate. */
   public static double shinyChance(List<Seasoning> seasonings) {
      return SnackMechanics.shinyChance(effectsOf(seasonings), SnackConfig.current().shinyRate());
   }

   /** How many times more likely a shiny is than with a plain snack. */
   public static double shinyMultiplier(List<Seasoning> seasonings) {
      double plain = SnackMechanics.shinyChance(List.of(), SnackConfig.current().shinyRate());
      return plain <= 0.0 ? 1.0 : shinyChance(seasonings) / plain;
   }

   /** Average seconds between spawn attempts (default randomTickSpeed). */
   public static double secondsBetweenAttempts(List<Seasoning> seasonings) {
      return SnackMechanics.secondsBetweenAttempts(effectsOf(seasonings));
   }

   /** Fraction of waiting time saved compared to a plain snack; 0 when the bite effects give no real speed-up. */
   public static double biteSpeedup(List<Seasoning> seasonings) {
      double plain = SnackMechanics.secondsBetweenAttempts(List.of());
      return Math.max(0.0, 1.0 - secondsBetweenAttempts(seasonings) / plain);
   }

   /** Whether the snack has bite_time effects that do not shorten the wait at all (value below 0.5). */
   public static boolean hasIneffectiveBiteEffects(List<Seasoning> seasonings) {
      for (BaitEffect effect : effectsOf(seasonings)) {
         if (SnackMechanics.BITE_TIME.equals(effect.type()) && SnackMechanics.randomTicksWaited(1.0F - (float)effect.value()) >= SnackMechanics.RANDOM_TICKS_BETWEEN_SPAWNS) {
            return true;
         }
      }

      return false;
   }

   /** Ingredient categories in priority order; an ingredient's kind is the first that matches one of its effects. */
   public enum Kind {
      NONE,
      EV_FILTER,
      TYPE,
      EGG_GROUP,
      RARITY,
      SHINY,
      BITE_TIME,
      NATURE,
      LEVEL,
      HIDDEN_ABILITY,
      FRIENDSHIP,
      GENDER,
      DROP_REROLL,
      IV_BOOST,
      OTHER;
   }

   public enum PickerGroup {
      ALL,
      EV,
      TYPE,
      EGG_GROUP,
      NATURE,
      SPAWN,
      OTHER;
   }
}
