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
   private static volatile DataIndex INSTANCE;
   private static volatile boolean CONTEXT_CACHE_CHECKED;
   private static volatile int AUDIT_SOURCES_RESTORED_ID;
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
      int number = System.identityHashCode(index);
      if (number != AUDIT_SOURCES_RESTORED_ID) {
         DataAuditSourceStore.restore(index);
         AUDIT_SOURCES_RESTORED_ID = number;
      }

      if (CONTEXT_CACHE_CHECKED) {
         return index;
      }

      Class<DataIndex> type = DataIndex.class;
      synchronized (DataIndex.class) {
         if (CONTEXT_CACHE_CHECKED) {
            return index;
         }

         CONTEXT_CACHE_CHECKED = true;
         boolean flag = !index.spawns.isEmpty() && index.spawns.stream().allMatch(entry -> "grounded".equals(entry.context));
         boolean value = index.spawns.stream().anyMatch(entry -> !Double.isFinite(entry.weight) || entry.weight <= 0.0);
         if (!flag && !value) {
            return index;
         }

         SessionDiagnostics.event(
            "legacy-context-cache",
            flag
               ? "All cached routes were grounded; rebuilding for Cobblemon spawnablePositionType."
               : "Cached inactive/zero-weight routes were found; rebuilding the active spawn index."
         );
         DiskCacheStore.reloadIndex();
         DataIndex index2 = DiskCacheStore.currentIndex();
         AUDIT_SOURCES_RESTORED_ID = System.identityHashCode(index2);
         return index2;
      }
   }

   public static void reload() {
      DiskCacheStore.reloadIndex();
   }

   public Map<String, SpeciesInfo> species() {
      return Collections.unmodifiableMap(this.species);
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

   public void restoreAuditCounts(int number, int value, Collection<String> texts) {
      this.inactiveSpawnRuleFileCount = Math.max(0, number);
      this.excludedSpawnRouteCount = Math.max(0, value);
      this.excludedSpawnRoutes.clear();
      if (texts != null) {
         this.excludedSpawnRoutes.addAll(texts);
      }
   }

   public List<SpeciesInfo> uniqueSpecies() {
      Map<String, SpeciesInfo> speciesByKey = new LinkedHashMap<>();

      for (SpeciesInfo value : this.species.values()) {
         speciesByKey.putIfAbsent(value.key(), value);
      }

      return speciesByKey.values().stream().sorted(Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER)).toList();
   }

   public List<SpeciesInfo> browserSpecies() {
      List<SpeciesInfo> value = this.browserSpecies;
      if (value != null) {
         return value;
      }

      synchronized (this) {
         value = this.browserSpecies;
         if (value == null) {
            Map<String, SpeciesInfo> speciesByKey = new LinkedHashMap<>();

            for (SpawnEntry entry : this.spawns) {
               SpeciesInfo species2 = this.findSpecies(entry.speciesKey);
               if (species2 != null) {
                  speciesByKey.putIfAbsent(species2.key(), species2);
               }
            }

            value = speciesByKey.values().stream().sorted(Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER)).toList();
            this.browserSpecies = value;
         }

         return value;
      }
   }

   public SpeciesInfo findSpecies(String text) {
      String normalize = SpeciesInfo.normalize(text);
      SpeciesInfo value = this.species.get(normalize);
      if (value != null) {
         return value;
      }

      for (SpeciesInfo species2 : this.species.values()) {
         if (SpeciesInfo.normalize(species2.displayName()).equals(normalize)) {
            return species2;
         }
      }

      return null;
   }

   public List<SpawnEntry> spawnsForSpecies(String text) {
      SpeciesInfo value = this.findSpecies(text);
      return value == null ? List.of() : this.spawns.stream().filter(entry -> {
         if (entry.speciesKey.equals(value.key())) {
            return true;
         }

         SpeciesInfo species2 = this.findSpecies(entry.speciesKey);
         return species2 != null && species2.key().equals(value.key());
      }).toList();
   }

   public List<SpawnEntry> spawnsForSpecies(String text, String value) {
      if (FormPolicy.collapseSpawnForms(this, text)) {
         return this.spawnsForSpecies(text);
      } else {
         List<SpawnEntry> spawnsForSpecies = this.spawnsForSpecies(text);
         if (value != null && !value.isBlank()) {
            SpeciesInfo species2 = this.findSpecies(text);
            String lower = value.trim().toLowerCase(Locale.ROOT);
            return spawnsForSpecies.stream().filter(entry -> lower.equals(spawnVariant(species2, entry.pokemonExpression).key())).toList();
         } else {
            return spawnsForSpecies;
         }
      }
   }

   public List<DataIndex.FormSpawnOption> spawnFormOptions(String text) {
      SpeciesInfo value = this.findSpecies(text);
      return value != null && !FormPolicy.collapseSpawnForms(this, value.key()) ? this.cachedSpawnFormOptions().getOrDefault(value.key(), List.of()) : List.of();
   }

   public Set<String> selectableSpawnFormSpeciesKeys() {
      return this.cachedSpawnFormOptions().keySet();
   }

   private Map<String, List<DataIndex.FormSpawnOption>> cachedSpawnFormOptions() {
      Map<String, List<DataIndex.FormSpawnOption>> formSpawnOptionsByKey = this.spawnFormOptionsBySpecies;
      if (formSpawnOptionsByKey != null) {
         return formSpawnOptionsByKey;
      }

      synchronized (this) {
         formSpawnOptionsByKey = this.spawnFormOptionsBySpecies;
         if (formSpawnOptionsByKey != null) {
            return formSpawnOptionsByKey;
         }

         Map<String, LinkedHashMap<String, String>> textByKeyByKey = new LinkedHashMap<>();

         for (SpawnEntry entry : this.spawns) {
            SpeciesInfo species2 = this.findSpecies(entry.speciesKey);
            if (species2 != null && !FormPolicy.collapseSpawnForms(this, species2.key())) {
               DataIndex.SpawnVariant spawnVariant = spawnVariant(species2, entry.pokemonExpression);
               textByKeyByKey.computeIfAbsent(species2.key(), item -> new LinkedHashMap<>()).putIfAbsent(spawnVariant.key(), spawnVariant.label());
            }
         }

         Map<String, List<DataIndex.FormSpawnOption>> value = new LinkedHashMap<>();

         for (Entry<String, LinkedHashMap<String, String>> entry : textByKeyByKey.entrySet()) {
            LinkedHashMap<String, String> textByKey = entry.getValue();
            if (textByKey.size() != 1 || !textByKey.containsKey("__base__")) {
               Map<String, String> textByKey2 = textByKey;
               List<DataIndex.FormSpawnOption> formSpawnOptions = textByKey2.entrySet()
                  .stream()
                  .map(item -> new DataIndex.FormSpawnOption(item.getKey(), item.getValue()))
                  .sorted(
                     Comparator.<DataIndex.FormSpawnOption, Boolean>comparing(item -> !"__base__".equals(item.key()))
                        .thenComparing(DataIndex.FormSpawnOption::label, String.CASE_INSENSITIVE_ORDER)
                  )
                  .toList();
               value.put(entry.getKey(), formSpawnOptions);
            }
         }

         this.spawnFormOptionsBySpecies = formSpawnOptionsByKey = Collections.unmodifiableMap(value);
         return formSpawnOptionsByKey;
      }
   }

   private static DataIndex.SpawnVariant spawnVariant(SpeciesInfo value, String text) {
      if (text != null && !text.isBlank()) {
         String[] parts = text.trim().split("\\s+");
         if (parts.length <= 1) {
            return new DataIndex.SpawnVariant("__base__", "Base form");
         }

         List<String> texts = new ArrayList<>();
         List<String> texts2 = new ArrayList<>();

         for (int i = 1; i < parts.length; i++) {
            String cleanPropertyToken = cleanPropertyToken(parts[i]);
            if (!cleanPropertyToken.isBlank()) {
               int index = cleanPropertyToken.indexOf(61);
               if (index < 0) {
                  if (!NON_FORM_POKEMON_PROPERTIES.contains(SpeciesInfo.normalize(cleanPropertyToken))) {
                     String simplifyVariantAtom = simplifyVariantAtom(cleanPropertyToken);
                     if (!simplifyVariantAtom.isBlank() && !texts.contains(simplifyVariantAtom)) {
                        texts.add(simplifyVariantAtom);
                     }

                     String value3;
                     if (!(value3 = prettyVariantWord(cleanPropertyToken)).isBlank() && !texts2.contains(value3)) {
                        texts2.add(value3);
                     }
                  }
               } else {
                  String part = cleanPropertyToken.substring(0, index);
                  String part2 = cleanPropertyToken.substring(index + 1);
                  String normalize = SpeciesInfo.normalize(part);
                  if (!normalize.isBlank() && !NON_FORM_POKEMON_PROPERTIES.contains(normalize)) {
                     for (String value3 : part2.split("[,;|]+")) {
                        addPropertyAtoms(texts, part, value3);
                        String friendlyPropertyLabel = friendlyPropertyLabel(part, value3);
                        if (!friendlyPropertyLabel.isBlank() && !texts2.contains(friendlyPropertyLabel)) {
                           texts2.add(friendlyPropertyLabel);
                        }
                     }
                  }
               }
            }
         }

         if (texts.isEmpty()) {
            return new DataIndex.SpawnVariant("__base__", "Base form");
         }

         List<String> value2 = texts.stream().filter(item -> !item.isBlank()).distinct().sorted().toList();
         String text2 = "route:" + String.join("+", value2);
         if (value != null && "minior".equals(value.key())) {
            if (texts2.size() >= 2 && "Core".equalsIgnoreCase((String)texts2.get(0))) {
               return new DataIndex.SpawnVariant(text2, (String)texts2.get(1) + " Core");
            }

            if (!texts2.isEmpty()) {
               return new DataIndex.SpawnVariant(text2, String.join(" • ", texts2));
            }
         }

         SpeciesInfo.FormInfo formInfo;
         String text3;
         if ((formInfo = bestMatchingForm(value, value2, text)) != null) {
            String value3 = formInfo.name() == null ? "" : formInfo.name().trim();
            text3 = value3.isBlank() ? friendlyAtomsLabel(formInfo.aspects()) : value3;
         } else {
            text3 = texts2.isEmpty() ? friendlyAtomsLabel(value2) : String.join(" • ", texts2);
         }

         return new DataIndex.SpawnVariant(text2, text3);
      } else {
         return new DataIndex.SpawnVariant("__base__", "Base form");
      }
   }

   private static SpeciesInfo.FormInfo bestMatchingForm(SpeciesInfo value, List<String> texts, String text) {
      if (value != null && !value.forms().isEmpty()) {
         SpeciesInfo.FormInfo formInfo = null;
         int number = -1;
         String simplifyVariantAtom = simplifyVariantAtom(text);

         for (SpeciesInfo.FormInfo formInfo2 : value.forms()) {
            List<String> aspects = formInfo2.aspects();
            int number2;
            boolean flag;
            if (!aspects.isEmpty()) {
               flag = true;
               number2 = 0;

               for (String text2 : aspects) {
                  if (!variantAspectMatches(text2, texts, simplifyVariantAtom)) {
                     flag = false;
                     break;
                  }

                  number2++;
               }
            } else {
               String simplifyVariantAtom2 = simplifyVariantAtom(formInfo2.name());
               flag = !simplifyVariantAtom2.isBlank() && (simplifyVariantAtom.contains(simplifyVariantAtom2) || texts.stream().anyMatch(item -> variantsEquivalent(item, simplifyVariantAtom2)));
               number2 = flag ? 1 : 0;
            }

            if (flag && number2 > number) {
               formInfo = formInfo2;
               number = number2;
            }
         }

         return formInfo;
      } else {
         return null;
      }
   }

   private static boolean variantAspectMatches(String text, List<String> texts, String value) {
      String simplifyVariantAtom = simplifyVariantAtom(text);
      if (simplifyVariantAtom.isBlank()) {
         return false;
      }

      if (value.contains(simplifyVariantAtom)) {
         return true;
      }

      for (String text2 : texts) {
         if (variantsEquivalent(text2, simplifyVariantAtom)) {
            return true;
         }
      }

      return false;
   }

   private static boolean variantsEquivalent(String text, String value) {
      String simplifyVariantAtom = simplifyVariantAtom(text);
      String simplifyVariantAtom2 = simplifyVariantAtom(value);
      return !simplifyVariantAtom.isBlank() && !simplifyVariantAtom2.isBlank() && (simplifyVariantAtom.equals(simplifyVariantAtom2) || simplifyVariantAtom.contains(simplifyVariantAtom2) || simplifyVariantAtom2.contains(simplifyVariantAtom));
   }

   private static void addPropertyAtoms(List<String> texts, String text, String value) {
      String text2 = text == null ? "" : text.toLowerCase(Locale.ROOT).replace('-', '_');
      String value2 = value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\[\\]{}()\"']", "");
      String simplifyVariantAtom = simplifyVariantAtom(value2);
      if (!simplifyVariantAtom.isBlank()) {
         addAtom(texts, simplifyVariantAtom);
         String[] parts = text2.split("[_-]+");

         for (String text3 : parts) {
            String singularize2 = singularize(SpeciesInfo.normalize(text3));
            if (!singularize2.isBlank()) {
               addAtom(texts, simplifyVariantAtom(value2 + singularize2));
               addAtom(texts, simplifyVariantAtom(singularize2 + value2));
            }
         }

         String singularize = singularize(SpeciesInfo.normalize(text2));
         if (!singularize.isBlank()) {
            addAtom(texts, simplifyVariantAtom(singularize + value2));
         }

         if (text2.contains("breed")) {
            addAtom(texts, simplifyVariantAtom(value2 + "breed"));
         }

         if (text2.contains("flower")) {
            addAtom(texts, simplifyVariantAtom(value2 + "flower"));
         }

         if (text2.contains("sea")) {
            addAtom(texts, simplifyVariantAtom(value2 + "sea"));
         }

         if (text2.contains("season")) {
            addAtom(texts, simplifyVariantAtom(value2 + "season"));
         }

         if (text2.contains("segment")) {
            addAtom(texts, simplifyVariantAtom(value2 + "segment"));
         }

         if (text2.contains("family")) {
            addAtom(texts, simplifyVariantAtom("family" + value2));
         }
      }
   }

   private static void addAtom(List<String> texts, String text) {
      if (text != null && !text.isBlank() && !texts.contains(text)) {
         texts.add(text);
      }
   }

   private static String cleanPropertyToken(String text) {
      return text == null ? "" : text.trim().replaceAll("^[,;]+|[,;]+$", "");
   }

   private static String singularize(String text) {
      if (text == null) {
         return "";
      } else if (text.endsWith("ies") && text.length() > 3) {
         return text.substring(0, text.length() - 3) + "y";
      } else {
         return text.endsWith("s") && text.length() > 3 ? text.substring(0, text.length() - 1) : text;
      }
   }

   private static String simplifyVariantAtom(String text) {
      String normalize = SpeciesInfo.normalize(text);
      normalize = normalize.replace("hisuian", "hisui").replace("alolan", "alola").replace("galarian", "galar").replace("paldean", "paldea");
      normalize = normalize.replace("flowercolour", "flowercolor");

      for (String value : List.of("form", "variant", "aspect", "mode", "style", "pattern", "colour", "color", "of")) {
         normalize = normalize.replace(value, "");
      }

      return normalize;
   }

   private static String friendlyPropertyLabel(String text, String value) {
      String text2 = text == null ? "" : text.toLowerCase(Locale.ROOT).replace('-', '_');
      String value2 = value == null ? "" : value.replaceAll("[\\[\\]{}()\"']", "");
      if (value2.isBlank()) {
         return "";
      }

      String normalize = SpeciesInfo.normalize(text2);
      if ("true".equalsIgnoreCase(value2)) {
         if (normalize.contains("whiscashnero")) {
            return "Nero";
         }

         if (normalize.contains("wooperheart")) {
            return "Heart";
         }
      }

      if (text2.contains("breed")) {
         return prettyForm(value2) + " Breed";
      } else if (text2.contains("flower")) {
         return prettyForm(value2) + " Flower";
      } else if (text2.contains("sea")) {
         return prettyForm(value2) + " Sea";
      } else if (text2.contains("season")) {
         return prettyForm(value2);
      } else if (text2.contains("gender")) {
         return prettyForm(value2);
      } else if (text2.contains("segment")) {
         return prettyForm(value2) + " Segment";
      } else {
         return text2.contains("family") ? "Family " + prettyForm(value2) : prettyForm(value2);
      }
   }

   private static String prettyVariantWord(String text) {
      String value = text == null ? "" : text.trim();
      if (value.equalsIgnoreCase("hisuian") || value.equalsIgnoreCase("hisui")) {
         return "Hisuian";
      } else if (value.equalsIgnoreCase("alolan") || value.equalsIgnoreCase("alola")) {
         return "Alolan";
      } else if (value.equalsIgnoreCase("galarian") || value.equalsIgnoreCase("galar")) {
         return "Galarian";
      } else {
         return !value.equalsIgnoreCase("paldean") && !value.equalsIgnoreCase("paldea") ? prettyForm(value) : "Paldean";
      }
   }

   private static String friendlyAtomsLabel(Collection<String> texts) {
      return texts != null && !texts.isEmpty() ? texts.stream().map(DataIndex::prettyVariantWord).distinct().collect(Collectors.joining(" • ")) : "Form";
   }

   private static String prettyForm(String text) {
      if (text != null && !text.isBlank()) {
         String value = text.replace('_', ' ').replace('-', ' ');
         StringBuilder builder = new StringBuilder();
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

   /**
    * Builds an index from plain data roots (directories laid out as {@code <namespace>/<category>/...}), applied in
    * order so later roots override earlier ones, like datapacks do. Used by tests; does not touch Fabric or caches.
    */
   public static DataIndex fromDataRoots(List<Path> dataRoots, Predicate<String> isModLoaded) {
      DataIndex index = new DataIndex();
      index.isModLoaded = isModLoaded;
      LinkedHashMap<String, DataIndex.ResourceJson> resources = new LinkedHashMap<>();
      for (Path root : dataRoots) {
         scanDataRoot(root, resources, index.warnings, "test " + root.getFileName());
      }

      index.parseResources(resources);
      return index;
   }

   private static DataIndex load() {
      DataIndex index = new DataIndex();
      LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey = new LinkedHashMap<>();

      for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
         Optional<Path> optionalPath = mod.findPath("data");
         if (!optionalPath.isEmpty()) {
            scanDataRoot((Path)optionalPath.get(), resourceByKey, index.warnings, "mod " + mod.getMetadata().getId());
         }
      }

      Path gameDir = FabricLoader.getInstance().getGameDir();
      Set<Path> paths = new LinkedHashSet<>();
      int size = resourceByKey.size();
      int scanEnabledResourcePacks = scanEnabledResourcePacks(gameDir, resourceByKey, index.warnings, paths);
      int max = Math.max(0, resourceByKey.size() - size);
      index.warnings
         .add(
            scanEnabledResourcePacks > 0
               ? "Loaded active combined pack data from " + scanEnabledResourcePacks + " enabled resource pack(s) (" + max + " effective resource(s))."
               : "No enabled combined resource-pack data source was found; using mod/datapack data only."
         );
      scanConfiguredDatapackLocation(gameDir.resolve("datapacks"), resourceByKey, index.warnings, paths);
      scanConfiguredDatapackLocation(gameDir.resolve("global_packs").resolve("required_data"), resourceByKey, index.warnings, paths);
      scanConfiguredDatapackLocation(gameDir.resolve("global_packs").resolve("optional_data"), resourceByKey, index.warnings, paths);
      scanGlobalPacksConfig(gameDir, resourceByKey, index.warnings, paths);
      index.parseResources(resourceByKey);
      DataAuditSourceStore.save(index);
      return index;
   }

   private void parseResources(LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey) {
      DataIndex index = this;
      Map<String, DataIndex.SpawnPreset> spawnPresetByKey = new HashMap<>();

      for (Entry<String, DataIndex.ResourceJson> entry : resourceByKey.entrySet()) {
         DataIndex.ResourceJson value = entry.getValue();
         switch (value.category) {
            case "species":
               index.parseSpecies(value);
               break;
            case "spawn_detail_presets":
               index.parsePreset(entry.getKey(), value, spawnPresetByKey);
               break;
            case "spawn_rules":
               if (isEnabled(value.json) && index.modsSatisfied(value.json)) {
                  index.spawnRuleFileCount++;
               } else {
                  index.inactiveSpawnRuleFileCount++;
               }
         }
      }

      for (DataIndex.ResourceJson resource : resourceByKey.values()) {
         if (resource.category.equals("species_additions")) {
            index.parseSpeciesAddition(resource);
         }
      }

      for (DataIndex.ResourceJson resource : resourceByKey.values()) {
         if (resource.category.equals("spawn_pool_world")) {
            index.parseSpawnPool(resource, spawnPresetByKey);
         }
      }

      index.warnings.add("Loaded " + index.uniqueSpecies().size() + " Pokémon and " + index.spawns.size() + " world spawn entries.");
      if (index.spawnRuleFileCount > 0) {
         index.warnings.add(index.spawnRuleFileCount + " spawn-rule file(s) detected; arbitrary MoLang spawn-rule effects are still not evaluated.");
      }

      if (index.excludedSpawnRouteCount > 0) {
         index.warnings.add("Ignored " + index.excludedSpawnRouteCount + " inactive spawn route(s), including disabled pools and non-positive weights.");
      }
   }

   private static int scanEnabledResourcePacks(Path value, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, List<String> texts, Set<Path> paths) {
      Path path2 = value.resolve("resourcepacks");
      Path value2 = value.resolve("options.txt");
      if (!Files.isDirectory(path2)) {
         return 0;
      }

      if (!Files.isRegularFile(value2)) {
         texts.add("Could not find options.txt; local resource-pack data was not scanned to avoid using disabled/stale packs.");
         return 0;
      }

      String text = null;

      try {
         for (String text2 : Files.readAllLines(value2, StandardCharsets.UTF_8)) {
            if (text2.startsWith("resourcePacks:")) {
               text = text2.substring("resourcePacks:".length()).trim();
               break;
            }
         }
      } catch (IOException error) {
         texts.add("Could not read enabled resource packs from options.txt: " + error.getMessage());
         return 0;
      }

      if (text != null && !text.isBlank()) {
         Matcher matcher = Pattern.compile("\"([^\"]*)\"").matcher(text);
         List<String> texts2 = new ArrayList<>();

         while (matcher.find()) {
            String unescapeOptionsString = unescapeOptionsString(matcher.group(1));
            if (unescapeOptionsString != null && !unescapeOptionsString.isBlank()) {
               texts2.add(unescapeOptionsString);
            }
         }

         int number = 0;
         Set<String> texts3 = new LinkedHashSet<>();

         for (String text2 : texts2) {
            String text3 = null;
            if (text2.startsWith("file/")) {
               text3 = text2.substring("file/".length());
            } else if (text2.startsWith("file:")) {
               text3 = text2.substring("file:".length());
            }

            if (text3 != null && !text3.isBlank()) {
               Path normalize = path2.resolve(text3).normalize();
               Path normalize2 = path2.toAbsolutePath().normalize();

               Path path3;
               try {
                  path3 = normalize.toAbsolutePath().normalize();
               } catch (Exception error) {
                  path3 = normalize;
               }

               if (!path3.startsWith(normalize2)) {
                  texts.add("Ignored resource pack path outside resourcepacks/: " + text3);
               } else {
                  texts3.add(path3.getFileName().toString());
                  if (!Files.exists(path3)) {
                     texts.add("Enabled resource pack was not found on disk: " + text3);
                  } else {
                     int size = resourceByKey.size();
                     scanConfiguredDatapackLocation(path3, resourceByKey, texts, paths);
                     if (resourceByKey.size() != size || packContainsDataTree(path3)) {
                        number++;
                     }
                  }
               }
            }
         }

         int countDisabledCombinedPacks = countDisabledCombinedPacks(path2, texts3);
         if (countDisabledCombinedPacks > 0) {
            texts.add("Ignored " + countDisabledCombinedPacks + " disabled resource pack(s) containing data/ so they cannot override active spawn routes.");
         }

         return number;
      } else {
         return 0;
      }
   }

   private static String unescapeOptionsString(String text) {
      if (text == null) {
         return null;
      }

      StringBuilder builder = new StringBuilder(text.length());
      boolean flag = false;

      for (int i = 0; i < text.length(); i++) {
         char character = text.charAt(i);
         if (flag) {
            builder.append(switch (character) {
               case '"' -> '"';
               case '\\' -> '\\';
               case 'n' -> '\n';
               case 'r' -> '\r';
               case 't' -> '\t';
               default -> character;
            });
            flag = false;
         } else if (character == '\\') {
            flag = true;
         } else {
            builder.append(character);
         }
      }

      if (flag) {
         builder.append('\\');
      }

      return builder.toString();
   }

   private static boolean packContainsDataTree(Path value) {
      try {
         if (Files.isDirectory(value)) {
            return Files.isDirectory(value.resolve("data"));
         }

         if (!value.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            return false;
         }

         try (FileSystem newFileSystem = FileSystems.newFileSystem(value)) {
            if (Files.isDirectory(newFileSystem.getPath("/data"))) {
               boolean flag2 = true;
               return true;
            }

            Stream<Path> walk = Files.walk(newFileSystem.getPath("/"), 3);

            boolean flag;
            try {
               flag = walk.filter(item -> Files.isRegularFile(item))
                  .filter(item -> item.getFileName().toString().equals("pack.mcmeta"))
                  .anyMatch(item -> Files.isDirectory(item.getParent().resolve("data")));
               if (walk == null) {
                  return flag;
               }
            } catch (Throwable error) {
               Throwable error2 = error;
               if (walk == null) {
                  throw error;
               }

               try {
                  walk.close();
                  throw error2;
               } catch (Throwable value2) {
                  error.addSuppressed(value2);
                  throw error;
               }
            }

            walk.close();
            return flag;
         }
      } catch (Exception error) {
         return false;
      }
   }

   private static int countDisabledCombinedPacks(Path value, Set<String> texts) {
      int number = 0;

      try (Stream<Path> paths = Files.list(value)) {
         for (Path path2 : paths.toList()) {
            if (!texts.contains(path2.getFileName().toString()) && packContainsDataTree(path2)) {
               number++;
            }
         }
      } catch (IOException error) {
      }

      return number;
   }

   private static void scanConfiguredDatapackLocation(Path value, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, List<String> texts, Set<Path> paths) {
      if (value != null) {
         Path path2;
         try {
            path2 = value.toAbsolutePath().normalize();
         } catch (Exception error) {
            path2 = value.normalize();
         }

         if (paths.add(path2) && Files.exists(path2)) {
            if (Files.isRegularFile(path2)) {
               if (path2.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                  scanDatapackZip(path2, resourceByKey, texts);
               }
            } else {
               Path value2 = path2.resolve("data");
               if (Files.isDirectory(value2) && Files.isRegularFile(path2.resolve("pack.mcmeta"))) {
                  scanDataRoot(value2, resourceByKey, texts, "datapack " + path2.getFileName());
               } else {
                  scanInstanceDatapacks(path2, resourceByKey, texts);
               }
            }
         }
      }
   }

   private static void scanGlobalPacksConfig(Path value, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, List<String> texts, Set<Path> paths) {
      Path path2 = value.resolve("config").resolve("global_packs.toml");
      if (Files.isRegularFile(path2)) {
         try {
            List<String> allLines = Files.readAllLines(path2, StandardCharsets.UTF_8);
            boolean flag = false;
            StringBuilder builder = new StringBuilder();

            for (String text : allLines) {
               String trimmed = text.replaceFirst("#.*$", "").trim();
               if (!trimmed.isBlank()) {
                  if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                     flag = trimmed.equalsIgnoreCase("[datapacks]");
                     builder.setLength(0);
                  } else if (flag) {
                     if (builder.length() > 0) {
                        builder.append(' ');
                     }

                     builder.append(trimmed);
                     if (builder.indexOf("[") < 0 || builder.indexOf("]") >= 0) {
                        String text2 = builder.toString();
                        builder.setLength(0);
                        int index = text2.indexOf(61);
                        String value2;
                        if (index >= 0 && ((value2 = text2.substring(0, index).trim().toLowerCase(Locale.ROOT)).equals("required") || value2.equals("optional"))) {
                           String part = text2.substring(index + 1);
                           Matcher matcher = Pattern.compile("[\\\"']([^\\\"']+)[\\\"']").matcher(part);

                           while (matcher.find()) {
                              String trimmed2 = matcher.group(1).trim();
                              if (!trimmed2.isBlank()) {
                                 Path path3 = Paths.get(trimmed2);
                                 if (!path3.isAbsolute()) {
                                    path3 = value.resolve(path3);
                                 }

                                 scanConfiguredDatapackLocation(path3, resourceByKey, texts, paths);
                              }
                           }
                        }
                     }
                  }
               }
            }
         } catch (Exception error) {
            texts.add("Could not read Global Packs datapack paths: " + error.getMessage());
         }
      }
   }

   private static void scanDatapackZip(Path value, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, List<String> texts) {
      try (FileSystem newFileSystem = FileSystems.newFileSystem(value)) {
         Set<Path> paths = new LinkedHashSet<>();
         Path path2 = newFileSystem.getPath("/data");
         if (Files.isDirectory(path2)) {
            paths.add(path2);
         }

         if (paths.isEmpty()) {
            try (Stream<Path> walk = Files.walk(newFileSystem.getPath("/"), 3)) {
               for (Path value2 : walk.filter(item -> Files.isRegularFile(item)).filter(item -> item.getFileName().toString().equals("pack.mcmeta")).toList()) {
                  Path path3 = value2.getParent().resolve("data");
                  if (Files.isDirectory(path3)) {
                     paths.add(path3);
                  }
               }
            }
         }

         for (Path value2 : paths) {
            scanDataRoot(value2, resourceByKey, texts, "pack " + value.getFileName());
         }
      } catch (Exception error) {
         texts.add("Could not scan pack " + value.getFileName() + ": " + error.getMessage());
      }
   }

   private static void scanInstanceDatapacks(Path value, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, List<String> texts) {
      if (Files.isDirectory(value)) {
         try {
            Stream<Path> walk = Files.walk(value, 4);

            try {
               for (Path path2 : walk.filter(item -> Files.isRegularFile(item))
                  .filter(item -> item.getFileName().toString().equals("pack.mcmeta"))
                  .map(Path::getParent)
                  .distinct()
                  .toList()) {
                  Path value2 = path2.resolve("data");
                  if (Files.isDirectory(value2)) {
                     scanDataRoot(value2, resourceByKey, texts, "datapack " + path2.getFileName());
                  }
               }
            } finally {
               if (walk != null) {
                  walk.close();
               }
            }
         } catch (IOException error) {
            texts.add("Could not discover folder datapacks: " + error.getMessage());
         }

         try {
            Stream<Path> walk = Files.walk(value, 3);

            try {
               for (Path path2 : walk.filter(item -> Files.isRegularFile(item))
                  .filter(item -> item.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                  .toList()) {
                  scanDatapackZip(path2, resourceByKey, texts);
               }
            } finally {
               if (walk != null) {
                  walk.close();
               }
            }
         } catch (IOException error) {
            texts.add("Could not discover ZIP datapacks: " + error.getMessage());
         }
      }
   }

   private static void scanDataRoot(Path value, LinkedHashMap<String, DataIndex.ResourceJson> resourceByKey, List<String> texts, String text) {
      try (Stream<Path> walk = Files.walk(value)) {
         for (Path path2 : walk.filter(item -> Files.isRegularFile(item)).filter(item -> item.getFileName().toString().endsWith(".json")).toList()) {
            Path relativePath = value.relativize(path2);
            if (relativePath.getNameCount() >= 3) {
               String text2 = relativePath.getName(0).toString();
               String value2 = relativePath.getName(1).toString();
               if (isInterestingCategory(value2)) {
                  String text3 = text2 + ":" + relativePath.subpath(1, relativePath.getNameCount()).toString().replace('\\', '/');

                  try {
                     BufferedReader newBufferedReader = Files.newBufferedReader(path2, StandardCharsets.UTF_8);

                     try {
                        JsonElement element = JsonParser.parseReader(newBufferedReader);
                        if (element.isJsonObject()) {
                           DataIndex.ResourceJson resource = new DataIndex.ResourceJson(text2, value2, path2, element.getAsJsonObject(), text);
                           DataIndex.ResourceJson resource2 = resourceByKey.put(text3, resource);
                           if (resource2 != null && !resource2.source.equals(resource.source)) {
                              texts.add("Resource override " + text3 + ": " + resource2.source + " -> " + resource.source);
                           }
                        }
                     } finally {
                        if (newBufferedReader != null) {
                           newBufferedReader.close();
                        }
                        continue;
                     }
                  } catch (Exception error) {
                     texts.add("Could not parse " + text3 + " from " + text + ": " + error.getMessage());
                  }
               }
            }
         }
      } catch (IOException error) {
         texts.add("Could not scan " + text + ": " + error.getMessage());
      }
   }

   private static boolean isInterestingCategory(String text) {
      return text.equals("species")
         || text.equals("species_additions")
         || text.equals("spawn_pool_world")
         || text.equals("spawn_detail_presets")
         || text.equals("spawn_rules");
   }

   private void parseSpecies(DataIndex.ResourceJson resource) {
      JsonObject value = resource.json;
      String text = getString(value, "name", null);
      String text2 = resource.path.getFileName().toString().replaceFirst("\\.json$", "");
      String value2 = text2.replaceFirst("^\\d+[_-]*", "");
      String text3 = text != null ? SpeciesInfo.normalize(text) : SpeciesInfo.normalize(value2);
      if (!text3.isBlank()) {
         SpeciesInfo species2 = this.species.computeIfAbsent(text3, item -> new SpeciesInfo(item, text != null ? text : value2));
         species2.addSource(resource.source);
         species2.setDisplayName(text);
         species2.setResourceId(resource.namespace + ":" + value2.toLowerCase(Locale.ROOT));
         if (value.has("nationalPokedexNumber")) {
            try {
               species2.setNationalPokedexNumber(value.get("nationalPokedexNumber").getAsInt());
            } catch (Exception error) {
            }
         }

         if (value.has("primaryType")) {
            species2.setPrimaryType(getString(value, "primaryType", null));
         }

         if (value.has("secondaryType")) {
            species2.setSecondaryType(getString(value, "secondaryType", null));
         }

         if (value.has("eggGroups")) {
            species2.setEggGroups(stringList(value.get("eggGroups")));
         }

         if (value.has("evYield")) {
            species2.setEvYield(intMap(value.get("evYield")));
         }

         if (value.has("aspects")) {
            species2.setBaseAspects(stringList(value.get("aspects")));
         }

         parseFormsInto(species2, value.get("forms"));
         String normalize = SpeciesInfo.normalize(value2);
         if (!normalize.isBlank() && !normalize.equals(text3)) {
            this.species.putIfAbsent(normalize, species2);
         }
      }
   }

   private void parseSpeciesAddition(DataIndex.ResourceJson resource) {
      JsonObject value = resource.json;
      String text = getString(value, "target", null);
      if (text != null) {
         SpeciesInfo species2 = this.findSpecies(text);
         if (species2 != null) {
            species2.addSource(resource.source);
            if (value.has("nationalPokedexNumber")) {
               try {
                  species2.setNationalPokedexNumber(value.get("nationalPokedexNumber").getAsInt());
               } catch (Exception error) {
               }
            }

            if (value.has("primaryType")) {
               species2.setPrimaryType(getString(value, "primaryType", null));
            }

            if (value.has("secondaryType")) {
               species2.setSecondaryType(getString(value, "secondaryType", null));
            }

            if (value.has("eggGroups")) {
               species2.setEggGroups(stringList(value.get("eggGroups")));
            }

            if (value.has("evYield")) {
               species2.setEvYield(intMap(value.get("evYield")));
            }

            if (value.has("aspects")) {
               species2.setBaseAspects(stringList(value.get("aspects")));
            }

            parseFormsInto(species2, value.get("forms"));
         }
      }
   }

   private static void parseFormsInto(SpeciesInfo value, JsonElement element) {
      if (element != null && element.isJsonArray()) {
         for (JsonElement element2 : element.getAsJsonArray()) {
            if (element2.isJsonObject()) {
               JsonObject json2 = element2.getAsJsonObject();
               value.addForm(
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

   private void parsePreset(String text, DataIndex.ResourceJson resource, Map<String, DataIndex.SpawnPreset> spawnPresetByKey) {
      JsonObject value = resource.json;
      String part = text.substring(text.indexOf(58) + 1);
      part = part.substring("spawn_detail_presets/".length()).replaceFirst("\\.json$", "");
      String text2 = resource.namespace + ":" + part;
      DataIndex.SpawnPreset spawnPreset = new DataIndex.SpawnPreset(
         getString(value, "context", null), conditionList(value, "condition", "conditions"), conditionList(value, "anticondition", "antiConditions")
      );
      spawnPresetByKey.put(text2, spawnPreset);
      if (resource.namespace.equals("cobblemon")) {
         spawnPresetByKey.putIfAbsent(part, spawnPreset);
      }
   }

   private void parseSpawnPool(DataIndex.ResourceJson resource, Map<String, DataIndex.SpawnPreset> spawnPresetByKey) {
      JsonObject value = resource.json;
      if (isEnabled(value) && this.modsSatisfied(value)) {
         JsonElement element = value.get("spawns");
         if (element != null && element.isJsonArray()) {
            for (JsonElement element2 : element.getAsJsonArray()) {
               String text;
               JsonObject json2;
               if (element2.isJsonObject()
                  && "pokemon".equalsIgnoreCase(getString(json2 = element2.getAsJsonObject(), "type", "pokemon"))
                  && (text = getString(json2, "pokemon", null)) != null
                  && !text.isBlank()) {
                  String text2 = text.trim().split("\\s+", 2)[0];
                  String normalize = SpeciesInfo.normalize(text2);
                  String value2 = getString(json2, "bucket", "common");
                  double amount = getDouble(json2, "weight", 1.0);
                  String text3 = getString(json2, "id", resource.path.getFileName().toString());
                  if (Double.isFinite(amount) && !(amount <= 0.0)) {
                     String value3 = getString(json2, "spawnablePositionType", getString(json2, "context", null));
                     ArrayList arrayList = new ArrayList();
                     ArrayList arrayList2 = new ArrayList();

                     for (String text4 : stringList(json2.get("presets"))) {
                        String value4 = text4.contains(":") ? text4 : "cobblemon:" + text4;
                        DataIndex.SpawnPreset spawnPreset = (DataIndex.SpawnPreset)spawnPresetByKey.getOrDefault(value4, (DataIndex.SpawnPreset)spawnPresetByKey.get(text4));
                        if (spawnPreset != null) {
                           if ((value3 == null || value3.isBlank()) && spawnPreset.context != null) {
                              value3 = spawnPreset.context;
                           }

                           arrayList.addAll(spawnPreset.conditions);
                           arrayList2.addAll(spawnPreset.antiConditions);
                        }
                     }

                     arrayList.addAll(conditionList(json2, "condition", "conditions"));
                     arrayList2.addAll(conditionList(json2, "anticondition", "antiConditions"));
                     arrayList.addAll(directConditions(json2));
                     List weightMultipliers = parseWeightMultipliers(json2);
                     this.spawns.add(new SpawnEntry(text3, text, normalize, value3, value2, amount, arrayList, arrayList2, weightMultipliers, resource.resourceName()));
                  } else {
                     this.excludedSpawnRouteCount++;
                     this.recordExcludedRoute(
                        "pokemon=" + normalize + " id=" + text3 + " reason=non-positive-weight weight=" + amount + " source=" + resource.resourceName()
                     );
                  }
               }
            }
         }
      } else {
         JsonElement element = value.get("spawns");
         int number = element != null && element.isJsonArray() ? element.getAsJsonArray().size() : 0;
         this.excludedSpawnRouteCount += number;
         this.recordExcludedRoute("pool=" + resource.resourceName() + " reason=disabled-or-mod-requirements routes=" + number);
      }
   }

   private void recordExcludedRoute(String text) {
      if (text != null && !text.isBlank() && this.excludedSpawnRoutes.size() < 1024) {
         this.excludedSpawnRoutes.add(text);
      }
   }

   private boolean modsSatisfied(JsonObject value) {
      for (String text : stringList(value.get("neededInstalledMods"))) {
         if (!this.isModLoaded.test(text)) {
            return false;
         }
      }

      for (String text : stringList(value.get("neededUninstalledMods"))) {
         if (this.isModLoaded.test(text)) {
            return false;
         }
      }

      return true;
   }

   static boolean isEnabled(JsonObject value) {
      if (value != null && value.has("enabled")) {
         return getBoolean(value, "enabled", true);
      } else {
         return value == null || !value.has("enable") || getBoolean(value, "enable", true);
      }
   }

   static List<SpawnEntry.WeightMultiplier> parseWeightMultipliers(JsonObject value) {
      if (value == null) {
         return List.of();
      }

      ArrayList<SpawnEntry.WeightMultiplier> multipliers = new ArrayList<>();
      appendWeightMultipliers(value.get("weightMultiplier"), multipliers);
      appendWeightMultipliers(value.get("weightMultipliers"), multipliers);
      return List.copyOf(multipliers);
   }

   private static void appendWeightMultipliers(JsonElement element, List<SpawnEntry.WeightMultiplier> multipliers) {
      if (element != null && !element.isJsonNull()) {
         if (element.isJsonArray()) {
            for (JsonElement value : element.getAsJsonArray()) {
               parseOneMultiplier(value, multipliers);
            }
         } else {
            parseOneMultiplier(element, multipliers);
         }

      }
   }

   private static void parseOneMultiplier(JsonElement element, List<SpawnEntry.WeightMultiplier> multipliers) {
      if (element.isJsonObject()) {
         JsonObject value = element.getAsJsonObject();
         ArrayList<SpawnCondition> conditions2 = new ArrayList<>(conditionList(value, "condition", "conditions"));
         conditions2.addAll(directConditions(value));
         multipliers.add(
            new SpawnEntry.WeightMultiplier(getDouble(value, "multiplier", 1.0), conditions2, conditionList(value, "anticondition", "antiConditions"))
         );
      }
   }

   static List<SpawnCondition> directConditions(JsonObject value) {
      if (value == null) {
         return List.of();
      }

      JsonObject json2 = new JsonObject();
      for (String text : value.keySet()) {
         if (SpawnCondition.isKnownKey(text)) {
            json2.add(text, value.get(text));
         }
      }

      return json2.isEmpty() ? List.of() : conditionList(json2);
   }

   private static List<SpawnCondition> conditionList(JsonObject value, String text, String text2) {
      if (value == null) {
         return List.of();
      }

      ArrayList<SpawnCondition> conditions2 = new ArrayList<>();
      conditions2.addAll(conditionList(value.get(text)));
      conditions2.addAll(conditionList(value.get(text2)));
      return List.copyOf(conditions2);
   }

   private static List<SpawnCondition> conditionList(JsonElement element) {
      if (element != null && !element.isJsonNull()) {
         ArrayList arrayList = new ArrayList();
         if (element.isJsonArray()) {
            for (JsonElement value : element.getAsJsonArray()) {
               if (value.isJsonObject()) {
                  arrayList.add(SpawnCondition.from(value.getAsJsonObject()));
               }
            }
         } else if (element.isJsonObject()) {
            arrayList.add(SpawnCondition.from(element.getAsJsonObject()));
         }

         arrayList.removeIf(Objects::isNull);
         return List.copyOf(arrayList);
      } else {
         return List.of();
      }
   }

   private static List<String> stringList(JsonElement element) {
      if (element != null && !element.isJsonNull()) {
         ArrayList arrayList = new ArrayList();
         if (!element.isJsonArray()) {
            if (element.isJsonPrimitive()) {
               try {
                  arrayList.add(element.getAsString());
               } catch (Exception error) {
               }
            }
         } else {
            for (JsonElement value : element.getAsJsonArray()) {
               if (value.isJsonPrimitive()) {
                  try {
                     arrayList.add(value.getAsString());
                  } catch (Exception error) {
                  }
               }
            }
         }

         return arrayList;
      } else {
         return List.of();
      }
   }

   private static Map<String, Integer> intMap(JsonElement element) {
      if (element != null && element.isJsonObject()) {
         LinkedHashMap map = new LinkedHashMap();

         for (Entry entry : element.getAsJsonObject().entrySet()) {
            try {
               map.put((String)entry.getKey(), ((JsonElement)entry.getValue()).getAsInt());
            } catch (Exception error) {
            }
         }

         return map;
      } else {
         return Map.of();
      }
   }

   private static String getString(JsonObject value, String text, String text2) {
      if (value != null && value.has(text) && !value.get(text).isJsonNull()) {
         try {
            return value.get(text).getAsString();
         } catch (Exception error) {
            return text2;
         }
      } else {
         return text2;
      }
   }

   private static boolean getBoolean(JsonObject value, String text, boolean flag) {
      if (value != null && value.has(text) && !value.get(text).isJsonNull()) {
         try {
            return value.get(text).getAsBoolean();
         } catch (Exception error) {
            return flag;
         }
      } else {
         return flag;
      }
   }

   private static double getDouble(JsonObject value, String text, double amount) {
      if (value != null && value.has(text) && !value.get(text).isJsonNull()) {
         try {
            return value.get(text).getAsDouble();
         } catch (Exception error) {
            return amount;
         }
      } else {
         return amount;
      }
   }

   public record FormSpawnOption(String key, String label) {
      public String label() {
         if (this.label != null && this.key != null && "Meteor".equalsIgnoreCase(this.label)) {
            String lower = this.key.toLowerCase(Locale.ROOT);
            if (!lower.contains("core")) {
               return this.label;
            }

            for (String text : List.of("red", "orange", "yellow", "green", "blue", "indigo", "violet")) {
               if (lower.contains(text)) {
                  return Character.toUpperCase(text.charAt(0)) + text.substring(1) + " Core";
               }
            }

            return "Core";
         } else {
            return this.label;
         }
      }
   }

   private record ResourceJson(String namespace, String category, Path path, JsonObject json, String source) {
      private String resourceName() {
         return this.source + " :: " + this.namespace + ":" + this.category + "/" + this.path.getFileName();
      }
   }

   private record SpawnPreset(String context, List<SpawnCondition> conditions, List<SpawnCondition> antiConditions) {
   }

   private record SpawnVariant(String key, String label) {
   }
}
