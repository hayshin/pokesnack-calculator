package dev.hayshin.pokesnackcalc.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class SpeciesInfo {
   private final String key;
   private String displayName;
   private int nationalPokedexNumber = Integer.MAX_VALUE;
   private String resourceId;
   private String primaryType;
   private String secondaryType;
   private final List<String> eggGroups = new ArrayList<>();
   private final Map<String, Integer> evYield = new LinkedHashMap<>();
   private final List<SpeciesInfo.FormInfo> forms = new ArrayList<>();
   private final List<String> baseAspects = new ArrayList<>();
   private final List<String> sources = new ArrayList<>();

   public SpeciesInfo(String text, String value) {
      this.key = normalize(text);
      this.displayName = value != null && !value.isBlank() ? value : text;
   }

   public String key() {
      return this.key;
   }

   public String displayName() {
      return this.displayName;
   }

   public int nationalPokedexNumber() {
      return this.nationalPokedexNumber;
   }

   public String resourceId() {
      return this.resourceId != null && !this.resourceId.isBlank() ? this.resourceId : "cobblemon:" + this.key;
   }

   public String primaryType() {
      return this.primaryType;
   }

   public String secondaryType() {
      return this.secondaryType;
   }

   public List<String> eggGroups() {
      return Collections.unmodifiableList(this.eggGroups);
   }

   public Map<String, Integer> evYield() {
      return Collections.unmodifiableMap(this.evYield);
   }

   public List<SpeciesInfo.FormInfo> forms() {
      return Collections.unmodifiableList(this.forms);
   }

   public List<String> baseAspects() {
      return Collections.unmodifiableList(this.baseAspects);
   }

   public List<String> sources() {
      return Collections.unmodifiableList(this.sources);
   }

   public void setDisplayName(String text) {
      if (text != null && !text.isBlank()) {
         this.displayName = text;
      }
   }

   public void setNationalPokedexNumber(int number) {
      if (number > 0) {
         this.nationalPokedexNumber = number;
      }
   }

   public void setResourceId(String text) {
      if (text != null && !text.isBlank()) {
         this.resourceId = text.toLowerCase(Locale.ROOT);
      }
   }

   public void setPrimaryType(String text) {
      this.primaryType = normalizeNullable(text);
   }

   public void setSecondaryType(String text) {
      this.secondaryType = normalizeNullable(text);
   }

   public void setEggGroups(List<String> texts) {
      this.eggGroups.clear();
      if (texts != null) {
         for (String text : texts) {
            String normalizeNullable = normalizeNullable(text);
            if (normalizeNullable != null && !this.eggGroups.contains(normalizeNullable)) {
               this.eggGroups.add(normalizeNullable);
            }
         }
      }
   }

   public void setEvYield(Map<String, Integer> numberByKey) {
      this.evYield.clear();
      if (numberByKey != null) {
         numberByKey.forEach((item, item2) -> {
            String normalizeStat = normalizeStat(item);
            if (normalizeStat != null && item2 != null) {
               this.evYield.put(normalizeStat, item2);
            }
         });
      }
   }

   public void setBaseAspects(List<String> texts) {
      this.baseAspects.clear();
      if (texts != null) {
         for (String text : texts) {
            if (text != null && !text.isBlank()) {
               this.baseAspects.add(text.toLowerCase(Locale.ROOT));
            }
         }
      }
   }

   public void addForm(SpeciesInfo.FormInfo formInfo) {
      if (formInfo != null && this.forms.stream().noneMatch(item -> item.sameDefinition(formInfo))) {
         this.forms.add(formInfo);
      }
   }

   public void addSource(String text) {
      if (text != null && !text.isBlank() && !this.sources.contains(text)) {
         this.sources.add(text);
      }
   }

   public SpeciesInfo.ResolvedTraits resolveForSpawnString(String text) {
      String value = text == null ? "" : text.toLowerCase(Locale.ROOT);
      SpeciesInfo.FormInfo formInfo = null;
      int number = 0;

      for (SpeciesInfo.FormInfo formInfo2 : this.forms) {
         int matchScore = formInfo2.matchScore(value);
         if (matchScore > number) {
            formInfo = formInfo2;
            number = matchScore;
         }
      }

      return formInfo != null
         ? new SpeciesInfo.ResolvedTraits(
            formInfo.primaryType != null ? formInfo.primaryType : this.primaryType,
            formInfo.secondaryType != null ? formInfo.secondaryType : this.secondaryType,
            formInfo.eggGroups.isEmpty() ? this.eggGroups : formInfo.eggGroups,
            formInfo.evYield.isEmpty() ? this.evYield : formInfo.evYield
         )
         : new SpeciesInfo.ResolvedTraits(this.primaryType, this.secondaryType, this.eggGroups, this.evYield);
   }

   public static String normalize(String text) {
      if (text == null) {
         return "";
      }

      String trimmed = text.toLowerCase(Locale.ROOT).trim();
      int index = trimmed.indexOf(58);
      if (index >= 0 && trimmed.chars().noneMatch(Character::isWhitespace)) {
         trimmed = trimmed.substring(index + 1);
      }

      return trimmed.replaceAll("[^a-z0-9]", "");
   }

   private static String normalizeFormText(String text) {
      String normalize = normalize(text);
      return normalize.replace("hisuian", "hisui").replace("alolan", "alola").replace("galarian", "galar").replace("paldean", "paldea");
   }

   private static String normalizeNullable(String text) {
      return text != null && !text.isBlank() ? text.toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_') : null;
   }

   private static String normalizeStat(String text) {
      String normalizeNullable = normalizeNullable(text);
      if (normalizeNullable == null) {
         return null;
      }

      return switch (normalizeNullable) {
         case "defense" -> "defence";
         case "special_defense", "sp_def", "spdef" -> "special_defence";
         case "special_attack", "sp_atk", "spatk" -> "special_attack";
         default -> normalizeNullable;
      };
   }

   public static final class FormInfo {
      private final String name;
      private final List<String> aspects;
      private final String primaryType;
      private final String secondaryType;
      private final List<String> eggGroups;
      private final Map<String, Integer> evYield;

      public FormInfo(String text, List<String> texts, String value, String text2, List<String> texts2, Map<String, Integer> numberByKey) {
         this.name = text == null ? "" : text.trim();
         this.aspects = texts == null
            ? List.of()
            : texts.stream().filter(item -> item != null && !item.isBlank()).map(item -> item.toLowerCase(Locale.ROOT)).toList();
         this.primaryType = SpeciesInfo.normalizeNullable(value);
         this.secondaryType = SpeciesInfo.normalizeNullable(text2);
         this.eggGroups = texts2 == null ? List.of() : texts2.stream().filter(item -> item != null && !item.isBlank()).map(SpeciesInfo::normalizeNullable).toList();
         LinkedHashMap map = new LinkedHashMap();
         if (numberByKey != null) {
            numberByKey.forEach((item, item2) -> {
               String normalizeStat = SpeciesInfo.normalizeStat(item);
               if (normalizeStat != null && item2 != null) {
                  map.put(normalizeStat, item2);
               }
            });
         }

         this.evYield = Collections.unmodifiableMap(map);
      }

      public String name() {
         return this.name;
      }

      public List<String> aspects() {
         return this.aspects;
      }

      public String primaryType() {
         return this.primaryType;
      }

      public String secondaryType() {
         return this.secondaryType;
      }

      public List<String> eggGroups() {
         return this.eggGroups;
      }

      public Map<String, Integer> evYield() {
         return this.evYield;
      }

      private boolean sameDefinition(SpeciesInfo.FormInfo formInfo) {
         return formInfo != null
            && this.name.equals(formInfo.name)
            && this.aspects.equals(formInfo.aspects)
            && Objects.equals(this.primaryType, formInfo.primaryType)
            && Objects.equals(this.secondaryType, formInfo.secondaryType)
            && this.eggGroups.equals(formInfo.eggGroups)
            && this.evYield.equals(formInfo.evYield);
      }

      public boolean matches(String text) {
         return this.matchScore(text) > 0;
      }

      public int matchScore(String text) {
         if (text != null && !text.isBlank()) {
            String normalizeFormText = SpeciesInfo.normalizeFormText(text);
            byte number = 0;
            String value = SpeciesInfo.normalizeFormText(this.name);
            if (!value.isBlank() && normalizeFormText.contains(value)) {
               number += 4;
            }

            for (String text2 : this.aspects) {
               String normalizeFormText2 = SpeciesInfo.normalizeFormText(text2);
               boolean flag = !normalizeFormText2.isBlank() && normalizeFormText.contains(normalizeFormText2);
               if (!flag) {
                  for (String value2 : text2.split("[-_ ]+")) {
                     String normalizeFormText3 = SpeciesInfo.normalizeFormText(value2);
                     if (normalizeFormText3.length() >= 3
                        && !normalizeFormText3.equals("form")
                        && !normalizeFormText3.equals("breed")
                        && !normalizeFormText3.equals("mode")
                        && !normalizeFormText3.equals("style")
                        && !normalizeFormText3.equals("color")
                        && !normalizeFormText3.equals("colour")
                        && !normalizeFormText3.equals("pattern")
                        && normalizeFormText.contains(normalizeFormText3)) {
                        flag = true;
                        break;
                     }
                  }
               }

               if (flag) {
                  number += 2;
               }
            }

            return number;
         } else {
            return 0;
         }
      }
   }

   public record ResolvedTraits(String primaryType, String secondaryType, List<String> eggGroups, Map<String, Integer> evYield) {
      public boolean hasType(String text) {
         return text == null ? false : text.equals(this.primaryType) || text.equals(this.secondaryType);
      }

      public boolean hasEggGroup(String text) {
         return text != null && this.eggGroups != null && this.eggGroups.contains(text);
      }

      public int evYieldFor(String text) {
         if (text != null && this.evYield != null) {
            String normalizeStat = SpeciesInfo.normalizeStat(text);
            return normalizeStat == null ? 0 : this.evYield.getOrDefault(normalizeStat, 0);
         } else {
            return 0;
         }
      }
   }
}
