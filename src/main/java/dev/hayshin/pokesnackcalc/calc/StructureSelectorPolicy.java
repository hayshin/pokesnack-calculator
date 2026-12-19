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

   public static boolean isUsable(String selector) {
      return isUsable(selector, currentState());
   }

   static boolean isUsable(String selector, boolean aetherLoaded) {
      return fallbackIsUsable(normalize(selector), aetherLoaded);
   }

   /**
    * Reads the current world's structures, if it changed. Call it on the client thread before handing work that checks
    * structures to another thread: off the client thread, this class only uses what was read last.
    */
   public static void refresh() {
      currentState();
   }

   /** Names the structure state last read, for keying results that depend on which structures exist. */
   public static String stateIdentity() {
      StructureSelectorPolicy.RuntimeState state = runtimeState;
      return state.identity() + "/" + state.source();
   }

   public static boolean routeIsAvailable(SpawnEntry entry) {
      return entry != null && (!entry.hasStructureConstraint() || routeIsUsable(entry));
   }

   public static boolean routeIsUsable(SpawnEntry entry) {
      return routeIsUsable(entry, currentState());
   }

   public static boolean routesMayOverlap(SpawnEntry first, SpawnEntry second) {
      if (first != null && second != null && first.hasStructureConstraint() && second.hasStructureConstraint()) {
         List<String> firstSelectors = rawSelectors(first);
         List<String> secondSelectors = rawSelectors(second);
         if (!firstSelectors.isEmpty() && !secondSelectors.isEmpty()) {
            for (String firstSelector : firstSelectors) {
               for (String secondSelector : secondSelectors) {
                  if (selectorsMayOverlap(firstSelector, secondSelector)) {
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
            if (!condition.structures.isEmpty() && condition.structures.stream().noneMatch(selector -> isUsable(selector, state))) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   public static List<String> displaySelectors(Collection<SpawnEntry> entries) {
      Set<String> selectors = new LinkedHashSet<>();
      if (entries == null) {
         return List.of();
      }

      StructureSelectorPolicy.RuntimeState state = currentState();

      for (SpawnEntry entry : entries) {
         if (entry != null) {
            for (SpawnCondition condition : entry.conditions) {
               for (String selector : condition.structures) {
                  if (isUsable(selector, state)) {
                     selectors.add(displaySelector(selector));
                  }
               }
            }
         }
      }

      return List.copyOf(selectors);
   }

   public static String displaySummary(List<String> selectors) {
      if (selectors != null && !selectors.isEmpty()) {
         List<String> names = selectors.stream().map(StructureSelectorPolicy::displayName).distinct().toList();
         return String.join(", ", names);
      } else {
         return "";
      }
   }

   public static void logAudit(DataIndex index) {
      if (index != null) {
         StructureSelectorPolicy.RuntimeState state = currentState();
         String auditKey = System.identityHashCode(index) + ":" + state.identity() + ":" + state.source() + ":" + state.registeredIds().hashCode();
         if (!auditKey.equals(lastAuditKey)) {
            lastAuditKey = auditKey;
            Set<String> allSelectors = new LinkedHashSet<>();
            Set<String> resolved = new LinkedHashSet<>();
            Set<String> unavailable = new LinkedHashSet<>();
            List<String> disabledRoutes = new ArrayList<>();
            int structureRoutes = 0;

            for (SpawnEntry entry : index.spawns()) {
               if (entry.hasStructureConstraint()) {
                  structureRoutes++;

                  for (SpawnCondition condition : entry.conditions) {
                     for (String selector : condition.structures) {
                        String normalized = normalize(selector);
                        allSelectors.add(normalized);
                        (isUsable(normalized, state) ? resolved : unavailable).add(normalized);
                     }
                  }

                  if (!routeIsUsable(entry, state)) {
                     disabledRoutes.add(entry.id);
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
                  + allSelectors.size()
                  + " structureRoutes="
                  + structureRoutes
                  + " resolvedSelectors="
                  + resolved.size()
                  + " unavailableSelectors="
                  + unavailable.size()
                  + " disabledRoutes="
                  + disabledRoutes.size()
            );
            SessionDiagnostics.event("structure-resolved", "ids=" + String.join(",", resolved));
            SessionDiagnostics.event("structure-unavailable", "ids=" + String.join(",", unavailable));
            SessionDiagnostics.event("structure-disabled-routes", "ids=" + String.join(",", disabledRoutes));
         }
      }
   }

   private static boolean isUsable(String selector, StructureSelectorPolicy.RuntimeState state) {
      String normalized = normalize(selector);
      if (normalized.isBlank()) {
         return false;
      }

      if (!state.connected()) {
         return fallbackIsUsable(normalized, aetherLoaded());
      }

      Set<String> availableIds = state.placementAware() ? state.placedIds() : state.registeredIds();
      if (!normalized.startsWith("#")) {
         return availableIds.contains(normalized);
      }

      if (state.structureRegistry() == null) {
         return tagMatchesCandidates(normalized, availableIds);
      }

      try {
         Identifier id = Identifier.of(normalized.substring(1));
         TagKey<Structure> tag = TagKey.of(RegistryKeys.STRUCTURE, id);
         Optional<Named<Structure>> members = state.structureRegistry().getEntryList(tag);
         if (members.isEmpty()) {
            return false;
         }

         for (RegistryEntry<Structure> member : members.get()) {
            Identifier memberId = state.structureRegistry().getId(member.value());
            if (memberId != null && availableIds.contains(memberId.toString())) {
               return true;
            }
         }
      } catch (Throwable error) {
      }

      return false;
   }

   static boolean tagMatchesCandidates(String tagSelector, Set<String> candidateIds) {
      String normalized = normalize(tagSelector);
      if (normalized.startsWith("#") && candidateIds != null && !candidateIds.isEmpty()) {
         String tagId = normalized.substring(1);
         int namespaceEnd = tagId.indexOf(':');
         String namespace = namespaceEnd >= 0 ? tagId.substring(0, namespaceEnd) : "minecraft";
         String tagPath = namespaceEnd >= 0 ? tagId.substring(namespaceEnd + 1) : tagId;
         if (tagPath.endsWith("s") && tagPath.length() > 1) {
            tagPath = tagPath.substring(0, tagPath.length() - 1);
         }

         String singularPath = tagPath;

         for (String candidate : candidateIds) {
            String normalizedCandidate = normalize(candidate);
            int candidateNamespaceEnd = normalizedCandidate.indexOf(':');
            if (candidateNamespaceEnd >= 0 && normalizedCandidate.substring(0, candidateNamespaceEnd).equals(namespace)) {
               String candidatePath = normalizedCandidate.substring(candidateNamespaceEnd + 1);
               if (candidatePath.equals(singularPath) || candidatePath.startsWith(singularPath + "_") || candidatePath.startsWith(singularPath + "/") || candidatePath.contains(singularPath)) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   static boolean selectorsMayOverlap(String first, String second) {
      String firstNormalized = normalize(first);
      String secondNormalized = normalize(second);
      if (!firstNormalized.isBlank() && !secondNormalized.isBlank() && !firstNormalized.equals(secondNormalized)) {
         if (firstNormalized.contains("village") && secondNormalized.contains("village")) {
            return true;
         }

         if (firstNormalized.startsWith("#") && !secondNormalized.startsWith("#") && tagMatchesCandidates(firstNormalized, Set.of(secondNormalized))) {
            return true;
         }

         if (secondNormalized.startsWith("#") && !firstNormalized.startsWith("#") && tagMatchesCandidates(secondNormalized, Set.of(firstNormalized))) {
            return true;
         }

         String firstPath = selectorPath(firstNormalized);
         String secondPath = selectorPath(secondNormalized);

         for (String word : firstPath.split("[/_-]+")) {
            if (word.length() >= 4 && secondPath.contains(word)) {
               return true;
            }
         }

         return false;
      } else {
         return true;
      }
   }

   private static List<String> rawSelectors(SpawnEntry entry) {
      Set<String> selectors = new LinkedHashSet<>();

      for (SpawnCondition condition : entry.conditions) {
         for (String selector : condition.structures) {
            String normalized = normalize(selector);
            if (!normalized.isBlank()) {
               selectors.add(normalized);
            }
         }
      }

      return List.copyOf(selectors);
   }

   private static String selectorPath(String selector) {
      String id = selector.startsWith("#") ? selector.substring(1) : selector;
      int namespaceEnd = id.indexOf(':');
      return namespaceEnd >= 0 ? id.substring(namespaceEnd + 1) : id;
   }

   private static boolean fallbackIsUsable(String selector, boolean aetherLoaded) {
      if (selector.isBlank() || selector.equals("minecraft:desert_well") || selector.equals("minecraft:woodland_mansion")) {
         return false;
      } else {
         return !selector.startsWith("#aether:") && !selector.startsWith("aether:") ? true : aetherLoaded;
      }
   }

   private static StructureSelectorPolicy.RuntimeState currentState() {
      MinecraftClient client;
      try {
         client = MinecraftClient.getInstance();
      } catch (Throwable error) {
         return StructureSelectorPolicy.RuntimeState.disconnected();
      }

      if (client != null && !client.isOnThread()) {
         // A worker can't touch the world: a disconnect may be tearing down its registries. The client thread
         // refreshes the state before it starts the work.
         return runtimeState;
      }

      if (client != null && client.world != null) {
         String worldIdentity = "world-" + Integer.toHexString(System.identityHashCode(client.world));
         StructureSelectorPolicy.RuntimeState state = runtimeState;
         long now = System.nanoTime();
         if (!worldIdentity.equals(state.identity()) || !state.connected() && now >= nextFallbackRefreshNanos) {
            synchronized (LOCK) {
               state = runtimeState;
               now = System.nanoTime();
               if (!worldIdentity.equals(state.identity()) || !state.connected() && now >= nextFallbackRefreshNanos) {
                  runtimeState = readRuntimeState(client, worldIdentity);
                  nextFallbackRefreshNanos = runtimeState.connected() ? 0L : now + 5000000000L;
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

   private static StructureSelectorPolicy.RuntimeState readRuntimeState(MinecraftClient client, String worldIdentity) {
      try {
         Registry<Structure> registry = client.world.getRegistryManager().get(RegistryKeys.STRUCTURE);
         Registry<StructureSet> structureSets = client.world.getRegistryManager().get(RegistryKeys.STRUCTURE_SET);
         LinkedHashSet<String> registeredIds = new LinkedHashSet<>();
         registry.getIds().stream().map(Object::toString).sorted().forEach(registeredIds::add);
         LinkedHashSet<String> placedIds = new LinkedHashSet<>();
         int structureSetCount = 0;

         for (StructureSet structureSet : structureSets) {
            structureSetCount++;

            for (WeightedEntry weighted : structureSet.structures()) {
               Identifier id = registry.getId(weighted.structure().value());
               if (id != null) {
                  placedIds.add(id.toString());
               }
            }
         }

         return new StructureSelectorPolicy.RuntimeState(
            worldIdentity, true, structureSetCount > 0 ? "synced-registry+placements" : "synced-registry", registry, Set.copyOf(registeredIds), Set.copyOf(placedIds), structureSetCount
         );
      } catch (Throwable error) {
         StructureSelectorPolicy.RuntimeState compassState = readExplorerCompassState(worldIdentity);
         if (compassState != null) {
            SessionDiagnostics.event(
               "structure-registry-provider", "clientRegistry=unavailable provider=explorers-compass reason=" + error.getClass().getSimpleName()
            );
            return compassState;
         } else {
            SessionDiagnostics.event("structure-registry-provider", "clientRegistry=unavailable provider=fallback reason=" + error.getClass().getSimpleName());
            return new StructureSelectorPolicy.RuntimeState(worldIdentity, false, "fallback", null, Set.of(), Set.of(), 0);
         }
      }
   }

   private static StructureSelectorPolicy.RuntimeState readExplorerCompassState(String worldIdentity) {
      try {
         if (!FabricLoader.getInstance().isModLoaded("explorerscompass")) {
            return null;
         } else {
            Class<?> compassClass = Class.forName("com.chaosthedude.explorerscompass.ExplorersCompass", false, StructureSelectorPolicy.class.getClassLoader());
            Field syncedField = compassClass.getField("synced");
            if (!syncedField.getBoolean(null)) {
               return null;
            } else {
               Field allowedField = compassClass.getField("allowedStructureIDs");
               if (allowedField.get(null) instanceof Collection<?> allowedIds) {
                  LinkedHashSet<String> sortedIds = new LinkedHashSet<>();
                  allowedIds.stream().map(Object::toString).map(StructureSelectorPolicy::normalize).sorted().forEach(sortedIds::add);
                  Set<String> ids = Set.copyOf(sortedIds);
                  return new StructureSelectorPolicy.RuntimeState(worldIdentity, true, "explorers-compass-sync", null, ids, ids, 0);
               } else {
                  return null;
               }
            }
         }
      } catch (Throwable error) {
         return null;
      }
   }

   private static String displaySelector(String selector) {
      String normalized = normalize(selector);
      return normalized.contains("village") ? "#minecraft:village" : normalized;
   }

   private static String displayName(String selector) {
      String normalized = normalize(selector);
      if (normalized.contains("village")) {
         return "Village";
      }

      String structureId = normalized.startsWith("#") ? normalized.substring(1) : normalized;

      try {
         Identifier id = Identifier.of(structureId);
         String translationKey = Util.createTranslationKey("structure", id);
         if (I18n.hasTranslation(translationKey)) {
            return I18n.translate(translationKey);
         }
      } catch (Throwable error) {
      }

      int namespaceEnd = structureId.indexOf(':');
      String path = namespaceEnd >= 0 ? structureId.substring(namespaceEnd + 1) : structureId;
      int slash = path.lastIndexOf('/');
      if (slash >= 0) {
         path = path.substring(slash + 1);
      }

      // A tag such as #cobblemon:spawns/is_end_structure names a group: "End structures".
      boolean tag = normalized.startsWith("#");
      if (tag) {
         path = path.replaceFirst("^is_", "").replaceFirst("_structures?$", "");
      }

      StringBuilder builder = new StringBuilder();
      boolean capitalizeNext = true;

      for (char character : path.toCharArray()) {
         if (character == '_' || character == '-') {
            character = ' ';
         }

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

      if (builder.isEmpty()) {
         return "Required structure";
      }

      return tag ? builder + " structures" : builder.toString();
   }

   private static String normalize(String selector) {
      String normalized = selector == null ? "" : selector.trim().toLowerCase(Locale.ROOT);
      if (normalized.isBlank()) {
         return "";
      }

      boolean isTag = normalized.startsWith("#");
      String id = isTag ? normalized.substring(1) : normalized;
      if (!id.contains(":")) {
         id = "minecraft:" + id;
      }

      return isTag ? "#" + id : id;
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
