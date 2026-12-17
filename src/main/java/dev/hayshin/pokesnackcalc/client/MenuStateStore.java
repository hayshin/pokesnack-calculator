package dev.hayshin.pokesnackcalc.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;

public final class MenuStateStore {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final Path CONFIG_FILE = FabricLoader.getInstance().getConfigDir().resolve("pokesnack_calculator.json");
   private static MenuStateStore.Config config;

   private MenuStateStore() {
   }

   public static synchronized boolean rememberEnabled() {
      return loadConfig().rememberMenuState;
   }

   public static synchronized void setRememberEnabled(boolean enabled) {
      MenuStateStore.Config settings = loadConfig();
      settings.rememberMenuState = enabled;
      if (!enabled) {
         settings.menuState = null;
      }

      saveConfig(settings);
   }

   /** Whether best-snack searches may only use ingredients in the inventory or the connected Tom's storage. */
   public static synchronized boolean onlyOwnedIngredients() {
      return Boolean.TRUE.equals(loadConfig().onlyOwnedIngredients);
   }

   public static synchronized void setOnlyOwnedIngredients(boolean enabled) {
      MenuStateStore.Config settings = loadConfig();
      settings.onlyOwnedIngredients = enabled;
      saveConfig(settings);
   }

   public static synchronized boolean practicalHabitats() {
      MenuStateStore.Config settings = loadConfig();
      return settings.practicalHabitats == null || settings.practicalHabitats;
   }

   public static synchronized void setPracticalHabitats(boolean enabled) {
      MenuStateStore.Config settings = loadConfig();
      settings.practicalHabitats = enabled;
      saveConfig(settings);
   }

   /** Ingredient item ids best-snack searches must never use. */
   public static synchronized Set<String> excludedIngredients() {
      MenuStateStore.Config settings = loadConfig();
      Set<String> excluded = new LinkedHashSet<>(settings.excludedIngredients == null ? List.of() : settings.excludedIngredients);
      // CobbleSnack's single "avoid enchanted golden apple" switch becomes an exclusion.
      if (Boolean.TRUE.equals(settings.avoidEnchantedGoldenApple)) {
         excluded.add("minecraft:enchanted_golden_apple");
      }

      return excluded;
   }

   public static synchronized void setExcludedIngredients(Set<String> itemIds) {
      MenuStateStore.Config settings = loadConfig();
      settings.excludedIngredients = new ArrayList<>(new TreeSet<>(itemIds));
      settings.avoidEnchantedGoldenApple = null;
      saveConfig(settings);
   }

   public static synchronized boolean maximizeShinyChance() {
      return Boolean.TRUE.equals(loadConfig().maximizeShinyChance);
   }

   public static synchronized void setMaximizeShinyChance(boolean enabled) {
      MenuStateStore.Config settings = loadConfig();
      settings.maximizeShinyChance = enabled;
      saveConfig(settings);
   }

   /** Whether the calculator last showed the Poké Bait tab instead of the PokéSnack tab. */
   public static synchronized boolean baitTab() {
      return Boolean.TRUE.equals(loadConfig().baitTab);
   }

   public static synchronized void setBaitTab(boolean enabled) {
      MenuStateStore.Config settings = loadConfig();
      settings.baitTab = enabled;
      saveConfig(settings);
   }

   public static synchronized boolean cyclePokemonSprites() {
      MenuStateStore.Config settings = loadConfig();
      return settings.cyclePokemonSprites == null || settings.cyclePokemonSprites;
   }

   public static synchronized void setCyclePokemonSprites(boolean enabled) {
      MenuStateStore.Config settings = loadConfig();
      settings.cyclePokemonSprites = enabled;
      saveConfig(settings);
   }

   public static synchronized MenuStateStore.BrowserPreferences browserPreferences() {
      MenuStateStore.Config settings = loadConfig();
      String sortMode = settings.pokemonSortMode != null && !settings.pokemonSortMode.isBlank() ? settings.pokemonSortMode : "POKEDEX";
      return new MenuStateStore.BrowserPreferences(sortMode, settings.pokemonNamesShown, settings.pokemonFormsOnly, settings.pokemonRegionGrouped);
   }

   public static synchronized void setBrowserPreferences(String sortMode, boolean namesShown, boolean formsOnly, boolean regionGrouped) {
      MenuStateStore.Config settings = loadConfig();
      settings.pokemonSortMode = sortMode != null && !sortMode.isBlank() ? sortMode : "POKEDEX";
      settings.pokemonNamesShown = namesShown;
      settings.pokemonFormsOnly = formsOnly;
      settings.pokemonRegionGrouped = regionGrouped;
      saveConfig(settings);
   }

   public static synchronized boolean isFavoritePokemon(String pokemonKey) {
      String key = SpeciesInfo.normalize(pokemonKey);
      return key.isBlank() ? false : loadConfig().favoritePokemon.stream().anyMatch(item -> SpeciesInfo.normalize(item).equals(key));
   }

   public static synchronized Set<String> favoritePokemonKeys() {
      MenuStateStore.Config settings = loadConfig();
      LinkedHashSet keys = new LinkedHashSet();
      if (settings.favoritePokemon != null) {
         for (String pokemonKey : settings.favoritePokemon) {
            String key = SpeciesInfo.normalize(pokemonKey);
            if (!key.isBlank()) {
               keys.add(key);
            }
         }
      }

      return Set.copyOf(keys);
   }

   public static synchronized boolean toggleFavoritePokemon(String pokemonKey) {
      String key = SpeciesInfo.normalize(pokemonKey);
      if (key.isBlank()) {
         return false;
      }

      MenuStateStore.Config settings = loadConfig();
      if (settings.favoritePokemon == null) {
         settings.favoritePokemon = new ArrayList<>();
      }

      boolean removed;
      if (!(removed = settings.favoritePokemon.removeIf(item -> SpeciesInfo.normalize(item).equals(key)))) {
         settings.favoritePokemon.add(key);
      }

      saveConfig(settings);
      return !removed;
   }

   public static synchronized MenuStateStore.Snapshot loadSnapshot() {
      MenuStateStore.Config settings = loadConfig();
      return settings.rememberMenuState && settings.menuState != null ? settings.menuState.copy() : null;
   }

   public static synchronized void saveSnapshot(MenuStateStore.Snapshot snapshot) {
      MenuStateStore.Config settings = loadConfig();
      if (settings.rememberMenuState) {
         settings.menuState = snapshot == null ? null : snapshot.copy();
         saveConfig(settings);
      }
   }

   public static synchronized void clearSnapshot() {
      MenuStateStore.Config settings = loadConfig();
      settings.menuState = null;
      saveConfig(settings);
   }

   private static MenuStateStore.Config loadConfig() {
      if (config != null) {
         return config;
      }

      if (Files.isRegularFile(CONFIG_FILE)) {
         try (BufferedReader reader = Files.newBufferedReader(CONFIG_FILE)) {
            MenuStateStore.Config loaded = GSON.fromJson(reader, MenuStateStore.Config.class);
            if (loaded != null) {
               if (loaded.favoritePokemon == null) {
                  loaded.favoritePokemon = new ArrayList<>();
               }

               if (loaded.cyclePokemonSprites == null) {
                  loaded.cyclePokemonSprites = Boolean.TRUE;
               }

               if (loaded.practicalHabitats == null) {
                  loaded.practicalHabitats = Boolean.TRUE;
               }

               config = loaded;
               return loaded;
            }
         } catch (Exception error) {
         }
      }

      config = new MenuStateStore.Config();
      saveConfig(config);
      return config;
   }

   private static void saveConfig(MenuStateStore.Config settings) {
      config = settings;

      try {
         Files.createDirectories(CONFIG_FILE.getParent());

         try (BufferedWriter writer = Files.newBufferedWriter(CONFIG_FILE)) {
            GSON.toJson(settings, writer);
         }
      } catch (IOException error) {
      }
   }

   public record BrowserPreferences(String pokemonSortMode, boolean pokemonNamesShown, boolean pokemonFormsOnly, boolean pokemonRegionGrouped) {
   }

   private static final class Config {
      boolean rememberMenuState = true;
      Boolean practicalHabitats = Boolean.TRUE;
      /** Read only to migrate CobbleSnack settings; see {@link #excludedIngredients()}. */
      Boolean avoidEnchantedGoldenApple;
      List<String> excludedIngredients = new ArrayList<>();
      Boolean onlyOwnedIngredients = Boolean.FALSE;
      Boolean maximizeShinyChance = Boolean.FALSE;
      Boolean baitTab = Boolean.FALSE;
      Boolean cyclePokemonSprites = Boolean.TRUE;
      String pokemonSortMode = "POKEDEX";
      boolean pokemonNamesShown = false;
      boolean pokemonFormsOnly = false;
      boolean pokemonRegionGrouped = false;
      List<String> favoritePokemon = new ArrayList<>();
      MenuStateStore.Snapshot menuState;
   }

   public static final class Snapshot {
      public String pokemonKey;
      public String pokemonForm;
      public String biomeId;
      public List<String> seasonings = new ArrayList<>();
      public List<String> outputLines = new ArrayList<>();
      public String statusLine = "";
      public int giveAmount = 1;
      public String environmentIdentity = "";

      public MenuStateStore.Snapshot copy() {
         MenuStateStore.Snapshot snapshot = new MenuStateStore.Snapshot();
         snapshot.pokemonKey = this.pokemonKey;
         snapshot.pokemonForm = this.pokemonForm;
         snapshot.biomeId = this.biomeId;
         snapshot.seasonings = this.seasonings == null ? new ArrayList<>() : new ArrayList<>(this.seasonings);
         snapshot.outputLines = this.outputLines == null ? new ArrayList<>() : new ArrayList<>(this.outputLines);
         snapshot.statusLine = this.statusLine == null ? "" : this.statusLine;
         snapshot.giveAmount = Math.max(1, Math.min(64, this.giveAmount));
         snapshot.environmentIdentity = this.environmentIdentity == null ? "" : this.environmentIdentity;
         return snapshot;
      }

      public static MenuStateStore.Snapshot of(String pokemonKey, String pokemonForm, String biomeId, Seasoning[] seasonings, List<String> outputLines, String statusLine, int giveAmount) {
         return of(pokemonKey, pokemonForm, biomeId, seasonings, outputLines, statusLine, giveAmount, "");
      }

      public static MenuStateStore.Snapshot of(String pokemonKey, String pokemonForm, String biomeId, Seasoning[] seasonings, List<String> outputLines, String statusLine, int giveAmount, String environmentIdentity) {
         MenuStateStore.Snapshot snapshot = new MenuStateStore.Snapshot();
         snapshot.pokemonKey = pokemonKey;
         snapshot.pokemonForm = pokemonForm;
         snapshot.biomeId = biomeId;
         if (seasonings != null) {
            for (Seasoning seasoning : seasonings) {
               snapshot.seasonings.add((seasoning == null ? Seasoning.NONE : seasoning).name());
            }
         }

         if (outputLines != null) {
            snapshot.outputLines.addAll(outputLines);
         }

         snapshot.statusLine = statusLine == null ? "" : statusLine;
         snapshot.giveAmount = Math.max(1, Math.min(64, giveAmount));
         snapshot.environmentIdentity = environmentIdentity == null ? "" : environmentIdentity;
         return snapshot;
      }
   }
}
