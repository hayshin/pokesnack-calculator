package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.StructureSelectorPolicy;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Spawn-route wording for the results box: the {@code ROUTE|...} result line for a spawn entry, and the friendly names
 * for its conditions, block selectors and chance multipliers.
 */
final class RouteText {
   private RouteText() {
   }

   static String routeOutputLine(SpawnEntry entry, boolean forFishing) {
      if (entry == null) {
         return "ROUTE|No extra conditions|||||";
      }

      LinkedHashSet parts = new LinkedHashSet();
      LinkedHashSet baseBlocks = new LinkedHashSet();
      LinkedHashSet nearbyBlocks = new LinkedHashSet();
      LinkedHashSet fluids = new LinkedHashSet();
      List summaryParts = entry.requirementSummaryParts();
      if (entry.isFishingRoute() && !forFishing) {
         parts.add("Fishing");
      } else if (!entry.isFishingRoute() && !summaryParts.isEmpty()) {
         parts.add((String)summaryParts.get(0));
      }

      for (SpawnCondition condition : entry.conditions) {
         baseBlocks.addAll(condition.neededBaseBlocks);
         nearbyBlocks.addAll(condition.neededNearbyBlocks);
         fluids.addAll(condition.fluid);

         for (String part : condition.conciseSummaryParts()) {
            if (!part.startsWith("On: ")
               && !part.startsWith("Near: ")
               && !part.startsWith("Fluid: ")
               && !part.startsWith("Structure: ")
               && (!forFishing || !part.startsWith("Needs a "))) {
               parts.add(friendlyRequirement(part));
            }
         }
      }

      for (SpawnCondition condition : entry.antiConditions) {
         for (String part : condition.conciseAvoidSummaryParts()) {
            parts.add(friendlyRequirement(part));
         }
      }

      List<String> displaySelectors = StructureSelectorPolicy.displaySelectors(List.of(entry));
      if (!displaySelectors.isEmpty()) {
         parts.add("Structure: " + StructureSelectorPolicy.displaySummary(displaySelectors));
      }

      String summary = parts.isEmpty() ? "No extra conditions" : String.join(" • ", parts);
      return "ROUTE|"
         + summary
         + "|"
         + String.join(",", baseBlocks)
         + "|"
         + String.join(",", nearbyBlocks)
         + "|"
         + String.join(",", fluids)
         + "|"
         + chanceModifierOutput(entry, true)
         + "|"
         + chanceModifierOutput(entry, false);
   }

   static String chanceModifierOutput(SpawnEntry entry, boolean boosts) {
      LinkedHashSet<String> modifiers = new LinkedHashSet<>();

      for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
         boolean raises = multiplier.multiplier() > 1.0;
         boolean lowers = multiplier.multiplier() < 1.0;
         if ((boosts && raises) || (!boosts && lowers)) {
            LinkedHashSet<String> requirements = new LinkedHashSet<>();

            for (SpawnCondition condition : multiplier.conditions()) {
               for (String part : condition.conciseSummaryParts()) {
                  String requirement = friendlyChanceModifierRequirement(part);
                  if (!requirement.isBlank()) {
                     requirements.add(requirement);
                  }
               }
            }

            for (SpawnCondition condition : multiplier.antiConditions()) {
               for (String part : condition.conciseSummaryParts()) {
                  String requirement = negatedChanceModifierRequirement(part);
                  if (!requirement.isBlank()) {
                     requirements.add(requirement);
                  }
               }
            }

            if (!requirements.isEmpty()) {
               modifiers.add(String.join(" • ", requirements) + " (x" + chanceMultiplierText(multiplier.multiplier()) + ")");
            }
         }
      }

      return String.join(" • ", modifiers);
   }

   private static String friendlyChanceModifierRequirement(String part) {
      if (part == null || part.isBlank()) {
         return "";
      } else if (part.startsWith("Moon: ")) {
         return part.substring("Moon: ".length()) + " moon";
      } else if (part.startsWith("Time: ")) {
         return titleWords(part.substring("Time: ".length()));
      } else {
         return part;
      }
   }

   private static String negatedChanceModifierRequirement(String part) {
      String requirement = friendlyChanceModifierRequirement(part);
      if (requirement.isBlank()) {
         return "";
      } else if (requirement.equals("Rain")) {
         return "No rain";
      } else if (requirement.equals("No rain")) {
         return "Rain";
      } else if (requirement.equals("Thunder")) {
         return "No thunder";
      } else if (requirement.equals("No thunder")) {
         return "Thunder";
      } else if (requirement.equals("Sky visible")) {
         return "No sky visibility";
      } else if (requirement.equals("No sky visibility")) {
         return "Sky visible";
      } else if (requirement.equals("Slime chunk")) {
         return "Not a slime chunk";
      } else if (requirement.equals("Not a slime chunk")) {
         return "Slime chunk";
      } else {
         return "Not " + requirement;
      }
   }

   private static String chanceMultiplierText(double multiplier) {
      double rounded = Math.rint(multiplier);
      return Math.abs(multiplier - rounded) < 1.0E-6 ? String.valueOf((long)rounded) : String.format(Locale.ROOT, "%.2f", multiplier).replaceAll("0+$", "").replaceAll("\\.$", "");
   }

   static String structureDestination(List<SpawnEntry> entries) {
      List<String> selectors = StructureSelectorPolicy.displaySelectors(entries);
      String summary = StructureSelectorPolicy.displaySummary(selectors);
      return summary.isBlank() ? "Required structure" : summary;
   }

   static String friendlyRequirement(String requirement) {
      if (requirement != null && !requirement.isBlank()) {
         int index = requirement.indexOf(58);
         if (index >= 0 && index + 1 < requirement.length()) {
            String label = requirement.substring(0, index + 1);
            String trimmed = requirement.substring(index + 1).trim();
            if (trimmed.contains(":")) {
               return label + " " + friendlySelectorLabel(trimmed);
            }
         }

         return requirement;
      } else {
         return "";
      }
   }

   static List<String> selectorsFromPart(String part) {
      return part != null && !part.isBlank() ? Arrays.stream(part.split(",")).map(String::trim).filter(item -> !item.isBlank()).toList() : List.of();
   }

   static String friendlySelectorSummary(List<String> selectors) {
      List<String> labels = selectors.stream().map(RouteText::friendlySelectorLabel).distinct().toList();
      if (labels.isEmpty()) {
         return "";
      }

      int shown = Math.min(2, labels.size());
      String summary = String.join(", ", labels.subList(0, shown));
      return labels.size() > shown ? summary + " +" + (labels.size() - shown) : summary;
   }

   static String friendlySelectorLabel(String selector) {
      if (selector != null && !selector.isBlank()) {
         String trimmed = selector.trim();
         if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
         }

         int index = trimmed.indexOf(58);
         String path = index >= 0 ? trimmed.substring(index + 1) : trimmed;
         String lowerPath = path.toLowerCase(Locale.ROOT);
         if (!lowerPath.equals("natural") && !lowerPath.endsWith("/natural")) {
            String[] parts = lowerPath.split("/");
            String leaf = parts.length == 0 ? lowerPath : parts[parts.length - 1];
            String folder = parts.length > 1 ? parts[parts.length - 2] : "";
            if (!folder.contains("flower") && !leaf.contains("flower")) {
               return titleWords(leaf.replace('_', ' '));
            }

            String flower = leaf.contains("flower") ? leaf.replace("flowers", "").replace("flower", "") : leaf;
            flower = flower.replace('_', ' ').trim();
            return flower.isBlank() ? "Flowers" : titleWords(flower) + " flowers";
         } else {
            return "Natural ground";
         }
      } else {
         return "Blocks";
      }
   }

   static String titleWords(String text) {
      StringBuilder builder = new StringBuilder();
      boolean capitalizeNext = true;

      for (char character : text.toCharArray()) {
         if (character == '_' || character == '-') {
            character = ' ';
         }

         if (capitalizeNext && Character.isLetter(character)) {
            builder.append(Character.toUpperCase(character));
            capitalizeNext = false;
         } else {
            builder.append(character);
         }

         if (character == ' ') {
            capitalizeNext = true;
         }
      }

      return builder.toString();
   }

   static String cleanLegacyRouteSummary(String summary) {
      return summary != null && !summary.isBlank()
         ? Arrays.stream(summary.split(" \\u2022 "))
            .filter(item -> !item.startsWith("On: ") && !item.startsWith("Near: "))
            .map(RouteText::friendlyRequirement)
            .collect(Collectors.joining(" • "))
         : "No extra conditions";
   }
}
