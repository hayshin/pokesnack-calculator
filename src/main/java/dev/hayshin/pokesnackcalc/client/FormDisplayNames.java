package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;

public final class FormDisplayNames {
   private FormDisplayNames() {
   }

   public static String baseFormLabel(SpeciesInfo species) {
      String speciesKey = species == null ? "" : SpeciesInfo.normalize(species.key());
      switch (speciesKey) {
         case "castform":
            return "Normal";
         case "magikarp":
         case "magearna":
         case "ursaluna":
         case "whiscash":
            return "Regular";
         default:
            int dex = species == null ? Integer.MAX_VALUE : species.nationalPokedexNumber();
            if (dex <= 151) {
               return "Kantonian";
            } else if (dex <= 251) {
               return "Johtonian";
            } else if (dex <= 386) {
               return "Hoennian";
            } else if (dex <= 493) {
               return "Sinnohan";
            } else if (dex <= 649) {
               return "Unovan";
            } else if (dex <= 721) {
               return "Kalosian";
            } else if (dex <= 809) {
               return "Alolan";
            } else if (dex >= 899 && dex <= 905) {
               return "Hisuian";
            } else if (dex <= 905) {
               return "Galarian";
            } else {
               return dex <= 1025 ? "Paldean" : "Original";
            }
      }
   }

   public static String formLabel(String label) {
      if (label != null && !label.isBlank()) {
         String region = SpeciesInfo.normalize(label).replace("form", "");

         return switch (region) {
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
            default -> label;
         };
      } else {
         return label;
      }
   }

   public static String dropdownLabel(String label) {
      return label == null ? "" : label.replaceFirst("(?i)\\s+form\\s*$", "").trim();
   }

   public static String formLabel(SpeciesInfo species, String formKey, String formLabel) {
      String speciesKey = species == null ? "" : SpeciesInfo.normalize(species.key());
      String normalizedKey = SpeciesInfo.normalize(formKey);
      String normalizedLabel = SpeciesInfo.normalize(formLabel);
      String formText = normalizedKey + normalizedLabel;
      if ("pikachu".equals(speciesKey) && formText.contains("cosplay")) {
         if (formText.contains("rockstar")) {
            return "Rock Star";
         } else if (formText.contains("popstar")) {
            return "Pop Star";
         } else if (formText.contains("phd")) {
            return "PhD";
         } else if (formText.contains("libre")) {
            return "Libre";
         } else {
            return formText.contains("belle") ? "Belle" : "Cosplay";
         }
      } else {
         if ("indeedee".equals(speciesKey)) {
            if (formText.contains("female")) {
               return "Female";
            }

            if (formText.contains("male")) {
               return "Male";
            }
         }

         if ("maushold".equals(speciesKey)) {
            if (formText.contains("three")) {
               return "Family of Three";
            }

            if (formText.contains("four")) {
               return "Family of Four";
            }
         }

         if ("tympole".equals(speciesKey) && formText.contains("paldea")) {
            return "Paldean";
         }

         if ("whiscash".equals(speciesKey) && formText.contains("nero")) {
            return "Nero";
         }

         if ("wooper".equals(speciesKey) && formText.contains("heart")) {
            return "Heart";
         }

         if ("basculin".equals(speciesKey)) {
            if (formText.contains("red")) {
               return "Red-Striped Form";
            }

            if (formText.contains("blue")) {
               return "Blue-Striped Form";
            }

            if (formText.contains("white")) {
               return "White-Striped Form";
            }
         }

         if ("burmy".equals(speciesKey) || "wormadam".equals(speciesKey)) {
            if (formText.contains("plant")) {
               return "Plant Cloak";
            }

            if (formText.contains("sandy")) {
               return "Sandy Cloak";
            }

            if (formText.contains("trash")) {
               return "Trash Cloak";
            }
         }

         if ("cherrim".equals(speciesKey)) {
            if (formText.contains("overcast")) {
               return "Overcast Form";
            }

            if (formText.contains("sunshine")) {
               return "Sunshine Form";
            }
         }

         if ("castform".equals(speciesKey)) {
            if (formText.contains("rainy")) {
               return "Rainy Form";
            }

            if (formText.contains("snowy")) {
               return "Snowy Form";
            }

            if (formText.contains("sunny")) {
               return "Sunny Form";
            }
         }

         if ("dudunsparce".equals(speciesKey)) {
            if (formText.contains("three")) {
               return "Three-Segment Form";
            }

            if (formText.contains("two")) {
               return "Two-Segment Form";
            }
         }

         if ("flabebe".equals(speciesKey) || "floette".equals(speciesKey) || "florges".equals(speciesKey)) {
            if (formText.contains("eternal")) {
               return "Eternal Flower";
            }

            for (String color : new String[]{"red", "orange", "yellow", "blue", "white"}) {
               if (formText.contains(color)) {
                  return Character.toUpperCase(color.charAt(0)) + color.substring(1) + " Flower";
               }
            }
         }

         if ("shellos".equals(speciesKey) || "gastrodon".equals(speciesKey)) {
            if (formText.contains("east")) {
               return "East Sea";
            }

            if (formText.contains("west")) {
               return "West Sea";
            }
         }

         if ("gimmighoul".equals(speciesKey)) {
            if (formText.contains("chest")) {
               return "Chest Form";
            }

            if (formText.contains("roaming")) {
               return "Roaming Form";
            }
         }

         if ("keldeo".equals(speciesKey)) {
            if (formText.contains("ordinary")) {
               return "Ordinary Form";
            }

            if (formText.contains("resolute")) {
               return "Resolute Form";
            }
         }

         if ("lycanroc".equals(speciesKey)) {
            if (formText.contains("midday")) {
               return "Midday Form";
            }

            if (formText.contains("midnight")) {
               return "Midnight Form";
            }

            if (formText.contains("dusk")) {
               return "Dusk Form";
            }
         }

         if ("magearna".equals(speciesKey) && formText.contains("original")) {
            return "Original Color";
         }

         if ("minior".equals(speciesKey)) {
            if (formText.contains("meteor") && !formText.contains("core")) {
               return "Meteor Form";
            }

            for (String color : new String[]{"red", "orange", "yellow", "green", "blue", "indigo", "violet"}) {
               if (formText.contains(color)) {
                  return Character.toUpperCase(color.charAt(0)) + color.substring(1) + " Core";
               }
            }
         }

         if ("oricorio".equals(speciesKey)) {
            if (formText.contains("baile")) {
               return "Baile Style";
            }

            if (formText.contains("pompom")) {
               return "Pom-Pom Style";
            }

            if (formText.contains("pau")) {
               return "Pa'u Style";
            }

            if (formText.contains("sensu")) {
               return "Sensu Style";
            }
         }

         if ("sinistea".equals(speciesKey) || "polteageist".equals(speciesKey)) {
            if (formText.contains("phony")) {
               return "Phony Form";
            }

            if (formText.contains("antique")) {
               return "Antique Form";
            }
         }

         if ("poltchageist".equals(speciesKey)) {
            if (formText.contains("counterfeit")) {
               return "Counterfeit Form";
            }

            if (formText.contains("artisan")) {
               return "Artisan Form";
            }
         }

         if ("sinistcha".equals(speciesKey)) {
            if (formText.contains("unremarkable")) {
               return "Unremarkable Form";
            }

            if (formText.contains("masterpiece")) {
               return "Masterpiece Form";
            }
         }

         if ("tauros".equals(speciesKey) && formText.contains("paldea")) {
            if (formText.contains("combat")) {
               return "Paldean Combat Breed";
            }

            if (formText.contains("blaze")) {
               return "Paldean Blaze Breed";
            }

            if (formText.contains("aqua")) {
               return "Paldean Aqua Breed";
            }
         }

         if ("ursaluna".equals(speciesKey) && formText.contains("bloodmoon")) {
            return "Bloodmoon Form";
         } else if ("vivillon".equals(speciesKey) && !normalizedLabel.isBlank()) {
            return formLabel.endsWith(" Pattern") ? formLabel : formLabel + " Pattern";
         } else {
            return formLabel(formLabel);
         }
      }
   }
}
