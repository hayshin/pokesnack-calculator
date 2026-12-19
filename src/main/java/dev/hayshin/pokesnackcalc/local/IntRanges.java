package dev.hayshin.pokesnackcalc.local;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cobblemon's {@code timeRange} and {@code moonPhase} selectors: comma-separated parts, each a name, a number or
 * {@code a-b} ({@code IntRangesAdapter}). Unknown parts are skipped, so a selector with none left matches nothing.
 */
public final class IntRanges {
   private static final Map<String, int[][]> TIME_NAMES = Map.ofEntries(
      Map.entry("any", new int[][]{{0, 23999}}),
      Map.entry("day", new int[][]{{23460, 23999}, {0, 12541}}),
      Map.entry("night", new int[][]{{12542, 23459}}),
      Map.entry("morning", new int[][]{{23000, 23999}, {0, 4999}}),
      Map.entry("noon", new int[][]{{5000, 6999}}),
      Map.entry("afternoon", new int[][]{{7000, 12999}}),
      Map.entry("evening", new int[][]{{13000, 16999}}),
      Map.entry("midnight", new int[][]{{17000, 18999}}),
      Map.entry("predawn", new int[][]{{19000, 22999}}),
      Map.entry("dawn", new int[][]{{22300, 23999}, {0, 166}}),
      Map.entry("dusk", new int[][]{{11834, 13701}}),
      Map.entry("twilight", new int[][]{{11834, 13701}, {22300, 23999}, {0, 166}})
   );
   private static final Map<String, int[][]> MOON_NAMES = Map.of(
      "crescent", new int[][]{{3, 3}, {5, 5}},
      "gibbous", new int[][]{{1, 1}, {7, 7}},
      "full", new int[][]{{0, 0}},
      "new", new int[][]{{4, 4}},
      "quarter", new int[][]{{2, 2}, {6, 6}},
      "waxing", new int[][]{{5, 5}, {7, 7}},
      "waning", new int[][]{{1, 1}, {3, 3}}
   );
   private static final Map<String, int[][]> TIME_CACHE = new ConcurrentHashMap<>();
   private static final Map<String, int[][]> MOON_CACHE = new ConcurrentHashMap<>();

   private IntRanges() {
   }

   static boolean timeContains(String selector, int dayTime) {
      return contains(TIME_CACHE.computeIfAbsent(selector, key -> parse(key, TIME_NAMES)), dayTime);
   }

   /**
    * Whether every tick of the day that {@code inner} names is also in {@code outer}. False when {@code inner} names
    * no tick, since a selector that matches nothing can't be relied on.
    */
   public static boolean timeWithin(String inner, String outer) {
      int[][] innerRanges = TIME_CACHE.computeIfAbsent(inner, key -> parse(key, TIME_NAMES));
      int[][] outerRanges = TIME_CACHE.computeIfAbsent(outer, key -> parse(key, TIME_NAMES));
      if (innerRanges.length == 0) {
         return false;
      }

      for (int[] range : innerRanges) {
         if (!covered(range, outerRanges)) {
            return false;
         }
      }

      return true;
   }

   /**
    * Whether some tick of the day is in both selectors. True when either names no tick it knows, since a name this
    * table lacks may still match in Cobblemon, and leaving a competitor out would overstate the target's odds.
    */
   public static boolean timeOverlaps(String first, String second) {
      int[][] firstRanges = TIME_CACHE.computeIfAbsent(first, key -> parse(key, TIME_NAMES));
      int[][] secondRanges = TIME_CACHE.computeIfAbsent(second, key -> parse(key, TIME_NAMES));
      if (firstRanges.length == 0 || secondRanges.length == 0) {
         return true;
      }

      for (int[] a : firstRanges) {
         for (int[] b : secondRanges) {
            if (a[0] <= b[1] && b[0] <= a[1]) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether the ranges together cover every value of {@code range}. */
   private static boolean covered(int[] range, int[][] ranges) {
      int next = range[0];
      boolean advanced = true;
      while (next <= range[1] && advanced) {
         advanced = false;
         for (int[] candidate : ranges) {
            if (candidate[0] <= next && candidate[1] >= next) {
               next = candidate[1] + 1;
               advanced = true;
            }
         }
      }

      return next > range[1];
   }

   static boolean moonContains(String selector, int moonPhase) {
      return contains(MOON_CACHE.computeIfAbsent(selector, key -> parse(key, MOON_NAMES)), moonPhase);
   }

   private static boolean contains(int[][] ranges, int value) {
      for (int[] range : ranges) {
         if (value >= range[0] && value <= range[1]) {
            return true;
         }
      }

      return false;
   }

   static int[][] parse(String selector, Map<String, int[][]> names) {
      List<int[]> ranges = new ArrayList<>();
      for (String part : selector.split(",")) {
         String[] bounds = part.split("-");
         if (bounds.length == 2 && isInt(bounds[0].trim()) && isInt(bounds[1].trim())) {
            ranges.add(new int[]{Integer.parseInt(bounds[0].trim()), Integer.parseInt(bounds[1].trim())});
         } else if (bounds.length == 1) {
            String token = bounds[0].trim();
            int[][] named = names.get(token.toLowerCase(Locale.ROOT));
            if (named != null) {
               ranges.addAll(List.of(named));
            } else if (isInt(token)) {
               int value = Integer.parseInt(token);
               ranges.add(new int[]{value, value});
            }
         }
      }

      return ranges.toArray(int[][]::new);
   }

   private static boolean isInt(String text) {
      try {
         Integer.parseInt(text);
         return true;
      } catch (NumberFormatException error) {
         return false;
      }
   }
}
