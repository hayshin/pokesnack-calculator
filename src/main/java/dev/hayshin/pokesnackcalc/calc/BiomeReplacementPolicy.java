package dev.hayshin.pokesnackcalc.calc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.server.integrated.IntegratedServer;

public final class BiomeReplacementPolicy {
   private static final Object LOCK = new Object();
   private static final String REPLACER_CONFIG = "biome_replacer.properties";
   private static final String AUTOMODPACK_CONFIG = "automodpack/automodpack-client.json";
   private static final String AUTOMODPACK_CONTENT = "automodpack-content.json";
   private static volatile BiomeReplacementPolicy.State state = BiomeReplacementPolicy.State.initial();

   private BiomeReplacementPolicy() {
   }

   public static void refreshForCurrentConnection() {
      refresh(MinecraftClient.getInstance());
   }

   public static void refresh(MinecraftClient client) {
      BiomeReplacementPolicy.ConnectionContext connection = connectionContext(client);
      BiomeReplacementPolicy.State current = state;
      if (!current.connectionId().equals(connection.connectionId())) {
         synchronized (LOCK) {
            current = state;
            if (!current.connectionId().equals(connection.connectionId())) {
               BiomeReplacementPolicy.State loaded = loadState(connection);
               state = loaded;
               BiomeCatalog.clearCache();
               BestPokeSnackOptimizer.clearCache();
               BestBaitOptimizer.clearCache();
               SessionDiagnostics.event(
                  "biome-replacements",
                  "connection="
                     + loaded.connectionId()
                     + " source="
                     + loaded.source()
                     + " selectors="
                     + loaded.sourceSelectors().size()
                     + " cache="
                     + loaded.cacheIdentity()
                     + " ids="
                     + String.join(",", loaded.sourceSelectors())
               );
            }
         }
      }
   }

   public static String cacheIdentity() {
      return state.cacheIdentity();
   }

   public static List<String> sourceSelectors() {
      return state.sourceSelectors();
   }

   public static boolean isReplacedSource(BiomeLookup biomeLookup, String biomeId) {
      List<String> selectors = state.sourceSelectors();
      if (selectors.isEmpty()) {
         return false;
      }

      Optional<BiomeMatcher> biome = BiomeMatcher.create(biomeLookup, biomeId);
      if (biome.isEmpty()) {
         return false;
      }

      for (String selector : selectors) {
         if (biome.get().matchesSelector(selector)) {
            return true;
         }
      }

      return false;
   }

   public static List<String> parseSourceSelectors(List<String> lines) {
      LinkedHashSet<String> selectors = new LinkedHashSet<>();
      if (lines == null) {
         return List.of();
      }

      for (String line : lines) {
         String trimmed = line == null ? "" : line.trim();
         if (!trimmed.isEmpty() && !trimmed.startsWith("!") && !trimmed.startsWith("#") && !trimmed.contains("=")) {
            String[] replacement = trimmed.split(">", 2);
            if (replacement.length == 2) {
               String source = normalizeBiomeSelector(replacement[0]);
               if (!source.isBlank()) {
                  selectors.add(source);
               }
            }
         }
      }

      List<String> sorted = new ArrayList<>(selectors);
      sorted.sort(String.CASE_INSENSITIVE_ORDER);
      return List.copyOf(sorted);
   }

   public static String normalizeServerAddress(String address) {
      String normalized = address == null ? "" : address.trim().toLowerCase(Locale.ROOT);

      while (normalized.endsWith(".")) {
         normalized = normalized.substring(0, normalized.length() - 1);
      }

      if (normalized.isBlank()) {
         return "";
      } else if (normalized.startsWith("[")) {
         int bracketEnd = normalized.indexOf(']');
         return bracketEnd >= 0 && bracketEnd + 1 == normalized.length() ? normalized + ":25565" : normalized;
      } else {
         long colons = normalized.chars().filter(character -> character == ':').count();
         return colons == 0L ? normalized + ":25565" : normalized;
      }
   }

   private static BiomeReplacementPolicy.State loadState(BiomeReplacementPolicy.ConnectionContext connection) {
      if (connection.disconnected()) {
         return new BiomeReplacementPolicy.State(connection.connectionId(), "disconnected", List.of(), connection.connectionId() + "|none");
      }

      String source = "none";
      boolean replacerActive = false;
      if (connection.singleplayer()) {
         replacerActive = FabricLoader.getInstance().isModLoaded("biome_replacer");
         source = replacerActive ? "integrated-server" : "none";
      } else if (!connection.serverAddress().isBlank()) {
         String modpackName = autoModpackWithBiomeReplacer(connection.serverAddress());
         if (modpackName != null) {
            replacerActive = true;
            source = "automodpack:" + modpackName;
         }
      }

      List<String> selectors = replacerActive ? readConfiguredSelectors() : List.of();
      String selectorHash = shortHash(String.join("|", selectors));
      return new BiomeReplacementPolicy.State(connection.connectionId(), source, selectors, connection.connectionId() + "|" + selectorHash);
   }

   private static BiomeReplacementPolicy.ConnectionContext connectionContext(MinecraftClient client) {
      if (client == null || client.world == null) {
         return new BiomeReplacementPolicy.ConnectionContext("disconnected", false, true, "");
      }

      if (client.isIntegratedServerRunning()) {
         String identity = "singleplayer";

         try {
            IntegratedServer server = client.getServer();
            if (server != null) {
               String runDirectory = String.valueOf(server.getRunDirectory().toAbsolutePath().normalize());
               String levelName = server.getSaveProperties() == null ? "" : server.getSaveProperties().getLevelName();
               identity = runDirectory + "|" + levelName;
            }
         } catch (Throwable error) {
         }

         return new BiomeReplacementPolicy.ConnectionContext("singleplayer:" + shortHash(identity), true, false, "");
      } else {
         ServerInfo serverEntry = client.getCurrentServerEntry();
         String address = normalizeServerAddress(serverEntry == null ? "" : serverEntry.address);
         String identity = address.isBlank() ? "multiplayer:unknown" : "multiplayer:" + shortHash(address);
         return new BiomeReplacementPolicy.ConnectionContext(identity, false, false, address);
      }
   }

   private static List<String> readConfiguredSelectors() {
      Path path = FabricLoader.getInstance().getConfigDir().resolve("biome_replacer.properties");

      try {
         return !Files.isRegularFile(path) ? List.of() : parseSourceSelectors(Files.readAllLines(path, StandardCharsets.UTF_8));
      } catch (Exception error) {
         SessionDiagnostics.error("biome-replacer-config", error);
         return List.of();
      }
   }

   private static String autoModpackWithBiomeReplacer(String serverAddress) {
      Path gameDir = FabricLoader.getInstance().getGameDir();
      Path clientConfig = gameDir.resolve("automodpack/automodpack-client.json");

      try (BufferedReader reader = Files.newBufferedReader(clientConfig, StandardCharsets.UTF_8)) {
         JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
         JsonObject installed = object(json, "installedModpacks");
         if (installed == null) {
            return null;
         }

         for (String modpackName : installed.keySet()) {
            JsonObject modpack = installed.getAsJsonObject(modpackName);
            if (addressMatches(serverAddress, string(modpack, "serverAddress")) || addressMatches(serverAddress, string(modpack, "hostAddress"))) {
               Path modpacksDir = gameDir.resolve("automodpack").resolve("modpacks").normalize();
               Path modpackDir = modpacksDir.resolve(modpackName).normalize();
               if (modpackDir.startsWith(modpacksDir) && contentListsBiomeReplacer(modpackDir.resolve("automodpack-content.json"))) {
                  return modpackName;
               }
            }
         }
      } catch (Exception error) {
      }

      return null;
   }

   private static boolean contentListsBiomeReplacer(Path contentFile) {
      try (BufferedReader reader = Files.newBufferedReader(contentFile, StandardCharsets.UTF_8)) {
         JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
         JsonArray files = json.getAsJsonArray("list");
         if (files == null) {
            return false;
         }

         for (JsonElement file : files) {
            if (file.isJsonObject()) {
               String fileName = string(file.getAsJsonObject(), "file").toLowerCase(Locale.ROOT);
               if (fileName.contains("biomereplacer") || fileName.contains("biome-replacer") || fileName.contains("biome_replacer")) {
                  return true;
               }
            }
         }
      } catch (Exception error) {
      }

      return false;
   }

   private static boolean addressMatches(String first, String second) {
      String firstAddress = normalizeServerAddress(first);
      String secondAddress = normalizeServerAddress(second);
      return !firstAddress.isBlank() && firstAddress.equals(secondAddress);
   }

   private static JsonObject object(JsonObject json, String key) {
      JsonElement element = json == null ? null : json.get(key);
      return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
   }

   private static String string(JsonObject json, String key) {
      JsonElement element = json == null ? null : json.get(key);
      return element != null && !element.isJsonNull() ? element.getAsString() : "";
   }

   private static String normalizeBiomeSelector(String selector) {
      String normalized = selector == null ? "" : selector.trim().toLowerCase(Locale.ROOT);
      if (normalized.isBlank()) {
         return "";
      }

      boolean isTag = normalized.startsWith("#");
      String id = isTag ? normalized.substring(1).trim() : normalized;
      if (id.isBlank()) {
         return "";
      }

      if (!id.contains(":")) {
         id = "minecraft:" + id;
      }

      return isTag ? "#" + id : id;
   }

   private static String shortHash(String input) {
      try {
         byte[] digest = MessageDigest.getInstance("SHA-256").digest((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
         StringBuilder builder = new StringBuilder(16);

         for (int i = 0; i < 8; i++) {
            builder.append(String.format(Locale.ROOT, "%02x", digest[i] & 255));
         }

         return builder.toString();
      } catch (Exception error) {
         return Integer.toHexString(String.valueOf(input).hashCode());
      }
   }

   private record ConnectionContext(String connectionId, boolean singleplayer, boolean disconnected, String serverAddress) {
   }

   private record State(String connectionId, String source, List<String> sourceSelectors, String cacheIdentity) {
      private State {
         sourceSelectors = sourceSelectors == null ? List.of() : List.copyOf(sourceSelectors);
      }

      private static BiomeReplacementPolicy.State initial() {
         return new BiomeReplacementPolicy.State("uninitialized", "none", List.of(), "uninitialized|none");
      }
   }
}
