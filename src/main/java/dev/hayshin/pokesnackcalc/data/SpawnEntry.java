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
      String id,
      String pokemonExpression,
      String speciesKey,
      String context,
      String bucket,
      double weight,
      List<SpawnCondition> conditions,
      List<SpawnCondition> antiConditions,
      List<SpawnEntry.WeightMultiplier> weightMultipliers
   ) {
      this(id, pokemonExpression, speciesKey, context, bucket, weight, conditions, antiConditions, weightMultipliers, "unknown");
   }

   public SpawnEntry(
      String id,
      String pokemonExpression,
      String speciesKey,
      String context,
      String bucket,
      double weight,
      List<SpawnCondition> conditions,
      List<SpawnCondition> antiConditions,
      List<SpawnEntry.WeightMultiplier> weightMultipliers,
      String source
   ) {
      this.id = id;
      this.pokemonExpression = pokemonExpression;
      this.speciesKey = speciesKey;
      this.bucket = bucket;
      this.weight = weight;
      this.conditions = List.copyOf(conditions);
      this.antiConditions = List.copyOf(antiConditions);
      this.weightMultipliers = List.copyOf(weightMultipliers);
      String positionType = context != null && !context.isBlank() ? context.toLowerCase(Locale.ROOT) : "grounded";
      this.context = this.conditions.stream().anyMatch(condition -> !condition.rodTypes.isEmpty()) ? "fishing" : positionType;
      this.source = source != null && !source.isBlank() ? source : "unknown";
      this.hasUnknownConditions = conditions.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
         || antiConditions.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
         || weightMultipliers.stream()
            .anyMatch(
               multiplier -> multiplier.conditions.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
                  || multiplier.antiConditions.stream().anyMatch(condition -> !condition.unknownKeys.isEmpty())
            );
   }

   public void setSource(String source) {
      if (source != null && !source.isBlank()) {
         this.source = source;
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
            : this.weightMultipliers.stream().anyMatch(multiplier -> !multiplier.conditions.isEmpty() || !multiplier.antiConditions.isEmpty());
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

   public boolean explicitlyTargetsBiome(String biomeId) {
      if (biomeId != null && !biomeId.isBlank()) {
         String wantedBiome = biomeId.toLowerCase(Locale.ROOT);

         for (SpawnCondition condition : this.conditions) {
            for (String selector : condition.biomes) {
               String normalizedSelector = selector.toLowerCase(Locale.ROOT);
               if (normalizedSelector.equals(wantedBiome) || normalizedSelector.contains("ultra") || normalizedSelector.contains("void")) {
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
         for (String selector : condition.biomes) {
            String normalizedSelector = selector.toLowerCase(Locale.ROOT);
            if (normalizedSelector.contains("ocean")
               || normalizedSelector.contains("river")
               || normalizedSelector.contains("coast")
               || normalizedSelector.contains("beach")
               || normalizedSelector.contains("swamp")) {
               return true;
            }
         }
      }

      return false;
   }

   public List<String> requirementSummaryParts() {
      List<String> parts = new ArrayList<>();

      parts.add(switch (this.context) {
         case "submerged" -> "Underwater/submerged";
         case "surface" -> "Water/lava surface";
         case "seafloor" -> "Seafloor";
         case "air" -> "In the air";
         case "fishing" -> "Fishing";
         case "grounded" -> "Grounded";
         default -> "Context: " + this.context;
      });

      for (SpawnCondition condition : this.conditions) {
         parts.addAll(condition.conciseSummaryParts());
      }

      for (SpawnCondition condition : this.antiConditions) {
         parts.addAll(condition.conciseAvoidSummaryParts());
      }

      return parts;
   }

   public record WeightMultiplier(double multiplier, List<SpawnCondition> conditions, List<SpawnCondition> antiConditions) {
      public WeightMultiplier {
         conditions = List.copyOf(conditions);
         antiConditions = List.copyOf(antiConditions);
      }
   }
}
