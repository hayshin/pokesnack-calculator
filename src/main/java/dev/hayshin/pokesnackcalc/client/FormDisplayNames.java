package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;

public final class FormDisplayNames {
   private FormDisplayNames() {
   }

   public static String baseFormLabel(SpeciesInfo species) {
      String text = species == null ? "" : SpeciesInfo.normalize(species.key());
      switch (text) {
         case "castform":
            return "Normal";
         case "magikarp":
         case "magearna":
         case "ursaluna":
         case "whiscash":
            return "Regular";
         default:
            int number = species == null ? Integer.MAX_VALUE : species.nationalPokedexNumber();
            if (number <= 151) {
               return "Kantonian";
            } else if (number <= 251) {
               return "Johtonian";
            } else if (number <= 386) {
               return "Hoennian";
            } else if (number <= 493) {
               return "Sinnohan";
            } else if (number <= 649) {
               return "Unovan";
            } else if (number <= 721) {
               return "Kalosian";
            } else if (number <= 809) {
               return "Alolan";
            } else if (number >= 899 && number <= 905) {
               return "Hisuian";
            } else if (number <= 905) {
               return "Galarian";
            } else {
               return number <= 1025 ? "Paldean" : "Original";
            }
      }
   }

   public static String formLabel(String text) {
      if (text != null && !text.isBlank()) {
         String value = SpeciesInfo.normalize(text).replace("form", "");

         return switch (value) {
            case "kanto", "kantonian" -> "Kantonian";
            case "johto", "johtonian" -> "Johtonian";
            case "hoenn", "hoennian" -> "Hoennian";
            case "sinnoh", "sinnohan" -> "Sinnohan";
            case "unova", "unovan" -> "Unovan";
            case "kalos", "kalosian" -> "Kalosian";
            case "alola", "alolan" -> "Alolan";
            case "galar", "galarian" -> "Galarian";
            case "hisui", "hisuian" -> "Hisuian";
            case "paldea", "paldean" -> "Paldean";
            default -> text;
         };
      } else {
         return text;
      }
   }

   public static String dropdownLabel(String text) {
      return text == null ? "" : text.replaceFirst("(?i)\\s+form\\s*$", "").trim();
   }

   public static String formLabel(SpeciesInfo species, String text, String value) {
      String text2 = species == null ? "" : SpeciesInfo.normalize(species.key());
      String normalize = SpeciesInfo.normalize(text);
      String normalize2 = SpeciesInfo.normalize(value);
      String value2 = normalize + normalize2;
      if ("pikachu".equals(text2) && value2.contains("cosplay")) {
         if (value2.contains("rockstar")) {
            return "Rock Star";
         } else if (value2.contains("popstar")) {
            return "Pop Star";
         } else if (value2.contains("phd")) {
            return "PhD";
         } else if (value2.contains("libre")) {
            return "Libre";
         } else {
            return value2.contains("belle") ? "Belle" : "Cosplay";
         }
      } else {
         if ("indeedee".equals(text2)) {
            if (value2.contains("female")) {
               return "Female";
            }

            if (value2.contains("male")) {
               return "Male";
            }
         }

         if ("maushold".equals(text2)) {
            if (value2.contains("three")) {
               return "Family of Three";
            }

            if (value2.contains("four")) {
               return "Family of Four";
            }
         }

         if ("tympole".equals(text2) && value2.contains("paldea")) {
            return "Paldean";
         }

         if ("whiscash".equals(text2) && value2.contains("nero")) {
            return "Nero";
         }

         if ("wooper".equals(text2) && value2.contains("heart")) {
            return "Heart";
         }

         if ("basculin".equals(text2)) {
            if (value2.contains("red")) {
               return "Red-Striped Form";
            }

            if (value2.contains("blue")) {
               return "Blue-Striped Form";
            }

            if (value2.contains("white")) {
               return "White-Striped Form";
            }
         }

         if ("burmy".equals(text2) || "wormadam".equals(text2)) {
            if (value2.contains("plant")) {
               return "Plant Cloak";
            }

            if (value2.contains("sandy")) {
               return "Sandy Cloak";
            }

            if (value2.contains("trash")) {
               return "Trash Cloak";
            }
         }

         if ("cherrim".equals(text2)) {
            if (value2.contains("overcast")) {
               return "Overcast Form";
            }

            if (value2.contains("sunshine")) {
               return "Sunshine Form";
            }
         }

         if ("castform".equals(text2)) {
            if (value2.contains("rainy")) {
               return "Rainy Form";
            }

            if (value2.contains("snowy")) {
               return "Snowy Form";
            }

            if (value2.contains("sunny")) {
               return "Sunny Form";
            }
         }

         if ("dudunsparce".equals(text2)) {
            if (value2.contains("three")) {
               return "Three-Segment Form";
            }

            if (value2.contains("two")) {
               return "Two-Segment Form";
            }
         }

         if ("flabebe".equals(text2) || "floette".equals(text2) || "florges".equals(text2)) {
            if (value2.contains("eternal")) {
               return "Eternal Flower";
            }

            for (String text3 : new String[]{"red", "orange", "yellow", "blue", "white"}) {
               if (value2.contains(text3)) {
                  return Character.toUpperCase(text3.charAt(0)) + text3.substring(1) + " Flower";
               }
            }
         }

         if ("shellos".equals(text2) || "gastrodon".equals(text2)) {
            if (value2.contains("east")) {
               return "East Sea";
            }

            if (value2.contains("west")) {
               return "West Sea";
            }
         }

         if ("gimmighoul".equals(text2)) {
            if (value2.contains("chest")) {
               return "Chest Form";
            }

            if (value2.contains("roaming")) {
               return "Roaming Form";
            }
         }

         if ("keldeo".equals(text2)) {
            if (value2.contains("ordinary")) {
               return "Ordinary Form";
            }

            if (value2.contains("resolute")) {
               return "Resolute Form";
            }
         }

         if ("lycanroc".equals(text2)) {
            if (value2.contains("midday")) {
               return "Midday Form";
            }

            if (value2.contains("midnight")) {
               return "Midnight Form";
            }

            if (value2.contains("dusk")) {
               return "Dusk Form";
            }
         }

         if ("magearna".equals(text2) && value2.contains("original")) {
            return "Original Color";
         }

         if ("minior".equals(text2)) {
            if (value2.contains("meteor") && !value2.contains("core")) {
               return "Meteor Form";
            }

            for (String text3 : new String[]{"red", "orange", "yellow", "green", "blue", "indigo", "violet"}) {
               if (value2.contains(text3)) {
                  return Character.toUpperCase(text3.charAt(0)) + text3.substring(1) + " Core";
               }
            }
         }

         if ("oricorio".equals(text2)) {
            if (value2.contains("baile")) {
               return "Baile Style";
            }

            if (value2.contains("pompom")) {
               return "Pom-Pom Style";
            }

            if (value2.contains("pau")) {
               return "Pa'u Style";
            }

            if (value2.contains("sensu")) {
               return "Sensu Style";
            }
         }

         if ("sinistea".equals(text2) || "polteageist".equals(text2)) {
            if (value2.contains("phony")) {
               return "Phony Form";
            }

            if (value2.contains("antique")) {
               return "Antique Form";
            }
         }

         if ("poltchageist".equals(text2)) {
            if (value2.contains("counterfeit")) {
               return "Counterfeit Form";
            }

            if (value2.contains("artisan")) {
               return "Artisan Form";
            }
         }

         if ("sinistcha".equals(text2)) {
            if (value2.contains("unremarkable")) {
               return "Unremarkable Form";
            }

            if (value2.contains("masterpiece")) {
               return "Masterpiece Form";
            }
         }

         if ("tauros".equals(text2) && value2.contains("paldea")) {
            if (value2.contains("combat")) {
               return "Paldean Combat Breed";
            }

            if (value2.contains("blaze")) {
               return "Paldean Blaze Breed";
            }

            if (value2.contains("aqua")) {
               return "Paldean Aqua Breed";
            }
         }

         if ("ursaluna".equals(text2) && value2.contains("bloodmoon")) {
            return "Bloodmoon Form";
         } else if ("vivillon".equals(text2) && !normalize2.isBlank()) {
            return value.endsWith(" Pattern") ? value : value + " Pattern";
         } else {
            return formLabel(value);
         }
      }
   }
}
