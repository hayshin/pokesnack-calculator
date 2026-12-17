package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SnackConfig;
import java.util.Locale;
import java.util.Map;

/** The snack's rarity buckets, in the order of {@code pokeSnackBuckets} in Cobblemon's best-spawner config. */
public final class SnackBuckets {
   private SnackBuckets() {
   }

   public static int count() {
      return SnackConfig.current().pokeSnackBuckets().size();
   }

   /** Index of a spawn entry's bucket, or -1 when the snack never rolls it. A missing bucket means common. */
   public static int indexOf(String bucket) {
      return indexOf(SnackConfig.current(), bucket);
   }

   public static int indexOf(SnackConfig config, String bucket) {
      return indexIn(config.pokeSnackBuckets(), bucket);
   }

   /** Index of a spawn entry's bucket among {@code buckets}' keys, or -1 when absent. A missing bucket means common. */
   public static int indexIn(Map<String, Double> buckets, String bucket) {
      String wanted = normalize(bucket == null ? "common" : bucket);
      int index = 0;
      for (String name : buckets.keySet()) {
         if (normalize(name).equals(wanted)) {
            return index;
         }

         index++;
      }

      return -1;
   }

   private static String normalize(String bucket) {
      return bucket.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "");
   }
}
