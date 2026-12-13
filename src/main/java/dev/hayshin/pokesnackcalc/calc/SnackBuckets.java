package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.data.SnackConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The snack's rarity buckets, in the order of {@code pokeSnackBuckets} in Cobblemon's best-spawner config. */
public final class SnackBuckets {
   private SnackBuckets() {
   }

   public static List<String> names() {
      return names(SnackConfig.current());
   }

   public static List<String> names(SnackConfig config) {
      return new ArrayList<>(config.pokeSnackBuckets().keySet());
   }

   public static int count() {
      return SnackConfig.current().pokeSnackBuckets().size();
   }

   /** Index of a spawn entry's bucket, or -1 when the snack never rolls it. A missing bucket means common. */
   public static int indexOf(String bucket) {
      return indexOf(SnackConfig.current(), bucket);
   }

   public static int indexOf(SnackConfig config, String bucket) {
      String wanted = normalize(bucket == null ? "common" : bucket);
      int index = 0;
      for (String name : config.pokeSnackBuckets().keySet()) {
         if (normalize(name).equals(wanted)) {
            return index;
         }

         index++;
      }

      return -1;
   }

   public static String normalize(String bucket) {
      return bucket.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "");
   }
}
