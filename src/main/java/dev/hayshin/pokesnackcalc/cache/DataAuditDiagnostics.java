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
      List<String> lines = new ArrayList<>();
      List<SpeciesInfo> species = index.uniqueSpecies()
         .stream()
         .sorted(Comparator.comparingInt(SpeciesInfo::nationalPokedexNumber).thenComparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER))
         .toList();
      Set<String> browserKeys = index.browserSpecies().stream().map(SpeciesInfo::key).collect(Collectors.toCollection(LinkedHashSet::new));
      Map<String, List<SpawnEntry>> entriesByKey = new LinkedHashMap<>();
      int unknownConditionRoutes = 0;
      int routesMissingSpecies = 0;
      DataAuditDiagnostics.MetadataCoverage metadataCoverage = new DataAuditDiagnostics.MetadataCoverage();

      for (SpawnEntry entry : index.spawns()) {
         SpeciesInfo routeSpecies = index.findSpecies(entry.speciesKey);
         String speciesKey = routeSpecies == null ? entry.speciesKey : routeSpecies.key();
         entriesByKey.computeIfAbsent(speciesKey, item -> new ArrayList<>()).add(entry);
         if (entry.hasUnknownConditions) {
            unknownConditionRoutes++;
         }

         if (routeSpecies == null) {
            routesMissingSpecies++;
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

      lines.add("BEGIN schema=4 meaning=installed-Pokemon-forms-and-world-spawn-routes");
      lines.add(
         "SUMMARY species="
            + species.size()
            + " browserSpecies="
            + browserKeys.size()
            + " activeRoutes="
            + index.spawns().size()
            + " excludedRoutes="
            + index.excludedSpawnRouteCount()
            + " activeSpawnRules="
            + index.spawnRuleFileCount()
            + " inactiveSpawnRules="
            + index.inactiveSpawnRuleFileCount()
            + " unknownConditionRoutes="
            + unknownConditionRoutes
            + " routesMissingSpecies="
            + routesMissingSpecies
      );
      lines.add(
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
      lines.add(
         "FIELD-STATUS parsed=all listed route requirements; cautious=labels/dimensions/structures/blocks require a real location; unsupported means only unknown field names, not recognized fields."
      );
      lines.add(
         "CHANCE-MODEL route weights below are source data; the percentage shown in results is conditional on the chosen biome, conditions, rarity bucket and seasonings. It is not a guarantee that any Pokemon spawns."
      );
      lines.add(
         "BUCKET-ODDS tier0={common=86.20%,uncommon=10.28%,rare=2.51%,ultra-rare=1.01%} tier1={77.10%,15.01%,5.38%,2.51%} tier2={67.84%,18.73%,8.84%,4.59%} tier3={59.37%,21.31%,12.35%,6.97%} tier10={28.48%,24.08%,27.32%,20.13%} tier11={26.51%,23.83%,28.36%,21.30%} tier12={24.30%,23.56%,29.26%,22.35%} tier20={17.29%,21.62%,33.34%,27.76%} tier21={16.75%,21.42%,33.63%,28.20%} tier30={13.58%,20.09%,35.33%,31.00%}"
      );

      for (String excluded : index.excludedSpawnRoutes()) {
         lines.add("EXCLUDED " + clean(excluded));
      }

      for (SpeciesInfo info : species) {
         List<SpawnEntry> entries = entriesByKey.getOrDefault(info.key(), List.of());
         List<DataIndex.FormSpawnOption> spawnFormOptions = index.spawnFormOptions(info.key());
         String buckets = entries.stream().map(entry -> entry.bucket).distinct().sorted().collect(Collectors.joining(","));
         String contexts = entries.stream().map(entry -> entry.context).distinct().sorted().collect(Collectors.joining(","));
         String sources = info.sources().isEmpty() ? "unknown" : String.join(",", info.sources());
         lines.add(
            "SPECIES key="
               + info.key()
               + " dex="
               + dex(info.nationalPokedexNumber())
               + " name="
               + clean(info.displayName())
               + " resource="
               + clean(info.resourceId())
               + " browser="
               + browserKeys.contains(info.key())
               + " routes="
               + entries.size()
               + " declaredForms="
               + info.forms().size()
               + " selectableForms="
               + formOptions(spawnFormOptions)
               + " types="
               + clean(info.primaryType())
               + "/"
               + clean(info.secondaryType())
               + " eggGroups="
               + clean(info.eggGroups())
               + " evYield="
               + clean(info.evYield())
               + " contexts="
               + clean(contexts)
               + " buckets="
               + clean(buckets)
               + " sources="
               + clean(sources)
         );

         for (SpeciesInfo.FormInfo formInfo : info.forms()) {
            lines.add(
               "FORM species="
                  + info.key()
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
         lines.add(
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

      lines.add("END species=" + species.size() + " activeRoutes=" + index.spawns().size());
      SessionDiagnostics.auditLines(lines);
   }

   private static String formOptions(List<DataIndex.FormSpawnOption> options) {
      return options.stream().map(item -> clean(item.key()) + ":" + clean(item.label())).collect(Collectors.joining(",", "[", "]"));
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

      List<String> fields = new ArrayList<>();

      for (Field field : SpawnCondition.class.getFields()) {
         if (!Modifier.isStatic(field.getModifiers())) {
            try {
               Object value = field.get(condition);
               if (value != null && !(value instanceof Collection collection && collection.isEmpty())) {
                  fields.add(field.getName() + "=" + clean(value));
               }
            } catch (IllegalAccessException error) {
               fields.add(field.getName() + "=<unreadable>");
            }
         }
      }

      fields.sort(String.CASE_INSENSITIVE_ORDER);
      return fields.stream().collect(Collectors.joining(",", "{", "}"));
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
