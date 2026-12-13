package dev.hayshin.pokesnackcalc.local;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * The structures a user can say the snack is inside. The client can't see structures, so the choices are the
 * structure selectors spawn files mention, matched exactly as written.
 */
public final class StructureChoices {
   /** The "not inside a structure" choice. */
   public static final String NONE = "none";

   private StructureChoices() {
   }

   /** {@link #NONE} followed by every structure selector in the spawn data, sorted by label. */
   public static List<String> from(DataIndex data) {
      TreeSet<String> selectors = new TreeSet<>();
      for (SpawnEntry entry : data.spawns()) {
         if (entry.isFishingRoute()) {
            continue;
         }

         Stream.of(
               entry.conditions.stream(),
               entry.antiConditions.stream(),
               entry.weightMultipliers.stream().flatMap(multiplier -> Stream.concat(multiplier.conditions().stream(), multiplier.antiConditions().stream()))
            )
            .flatMap(stream -> stream)
            .map((SpawnCondition condition) -> condition.structures)
            .forEach(selectors::addAll);
      }

      List<String> choices = new ArrayList<>();
      choices.add(NONE);
      selectors.stream().sorted((left, right) -> label(left).compareToIgnoreCase(label(right))).forEach(choices::add);
      return choices;
   }

   /** "Village (any)" for {@code #minecraft:village}, "Trail Ruins" for {@code minecraft:trail_ruins}. */
   public static String label(String selector) {
      if (selector == null || selector.equals(NONE)) {
         return "None (open world)";
      }

      boolean tag = selector.startsWith("#");
      String id = tag ? selector.substring(1) : selector;
      int colon = id.indexOf(':');
      String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
      String path = colon < 0 ? id : id.substring(colon + 1);
      StringBuilder words = new StringBuilder();
      for (String word : path.replace('/', ' ').replace('_', ' ').split("\\s+")) {
         if (!word.isBlank()) {
            words.append(words.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1).toLowerCase(Locale.ROOT));
         }
      }

      String label = words.toString();
      if (tag) {
         label += " (any)";
      }

      return namespace.equals("minecraft") ? label : label + " [" + namespace + "]";
   }
}
