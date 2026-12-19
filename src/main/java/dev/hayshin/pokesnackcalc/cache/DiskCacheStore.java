package dev.hayshin.pokesnackcalc.cache;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.hayshin.pokesnackcalc.calc.BestBaitOptimizer;
import dev.hayshin.pokesnackcalc.calc.BestPokeSnackOptimizer;
import dev.hayshin.pokesnackcalc.calc.BiomeCatalog;
import dev.hayshin.pokesnackcalc.client.PokemonIconFactory;
import dev.hayshin.pokesnackcalc.client.PokemonModelIcons;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SeasoningCatalog;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

public final class DiskCacheStore {
   private static final int SCHEMA = 6;
   private static final String CACHE_VERSION = "1.0.4";
   private static final Object IO_LOCK = new Object();
   private static final String METADATA = "metadata.json";
   private static final String SPECIES = "species.json";
   private static final String SPAWNS = "spawns.json";
   private static final String WARNINGS = "warnings.txt";
   private static final String README = "README.txt";
   private static final Gson GSON = new Gson();
   private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();
   /** The one process-wide index, shared by every world and server. Guarded by {@code DataIndex.class}. */
   private static volatile DataIndex current;

   private DiskCacheStore() {
   }

   public static Path cacheDirectory() {
      return gameDir().resolve("config").resolve("pokesnack_calculator").resolve("cache");
   }

   public static DataIndex currentIndex() {
      synchronized (DataIndex.class) {
         if (current != null) {
            SessionDiagnostics.indexReused(current);
            return current;
         }

         long startNanos = System.nanoTime();
         DataIndex index = tryLoad();
         String source = "disk";
         if (index == null) {
            source = "source-scan";
            index = DataIndex.load();
            save(index);
         }

         current = index;
         SessionDiagnostics.indexReady(source, index, System.nanoTime() - startNanos);
         return index;
      }
   }

   public static void reloadIndex() {
      synchronized (DataIndex.class) {
         long startNanos = System.nanoTime();
         DataIndex index = DataIndex.load();
         current = index;
         save(index);
         BiomeCatalog.clearCache();
         BestPokeSnackOptimizer.clearCache();
         BestPokeSnackOptimizer.clearPreparedIndex();
         BestBaitOptimizer.clearCache();
         BestBaitOptimizer.clearPreparedIndex();
         // Ingredients and the snack config come from data and config files too; rescan them on reload.
         SeasoningCatalog.invalidate();
         SnackConfig.install(null);
         PokemonModelIcons.invalidate();
         PokemonIconFactory.clearCache();
         SessionDiagnostics.reload(index, System.nanoTime() - startNanos);
      }
   }

   public static void ensureDiskCache() {
      DataIndex.get();
   }

   public static DataIndex tryLoad() {
      synchronized (IO_LOCK) {
         if (!isCacheUsable()) {
            return null;
         }

         DataIndex index;
         try {
            index = readIndex();
         } catch (Throwable error) {
            SessionDiagnostics.error("disk-cache-load", error);
            writeDiagnostic("cache-load-error.txt", error.toString());
            return null;
         }

         return index;
      }
   }

   public static void save(DataIndex index) {
      if (index != null) {
         long startNanos = System.nanoTime();
         synchronized (IO_LOCK) {
            try {
               Path cacheDirectory = cacheDirectory();
               Files.createDirectories(cacheDirectory);
               Map<String, Object> speciesDocument = speciesDocument(index);
               Map<String, Object> spawnsDocument = spawnsDocument(index);
               Map<String, Object> metadata = new LinkedHashMap<>();
               metadata.put("schema", SCHEMA);
               metadata.put("pokesnackCalculatorVersion", CACHE_VERSION);
               metadata.put("createdUtc", Instant.now().toString());
               metadata.put("sourceFingerprint", sourceFingerprint());
               metadata.put("speciesCount", index.uniqueSpecies().size());
               metadata.put("spawnEntryCount", index.spawns().size());
               metadata.put("spawnRuleFileCount", index.spawnRuleFileCount());
               metadata.put("scope", "global client cache shared by all worlds and servers");
               atomicWrite(cacheDirectory.resolve("species.json"), prettyJson(speciesDocument));
               atomicWrite(cacheDirectory.resolve("spawns.json"), prettyJson(spawnsDocument));
               atomicWrite(cacheDirectory.resolve("metadata.json"), prettyJson(metadata));
               atomicWrite(cacheDirectory.resolve("warnings.txt"), String.join(System.lineSeparator(), index.warnings()) + System.lineSeparator());
               atomicWrite(cacheDirectory.resolve("README.txt"), readmeText());
               Files.deleteIfExists(cacheDirectory.resolve("cache-load-error.txt"));
               SessionDiagnostics.diskCacheSaved(index, System.nanoTime() - startNanos);
            } catch (Throwable error) {
               SessionDiagnostics.error("disk-cache-save", error);
               writeDiagnostic("cache-save-error.txt", error.toString());
            }
         }
      }
   }

   public static void releaseRuntimeCaches() {
      SessionDiagnostics.uiClose();
      BiomeCatalog.clearCache();
      BestPokeSnackOptimizer.clearCache();
      BestBaitOptimizer.clearCache();
      SessionDiagnostics.afterEphemeralClear();
   }

   public static void saveCurrentIndex() {
      try {
         save(DataIndex.get());
      } catch (Throwable error) {
      }
   }

   private static boolean isCacheUsable() {
      try {
         Path cacheDirectory = cacheDirectory();
         Path path = cacheDirectory.resolve("metadata.json");
         if (Files.isRegularFile(path) && Files.isRegularFile(cacheDirectory.resolve("species.json")) && Files.isRegularFile(cacheDirectory.resolve("spawns.json"))) {
            if (!(parseJson(Files.readString(path, StandardCharsets.UTF_8)) instanceof Map<?, ?> map)) {
               return false;
            } else {
               if (intValue(map.get("schema"), -1) != SCHEMA) {
                  return false;
               }

               String stringValue = stringValue(map.get("sourceFingerprint"));
               return !stringValue.isBlank() && stringValue.equals(sourceFingerprint());
            }
         } else {
            return false;
         }
      } catch (Throwable error) {
         return false;
      }
   }

   private static DataIndex readIndex() throws Exception {
      Path cacheDirectory = cacheDirectory();
      Map<?, ?> speciesJson = parseJson(Files.readString(cacheDirectory.resolve("species.json"), StandardCharsets.UTF_8));
      Map<?, ?> spawnsJson = parseJson(Files.readString(cacheDirectory.resolve("spawns.json"), StandardCharsets.UTF_8));
      Map<?, ?> metadataJson = parseJson(Files.readString(cacheDirectory.resolve("metadata.json"), StandardCharsets.UTF_8));
      if (speciesJson != null && spawnsJson != null) {
         Map<String, SpeciesInfo> speciesByKey = new LinkedHashMap<>();
         List<SpawnEntry> spawns = new ArrayList<>();
         List<String> warnings = new ArrayList<>();
         if (!(speciesJson.get("species") instanceof List<?> speciesArray)) {
            throw new IOException("species.json has no species array");
         } else {
            for (Object speciesElement : speciesArray) {
               if (speciesElement instanceof Map<?, ?> speciesObject) {
                  String key = stringValue(speciesObject.get("key"));
                  if (!key.isBlank()) {
                     SpeciesInfo species = new SpeciesInfo(key, stringValue(speciesObject.get("displayName")));
                     species.setNationalPokedexNumber(intValue(speciesObject.get("nationalPokedexNumber"), Integer.MAX_VALUE));
                     species.setResourceId(nullableString(speciesObject.get("resourceId")));
                     species.setPrimaryType(nullableString(speciesObject.get("primaryType")));
                     species.setSecondaryType(nullableString(speciesObject.get("secondaryType")));
                     species.setEggGroups(stringList(speciesObject.get("eggGroups")));
                     species.setEvYield(intMap(speciesObject.get("evYield")));
                     species.setBaseAspects(stringList(speciesObject.get("baseAspects")));
                     species.setHitbox(doubleValue(speciesObject.get("hitboxWidth"), 1.0), doubleValue(speciesObject.get("hitboxHeight"), 1.0));
                     species.setBaseScale(doubleValue(speciesObject.get("baseScale"), 1.0));
                     if (speciesObject.get("forms") instanceof List<?> forms) {
                        for (Object formElement : forms) {
                           if (formElement instanceof Map<?, ?> formObject) {
                              species.addForm(
                                 new SpeciesInfo.FormInfo(
                                    stringValue(formObject.get("name")),
                                    stringList(formObject.get("aspects")),
                                    nullableString(formObject.get("primaryType")),
                                    nullableString(formObject.get("secondaryType")),
                                    stringList(formObject.get("eggGroups")),
                                    intMap(formObject.get("evYield"))
                                 )
                              );
                           }
                        }
                     }

                     speciesByKey.put(key, species);

                     for (String alias : stringList(speciesObject.get("aliases"))) {
                        if (!alias.isBlank()) {
                           speciesByKey.put(alias, species);
                        }
                     }
                  }
               }
            }

            if (!(spawnsJson.get("spawns") instanceof List<?> spawnArray)) {
               throw new IOException("spawns.json has no spawns array");
            } else {
               for (Object spawnElement : spawnArray) {
                  if (spawnElement instanceof Map<?, ?> spawnObject) {
                     List<SpawnEntry.WeightMultiplier> multipliers = new ArrayList<>();
                     if (spawnObject.get("weightMultipliers") instanceof List<?> multiplierArray) {
                        for (Object multiplierElement : multiplierArray) {
                           if (multiplierElement instanceof Map<?, ?> multiplierObject) {
                              multipliers.add(
                                 new SpawnEntry.WeightMultiplier(
                                    doubleValue(multiplierObject.get("multiplier"), 1.0),
                                    conditionsFrom(multiplierObject.get("conditions")),
                                    conditionsFrom(multiplierObject.get("antiConditions"))
                                 )
                              );
                           }
                        }
                     }

                     spawns.add(
                        new SpawnEntry(
                           stringValue(spawnObject.get("id")),
                           stringValue(spawnObject.get("pokemon")),
                           stringValue(spawnObject.get("speciesKey")),
                           nullableString(spawnObject.get("context")),
                           stringValue(spawnObject.get("bucket")),
                           doubleValue(spawnObject.get("weight"), 1.0),
                           conditionsFrom(spawnObject.get("conditions")),
                           conditionsFrom(spawnObject.get("antiConditions")),
                           multipliers,
                           "unknown",
                           nullableString(spawnObject.get("splitGroup"))
                        )
                     );
                  }
               }

               Path warningsPath = cacheDirectory.resolve("warnings.txt");
               if (Files.isRegularFile(warningsPath)) {
                  for (String warning : Files.readAllLines(warningsPath, StandardCharsets.UTF_8)) {
                     if (!warning.isBlank()) {
                        warnings.add(warning);
                     }
                  }
               }

               int spawnRuleFileCount = metadataJson == null ? 0 : intValue(metadataJson.get("spawnRuleFileCount"), 0);
               return DataIndex.restored(speciesByKey, spawns, warnings, spawnRuleFileCount);
            }
         }
      } else {
         throw new IOException("Cache JSON root is not an object");
      }
   }

   private static Map<String, Object> speciesDocument(DataIndex index) {
      IdentityHashMap<SpeciesInfo, List<String>> aliasesBySpecies = new IdentityHashMap<>();

      for (Entry<String, SpeciesInfo> entry : index.species().entrySet()) {
         aliasesBySpecies.computeIfAbsent(entry.getValue(), item -> new ArrayList<>()).add(entry.getKey());
      }

      List<Object> speciesArray = new ArrayList<>();

      for (SpeciesInfo species : index.uniqueSpecies()) {
         Map<String, Object> speciesObject = new LinkedHashMap<>();
         speciesObject.put("key", species.key());
         speciesObject.put("displayName", species.displayName());
         speciesObject.put("nationalPokedexNumber", species.nationalPokedexNumber());
         speciesObject.put("resourceId", species.resourceId());
         speciesObject.put("primaryType", species.primaryType());
         speciesObject.put("secondaryType", species.secondaryType());
         speciesObject.put("eggGroups", species.eggGroups());
         speciesObject.put("evYield", species.evYield());
         speciesObject.put("baseAspects", species.baseAspects());
         speciesObject.put("hitboxWidth", species.hitboxWidth());
         speciesObject.put("hitboxHeight", species.hitboxHeight());
         speciesObject.put("baseScale", species.baseScale());
         ArrayList<String> aliases = new ArrayList<>(aliasesBySpecies.getOrDefault(species, List.of()));
         aliases.remove(species.key());
         aliases.sort(String.CASE_INSENSITIVE_ORDER);
         speciesObject.put("aliases", aliases);
         List<Object> formArray = new ArrayList<>();

         for (SpeciesInfo.FormInfo formInfo : species.forms()) {
            Map<String, Object> formObject = new LinkedHashMap<>();
            formObject.put("name", formInfo.name());
            formObject.put("aspects", formInfo.aspects());
            formObject.put("primaryType", formInfo.primaryType());
            formObject.put("secondaryType", formInfo.secondaryType());
            formObject.put("eggGroups", formInfo.eggGroups());
            formObject.put("evYield", formInfo.evYield());
            formArray.add(formObject);
         }

         speciesObject.put("forms", formArray);
         speciesArray.add(speciesObject);
      }

      Map<String, Object> document = new LinkedHashMap<>();
      document.put("description", "Global PokeSnack Calculator species/form cache. Shared by every world/server.");
      document.put("species", speciesArray);
      return document;
   }

   private static Map<String, Object> spawnsDocument(DataIndex index) {
      List<Object> spawnArray = new ArrayList<>(index.spawns().size());

      for (SpawnEntry entry : index.spawns()) {
         Map<String, Object> spawnObject = new LinkedHashMap<>();
         spawnObject.put("id", entry.id);
         spawnObject.put("pokemon", entry.pokemonExpression);
         spawnObject.put("speciesKey", entry.speciesKey);
         spawnObject.put("context", entry.context);
         spawnObject.put("bucket", entry.bucket);
         spawnObject.put("weight", entry.weight);
         if (entry.splitGroup != null) {
            spawnObject.put("splitGroup", entry.splitGroup);
         }

         spawnObject.put("conditions", conditionListDocument(entry.conditions));
         spawnObject.put("antiConditions", conditionListDocument(entry.antiConditions));
         List<Object> multiplierArray = new ArrayList<>();

         for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
            Map<String, Object> multiplierObject = new LinkedHashMap<>();
            multiplierObject.put("multiplier", multiplier.multiplier());
            multiplierObject.put("conditions", conditionListDocument(multiplier.conditions()));
            multiplierObject.put("antiConditions", conditionListDocument(multiplier.antiConditions()));
            multiplierArray.add(multiplierObject);
         }

         spawnObject.put("weightMultipliers", multiplierArray);
         spawnArray.add(spawnObject);
      }

      Map<String, Object> document = new LinkedHashMap<>();
      document.put("description", "Global PokeSnack Calculator world-spawn cache. Shared by every world/server.");
      document.put("spawns", spawnArray);
      return document;
   }

   private static List<Object> conditionListDocument(List<SpawnCondition> conditions) {
      List<Object> documents = new ArrayList<>();

      for (SpawnCondition condition : conditions) {
         documents.add(conditionDocument(condition));
      }

      return documents;
   }

   /** The condition's source JSON, so every field it was read with survives the cache. */
   private static Map<?, ?> conditionDocument(SpawnCondition condition) {
      return parseJson(condition.json().toString());
   }

   private static List<SpawnCondition> conditionsFrom(Object value) {
      if (!(value instanceof List<?> array)) {
         return List.of();
      } else {
         List<SpawnCondition> conditions = new ArrayList<>();

         for (Object element : array) {
            if (element instanceof Map<?, ?> source) {
               LinkedHashMap<String, Object> fields = new LinkedHashMap<>();

               for (Entry<?, ?> entry : source.entrySet()) {
                  String key = String.valueOf(entry.getKey());
                  if (!key.startsWith("_")) {
                     fields.put(key, entry.getValue());
                  }
               }

               Object unknownKeys = source.get("_unknownKeys");
               if (unknownKeys instanceof Iterable<?> unknownKeyList) {
                  for (Object unknownKey : unknownKeyList) {
                     if (unknownKey != null) {
                        fields.put(String.valueOf(unknownKey), Boolean.TRUE);
                     }
                  }
               }

               // Round-trip through text so numbers parse as they do from data files.
               SpawnCondition condition = SpawnCondition.from(GSON.fromJson(GSON.toJson(fields), JsonObject.class));
               if (condition != null) {
                  conditions.add(condition);
               }
            }
         }

         return List.copyOf(conditions);
      }
   }

   static Path gameDirectoryForDiagnostics() {
      return gameDir();
   }

   private static Path gameDir() {
      return FabricLoader.getInstance().getGameDir();
   }

   private static String sourceFingerprint() {
      try {
         MessageDigest digest = MessageDigest.getInstance("SHA-256");
         List<String> parts = new ArrayList<>();
         parts.add("schema=" + SCHEMA);
         parts.addAll(installedModFingerprints());
         Path gameDir = gameDir();
         addContentFingerprint(parts, gameDir, gameDir.resolve("options.txt"));
         addContentFingerprint(parts, gameDir, gameDir.resolve("config").resolve("global_packs.toml"));
         addTreeFingerprint(parts, gameDir, gameDir.resolve("resourcepacks"));
         addTreeFingerprint(parts, gameDir, gameDir.resolve("datapacks"));
         addTreeFingerprint(parts, gameDir, gameDir.resolve("global_packs"));
         Collections.sort(parts);

         for (String part : parts) {
            digest.update(part.getBytes(StandardCharsets.UTF_8));
            digest.update((byte)10);
         }

         return HexFormat.of().formatHex(digest.digest());
      } catch (Throwable error) {
         return "fallback-" + CACHE_VERSION + "-schema-" + SCHEMA;
      }
   }

   private static List<String> installedModFingerprints() {
      List<String> fingerprints = new ArrayList<>();

      for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
         fingerprints.add("mod:" + mod.getMetadata().getId() + "=" + mod.getMetadata().getVersion());
      }

      return fingerprints;
   }

   private static void addFileFingerprint(List<String> parts, Path root, Path file) {
      try {
         if (!Files.exists(file)) {
            return;
         }

         parts.add("file:" + safeRelative(root, file) + ":" + Files.size(file) + ":" + Files.getLastModifiedTime(file).toMillis());
      } catch (Throwable error) {
      }
   }

   private static void addContentFingerprint(List<String> parts, Path root, Path file) {
      try {
         if (!Files.isRegularFile(file)) {
            return;
         }

         MessageDigest digest = MessageDigest.getInstance("SHA-256");

         try (InputStream input = Files.newInputStream(file)) {
            byte[] buffer = new byte[8192];

            int read;
            while ((read = input.read(buffer)) >= 0) {
               if (read > 0) {
                  digest.update(buffer, 0, read);
               }
            }
         }

         parts.add("content:" + safeRelative(root, file) + ":" + HexFormat.of().formatHex(digest.digest()));
      } catch (Throwable error) {
      }
   }

   private static void addTreeFingerprint(List<String> parts, Path root, Path directory) {
      if (Files.isDirectory(directory)) {
         try (Stream<Path> walk = Files.walk(directory, 10)) {
            for (Path file : walk.filter(item -> Files.isRegularFile(item)).toList()) {
               String fileName = file.getFileName().toString().toLowerCase(Locale.ROOT);
               if (fileName.endsWith(".json") || fileName.endsWith(".zip") || fileName.endsWith(".toml") || fileName.equals("pack.mcmeta")) {
                  addFileFingerprint(parts, root, file);
               }
            }
         } catch (Throwable error) {
         }
      }
   }

   private static String safeRelative(Path root, Path file) {
      try {
         return root.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
      } catch (Throwable error) {
         return file.toString().replace('\\', '/');
      }
   }

   private static String readmeText() {
      return "PokeSnack Calculator global disk cache\n=============================\n\nThis is ONE cache shared by every singleplayer world and every server.\nPokeSnack Calculator does not create per-world or per-server copies.\n\nFiles:\n  metadata.json  - cache version, source fingerprint and counts\n  species.json   - all cached Pokémon, forms, typings, EV yields and aliases\n  spawns.json    - all cached world spawn entries and parsed conditions\n  warnings.txt   - data-scan warnings/notes\n\nPokeSnack Calculator overwrites these same files when the source data changes or\nwhen you press Reload data. It does not keep old generations/history.\n\nHybrid RAM behavior:\n  These files remain the persistent/source-of-truth cache. At Minecraft\n  startup PokeSnack Calculator parses them once into ONE process-wide DataIndex and\n  reuses that same object across every world/server and every GUI open.\n  This is faster than reparsing species.json/spawns.json on every open.\n\n  Temporary optimizer/biome result caches are cleared whenever the main\n  PokeSnack Calculator screen closes. Sprite/icon lookups and the one DataIndex stay\n  resident for fast reopen, are bounded by the installed Pokemon/resources,\n  and are replaced (not duplicated) by Reload data.\n\nTemporary diagnostics:\n  config/pokesnack_calculator/diagnostics/session.log records timings, cache entry\n  counts and JVM memory snapshots. It is overwritten each Minecraft launch\n  and capped at 4 MiB.\n";
   }

   private static String prettyJson(Object value) {
      return PRETTY_GSON.toJson(value);
   }

   /** Parses a JSON object into plain maps, lists, strings, doubles and booleans; null for anything else. */
   private static Map<?, ?> parseJson(String json) {
      return GSON.fromJson(json, Map.class);
   }

   private static void atomicWrite(Path path, String text) throws IOException {
      Files.createDirectories(path.getParent());
      Path sibling = path.resolveSibling(path.getFileName().toString() + ".tmp");
      Files.writeString(
         sibling, text == null ? "" : text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE
      );

      try {
         Files.move(sibling, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException error) {
         Files.move(sibling, path, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private static void writeDiagnostic(String fileName, String message) {
      try {
         atomicWrite(cacheDirectory().resolve(fileName), message + System.lineSeparator());
      } catch (Throwable error) {
      }
   }

   private static String stringValue(Object value) {
      return value == null ? "" : String.valueOf(value);
   }

   private static String nullableString(Object value) {
      String text = stringValue(value);
      return !text.isBlank() && !"null".equalsIgnoreCase(text) ? text : null;
   }

   private static int intValue(Object value, int fallback) {
      if (value instanceof Number number) {
         return number.intValue();
      } else {
         try {
            return Integer.parseInt(stringValue(value));
         } catch (Exception error) {
            return fallback;
         }
      }
   }

   private static double doubleValue(Object value, double fallback) {
      if (value instanceof Number number) {
         return number.doubleValue();
      } else {
         try {
            return Double.parseDouble(stringValue(value));
         } catch (Exception error) {
            return fallback;
         }
      }
   }

   private static List<String> stringList(Object value) {
      if (value instanceof String text) {
         return text.isBlank() ? List.of() : List.of(text);
      } else if (value instanceof Iterable<?> values) {
         List<String> texts = new ArrayList<>();

         for (Object element : values) {
            if (element != null) {
               texts.add(String.valueOf(element));
            }
         }

         return List.copyOf(texts);
      } else {
         return List.of();
      }
   }

   private static Map<String, Integer> intMap(Object value) {
      if (!(value instanceof Map<?, ?> source)) {
         return Map.of();
      } else {
         Map<String, Integer> result = new LinkedHashMap<>();

         for (Entry<?, ?> entry : source.entrySet()) {
            result.put(String.valueOf(entry.getKey()), intValue(entry.getValue(), 0));
         }

         return result;
      }
   }
}
