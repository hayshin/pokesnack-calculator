package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class FormSpriteKeyResolver {
   private FormSpriteKeyResolver() {
   }

   public static List<String> spriteKeys(SpeciesInfo species, String text, String value) {
      LinkedHashSet linkedHashSet = new LinkedHashSet();
      if (text != null && !text.isBlank() && !"__base__".equalsIgnoreCase(text)) {
         String text2 = species == null ? "" : SpeciesInfo.normalize(species.key());
         String normalize = SpeciesInfo.normalize(text);
         String normalize2 = SpeciesInfo.normalize(value);
         String value2 = normalize + normalize2;
         switch (text2) {
            case "pikachu":
               addIfContains(linkedHashSet, value2, "alolabias", "alolabias");
               addIfContains(linkedHashSet, value2, "rockstar", "rockstar");
               addIfContains(linkedHashSet, value2, "popstar", "popstar");
               addIfContains(linkedHashSet, value2, "phd", "phd");
               addIfContains(linkedHashSet, value2, "libre", "libre");
               addIfContains(linkedHashSet, value2, "belle", "belle");
               addIfContains(linkedHashSet, value2, "cosplay", "cosplay");
               break;
            case "raichu":
               addIfContains(linkedHashSet, value2, "alola", "alolan");
               break;
            case "electrode":
               addIfContains(linkedHashSet, value2, "hisui", "hisuian");
               break;
            case "cyndaquil":
            case "quilava":
               addIfContains(linkedHashSet, value2, "hisuibias", "hisuibias");
               break;
            case "pichu":
               addIfContains(linkedHashSet, value2, "alolabias", "alolabias");
               break;
            case "miltank":
               addIfContains(linkedHashSet, value2, "brown", "brownmushroom");
               addIfContains(linkedHashSet, value2, "red", "redmushroom");
               break;
            case "keldeo":
               addIfContains(linkedHashSet, value2, "ordinary", "__base__");
               addIfContains(linkedHashSet, value2, "resolute", "resolute");
               break;
            case "castform":
               addIfContains(linkedHashSet, value2, "normal", "__base__");
               break;
            case "basculin":
               addIfContains(linkedHashSet, value2, "red", "redstripe");
               addIfContains(linkedHashSet, value2, "blue", "bluestripe");
               addIfContains(linkedHashSet, value2, "white", "whitestripe");
               break;
            case "cherrim":
               addIfContains(linkedHashSet, value2, "overcast", "__base__");
               addIfContains(linkedHashSet, value2, "sunshine", "sunshine");
               break;
            case "tauros":
               addIfContains(linkedHashSet, value2, "kanto", "__base__");
               addIfContains(linkedHashSet, value2, "combat", "combat");
               addIfContains(linkedHashSet, value2, "blaze", "blaze");
               addIfContains(linkedHashSet, value2, "aqua", "aqua");
               break;
            case "sinistea":
            case "polteageist":
               addIfContains(linkedHashSet, value2, "phony", "__base__");
               addIfContains(linkedHashSet, value2, "antique", "antique");
               break;
            case "indeedee":
               addIfContains(linkedHashSet, value2, "female", "female");
               addIfContains(linkedHashSet, value2, "male", "male");
               break;
            case "poltchageist":
               addIfContains(linkedHashSet, value2, "counterfeit", "__base__");
               addIfContains(linkedHashSet, value2, "artisan", "artisan");
               break;
            case "sinistcha":
               addIfContains(linkedHashSet, value2, "unremarkable", "__base__");
               addIfContains(linkedHashSet, value2, "masterpiece", "masterpiece");
               break;
            case "maushold":
               addIfContains(linkedHashSet, value2, "three", "__base__");
               addIfContains(linkedHashSet, value2, "four", "four");
               break;
            case "minior":
               if (value2.contains("meteor") && !value2.contains("core")) {
                  linkedHashSet.add("__base__");
               }

               for (String text3 : List.of("red", "orange", "yellow", "green", "blue", "indigo", "violet")) {
                  if (value2.contains(text3)) {
                     linkedHashSet.add(text3);
                  }
               }
               break;
            case "magikarp":
               addMagikarpKey(linkedHashSet, normalize2);
               break;
            case "whiscash":
               addIfContains(linkedHashSet, value2, "nero", "nero");
               break;
            case "wooper":
               addIfContains(linkedHashSet, value2, "heart", "heart");
         }

         if (!normalize2.isBlank()) {
            linkedHashSet.add(normalize2);
            addGenericLabelAliases(linkedHashSet, normalize2);
         }

         addRegionalAliases(linkedHashSet, normalize2);
         return new ArrayList<>(linkedHashSet);
      } else {
         linkedHashSet.add("__base__");
         return List.copyOf(linkedHashSet);
      }
   }

   private static void addGenericLabelAliases(Set<String> texts, String text) {
      for (String value : List.of("form", "pattern", "style", "cloak", "breed", "flower", "sea", "core", "plumage", "size", "mode", "trim", "color", "colour")) {
         if (text.endsWith(value) && text.length() > value.length()) {
            texts.add(text.substring(0, text.length() - value.length()));
         }
      }
   }

   private static void addMagikarpKey(Set<String> texts, String text) {
      switch (text) {
         case "calicoorangewhite":
            texts.add("calico1");
            break;
         case "calicoorangewhiteblack":
            texts.add("calico2");
            break;
         case "calicowhiteorange":
            texts.add("calico3");
            break;
         case "calicoorangegold":
            texts.add("calico4");
            break;
         case "orangetwotone":
            texts.add("twotone");
            break;
         case "orangeorca":
            texts.add("orca");
            break;
         case "orangedapples":
            texts.add("dapples");
      }
   }

   private static void addRegionalAliases(Set<String> texts, String text) {
      switch (text) {
         case "alola":
         case "alolan":
            texts.add("alolan");
            texts.add("alola");
            break;
         case "hisui":
         case "hisuian":
            texts.add("hisuian");
            texts.add("hisui");
            break;
         case "galar":
         case "galarian":
            texts.add("galarian");
            texts.add("galar");
            break;
         case "paldea":
         case "paldean":
            texts.add("paldean");
            texts.add("paldea");
      }
   }

   private static void addIfContains(Set<String> texts, String text, String value, String text2) {
      if (text.contains(value)) {
         texts.add(text2);
      }
   }
}
