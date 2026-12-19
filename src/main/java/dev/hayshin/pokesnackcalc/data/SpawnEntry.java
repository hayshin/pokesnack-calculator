package dev.hayshin.pokesnackcalc.data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

public final class SpawnEntry {
   public final String id;
   public final String pokemonExpression;
   public final String speciesKey;
   public final String context;
   public final String bucket;
   public final double weight;
   /** None, or the one condition all of the entry's requirements are in: {@link #split} makes sure of it. */
   public final List<SpawnCondition> conditions;
   public final List<SpawnCondition> antiConditions;
   public final List<SpawnEntry.WeightMultiplier> weightMultipliers;
   public final boolean hasUnknownConditions;
   /**
    * Shared by the entries one multi-condition spawn was split into ({@link #split}), null otherwise. Cobblemon
    * counts such a spawn once when any one of its conditions holds, so a pool of competitors must too: see
    * {@link OncePerSpawn}.
    */
   public final String splitGroup;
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
      this(id, pokemonExpression, speciesKey, context, bucket, weight, conditions, antiConditions, weightMultipliers, source, null);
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
      String source,
      String splitGroup
   ) {
      if (conditions.size() > 1) {
         throw new IllegalArgumentException("A spawn entry holds at most one condition; use SpawnEntry.split: " + id);
      }

      this.id = id;
      this.splitGroup = splitGroup;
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

   /**
    * The spawn as entries with at most one condition each. Cobblemon accepts a spawn when any one of its conditions
    * holds, so a spawn with several is the same as one spawn per condition, as long as a pool counts it once
    * ({@link OncePerSpawn}). With one entry per condition, every check can treat an entry's conditions as one set of
    * requirements.
    *
    * @param splitGroup a key unique to this spawn, shared by the entries it splits into
    */
   public static List<SpawnEntry> split(
      String id,
      String pokemonExpression,
      String speciesKey,
      String context,
      String bucket,
      double weight,
      List<SpawnCondition> conditions,
      List<SpawnCondition> antiConditions,
      List<SpawnEntry.WeightMultiplier> weightMultipliers,
      String source,
      String splitGroup
   ) {
      if (conditions.size() <= 1) {
         return List.of(new SpawnEntry(id, pokemonExpression, speciesKey, context, bucket, weight, conditions, antiConditions, weightMultipliers, source));
      }

      // The position type comes from the whole spawn: a rodType in any condition makes every part a fishing spawn.
      String sharedContext = conditions.stream().anyMatch(condition -> !condition.rodTypes.isEmpty()) ? "fishing" : context;
      List<SpawnEntry> entries = new ArrayList<>(conditions.size());
      for (SpawnCondition condition : conditions) {
         entries.add(
            new SpawnEntry(id, pokemonExpression, speciesKey, sharedContext, bucket, weight, List.of(condition), antiConditions, weightMultipliers, source, splitGroup)
         );
      }

      return List.copyOf(entries);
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

   /**
    * Matches the routes and every entry split from the same spawn as one of them. {@link OncePerSpawn} counts whichever
    * sibling it admits first, so decide whether that entry is a target with this rather than by route membership.
    */
   public static Predicate<SpawnEntry> sameSpawnAsAny(Collection<SpawnEntry> routes) {
      Set<SpawnEntry> entries = new HashSet<>(routes);
      Set<String> groups = new HashSet<>();
      for (SpawnEntry route : routes) {
         if (route.splitGroup != null) {
            groups.add(route.splitGroup);
         }
      }

      return entry -> entries.contains(entry) || entry.splitGroup != null && groups.contains(entry.splitGroup);
   }

   /**
    * Lets one entry per split spawn into a pool. Use one per pool, and ask it last, once an entry has passed every
    * other check: the first entry of a spawn that gets that far is counted and its siblings are left out.
    */
   public static final class OncePerSpawn {
      private Set<String> seen;

      public boolean admit(SpawnEntry entry) {
         if (entry.splitGroup == null) {
            return true;
         }

         if (this.seen == null) {
            this.seen = new HashSet<>();
         }

         return this.seen.add(entry.splitGroup);
      }
   }
}
