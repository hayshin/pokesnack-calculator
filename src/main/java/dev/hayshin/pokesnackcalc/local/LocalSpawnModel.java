package dev.hayshin.pokesnackcalc.local;

import dev.hayshin.pokesnackcalc.calc.RecipeCandidates;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.calc.SnackBuckets;
import dev.hayshin.pokesnackcalc.calc.SnackRecipe;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The spawns a snack at one scanned spot can produce, ready to be scored for any recipe.
 *
 * <p>Matching spawns to positions doesn't depend on the snack's seasonings, so it is done once. Each recipe is then
 * scored with Cobblemon's {@code FlatSpawnablePositionWeightedSelector}: roll a bucket; pick a position type with
 * weight {@code typeWeight × number of distinct spawns possible in it}; pick a spawn with weight equal to its highest
 * weight over that type's positions. An empty bucket, or a type whose spawns all weigh 0, spawns nothing that
 * attempt.
 */
public final class LocalSpawnModel {
   private final List<Candidate> candidates;
   private final SnackConfig config;
   /** Candidates grouped by bucket, then position type. Recipes don't change the grouping, only the weights. */
   private final List<Map<PositionType, List<Candidate>>> byBucketAndType;

   private LocalSpawnModel(List<Candidate> candidates, SnackConfig config) {
      this.candidates = List.copyOf(candidates);
      this.config = config;
      this.byBucketAndType = new ArrayList<>();
      for (int bucket = 0; bucket < config.pokeSnackBuckets().size(); bucket++) {
         this.byBucketAndType.add(new EnumMap<>(PositionType.class));
      }

      for (Candidate candidate : this.candidates) {
         this.byBucketAndType.get(candidate.bucket()).computeIfAbsent(candidate.type(), type -> new ArrayList<>()).add(candidate);
      }
   }

   /**
    * One spawn detail that is possible somewhere in the zone.
    *
    * @param highestBaseWeight the spawn's highest weight over its matching positions of this type, before the snack's
    *     own effects (weight multipliers included)
    */
   public record Candidate(SpawnEntry entry, SpeciesInfo species, SpeciesInfo.ResolvedTraits traits, int bucket, PositionType type, double highestBaseWeight) {
   }

   public static LocalSpawnModel build(DataIndex data, LocalSnapshot snapshot, SnackConfig config) {
      Map<PositionType, List<SpawnPosition>> byType = new EnumMap<>(PositionType.class);
      for (SpawnPosition position : snapshot.positions()) {
         byType.computeIfAbsent(position.type(), type -> new ArrayList<>()).add(position);
      }

      List<Candidate> candidates = new ArrayList<>();
      // The entries one split spawn became count as one candidate: the first that fits, at the best weight of any.
      Map<String, Integer> splitCandidates = new HashMap<>();
      for (SpawnEntry entry : data.spawns()) {
         PositionType type = PositionType.fromId(entry.context);
         List<SpawnPosition> positions = type == null ? null : byType.get(type);
         int bucket = SnackBuckets.indexOf(config, entry.bucket);
         if (positions == null || bucket < 0 || entry.isFishingRoute()) {
            continue;
         }

         SpeciesInfo species = data.speciesOf(entry);
         if (species == null) {
            continue;
         }

         boolean possible = false;
         double highest = 0.0;
         for (SpawnPosition position : positions) {
            if (ConditionMatcher.entryFits(entry, species.spawnWidth(), species.spawnHeight(), position, snapshot.world())) {
               possible = true;
               highest = Math.max(highest, ConditionMatcher.weightAt(entry, position, snapshot.world()));
               if (entry.weightMultipliers.isEmpty()) {
                  // Every fitting position weighs the same, so the first one settles it.
                  break;
               }
            }
         }

         if (!possible) {
            continue;
         }

         Integer sibling = entry.splitGroup == null ? null : splitCandidates.get(entry.splitGroup);
         if (sibling != null) {
            Candidate kept = candidates.get(sibling);
            if (highest > kept.highestBaseWeight()) {
               candidates.set(sibling, new Candidate(kept.entry(), kept.species(), kept.traits(), kept.bucket(), kept.type(), highest));
            }

            continue;
         }

         if (entry.splitGroup != null) {
            splitCandidates.put(entry.splitGroup, candidates.size());
         }

         candidates.add(new Candidate(entry, species, species.resolveForSpawnString(entry.pokemonExpression), bucket, type, highest));
      }

      return new LocalSpawnModel(candidates, config);
   }

   public List<Candidate> candidates() {
      return this.candidates;
   }

   /** Traits of every possible spawn of the given entries, for picking candidate recipes. */
   private List<SpeciesInfo.ResolvedTraits> traitsOf(Collection<SpawnEntry> entries) {
      Set<SpawnEntry> wanted = identitySet(entries);
      return this.candidates.stream().filter(candidate -> wanted.contains(candidate.entry())).map(Candidate::traits).distinct().toList();
   }

   /** Scores one recipe here. */
   public Outcome evaluate(SnackRecipe recipe) {
      Map<Candidate, Double> chances = new IdentityHashMap<>();
      double empty = 0.0;

      for (int bucket = 0; bucket < this.byBucketAndType.size(); bucket++) {
         double bucketChance = recipe.bucketOdds(bucket);
         if (bucketChance <= 0.0) {
            continue;
         }

         Map<PositionType, List<Candidate>> byType = this.byBucketAndType.get(bucket);

         double typeTotal = 0.0;
         for (Map.Entry<PositionType, List<Candidate>> group : byType.entrySet()) {
            typeTotal += this.typeWeight(group.getKey()) * group.getValue().size();
         }

         if (typeTotal <= 0.0) {
            empty += bucketChance;
            continue;
         }

         for (Map.Entry<PositionType, List<Candidate>> group : byType.entrySet()) {
            double typeChance = bucketChance * this.typeWeight(group.getKey()) * group.getValue().size() / typeTotal;
            if (typeChance <= 0.0) {
               continue;
            }

            double weightTotal = 0.0;
            Map<Candidate, Double> weights = new IdentityHashMap<>();
            for (Candidate candidate : group.getValue()) {
               double weight = candidate.highestBaseWeight() * recipe.weightFactor(candidate.traits());
               if (weight > 0.0) {
                  weights.put(candidate, weight);
                  weightTotal += weight;
               }
            }

            if (weightTotal <= 0.0) {
               empty += typeChance;
               continue;
            }

            for (Map.Entry<Candidate, Double> weight : weights.entrySet()) {
               chances.merge(weight.getKey(), typeChance * weight.getValue() / weightTotal, Double::sum);
            }
         }
      }

      return new Outcome(chances, empty);
   }

   /**
    * The best recipes for the given target spawns here, best first, ranked by wanted spawns per hour (shiny ones in
    * shiny mode). Empty when the target can't spawn here at all.
    */
   public List<RankedRecipe> rank(Collection<SpawnEntry> targetEntries, RecipeCandidates.Options options, int limit) {
      List<SpeciesInfo.ResolvedTraits> traits = this.traitsOf(targetEntries);
      if (traits.isEmpty()) {
         return List.of();
      }

      Set<SpawnEntry> wanted = identitySet(targetEntries);
      List<RankedRecipe> ranked = new ArrayList<>();
      for (List<Seasoning> seasonings : RecipeCandidates.forTraits(traits, options)) {
         SnackRecipe recipe = SnackRecipe.of(seasonings, this.config);
         Outcome outcome = this.evaluate(recipe);
         double chance = outcome.chanceOf(wanted);
         ranked.add(new RankedRecipe(recipe.seasonings(), outcome, chance, recipe.spawnsPerHour(chance, options.shinyMode())));
      }

      ranked.sort(Comparator.comparingDouble(RankedRecipe::perHour).reversed().thenComparing(ranking -> SnackRecipe.key(ranking.seasonings())));
      return List.copyOf(ranked.subList(0, Math.min(limit, ranked.size())));
   }

   /** A recipe's score here: chance per attempt of the target and wanted spawns per hour. */
   public record RankedRecipe(List<Seasoning> seasonings, Outcome outcome, double chance, double perHour) {
   }

   private double typeWeight(PositionType type) {
      return Math.max(0.0, this.config.positionTypeWeight(type.id()));
   }

   private static Set<SpawnEntry> identitySet(Collection<SpawnEntry> entries) {
      Set<SpawnEntry> set = Collections.newSetFromMap(new IdentityHashMap<>());
      set.addAll(entries);
      return set;
   }

   /**
    * One recipe's result at this spot.
    *
    * @param chances chance per attempt of each candidate
    * @param emptyChance chance an attempt spawns nothing
    */
   public record Outcome(Map<Candidate, Double> chances, double emptyChance) {
      /** Chance one attempt spawns any of these spawn entries. */
      public double chanceOf(Collection<SpawnEntry> entries) {
         return this.chanceOf(identitySet(entries));
      }

      private double chanceOf(Set<SpawnEntry> wanted) {
         double chance = 0.0;
         for (Map.Entry<Candidate, Double> entry : this.chances.entrySet()) {
            if (wanted.contains(entry.getKey().entry())) {
               chance += entry.getValue();
            }
         }

         return chance;
      }

      /** Chance per attempt for each species, highest first. */
      public List<SpeciesChance> bySpecies() {
         Map<String, SpeciesChance> totals = new LinkedHashMap<>();
         for (Map.Entry<Candidate, Double> entry : this.chances.entrySet()) {
            SpeciesInfo species = entry.getKey().species();
            totals.merge(
               species.key(),
               new SpeciesChance(species.key(), species.displayName(), entry.getValue()),
               (left, right) -> new SpeciesChance(left.speciesKey(), left.displayName(), left.chance() + right.chance())
            );
         }

         return totals.values()
            .stream()
            .sorted(Comparator.comparingDouble(SpeciesChance::chance).reversed().thenComparing(SpeciesChance::displayName))
            .toList();
      }
   }

   public record SpeciesChance(String speciesKey, String displayName, double chance) {
   }
}
