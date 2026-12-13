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
      BiomeReplacementPolicy.ConnectionContext connectionContext = connectionContext(client);
      BiomeReplacementPolicy.State value = state;
      if (!value.connectionId().equals(connectionContext.connectionId())) {
         synchronized (LOCK) {
            value = state;
            if (!value.connectionId().equals(connectionContext.connectionId())) {
               BiomeReplacementPolicy.State state2 = loadState(connectionContext);
               state = state2;
               BiomeCatalog.clearCache();
               BestPokeSnackOptimizer.clearCache();
               SessionDiagnostics.event(
                  "biome-replacements",
                  "connection="
                     + state2.connectionId()
                     + " source="
                     + state2.source()
                     + " selectors="
                     + state2.sourceSelectors().size()
                     + " cache="
                     + state2.cacheIdentity()
                     + " ids="
                     + String.join(",", state2.sourceSelectors())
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

   public static boolean isReplacedSource(BiomeLookup biomeLookup, String text) {
      List<String> texts = state.sourceSelectors();
      if (texts.isEmpty()) {
         return false;
      }

      Optional<BiomeMatcher> optionalBiome = BiomeMatcher.create(biomeLookup, text);
      if (optionalBiome.isEmpty()) {
         return false;
      }

      for (String value : texts) {
         if (optionalBiome.get().matchesSelector(value)) {
            return true;
         }
      }

      return false;
   }

   public static List<String> parseSourceSelectors(List<String> texts) {
      LinkedHashSet<String> value = new LinkedHashSet<>();
      if (texts == null) {
         return List.of();
      }

      for (String text : texts) {
         String text2 = text == null ? "" : text.trim();
         if (!text2.isEmpty() && !text2.startsWith("!") && !text2.startsWith("#") && !text2.contains("=")) {
            String[] parts = text2.split(">", 2);
            if (parts.length == 2) {
               String normalizeBiomeSelector = normalizeBiomeSelector(parts[0]);
               if (!normalizeBiomeSelector.isBlank()) {
                  value.add(normalizeBiomeSelector);
               }
            }
         }
      }

      ArrayList arrayList = new ArrayList(value);
      arrayList.sort(String.CASE_INSENSITIVE_ORDER);
      return List.copyOf(arrayList);
   }

   public static String normalizeServerAddress(String text) {
      String value = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);

      while (value.endsWith(".")) {
         value = value.substring(0, value.length() - 1);
      }

      if (value.isBlank()) {
         return "";
      } else if (value.startsWith("[")) {
         int index = value.indexOf(93);
         return index >= 0 && index + 1 == value.length() ? value + ":25565" : value;
      } else {
         long count = value.chars().filter(item -> item == 58).count();
         return count == 0L ? value + ":25565" : value;
      }
   }

   private static BiomeReplacementPolicy.State loadState(BiomeReplacementPolicy.ConnectionContext connectionContext) {
      if (connectionContext.disconnected()) {
         return new BiomeReplacementPolicy.State(connectionContext.connectionId(), "disconnected", List.of(), connectionContext.connectionId() + "|none");
      }

      String text = "none";
      boolean flag = false;
      if (connectionContext.singleplayer()) {
         flag = FabricLoader.getInstance().isModLoaded("biome_replacer");
         text = flag ? "integrated-server" : "none";
      } else if (!connectionContext.serverAddress().isBlank()) {
         String autoModpackWithBiomeReplacer = autoModpackWithBiomeReplacer(connectionContext.serverAddress());
         if (autoModpackWithBiomeReplacer != null) {
            flag = true;
            text = "automodpack:" + autoModpackWithBiomeReplacer;
         }
      }

      List list = flag ? readConfiguredSelectors() : List.of();
      String shortHash = shortHash(String.join("|", list));
      return new BiomeReplacementPolicy.State(connectionContext.connectionId(), text, list, connectionContext.connectionId() + "|" + shortHash);
   }

   private static BiomeReplacementPolicy.ConnectionContext connectionContext(MinecraftClient client) {
      if (client == null || client.world == null) {
         return new BiomeReplacementPolicy.ConnectionContext("disconnected", false, true, "");
      }

      if (client.isIntegratedServerRunning()) {
         String text = "singleplayer";

         try {
            IntegratedServer server = client.getServer();
            if (server != null) {
               String value = String.valueOf(server.getRunDirectory().toAbsolutePath().normalize());
               String text2 = server.getSaveProperties() == null ? "" : server.getSaveProperties().getLevelName();
               text = value + "|" + text2;
            }
         } catch (Throwable error) {
         }

         return new BiomeReplacementPolicy.ConnectionContext("singleplayer:" + shortHash(text), true, false, "");
      } else {
         ServerInfo currentServerEntry = client.getCurrentServerEntry();
         String normalizeServerAddress = normalizeServerAddress(currentServerEntry == null ? "" : currentServerEntry.address);
         String text = normalizeServerAddress.isBlank() ? "multiplayer:unknown" : "multiplayer:" + shortHash(normalizeServerAddress);
         return new BiomeReplacementPolicy.ConnectionContext(text, false, false, normalizeServerAddress);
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

   private static String autoModpackWithBiomeReplacer(String text) {
      Path gameDir = FabricLoader.getInstance().getGameDir();
      Path path = gameDir.resolve("automodpack/automodpack-client.json");

      try (BufferedReader newBufferedReader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
         JsonObject json = JsonParser.parseReader(newBufferedReader).getAsJsonObject();
         JsonObject object = object(json, "installedModpacks");
         if (object == null) {
            return null;
         }

         for (String value : object.keySet()) {
            JsonObject json2 = object.getAsJsonObject(value);
            if (addressMatches(text, string(json2, "serverAddress")) || addressMatches(text, string(json2, "hostAddress"))) {
               Path normalize = gameDir.resolve("automodpack").resolve("modpacks").normalize();
               Path normalize2 = normalize.resolve(value).normalize();
               if (normalize2.startsWith(normalize) && contentListsBiomeReplacer(normalize2.resolve("automodpack-content.json"))) {
                  return value;
               }
            }
         }
      } catch (Exception error) {
      }

      return null;
   }

   private static boolean contentListsBiomeReplacer(Path path) {
      try (BufferedReader newBufferedReader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
         JsonObject json = JsonParser.parseReader(newBufferedReader).getAsJsonObject();
         JsonArray array = json.getAsJsonArray("list");
         if (array == null) {
            return false;
         }

         for (JsonElement element : array) {
            if (element.isJsonObject()) {
               String lower = string(element.getAsJsonObject(), "file").toLowerCase(Locale.ROOT);
               if (lower.contains("biomereplacer") || lower.contains("biome-replacer") || lower.contains("biome_replacer")) {
                  return true;
               }
            }
         }
      } catch (Exception error) {
      }

      return false;
   }

   private static boolean addressMatches(String text, String value) {
      String normalizeServerAddress = normalizeServerAddress(text);
      String normalizeServerAddress2 = normalizeServerAddress(value);
      return !normalizeServerAddress.isBlank() && normalizeServerAddress.equals(normalizeServerAddress2);
   }

   private static JsonObject object(JsonObject json, String text) {
      JsonElement element = json == null ? null : json.get(text);
      return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
   }

   private static String string(JsonObject json, String text) {
      JsonElement element = json == null ? null : json.get(text);
      return element != null && !element.isJsonNull() ? element.getAsString() : "";
   }

   private static String normalizeBiomeSelector(String text) {
      String value = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
      if (value.isBlank()) {
         return "";
      }

      boolean startsWithPrefix = value.startsWith("#");
      String text2 = startsWithPrefix ? value.substring(1).trim() : value;
      if (text2.isBlank()) {
         return "";
      }

      if (!text2.contains(":")) {
         text2 = "minecraft:" + text2;
      }

      return startsWithPrefix ? "#" + text2 : text2;
   }

   private static String shortHash(String text) {
      try {
         byte[] digest = MessageDigest.getInstance("SHA-256").digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
         StringBuilder builder = new StringBuilder(16);

         for (int i = 0; i < 8; i++) {
            builder.append(String.format(Locale.ROOT, "%02x", digest[i] & 255));
         }

         return builder.toString();
      } catch (Exception error) {
         return Integer.toHexString(String.valueOf(text).hashCode());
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
