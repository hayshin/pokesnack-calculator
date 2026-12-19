package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** A Pokémon's spawn forms for the K screen's chip, and how form keys from the data, the saved state and models match up. */
final class FormChoices {
   private SpeciesInfo cachedSpecies;
   private DataIndex cachedIndex;
   private List<FormSelectionScreen$FormOption> cached = List.of();

   /** The label of {@code formKey} among the species' forms; "Any form" without one. */
   String label(SpeciesInfo species, String formKey) {
      return species != null && formKey != null
         ? this.of(species)
            .stream()
            .filter(option -> formKeysMatch(option.key(), formKey))
            .map(FormSelectionScreen$FormOption::label)
            .findFirst()
            .orElse(prettyFormLabel(formKey))
         : "Any form";
   }

   /** Index of {@code formKey} among {@code forms}, or -1. */
   static int indexOf(List<FormSelectionScreen$FormOption> forms, String formKey) {
      for (int i = 0; i < forms.size(); i++) {
         if (formKey != null && formKeysMatch(forms.get(i).key(), formKey)) {
            return i;
         }
      }

      return -1;
   }

   /** The spawn form key to filter routes by: the data's key matching {@code formKey}, a never-matching key when none does, or null for any form. */
   static String spawnFilter(SpeciesInfo species, String formKey) {
      if (species != null && formKey != null && !formKey.isBlank()) {
         String match = matchingSpawnFormKey(formKey, DataIndex.get().spawnFormOptions(species.key()));
         if (match != null) {
            return match;
         } else {
            return "__missing_form_route__:" + formKey;
         }
      } else {
         return null;
      }
   }

   /** "Alolan Vulpix", "Eternal Flower Floette" or "Rotom (Wash)": the species with its form label; just the species without one. */
   static String targetDisplayName(SpeciesInfo species, String formLabel) {
      if (species == null) {
         return "Pokémon";
      }

      String displayName = species.displayName();
      if (formLabel == null || formLabel.isBlank() || formLabel.equalsIgnoreCase("Any form") || formLabel.equalsIgnoreCase("Base form") || formLabel.equalsIgnoreCase("Base")) {
         return displayName;
      }

      String lowerLabel = formLabel.toLowerCase(Locale.ROOT).replace('_', '-').trim();

      for (String[] region : new String[][]{
         {"kanto", "Kantonian"},
         {"kantonian", "Kantonian"},
         {"johto", "Johtonian"},
         {"johtonian", "Johtonian"},
         {"hoenn", "Hoennian"},
         {"hoennian", "Hoennian"},
         {"sinnoh", "Sinnohan"},
         {"sinnohan", "Sinnohan"},
         {"unova", "Unovan"},
         {"unovan", "Unovan"},
         {"kalos", "Kalosian"},
         {"kalosian", "Kalosian"},
         {"hisui", "Hisuian"},
         {"hisuian", "Hisuian"},
         {"alola", "Alolan"},
         {"alolan", "Alolan"},
         {"galar", "Galarian"},
         {"galarian", "Galarian"},
         {"paldea", "Paldean"},
         {"paldean", "Paldean"}
      }) {
         String prefix = region[0];
         if (lowerLabel.equals(prefix) || lowerLabel.startsWith(prefix + "-") || lowerLabel.startsWith(prefix + " ")) {
            String rest = formLabel.substring(Math.min(formLabel.length(), prefix.length())).replaceFirst("^[\\s_-]+", "").trim();
            return region[1] + " " + displayName + (rest.isBlank() ? "" : " (" + prettyFormLabel(rest) + ")");
         }
      }

      if (SpeciesInfo.normalize(displayName).equals("floette") && SpeciesInfo.normalize(formLabel).contains("eternalflower")) {
         return "Eternal Flower Floette";
      }

      return SpeciesInfo.normalize(formLabel).contains(SpeciesInfo.normalize(displayName)) ? formLabel : displayName + " (" + formLabel + ")";
   }

   /** The species' forms that have spawn routes, base form first; none for Spinda, whose patterns aren't forms. */
   List<FormSelectionScreen$FormOption> of(SpeciesInfo species) {
      if (species == null) {
         return List.of();
      }

      if ("spinda".equals(SpeciesInfo.normalize(species.key()))) {
         return List.of();
      }

      // The chip asks several times a frame, so keep the last answer until the species or the data changes.
      DataIndex index = DataIndex.get();
      if (species == this.cachedSpecies && index == this.cachedIndex) {
         return this.cached;
      }

      boolean isMinior = "minior".equals(SpeciesInfo.normalize(species.key()));
      this.cachedSpecies = species;
      this.cachedIndex = index;
      return this.cached = index
         .spawnFormOptions(species.key())
         .stream()
         .map(
            formSpawnOption -> new FormSelectionScreen$FormOption(
               formSpawnOption.key(),
               FormDisplayNames.dropdownLabel(
                  "__base__".equals(formSpawnOption.key()) ? FormDisplayNames.baseFormLabel(species) : FormDisplayNames.formLabel(species, formSpawnOption.key(), formSpawnOption.label())
               ),
               true
            )
         )
         .sorted(Comparator.<FormSelectionScreen$FormOption>comparingInt(option -> {
            String key = SpeciesInfo.normalize(option.key());
            return !"__base__".equals(option.key()) && (!isMinior || !key.contains("meteor") || key.contains("core")) ? 1 : 0;
         }).thenComparing(FormSelectionScreen$FormOption::label, String.CASE_INSENSITIVE_ORDER))
         .toList();
   }

   private static String matchingSpawnFormKey(String formKey, List<DataIndex.FormSpawnOption> options) {
      if (formKey != null && formKey.equalsIgnoreCase("__base__")) {
         for (DataIndex.FormSpawnOption option : options) {
            if (option.key().equals("__base__")) {
               return "__base__";
            }
         }

         return null;
      } else {
         String wanted = simplifyFormKey(formKey);
         if (wanted.isBlank()) {
            return null;
         }

         for (DataIndex.FormSpawnOption option : options) {
            String candidate = simplifyFormKey(option.key());
            if (!candidate.isBlank() && (candidate.equals(wanted) || candidate.contains(wanted) || wanted.contains(candidate))) {
               return option.key();
            }
         }

         return null;
      }
   }

   static boolean formKeysMatch(String left, String right) {
      if (!"__base__".equalsIgnoreCase(left) && !"__base__".equalsIgnoreCase(right)) {
         String simpleLeft = simplifyFormKey(left);
         String simpleRight = simplifyFormKey(right);
         return !simpleLeft.isBlank() && !simpleRight.isBlank() && (simpleLeft.equals(simpleRight) || simpleLeft.contains(simpleRight) || simpleRight.contains(simpleLeft));
      } else {
         return "__base__".equalsIgnoreCase(left) && "__base__".equalsIgnoreCase(right);
      }
   }

   private static String simplifyFormKey(String formKey) {
      if (formKey == null) {
         return "";
      }

      String simplified = SpeciesInfo.normalize(formKey);
      simplified = simplified.replace("hisuian", "hisui").replace("alolan", "alola").replace("galarian", "galar").replace("paldean", "paldea");

      for (String noise : List.of("flower", "form", "variant", "aspect", "mode", "style", "pattern", "breed", "props", "sprite", "base")) {
         simplified = simplified.replace(noise, "");
      }

      return simplified;
   }

   private static String prettyFormLabel(String formKey) {
      if (formKey != null && !formKey.isBlank()) {
         String spaced = formKey.replace('_', ' ').replace('-', ' ');
         StringBuilder builder = new StringBuilder();
         boolean capitalizeNext = true;

         for (char character : spaced.toCharArray()) {
            if (capitalizeNext && Character.isLetter(character)) {
               builder.append(Character.toUpperCase(character));
               capitalizeNext = false;
            } else {
               builder.append(character);
            }

            if (character == ' ') {
               capitalizeNext = true;
            }
         }

         return builder.toString();
      } else {
         return "Form";
      }
   }
}
