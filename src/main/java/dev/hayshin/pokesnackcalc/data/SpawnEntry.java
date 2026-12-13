package dev.hayshin.pokesnackcalc.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SpawnEntry {
   public final String id;
   public final String pokemonExpression;
   public final String speciesKey;
   public final String context;
   public final String bucket;
   public final double weight;
   public final List<SpawnCondition> conditions;
   public final List<SpawnCondition> antiConditions;
   public final List<SpawnEntry.WeightMultiplier> weightMultipliers;
   public final boolean hasUnknownConditions;
   public String source;

   public SpawnEntry(
      String text,
      String value,
      String text2,
      String value2,
      String text3,
      double amount,
      List<SpawnCondition> conditions2,
      List<SpawnCondition> conditions3,
      List<SpawnEntry.WeightMultiplier> multipliers
   ) {
      this(text, value, text2, value2, text3, amount, conditions2, conditions3, multipliers, "unknown");
   }

   public SpawnEntry(
      String id,
      String pokemonExpression,
      String speciesKey,
      String text,
      String bucket,
      double weight,
      List<SpawnCondition> value,
      List<SpawnCondition> conditions2,
      List<SpawnEntry.WeightMultiplier> multipliers,
      String text2
   ) {
      this.id = id;
      this.pokemonExpression = pokemonExpression;
      this.speciesKey = speciesKey;
      this.bucket = bucket;
      this.weight = weight;
      this.conditions = List.copyOf(value);
      this.antiConditions = List.copyOf(conditions2);
      this.weightMultipliers = List.copyOf(multipliers);
      String value2 = text != null && !text.isBlank() ? text.toLowerCase(Locale.ROOT) : "grounded";
      this.context = this.conditions.stream().anyMatch(condition -> !condition.rodTypes.isEmpty()) ? "fishing" : value2;
      this.source = text2 != null && !text2.isBlank() ? text2 : "unknown";
      this.hasUnknownConditions = value.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
         || conditions2.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
         || multipliers.stream()
            .anyMatch(
               item -> item.conditions.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
                  || item.antiConditions.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
            );
   }

   public void setSource(String text) {
      if (text != null && !text.isBlank()) {
         this.source = text;
      }
   }

   public boolean hasNonBiomeConditions() {
      if (!"grounded".equals(this.context)) {
         return true;
      } else if (this.conditions.stream().anyMatch(SpawnCondition::hasNonBiomeConstraint)) {
         return true;
      } else {
         return this.antiConditions.stream().anyMatch(SpawnCondition::hasNonBiomeConstraint)
            ? true
            : this.weightMultipliers.stream().anyMatch(item -> !item.conditions.isEmpty() || !item.antiConditions.isEmpty());
      }
   }

   public boolean hasBaseBlockRequirement() {
      return this.conditions.stream().anyMatch(condition -> !condition.neededBaseBlocks.isEmpty());
   }

   public boolean hasPositiveBiomeConstraint() {
      return this.conditions.stream().anyMatch(SpawnCondition::hasBiomeConstraint);
   }

   public boolean hasStructureConstraint() {
      return this.conditions.stream().anyMatch(condition -> !condition.structures.isEmpty());
   }

   public boolean isFishingRoute() {
      return "fishing".equals(this.context) || this.conditions.stream().anyMatch(condition -> !condition.rodTypes.isEmpty());
   }

   public boolean isBiomeRankable() {
      return !this.isFishingRoute() && this.hasPositiveBiomeConstraint() && !this.hasStructureConstraint();
   }

   public boolean explicitlyTargetsBiome(String text) {
      if (text != null && !text.isBlank()) {
         String lower = text.toLowerCase(Locale.ROOT);

         for (SpawnCondition condition : this.conditions) {
            for (String value : condition.biomes) {
               String lower2 = value.toLowerCase(Locale.ROOT);
               if (lower2.equals(lower) || lower2.contains("ultra") || lower2.contains("void")) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public boolean explicitlyTargetsAquaticBiome() {
      for (SpawnCondition condition : this.conditions) {
         for (String text : condition.biomes) {
            String lower = text.toLowerCase(Locale.ROOT);
            if (lower.contains("ocean") || lower.contains("river") || lower.contains("coast") || lower.contains("beach") || lower.contains("swamp")) {
               return true;
            }
         }
      }

      return false;
   }

   public List<String> requirementSummaryParts() {
      ArrayList arrayList = new ArrayList();

      arrayList.add(switch (this.context) {
         case "submerged" -> "Underwater/submerged";
         case "surface" -> "Water/lava surface";
         case "seafloor" -> "Seafloor";
         case "air" -> "In the air";
         case "fishing" -> "Fishing";
         case "grounded" -> "Grounded";
         default -> "Context: " + this.context;
      });

      for (SpawnCondition condition : this.conditions) {
         arrayList.addAll(condition.conciseSummaryParts());
      }

      for (SpawnCondition condition : this.antiConditions) {
         arrayList.addAll(condition.conciseAvoidSummaryParts());
      }

      return arrayList;
   }

   public record WeightMultiplier(double multiplier, List<SpawnCondition> conditions, List<SpawnCondition> antiConditions) {
      public WeightMultiplier {
         conditions = List.copyOf(conditions);
         antiConditions = List.copyOf(antiConditions);
      }
   }
}
