package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class FormSpriteKeyResolver {
   private FormSpriteKeyResolver() {
   }

   public static List<String> spriteKeys(SpeciesInfo species, String formKey, String formLabel) {
      LinkedHashSet keys = new LinkedHashSet();
      if (formKey != null && !formKey.isBlank() && !"__base__".equalsIgnoreCase(formKey)) {
         String speciesKey = species == null ? "" : SpeciesInfo.normalize(species.key());
         String normalizedKey = SpeciesInfo.normalize(formKey);
         String normalizedLabel = SpeciesInfo.normalize(formLabel);
         String formText = normalizedKey + normalizedLabel;
         switch (speciesKey) {
            case "pikachu":
               addIfContains(keys, formText, "alolabias", "alolabias");
               addIfContains(keys, formText, "rockstar", "rockstar");
               addIfContains(keys, formText, "popstar", "popstar");
               addIfContains(keys, formText, "phd", "phd");
               addIfContains(keys, formText, "libre", "libre");
               addIfContains(keys, formText, "belle", "belle");
               addIfContains(keys, formText, "cosplay", "cosplay");
               break;
            case "raichu":
               addIfContains(keys, formText, "alola", "alolan");
               break;
            case "electrode":
               addIfContains(keys, formText, "hisui", "hisuian");
               break;
            case "cyndaquil":
            case "quilava":
               addIfContains(keys, formText, "hisuibias", "hisuibias");
               break;
            case "pichu":
               addIfContains(keys, formText, "alolabias", "alolabias");
               break;
            case "miltank":
               addIfContains(keys, formText, "brown", "brownmushroom");
               addIfContains(keys, formText, "red", "redmushroom");
               break;
            case "keldeo":
               addIfContains(keys, formText, "ordinary", "__base__");
               addIfContains(keys, formText, "resolute", "resolute");
               break;
            case "castform":
               addIfContains(keys, formText, "normal", "__base__");
               break;
            case "basculin":
               addIfContains(keys, formText, "red", "redstripe");
               addIfContains(keys, formText, "blue", "bluestripe");
               addIfContains(keys, formText, "white", "whitestripe");
               break;
            case "cherrim":
               addIfContains(keys, formText, "overcast", "__base__");
               addIfContains(keys, formText, "sunshine", "sunshine");
               break;
            case "tauros":
               addIfContains(keys, formText, "kanto", "__base__");
               addIfContains(keys, formText, "combat", "combat");
               addIfContains(keys, formText, "blaze", "blaze");
               addIfContains(keys, formText, "aqua", "aqua");
               break;
            case "sinistea":
            case "polteageist":
               addIfContains(keys, formText, "phony", "__base__");
               addIfContains(keys, formText, "antique", "antique");
               break;
            case "indeedee":
               addIfContains(keys, formText, "female", "female");
               addIfContains(keys, formText, "male", "male");
               break;
            case "poltchageist":
               addIfContains(keys, formText, "counterfeit", "__base__");
               addIfContains(keys, formText, "artisan", "artisan");
               break;
            case "sinistcha":
               addIfContains(keys, formText, "unremarkable", "__base__");
               addIfContains(keys, formText, "masterpiece", "masterpiece");
               break;
            case "maushold":
               addIfContains(keys, formText, "three", "__base__");
               addIfContains(keys, formText, "four", "four");
               break;
            case "minior":
               if (formText.contains("meteor") && !formText.contains("core")) {
                  keys.add("__base__");
               }

               for (String color : List.of("red", "orange", "yellow", "green", "blue", "indigo", "violet")) {
                  if (formText.contains(color)) {
                     keys.add(color);
                  }
               }
               break;
            case "magikarp":
               addMagikarpKey(keys, normalizedLabel);
               break;
            case "whiscash":
               addIfContains(keys, formText, "nero", "nero");
               break;
            case "wooper":
               addIfContains(keys, formText, "heart", "heart");
         }

         if (!normalizedLabel.isBlank()) {
            keys.add(normalizedLabel);
            addGenericLabelAliases(keys, normalizedLabel);
         }

         addRegionalAliases(keys, normalizedLabel);
         return new ArrayList<>(keys);
      } else {
         keys.add("__base__");
         return List.copyOf(keys);
      }
   }

   private static void addGenericLabelAliases(Set<String> keys, String label) {
      for (String suffix : List.of("form", "pattern", "style", "cloak", "breed", "flower", "sea", "core", "plumage", "size", "mode", "trim", "color", "colour")) {
         if (label.endsWith(suffix) && label.length() > suffix.length()) {
            keys.add(label.substring(0, label.length() - suffix.length()));
         }
      }
   }

   private static void addMagikarpKey(Set<String> keys, String label) {
      switch (label) {
         case "calicoorangewhite":
            keys.add("calico1");
            break;
         case "calicoorangewhiteblack":
            keys.add("calico2");
            break;
         case "calicowhiteorange":
            keys.add("calico3");
            break;
         case "calicoorangegold":
            keys.add("calico4");
            break;
         case "orangetwotone":
            keys.add("twotone");
            break;
         case "orangeorca":
            keys.add("orca");
            break;
         case "orangedapples":
            keys.add("dapples");
      }
   }

   private static void addRegionalAliases(Set<String> keys, String label) {
      switch (label) {
         case "alola":
         case "alolan":
            keys.add("alolan");
            keys.add("alola");
            break;
         case "hisui":
         case "hisuian":
            keys.add("hisuian");
            keys.add("hisui");
            break;
         case "galar":
         case "galarian":
            keys.add("galarian");
            keys.add("galar");
            break;
         case "paldea":
         case "paldean":
            keys.add("paldean");
            keys.add("paldea");
      }
   }

   private static void addIfContains(Set<String> keys, String formText, String needle, String key) {
      if (formText.contains(needle)) {
         keys.add(key);
      }
   }
}
