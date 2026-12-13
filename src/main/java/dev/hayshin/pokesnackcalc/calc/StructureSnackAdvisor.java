package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class StructureSnackAdvisor {
   private StructureSnackAdvisor() {
   }

   public static List<Seasoning> recommend(SpeciesInfo species, List<SpawnEntry> entries, boolean flag, boolean value, boolean flag2) {
      if (species != null && entries != null && !entries.isEmpty()) {
         SpeciesInfo.ResolvedTraits forSpawnString = species.resolveForSpawnString(((SpawnEntry)entries.get(0)).pokemonExpression);
         List<Seasoning> seasonings = new ArrayList<>(3);
         Seasoning primaryTypeMatch = primaryTypeMatch(forSpawnString);
         if (primaryTypeMatch == null) {
            primaryTypeMatch = firstMatching(forSpawnString, Seasoning.Kind.EGG_GROUP);
         }

         if (primaryTypeMatch == null) {
            primaryTypeMatch = bestEvMatch(forSpawnString);
         }

         if (flag2) {
            add(seasonings, primaryTypeMatch);
            if (!value) {
               add(seasonings, Seasoning.ENCHANTED_GOLDEN_APPLE);
            }

            add(seasonings, Seasoning.STARF);
            if (seasonings.size() < 3) {
               add(seasonings, Seasoning.GOLDEN_APPLE);
            }
         } else {
            if (flag) {
               add(seasonings, Seasoning.APPLE);
            }

            add(seasonings, bestEvMatch(forSpawnString));
            add(seasonings, primaryTypeMatch);
            add(seasonings, firstMatching(forSpawnString, Seasoning.Kind.EGG_GROUP));
         }

         if (flag && seasonings.stream().noneMatch(Seasoning::reducesBiteTime)) {
            if (seasonings.size() == 3) {
               seasonings.remove(seasonings.size() - 1);
            }

            add(seasonings, Seasoning.APPLE);
         }

         if (seasonings.stream().noneMatch(seasoning -> seasoning.matches(forSpawnString))) {
            if (seasonings.size() == 3) {
               seasonings.remove(seasonings.size() - 1);
            }

            add(seasonings, primaryTypeMatch);
         }

         if (seasonings.size() < 3) {
            boolean value2 = entries.stream().map(entry -> BucketOdds.normalizeBucket(entry.bucket)).anyMatch(text -> !"common".equals(text));
            add(seasonings, value2 ? (value ? Seasoning.GOLDEN_APPLE : Seasoning.ENCHANTED_GOLDEN_APPLE) : Seasoning.APPLE);
         }

         add(seasonings, Seasoning.STARF);
         add(seasonings, Seasoning.HOPO);
         seasonings.sort(Comparator.comparingInt(StructureSnackAdvisor::sortRank).thenComparing(Enum::name));
         return List.copyOf(seasonings);
      } else {
         return List.of();
      }
   }

   private static void add(List<Seasoning> seasonings, Seasoning seasoning) {
      if (seasoning != null && seasoning != Seasoning.NONE && seasonings.size() < 3 && !seasonings.contains(seasoning)) {
         seasonings.add(seasoning);
      }
   }

   private static Seasoning primaryTypeMatch(SpeciesInfo.ResolvedTraits traits) {
      if (traits == null) {
         return null;
      }

      String primaryType = traits.primaryType();

      for (Seasoning seasoning : Seasoning.values()) {
         if (seasoning.kind == Seasoning.Kind.TYPE && seasoning.targets.contains(primaryType)) {
            return seasoning;
         }
      }

      return firstMatching(traits, Seasoning.Kind.TYPE);
   }

   private static Seasoning firstMatching(SpeciesInfo.ResolvedTraits traits, Seasoning.Kind kind) {
      for (Seasoning seasoning : Seasoning.values()) {
         if (seasoning.kind == kind && seasoning.matches(traits)) {
            return seasoning;
         }
      }

      return null;
   }

   private static Seasoning bestEvMatch(SpeciesInfo.ResolvedTraits traits) {
      Seasoning seasoning = null;
      int number = 0;

      for (Seasoning value : Seasoning.values()) {
         if (value.kind == Seasoning.Kind.EV_FILTER && value.matches(traits)) {
            int evYieldFor = traits.evYieldFor(value.evStat);
            if (evYieldFor > number) {
               seasoning = value;
               number = evYieldFor;
            }
         }
      }

      return seasoning;
   }

   private static int sortRank(Seasoning seasoning) {
      return switch (seasoning.kind) {
         case EV_FILTER -> 0;
         case TYPE -> 1;
         case EGG_GROUP -> 2;
         case RARITY -> 3;
         case SHINY -> 4;
         case BITE_TIME -> 5;
         case NONE -> 7;
         default -> 6;
      };
   }
}
