package dev.hayshin.pokesnackcalc.cache;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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

public final class DiskCacheStore {
   private static final int SCHEMA = 4;
   private static final String CACHE_VERSION = "1.0.4";
   private static final Object IO_LOCK = new Object();
   private static final String METADATA = "metadata.json";
   private static final String SPECIES = "species.json";
   private static final String SPAWNS = "spawns.json";
   private static final String WARNINGS = "warnings.txt";
   private static final String README = "README.txt";

   private DiskCacheStore() {
   }

   public static Path cacheDirectory() {
      return gameDir().resolve("config").resolve("pokesnack_calculator").resolve("cache");
   }

   public static DataIndex currentIndex() {
      Class<DataIndex> type = DataIndex.class;
      synchronized (DataIndex.class) {
         DataIndex reflectedInstance = reflectedInstance();
         if (reflectedInstance != null) {
            SessionDiagnostics.indexReused(reflectedInstance);
            return reflectedInstance;
         }

         long startNanos = System.nanoTime();
         DataIndex tryLoad = tryLoad();
         String text = "disk";
         if (tryLoad == null) {
            text = "source-scan";
            tryLoad = scanSources();
            save(tryLoad);
         }

         setReflectedInstance(tryLoad);
         SessionDiagnostics.indexReady(text, tryLoad, System.nanoTime() - startNanos);
         return tryLoad;
      }
   }

   public static void reloadIndex() {
      Class<DataIndex> type = DataIndex.class;
      synchronized (DataIndex.class) {
         long startNanos = System.nanoTime();
         DataIndex scanSources = scanSources();
         setReflectedInstance(scanSources);
         save(scanSources);
         invokeStaticNoArgs("dev.hayshin.pokesnackcalc.calc.BiomeCatalog", "clearCache");
         invokeStaticNoArgs("dev.hayshin.pokesnackcalc.calc.BestPokeSnackOptimizer", "clearCache");
         invokeStaticNoArgs("dev.hayshin.pokesnackcalc.calc.BestPokeSnackOptimizer", "clearPreparedIndex");
         // Ingredients and the snack config come from data and config files too; rescan them on reload.
         dev.hayshin.pokesnackcalc.data.SeasoningCatalog.invalidate();
         dev.hayshin.pokesnackcalc.data.SnackConfig.install(null);
         invokeStaticNoArgs("dev.hayshin.pokesnackcalc.client.MinimapSpriteResolver", "invalidate");
         clearStaticMap("dev.hayshin.pokesnackcalc.client.PokemonIconFactory", "CACHE");
         SessionDiagnostics.reload(scanSources, System.nanoTime() - startNanos);
      }
   }

   private static DataIndex scanSources() {
      try {
         Method method = DataIndex.class.getDeclaredMethod("load");
         method.setAccessible(true);
         if (method.invoke(null) instanceof DataIndex index) {
            return index;
         } else {
            throw new IllegalStateException("DataIndex.load() returned no index");
         }
      } catch (ReflectiveOperationException error) {
         throw new IllegalStateException("Could not scan PokeSnack Calculator source data", error);
      }
   }

   private static DataIndex reflectedInstance() {
      try {
         Field field = DataIndex.class.getDeclaredField("INSTANCE");
         field.setAccessible(true);
         Object value = field.get(null);
         DataIndex index;
         return value instanceof DataIndex ? (index = (DataIndex)value) : null;
      } catch (Throwable error) {
         return null;
      }
   }

   private static void setReflectedInstance(DataIndex index) {
      try {
         Field field = DataIndex.class.getDeclaredField("INSTANCE");
         field.setAccessible(true);
         field.set(null, index);
      } catch (Throwable error) {
         throw new IllegalStateException("Could not publish PokeSnack Calculator DataIndex", error);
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
               Map speciesDocument = speciesDocument(index);
               Map spawnsDocument = spawnsDocument(index);
               LinkedHashMap map = new LinkedHashMap();
               map.put("schema", SCHEMA);
               map.put("pokesnackCalculatorVersion", CACHE_VERSION);
               map.put("createdUtc", Instant.now().toString());
               map.put("sourceFingerprint", sourceFingerprint());
               map.put("speciesCount", index.uniqueSpecies().size());
               map.put("spawnEntryCount", index.spawns().size());
               map.put("spawnRuleFileCount", index.spawnRuleFileCount());
               map.put("scope", "global client cache shared by all worlds and servers");
               atomicWrite(cacheDirectory.resolve("species.json"), prettyJson(speciesDocument));
               atomicWrite(cacheDirectory.resolve("spawns.json"), prettyJson(spawnsDocument));
               atomicWrite(cacheDirectory.resolve("metadata.json"), prettyJson(map));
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
      invokeStaticNoArgs("dev.hayshin.pokesnackcalc.calc.BiomeCatalog", "clearCache");
      invokeStaticNoArgs("dev.hayshin.pokesnackcalc.calc.BestPokeSnackOptimizer", "clearCache");
      SessionDiagnostics.afterEphemeralClear();
   }

   public static void saveCurrentIndex() {
      try {
         save(DataIndex.get());
      } catch (Throwable error) {
      }
   }

   private static void releaseDataIndexOnly() {
      try {
         Field field = DataIndex.class.getDeclaredField("INSTANCE");
         field.setAccessible(true);
         field.set(null, null);
      } catch (Throwable error) {
      }
   }

   private static boolean isCacheUsable() {
      try {
         Path cacheDirectory = cacheDirectory();
         Path path = cacheDirectory.resolve("metadata.json");
         if (Files.isRegularFile(path) && Files.isRegularFile(cacheDirectory.resolve("species.json")) && Files.isRegularFile(cacheDirectory.resolve("spawns.json"))) {
            if (!(parseJson(Files.readString(path, StandardCharsets.UTF_8), Map.class) instanceof Map map)) {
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
      Object json = parseJson(Files.readString(cacheDirectory.resolve("species.json"), StandardCharsets.UTF_8), Map.class);
      Object value = parseJson(Files.readString(cacheDirectory.resolve("spawns.json"), StandardCharsets.UTF_8), Map.class);
      Object json2 = parseJson(Files.readString(cacheDirectory.resolve("metadata.json"), StandardCharsets.UTF_8), Map.class);
      if (json instanceof Map map && value instanceof Map map2) {
         DataIndex index = new DataIndex();
         Field field = DataIndex.class.getDeclaredField("species");
         Field field2 = DataIndex.class.getDeclaredField("spawns");
         Field value2 = DataIndex.class.getDeclaredField("warnings");
         Field field3 = DataIndex.class.getDeclaredField("spawnRuleFileCount");
         field.setAccessible(true);
         field2.setAccessible(true);
         value2.setAccessible(true);
         field3.setAccessible(true);
         Map map3 = (Map)field.get(index);
         List list = (List)field2.get(index);
         List list2 = (List)value2.get(index);
         if (!(map.get("species") instanceof List list3)) {
            throw new IOException("species.json has no species array");
         } else {
            for (Object value4 : list3) {
               if (value4 instanceof Map map4) {
                  String stringValue = stringValue(map4.get("key"));
                  if (!stringValue.isBlank()) {
                     SpeciesInfo species = new SpeciesInfo(stringValue, stringValue(map4.get("displayName")));
                     species.setNationalPokedexNumber(intValue(map4.get("nationalPokedexNumber"), Integer.MAX_VALUE));
                     species.setResourceId(nullableString(map4.get("resourceId")));
                     species.setPrimaryType(nullableString(map4.get("primaryType")));
                     species.setSecondaryType(nullableString(map4.get("secondaryType")));
                     species.setEggGroups(stringList(map4.get("eggGroups")));
                     species.setEvYield(intMap(map4.get("evYield")));
                     species.setBaseAspects(stringList(map4.get("baseAspects")));
                     Object value5 = map4.get("forms");
                     if (value5 instanceof List) {
                        for (Object value6 : (List)value5) {
                           if (value6 instanceof Map map5) {
                              species.addForm(
                                 new SpeciesInfo.FormInfo(
                                    stringValue(map5.get("name")),
                                    stringList(map5.get("aspects")),
                                    nullableString(map5.get("primaryType")),
                                    nullableString(map5.get("secondaryType")),
                                    stringList(map5.get("eggGroups")),
                                    intMap(map5.get("evYield"))
                                 )
                              );
                           }
                        }
                     }

                     map3.put(stringValue, species);

                     for (String text : stringList(map4.get("aliases"))) {
                        if (!text.isBlank()) {
                           map3.put(text, species);
                        }
                     }
                  }
               }
            }

            if (!(map2.get("spawns") instanceof List value3)) {
               throw new IOException("spawns.json has no spawns array");
            } else {
               for (Object value4 : value3) {
                  if (value4 instanceof Map map5) {
                     ArrayList arrayList = new ArrayList();
                     Object value5 = map5.get("weightMultipliers");
                     if (value5 instanceof List) {
                        for (Object value6 : (List)value5) {
                           if (value6 instanceof Map map6) {
                              arrayList.add(
                                 new SpawnEntry.WeightMultiplier(
                                    doubleValue(map6.get("multiplier"), 1.0),
                                    conditionsFrom(map6.get("conditions")),
                                    conditionsFrom(map6.get("antiConditions"))
                                 )
                              );
                           }
                        }
                     }

                     list.add(
                        new SpawnEntry(
                           stringValue(map5.get("id")),
                           stringValue(map5.get("pokemon")),
                           stringValue(map5.get("speciesKey")),
                           nullableString(map5.get("context")),
                           stringValue(map5.get("bucket")),
                           doubleValue(map5.get("weight"), 1.0),
                           conditionsFrom(map5.get("conditions")),
                           conditionsFrom(map5.get("antiConditions")),
                           arrayList
                        )
                     );
                  }
               }

               Path path = cacheDirectory.resolve("warnings.txt");
               if (Files.isRegularFile(path)) {
                  for (String text : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                     if (!text.isBlank()) {
                        list2.add(text);
                     }
                  }
               }

               if (json2 instanceof Map map4) {
                  field3.setInt(index, intValue(map4.get("spawnRuleFileCount"), 0));
               }

               return index;
            }
         }
      } else {
         throw new IOException("Cache JSON root is not an object");
      }
   }

   private static Map<String, Object> speciesDocument(DataIndex index) throws Exception {
      IdentityHashMap<SpeciesInfo, List<String>> identityHashMap = new IdentityHashMap<>();

      for (Entry<String, SpeciesInfo> entry : index.species().entrySet()) {
         identityHashMap.computeIfAbsent(entry.getValue(), item -> new ArrayList<>()).add(entry.getKey());
      }

      ArrayList arrayList = new ArrayList();

      for (SpeciesInfo species : index.uniqueSpecies()) {
         LinkedHashMap value = new LinkedHashMap();
         value.put("key", species.key());
         value.put("displayName", species.displayName());
         value.put("nationalPokedexNumber", species.nationalPokedexNumber());
         value.put("resourceId", species.resourceId());
         value.put("primaryType", species.primaryType());
         value.put("secondaryType", species.secondaryType());
         value.put("eggGroups", species.eggGroups());
         value.put("evYield", species.evYield());
         value.put("baseAspects", species.baseAspects());
         ArrayList<String> texts = new ArrayList<>(identityHashMap.getOrDefault(species, List.of()));
         texts.remove(species.key());
         texts.sort(String.CASE_INSENSITIVE_ORDER);
         value.put("aliases", texts);
         ArrayList arrayList2 = new ArrayList();

         for (SpeciesInfo.FormInfo formInfo : species.forms()) {
            LinkedHashMap map2 = new LinkedHashMap();
            map2.put("name", formInfo.name());
            map2.put("aspects", formInfo.aspects());
            map2.put("primaryType", privateField(formInfo, "primaryType"));
            map2.put("secondaryType", privateField(formInfo, "secondaryType"));
            map2.put("eggGroups", privateField(formInfo, "eggGroups"));
            map2.put("evYield", privateField(formInfo, "evYield"));
            arrayList2.add(map2);
         }

         value.put("forms", arrayList2);
         arrayList.add(value);
      }

      LinkedHashMap map = new LinkedHashMap();
      map.put("description", "Global PokeSnack Calculator species/form cache. Shared by every world/server.");
      map.put("species", arrayList);
      return map;
   }

   private static Map<String, Object> spawnsDocument(DataIndex index) {
      ArrayList arrayList = new ArrayList(index.spawns().size());

      for (SpawnEntry entry : index.spawns()) {
         LinkedHashMap value = new LinkedHashMap();
         value.put("id", entry.id);
         value.put("pokemon", entry.pokemonExpression);
         value.put("speciesKey", entry.speciesKey);
         value.put("context", entry.context);
         value.put("bucket", entry.bucket);
         value.put("weight", entry.weight);
         value.put("conditions", conditionListDocument(entry.conditions));
         value.put("antiConditions", conditionListDocument(entry.antiConditions));
         ArrayList arrayList2 = new ArrayList();

         for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
            LinkedHashMap map2 = new LinkedHashMap();
            map2.put("multiplier", multiplier.multiplier());
            map2.put("conditions", conditionListDocument(multiplier.conditions()));
            map2.put("antiConditions", conditionListDocument(multiplier.antiConditions()));
            arrayList2.add(map2);
         }

         value.put("weightMultipliers", arrayList2);
         arrayList.add(value);
      }

      LinkedHashMap map = new LinkedHashMap();
      map.put("description", "Global PokeSnack Calculator world-spawn cache. Shared by every world/server.");
      map.put("spawns", arrayList);
      return map;
   }

   private static List<Object> conditionListDocument(List<SpawnCondition> conditions) {
      ArrayList arrayList = new ArrayList();

      for (SpawnCondition condition : conditions) {
         arrayList.add(conditionDocument(condition));
      }

      return arrayList;
   }

   private static Map<String, Object> conditionDocument(SpawnCondition condition) {
      LinkedHashMap map = new LinkedHashMap();
      putIfNotEmpty(map, "dimensions", condition.dimensions);
      putIfNotEmpty(map, "biomes", condition.biomes);
      putIfNotEmpty(map, "structures", condition.structures);
      putIfNotNull(map, "moonPhase", condition.moonPhase);
      putIfNotNull(map, "canSeeSky", condition.canSeeSky);
      putIfNotNull(map, "minX", condition.minX);
      putIfNotNull(map, "minY", condition.minY);
      putIfNotNull(map, "minZ", condition.minZ);
      putIfNotNull(map, "maxX", condition.maxX);
      putIfNotNull(map, "maxY", condition.maxY);
      putIfNotNull(map, "maxZ", condition.maxZ);
      putIfNotNull(map, "minLight", condition.minLight);
      putIfNotNull(map, "maxLight", condition.maxLight);
      putIfNotNull(map, "minSkyLight", condition.minSkyLight);
      putIfNotNull(map, "maxSkyLight", condition.maxSkyLight);
      putIfNotNull(map, "timeRange", condition.timeRange);
      putIfNotNull(map, "isRaining", condition.isRaining);
      putIfNotNull(map, "isThundering", condition.isThundering);
      putIfNotNull(map, "isSlimeChunk", condition.isSlimeChunk);
      putIfNotEmpty(map, "labels", condition.labels);
      putIfNotNull(map, "labelMode", condition.labelMode);
      putIfNotNull(map, "minWidth", condition.minWidth);
      putIfNotNull(map, "maxWidth", condition.maxWidth);
      putIfNotNull(map, "minHeight", condition.minHeight);
      putIfNotNull(map, "maxHeight", condition.maxHeight);
      putIfNotEmpty(map, "neededNearbyBlocks", condition.neededNearbyBlocks);
      putIfNotEmpty(map, "neededBaseBlocks", condition.neededBaseBlocks);
      putIfNotNull(map, "minDepth", condition.minDepth);
      putIfNotNull(map, "maxDepth", condition.maxDepth);
      putIfNotNull(map, "fluidIsSource", condition.fluidIsSource);
      putIfNotEmpty(map, "fluid", condition.fluid);
      putIfNotNull(map, "minLureLevel", condition.minLureLevel);
      putIfNotNull(map, "maxLureLevel", condition.maxLureLevel);
      putIfNotEmpty(map, "bobber", condition.bobbers);
      putIfNotEmpty(map, "bait", condition.bait);
      putIfNotEmpty(map, "rodType", condition.rodTypes);
      if (!condition.unknownKeys.isEmpty()) {
         map.put("_unknownKeys", condition.unknownKeys);
      }

      return map;
   }

   private static List<SpawnCondition> conditionsFrom(Object value) throws Exception {
      if (!(value instanceof List list)) {
         return List.of();
      } else {
         ArrayList arrayList = new ArrayList();

         for (Object value2 : list) {
            if (value2 instanceof Map<?, ?> valueByValue) {
               LinkedHashMap<String, Object> valueByKey = new LinkedHashMap<>();

               for (Entry<?, ?> entry : valueByValue.entrySet()) {
                  String text = String.valueOf(entry.getKey());
                  if (!text.startsWith("_")) {
                     valueByKey.put(text, entry.getValue());
                  }
               }

               Object value3 = valueByValue.get("_unknownKeys");
               if (value3 instanceof Iterable<?> values) {
                  for (Object value4 : values) {
                     if (value4 != null) {
                        valueByKey.put(String.valueOf(value4), Boolean.TRUE);
                     }
                  }
               }

               Class type = Class.forName("com.google.gson.JsonObject");
               Object json = parseJson(compactJson(valueByKey), type);
               if (SpawnCondition.class.getMethod("from", type).invoke(null, json) instanceof SpawnCondition condition) {
                  arrayList.add(condition);
               }
            }
         }

         return List.copyOf(arrayList);
      }
   }

   private static Object privateField(Object value, String text) throws Exception {
      Field field = value.getClass().getDeclaredField(text);
      field.setAccessible(true);
      return field.get(value);
   }

   static Path gameDirectoryForDiagnostics() {
      return gameDir();
   }

   private static Path gameDir() {
      try {
         Class type = Class.forName("net.fabricmc.loader.api.FabricLoader");
         Object value = type.getMethod("getInstance").invoke(null);
         if (type.getMethod("getGameDir").invoke(value) instanceof Path path) {
            return path;
         }
      } catch (Throwable error) {
      }

      return Paths.get(".").toAbsolutePath().normalize();
   }

   private static String sourceFingerprint() {
      try {
         MessageDigest instance = MessageDigest.getInstance("SHA-256");
         List<String> texts = new ArrayList<>();
         texts.add("schema=" + SCHEMA);
         texts.addAll(installedModFingerprints());
         Path gameDir = gameDir();
         addContentFingerprint(texts, gameDir, gameDir.resolve("options.txt"));
         addContentFingerprint(texts, gameDir, gameDir.resolve("config").resolve("global_packs.toml"));
         addTreeFingerprint(texts, gameDir, gameDir.resolve("resourcepacks"));
         addTreeFingerprint(texts, gameDir, gameDir.resolve("datapacks"));
         addTreeFingerprint(texts, gameDir, gameDir.resolve("global_packs"));
         Collections.sort(texts);

         for (String text : texts) {
            instance.update(text.getBytes(StandardCharsets.UTF_8));
            instance.update((byte)10);
         }

         return HexFormat.of().formatHex(instance.digest());
      } catch (Throwable error) {
         return "fallback-" + CACHE_VERSION + "-schema-" + SCHEMA;
      }
   }

   private static List<String> installedModFingerprints() {
      ArrayList arrayList = new ArrayList();

      try {
         Class type = Class.forName("net.fabricmc.loader.api.FabricLoader");
         Object value = type.getMethod("getInstance").invoke(null);
         Object value2 = type.getMethod("getAllMods").invoke(value);
         if (value2 instanceof Iterable) {
            for (Object value3 : (Iterable)value2) {
               Object value4 = value3.getClass().getMethod("getMetadata").invoke(value3);
               String text = String.valueOf(value4.getClass().getMethod("getId").invoke(value4));
               Object value5 = value4.getClass().getMethod("getVersion").invoke(value4);
               arrayList.add("mod:" + text + "=" + value5);
            }
         }
      } catch (Throwable error) {
      }

      return arrayList;
   }

   private static void addFileFingerprint(List<String> texts, Path path, Path value) {
      try {
         if (!Files.exists(value)) {
            return;
         }

         texts.add("file:" + safeRelative(path, value) + ":" + Files.size(value) + ":" + Files.getLastModifiedTime(value).toMillis());
      } catch (Throwable error) {
      }
   }

   private static void addContentFingerprint(List<String> texts, Path path, Path value) {
      try {
         if (!Files.isRegularFile(value)) {
            return;
         }

         MessageDigest instance = MessageDigest.getInstance("SHA-256");

         try (InputStream newInputStream = Files.newInputStream(value)) {
            byte[] numbers = new byte[8192];

            int number;
            while ((number = newInputStream.read(numbers)) >= 0) {
               if (number > 0) {
                  instance.update(numbers, 0, number);
               }
            }
         }

         texts.add("content:" + safeRelative(path, value) + ":" + HexFormat.of().formatHex(instance.digest()));
      } catch (Throwable error) {
      }
   }

   private static void addTreeFingerprint(List<String> texts, Path path, Path value) {
      if (Files.isDirectory(value)) {
         try (Stream<Path> walk = Files.walk(value, 10)) {
            for (Path path2 : walk.filter(item -> Files.isRegularFile(item)).toList()) {
               String lower = path2.getFileName().toString().toLowerCase(Locale.ROOT);
               if (lower.endsWith(".json") || lower.endsWith(".zip") || lower.endsWith(".toml") || lower.equals("pack.mcmeta")) {
                  addFileFingerprint(texts, path, path2);
               }
            }
         } catch (Throwable error) {
         }
      }
   }

   private static String safeRelative(Path path, Path value) {
      try {
         return path.toAbsolutePath().normalize().relativize(value.toAbsolutePath().normalize()).toString().replace('\\', '/');
      } catch (Throwable error) {
         return value.toString().replace('\\', '/');
      }
   }

   private static String readmeText() {
      return "PokeSnack Calculator global disk cache\n=============================\n\nThis is ONE cache shared by every singleplayer world and every server.\nPokeSnack Calculator does not create per-world or per-server copies.\n\nFiles:\n  metadata.json  - cache version, source fingerprint and counts\n  species.json   - all cached Pokémon, forms, typings, EV yields and aliases\n  spawns.json    - all cached world spawn entries and parsed conditions\n  warnings.txt   - data-scan warnings/notes\n\nPokeSnack Calculator overwrites these same files when the source data changes or\nwhen you press Reload data. It does not keep old generations/history.\n\nHybrid RAM behavior:\n  These files remain the persistent/source-of-truth cache. At Minecraft\n  startup PokeSnack Calculator parses them once into ONE process-wide DataIndex and\n  reuses that same object across every world/server and every GUI open.\n  This is faster than reparsing species.json/spawns.json on every open.\n\n  Temporary optimizer/biome result caches are cleared whenever the main\n  PokeSnack Calculator screen closes. Sprite/icon lookups and the one DataIndex stay\n  resident for fast reopen, are bounded by the installed Pokemon/resources,\n  and are replaced (not duplicated) by Reload data.\n\nTemporary diagnostics:\n  config/pokesnack_calculator/diagnostics/session.log records timings, cache entry\n  counts and JVM memory snapshots. It is overwritten each Minecraft launch\n  and capped at 4 MiB.\n";
   }

   private static String prettyJson(Object value) throws Exception {
      Class type = Class.forName("com.google.gson.GsonBuilder");
      Object value2 = type.getConstructor().newInstance();
      type.getMethod("setPrettyPrinting").invoke(value2);
      Object value3 = type.getMethod("create").invoke(value2);
      return (String)value3.getClass().getMethod("toJson", Object.class).invoke(value3, value);
   }

   private static String compactJson(Object value) throws Exception {
      Class type = Class.forName("com.google.gson.Gson");
      Object value2 = type.getConstructor().newInstance();
      return (String)type.getMethod("toJson", Object.class).invoke(value2, value);
   }

   private static Object parseJson(String text, Class<?> type) throws Exception {
      Class value = Class.forName("com.google.gson.Gson");
      Object value2 = value.getConstructor().newInstance();
      return value.getMethod("fromJson", String.class, Class.class).invoke(value2, text, type);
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

   private static void writeDiagnostic(String text, String value) {
      try {
         atomicWrite(cacheDirectory().resolve(text), value + System.lineSeparator());
      } catch (Throwable error) {
      }
   }

   private static void invokeStaticNoArgs(String text, String value) {
      try {
         Class.forName(text).getMethod(value).invoke(null);
      } catch (Throwable error) {
      }
   }

   private static void clearStaticMap(String text, String value) {
      try {
         Field field = Class.forName(text).getDeclaredField(value);
         field.setAccessible(true);
         if (field.get(null) instanceof Map map) {
            map.clear();
         }
      } catch (Throwable error) {
      }
   }

   private static void putIfNotNull(Map<String, Object> valueByKey, String text, Object value) {
      if (value != null) {
         valueByKey.put(text, value);
      }
   }

   private static void putIfNotEmpty(Map<String, Object> valueByKey, String text, Collection<?> values) {
      if (values != null && !values.isEmpty()) {
         valueByKey.put(text, values);
      }
   }

   private static String stringValue(Object value) {
      return value == null ? "" : String.valueOf(value);
   }

   private static String nullableString(Object value) {
      String stringValue = stringValue(value);
      return !stringValue.isBlank() && !"null".equalsIgnoreCase(stringValue) ? stringValue : null;
   }

   private static int intValue(Object value, int number) {
      if (value instanceof Number number2) {
         return number2.intValue();
      } else {
         try {
            return Integer.parseInt(stringValue(value));
         } catch (Exception error) {
            return number;
         }
      }
   }

   private static double doubleValue(Object value, double amount) {
      if (value instanceof Number number) {
         return number.doubleValue();
      } else {
         try {
            return Double.parseDouble(stringValue(value));
         } catch (Exception error) {
            return amount;
         }
      }
   }

   private static List<String> stringList(Object value) {
      if (value instanceof String text) {
         return text.isBlank() ? List.of() : List.of(text);
      } else if (value instanceof Iterable<?> values) {
         List<String> texts = new ArrayList<>();

         for (Object value2 : values) {
            if (value2 != null) {
               texts.add(String.valueOf(value2));
            }
         }

         return List.copyOf(texts);
      } else {
         return List.of();
      }
   }

   private static Map<String, Integer> intMap(Object value) {
      if (!(value instanceof Map<?, ?> valueByValue)) {
         return Map.of();
      } else {
         Map<String, Integer> numberByKey = new LinkedHashMap<>();

         for (Entry<?, ?> entry : valueByValue.entrySet()) {
            numberByKey.put(String.valueOf(entry.getKey()), intValue(entry.getValue(), 0));
         }

         return numberByKey;
      }
   }
}
