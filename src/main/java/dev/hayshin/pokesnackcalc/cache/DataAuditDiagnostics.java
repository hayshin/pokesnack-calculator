package dev.hayshin.pokesnackcalc.cache;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class DataAuditDiagnostics {
   private DataAuditDiagnostics() {
   }

   public static void emit(DataIndex index) {
      List<String> texts = new ArrayList<>();
      List<SpeciesInfo> species = index.uniqueSpecies()
         .stream()
         .sorted(Comparator.comparingInt(SpeciesInfo::nationalPokedexNumber).thenComparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER))
         .toList();
      Set<String> value = index.browserSpecies().stream().map(SpeciesInfo::key).collect(Collectors.toCollection(LinkedHashSet::new));
      Map<String, List<SpawnEntry>> entriesByKey = new LinkedHashMap<>();
      int number = 0;
      int number2 = 0;
      DataAuditDiagnostics.MetadataCoverage metadataCoverage = new DataAuditDiagnostics.MetadataCoverage();

      for (SpawnEntry entry : index.spawns()) {
         SpeciesInfo species2 = index.findSpecies(entry.speciesKey);
         String text = species2 == null ? entry.speciesKey : species2.key();
         entriesByKey.computeIfAbsent(text, item -> new ArrayList<>()).add(entry);
         if (entry.hasUnknownConditions) {
            number++;
         }

         if (species2 == null) {
            number2++;
         }

         metadataCoverage.accept(entry.conditions);
         metadataCoverage.accept(entry.antiConditions);
         if (!entry.weightMultipliers.isEmpty()) {
            metadataCoverage.routesWithMultipliers++;
         }

         for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
            metadataCoverage.multiplierRules++;
            metadataCoverage.accept(multiplier.conditions());
            metadataCoverage.accept(multiplier.antiConditions());
         }
      }

      texts.add("BEGIN schema=4 meaning=installed-Pokemon-forms-and-world-spawn-routes");
      texts.add(
         "SUMMARY species="
            + species.size()
            + " browserSpecies="
            + value.size()
            + " activeRoutes="
            + index.spawns().size()
            + " excludedRoutes="
            + index.excludedSpawnRouteCount()
            + " activeSpawnRules="
            + index.spawnRuleFileCount()
            + " inactiveSpawnRules="
            + index.inactiveSpawnRuleFileCount()
            + " unknownConditionRoutes="
            + number
            + " routesMissingSpecies="
            + number2
      );
      texts.add(
         "FIELD-COVERAGE conditionObjects="
            + metadataCoverage.conditionObjects
            + " routesWithMultipliers="
            + metadataCoverage.routesWithMultipliers
            + " multiplierRules="
            + metadataCoverage.multiplierRules
            + " moonPhase="
            + metadataCoverage.moonPhase
            + " slimeChunk="
            + metadataCoverage.slimeChunk
            + " coordinateRange="
            + metadataCoverage.coordinateRange
            + " labels="
            + metadataCoverage.labels
            + " fishingMetadata="
            + metadataCoverage.fishingMetadata
      );
      texts.add(
         "FIELD-STATUS parsed=all listed route requirements; cautious=labels/dimensions/structures/blocks require a real location; unsupported means only unknown field names, not recognized fields."
      );
      texts.add(
         "CHANCE-MODEL route weights below are source data; the percentage shown in results is conditional on the chosen biome, conditions, rarity bucket and seasonings. It is not a guarantee that any Pokemon spawns."
      );
      texts.add(
         "BUCKET-ODDS tier0={common=86.20%,uncommon=10.28%,rare=2.51%,ultra-rare=1.01%} tier1={77.10%,15.01%,5.38%,2.51%} tier2={67.84%,18.73%,8.84%,4.59%} tier3={59.37%,21.31%,12.35%,6.97%} tier10={28.48%,24.08%,27.32%,20.13%} tier11={26.51%,23.83%,28.36%,21.30%} tier12={24.30%,23.56%,29.26%,22.35%} tier20={17.29%,21.62%,33.34%,27.76%} tier21={16.75%,21.42%,33.63%,28.20%} tier30={13.58%,20.09%,35.33%,31.00%}"
      );

      for (String text : index.excludedSpawnRoutes()) {
         texts.add("EXCLUDED " + clean(text));
      }

      for (SpeciesInfo species2 : species) {
         List<SpawnEntry> entries = entriesByKey.getOrDefault(species2.key(), List.of());
         List<DataIndex.FormSpawnOption> spawnFormOptions = index.spawnFormOptions(species2.key());
         String text = entries.stream().map(entry -> entry.bucket).distinct().sorted().collect(Collectors.joining(","));
         String text2 = entries.stream().map(entry -> entry.context).distinct().sorted().collect(Collectors.joining(","));
         String value2 = species2.sources().isEmpty() ? "unknown" : String.join(",", species2.sources());
         texts.add(
            "SPECIES key="
               + species2.key()
               + " dex="
               + dex(species2.nationalPokedexNumber())
               + " name="
               + clean(species2.displayName())
               + " resource="
               + clean(species2.resourceId())
               + " browser="
               + value.contains(species2.key())
               + " routes="
               + entries.size()
               + " declaredForms="
               + species2.forms().size()
               + " selectableForms="
               + formOptions(spawnFormOptions)
               + " types="
               + clean(species2.primaryType())
               + "/"
               + clean(species2.secondaryType())
               + " eggGroups="
               + clean(species2.eggGroups())
               + " evYield="
               + clean(species2.evYield())
               + " contexts="
               + clean(text2)
               + " buckets="
               + clean(text)
               + " sources="
               + clean(value2)
         );

         for (SpeciesInfo.FormInfo formInfo : species2.forms()) {
            texts.add(
               "FORM species="
                  + species2.key()
                  + " name="
                  + clean(formInfo.name())
                  + " aspects="
                  + clean(formInfo.aspects())
                  + " types="
                  + clean(formInfo.primaryType())
                  + "/"
                  + clean(formInfo.secondaryType())
                  + " eggGroups="
                  + clean(formInfo.eggGroups())
                  + " evYield="
                  + clean(formInfo.evYield())
            );
         }
      }

      for (SpawnEntry entry : index.spawns()) {
         texts.add(
            "ROUTE species="
               + clean(entry.speciesKey)
               + " id="
               + clean(entry.id)
               + " pokemon="
               + clean(entry.pokemonExpression)
               + " context="
               + clean(entry.context)
               + " bucket="
               + clean(entry.bucket)
               + " weight="
               + format(entry.weight)
               + " conditions="
               + conditionList(entry.conditions)
               + " antiConditions="
               + conditionList(entry.antiConditions)
               + " multipliers="
               + multiplierList(entry.weightMultipliers)
               + " unknown="
               + entry.hasUnknownConditions
               + " source="
               + clean(entry.source)
         );
      }

      texts.add("END species=" + species.size() + " activeRoutes=" + index.spawns().size());
      SessionDiagnostics.auditLines(texts);
   }

   private static String formOptions(List<DataIndex.FormSpawnOption> formSpawnOptions) {
      return formSpawnOptions.stream().map(item -> clean(item.key()) + ":" + clean(item.label())).collect(Collectors.joining(",", "[", "]"));
   }

   private static String conditionList(List<SpawnCondition> conditions) {
      return conditions.stream().map(DataAuditDiagnostics::condition).collect(Collectors.joining(",", "[", "]"));
   }

   private static String multiplierList(List<SpawnEntry.WeightMultiplier> multipliers) {
      return multipliers.stream()
         .map(
            item -> "{" + format(item.multiplier()) + ":when=" + conditionList(item.conditions()) + ":unless=" + conditionList(item.antiConditions()) + "}"
         )
         .collect(Collectors.joining(",", "[", "]"));
   }

   private static String condition(SpawnCondition condition) {
      if (condition == null) {
         return "{}";
      }

      List<String> texts = new ArrayList<>();

      for (Field field : SpawnCondition.class.getFields()) {
         if (!Modifier.isStatic(field.getModifiers())) {
            try {
               Object value = field.get(condition);
               if (value != null && !(value instanceof Collection collection && collection.isEmpty())) {
                  texts.add(field.getName() + "=" + clean(value));
               }
            } catch (IllegalAccessException error) {
               texts.add(field.getName() + "=<unreadable>");
            }
         }
      }

      texts.sort(String.CASE_INSENSITIVE_ORDER);
      return texts.stream().collect(Collectors.joining(",", "{", "}"));
   }

   private static String dex(int number) {
      return number == Integer.MAX_VALUE ? "none" : Integer.toString(number);
   }

   private static String format(double amount) {
      return String.format(Locale.ROOT, "%.6f", amount).replaceAll("0+$", "").replaceAll("\\.$", "");
   }

   private static String clean(Object value) {
      return value == null ? "none" : String.valueOf(value).replace('\n', ' ').replace('\r', ' ').replace('|', '/');
   }

   private static final class MetadataCoverage {
      int conditionObjects;
      int routesWithMultipliers;
      int multiplierRules;
      int moonPhase;
      int slimeChunk;
      int coordinateRange;
      int labels;
      int fishingMetadata;

      void accept(List<SpawnCondition> conditions) {
         for (SpawnCondition condition : conditions) {
            if (condition != null) {
               this.conditionObjects++;
               if (condition.moonPhase != null) {
                  this.moonPhase++;
               }

               if (condition.isSlimeChunk != null) {
                  this.slimeChunk++;
               }

               if (condition.minX != null || condition.maxX != null || condition.minZ != null || condition.maxZ != null) {
                  this.coordinateRange++;
               }

               if (!condition.labels.isEmpty() || condition.labelMode != null) {
                  this.labels++;
               }

               if (condition.hasFishingRequirement()) {
                  this.fishingMetadata++;
               }
            }
         }
      }
   }
}
