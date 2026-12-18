package dev.hayshin.pokesnackcalc.client;

import java.util.Locale;

/** Number formatting shared by the K screen and the Campfire Pot panel, so both show the same rate for a result. */
final class CalcFormat {
   private CalcFormat() {
   }

   /** "12/h", "3.4/h" or "1 per 2.5 h". */
   static String shortRate(double perHour) {
      if (perHour <= 0.0) {
         return "never";
      } else if (perHour >= 10.0) {
         return String.format(Locale.ROOT, "%.0f/h", perHour);
      } else if (perHour >= 0.95) {
         return String.format(Locale.ROOT, "%.1f/h", perHour);
      } else {
         return "1 per " + duration(3600.0 / perHour);
      }
   }

   /** "45 s", "12 min", "6.2 h" or "3 days". */
   static String duration(double seconds) {
      if (seconds < 90.0) {
         return String.format(Locale.ROOT, "%.0f s", seconds);
      } else if (seconds < 5400.0) {
         return String.format(Locale.ROOT, "%.0f min", seconds / 60.0);
      } else if (seconds < 172800.0) {
         return String.format(Locale.ROOT, "%.1f h", seconds / 3600.0);
      } else {
         return String.format(Locale.ROOT, "%.0f days", seconds / 86400.0);
      }
   }

   /** A chance as "0.31%". */
   static String percent(double chance) {
      return String.format(Locale.ROOT, "%.2f%%", chance * 100.0);
   }

   static String roman(int level) {
      return switch (level) {
         case 1 -> "I";
         case 2 -> "II";
         case 3 -> "III";
         case 4 -> "IV";
         case 5 -> "V";
         default -> String.valueOf(level);
      };
   }
}
