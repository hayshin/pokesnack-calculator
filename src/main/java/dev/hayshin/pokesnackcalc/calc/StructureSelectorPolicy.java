package dev.hayshin.pokesnackcalc.calc;

import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList.Named;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.structure.StructureSet;
import net.minecraft.structure.StructureSet.WeightedEntry;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.gen.structure.Structure;

public final class StructureSelectorPolicy {
   private static final Object LOCK = new Object();
   private static volatile StructureSelectorPolicy.RuntimeState runtimeState = StructureSelectorPolicy.RuntimeState.disconnected();
   private static volatile String lastAuditKey = "";
   private static volatile long nextFallbackRefreshNanos;

   private StructureSelectorPolicy() {
   }

   public static boolean isUsable(String text) {
      return isUsable(text, currentState());
   }

   static boolean isUsable(String text, boolean flag) {
      return fallbackIsUsable(normalize(text), flag);
   }

   public static boolean routeIsAvailable(SpawnEntry entry) {
      return entry != null && (!entry.hasStructureConstraint() || routeIsUsable(entry));
   }

   public static boolean routeIsUsable(SpawnEntry entry) {
      return routeIsUsable(entry, currentState());
   }

   public static boolean routesMayOverlap(SpawnEntry entry, SpawnEntry value) {
      if (entry != null && value != null && entry.hasStructureConstraint() && value.hasStructureConstraint()) {
         List<String> rawSelectors = rawSelectors(entry);
         List<String> texts = rawSelectors(value);
         if (!rawSelectors.isEmpty() && !texts.isEmpty()) {
            for (String text : rawSelectors) {
               for (String text2 : texts) {
                  if (selectorsMayOverlap(text, text2)) {
                     return true;
                  }
               }
            }

            return false;
         } else {
            return true;
         }
      } else {
         return true;
      }
   }

   private static boolean routeIsUsable(SpawnEntry entry, StructureSelectorPolicy.RuntimeState state) {
      if (entry != null && entry.hasStructureConstraint()) {
         for (SpawnCondition condition : entry.conditions) {
            if (!condition.structures.isEmpty() && condition.structures.stream().noneMatch(text -> isUsable(text, state))) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   public static List<String> displaySelectors(Collection<SpawnEntry> entries) {
      LinkedHashSet linkedHashSet = new LinkedHashSet();
      if (entries == null) {
         return List.of();
      }

      StructureSelectorPolicy.RuntimeState state = currentState();

      for (SpawnEntry entry : entries) {
         if (entry != null) {
            for (SpawnCondition condition : entry.conditions) {
               for (String text : condition.structures) {
                  if (isUsable(text, state)) {
                     linkedHashSet.add(displaySelector(text));
                  }
               }
            }
         }
      }

      return List.copyOf(linkedHashSet);
   }

   public static String displaySummary(List<String> texts) {
      if (texts != null && !texts.isEmpty()) {
         List list = texts.stream().map(StructureSelectorPolicy::displayName).distinct().toList();
         return String.join(", ", list);
      } else {
         return "";
      }
   }

   public static void logAudit(DataIndex index) {
      if (index != null) {
         StructureSelectorPolicy.RuntimeState state = currentState();
         String text = System.identityHashCode(index) + ":" + state.identity() + ":" + state.source() + ":" + state.registeredIds().hashCode();
         if (!text.equals(lastAuditKey)) {
            lastAuditKey = text;
            LinkedHashSet linkedHashSet = new LinkedHashSet();
            LinkedHashSet value = new LinkedHashSet();
            LinkedHashSet linkedHashSet2 = new LinkedHashSet();
            ArrayList arrayList = new ArrayList();
            int number = 0;

            for (SpawnEntry entry : index.spawns()) {
               if (entry.hasStructureConstraint()) {
                  number++;

                  for (SpawnCondition condition : entry.conditions) {
                     for (String text2 : condition.structures) {
                        String normalize = normalize(text2);
                        linkedHashSet.add(normalize);
                        (isUsable(normalize, state) ? value : linkedHashSet2).add(normalize);
                     }
                  }

                  if (!routeIsUsable(entry, state)) {
                     arrayList.add(entry.id);
                  }
               }
            }

            SessionDiagnostics.event(
               "structure-registry",
               "connection="
                  + state.identity()
                  + " source="
                  + state.source()
                  + " definitions="
                  + state.registeredIds().size()
                  + " placed="
                  + state.placedIds().size()
                  + " structureSets="
                  + state.structureSetCount()
            );
            SessionDiagnostics.event(
               "structure-coverage",
               "selectors="
                  + linkedHashSet.size()
                  + " structureRoutes="
                  + number
                  + " resolvedSelectors="
                  + value.size()
                  + " unavailableSelectors="
                  + linkedHashSet2.size()
                  + " disabledRoutes="
                  + arrayList.size()
            );
            SessionDiagnostics.event("structure-resolved", "ids=" + String.join(",", value));
            SessionDiagnostics.event("structure-unavailable", "ids=" + String.join(",", linkedHashSet2));
            SessionDiagnostics.event("structure-disabled-routes", "ids=" + String.join(",", arrayList));
         }
      }
   }

   private static boolean isUsable(String text, StructureSelectorPolicy.RuntimeState state) {
      String normalize = normalize(text);
      if (normalize.isBlank()) {
         return false;
      }

      if (!state.connected()) {
         return fallbackIsUsable(normalize, aetherLoaded());
      }

      Set<String> texts = state.placementAware() ? state.placedIds() : state.registeredIds();
      if (!normalize.startsWith("#")) {
         return texts.contains(normalize);
      }

      if (state.structureRegistry() == null) {
         return tagMatchesCandidates(normalize, texts);
      }

      try {
         Identifier id = Identifier.of(normalize.substring(1));
         TagKey tagKey = TagKey.of(RegistryKeys.STRUCTURE, id);
         Optional<Named<Structure>> entryList = state.structureRegistry().getEntryList(tagKey);
         if (entryList.isEmpty()) {
            return false;
         }

         for (RegistryEntry<Structure> registryEntry : entryList.get()) {
            Identifier value = state.structureRegistry().getId(registryEntry.value());
            if (value != null && texts.contains(value.toString())) {
               return true;
            }
         }
      } catch (Throwable error) {
      }

      return false;
   }

   static boolean tagMatchesCandidates(String text, Set<String> texts) {
      String normalize = normalize(text);
      if (normalize.startsWith("#") && texts != null && !texts.isEmpty()) {
         String part = normalize.substring(1);
         int index = part.indexOf(58);
         String value = index >= 0 ? part.substring(0, index) : "minecraft";
         String text2 = index >= 0 ? part.substring(index + 1) : part;
         if (text2.endsWith("s") && text2.length() > 1) {
            text2 = text2.substring(0, text2.length() - 1);
         }

         String value2 = text2;

         for (String text3 : texts) {
            String normalize2 = normalize(text3);
            int number = normalize2.indexOf(58);
            if (number >= 0 && normalize2.substring(0, number).equals(value)) {
               String part2 = normalize2.substring(number + 1);
               if (part2.equals(value2) || part2.startsWith(value2 + "_") || part2.startsWith(value2 + "/") || part2.contains(value2)) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   static boolean selectorsMayOverlap(String text, String value) {
      String normalize = normalize(text);
      String normalize2 = normalize(value);
      if (!normalize.isBlank() && !normalize2.isBlank() && !normalize.equals(normalize2)) {
         if (normalize.contains("village") && normalize2.contains("village")) {
            return true;
         }

         if (normalize.startsWith("#") && !normalize2.startsWith("#") && tagMatchesCandidates(normalize, Set.of(normalize2))) {
            return true;
         }

         if (normalize2.startsWith("#") && !normalize.startsWith("#") && tagMatchesCandidates(normalize2, Set.of(normalize))) {
            return true;
         }

         String selectorPath = selectorPath(normalize);
         String selectorPath2 = selectorPath(normalize2);

         for (String text2 : selectorPath.split("[/_-]+")) {
            if (text2.length() >= 4 && selectorPath2.contains(text2)) {
               return true;
            }
         }

         return false;
      } else {
         return true;
      }
   }

   private static List<String> rawSelectors(SpawnEntry entry) {
      LinkedHashSet linkedHashSet = new LinkedHashSet();

      for (SpawnCondition condition : entry.conditions) {
         for (String text : condition.structures) {
            String normalize = normalize(text);
            if (!normalize.isBlank()) {
               linkedHashSet.add(normalize);
            }
         }
      }

      return List.copyOf(linkedHashSet);
   }

   private static String selectorPath(String text) {
      String value = text.startsWith("#") ? text.substring(1) : text;
      int index = value.indexOf(58);
      return index >= 0 ? value.substring(index + 1) : value;
   }

   private static boolean fallbackIsUsable(String text, boolean flag) {
      if (text.isBlank() || text.equals("minecraft:desert_well") || text.equals("minecraft:woodland_mansion")) {
         return false;
      } else {
         return !text.startsWith("#aether:") && !text.startsWith("aether:") ? true : flag;
      }
   }

   private static StructureSelectorPolicy.RuntimeState currentState() {
      MinecraftClient client;
      try {
         client = MinecraftClient.getInstance();
      } catch (Throwable error) {
         return StructureSelectorPolicy.RuntimeState.disconnected();
      }

      if (client != null && client.world != null) {
         String text = "world-" + Integer.toHexString(System.identityHashCode(client.world));
         StructureSelectorPolicy.RuntimeState state = runtimeState;
         long startNanos = System.nanoTime();
         if (!text.equals(state.identity()) || !state.connected() && startNanos >= nextFallbackRefreshNanos) {
            synchronized (LOCK) {
               state = runtimeState;
               startNanos = System.nanoTime();
               if (!text.equals(state.identity()) || !state.connected() && startNanos >= nextFallbackRefreshNanos) {
                  runtimeState = readRuntimeState(client, text);
                  nextFallbackRefreshNanos = runtimeState.connected() ? 0L : startNanos + 5000000000L;
                  lastAuditKey = "";
                  return runtimeState;
               } else {
                  return state;
               }
            }
         } else {
            return state;
         }
      } else {
         if (runtimeState.connected()) {
            synchronized (LOCK) {
               runtimeState = StructureSelectorPolicy.RuntimeState.disconnected();
               lastAuditKey = "";
            }
         }

         return runtimeState;
      }
   }

   private static StructureSelectorPolicy.RuntimeState readRuntimeState(MinecraftClient client, String text) {
      try {
         Registry<Structure> registry = client.world.getRegistryManager().get(RegistryKeys.STRUCTURE);
         Registry<StructureSet> value = client.world.getRegistryManager().get(RegistryKeys.STRUCTURE_SET);
         LinkedHashSet<String> texts = new LinkedHashSet<>();
         registry.getIds().stream().map(Object::toString).sorted().forEach(texts::add);
         LinkedHashSet<String> texts2 = new LinkedHashSet<>();
         int number = 0;

         for (StructureSet structureSet : value) {
            number++;

            for (WeightedEntry weightedEntry : structureSet.structures()) {
               Identifier id = registry.getId(weightedEntry.structure().value());
               if (id != null) {
                  texts2.add(id.toString());
               }
            }
         }

         return new StructureSelectorPolicy.RuntimeState(
            text, true, number > 0 ? "synced-registry+placements" : "synced-registry", registry, Set.copyOf(texts), Set.copyOf(texts2), number
         );
      } catch (Throwable error) {
         StructureSelectorPolicy.RuntimeState explorerCompassState = readExplorerCompassState(text);
         if (explorerCompassState != null) {
            SessionDiagnostics.event(
               "structure-registry-provider", "clientRegistry=unavailable provider=explorers-compass reason=" + error.getClass().getSimpleName()
            );
            return explorerCompassState;
         } else {
            SessionDiagnostics.event("structure-registry-provider", "clientRegistry=unavailable provider=fallback reason=" + error.getClass().getSimpleName());
            return new StructureSelectorPolicy.RuntimeState(text, false, "fallback", null, Set.of(), Set.of(), 0);
         }
      }
   }

   private static StructureSelectorPolicy.RuntimeState readExplorerCompassState(String text) {
      try {
         if (!FabricLoader.getInstance().isModLoaded("explorerscompass")) {
            return null;
         } else {
            Class type = Class.forName("com.chaosthedude.explorerscompass.ExplorersCompass", false, StructureSelectorPolicy.class.getClassLoader());
            Field field = type.getField("synced");
            if (!field.getBoolean(null)) {
               return null;
            } else {
               Field value = type.getField("allowedStructureIDs");
               if (value.get(null) instanceof Collection<?> values) {
                  LinkedHashSet<String> texts = new LinkedHashSet<>();
                  values.stream().map(Object::toString).map(StructureSelectorPolicy::normalize).sorted().forEach(texts::add);
                  Set<String> texts2 = Set.copyOf(texts);
                  return new StructureSelectorPolicy.RuntimeState(text, true, "explorers-compass-sync", null, texts2, texts2, 0);
               } else {
                  return null;
               }
            }
         }
      } catch (Throwable error) {
         return null;
      }
   }

   private static String displaySelector(String text) {
      String normalize = normalize(text);
      return normalize.contains("village") ? "#minecraft:village" : normalize;
   }

   private static String displayName(String text) {
      String normalize = normalize(text);
      if (normalize.contains("village")) {
         return "Village";
      }

      String value = normalize.startsWith("#") ? normalize.substring(1) : normalize;

      try {
         Identifier id = Identifier.of(value);
         String translationKey = Util.createTranslationKey("structure", id);
         if (I18n.hasTranslation(translationKey)) {
            return I18n.translate(translationKey);
         }
      } catch (Throwable error) {
      }

      int index = value.indexOf(58);
      String text2 = index >= 0 ? value.substring(index + 1) : value;
      int number = text2.lastIndexOf(47);
      if (number >= 0) {
         text2 = text2.substring(number + 1);
      }

      StringBuilder builder = new StringBuilder();
      boolean flag = true;

      for (char character : text2.toCharArray()) {
         if (character == '_' || character == '-') {
            character = ' ';
         }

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

      return builder.isEmpty() ? "Required structure" : builder.toString();
   }

   private static String normalize(String text) {
      String value = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
      if (value.isBlank()) {
         return "";
      }

      boolean startsWithPrefix = value.startsWith("#");
      String text2 = startsWithPrefix ? value.substring(1) : value;
      if (!text2.contains(":")) {
         text2 = "minecraft:" + text2;
      }

      return startsWithPrefix ? "#" + text2 : text2;
   }

   private static boolean aetherLoaded() {
      try {
         return FabricLoader.getInstance().isModLoaded("aether");
      } catch (Throwable error) {
         return false;
      }
   }

   private record RuntimeState(
      String identity,
      boolean connected,
      String source,
      Registry<Structure> structureRegistry,
      Set<String> registeredIds,
      Set<String> placedIds,
      int structureSetCount
   ) {
      private RuntimeState {
         registeredIds = registeredIds == null ? Set.of() : Set.copyOf(registeredIds);
         placedIds = placedIds == null ? Set.of() : Set.copyOf(placedIds);
      }

      private boolean placementAware() {
         return this.structureSetCount > 0;
      }

      private static StructureSelectorPolicy.RuntimeState disconnected() {
         return new StructureSelectorPolicy.RuntimeState("disconnected", false, "fallback", null, Set.of(), Set.of(), 0);
      }
   }
}
