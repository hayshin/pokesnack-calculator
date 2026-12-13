package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

public final class MinimapSpriteResolver {
   private static final String XAERO_NAMESPACE = "xaerominimap";
   private static final String ICON_ROOT = "entity/icon";
   private static final long FORM_CYCLE_MILLIS = 2500L;
   private static final int MAX_PENDING_FORM_JOBS = 24;
   private static ResourceManager indexedManager;
   private static boolean indexReady;
   private static List<MinimapSpriteResolver.Candidate> candidates = List.of();
   private static Map<Integer, List<MinimapSpriteResolver.Candidate>> candidatesByDex = Map.of();
   private static final Map<String, List<MinimapSpriteResolver.SpriteRef>> RESOLVED = new ConcurrentHashMap<>();
   private static final Map<String, List<MinimapSpriteResolver.FormSpriteOption>> FORM_OPTIONS = new ConcurrentHashMap<>();
   private static final Map<String, Map<String, MinimapSpriteResolver.SpriteRef>> FORM_SPRITES = new ConcurrentHashMap<>();
   private static final Map<Identifier, MinimapSpriteResolver.Dimensions> DIMENSIONS = new ConcurrentHashMap<>();
   private static final Set<Identifier> NEAREST_FILTERED = ConcurrentHashMap.newKeySet();
   static final Set<String> PENDING_FORMS = ConcurrentHashMap.newKeySet();
   private static volatile long generation;
   private static volatile long lastAuditGeneration = -1L;
   private static final ExecutorService FORM_WORKER = Executors.newSingleThreadExecutor(item -> {
      Thread thread = new Thread(item, "PokeSnack Calculator Sprite Forms");
      thread.setDaemon(true);
      thread.setPriority(1);
      return thread;
   });

   private MinimapSpriteResolver() {
   }

   public static MinimapSpriteResolver.SpriteRef spriteFor(SpeciesInfo species) {
      return spriteFor(species, false);
   }

   public static MinimapSpriteResolver.SpriteRef spriteFor(SpeciesInfo species, boolean flag) {
      if (species == null) {
         return null;
      }

      ensureIndex();
      String resourceId = species.resourceId();
      List<MinimapSpriteResolver.SpriteRef> spriteRefs = RESOLVED.get(resourceId);
      if (spriteRefs == null) {
         MinimapSpriteResolver.SpriteRef base = resolveBase(species);
         spriteRefs = base == null ? List.of() : List.of(base);
         RESOLVED.put(resourceId, spriteRefs);
      }

      if (flag && !FORM_OPTIONS.containsKey(resourceId)) {
         scheduleForms(species);
      }

      if (spriteRefs.isEmpty()) {
         return null;
      } else if (flag && spriteRefs.size() != 1) {
         int number = (int)(System.currentTimeMillis() / 2500L % spriteRefs.size());
         return (MinimapSpriteResolver.SpriteRef)spriteRefs.get(number);
      } else {
         return (MinimapSpriteResolver.SpriteRef)spriteRefs.get(0);
      }
   }

   public static MinimapSpriteResolver.SpriteRef spriteFor(SpeciesInfo species, String text) {
      return spriteForSpawnForm(species, text, text);
   }

   public static MinimapSpriteResolver.SpriteRef spriteForSpawnForm(SpeciesInfo species, String text, String value) {
      if (species == null) {
         return null;
      }

      ensureIndex();
      String resourceId = species.resourceId();
      if (!FORM_OPTIONS.containsKey(resourceId)) {
         scheduleForms(species);
      }

      Map map = FORM_SPRITES.getOrDefault(resourceId, Map.of());

      for (String text2 : FormSpriteKeyResolver.spriteKeys(species, text, value)) {
         MinimapSpriteResolver.SpriteRef spriteRef2 = (MinimapSpriteResolver.SpriteRef)map.get("__base__".equals(text2) ? text2 : SpeciesInfo.normalize(text2));
         if (spriteRef2 != null) {
            return spriteRef2;
         }
      }

      MinimapSpriteResolver.SpriteRef spriteRef = (MinimapSpriteResolver.SpriteRef)map.get("__base__");
      return spriteRef != null ? spriteRef : resolveBase(species);
   }

   public static List<MinimapSpriteResolver.FormSpriteOption> formOptions(SpeciesInfo species) {
      if (species != null && !isCollapsedVisualSpecies(species)) {
         ensureIndex();
         if (!FORM_OPTIONS.containsKey(species.resourceId())) {
            scheduleForms(species);
         }

         return FORM_OPTIONS.getOrDefault(species.resourceId(), List.of());
      } else {
         return List.of();
      }
   }

   public static void useNearest(MinimapSpriteResolver.SpriteRef spriteRef) {
      if (spriteRef != null && spriteRef.texture() != null && NEAREST_FILTERED.add(spriteRef.texture())) {
         try {
            MinecraftClient.getInstance().getTextureManager().getTexture(spriteRef.texture()).setFilter(false, false);
         } catch (Throwable error) {
            NEAREST_FILTERED.remove(spriteRef.texture());
         }
      }
   }

   public static void auditInstalledMappings() {
      ensureIndex();
      long number = generation;
      if (indexReady && !candidates.isEmpty() && lastAuditGeneration != number) {
         lastAuditGeneration = number;
         FORM_WORKER.execute(
            () -> {
               try {
                  DataIndex index = DataIndex.get();
                  List<String> texts = new ArrayList<>();
                  int value = 0;
                  int number2 = 0;
                  int value2 = 0;

                  for (SpeciesInfo species : index.browserSpecies()) {
                     if (number != generation) {
                        return;
                     }

                     List<MinimapSpriteResolver.Candidate> matchingCandidates = matchingCandidates(species);
                     String text = matchingCandidates.isEmpty() ? "missing" : matchingCandidates.get(0).id.toString();
                     if (matchingCandidates.isEmpty()) {
                        value++;
                     }

                     Map<String, MinimapSpriteResolver.Candidate> candidateByKey = new LinkedHashMap<>();

                     for (MinimapSpriteResolver.Candidate candidate2 : matchingFormCandidates(species)) {
                        String rawSuffixAfterSpecies = rawSuffixAfterSpecies(candidate2.rawBase, species);
                        if (rawSuffixAfterSpecies != null) {
                           String text2 = rawSuffixAfterSpecies.isBlank() ? "__base__" : SpeciesInfo.normalize(rawSuffixAfterSpecies);
                           if (!text2.isBlank()) {
                              candidateByKey.putIfAbsent(text2, candidate2);
                           }
                        }
                     }

                     List<String> texts2 = new ArrayList<>();

                     for (DataIndex.FormSpawnOption formSpawnOption : index.spawnFormOptions(species.key())) {
                        MinimapSpriteResolver.Candidate candidate2 = null;

                        for (String text2 : FormSpriteKeyResolver.spriteKeys(species, formSpawnOption.key(), formSpawnOption.label())) {
                           candidate2 = (MinimapSpriteResolver.Candidate)candidateByKey.get("__base__".equals(text2) ? text2 : SpeciesInfo.normalize(text2));
                           if (candidate2 != null) {
                              break;
                           }
                        }

                        if (candidate2 == null) {
                           number2++;
                           texts2.add(formSpawnOption.key() + "=missing");
                        } else {
                           value2++;
                           texts2.add(formSpawnOption.key() + "=" + candidate2.id);
                        }
                     }

                     if (!texts2.isEmpty() || matchingCandidates.isEmpty()) {
                         List<String> texts3 = matchingCandidates.stream().limit(12L).map(item -> item.id.toString()).toList();
                        String text2 = matchingCandidates.size() > texts3.size() ? " +" + (matchingCandidates.size() - texts3.size()) + " more" : "";
                        texts.add(
                           "SPRITE species="
                              + species.key()
                              + " base="
                              + text
                              + " selectableForms="
                              + texts2
                              + " cycleCount="
                              + matchingCandidates.size()
                              + " cyclePreview="
                              + texts3
                              + text2
                        );
                     }
                  }

                  texts.add(
                     0,
                     "SPRITE-SUMMARY candidates="
                        + candidates.size()
                        + " species="
                        + index.browserSpecies().size()
                        + " missingBase="
                        + value
                        + " mappedSelectableForms="
                        + value2
                        + " missingSelectableForms="
                        + number2
                  );
                  SessionDiagnostics.auditLines(texts);
               } catch (Throwable error) {
                  SessionDiagnostics.error("sprite-audit", error);
               }
            }
         );
      }
   }

   public static void invalidate() {
      generation++;
      indexedManager = null;
      indexReady = false;
      candidates = List.of();
      candidatesByDex = Map.of();
      RESOLVED.clear();
      FORM_OPTIONS.clear();
      FORM_SPRITES.clear();
      DIMENSIONS.clear();
      NEAREST_FILTERED.clear();
      PENDING_FORMS.clear();
      lastAuditGeneration = -1L;
   }

   private static synchronized void ensureIndex() {
      MinecraftClient instance = MinecraftClient.getInstance();
      if (instance != null) {
         ResourceManager resourceManager = instance.getResourceManager();
         if (resourceManager != indexedManager || !indexReady) {
            generation++;
            indexedManager = resourceManager;
            indexReady = false;
            RESOLVED.clear();
            FORM_OPTIONS.clear();
            FORM_SPRITES.clear();
            DIMENSIONS.clear();
            PENDING_FORMS.clear();

            Map<Identifier, Resource> resourceById;
            try {
               resourceById = resourceManager.findResources(
                  "entity/icon",
                  item -> "xaerominimap".equals(item.getNamespace()) && item.getPath().endsWith(".png") && item.getPath().contains("/sprite/")
               );
            } catch (RuntimeException error) {
               candidates = List.of();
               candidatesByDex = Map.of();
               indexReady = true;
               return;
            }

            List<MinimapSpriteResolver.Candidate> value = new ArrayList<>(resourceById.size());
            Map<Integer, List<MinimapSpriteResolver.Candidate>> candidatesByNumber = new HashMap<>();

            for (Entry<Identifier, Resource> entry : resourceById.entrySet()) {
               Identifier key2 = entry.getKey();
               String lower = key2.getPath().toLowerCase(Locale.ROOT);
               Resource resource2;
               String text;
               if (!isVanillaMobIcon(lower, text = (resource2 = entry.getValue()).getPackId() == null ? "" : resource2.getPackId().toLowerCase(Locale.ROOT))
                  && !isUnwantedSpriteTree(lower)) {
                  String part = lower.substring(lower.lastIndexOf(47) + 1, lower.length() - 4);
                  MinimapSpriteResolver.Candidate candidate2 = new MinimapSpriteResolver.Candidate(
                     key2, resource2, normalize(part), part.toLowerCase(Locale.ROOT), lower, text
                  );
                  value.add(candidate2);
                  int leadingDex = leadingDex(part);
                  if (leadingDex > 0) {
                     candidatesByNumber.computeIfAbsent(leadingDex, item -> new ArrayList<>()).add(candidate2);
                  }
               }
            }

            candidates = List.copyOf(value);
            Map<Integer, List<MinimapSpriteResolver.Candidate>> candidatesByNumber2 = new HashMap<>();
            candidatesByNumber.forEach((item, item2) -> candidatesByNumber2.put(item, List.copyOf(item2)));
            candidatesByDex = Map.copyOf(candidatesByNumber2);
            indexReady = true;
         }
      }
   }

   private static int leadingDex(String text) {
      if (text != null && !text.isBlank()) {
         int number = 0;

         while (number < text.length() && Character.isDigit(text.charAt(number))) {
            number++;
         }

         if (number != 0 && number <= 4) {
            char character;
            if (number < text.length() && (character = text.charAt(number)) != '_' && character != '-') {
               return -1;
            }

            try {
               return Integer.parseInt(text.substring(0, number));
            } catch (NumberFormatException error) {
               return -1;
            }
         } else {
            return -1;
         }
      } else {
         return -1;
      }
   }

   private static List<MinimapSpriteResolver.Candidate> candidatePool(SpeciesInfo species) {
      int number = species == null ? Integer.MAX_VALUE : species.nationalPokedexNumber();
      List list;
      return number != Integer.MAX_VALUE && (list = candidatesByDex.get(number)) != null && !list.isEmpty() ? list : candidates;
   }

   private static MinimapSpriteResolver.SpriteRef resolveBase(SpeciesInfo species) {
      List matchingCandidates = matchingCandidates(species);
      if (matchingCandidates.isEmpty()) {
         return null;
      }

      MinimapSpriteResolver.Candidate value = (MinimapSpriteResolver.Candidate)matchingCandidates.get(0);
      MinimapSpriteResolver.Dimensions dimensions = DIMENSIONS.computeIfAbsent(value.id, item -> readDimensions(value.resource));
      return new MinimapSpriteResolver.SpriteRef(value.id, dimensions.width, dimensions.height);
   }

   private static void scheduleForms(SpeciesInfo species) {
      if (species != null && !isCollapsedVisualSpecies(species) && indexReady) {
         String resourceId = species.resourceId();
         if (!FORM_OPTIONS.containsKey(resourceId) && !PENDING_FORMS.contains(resourceId)) {
            List candidatePool = candidatePool(species);
            if (candidatePool.size() <= 1) {
               FORM_OPTIONS.putIfAbsent(resourceId, List.of());
            } else if (PENDING_FORMS.size() < 24 && PENDING_FORMS.add(resourceId)) {
               long number = generation;
               FORM_WORKER.execute(
                  () -> {
                     long startNanos = System.nanoTime();

                     try {
                        MinimapSpriteResolver.Resolution all = resolveAll(species);
                        if (number == generation) {
                           if (!all.sprites().isEmpty()) {
                              RESOLVED.put(resourceId, all.sprites());
                           }

                           FORM_OPTIONS.put(resourceId, all.options());
                           FORM_SPRITES.put(resourceId, all.byForm());
                           long value = (System.nanoTime() - startNanos) / 1000000L;
                           if (value >= 20L || all.options().size() >= 8) {
                              SessionDiagnostics.event(
                                 "sprite-forms-ready",
                                 "pokemon=" + species.key() + " forms=" + all.options().size() + " sprites=" + all.sprites().size() + " elapsedMs=" + value
                              );
                           }

                           return;
                        }
                     } catch (Throwable error) {
                        SessionDiagnostics.error("sprite-form-resolve", error);
                        return;
                     } finally {
                        PENDING_FORMS.remove(resourceId);
                     }
                  }
               );
            }
         }
      }
   }

   private static MinimapSpriteResolver.Resolution resolveAll(SpeciesInfo species) {
      List<MinimapSpriteResolver.Candidate> matchingFormCandidates = matchingFormCandidates(species);
      if (matchingFormCandidates.isEmpty()) {
         return new MinimapSpriteResolver.Resolution(List.of(), List.of(), Map.of());
      }

      List<MinimapSpriteResolver.Candidate> matchingCandidates = matchingCandidates(species);
      List<MinimapSpriteResolver.SpriteRef> spriteRefs = new ArrayList<>(matchingCandidates.size());

      for (MinimapSpriteResolver.Candidate value : matchingCandidates) {
         MinimapSpriteResolver.Dimensions dimensions = DIMENSIONS.computeIfAbsent(value.id, item -> readDimensions(value.resource));
         spriteRefs.add(new MinimapSpriteResolver.SpriteRef(value.id, dimensions.width, dimensions.height));
      }

      Map<String, MinimapSpriteResolver.FormSpriteOption> formSpriteOptionByKey = new LinkedHashMap<>();
      Map<String, MinimapSpriteResolver.SpriteRef> spriteRefByKey = new LinkedHashMap<>();

      for (MinimapSpriteResolver.Candidate value : matchingFormCandidates) {
         MinimapSpriteResolver.Dimensions dimensions = DIMENSIONS.computeIfAbsent(value.id, item -> readDimensions(value.resource));
         MinimapSpriteResolver.SpriteRef spriteRef = new MinimapSpriteResolver.SpriteRef(value.id, dimensions.width, dimensions.height);
         String rawSuffixAfterSpecies = rawSuffixAfterSpecies(value.rawBase, species);
         if (rawSuffixAfterSpecies != null && rawSuffixAfterSpecies.isBlank()) {
            spriteRefByKey.putIfAbsent("__base__", spriteRef);
         } else {
            String text;
            if (rawSuffixAfterSpecies != null && !rawSuffixAfterSpecies.isBlank() && !(text = SpeciesInfo.normalize(rawSuffixAfterSpecies)).isBlank()) {
               String friendlySpriteFormLabel = friendlySpriteFormLabel(species, rawSuffixAfterSpecies);
               formSpriteOptionByKey.putIfAbsent(text, new MinimapSpriteResolver.FormSpriteOption(text, friendlySpriteFormLabel));
               spriteRefByKey.putIfAbsent(text, spriteRef);
            }
         }
      }

      return new MinimapSpriteResolver.Resolution(List.copyOf(spriteRefs), List.copyOf(formSpriteOptionByKey.values()), Map.copyOf(spriteRefByKey));
   }

   private static List<MinimapSpriteResolver.Candidate> matchingCandidates(SpeciesInfo species) {
      if (species == null) {
         return List.of();
      }

      String normalize = SpeciesInfo.normalize(species.key());
      if (normalize.isBlank()) {
         return List.of();
      }

      int nationalPokedexNumber = species.nationalPokedexNumber();
      String text = nationalPokedexNumber == Integer.MAX_VALUE ? "" : Integer.toString(nationalPokedexNumber);
      String value = nationalPokedexNumber == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%03d", nationalPokedexNumber);
      String text2 = nationalPokedexNumber == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%04d", nationalPokedexNumber);
      return candidatePool(species)
         .stream()
         .map(item -> new MinimapSpriteResolver.ScoredCandidate(item, score(item, normalize, text, value, text2)))
         .filter(scoredCandidate -> scoredCandidate.score < Integer.MAX_VALUE)
         .filter(scoredCandidate -> !isShiny(scoredCandidate.candidate))
         .filter(scoredCandidate -> isAllowedCycleSprite(scoredCandidate.candidate, species, normalize, text, value, text2))
         .sorted(Comparator.comparingInt(MinimapSpriteResolver.ScoredCandidate::score).thenComparing(item -> item.candidate.id.toString()))
         .map(MinimapSpriteResolver.ScoredCandidate::candidate)
         .distinct()
         .toList();
   }

   private static List<MinimapSpriteResolver.Candidate> matchingFormCandidates(SpeciesInfo species) {
      if (species == null) {
         return List.of();
      }

      String normalize = SpeciesInfo.normalize(species.key());
      if (normalize.isBlank()) {
         return List.of();
      }

      int nationalPokedexNumber = species.nationalPokedexNumber();
      String text = nationalPokedexNumber == Integer.MAX_VALUE ? "" : Integer.toString(nationalPokedexNumber);
      String value = nationalPokedexNumber == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%03d", nationalPokedexNumber);
      String text2 = nationalPokedexNumber == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%04d", nationalPokedexNumber);
      return candidatePool(species)
         .stream()
         .map(item -> new MinimapSpriteResolver.ScoredCandidate(item, score(item, normalize, text, value, text2)))
         .filter(scoredCandidate -> scoredCandidate.score < Integer.MAX_VALUE)
         .filter(scoredCandidate -> !isShiny(scoredCandidate.candidate))
         .filter(scoredCandidate -> isAllowedFormSprite(scoredCandidate.candidate, species, normalize, text, value, text2))
         .sorted(Comparator.comparingInt(MinimapSpriteResolver.ScoredCandidate::score).thenComparing(item -> item.candidate.id.toString()))
         .map(MinimapSpriteResolver.ScoredCandidate::candidate)
         .distinct()
         .toList();
   }

   private static boolean isCollapsedVisualSpecies(SpeciesInfo species) {
      return false;
   }

   private static String rawSuffixAfterSpecies(String text, SpeciesInfo species) {
      if (text != null && species != null) {
         String lower = text.toLowerCase(Locale.ROOT);
         int nationalPokedexNumber = species.nationalPokedexNumber();
         if (nationalPokedexNumber != Integer.MAX_VALUE) {
            for (String value2 : List.of(String.format(Locale.ROOT, "%04d_", nationalPokedexNumber), String.format(Locale.ROOT, "%03d_", nationalPokedexNumber), nationalPokedexNumber + "_")) {
               String text3 = value2;
               if (lower.startsWith(text3)) {
                  lower = lower.substring(text3.length());
                  break;
               }
            }
         }

         String value = species.key().toLowerCase(Locale.ROOT).replace('-', '_');
         if (lower.equals(value)) {
            return "";
         }

         if (lower.startsWith(value + "_")) {
            return lower.substring(value.length() + 1);
         }

         String normalize = SpeciesInfo.normalize(lower);
         String text2;
         return normalize.startsWith(text2 = SpeciesInfo.normalize(species.key())) && normalize.length() > text2.length() ? normalize.substring(text2.length()) : null;
      } else {
         return null;
      }
   }

   private static String friendlySpriteFormLabel(SpeciesInfo species, String text) {
      String value = text == null ? "" : text.toLowerCase(Locale.ROOT).replace('-', '_');
      if ("floette".equals(SpeciesInfo.normalize(species.key()))) {
         if (value.equals("eternal")) {
            return "Eternal Flower";
         }

         if (value.matches("red|yellow|orange|blue|white|pink|purple|black|green|cyan|brown")) {
            return prettyWords(value) + " Flower";
         }
      }

      return prettyWords(value);
   }

   private static String prettyWords(String text) {
      if (text != null && !text.isBlank()) {
         String value = text.replace('_', ' ').replace('-', ' ');
         StringBuilder builder = new StringBuilder(value.length());
         boolean flag = true;

         for (char character : value.toCharArray()) {
            if (flag && Character.isLetter(character)) {
               builder.append(Character.toUpperCase(character));
               flag = false;
            } else {
               builder.append(character);
            }

            if (character == ' ') {
               flag = true;
            }
         }

         return builder.toString();
      } else {
         return "Form";
      }
   }

   private static boolean isUnwantedSpriteTree(String text) {
      if (text == null) {
         return false;
      }

      String lower = text.toLowerCase(Locale.ROOT);
      return lower.contains("/sprite/shiny/")
         || lower.contains("/sprite/shiny_raw/")
         || lower.contains("/sprite/radiant/")
         || lower.contains("/sprite/regular_raw/")
         || lower.contains("/sprite/raw/");
   }

   private static boolean isAllowedCycleSprite(MinimapSpriteResolver.Candidate value, SpeciesInfo species, String text, String text2, String value2, String text3) {
      String normalizedBase2 = value.normalizedBase;
      String suffixAfterSpecies = suffixAfterSpecies(normalizedBase2, text, text2, value2, text3);
      if (suffixAfterSpecies == null) {
         return false;
      }

      if (suffixAfterSpecies.isBlank()) {
         return true;
      }

      String value3 = value.path == null ? "" : value.path.toLowerCase(Locale.ROOT);
      return !value3.contains("/sprite/regular/")
         ? false
         : !suffixAfterSpecies.contains("shiny")
            && !suffixAfterSpecies.contains("radiant")
            && !suffixAfterSpecies.contains("bias")
            && !suffixAfterSpecies.endsWith("alt")
            && !suffixAfterSpecies.contains("terastallizes")
            && !suffixAfterSpecies.contains("overdrive");
   }

   private static boolean isAllowedFormSprite(MinimapSpriteResolver.Candidate value, SpeciesInfo species, String text, String text2, String value2, String text3) {
      String suffixAfterSpecies = suffixAfterSpecies(value.normalizedBase, text, text2, value2, text3);
      if (suffixAfterSpecies == null) {
         return false;
      }

      if (suffixAfterSpecies.isBlank()) {
         return true;
      }

      String value3 = value.path == null ? "" : value.path.toLowerCase(Locale.ROOT);
      return !value3.contains("/sprite/regular/")
         ? false
         : !suffixAfterSpecies.contains("shiny") && !suffixAfterSpecies.contains("radiant") && !suffixAfterSpecies.endsWith("alt") && !suffixAfterSpecies.contains("terastallizes") && !suffixAfterSpecies.contains("overdrive");
   }

   private static String suffixAfterSpecies(String text, String value, String text2, String value2, String text3) {
      if (text != null && value != null && !value.isBlank()) {
         for (String value3 : List.of(text3, value2, text2)) {
            String text4;
            if (value3 != null && !value3.isBlank() && text.startsWith(text4 = value3 + value)) {
               return text.substring(text4.length());
            }
         }

         return text.startsWith(value) ? text.substring(value.length()) : null;
      } else {
         return null;
      }
   }

   private static boolean isShiny(MinimapSpriteResolver.Candidate value) {
      String text = value.path == null ? "" : value.path;
      String text2 = value.normalizedBase == null ? "" : value.normalizedBase;
      return text.contains("shiny") || text2.contains("shiny");
   }

   private static int score(MinimapSpriteResolver.Candidate value, String text, String text2, String value2, String text3) {
      String normalizedBase2 = value.normalizedBase;
      if (normalizedBase2.isBlank()) {
         return Integer.MAX_VALUE;
      }

      boolean flag = !text3.isBlank() && normalizedBase2.startsWith(text3 + text)
         || !value2.isBlank() && normalizedBase2.startsWith(value2 + text)
         || !text2.isBlank() && normalizedBase2.startsWith(text2 + text);
      boolean flag2 = value.packId.contains("cobble")
         || value.packId.contains("pokemon")
         || value.packId.contains("poke")
         || value.packId.contains("e19")
         || value.path.contains("/pokemon/")
         || value.path.contains("/cobblemon/");
      if (!flag && !flag2) {
         return Integer.MAX_VALUE;
      }

      int number;
      if (!text3.isBlank() && normalizedBase2.equals(text3 + text)) {
         number = 0;
      } else if (!value2.isBlank() && normalizedBase2.equals(value2 + text)) {
         number = 1;
      } else if (!text2.isBlank() && normalizedBase2.equals(text2 + text)) {
         number = 2;
      } else if (normalizedBase2.equals(text)) {
         number = 8;
      } else if ((text3.isBlank() || !normalizedBase2.startsWith(text3 + text))
         && (value2.isBlank() || !normalizedBase2.startsWith(value2 + text))
         && (text2.isBlank() || !normalizedBase2.startsWith(text2 + text))) {
         if (normalizedBase2.startsWith(text)) {
            number = 24 + Math.max(0, normalizedBase2.length() - text.length());
         } else {
            if (!normalizedBase2.endsWith(text)) {
               return Integer.MAX_VALUE;
            }

            String part = normalizedBase2.substring(0, normalizedBase2.length() - text.length());
            number = !part.isBlank() && part.chars().allMatch(Character::isDigit) ? 5 + part.length() : 30 + part.length();
         }
      } else {
         number = 18 + Math.max(0, normalizedBase2.length() - text.length());
      }

      String path2 = value.path;
      if (path2.contains("/pokemon/")) {
         number -= 2;
      }

      if (value.packId.contains("cobble") || value.packId.contains("pokemon") || value.packId.contains("poke") || value.packId.contains("e19")) {
         number -= 4;
      }

      if (path2.contains("mega") || path2.contains("gmax") || path2.contains("gigantamax")) {
         number += 500;
      }

      return Math.max(0, number);
   }

   private static boolean isVanillaMobIcon(String text, String value) {
      String text2 = text == null ? "" : text.toLowerCase(Locale.ROOT);
      String value2 = value == null ? "" : value.toLowerCase(Locale.ROOT);
      return text2.contains("/minecraft/") || text2.contains("/vanilla/") || value2.equals("vanilla") || value2.contains("minecraft default");
   }

   private static MinimapSpriteResolver.Dimensions readDimensions(Resource value) {
      try (InputStream inputStream = value.getInputStream()) {
         DataInputStream dataInputStream = new DataInputStream(inputStream);

         MinimapSpriteResolver.Dimensions dimensions;
         label115: {
            int number;
            int number2;
            try {
               byte[] numbers = new byte[16];
               dataInputStream.readFully(numbers);
               number2 = dataInputStream.readInt();
               number = dataInputStream.readInt();
               if (number2 <= 0) {
                  dimensions = new MinimapSpriteResolver.Dimensions(64, 64);
                  break label115;
               }
            } catch (Throwable error) {
               try {
                  dataInputStream.close();
               } catch (Throwable error2) {
                  error.addSuppressed(error2);
               }

               throw error;
            }

            if (number2 <= 4096) {
               if (number > 0) {
                  if (number <= 4096) {
                     dimensions = new MinimapSpriteResolver.Dimensions(number2, number);
                     dataInputStream.close();
                     return dimensions;
                  }

                  dimensions = new MinimapSpriteResolver.Dimensions(64, 64);
                  dataInputStream.close();
                  return dimensions;
               }

               dimensions = new MinimapSpriteResolver.Dimensions(64, 64);
               dataInputStream.close();
               return dimensions;
            }

            dimensions = new MinimapSpriteResolver.Dimensions(64, 64);
            dataInputStream.close();
            return dimensions;
         }

         dataInputStream.close();
         return dimensions;
      } catch (IOException | RuntimeException error) {
         return new MinimapSpriteResolver.Dimensions(64, 64);
      }
   }

   private static String normalize(String text) {
      return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
   }

   private record Candidate(Identifier id, Resource resource, String normalizedBase, String rawBase, String path, String packId) {
   }

   private record Dimensions(int width, int height) {
   }

   public record FormSpriteOption(String key, String label) {
   }

   private record Resolution(
      List<MinimapSpriteResolver.SpriteRef> sprites, List<MinimapSpriteResolver.FormSpriteOption> options, Map<String, MinimapSpriteResolver.SpriteRef> byForm
   ) {
   }

   private record ScoredCandidate(MinimapSpriteResolver.Candidate candidate, int score) {
   }

   public record SpriteRef(Identifier texture, int textureWidth, int textureHeight) {
   }
}
