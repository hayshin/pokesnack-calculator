package dev.hayshin.pokesnackcalc.cache;

import dev.hayshin.pokesnackcalc.calc.BiomeReplacementPolicy;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

public final class SessionDiagnostics {
   private static final String VERSION = "1.0.1";
   private static final long MAX_BYTES = 4194304L;
   private static final int TICKS_PER_SAMPLE = 1200;
   private static final Object LOCK = new Object();
   private static final AtomicBoolean STARTED = new AtomicBoolean();
   private static final AtomicBoolean FULL_AUDIT_WRITTEN = new AtomicBoolean();
   private static volatile boolean uiOpen;
   private static volatile boolean capped;
   private static int ticks;
   private static int openCount;
   private static int lastIndexIdentity;

   private SessionDiagnostics() {
   }

   public static Path logPath() {
      return DiskCacheStore.gameDirectoryForDiagnostics().resolve("config").resolve("pokesnack_calculator").resolve("diagnostics").resolve("session.log");
   }

   public static void start() {
      if (STARTED.compareAndSet(false, true)) {
         Object value = LOCK;
         synchronized (LOCK) {
            try {
               Path logPath = logPath();
               Files.createDirectories(logPath.getParent());
               Files.writeString(logPath, "", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
               appendRaw("PokeSnack Calculator temporary session diagnostics\n");
               appendRaw("Version: 1.0.1\n");
               appendRaw("Started UTC: " + Instant.now() + "\n");
               appendRaw("Purpose: cache/load timing, installed data audit, spawn-route audit and JVM memory trend.\n");
               appendRaw("This file is overwritten every Minecraft launch and capped at 4 MiB.\n\n");
               event("diagnostics-start", details());
               memorySnapshot("startup");
            } catch (Throwable error) {
            }
         }
      }
   }

   public static void tick() {
      if (!STARTED.get()) {
         start();
      }

      BiomeReplacementPolicy.refreshForCurrentConnection();
      if (++ticks >= 1200) {
         ticks = 0;
         memorySnapshot(uiOpen ? "periodic-ui-open" : "periodic-idle");
      }
   }

   public static void uiOpen(DataIndex index) {
      start();
      if (!uiOpen) {
         uiOpen = true;
         openCount++;
         int number = index == null ? 0 : System.identityHashCode(index);
         if (lastIndexIdentity != 0 && number != 0 && number != lastIndexIdentity) {
            event("WARN-index-instance-changed", "previous=" + lastIndexIdentity + " current=" + number + " (expected only after Reload data)");
         }

         if (number != 0) {
            lastIndexIdentity = number;
         }

         event("ui-open", "openCount=" + openCount + " indexIdentity=" + number + " " + indexCounts(index));
         auditIndexAsync(index);
         memorySnapshot("ui-open");
      }
   }

   public static void uiClose() {
      start();
      if (uiOpen) {
         event("ui-close-before-ephemeral-clear", cacheSizes());
         memorySnapshot("ui-close-before-ephemeral-clear");
         uiOpen = false;
      }
   }

   public static void afterEphemeralClear() {
      event("ui-close-after-ephemeral-clear", cacheSizes());
      memorySnapshot("ui-close-after-ephemeral-clear");
   }

   public static void indexReady(String text, DataIndex index, long number) {
      start();
      int value = index == null ? 0 : System.identityHashCode(index);
      if (value != 0) {
         lastIndexIdentity = value;
      }

      event("index-ready", "source=" + text + " elapsedMs=" + millis(number) + " indexIdentity=" + value + " " + indexCounts(index));
      memorySnapshot("index-ready-" + text);
   }

   public static void indexReused(DataIndex index) {
      if (index != null && lastIndexIdentity == 0) {
         lastIndexIdentity = System.identityHashCode(index);
      }
   }

   public static void diskCacheSaved(DataIndex index, long number) {
      Path cacheDirectory = DiskCacheStore.cacheDirectory();
      event(
         "disk-cache-saved",
         "elapsedMs="
            + millis(number)
            + " "
            + indexCounts(index)
            + " files="
            + fileSize(cacheDirectory.resolve("species.json"))
            + "/"
            + fileSize(cacheDirectory.resolve("spawns.json"))
            + "/"
            + fileSize(cacheDirectory.resolve("metadata.json"))
            + " bytes(species/spawns/meta)"
      );
   }

   public static void reload(DataIndex index, long number) {
      int value = index == null ? 0 : System.identityHashCode(index);
      lastIndexIdentity = value;
      event("explicit-reload", "elapsedMs=" + millis(number) + " indexIdentity=" + value + " " + indexCounts(index));
      auditIndexAsync(index);
      memorySnapshot("explicit-reload");
   }

   public static void error(String text, Throwable error) {
      start();
      event("ERROR-" + text, error == null ? "unknown" : error.getClass().getName() + ": " + error.getMessage());
   }

   public static void event(String text, String value) {
      start();
      Object value2 = LOCK;
      synchronized (LOCK) {
         if (!capped) {
            try {
               String text2 = Instant.now() + " [" + text + "] " + (value == null ? "" : value) + System.lineSeparator();
               appendRaw(text2);
            } catch (Throwable error) {
            }
         }
      }
   }

   public static void auditLines(Collection<String> texts) {
      if (texts != null && !texts.isEmpty()) {
         start();
         synchronized (LOCK) {
            if (!capped) {
               try {
                  StringBuilder builder = new StringBuilder(131072);

                  for (String text : texts) {
                     builder.append("[data-audit] ").append(text == null ? "" : text).append(System.lineSeparator());
                     if (builder.length() >= 131072) {
                        appendRaw(builder.toString());
                        builder.setLength(0);
                        if (capped) {
                           return;
                        }
                     }
                  }

                  if (!builder.isEmpty()) {
                     appendRaw(builder.toString());
                  }
               } catch (Throwable error) {
                  event("ERROR-data-audit-write", error.getClass().getName() + ": " + error.getMessage());
               }
            }
         }
      }
   }

   private static void auditIndexAsync(DataIndex index) {
      if (index != null) {
         if (FULL_AUDIT_WRITTEN.compareAndSet(false, true)) {
            Thread thread = new Thread(() -> {
               try {
                  DataAuditDiagnostics.emit(index);
               } catch (Throwable error) {
                  error("data-audit", error);
               }
            }, "PokeSnack Calculator Data Audit");
            thread.setDaemon(true);
            thread.setPriority(1);
            thread.start();
         }
      }
   }

   public static void memorySnapshot(String text) {
      start();
      Runtime runtime = Runtime.getRuntime();
      long number = runtime.totalMemory() - runtime.freeMemory();
      long totalMemory = runtime.totalMemory();
      long maxMemory = runtime.maxMemory();
      long value = 0L;
      long number2 = 0L;

      for (GarbageCollectorMXBean garbageCollectorMXBean : ManagementFactory.getGarbageCollectorMXBeans()) {
         if (garbageCollectorMXBean.getCollectionCount() > 0L) {
            value += garbageCollectorMXBean.getCollectionCount();
         }

         if (garbageCollectorMXBean.getCollectionTime() > 0L) {
            number2 += garbageCollectorMXBean.getCollectionTime();
         }
      }

      event(
         "memory",
         "reason="
            + text
            + " usedMiB="
            + mib(number)
            + " committedMiB="
            + mib(totalMemory)
            + " maxMiB="
            + mib(maxMemory)
            + " gcCount="
            + value
            + " gcTimeMs="
            + number2
            + " "
            + cacheSizes()
      );
   }

   private static String indexCounts(DataIndex index) {
      if (index == null) {
         return "index=null";
      }

      try {
         Map map = index.spawns().stream().collect(Collectors.groupingBy(item -> item.context, LinkedHashMap::new, Collectors.counting()));
         return "species="
            + index.uniqueSpecies().size()
            + " browserSpecies="
            + index.browserSpecies().size()
            + " spawns="
            + index.spawns().size()
            + " warnings="
            + index.warnings().size()
            + " spawnRuleFiles="
            + index.spawnRuleFileCount()
            + " inactiveSpawnRules="
            + index.inactiveSpawnRuleFileCount()
            + " excludedRoutes="
            + index.excludedSpawnRouteCount()
            + " contexts="
            + map;
      } catch (Throwable error) {
         return "indexCounts=unavailable(" + error.getClass().getSimpleName() + ")";
      }
   }

   private static String cacheSizes() {
      return "caches{biomes="
         + mapSize("dev.hayshin.pokesnackcalc.calc.BiomeCatalog", "SPECIES_BIOME_CACHE")
         + ",optimizer="
         + mapSize("dev.hayshin.pokesnackcalc.calc.BestPokeSnackOptimizer", "CACHE")
         + ",sprites="
         + mapSize("dev.hayshin.pokesnackcalc.client.MinimapSpriteResolver", "RESOLVED")
         + ",formOptions="
         + mapSize("dev.hayshin.pokesnackcalc.client.MinimapSpriteResolver", "FORM_OPTIONS")
         + ",formSprites="
         + mapSize("dev.hayshin.pokesnackcalc.client.MinimapSpriteResolver", "FORM_SPRITES")
         + ",spriteDims="
         + mapSize("dev.hayshin.pokesnackcalc.client.MinimapSpriteResolver", "DIMENSIONS")
         + ",spriteJobs="
         + collectionSize("dev.hayshin.pokesnackcalc.client.MinimapSpriteResolver", "PENDING_FORMS")
         + ",icons="
         + mapSize("dev.hayshin.pokesnackcalc.client.PokemonIconFactory", "CACHE")
         + "}";
   }

   private static int mapSize(String text, String value) {
      try {
         Field field = Class.forName(text).getDeclaredField(value);
         field.setAccessible(true);
         int number;
         if (field.get(null) instanceof Map map) {
            number = map.size();
         } else {
            number = -1;
         }

         return number;
      } catch (Throwable error) {
         return -1;
      }
   }

   private static int collectionSize(String text, String value) {
      try {
         Field field = Class.forName(text).getDeclaredField(value);
         field.setAccessible(true);
         int number;
         if (field.get(null) instanceof Collection collection) {
            number = collection.size();
         } else {
            number = -1;
         }

         return number;
      } catch (Throwable error) {
         return -1;
      }
   }

   private static String details() {
      return "java="
         + System.getProperty("java.version")
         + " os="
         + System.getProperty("os.name")
         + " arch="
         + System.getProperty("os.arch")
         + " processors="
         + Runtime.getRuntime().availableProcessors();
   }

   private static long fileSize(Path path) {
      try {
         return Files.size(path);
      } catch (Throwable error) {
         return -1L;
      }
   }

   private static long millis(long number) {
      return Math.max(0L, number / 1000000L);
   }

   private static long mib(long number) {
      return Math.max(0L, number / 1048576L);
   }

   private static void appendRaw(String text) throws IOException {
      Path logPath = logPath();
      if (Files.exists(logPath) && Files.size(logPath) + text.getBytes(StandardCharsets.UTF_8).length > 4194304L) {
         capped = true;
         Files.writeString(
            logPath,
            Instant.now() + " [diagnostics-capped] Log reached 4 MiB; further entries suppressed.\n",
            StandardCharsets.UTF_8,
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND,
            StandardOpenOption.WRITE
         );
      } else {
         Files.writeString(logPath, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE);
      }
   }
}
