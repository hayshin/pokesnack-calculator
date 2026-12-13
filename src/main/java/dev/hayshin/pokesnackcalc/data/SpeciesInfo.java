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
   private double hitboxWidth = 1.0;
   private double hitboxHeight = 1.0;
   private double baseScale = 1.0;

   public SpeciesInfo(String rawKey, String displayName) {
      this.key = normalize(rawKey);
      this.displayName = displayName != null && !displayName.isBlank() ? displayName : rawKey;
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

   public void setDisplayName(String displayName) {
      if (displayName != null && !displayName.isBlank()) {
         this.displayName = displayName;
      }
   }

   public void setNationalPokedexNumber(int nationalPokedexNumber) {
      if (nationalPokedexNumber > 0) {
         this.nationalPokedexNumber = nationalPokedexNumber;
      }
   }

   public void setResourceId(String resourceId) {
      if (resourceId != null && !resourceId.isBlank()) {
         this.resourceId = resourceId.toLowerCase(Locale.ROOT);
      }
   }

   public void setPrimaryType(String type) {
      this.primaryType = normalizeNullable(type);
   }

   public void setSecondaryType(String type) {
      this.secondaryType = normalizeNullable(type);
   }

   public void setEggGroups(List<String> eggGroups) {
      this.eggGroups.clear();
      if (eggGroups != null) {
         for (String eggGroup : eggGroups) {
            String normalized = normalizeNullable(eggGroup);
            if (normalized != null && !this.eggGroups.contains(normalized)) {
               this.eggGroups.add(normalized);
            }
         }
      }
   }

   public double hitboxWidth() {
      return this.hitboxWidth;
   }

   public double hitboxHeight() {
      return this.hitboxHeight;
   }

   public double baseScale() {
      return this.baseScale;
   }

   public void setHitbox(double width, double height) {
      this.hitboxWidth = width;
      this.hitboxHeight = height;
   }

   public void setBaseScale(double baseScale) {
      this.baseScale = baseScale;
   }

   /** Blocks of free space a spawn needs across, as {@code PokemonSpawnDetail.autoLabel} derives it. */
   public int spawnWidth() {
      return (int)Math.ceil((float)this.hitboxWidth * (float)this.baseScale);
   }

   /** Blocks of free space a spawn needs upward. */
   public int spawnHeight() {
      return (int)Math.ceil((float)this.hitboxHeight * (float)this.baseScale);
   }

   public void setEvYield(Map<String, Integer> evYield) {
      this.evYield.clear();
      if (evYield != null) {
         evYield.forEach((stat, amount) -> {
            String normalizedStat = normalizeStat(stat);
            if (normalizedStat != null && amount != null) {
               this.evYield.put(normalizedStat, amount);
            }
         });
      }
   }

   public void setBaseAspects(List<String> aspects) {
      this.baseAspects.clear();
      if (aspects != null) {
         for (String aspect : aspects) {
            if (aspect != null && !aspect.isBlank()) {
               this.baseAspects.add(aspect.toLowerCase(Locale.ROOT));
            }
         }
      }
   }

   public void addForm(SpeciesInfo.FormInfo form) {
      if (form != null && this.forms.stream().noneMatch(existing -> existing.sameDefinition(form))) {
         this.forms.add(form);
      }
   }

   public void addSource(String source) {
      if (source != null && !source.isBlank() && !this.sources.contains(source)) {
         this.sources.add(source);
      }
   }

   /**
    * Types, egg groups and EV yield for a spawn's pokemon expression (for example {@code "raichu alolan"}): the
    * best-matching form's values, falling back to the species' own for anything the form does not override.
    */
   public SpeciesInfo.ResolvedTraits resolveForSpawnString(String pokemonExpression) {
      String expression = pokemonExpression == null ? "" : pokemonExpression.toLowerCase(Locale.ROOT);
      SpeciesInfo.FormInfo bestForm = null;
      int bestScore = 0;

      for (SpeciesInfo.FormInfo form : this.forms) {
         int score = form.matchScore(expression);
         if (score > bestScore) {
            bestForm = form;
            bestScore = score;
         }
      }

      return bestForm != null
         ? new SpeciesInfo.ResolvedTraits(
            bestForm.primaryType != null ? bestForm.primaryType : this.primaryType,
            bestForm.secondaryType != null ? bestForm.secondaryType : this.secondaryType,
            bestForm.eggGroups.isEmpty() ? this.eggGroups : bestForm.eggGroups,
            bestForm.evYield.isEmpty() ? this.evYield : bestForm.evYield
         )
         : new SpeciesInfo.ResolvedTraits(this.primaryType, this.secondaryType, this.eggGroups, this.evYield);
   }

   /** Lowercase alphanumeric key; a namespace prefix such as {@code cobblemon:} is dropped for single tokens. */
   public static String normalize(String name) {
      if (name == null) {
         return "";
      }

      String trimmed = name.toLowerCase(Locale.ROOT).trim();
      int namespaceEnd = trimmed.indexOf(':');
      if (namespaceEnd >= 0 && trimmed.chars().noneMatch(Character::isWhitespace)) {
         trimmed = trimmed.substring(namespaceEnd + 1);
      }

      return trimmed.replaceAll("[^a-z0-9]", "");
   }

   private static String normalizeFormText(String text) {
      String normalized = normalize(text);
      return normalized.replace("hisuian", "hisui").replace("alolan", "alola").replace("galarian", "galar").replace("paldean", "paldea");
   }

   private static String normalizeNullable(String value) {
      return value != null && !value.isBlank() ? value.toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_') : null;
   }

   private static String normalizeStat(String stat) {
      String normalized = normalizeNullable(stat);
      if (normalized == null) {
         return null;
      }

      return switch (normalized) {
         case "defense" -> "defence";
         case "special_defense", "sp_def", "spdef" -> "special_defence";
         case "special_attack", "sp_atk", "spatk" -> "special_attack";
         default -> normalized;
      };
   }

   public static final class FormInfo {
      private final String name;
      private final List<String> aspects;
      private final String primaryType;
      private final String secondaryType;
      private final List<String> eggGroups;
      private final Map<String, Integer> evYield;

      public FormInfo(String name, List<String> aspects, String primaryType, String secondaryType, List<String> eggGroups, Map<String, Integer> evYield) {
         this.name = name == null ? "" : name.trim();
         this.aspects = aspects == null
            ? List.of()
            : aspects.stream().filter(aspect -> aspect != null && !aspect.isBlank()).map(aspect -> aspect.toLowerCase(Locale.ROOT)).toList();
         this.primaryType = SpeciesInfo.normalizeNullable(primaryType);
         this.secondaryType = SpeciesInfo.normalizeNullable(secondaryType);
         this.eggGroups = eggGroups == null
            ? List.of()
            : eggGroups.stream().filter(eggGroup -> eggGroup != null && !eggGroup.isBlank()).map(SpeciesInfo::normalizeNullable).toList();
         Map<String, Integer> normalizedYield = new LinkedHashMap<>();
         if (evYield != null) {
            evYield.forEach((stat, amount) -> {
               String normalizedStat = SpeciesInfo.normalizeStat(stat);
               if (normalizedStat != null && amount != null) {
                  normalizedYield.put(normalizedStat, amount);
               }
            });
         }

         this.evYield = Collections.unmodifiableMap(normalizedYield);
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

      private boolean sameDefinition(SpeciesInfo.FormInfo other) {
         return other != null
            && this.name.equals(other.name)
            && this.aspects.equals(other.aspects)
            && Objects.equals(this.primaryType, other.primaryType)
            && Objects.equals(this.secondaryType, other.secondaryType)
            && this.eggGroups.equals(other.eggGroups)
            && this.evYield.equals(other.evYield);
      }

      public boolean matches(String pokemonExpression) {
         return this.matchScore(pokemonExpression) > 0;
      }

      /** How well this form matches a pokemon expression: +4 for the form name, +2 per matching aspect. */
      public int matchScore(String pokemonExpression) {
         if (pokemonExpression != null && !pokemonExpression.isBlank()) {
            String expression = SpeciesInfo.normalizeFormText(pokemonExpression);
            int score = 0;
            String formName = SpeciesInfo.normalizeFormText(this.name);
            if (!formName.isBlank() && expression.contains(formName)) {
               score += 4;
            }

            for (String aspect : this.aspects) {
               String normalizedAspect = SpeciesInfo.normalizeFormText(aspect);
               boolean aspectMatches = !normalizedAspect.isBlank() && expression.contains(normalizedAspect);
               if (!aspectMatches) {
                  for (String word : aspect.split("[-_ ]+")) {
                     String normalizedWord = SpeciesInfo.normalizeFormText(word);
                     if (normalizedWord.length() >= 3
                        && !normalizedWord.equals("form")
                        && !normalizedWord.equals("breed")
                        && !normalizedWord.equals("mode")
                        && !normalizedWord.equals("style")
                        && !normalizedWord.equals("color")
                        && !normalizedWord.equals("colour")
                        && !normalizedWord.equals("pattern")
                        && expression.contains(normalizedWord)) {
                        aspectMatches = true;
                        break;
                     }
                  }
               }

               if (aspectMatches) {
                  score += 2;
               }
            }

            return score;
         } else {
            return 0;
         }
      }
   }

   public record ResolvedTraits(String primaryType, String secondaryType, List<String> eggGroups, Map<String, Integer> evYield) {
      public boolean hasType(String type) {
         return type == null ? false : type.equals(this.primaryType) || type.equals(this.secondaryType);
      }

      public boolean hasEggGroup(String eggGroup) {
         return eggGroup != null && this.eggGroups != null && this.eggGroups.contains(eggGroup);
      }

      public int evYieldFor(String stat) {
         if (stat != null && this.evYield != null) {
            String normalizedStat = SpeciesInfo.normalizeStat(stat);
            return normalizedStat == null ? 0 : this.evYield.getOrDefault(normalizedStat, 0);
         } else {
            return 0;
         }
      }
   }
}
