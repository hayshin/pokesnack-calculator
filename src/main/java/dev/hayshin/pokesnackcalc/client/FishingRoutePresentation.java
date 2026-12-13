package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.List;
import java.util.stream.Collectors;

public final class FishingRoutePresentation {
   private FishingRoutePresentation() {
   }

   public static List<String> rodIds(SpawnEntry entry) {
      if (entry == null) {
         return List.of("cobblemon:poke_rod");
      }

      List<String> texts = entry.conditions.stream().flatMap(condition -> condition.rodTypes.stream()).filter(text -> text != null && !text.isBlank()).distinct().toList();
      return texts.isEmpty() ? List.of("cobblemon:poke_rod") : texts;
   }

   public static String friendlyRodName(String text) {
      if (text != null && !text.isBlank() && !"cobblemon:poke_rod".equalsIgnoreCase(text)) {
         String value = text;
         int index = value.indexOf(58);
         if (index >= 0 && index + 1 < value.length()) {
            value = value.substring(index + 1);
         }

         return titleWords(value.replace('_', ' '));
      } else {
         return "Any Poké Rod";
      }
   }

   public static String useOutputLine(SpawnEntry entry) {
      List<String> rodIds = rodIds(entry);
      String text = rodIds.stream().map(FishingRoutePresentation::friendlyRodName).collect(Collectors.joining(" or "));
      return "FISHUSE|" + text + "|" + String.join(",", rodIds);
   }

   private static String titleWords(String text) {
      StringBuilder builder = new StringBuilder();
      boolean flag = true;

      for (char character : text.toCharArray()) {
         if (character == '_' || character == '-') {
            character = ' ';
         }

         if (flag && Character.isLetter(character)) {
            builder.append(Character.toUpperCase(character));
            flag = false;
         } else {
            builder.append(character);
         }

         if (character == ' ') {
            flag = true;
         }
      }

      return builder.toString().trim();
   }
}
