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
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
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
   private static final Map<Identifier, MinimapSpriteResolver.Bounds> OPAQUE_BOUNDS = new ConcurrentHashMap<>();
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

   public static MinimapSpriteResolver.SpriteRef spriteFor(SpeciesInfo species, boolean cycleForms) {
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

      if (cycleForms && !FORM_OPTIONS.containsKey(resourceId)) {
         scheduleForms(species);
      }

      if (spriteRefs.isEmpty()) {
         return null;
      } else if (cycleForms && spriteRefs.size() != 1) {
         int frame = (int)(System.currentTimeMillis() / 2500L % spriteRefs.size());
         return (MinimapSpriteResolver.SpriteRef)spriteRefs.get(frame);
      } else {
         return (MinimapSpriteResolver.SpriteRef)spriteRefs.get(0);
      }
   }

   public static MinimapSpriteResolver.SpriteRef spriteFor(SpeciesInfo species, String form) {
      return spriteForSpawnForm(species, form, form);
   }

   public static MinimapSpriteResolver.SpriteRef spriteForSpawnForm(SpeciesInfo species, String formKey, String formLabel) {
      if (species == null) {
         return null;
      }

      ensureIndex();
      String resourceId = species.resourceId();
      if (!FORM_OPTIONS.containsKey(resourceId)) {
         scheduleForms(species);
      }

      Map byForm = FORM_SPRITES.getOrDefault(resourceId, Map.of());

      for (String spriteKey : FormSpriteKeyResolver.spriteKeys(species, formKey, formLabel)) {
         MinimapSpriteResolver.SpriteRef match = (MinimapSpriteResolver.SpriteRef)byForm.get("__base__".equals(spriteKey) ? spriteKey : SpeciesInfo.normalize(spriteKey));
         if (match != null) {
            return match;
         }
      }

      MinimapSpriteResolver.SpriteRef base = (MinimapSpriteResolver.SpriteRef)byForm.get("__base__");
      return base != null ? base : resolveBase(species);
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

   /**
    * The smallest rectangle of the sprite holding every non-transparent pixel, so icons can be drawn without the PNG's empty margin.
    * Falls back to the whole texture when the image can't be read or is fully transparent.
    */
   public static MinimapSpriteResolver.Bounds opaqueBounds(MinimapSpriteResolver.SpriteRef spriteRef) {
      return OPAQUE_BOUNDS.computeIfAbsent(spriteRef.texture(), id -> readOpaqueBounds(spriteRef));
   }

   private static MinimapSpriteResolver.Bounds readOpaqueBounds(MinimapSpriteResolver.SpriteRef spriteRef) {
      MinimapSpriteResolver.Bounds whole = new MinimapSpriteResolver.Bounds(0, 0, spriteRef.textureWidth(), spriteRef.textureHeight());
      try {
         Optional<Resource> resource = MinecraftClient.getInstance().getResourceManager().getResource(spriteRef.texture());
         if (resource.isEmpty()) {
            return whole;
         }

         try (InputStream input = resource.get().getInputStream(); NativeImage image = NativeImage.read(input)) {
            int minX = image.getWidth();
            int minY = image.getHeight();
            int maxX = -1;
            int maxY = -1;
            for (int y = 0; y < image.getHeight(); y++) {
               for (int x = 0; x < image.getWidth(); x++) {
                  if ((image.getColor(x, y) >>> 24) > 8) {
                     minX = Math.min(minX, x);
                     minY = Math.min(minY, y);
                     maxX = Math.max(maxX, x);
                     maxY = Math.max(maxY, y);
                  }
               }
            }

            if (maxX < 0) {
               return whole;
            }

            // Bounds are in image pixels; the texture may be declared at another size, so rescale.
            double sx = (double)spriteRef.textureWidth() / image.getWidth();
            double sy = (double)spriteRef.textureHeight() / image.getHeight();
            int u = (int)Math.floor(minX * sx);
            int v = (int)Math.floor(minY * sy);
            return new MinimapSpriteResolver.Bounds(u, v, Math.max(1, (int)Math.ceil((maxX + 1) * sx) - u), Math.max(1, (int)Math.ceil((maxY + 1) * sy) - v));
         }
      } catch (IOException | RuntimeException error) {
         return whole;
      }
   }

   public static void auditInstalledMappings() {
      ensureIndex();
      long auditGeneration = generation;
      if (indexReady && !candidates.isEmpty() && lastAuditGeneration != auditGeneration) {
         lastAuditGeneration = auditGeneration;
         FORM_WORKER.execute(
            () -> {
               try {
                  DataIndex index = DataIndex.get();
                  List<String> lines = new ArrayList<>();
                  int missingBase = 0;
                  int missingForms = 0;
                  int mappedForms = 0;

                  for (SpeciesInfo species : index.browserSpecies()) {
                     if (auditGeneration != generation) {
                        return;
                     }

                     List<MinimapSpriteResolver.Candidate> matchingCandidates = matchingCandidates(species);
                     String baseSprite = matchingCandidates.isEmpty() ? "missing" : matchingCandidates.get(0).id.toString();
                     if (matchingCandidates.isEmpty()) {
                        missingBase++;
                     }

                     Map<String, MinimapSpriteResolver.Candidate> candidateByForm = new LinkedHashMap<>();

                     for (MinimapSpriteResolver.Candidate candidate : matchingFormCandidates(species)) {
                        String suffix = rawSuffixAfterSpecies(candidate.rawBase, species);
                        if (suffix != null) {
                           String formKey = suffix.isBlank() ? "__base__" : SpeciesInfo.normalize(suffix);
                           if (!formKey.isBlank()) {
                              candidateByForm.putIfAbsent(formKey, candidate);
                           }
                        }
                     }

                     List<String> formMappings = new ArrayList<>();

                     for (DataIndex.FormSpawnOption formSpawnOption : index.spawnFormOptions(species.key())) {
                        MinimapSpriteResolver.Candidate candidate = null;

                        for (String spriteKey : FormSpriteKeyResolver.spriteKeys(species, formSpawnOption.key(), formSpawnOption.label())) {
                           candidate = (MinimapSpriteResolver.Candidate)candidateByForm.get("__base__".equals(spriteKey) ? spriteKey : SpeciesInfo.normalize(spriteKey));
                           if (candidate != null) {
                              break;
                           }
                        }

                        if (candidate == null) {
                           missingForms++;
                           formMappings.add(formSpawnOption.key() + "=missing");
                        } else {
                           mappedForms++;
                           formMappings.add(formSpawnOption.key() + "=" + candidate.id);
                        }
                     }

                     if (!formMappings.isEmpty() || matchingCandidates.isEmpty()) {
                         List<String> preview = matchingCandidates.stream().limit(12L).map(item -> item.id.toString()).toList();
                        String more = matchingCandidates.size() > preview.size() ? " +" + (matchingCandidates.size() - preview.size()) + " more" : "";
                        lines.add(
                           "SPRITE species="
                              + species.key()
                              + " base="
                              + baseSprite
                              + " selectableForms="
                              + formMappings
                              + " cycleCount="
                              + matchingCandidates.size()
                              + " cyclePreview="
                              + preview
                              + more
                        );
                     }
                  }

                  lines.add(
                     0,
                     "SPRITE-SUMMARY candidates="
                        + candidates.size()
                        + " species="
                        + index.browserSpecies().size()
                        + " missingBase="
                        + missingBase
                        + " mappedSelectableForms="
                        + mappedForms
                        + " missingSelectableForms="
                        + missingForms
                  );
                  SessionDiagnostics.auditLines(lines);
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
      OPAQUE_BOUNDS.clear();
      NEAREST_FILTERED.clear();
      PENDING_FORMS.clear();
      lastAuditGeneration = -1L;
   }

   private static synchronized void ensureIndex() {
      MinecraftClient client = MinecraftClient.getInstance();
      if (client != null) {
         ResourceManager resourceManager = client.getResourceManager();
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

            List<MinimapSpriteResolver.Candidate> found = new ArrayList<>(resourceById.size());
            Map<Integer, List<MinimapSpriteResolver.Candidate>> byDex = new HashMap<>();

            for (Entry<Identifier, Resource> entry : resourceById.entrySet()) {
               Identifier id = entry.getKey();
               String path = id.getPath().toLowerCase(Locale.ROOT);
               Resource resource;
               String packId;
               if (!isVanillaMobIcon(path, packId = (resource = entry.getValue()).getPackId() == null ? "" : resource.getPackId().toLowerCase(Locale.ROOT))
                  && !isUnwantedSpriteTree(path)) {
                  String baseName = path.substring(path.lastIndexOf(47) + 1, path.length() - 4);
                  MinimapSpriteResolver.Candidate candidate = new MinimapSpriteResolver.Candidate(
                     id, resource, normalize(baseName), baseName.toLowerCase(Locale.ROOT), path, packId
                  );
                  found.add(candidate);
                  int dex = leadingDex(baseName);
                  if (dex > 0) {
                     byDex.computeIfAbsent(dex, item -> new ArrayList<>()).add(candidate);
                  }
               }
            }

            candidates = List.copyOf(found);
            Map<Integer, List<MinimapSpriteResolver.Candidate>> frozen = new HashMap<>();
            byDex.forEach((dex, dexCandidates) -> frozen.put(dex, List.copyOf(dexCandidates)));
            candidatesByDex = Map.copyOf(frozen);
            indexReady = true;
         }
      }
   }

   private static int leadingDex(String name) {
      if (name != null && !name.isBlank()) {
         int digits = 0;

         while (digits < name.length() && Character.isDigit(name.charAt(digits))) {
            digits++;
         }

         if (digits != 0 && digits <= 4) {
            char separator;
            if (digits < name.length() && (separator = name.charAt(digits)) != '_' && separator != '-') {
               return -1;
            }

            try {
               return Integer.parseInt(name.substring(0, digits));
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
      int dex = species == null ? Integer.MAX_VALUE : species.nationalPokedexNumber();
      List pool;
      return dex != Integer.MAX_VALUE && (pool = candidatesByDex.get(dex)) != null && !pool.isEmpty() ? pool : candidates;
   }

   private static MinimapSpriteResolver.SpriteRef resolveBase(SpeciesInfo species) {
      List matches = matchingCandidates(species);
      if (matches.isEmpty()) {
         return null;
      }

      MinimapSpriteResolver.Candidate best = (MinimapSpriteResolver.Candidate)matches.get(0);
      MinimapSpriteResolver.Dimensions dimensions = DIMENSIONS.computeIfAbsent(best.id, item -> readDimensions(best.resource));
      return new MinimapSpriteResolver.SpriteRef(best.id, dimensions.width, dimensions.height);
   }

   private static void scheduleForms(SpeciesInfo species) {
      if (species != null && !isCollapsedVisualSpecies(species) && indexReady) {
         String resourceId = species.resourceId();
         if (!FORM_OPTIONS.containsKey(resourceId) && !PENDING_FORMS.contains(resourceId)) {
            List pool = candidatePool(species);
            if (pool.size() <= 1) {
               FORM_OPTIONS.putIfAbsent(resourceId, List.of());
            } else if (PENDING_FORMS.size() < 24 && PENDING_FORMS.add(resourceId)) {
               long scheduledGeneration = generation;
               FORM_WORKER.execute(
                  () -> {
                     long startNanos = System.nanoTime();

                     try {
                        MinimapSpriteResolver.Resolution resolution = resolveAll(species);
                        if (scheduledGeneration == generation) {
                           if (!resolution.sprites().isEmpty()) {
                              RESOLVED.put(resourceId, resolution.sprites());
                           }

                           FORM_OPTIONS.put(resourceId, resolution.options());
                           FORM_SPRITES.put(resourceId, resolution.byForm());
                           long elapsedMs = (System.nanoTime() - startNanos) / 1000000L;
                           if (elapsedMs >= 20L || resolution.options().size() >= 8) {
                              SessionDiagnostics.event(
                                 "sprite-forms-ready",
                                 "pokemon=" + species.key() + " forms=" + resolution.options().size() + " sprites=" + resolution.sprites().size() + " elapsedMs=" + elapsedMs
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
      List<MinimapSpriteResolver.Candidate> formCandidates = matchingFormCandidates(species);
      if (formCandidates.isEmpty()) {
         return new MinimapSpriteResolver.Resolution(List.of(), List.of(), Map.of());
      }

      List<MinimapSpriteResolver.Candidate> cycleCandidates = matchingCandidates(species);
      List<MinimapSpriteResolver.SpriteRef> spriteRefs = new ArrayList<>(cycleCandidates.size());

      for (MinimapSpriteResolver.Candidate candidate : cycleCandidates) {
         MinimapSpriteResolver.Dimensions dimensions = DIMENSIONS.computeIfAbsent(candidate.id, item -> readDimensions(candidate.resource));
         spriteRefs.add(new MinimapSpriteResolver.SpriteRef(candidate.id, dimensions.width, dimensions.height));
      }

      Map<String, MinimapSpriteResolver.FormSpriteOption> optionByForm = new LinkedHashMap<>();
      Map<String, MinimapSpriteResolver.SpriteRef> spriteByForm = new LinkedHashMap<>();

      for (MinimapSpriteResolver.Candidate candidate : formCandidates) {
         MinimapSpriteResolver.Dimensions dimensions = DIMENSIONS.computeIfAbsent(candidate.id, item -> readDimensions(candidate.resource));
         MinimapSpriteResolver.SpriteRef spriteRef = new MinimapSpriteResolver.SpriteRef(candidate.id, dimensions.width, dimensions.height);
         String suffix = rawSuffixAfterSpecies(candidate.rawBase, species);
         if (suffix != null && suffix.isBlank()) {
            spriteByForm.putIfAbsent("__base__", spriteRef);
         } else {
            String formKey;
            if (suffix != null && !suffix.isBlank() && !(formKey = SpeciesInfo.normalize(suffix)).isBlank()) {
               String label = friendlySpriteFormLabel(species, suffix);
               optionByForm.putIfAbsent(formKey, new MinimapSpriteResolver.FormSpriteOption(formKey, label));
               spriteByForm.putIfAbsent(formKey, spriteRef);
            }
         }
      }

      return new MinimapSpriteResolver.Resolution(List.copyOf(spriteRefs), List.copyOf(optionByForm.values()), Map.copyOf(spriteByForm));
   }

   private static List<MinimapSpriteResolver.Candidate> matchingCandidates(SpeciesInfo species) {
      if (species == null) {
         return List.of();
      }

      String speciesKey = SpeciesInfo.normalize(species.key());
      if (speciesKey.isBlank()) {
         return List.of();
      }

      int dex = species.nationalPokedexNumber();
      String dexPlain = dex == Integer.MAX_VALUE ? "" : Integer.toString(dex);
      String dex3 = dex == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%03d", dex);
      String dex4 = dex == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%04d", dex);
      return candidatePool(species)
         .stream()
         .map(item -> new MinimapSpriteResolver.ScoredCandidate(item, score(item, speciesKey, dexPlain, dex3, dex4)))
         .filter(scoredCandidate -> scoredCandidate.score < Integer.MAX_VALUE)
         .filter(scoredCandidate -> !isShiny(scoredCandidate.candidate))
         .filter(scoredCandidate -> isAllowedCycleSprite(scoredCandidate.candidate, species, speciesKey, dexPlain, dex3, dex4))
         .sorted(Comparator.comparingInt(MinimapSpriteResolver.ScoredCandidate::score).thenComparing(item -> item.candidate.id.toString()))
         .map(MinimapSpriteResolver.ScoredCandidate::candidate)
         .distinct()
         .toList();
   }

   private static List<MinimapSpriteResolver.Candidate> matchingFormCandidates(SpeciesInfo species) {
      if (species == null) {
         return List.of();
      }

      String speciesKey = SpeciesInfo.normalize(species.key());
      if (speciesKey.isBlank()) {
         return List.of();
      }

      int dex = species.nationalPokedexNumber();
      String dexPlain = dex == Integer.MAX_VALUE ? "" : Integer.toString(dex);
      String dex3 = dex == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%03d", dex);
      String dex4 = dex == Integer.MAX_VALUE ? "" : String.format(Locale.ROOT, "%04d", dex);
      return candidatePool(species)
         .stream()
         .map(item -> new MinimapSpriteResolver.ScoredCandidate(item, score(item, speciesKey, dexPlain, dex3, dex4)))
         .filter(scoredCandidate -> scoredCandidate.score < Integer.MAX_VALUE)
         .filter(scoredCandidate -> !isShiny(scoredCandidate.candidate))
         .filter(scoredCandidate -> isAllowedFormSprite(scoredCandidate.candidate, species, speciesKey, dexPlain, dex3, dex4))
         .sorted(Comparator.comparingInt(MinimapSpriteResolver.ScoredCandidate::score).thenComparing(item -> item.candidate.id.toString()))
         .map(MinimapSpriteResolver.ScoredCandidate::candidate)
         .distinct()
         .toList();
   }

   private static boolean isCollapsedVisualSpecies(SpeciesInfo species) {
      return false;
   }

   private static String rawSuffixAfterSpecies(String rawBase, SpeciesInfo species) {
      if (rawBase != null && species != null) {
         String name = rawBase.toLowerCase(Locale.ROOT);
         int dex = species.nationalPokedexNumber();
         if (dex != Integer.MAX_VALUE) {
            for (String prefix : List.of(String.format(Locale.ROOT, "%04d_", dex), String.format(Locale.ROOT, "%03d_", dex), dex + "_")) {
               String dexPrefix = prefix;
               if (name.startsWith(dexPrefix)) {
                  name = name.substring(dexPrefix.length());
                  break;
               }
            }
         }

         String speciesKey = species.key().toLowerCase(Locale.ROOT).replace('-', '_');
         if (name.equals(speciesKey)) {
            return "";
         }

         if (name.startsWith(speciesKey + "_")) {
            return name.substring(speciesKey.length() + 1);
         }

         String normalizedName = SpeciesInfo.normalize(name);
         String normalizedKey;
         return normalizedName.startsWith(normalizedKey = SpeciesInfo.normalize(species.key())) && normalizedName.length() > normalizedKey.length() ? normalizedName.substring(normalizedKey.length()) : null;
      } else {
         return null;
      }
   }

   private static String friendlySpriteFormLabel(SpeciesInfo species, String suffix) {
      String form = suffix == null ? "" : suffix.toLowerCase(Locale.ROOT).replace('-', '_');
      if ("floette".equals(SpeciesInfo.normalize(species.key()))) {
         if (form.equals("eternal")) {
            return "Eternal Flower";
         }

         if (form.matches("red|yellow|orange|blue|white|pink|purple|black|green|cyan|brown")) {
            return prettyWords(form) + " Flower";
         }
      }

      return prettyWords(form);
   }

   private static String prettyWords(String text) {
      if (text != null && !text.isBlank()) {
         String spaced = text.replace('_', ' ').replace('-', ' ');
         StringBuilder builder = new StringBuilder(spaced.length());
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

   private static boolean isUnwantedSpriteTree(String path) {
      if (path == null) {
         return false;
      }

      String lowerPath = path.toLowerCase(Locale.ROOT);
      return lowerPath.contains("/sprite/shiny/")
         || lowerPath.contains("/sprite/shiny_raw/")
         || lowerPath.contains("/sprite/radiant/")
         || lowerPath.contains("/sprite/regular_raw/")
         || lowerPath.contains("/sprite/raw/");
   }

   private static boolean isAllowedCycleSprite(MinimapSpriteResolver.Candidate candidate, SpeciesInfo species, String speciesKey, String dexPlain, String dex3, String dex4) {
      String normalizedBase = candidate.normalizedBase;
      String suffix = suffixAfterSpecies(normalizedBase, speciesKey, dexPlain, dex3, dex4);
      if (suffix == null) {
         return false;
      }

      if (suffix.isBlank()) {
         return true;
      }

      String path = candidate.path == null ? "" : candidate.path.toLowerCase(Locale.ROOT);
      return !path.contains("/sprite/regular/")
         ? false
         : !suffix.contains("shiny")
            && !suffix.contains("radiant")
            && !suffix.contains("bias")
            && !suffix.endsWith("alt")
            && !suffix.contains("terastallizes")
            && !suffix.contains("overdrive");
   }

   private static boolean isAllowedFormSprite(MinimapSpriteResolver.Candidate candidate, SpeciesInfo species, String speciesKey, String dexPlain, String dex3, String dex4) {
      String suffix = suffixAfterSpecies(candidate.normalizedBase, speciesKey, dexPlain, dex3, dex4);
      if (suffix == null) {
         return false;
      }

      if (suffix.isBlank()) {
         return true;
      }

      String path = candidate.path == null ? "" : candidate.path.toLowerCase(Locale.ROOT);
      return !path.contains("/sprite/regular/")
         ? false
         : !suffix.contains("shiny") && !suffix.contains("radiant") && !suffix.endsWith("alt") && !suffix.contains("terastallizes") && !suffix.contains("overdrive");
   }

   private static String suffixAfterSpecies(String normalizedBase, String speciesKey, String dexPlain, String dex3, String dex4) {
      if (normalizedBase != null && speciesKey != null && !speciesKey.isBlank()) {
         for (String dexPrefix : List.of(dex4, dex3, dexPlain)) {
            String prefix;
            if (dexPrefix != null && !dexPrefix.isBlank() && normalizedBase.startsWith(prefix = dexPrefix + speciesKey)) {
               return normalizedBase.substring(prefix.length());
            }
         }

         return normalizedBase.startsWith(speciesKey) ? normalizedBase.substring(speciesKey.length()) : null;
      } else {
         return null;
      }
   }

   private static boolean isShiny(MinimapSpriteResolver.Candidate candidate) {
      String path = candidate.path == null ? "" : candidate.path;
      String normalizedBase = candidate.normalizedBase == null ? "" : candidate.normalizedBase;
      return path.contains("shiny") || normalizedBase.contains("shiny");
   }

   private static int score(MinimapSpriteResolver.Candidate candidate, String speciesKey, String dexPlain, String dex3, String dex4) {
      String base = candidate.normalizedBase;
      if (base.isBlank()) {
         return Integer.MAX_VALUE;
      }

      boolean dexPrefixed = !dex4.isBlank() && base.startsWith(dex4 + speciesKey)
         || !dex3.isBlank() && base.startsWith(dex3 + speciesKey)
         || !dexPlain.isBlank() && base.startsWith(dexPlain + speciesKey);
      boolean pokemonPack = candidate.packId.contains("cobble")
         || candidate.packId.contains("pokemon")
         || candidate.packId.contains("poke")
         || candidate.packId.contains("e19")
         || candidate.path.contains("/pokemon/")
         || candidate.path.contains("/cobblemon/");
      if (!dexPrefixed && !pokemonPack) {
         return Integer.MAX_VALUE;
      }

      int score;
      if (!dex4.isBlank() && base.equals(dex4 + speciesKey)) {
         score = 0;
      } else if (!dex3.isBlank() && base.equals(dex3 + speciesKey)) {
         score = 1;
      } else if (!dexPlain.isBlank() && base.equals(dexPlain + speciesKey)) {
         score = 2;
      } else if (base.equals(speciesKey)) {
         score = 8;
      } else if ((dex4.isBlank() || !base.startsWith(dex4 + speciesKey))
         && (dex3.isBlank() || !base.startsWith(dex3 + speciesKey))
         && (dexPlain.isBlank() || !base.startsWith(dexPlain + speciesKey))) {
         if (base.startsWith(speciesKey)) {
            score = 24 + Math.max(0, base.length() - speciesKey.length());
         } else {
            if (!base.endsWith(speciesKey)) {
               return Integer.MAX_VALUE;
            }

            String prefix = base.substring(0, base.length() - speciesKey.length());
            score = !prefix.isBlank() && prefix.chars().allMatch(Character::isDigit) ? 5 + prefix.length() : 30 + prefix.length();
         }
      } else {
         score = 18 + Math.max(0, base.length() - speciesKey.length());
      }

      String path = candidate.path;
      if (path.contains("/pokemon/")) {
         score -= 2;
      }

      if (candidate.packId.contains("cobble") || candidate.packId.contains("pokemon") || candidate.packId.contains("poke") || candidate.packId.contains("e19")) {
         score -= 4;
      }

      if (path.contains("mega") || path.contains("gmax") || path.contains("gigantamax")) {
         score += 500;
      }

      return Math.max(0, score);
   }

   private static boolean isVanillaMobIcon(String path, String packId) {
      String lowerPath = path == null ? "" : path.toLowerCase(Locale.ROOT);
      String lowerPackId = packId == null ? "" : packId.toLowerCase(Locale.ROOT);
      return lowerPath.contains("/minecraft/") || lowerPath.contains("/vanilla/") || lowerPackId.equals("vanilla") || lowerPackId.contains("minecraft default");
   }

   /** Reads width and height from the PNG IHDR chunk; falls back to 64x64 for anything unreadable or out of range. */
   private static MinimapSpriteResolver.Dimensions readDimensions(Resource resource) {
      try (DataInputStream input = new DataInputStream(resource.getInputStream())) {
         // 8-byte signature, then the IHDR chunk's 4-byte length and 4-byte type.
         input.readFully(new byte[16]);
         int width = input.readInt();
         int height = input.readInt();
         if (width > 0 && width <= 4096 && height > 0 && height <= 4096) {
            return new MinimapSpriteResolver.Dimensions(width, height);
         }

         return new MinimapSpriteResolver.Dimensions(64, 64);
      } catch (IOException | RuntimeException error) {
         return new MinimapSpriteResolver.Dimensions(64, 64);
      }
   }

   private static String normalize(String name) {
      return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
   }

   private record Candidate(Identifier id, Resource resource, String normalizedBase, String rawBase, String path, String packId) {
   }

   private record Dimensions(int width, int height) {
   }

   /** A rectangle of a sprite texture, in texture pixels. */
   public record Bounds(int u, int v, int width, int height) {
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
