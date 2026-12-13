package dev.hayshin.pokesnackcalc.cache;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;

public final class DataAuditSourceStore {
   private static final String FILE = "audit-sources.tsv";

   private DataAuditSourceStore() {
   }

   public static void save(DataIndex index) {
      if (index != null) {
         try {
            ArrayList arrayList = new ArrayList();
            arrayList.add("V\t1");
            arrayList.add("C\t" + index.inactiveSpawnRuleFileCount() + "\t" + index.excludedSpawnRouteCount());

            for (String text : index.excludedSpawnRoutes()) {
               arrayList.add("X\t" + encode(text));
            }

            for (SpeciesInfo species : index.uniqueSpecies()) {
               for (String text : species.sources()) {
                  arrayList.add("S\t" + encode(species.key()) + "\t" + encode(text));
               }
            }

            for (SpawnEntry entry : index.spawns()) {
               arrayList.add("R\t" + encode(signature(entry)) + "\t" + encode(entry.source));
            }

            Path path = DiskCacheStore.cacheDirectory().resolve("audit-sources.tsv");
            Files.createDirectories(path.getParent());
            Path sibling = path.resolveSibling("audit-sources.tsv.tmp");
            Files.write(sibling, arrayList, StandardCharsets.UTF_8);
            Files.move(sibling, path, StandardCopyOption.REPLACE_EXISTING);
         } catch (Throwable error) {
            SessionDiagnostics.error("audit-source-save", error);
         }
      }
   }

   public static void restore(DataIndex index) {
      if (index != null) {
         Path path = DiskCacheStore.cacheDirectory().resolve("audit-sources.tsv");
         if (Files.isRegularFile(path)) {
            try {
               LinkedHashMap map = new LinkedHashMap();
               ArrayList arrayList = new ArrayList();
               int number = 0;
               int value = 0;

               for (String text : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                  String[] parts = text.split("\\t", -1);
                  if (parts.length != 0) {
                     switch (parts[0]) {
                        case "C":
                           if (parts.length >= 3) {
                              number = integer(parts[1]);
                              value = integer(parts[2]);
                           }
                           break;
                        case "X":
                           if (parts.length >= 2) {
                              arrayList.add(decode(parts[1]));
                           }
                           break;
                        case "S":
                           if (parts.length >= 3) {
                              SpeciesInfo species = index.findSpecies(decode(parts[1]));
                              if (species != null) {
                                 species.addSource(decode(parts[2]));
                              }
                           }
                           break;
                        case "R":
                           if (parts.length >= 3) {
                              map.put(decode(parts[1]), decode(parts[2]));
                           }
                     }
                  }
               }

               for (SpawnEntry entry : index.spawns()) {
                  entry.setSource((String)map.get(signature(entry)));
               }

               index.restoreAuditCounts(number, value, arrayList);
            } catch (Throwable error) {
               SessionDiagnostics.error("audit-source-load", error);
            }
         }
      }
   }

   private static String signature(SpawnEntry entry) {
      return entry.speciesKey + "|" + entry.id + "|" + entry.pokemonExpression + "|" + entry.context + "|" + entry.bucket + "|" + entry.weight;
   }

   private static String encode(String text) {
      return Base64.getUrlEncoder().withoutPadding().encodeToString((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
   }

   private static String decode(String text) {
      return new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8);
   }

   private static int integer(String text) {
      try {
         return Integer.parseInt(text);
      } catch (NumberFormatException error) {
         return 0;
      }
   }
}
