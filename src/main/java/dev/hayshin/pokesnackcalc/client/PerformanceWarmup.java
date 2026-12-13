package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.cache.DiskCacheStore;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.List;

public final class PerformanceWarmup {
   private static volatile List<SpeciesInfo> species = List.of();
   private static volatile boolean dataReady;
   private static boolean loading;
   private static long generation;
   private static int spriteCursor;

   private PerformanceWarmup() {
   }

   public static synchronized void start() {
      SessionDiagnostics.start();
      if (!dataReady && !loading) {
         loading = true;
         long number = generation;
         Thread thread = new Thread(() -> {
            List list = null;

            try {
               DiskCacheStore.ensureDiskCache();
               list = DataIndex.get().browserSpecies();
            } catch (Throwable error) {
               SessionDiagnostics.error("startup-cache", error);
            }

            Class<PerformanceWarmup> type = PerformanceWarmup.class;
            synchronized (PerformanceWarmup.class) {
               if (number == generation && list != null) {
                  species = list;
                  dataReady = true;
                  spriteCursor = 0;
               }

               if (number == generation) {
                  loading = false;
               }

               PerformanceWarmup.class.notifyAll();
            }
         }, "PokeSnack Calculator Hybrid Cache Warmup");
         thread.setDaemon(true);
         thread.setPriority(1);
         thread.start();
      }
   }

   public static List<SpeciesInfo> species() {
      if (!dataReady) {
         start();
         Class<PerformanceWarmup> type = PerformanceWarmup.class;

         while (loading && !dataReady) {
            try {
               PerformanceWarmup.class.wait();
            } catch (InterruptedException error) {
               Thread.currentThread().interrupt();
               break;
            }
         }

         if (!dataReady) {
            species = DataIndex.get().browserSpecies();
            dataReady = true;
            loading = false;
            spriteCursor = 0;
         }
      }

      DataIndex index = DataIndex.get();
      SessionDiagnostics.uiOpen(index);
      return species;
   }

   public static void tick() {
      SessionDiagnostics.tick();
      if (dataReady) {
         List list = species;
         int number = spriteCursor;
         int min = Math.min(list.size(), 64);
         if (number >= 0 && number < min) {
            try {
               MinimapSpriteResolver.spriteFor((SpeciesInfo)list.get(number));
            } catch (Throwable error) {
               SessionDiagnostics.error("sprite-prewarm", error);
            } finally {
               spriteCursor = number + 1;
            }
         }
      }
   }

   public static synchronized void refreshDataSnapshot() {
      generation++;
      species = DataIndex.get().browserSpecies();
      dataReady = true;
      loading = false;
      spriteCursor = 0;
      PerformanceWarmup.class.notifyAll();
   }

   public static void resetSpriteWarmup() {
      spriteCursor = 0;
   }
}
