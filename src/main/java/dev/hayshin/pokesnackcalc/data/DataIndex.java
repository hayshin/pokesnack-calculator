package dev.hayshin.pokesnackcalc.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.hayshin.pokesnackcalc.cache.DataAuditSourceStore;
import dev.hayshin.pokesnackcalc.cache.DiskCacheStore;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

public final class DataIndex {
   private static volatile boolean CONTEXT_CACHE_CHECKED;
   private static volatile int AUDIT_SOURCES_RESTORED_ID;
   private static final java.util.concurrent.atomic.AtomicInteger GENERATIONS = new java.util.concurrent.atomic.AtomicInteger();
   /** Unique to this index in the session, for keying caches built from it. */
   private final int generation = GENERATIONS.incrementAndGet();
   private final Map<String, SpeciesInfo> species = new LinkedHashMap<>();
   private final List<SpawnEntry> spawns = new ArrayList<>();
   private final List<String> warnings = new ArrayList<>();
   private int spawnRuleFileCount;
   private int inactiveSpawnRuleFileCount;
   private int excludedSpawnRouteCount;
   private final List<String> excludedSpawnRoutes = new ArrayList<>();
   private Predicate<String> isModLoaded = modId -> FabricLoader.getInstance().isModLoaded(modId);
   private volatile List<SpeciesInfo> browserSpecies;
   private volatile Map<String, List<DataIndex.FormSpawnOption>> spawnFormOptionsBySpecies;
   /** The first spawn's {@code pokemon} expression for each "species|form key", so the form can be rebuilt with Cobblemon. */
   private volatile Map<String, String> spawnFormExpressions = Map.of();
   private static final String BASE_FORM_KEY = "__base__";
   private static final Set<String> NON_FORM_POKEMON_PROPERTIES = Set.of(
      "level",
      "shiny",
      "nature",
      "ability",
      "friendship",
      "pokeball",
      "ball",
      "ivs",
      "minperfectivs",
      "evs",
      "moves",
      "moveset",
      "status",
      "uncatchable",
      "nickname",
      "helditem"
   );

   public static DataIndex get() {
      DataIndex index = DiskCacheStore.currentIndex();
      int indexIdentity = System.identityHashCode(index);
      if (indexIdentity != AUDIT_SOURCES_RESTORED_ID) {
         DataAuditSourceStore.restore(index);
         AUDIT_SOURCES_RESTORED_ID = indexIdentity;
      }

      if (CONTEXT_CACHE_CHECKED) {
         return index;
      }

      synchronized (DataIndex.class) {
         if (CONTEXT_CACHE_CHECKED) {
            return index;
         }

         CONTEXT_CACHE_CHECKED = true;
         boolean allGrounded = !index.spawns.isEmpty() && index.spawns.stream().allMatch(entry -> "grounded".equals(entry.context));
         boolean hasInactiveRoutes = index.spawns.stream().anyMatch(entry -> !Double.isFinite(entry.weight) || entry.weight <= 0.0);
         if (!allGrounded && !hasInactiveRoutes) {
            return index;
         }

         SessionDiagnostics.event(
            "legacy-context-cache",
            allGrounded
               ? "All cached routes were grounded; rebuilding for Cobblemon spawnablePositionType."
               : "Cached inactive/zero-weight routes were found; rebuilding the active spawn index."
         );
         DiskCacheStore.reloadIndex();
         DataIndex rebuilt = DiskCacheStore.currentIndex();
         AUDIT_SOURCES_RESTORED_ID = System.identityHashCode(rebuilt);
         return rebuilt;
      }
   }

   public static void reload() {
      DiskCacheStore.reloadIndex();
   }

   public Map<String, SpeciesInfo> species() {
      return Collections.unmodifiableMap(this.species);
   }

   public int generation() {
      return this.generation;
   }

   public List<SpawnEntry> spawns() {
      return Collections.unmodifiableList(this.spawns);
   }

   public List<String> warnings() {
      return Collections.unmodifiableList(this.warnings);
   }

   public int spawnRuleFileCount() {
      return this.spawnRuleFileCount;
   }

   public int inactiveSpawnRuleFileCount() {
      return this.inactiveSpawnRuleFileCount;
   }

   public int excludedSpawnRouteCount() {
      return this.excludedSpawnRouteCount;
   }

   public List<String> excludedSpawnRoutes() {
      return Collections.unmodifiableList(this.excludedSpawnRoutes);
   }

   public void restoreAuditCounts(int inactiveRuleFiles, int excludedRouteCount, Collection<String> excludedRoutes) {
      this.inactiveSpawnRuleFileCount = Math.max(0, inactiveRuleFiles);
      this.excludedSpawnRouteCount = Math.max(0, excludedRouteCount);
      this.excludedSpawnRoutes.clear();
      if (excludedRoutes != null) {
         this.excludedSpawnRoutes.addAll(excludedRoutes);
      }
   }

   public List<SpeciesInfo> uniqueSpecies() {
      Map<String, SpeciesInfo> speciesByKey = new LinkedHashMap<>();

      for (SpeciesInfo candidate : this.species.values()) {
         speciesByKey.putIfAbsent(candidate.key(), candidate);
      }

      return speciesByKey.values().stream().sorted(Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER)).toList();
   }

   public List<SpeciesInfo> browserSpecies() {
      List<SpeciesInfo> cached = this.browserSpecies;
      if (cached != null) {
         return cached;
      }

      synchronized (this) {
         cached = this.browserSpecies;
         if (cached == null) {
            Map<String, SpeciesInfo> speciesByKey = new LinkedHashMap<>();

            for (SpawnEntry entry : this.spawns) {
               SpeciesInfo spawnSpecies = this.findSpecies(entry.speciesKey);
               if (spawnSpecies != null) {
                  speciesByKey.putIfAbsent(spawnSpecies.key(), spawnSpecies);
               }
            }

            cached = speciesByKey.values().stream().sorted(Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER)).toList();
            this.browserSpecies = cached;
         }

         return cached;
      }
   }

   /** The species a spawn names: its exact key, or a looser {@link #findSpecies} match; null when unknown. */
   public SpeciesInfo speciesOf(SpawnEntry entry) {
      SpeciesInfo species = this.species().get(entry.speciesKey);
      return species != null ? species : this.findSpecies(entry.speciesKey);
   }

   public SpeciesInfo findSpecies(String name) {
      String key = SpeciesInfo.normalize(name);
      SpeciesInfo direct = this.species.get(key);
      if (direct != null) {
         return direct;
      }

      for (SpeciesInfo candidate : this.species.values()) {
         if (SpeciesInfo.normalize(candidate.displayName()).equals(key)) {
            return candidate;
         }
      }

      return null;
   }

   public List<SpawnEntry> spawnsForSpecies(String speciesName) {
      SpeciesInfo target = this.findSpecies(speciesName);
      return target == null ? List.of() : this.spawns.stream().filter(entry -> {
         if (entry.speciesKey.equals(target.key())) {
            return true;
         }

         SpeciesInfo entrySpecies = this.findSpecies(entry.speciesKey);
         return entrySpecies != null && entrySpecies.key().equals(target.key());
      }).toList();
   }

   public List<SpawnEntry> spawnsForSpecies(String speciesName, String target) {
      if (FormPolicy.collapseSpawnForms(this, speciesName)) {
         return this.spawnsForSpecies(speciesName);
      } else {
         List<SpawnEntry> allSpawns = this.spawnsForSpecies(speciesName);
         if (target != null && !target.isBlank()) {
            SpeciesInfo entrySpecies = this.findSpecies(speciesName);
            String wantedVariant = target.trim().toLowerCase(Locale.ROOT);
            return allSpawns.stream().filter(entry -> wantedVariant.equals(spawnVariant(entrySpecies, entry.pokemonExpression).key())).toList();
         } else {
            return allSpawns;
         }
      }
   }

   public List<DataIndex.FormSpawnOption> spawnFormOptions(String speciesName) {
      SpeciesInfo species = this.findSpecies(speciesName);
      return species != null && !FormPolicy.collapseSpawnForms(this, species.key()) ? this.cachedSpawnFormOptions().getOrDefault(species.key(), List.of()) : List.of();
   }

   /** The {@code pokemon} expression of a spawn with this form, such as "vulpix alolan"; null when there is none. */
   public String spawnFormExpression(String speciesKey, String formKey) {
      this.cachedSpawnFormOptions();
      return this.spawnFormExpressions.get(SpeciesInfo.normalize(speciesKey) + "|" + formKey);
   }

   public Set<String> selectableSpawnFormSpeciesKeys() {
      return this.cachedSpawnFormOptions().keySet();
   }

   private Map<String, List<DataIndex.FormSpawnOption>> cachedSpawnFormOptions() {
      Map<String, List<DataIndex.FormSpawnOption>> cached = this.spawnFormOptionsBySpecies;
      if (cached != null) {
         return cached;
      }

      synchronized (this) {
         cached = this.spawnFormOptionsBySpecies;
         if (cached != null) {
            return cached;
         }

         Map<String, LinkedHashMap<String, String>> labelsByVariantBySpecies = new LinkedHashMap<>();
         Map<String, String> expressions = new HashMap<>();

         for (SpawnEntry entry : this.spawns) {
            SpeciesInfo species = this.findSpecies(entry.speciesKey);
            if (species != null && !FormPolicy.collapseSpawnForms(this, species.key())) {
               DataIndex.SpawnVariant spawnVariant = spawnVariant(species, entry.pokemonExpression);
               labelsByVariantBySpecies.computeIfAbsent(species.key(), item -> new LinkedHashMap<>()).putIfAbsent(spawnVariant.key(), spawnVariant.label());
               if (entry.pokemonExpression != null && !entry.pokemonExpression.isBlank()) {
                  expressions.putIfAbsent(species.key() + "|" + spawnVariant.key(), entry.pokemonExpression);
               }
            }
         }

         this.spawnFormExpressions = Map.copyOf(expressions);

         Map<String, List<DataIndex.FormSpawnOption>> optionsBySpecies = new LinkedHashMap<>();

         for (Entry<String, LinkedHashMap<String, String>> entry : labelsByVariantBySpecies.entrySet()) {
            LinkedHashMap<String, String> labelsByVariant = entry.getValue();
            if (labelsByVariant.size() != 1 || !labelsByVariant.containsKey("__base__")) {
               Map<String, String> labels = labelsByVariant;
               List<DataIndex.FormSpawnOption> options = labels.entrySet()
                  .stream()
                  .map(labelEntry -> new DataIndex.FormSpawnOption(labelEntry.getKey(), labelEntry.getValue()))
                  .sorted(
                     Comparator.<DataIndex.FormSpawnOption, Boolean>comparing(item -> !"__base__".equals(item.key()))
                        .thenComparing(DataIndex.FormSpawnOption::label, String.CASE_INSENSITIVE_ORDER)
                  )
                  .toList();
               optionsBySpecies.put(entry.getKey(), options);
            }
         }

         this.spawnFormOptionsBySpecies = cached = Collections.unmodifiableMap(optionsBySpecies);
         return cached;
      }
   }

   private static DataIndex.SpawnVariant spawnVariant(SpeciesInfo species, String pokemonExpression) {
      if (pokemonExpression != null && !pokemonExpression.isBlank()) {
         String[] parts = pokemonExpression.trim().split("\\s+");
         if (parts.length <= 1) {
            return new DataIndex.SpawnVariant("__base__", "Base form");
         }

         List<String> atoms = new ArrayList<>();
         List<String> labels = new ArrayList<>();

         for (int i = 1; i < parts.length; i++) {
            String token = cleanPropertyToken(parts[i]);
            if (!token.isBlank()) {
               int equalsAt = token.indexOf('=');
               if (equalsAt < 0) {
                  if (!NON_FORM_POKEMON_PROPERTIES.contains(SpeciesInfo.normalize(token))) {
                     String atom = simplifyVariantAtom(token);
                     if (!atom.isBlank() && !atoms.contains(atom)) {
                        atoms.add(atom);
                     }

                     String word;
                     if (!(word = prettyVariantWord(token)).isBlank() && !labels.contains(word)) {
                        labels.add(word);
                     }
                  }
               } else {
                  String propertyName = token.substring(0, equalsAt);
                  String propertyValues = token.substring(equalsAt + 1);
                  String normalizedProperty = SpeciesInfo.normalize(propertyName);
                  if (!normalizedProperty.isBlank() && !NON_FORM_POKEMON_PROPERTIES.contains(normalizedProperty)) {
                     for (String propertyValue : propertyValues.split("[,;|]+")) {
                        addPropertyAtoms(atoms, propertyName, propertyValue);
                        String label = friendlyPropertyLabel(propertyName, propertyValue);
                        if (!label.isBlank() && !labels.contains(label)) {
                           labels.add(label);
                        }
                     }
                  }
               }
            }
         }

         if (atoms.isEmpty()) {
            return new DataIndex.SpawnVariant("__base__", "Base form");
         }

         List<String> sortedAtoms = atoms.stream().filter(item -> !item.isBlank()).distinct().sorted().toList();
         String variantKey = "route:" + String.join("+", sortedAtoms);
         if (species != null && "minior".equals(species.key())) {
            if (labels.size() >= 2 && "Core".equalsIgnoreCase(labels.get(0))) {
               return new DataIndex.SpawnVariant(variantKey, labels.get(1) + " Core");
            }

            if (!labels.isEmpty()) {
               return new DataIndex.SpawnVariant(variantKey, String.join(" • ", labels));
            }
         }

         SpeciesInfo.FormInfo matchedForm;
         String variantLabel;
         if ((matchedForm = bestMatchingForm(species, sortedAtoms, pokemonExpression)) != null) {
            String formName = matchedForm.name() == null ? "" : matchedForm.name().trim();
            variantLabel = formName.isBlank() ? friendlyAtomsLabel(matchedForm.aspects()) : formName;
         } else {
            variantLabel = labels.isEmpty() ? friendlyAtomsLabel(sortedAtoms) : String.join(" • ", labels);
         }

         return new DataIndex.SpawnVariant(variantKey, variantLabel);
      } else {
         return new DataIndex.SpawnVariant("__base__", "Base form");
      }
   }

   private static SpeciesInfo.FormInfo bestMatchingForm(SpeciesInfo species, List<String> atoms, String pokemonExpression) {
      if (species != null && !species.forms().isEmpty()) {
         SpeciesInfo.FormInfo best = null;
         int bestScore = -1;
         String expressionAtom = simplifyVariantAtom(pokemonExpression);

         for (SpeciesInfo.FormInfo form : species.forms()) {
            List<String> aspects = form.aspects();
            int score;
            boolean matches;
            if (!aspects.isEmpty()) {
               matches = true;
               score = 0;

               for (String aspect : aspects) {
                  if (!variantAspectMatches(aspect, atoms, expressionAtom)) {
                     matches = false;
                     break;
                  }

                  score++;
               }
            } else {
               String formAtom = simplifyVariantAtom(form.name());
               matches = !formAtom.isBlank() && (expressionAtom.contains(formAtom) || atoms.stream().anyMatch(item -> variantsEquivalent(item, formAtom)));
               score = matches ? 1 : 0;
            }

            if (matches && score > bestScore) {
               best = form;
               bestScore = score;
            }
         }

         return best;
      } else {
         return null;
      }
   }

   private static boolean variantAspectMatches(String aspect, List<String> atoms, String expressionAtom) {
      String aspectAtom = simplifyVariantAtom(aspect);
      if (aspectAtom.isBlank()) {
         return false;
      }

      if (expressionAtom.contains(aspectAtom)) {
         return true;
      }

      for (String atom : atoms) {
         if (variantsEquivalent(atom, aspectAtom)) {
            return true;
         }
      }

      return false;
   }

   private static boolean variantsEquivalent(String left, String right) {
      String leftAtom = simplifyVariantAtom(left);
      String rightAtom = simplifyVariantAtom(right);
      return !leftAtom.isBlank() && !rightAtom.isBlank() && (leftAtom.equals(rightAtom) || leftAtom.contains(rightAtom) || rightAtom.contains(leftAtom));
   }

   private static void addPropertyAtoms(List<String> atoms, String propertyName, String propertyValue) {
      String property = propertyName == null ? "" : propertyName.toLowerCase(Locale.ROOT).replace('-', '_');
      String cleanValue = propertyValue == null ? "" : propertyValue.toLowerCase(Locale.ROOT).replaceAll("[\\[\\]{}()\"']", "");
      String valueAtom = simplifyVariantAtom(cleanValue);
      if (!valueAtom.isBlank()) {
         addAtom(atoms, valueAtom);
         String[] parts = property.split("[_-]+");

         for (String word : parts) {
            String singularWord = singularize(SpeciesInfo.normalize(word));
            if (!singularWord.isBlank()) {
               addAtom(atoms, simplifyVariantAtom(cleanValue + singularWord));
               addAtom(atoms, simplifyVariantAtom(singularWord + cleanValue));
            }
         }

         String singularProperty = singularize(SpeciesInfo.normalize(property));
         if (!singularProperty.isBlank()) {
            addAtom(atoms, simplifyVariantAtom(singularProperty + cleanValue));
         }

         if (property.contains("breed")) {
            addAtom(atoms, simplifyVariantAtom(cleanValue + "breed"));
         }

         if (property.contains("flower")) {
            addAtom(atoms, simplifyVariantAtom(cleanValue + "flower"));
         }

         if (property.contains("sea")) {
            addAtom(atoms, simplifyVariantAtom(cleanValue + "sea"));
         }

         if (property.contains("season")) {
            addAtom(atoms, simplifyVariantAtom(cleanValue + "season"));
         }

         if (property.contains("segment")) {
            addAtom(atoms, simplifyVariantAtom(cleanValue + "segment"));
         }

         if (property.contains("family")) {
            addAtom(atoms, simplifyVariantAtom("family" + cleanValue));
         }
      }
   }

   private static void addAtom(List<String> atoms, String atom) {
      if (atom != null && !atom.isBlank() && !atoms.contains(atom)) {
         atoms.add(atom);
      }
   }

   private static String cleanPropertyToken(String token) {
      return token == null ? "" : token.trim().replaceAll("^[,;]+|[,;]+$", "");
   }

   private static String singularize(String word) {
      if (word == null) {
         return "";
      } else if (word.endsWith("ies") && word.length() > 3) {
         return word.substring(0, word.length() - 3) + "y";
      } else {
         return word.endsWith("s") && word.length() > 3 ? word.substring(0, word.length() - 1) : word;
      }
   }

   private static String simplifyVariantAtom(String text) {
      String atom = SpeciesInfo.normalize(text);
      atom = atom.replace("hisuian", "hisui").replace("alolan", "alola").replace("galarian", "galar").replace("paldean", "paldea");
      atom = atom.replace("flowercolour", "flowercolor");

      for (String filler : List.of("form", "variant", "aspect", "mode", "style", "pattern", "colour", "color", "of")) {
         atom = atom.replace(filler, "");
      }

      return atom;
   }

   private static String friendlyPropertyLabel(String propertyName, String propertyValue) {
      String property = propertyName == null ? "" : propertyName.toLowerCase(Locale.ROOT).replace('-', '_');
      String cleanValue = propertyValue == null ? "" : propertyValue.replaceAll("[\\[\\]{}()\"']", "");
      if (cleanValue.isBlank()) {
         return "";
      }

      String normalizedProperty = SpeciesInfo.normalize(property);
      if ("true".equalsIgnoreCase(cleanValue)) {
         if (normalizedProperty.contains("whiscashnero")) {
            return "Nero";
         }

         if (normalizedProperty.contains("wooperheart")) {
            return "Heart";
         }
      }

      if (property.contains("breed")) {
         return prettyForm(cleanValue) + " Breed";
      } else if (property.contains("flower")) {
         return prettyForm(cleanValue) + " Flower";
      } else if (property.contains("sea")) {
         return prettyForm(cleanValue) + " Sea";
      } else if (property.contains("season")) {
         return prettyForm(cleanValue);
      } else if (property.contains("gender")) {
         return prettyForm(cleanValue);
      } else if (property.contains("segment")) {
         return prettyForm(cleanValue) + " Segment";
      } else {
         return property.contains("family") ? "Family " + prettyForm(cleanValue) : prettyForm(cleanValue);
      }
   }

   private static String prettyVariantWord(String word) {
      String trimmed = word == null ? "" : word.trim();
      if (trimmed.equalsIgnoreCase("hisuian") || trimmed.equalsIgnoreCase("hisui")) {
         return "Hisuian";
      } else if (trimmed.equalsIgnoreCase("alolan") || trimmed.equalsIgnoreCase("alola")) {
         return "Alolan";
      } else if (trimmed.equalsIgnoreCase("galarian") || trimmed.equalsIgnoreCase("galar")) {
         return "Galarian";
      } else {
         return !trimmed.equalsIgnoreCase("paldean") && !trimmed.equalsIgnoreCase("paldea") ? prettyForm(trimmed) : "Paldean";
      }
   }

   private static String friendlyAtomsLabel(Collection<String> atoms) {
      return atoms != null && !atoms.isEmpty() ? atoms.stream().map(DataIndex::prettyVariantWord).distinct().collect(Collectors.joining(" • ")) : "Form";
   }

   private static String prettyForm(String raw) {
      if (raw != null && !raw.isBlank()) {
         String spaced = raw.replace('_', ' ').replace('-', ' ');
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

   /**
    * Builds an index from plain data roots (directories laid out as {@code <namespace>/<category>/...}), applied in
    * order so later roots override earlier ones, like datapacks do. Used by tests; does not touch Fabric or caches.
    */
   public static DataIndex fromDataRoots(List<Path> dataRoots, Predicate<String> isModLoaded) {
      DataIndex index = new DataIndex();
      index.isModLoaded = isModLoaded;
      index.parseResources(collectResources(dataRoots, DataIndex::isInterestingCategory, index.warnings));
      return index;
   }

   /**
    * Rebuilds an index that {@link DiskCacheStore} saved: species keyed by key and alias, spawns, warnings and the
    * spawn rule file count. Derived lookups are rebuilt lazily as for a scanned index.
    */
   public static DataIndex restored(Map<String, SpeciesInfo> speciesByKey, List<SpawnEntry> spawns, List<String> warnings, int spawnRuleFileCount) {
      DataIndex index = new DataIndex();
      index.species.putAll(speciesByKey);
      index.spawns.addAll(spawns);
      index.warnings.addAll(warnings);
      index.spawnRuleFileCount = spawnRuleFileCount;
      return index;
   }

   /** Scans every installed data source. Callers should go through {@link #get()}, which caches the result. */
   public static DataIndex load() {
      DataIndex index = new DataIndex();
      LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey = collectResources(DataIndex::isInterestingCategory, index.warnings);
      index.parseResources(resourceByKey);
      DataAuditSourceStore.save(index);
      return index;
   }

   /**
    * Collects every JSON resource of the given categories that the game would load: mod jars first, then enabled
    * resource packs carrying data, instance datapacks and Global Packs folders. Later sources override earlier ones.
    */
   static LinkedHashMap<String, DataIndex.ResourceJson> collectResources(Predicate<String> categories, List<String> warnings) {
      LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey = new LinkedHashMap<>();

      for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
         Optional<Path> dataPath = mod.findPath("data");
         if (!dataPath.isEmpty()) {
            scanDataRoot(dataPath.get(), resourceByKey, categories, warnings, "mod " + mod.getMetadata().getId());
         }
      }

      Path gameDir = FabricLoader.getInstance().getGameDir();
      Set<Path> scannedLocations = new LinkedHashSet<>();
      int modResourceCount = resourceByKey.size();
      int enabledPackCount = scanEnabledResourcePacks(gameDir, resourceByKey, categories, warnings, scannedLocations);
      int packResourceCount = Math.max(0, resourceByKey.size() - modResourceCount);
      warnings.add(
         enabledPackCount > 0
            ? "Loaded active combined pack data from " + enabledPackCount + " enabled resource pack(s) (" + packResourceCount + " effective resource(s))."
            : "No enabled combined resource-pack data source was found; using mod/datapack data only."
      );
      scanConfiguredDatapackLocation(gameDir.resolve("datapacks"), resourceByKey, categories, warnings, scannedLocations);
      scanConfiguredDatapackLocation(gameDir.resolve("global_packs").resolve("required_data"), resourceByKey, categories, warnings, scannedLocations);
      scanConfiguredDatapackLocation(gameDir.resolve("global_packs").resolve("optional_data"), resourceByKey, categories, warnings, scannedLocations);
      scanGlobalPacksConfig(gameDir, resourceByKey, categories, warnings, scannedLocations);
      return resourceByKey;
   }

   /** Like {@link #collectResources} but over plain data roots; used by tests. */
   static LinkedHashMap<String, DataIndex.ResourceJson> collectResources(List<Path> dataRoots, Predicate<String> categories, List<String> warnings) {
      LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey = new LinkedHashMap<>();
      for (Path root : dataRoots) {
         scanDataRoot(root, resourceByKey, categories, warnings, "test " + root.getFileName());
      }

      return resourceByKey;
   }

   private void parseResources(LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey) {
      Map<String, DataIndex.SpawnPreset> presets = new HashMap<>();

      for (Entry<String, DataIndex.ResourceJson> entry : resourceByKey.entrySet()) {
         DataIndex.ResourceJson resource = entry.getValue();
         switch (resource.category) {
            case "species":
               this.parseSpecies(resource);
               break;
            case "spawn_detail_presets":
               this.parsePreset(entry.getKey(), resource, presets);
               break;
            case "spawn_rules":
               if (isEnabled(resource.json) && this.modsSatisfied(resource.json)) {
                  this.spawnRuleFileCount++;
               } else {
                  this.inactiveSpawnRuleFileCount++;
               }
         }
      }

      for (DataIndex.ResourceJson resource : resourceByKey.values()) {
         if (resource.category.equals("species_additions")) {
            this.parseSpeciesAddition(resource);
         }
      }

      for (DataIndex.ResourceJson resource : resourceByKey.values()) {
         if (resource.category.equals("spawn_pool_world")) {
            this.parseSpawnPool(resource, presets);
         }
      }

      this.warnings.add("Loaded " + this.uniqueSpecies().size() + " Pokémon and " + this.spawns.size() + " world spawn entries.");
      if (this.spawnRuleFileCount > 0) {
         this.warnings.add(this.spawnRuleFileCount + " spawn-rule file(s) detected; arbitrary MoLang spawn-rule effects are still not evaluated.");
      }

      if (this.excludedSpawnRouteCount > 0) {
         this.warnings.add("Ignored " + this.excludedSpawnRouteCount + " inactive spawn route(s), including disabled pools and non-positive weights.");
      }
   }

   private static int scanEnabledResourcePacks(Path gameDir, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, Predicate<String> categories, List<String> warnings, Set<Path> scannedLocations) {
      Path resourcePacksDir = gameDir.resolve("resourcepacks");
      Path optionsFile = gameDir.resolve("options.txt");
      if (!Files.isDirectory(resourcePacksDir)) {
         return 0;
      }

      if (!Files.isRegularFile(optionsFile)) {
         warnings.add("Could not find options.txt; local resource-pack data was not scanned to avoid using disabled/stale packs.");
         return 0;
      }

      String packList = null;

      try {
         for (String line : Files.readAllLines(optionsFile, StandardCharsets.UTF_8)) {
            if (line.startsWith("resourcePacks:")) {
               packList = line.substring("resourcePacks:".length()).trim();
               break;
            }
         }
      } catch (IOException error) {
         warnings.add("Could not read enabled resource packs from options.txt: " + error.getMessage());
         return 0;
      }

      if (packList != null && !packList.isBlank()) {
         Matcher matcher = Pattern.compile("\"([^\"]*)\"").matcher(packList);
         List<String> enabledPacks = new ArrayList<>();

         while (matcher.find()) {
            String packName = unescapeOptionsString(matcher.group(1));
            if (packName != null && !packName.isBlank()) {
               enabledPacks.add(packName);
            }
         }

         int packsWithData = 0;
         Set<String> enabledFileNames = new LinkedHashSet<>();

         for (String packId : enabledPacks) {
            String fileName = null;
            if (packId.startsWith("file/")) {
               fileName = packId.substring("file/".length());
            } else if (packId.startsWith("file:")) {
               fileName = packId.substring("file:".length());
            }

            if (fileName != null && !fileName.isBlank()) {
               Path packPath = resourcePacksDir.resolve(fileName).normalize();
               Path resourcePacksRoot = resourcePacksDir.toAbsolutePath().normalize();

               Path absolutePackPath;
               try {
                  absolutePackPath = packPath.toAbsolutePath().normalize();
               } catch (Exception error) {
                  absolutePackPath = packPath;
               }

               if (!absolutePackPath.startsWith(resourcePacksRoot)) {
                  warnings.add("Ignored resource pack path outside resourcepacks/: " + fileName);
               } else {
                  enabledFileNames.add(absolutePackPath.getFileName().toString());
                  if (!Files.exists(absolutePackPath)) {
                     warnings.add("Enabled resource pack was not found on disk: " + fileName);
                  } else {
                     int resourcesBefore = resourceByKey.size();
                     scanConfiguredDatapackLocation(absolutePackPath, resourceByKey, categories, warnings, scannedLocations);
                     if (resourceByKey.size() != resourcesBefore || packContainsDataTree(absolutePackPath)) {
                        packsWithData++;
                     }
                  }
               }
            }
         }

         int disabledWithData = countDisabledCombinedPacks(resourcePacksDir, enabledFileNames);
         if (disabledWithData > 0) {
            warnings.add("Ignored " + disabledWithData + " disabled resource pack(s) containing data/ so they cannot override active spawn routes.");
         }

         return packsWithData;
      } else {
         return 0;
      }
   }

   private static String unescapeOptionsString(String escaped) {
      if (escaped == null) {
         return null;
      }

      StringBuilder builder = new StringBuilder(escaped.length());
      boolean escaping = false;

      for (int i = 0; i < escaped.length(); i++) {
         char character = escaped.charAt(i);
         if (escaping) {
            builder.append(switch (character) {
               case '"' -> '"';
               case '\\' -> '\\';
               case 'n' -> '\n';
               case 'r' -> '\r';
               case 't' -> '\t';
               default -> character;
            });
            escaping = false;
         } else if (character == '\\') {
            escaping = true;
         } else {
            builder.append(character);
         }
      }

      if (escaping) {
         builder.append('\\');
      }

      return builder.toString();
   }

   private static boolean packContainsDataTree(Path pack) {
      try {
         if (Files.isDirectory(pack)) {
            return Files.isDirectory(pack.resolve("data"));
         }

         if (!pack.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            return false;
         }

         try (FileSystem zip = FileSystems.newFileSystem(pack)) {
            if (Files.isDirectory(zip.getPath("/data"))) {
               return true;
            }

            try (Stream<Path> walk = Files.walk(zip.getPath("/"), 3)) {
               return walk.filter(file -> Files.isRegularFile(file))
                  .filter(file -> file.getFileName().toString().equals("pack.mcmeta"))
                  .anyMatch(mcmeta -> Files.isDirectory(mcmeta.getParent().resolve("data")));
            }
         }
      } catch (Exception error) {
         return false;
      }
   }

   private static int countDisabledCombinedPacks(Path resourcePacksDir, Set<String> enabledFileNames) {
      int count = 0;

      try (Stream<Path> entries = Files.list(resourcePacksDir)) {
         for (Path pack : entries.toList()) {
            if (!enabledFileNames.contains(pack.getFileName().toString()) && packContainsDataTree(pack)) {
               count++;
            }
         }
      } catch (IOException error) {
      }

      return count;
   }

   private static void scanConfiguredDatapackLocation(Path location, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, Predicate<String> categories, List<String> warnings, Set<Path> scannedLocations) {
      if (location != null) {
         Path normalized;
         try {
            normalized = location.toAbsolutePath().normalize();
         } catch (Exception error) {
            normalized = location.normalize();
         }

         if (scannedLocations.add(normalized) && Files.exists(normalized)) {
            if (Files.isRegularFile(normalized)) {
               if (normalized.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                  scanDatapackZip(normalized, resourceByKey, categories, warnings);
               }
            } else {
               Path dataDir = normalized.resolve("data");
               if (Files.isDirectory(dataDir) && Files.isRegularFile(normalized.resolve("pack.mcmeta"))) {
                  scanDataRoot(dataDir, resourceByKey, categories, warnings, "datapack " + normalized.getFileName());
               } else {
                  scanInstanceDatapacks(normalized, resourceByKey, categories, warnings);
               }
            }
         }
      }
   }

   private static void scanGlobalPacksConfig(Path gameDir, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, Predicate<String> categories, List<String> warnings, Set<Path> scannedLocations) {
      Path configFile = gameDir.resolve("config").resolve("global_packs.toml");
      if (Files.isRegularFile(configFile)) {
         try {
            List<String> lines = Files.readAllLines(configFile, StandardCharsets.UTF_8);
            boolean inDatapacksSection = false;
            StringBuilder pendingValue = new StringBuilder();

            for (String line : lines) {
               String trimmed = line.replaceFirst("#.*$", "").trim();
               if (!trimmed.isBlank()) {
                  if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                     inDatapacksSection = trimmed.equalsIgnoreCase("[datapacks]");
                     pendingValue.setLength(0);
                  } else if (inDatapacksSection) {
                     if (pendingValue.length() > 0) {
                        pendingValue.append(' ');
                     }

                     pendingValue.append(trimmed);
                     if (pendingValue.indexOf("[") < 0 || pendingValue.indexOf("]") >= 0) {
                        String assignment = pendingValue.toString();
                        pendingValue.setLength(0);
                        int equalsAt = assignment.indexOf('=');
                        String key;
                        if (equalsAt >= 0 && ((key = assignment.substring(0, equalsAt).trim().toLowerCase(Locale.ROOT)).equals("required") || key.equals("optional"))) {
                           String listText = assignment.substring(equalsAt + 1);
                           Matcher matcher = Pattern.compile("[\\\"']([^\\\"']+)[\\\"']").matcher(listText);

                           while (matcher.find()) {
                              String configuredPath = matcher.group(1).trim();
                              if (!configuredPath.isBlank()) {
                                 Path location = Paths.get(configuredPath);
                                 if (!location.isAbsolute()) {
                                    location = gameDir.resolve(location);
                                 }

                                 scanConfiguredDatapackLocation(location, resourceByKey, categories, warnings, scannedLocations);
                              }
                           }
                        }
                     }
                  }
               }
            }
         } catch (Exception error) {
            warnings.add("Could not read Global Packs datapack paths: " + error.getMessage());
         }
      }
   }

   private static void scanDatapackZip(Path zipFile, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, Predicate<String> categories, List<String> warnings) {
      try (FileSystem zip = FileSystems.newFileSystem(zipFile)) {
         Set<Path> dataRoots = new LinkedHashSet<>();
         Path rootData = zip.getPath("/data");
         if (Files.isDirectory(rootData)) {
            dataRoots.add(rootData);
         }

         if (dataRoots.isEmpty()) {
            try (Stream<Path> walk = Files.walk(zip.getPath("/"), 3)) {
               for (Path mcmeta : walk.filter(item -> Files.isRegularFile(item)).filter(item -> item.getFileName().toString().equals("pack.mcmeta")).toList()) {
                  Path nestedData = mcmeta.getParent().resolve("data");
                  if (Files.isDirectory(nestedData)) {
                     dataRoots.add(nestedData);
                  }
               }
            }
         }

         for (Path dataRoot : dataRoots) {
            scanDataRoot(dataRoot, resourceByKey, categories, warnings, "pack " + zipFile.getFileName());
         }
      } catch (Exception error) {
         warnings.add("Could not scan pack " + zipFile.getFileName() + ": " + error.getMessage());
      }
   }

   private static void scanInstanceDatapacks(Path folder, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, Predicate<String> categories, List<String> warnings) {
      if (Files.isDirectory(folder)) {
         try (Stream<Path> walk = Files.walk(folder, 4)) {
            for (Path packDir : walk.filter(file -> Files.isRegularFile(file))
               .filter(file -> file.getFileName().toString().equals("pack.mcmeta"))
               .map(Path::getParent)
               .distinct()
               .toList()) {
               Path dataDir = packDir.resolve("data");
               if (Files.isDirectory(dataDir)) {
                  scanDataRoot(dataDir, resourceByKey, categories, warnings, "datapack " + packDir.getFileName());
               }
            }
         } catch (IOException error) {
            warnings.add("Could not discover folder datapacks: " + error.getMessage());
         }

         try (Stream<Path> walk = Files.walk(folder, 3)) {
            for (Path zipFile : walk.filter(file -> Files.isRegularFile(file))
               .filter(file -> file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
               .toList()) {
               scanDatapackZip(zipFile, resourceByKey, categories, warnings);
            }
         } catch (IOException error) {
            warnings.add("Could not discover ZIP datapacks: " + error.getMessage());
         }
      }
   }

   private static void scanDataRoot(Path root, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, Predicate<String> categories, List<String> warnings, String sourceLabel) {
      try (Stream<Path> walk = Files.walk(root)) {
         for (Path file : walk.filter(item -> Files.isRegularFile(item)).filter(item -> item.getFileName().toString().endsWith(".json")).toList()) {
            Path relativePath = root.relativize(file);
            if (relativePath.getNameCount() >= 3) {
               String namespace = relativePath.getName(0).toString();
               String category = relativePath.getName(1).toString();
               if (categories.test(category)) {
                  String resourceKey = namespace + ":" + relativePath.subpath(1, relativePath.getNameCount()).toString().replace('\\', '/');

                  try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                     JsonElement element = JsonParser.parseReader(reader);
                     if (element.isJsonObject()) {
                        DataIndex.ResourceJson resource = new DataIndex.ResourceJson(namespace, category, file, element.getAsJsonObject(), sourceLabel);
                        DataIndex.ResourceJson previous = resourceByKey.put(resourceKey, resource);
                        if (previous != null && !previous.source.equals(resource.source)) {
                           warnings.add("Resource override " + resourceKey + ": " + previous.source + " -> " + resource.source);
                        }
                     }
                  } catch (Exception error) {
                     warnings.add("Could not parse " + resourceKey + " from " + sourceLabel + ": " + error.getMessage());
                  }
               }
            }
         }
      } catch (IOException error) {
         warnings.add("Could not scan " + sourceLabel + ": " + error.getMessage());
      }
   }

   private static boolean isInterestingCategory(String category) {
      return category.equals("species")
         || category.equals("species_additions")
         || category.equals("spawn_pool_world")
         || category.equals("spawn_detail_presets")
         || category.equals("spawn_rules");
   }

   private void parseSpecies(DataIndex.ResourceJson resource) {
      JsonObject json = resource.json;
      String declaredName = getString(json, "name", null);
      String fileName = resource.path.getFileName().toString().replaceFirst("\\.json$", "");
      String fileSpeciesName = fileName.replaceFirst("^\\d+[_-]*", "");
      String key = declaredName != null ? SpeciesInfo.normalize(declaredName) : SpeciesInfo.normalize(fileSpeciesName);
      if (!key.isBlank()) {
         SpeciesInfo info = this.species.computeIfAbsent(key, newKey -> new SpeciesInfo(newKey, declaredName != null ? declaredName : fileSpeciesName));
         info.addSource(resource.source);
         info.setDisplayName(declaredName);
         info.setResourceId(resource.namespace + ":" + fileSpeciesName.toLowerCase(Locale.ROOT));
         if (json.has("nationalPokedexNumber")) {
            try {
               info.setNationalPokedexNumber(json.get("nationalPokedexNumber").getAsInt());
            } catch (Exception error) {
            }
         }

         if (json.has("primaryType")) {
            info.setPrimaryType(getString(json, "primaryType", null));
         }

         if (json.has("secondaryType")) {
            info.setSecondaryType(getString(json, "secondaryType", null));
         }

         if (json.has("eggGroups")) {
            info.setEggGroups(stringList(json.get("eggGroups")));
         }

         if (json.has("evYield")) {
            info.setEvYield(intMap(json.get("evYield")));
         }

         if (json.has("aspects")) {
            info.setBaseAspects(stringList(json.get("aspects")));
         }

         parseSizeInto(info, json);
         parseFormsInto(info, json.get("forms"));
         String fileKey = SpeciesInfo.normalize(fileSpeciesName);
         if (!fileKey.isBlank() && !fileKey.equals(key)) {
            this.species.putIfAbsent(fileKey, info);
         }
      }
   }

   private void parseSpeciesAddition(DataIndex.ResourceJson resource) {
      JsonObject json = resource.json;
      String target = getString(json, "target", null);
      if (target != null) {
         SpeciesInfo info = this.findSpecies(target);
         if (info != null) {
            info.addSource(resource.source);
            if (json.has("nationalPokedexNumber")) {
               try {
                  info.setNationalPokedexNumber(json.get("nationalPokedexNumber").getAsInt());
               } catch (Exception error) {
               }
            }

            if (json.has("primaryType")) {
               info.setPrimaryType(getString(json, "primaryType", null));
            }

            if (json.has("secondaryType")) {
               info.setSecondaryType(getString(json, "secondaryType", null));
            }

            if (json.has("eggGroups")) {
               info.setEggGroups(stringList(json.get("eggGroups")));
            }

            if (json.has("evYield")) {
               info.setEvYield(intMap(json.get("evYield")));
            }

            if (json.has("aspects")) {
               info.setBaseAspects(stringList(json.get("aspects")));
            }

            parseSizeInto(info, json);
            parseFormsInto(info, json.get("forms"));
         }
      }
   }

   private static void parseSizeInto(SpeciesInfo species, JsonObject json) {
      JsonElement hitbox = json.get("hitbox");
      if (hitbox != null && hitbox.isJsonObject()) {
         JsonObject box = hitbox.getAsJsonObject();
         species.setHitbox(getDouble(box, "width", species.hitboxWidth()), getDouble(box, "height", species.hitboxHeight()));
      }

      if (json.has("baseScale")) {
         species.setBaseScale(getDouble(json, "baseScale", species.baseScale()));
      }
   }

   private static void parseFormsInto(SpeciesInfo species, JsonElement formsJson) {
      if (formsJson != null && formsJson.isJsonArray()) {
         for (JsonElement element2 : formsJson.getAsJsonArray()) {
            if (element2.isJsonObject()) {
               JsonObject json2 = element2.getAsJsonObject();
               species.addForm(
                  new SpeciesInfo.FormInfo(
                     getString(json2, "name", ""),
                     stringList(json2.get("aspects")),
                     getString(json2, "primaryType", null),
                     getString(json2, "secondaryType", null),
                     stringList(json2.get("eggGroups")),
                     intMap(json2.get("evYield"))
                  )
               );
            }
         }
      }
   }

   private void parsePreset(String resourceKey, DataIndex.ResourceJson resource, Map<String, DataIndex.SpawnPreset> presets) {
      JsonObject json = resource.json;
      String presetName = resourceKey.substring(resourceKey.indexOf(':') + 1);
      presetName = presetName.substring("spawn_detail_presets/".length()).replaceFirst("\\.json$", "");
      String namespacedName = resource.namespace + ":" + presetName;
      DataIndex.SpawnPreset preset = new DataIndex.SpawnPreset(
         getString(json, "spawnablePositionType", getString(json, "context", null)),
         conditionObjects(json, "condition", "conditions"),
         conditionObjects(json, "anticondition", "antiConditions")
      );
      presets.put(namespacedName, preset);
      if (resource.namespace.equals("cobblemon")) {
         presets.putIfAbsent(presetName, preset);
      }
   }

   private void parseSpawnPool(DataIndex.ResourceJson resource, Map<String, DataIndex.SpawnPreset> presets) {
      JsonObject json = resource.json;
      if (isEnabled(json) && this.modsSatisfied(json)) {
         JsonElement spawnsJson = json.get("spawns");
         if (spawnsJson != null && spawnsJson.isJsonArray()) {
            int spawnIndex = -1;
            for (JsonElement spawnJson : spawnsJson.getAsJsonArray()) {
               spawnIndex++;
               String pokemonExpression;
               JsonObject spawn;
               if (spawnJson.isJsonObject()
                  && "pokemon".equalsIgnoreCase(getString(spawn = spawnJson.getAsJsonObject(), "type", "pokemon"))
                  && (pokemonExpression = getString(spawn, "pokemon", null)) != null
                  && !pokemonExpression.isBlank()) {
                  String speciesToken = pokemonExpression.trim().split("\\s+", 2)[0];
                  String speciesKey = SpeciesInfo.normalize(speciesToken);
                  String bucket = getString(spawn, "bucket", "common");
                  double weight = getDouble(spawn, "weight", 1.0);
                  String spawnId = getString(spawn, "id", resource.path.getFileName().toString());
                  if (Double.isFinite(weight) && !(weight <= 0.0)) {
                     String positionType = getString(spawn, "spawnablePositionType", getString(spawn, "context", null));
                     List<DataIndex.SpawnPreset> spawnPresets = new ArrayList<>();
                     for (String presetName : stringList(spawn.get("presets"))) {
                        String namespacedPreset = presetName.contains(":") ? presetName : "cobblemon:" + presetName;
                        DataIndex.SpawnPreset preset = presets.getOrDefault(namespacedPreset, presets.get(presetName));
                        if (preset != null) {
                           spawnPresets.add(preset);
                        }
                     }

                     // Like Cobblemon, the first preset that names a position type wins over the spawn's own.
                     for (DataIndex.SpawnPreset preset : spawnPresets) {
                        if (preset.positionType != null && !preset.positionType.isBlank()) {
                           positionType = preset.positionType;
                           break;
                        }
                     }

                     List<JsonObject> conditionJson = new ArrayList<>(conditionObjects(spawn, "condition", "conditions"));
                     List<JsonObject> antiConditionJson = new ArrayList<>(conditionObjects(spawn, "anticondition", "antiConditions"));
                     String mergeType = positionType == null ? null : positionType.toLowerCase(Locale.ROOT);
                     for (DataIndex.SpawnPreset preset : spawnPresets) {
                        for (JsonObject presetCondition : preset.conditions) {
                           PresetMerge.applyCondition(conditionJson, presetCondition, mergeType);
                        }

                        preset.antiConditions.forEach(anticondition -> antiConditionJson.add(anticondition.deepCopy()));
                     }

                     // Condition keys written directly on the spawn (a stray "canSeeSky") are ignored, as in Cobblemon.
                     List<SpawnCondition> conditions = conditionJson.stream().map(SpawnCondition::from).toList();
                     List<SpawnCondition> antiConditions = antiConditionJson.stream().map(SpawnCondition::from).toList();
                     List<SpawnEntry.WeightMultiplier> weightMultipliers = parseWeightMultipliers(spawn);
                     this.spawns.addAll(
                        SpawnEntry.split(
                           spawnId,
                           pokemonExpression,
                           speciesKey,
                           positionType,
                           bucket,
                           weight,
                           conditions,
                           antiConditions,
                           weightMultipliers,
                           resource.resourceName(),
                           resource.resourceName() + "#" + spawnIndex
                        )
                     );
                  } else {
                     this.excludedSpawnRouteCount++;
                     this.recordExcludedRoute(
                        "pokemon=" + speciesKey + " id=" + spawnId + " reason=non-positive-weight weight=" + weight + " source=" + resource.resourceName()
                     );
                  }
               }
            }
         }
      } else {
         JsonElement spawnsJson = json.get("spawns");
         int routeCount = spawnsJson != null && spawnsJson.isJsonArray() ? spawnsJson.getAsJsonArray().size() : 0;
         this.excludedSpawnRouteCount += routeCount;
         this.recordExcludedRoute("pool=" + resource.resourceName() + " reason=disabled-or-mod-requirements routes=" + routeCount);
      }
   }

   private void recordExcludedRoute(String description) {
      if (description != null && !description.isBlank() && this.excludedSpawnRoutes.size() < 1024) {
         this.excludedSpawnRoutes.add(description);
      }
   }

   private boolean modsSatisfied(JsonObject json) {
      for (String modId : stringList(json.get("neededInstalledMods"))) {
         if (!this.isModLoaded.test(modId)) {
            return false;
         }
      }

      for (String modId : stringList(json.get("neededUninstalledMods"))) {
         if (this.isModLoaded.test(modId)) {
            return false;
         }
      }

      return true;
   }

   static boolean isEnabled(JsonObject json) {
      if (json != null && json.has("enabled")) {
         return getBoolean(json, "enabled", true);
      } else {
         return json == null || !json.has("enable") || getBoolean(json, "enable", true);
      }
   }

   static List<SpawnEntry.WeightMultiplier> parseWeightMultipliers(JsonObject json) {
      if (json == null) {
         return List.of();
      }

      ArrayList<SpawnEntry.WeightMultiplier> multipliers = new ArrayList<>();
      appendWeightMultipliers(json.get("weightMultiplier"), multipliers);
      appendWeightMultipliers(json.get("weightMultipliers"), multipliers);
      return List.copyOf(multipliers);
   }

   private static void appendWeightMultipliers(JsonElement element, List<SpawnEntry.WeightMultiplier> multipliers) {
      if (element != null && !element.isJsonNull()) {
         if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) {
               parseOneMultiplier(item, multipliers);
            }
         } else {
            parseOneMultiplier(element, multipliers);
         }

      }
   }

   private static void parseOneMultiplier(JsonElement element, List<SpawnEntry.WeightMultiplier> multipliers) {
      if (element.isJsonObject()) {
         JsonObject json = element.getAsJsonObject();
         // Like Cobblemon's WeightMultiplier, only condition, anticondition and multiplier are read.
         multipliers.add(
            new SpawnEntry.WeightMultiplier(
               getDouble(json, "multiplier", 1.0), conditionList(json, "condition", "conditions"), conditionList(json, "anticondition", "antiConditions")
            )
         );
      }
   }

   /** Copies of the condition objects under the singular and plural keys. */
   private static List<JsonObject> conditionObjects(JsonObject json, String singularKey, String pluralKey) {
      List<JsonObject> objects = new ArrayList<>();
      for (String key : List.of(singularKey, pluralKey)) {
         JsonElement element = json.get(key);
         if (element == null || element.isJsonNull()) {
            continue;
         }

         if (element.isJsonObject()) {
            objects.add(element.getAsJsonObject().deepCopy());
         } else if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) {
               if (item.isJsonObject()) {
                  objects.add(item.getAsJsonObject().deepCopy());
               }
            }
         }
      }

      return objects;
   }

   private static List<SpawnCondition> conditionList(JsonObject json, String singularKey, String pluralKey) {
      return conditionObjects(json, singularKey, pluralKey).stream().map(SpawnCondition::from).filter(Objects::nonNull).toList();
   }

   private static List<String> stringList(JsonElement element) {
      if (element != null && !element.isJsonNull()) {
         List<String> values = new ArrayList<>();
         if (!element.isJsonArray()) {
            if (element.isJsonPrimitive()) {
               try {
                  values.add(element.getAsString());
               } catch (Exception error) {
               }
            }
         } else {
            for (JsonElement item : element.getAsJsonArray()) {
               if (item.isJsonPrimitive()) {
                  try {
                     values.add(item.getAsString());
                  } catch (Exception error) {
                  }
               }
            }
         }

         return values;
      } else {
         return List.of();
      }
   }

   private static Map<String, Integer> intMap(JsonElement element) {
      if (element != null && element.isJsonObject()) {
         Map<String, Integer> values = new LinkedHashMap<>();

         for (Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            try {
               values.put(entry.getKey(), entry.getValue().getAsInt());
            } catch (Exception error) {
            }
         }

         return values;
      } else {
         return Map.of();
      }
   }

   private static String getString(JsonObject json, String key, String fallback) {
      if (json != null && json.has(key) && !json.get(key).isJsonNull()) {
         try {
            return json.get(key).getAsString();
         } catch (Exception error) {
            return fallback;
         }
      } else {
         return fallback;
      }
   }

   private static boolean getBoolean(JsonObject json, String key, boolean fallback) {
      if (json != null && json.has(key) && !json.get(key).isJsonNull()) {
         try {
            return json.get(key).getAsBoolean();
         } catch (Exception error) {
            return fallback;
         }
      } else {
         return fallback;
      }
   }

   private static double getDouble(JsonObject json, String key, double fallback) {
      if (json != null && json.has(key) && !json.get(key).isJsonNull()) {
         try {
            return json.get(key).getAsDouble();
         } catch (Exception error) {
            return fallback;
         }
      } else {
         return fallback;
      }
   }

   public record FormSpawnOption(String key, String label) {
      public String label() {
         if (this.label != null && this.key != null && "Meteor".equalsIgnoreCase(this.label)) {
            String key = this.key.toLowerCase(Locale.ROOT);
            if (!key.contains("core")) {
               return this.label;
            }

            for (String color : List.of("red", "orange", "yellow", "green", "blue", "indigo", "violet")) {
               if (key.contains(color)) {
                  return Character.toUpperCase(color.charAt(0)) + color.substring(1) + " Core";
               }
            }

            return "Core";
         } else {
            return this.label;
         }
      }
   }

   record ResourceJson(String namespace, String category, Path path, JsonObject json, String source) {
      private String resourceName() {
         return this.source + " :: " + this.namespace + ":" + this.category + "/" + this.path.getFileName();
      }
   }

   private record SpawnPreset(String positionType, List<JsonObject> conditions, List<JsonObject> antiConditions) {
   }

   private record SpawnVariant(String key, String label) {
   }
}
