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

   public static synchronized void setRememberEnabled(boolean flag) {
      MenuStateStore.Config value = loadConfig();
      value.rememberMenuState = flag;
      if (!flag) {
         value.menuState = null;
      }

      saveConfig(value);
   }

   /** Whether best-snack searches may only use ingredients in the inventory or the connected Tom's storage. */
   public static synchronized boolean onlyOwnedIngredients() {
      return Boolean.TRUE.equals(loadConfig().onlyOwnedIngredients);
   }

   public static synchronized void setOnlyOwnedIngredients(boolean flag) {
      MenuStateStore.Config value = loadConfig();
      value.onlyOwnedIngredients = flag;
      saveConfig(value);
   }

   public static synchronized boolean practicalHabitats() {
      MenuStateStore.Config value = loadConfig();
      return value.practicalHabitats == null || value.practicalHabitats;
   }

   public static synchronized void setPracticalHabitats(boolean flag) {
      MenuStateStore.Config value = loadConfig();
      value.practicalHabitats = flag;
      saveConfig(value);
   }

   /** Ingredient item ids best-snack searches must never use. */
   public static synchronized Set<String> excludedIngredients() {
      MenuStateStore.Config value = loadConfig();
      Set<String> excluded = new LinkedHashSet<>(value.excludedIngredients == null ? List.of() : value.excludedIngredients);
      // CobbleSnack's single "avoid enchanted golden apple" switch becomes an exclusion.
      if (Boolean.TRUE.equals(value.avoidEnchantedGoldenApple)) {
         excluded.add("minecraft:enchanted_golden_apple");
      }

      return excluded;
   }

   public static synchronized void setExcludedIngredients(Set<String> itemIds) {
      MenuStateStore.Config value = loadConfig();
      value.excludedIngredients = new ArrayList<>(new TreeSet<>(itemIds));
      value.avoidEnchantedGoldenApple = null;
      saveConfig(value);
   }

   public static synchronized boolean maximizeShinyChance() {
      return Boolean.TRUE.equals(loadConfig().maximizeShinyChance);
   }

   public static synchronized void setMaximizeShinyChance(boolean flag) {
      MenuStateStore.Config value = loadConfig();
      value.maximizeShinyChance = flag;
      saveConfig(value);
   }

   public static synchronized boolean cyclePokemonSprites() {
      MenuStateStore.Config value = loadConfig();
      return value.cyclePokemonSprites == null || value.cyclePokemonSprites;
   }

   public static synchronized void setCyclePokemonSprites(boolean flag) {
      MenuStateStore.Config value = loadConfig();
      value.cyclePokemonSprites = flag;
      saveConfig(value);
   }

   public static synchronized MenuStateStore.BrowserPreferences browserPreferences() {
      MenuStateStore.Config value = loadConfig();
      String text = value.pokemonSortMode != null && !value.pokemonSortMode.isBlank() ? value.pokemonSortMode : "POKEDEX";
      return new MenuStateStore.BrowserPreferences(text, value.pokemonNamesShown, value.pokemonFormsOnly, value.pokemonRegionGrouped);
   }

   public static synchronized void setBrowserPreferences(String text, boolean flag, boolean value, boolean flag2) {
      MenuStateStore.Config config2 = loadConfig();
      config2.pokemonSortMode = text != null && !text.isBlank() ? text : "POKEDEX";
      config2.pokemonNamesShown = flag;
      config2.pokemonFormsOnly = value;
      config2.pokemonRegionGrouped = flag2;
      saveConfig(config2);
   }

   public static synchronized boolean isFavoritePokemon(String text) {
      String normalize = SpeciesInfo.normalize(text);
      return normalize.isBlank() ? false : loadConfig().favoritePokemon.stream().anyMatch(item -> SpeciesInfo.normalize(item).equals(normalize));
   }

   public static synchronized Set<String> favoritePokemonKeys() {
      MenuStateStore.Config value = loadConfig();
      LinkedHashSet linkedHashSet = new LinkedHashSet();
      if (value.favoritePokemon != null) {
         for (String text : value.favoritePokemon) {
            String normalize = SpeciesInfo.normalize(text);
            if (!normalize.isBlank()) {
               linkedHashSet.add(normalize);
            }
         }
      }

      return Set.copyOf(linkedHashSet);
   }

   public static synchronized boolean toggleFavoritePokemon(String text) {
      String normalize = SpeciesInfo.normalize(text);
      if (normalize.isBlank()) {
         return false;
      }

      MenuStateStore.Config value = loadConfig();
      if (value.favoritePokemon == null) {
         value.favoritePokemon = new ArrayList<>();
      }

      boolean flag;
      if (!(flag = value.favoritePokemon.removeIf(item -> SpeciesInfo.normalize(item).equals(normalize)))) {
         value.favoritePokemon.add(normalize);
      }

      saveConfig(value);
      return !flag;
   }

   public static synchronized MenuStateStore.Snapshot loadSnapshot() {
      MenuStateStore.Config value = loadConfig();
      return value.rememberMenuState && value.menuState != null ? value.menuState.copy() : null;
   }

   public static synchronized void saveSnapshot(MenuStateStore.Snapshot snapshot) {
      MenuStateStore.Config value = loadConfig();
      if (value.rememberMenuState) {
         value.menuState = snapshot == null ? null : snapshot.copy();
         saveConfig(value);
      }
   }

   public static synchronized void clearSnapshot() {
      MenuStateStore.Config value = loadConfig();
      value.menuState = null;
      saveConfig(value);
   }

   private static MenuStateStore.Config loadConfig() {
      if (config != null) {
         return config;
      }

      if (Files.isRegularFile(CONFIG_FILE)) {
         try (BufferedReader newBufferedReader = Files.newBufferedReader(CONFIG_FILE)) {
            MenuStateStore.Config fromJson = GSON.fromJson(newBufferedReader, MenuStateStore.Config.class);
            if (fromJson != null) {
               if (fromJson.favoritePokemon == null) {
                  fromJson.favoritePokemon = new ArrayList<>();
               }

               if (fromJson.cyclePokemonSprites == null) {
                  fromJson.cyclePokemonSprites = Boolean.TRUE;
               }

               if (fromJson.practicalHabitats == null) {
                  fromJson.practicalHabitats = Boolean.TRUE;
               }

               config = fromJson;
               return fromJson;
            }
         } catch (Exception error) {
         }
      }

      config = new MenuStateStore.Config();
      saveConfig(config);
      return config;
   }

   private static void saveConfig(MenuStateStore.Config value) {
      config = value;

      try {
         Files.createDirectories(CONFIG_FILE.getParent());

         try (BufferedWriter newBufferedWriter = Files.newBufferedWriter(CONFIG_FILE)) {
            GSON.toJson(value, newBufferedWriter);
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

      public static MenuStateStore.Snapshot of(String text, String value, String text2, Seasoning[] seasonings2, List<String> texts, String value2, int number) {
         return of(text, value, text2, seasonings2, texts, value2, number, "");
      }

      public static MenuStateStore.Snapshot of(String text, String value, String text2, Seasoning[] seasonings2, List<String> texts, String value2, int number, String text3) {
         MenuStateStore.Snapshot snapshot = new MenuStateStore.Snapshot();
         snapshot.pokemonKey = text;
         snapshot.pokemonForm = value;
         snapshot.biomeId = text2;
         if (seasonings2 != null) {
            for (Seasoning seasoning : seasonings2) {
               snapshot.seasonings.add((seasoning == null ? Seasoning.NONE : seasoning).name());
            }
         }

         if (texts != null) {
            snapshot.outputLines.addAll(texts);
         }

         snapshot.statusLine = value2 == null ? "" : value2;
         snapshot.giveAmount = Math.max(1, Math.min(64, number));
         snapshot.environmentIdentity = text3 == null ? "" : text3;
         return snapshot;
      }
   }
}
