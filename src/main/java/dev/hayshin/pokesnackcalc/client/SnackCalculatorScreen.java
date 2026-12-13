package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.cache.DiskCacheStore;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.calc.BestPokeSnackOptimizer;
import dev.hayshin.pokesnackcalc.calc.BiomeCatalog;
import dev.hayshin.pokesnackcalc.calc.BiomeLookup;
import dev.hayshin.pokesnackcalc.calc.BiomeMatcher;
import dev.hayshin.pokesnackcalc.calc.BiomeReplacementPolicy;
import dev.hayshin.pokesnackcalc.calc.HabitatPolicy;
import dev.hayshin.pokesnackcalc.calc.RecipeCandidates;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.calc.SnackRecipe;
import dev.hayshin.pokesnackcalc.calc.SpawnCalculator;
import dev.hayshin.pokesnackcalc.calc.SpawnEnvironmentProfile;
import dev.hayshin.pokesnackcalc.calc.StructureEstimateOptimizer;
import dev.hayshin.pokesnackcalc.calc.StructureResultPolicy;
import dev.hayshin.pokesnackcalc.calc.StructureSelectorPolicy;
import dev.hayshin.pokesnackcalc.calc.StructureSnackAdvisor;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnCondition;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import dev.hayshin.pokesnackcalc.local.ClientWorldScanner;
import dev.hayshin.pokesnackcalc.local.LocalSnapshot;
import dev.hayshin.pokesnackcalc.local.LocalSpawnModel;
import dev.hayshin.pokesnackcalc.local.StructureChoices;
import dev.hayshin.pokesnackcalc.local.WorldState;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList.Named;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;

public final class SnackCalculatorScreen extends Screen {
   private static final int PANEL_WIDTH = 760;
   private static final String ALT_ACTION_SEPARATOR = "\u001f";
   private static final ExecutorService OPTIMIZER_EXECUTOR = Executors.newSingleThreadExecutor(item -> {
      Thread thread = new Thread(item, "PokeSnack Calculator Optimizer");
      thread.setDaemon(true);
      thread.setPriority(1);
      return thread;
   });
   private final Screen parent;
   private SpeciesInfo selectedPokemon;
   private String selectedSpawnForm;
   private String selectedBiomeId;
   private List<String> availableBiomes = List.of();
   private ButtonWidget pokemonButton;
   private ButtonWidget calculateButton;
   private ButtonWidget biomeButton;
   private ButtonWidget currentBiomeButton;
   private ButtonWidget deselectPokemonButton;
   private ButtonWidget rememberButton;
   private ButtonWidget cycleSpritesButton;
   private ButtonWidget reloadButton;
   private ButtonWidget ownedOnlyButton;
   private ButtonWidget habitatButton;
   private ButtonWidget exclusionsButton;
   private ButtonWidget shinyChanceButton;
   private ButtonWidget giveSnackButton;
   private ButtonWidget copyItemButton;
   private ButtonWidget giveMinusButton;
   private TextFieldWidget giveAmountField;
   private ButtonWidget givePlusButton;
   private final List<ButtonWidget> givePresetButtons = new ArrayList<>();
   private ButtonWidget simulateButton;
   private ButtonWidget simulateHereButton;
   private ButtonWidget structureButton;
   private String localStructure = StructureChoices.NONE;
   private ButtonWidget clearInputsButton;
   private ButtonWidget pullIngredientsButton;
   private ButtonWidget pullFullRecipeButton;
   private ItemStack snackPreviewStack = ItemStack.EMPTY;
   private List<Seasoning> snackPreviewSignature = List.of();
   private int snackPreviewX;
   private int snackPreviewY;
   private int biomeHeaderX;
   private int searchClearX;
   private int searchClearY;
   private int searchClearSize;
   private final Seasoning[] selected = new Seasoning[]{Seasoning.NONE, Seasoning.NONE, Seasoning.NONE};
   private final List<ButtonWidget> seasoningButtons = new ArrayList<>();
   private List<String> outputLines = List.of();
   private String statusLine = "";
   private List<Seasoning> resultSeasoningSignature = List.of();
   private String hoveredResultAction;
   private boolean calculating;
   private boolean restoredRememberedState;
   private int giveAmount = 1;
   private static final int BASE_MAIN_CELL_SIZE = 48;
   private static final int MAIN_CELL_GAP = 2;
   private static final int MAIN_ICON_SIZE = 32;
   private static final int REGION_HEADER_HEIGHT = 20;
   private static final int SEASONING_ICON_BOX = 20;
   private static final int MIN_PRESENTATION_WIDTH = 800;
   private static final int MIN_PRESENTATION_HEIGHT = 450;
   private TextFieldWidget pokemonSearchField;
   private ButtonWidget pokemonSortButton;
   private ButtonWidget pokemonFavoritesButton;
   private ButtonWidget pokemonNamesButton;
   private ButtonWidget pokemonFormsButton;
   private ButtonWidget pokemonRegionButton;
   private final List<SnackCalculatorScreen.RenderedPokemonCell> renderedPokemonCells = new ArrayList<>();
   private List<SpeciesInfo> mainPokemonFiltered = List.of();
   private List<SnackCalculatorScreen.PokemonLayoutRow> pokemonLayoutRows = List.of();
   private SnackCalculatorScreen.PokemonSortMode pokemonSortMode = SnackCalculatorScreen.PokemonSortMode.POKEDEX;
   private SnackCalculatorScreen.PokemonFavoriteMode pokemonFavoriteMode = SnackCalculatorScreen.PokemonFavoriteMode.OFF;
   private boolean pokemonFormsOnly;
   private boolean pokemonRegionGrouped;
   private boolean pokemonNamesShown;
   private boolean pokemonSpritesCycle;
   private boolean pokemonSortMenuOpen;
   private int pokemonGridX;
   private int pokemonGridTop;
   private int pokemonGridBottom;
   private int pokemonGridWidth;
   private int pokemonColumns;
   private int pokemonCellWidth;
   private int pokemonCellSize = 48;
   private double pokemonScrollPixels;
   private double pokemonScrollTarget;
   private long pokemonLastScrollNanos;
   private boolean draggingPokemonScrollbar;
   private int pokemonLowerControlsY;
   private int uiLeft;
   private int uiTop;
   private int uiWidth;
   private int leftPanelWidth;
   private int rightPanelX;
   private int rightPanelWidth;
   private int resultsX;
   private int resultsY;
   private int resultsWidth;
   private int resultsHeight;
   private int resultsScrollOffset;
   private boolean draggingResultsScrollbar;
   private Set<String> selectableFormPokemonKeys;
   private int presentationVirtualWidth;
   private int presentationVirtualHeight;
   private double presentationScale = 1.0;
   private boolean refreshingVisualLayout;

   public SnackCalculatorScreen() {
      this(null);
   }

   public SnackCalculatorScreen(Screen parent) {
      super(Text.literal("PokeSnack Calculator"));
      this.parent = parent;
      this.pokemonSpritesCycle = MenuStateStore.cyclePokemonSprites();
      BiomeReplacementPolicy.refreshForCurrentConnection();
      MenuStateStore.BrowserPreferences browserPreferences = MenuStateStore.browserPreferences();

      try {
         this.pokemonSortMode = SnackCalculatorScreen.PokemonSortMode.valueOf(browserPreferences.pokemonSortMode());
      } catch (IllegalArgumentException error) {
         this.pokemonSortMode = SnackCalculatorScreen.PokemonSortMode.POKEDEX;
      }

      this.pokemonNamesShown = browserPreferences.pokemonNamesShown();
      this.pokemonFormsOnly = browserPreferences.pokemonFormsOnly();
      this.pokemonRegionGrouped = browserPreferences.pokemonRegionGrouped();
      this.restoreRememberedState();
   }

   @Override
   protected void init() {
      this.configurePresentationSpace();
      String value = this.pokemonSearchField == null ? "" : this.pokemonSearchField.getText();
      this.uiWidth = Math.max(280, this.width - 16);
      this.uiLeft = Math.max(8, (this.width - this.uiWidth) / 2);
      this.uiTop = 24;
      boolean tomTerminalScreen = TomStorageBridge.isTomTerminalScreen(this.parent);
      this.pokemonCellSize = PokemonZoomOverlay.boxSize();
      int longestSeasoningButtonWidth = this.longestSeasoningButtonWidth();
      int max = Math.max(144, this.textRenderer.getWidth("Select biome for Pokémon...") + 16);
      int number = Math.max(longestSeasoningButtonWidth + 30 + 10 + max, tomTerminalScreen ? 326 : 290);
      this.rightPanelWidth = Math.max(250, Math.min(number, Math.max(250, this.uiWidth - 270 - 12)));
      this.leftPanelWidth = Math.max(220, this.uiWidth - this.rightPanelWidth - 12);
      int max2 = Math.max(1, this.leftPanelWidth - 7);
      int number2 = Math.max(1, (max2 + 2) / (this.pokemonCellSize + 2));
      int value2 = number2 * (this.pokemonCellSize + 2) - 2;
      if (value2 + 7 >= 220 && value2 < max2) {
         this.leftPanelWidth = value2 + 7;
      }

      this.rightPanelX = this.uiLeft + this.leftPanelWidth + 12;
      this.rightPanelWidth = Math.max(1, this.uiWidth - this.leftPanelWidth - 12);
      if (this.outputLines.isEmpty()) {
         this.statusLine = PerformanceWarmup.species().size() + " Pokémon detected";
         this.outputLines = List.of(
            "Select seasonings and a biome to simulate a snack.",
            "Or select a Pokémon and click Calculate best PokéSnack to auto-fill the best recipe and biome."
         );
      }

      int number3 = this.uiTop + 18;
      byte value3 = 68;
      byte number4 = 20;
      byte value4 = 4;
      int min = Math.min(260, Math.max(112, this.leftPanelWidth - value3 - number4 * 4 - value4 * 5));
      this.pokemonSearchField = new TextFieldWidget(this.textRenderer, this.uiLeft, number3, min, 20, Text.literal("Search Pokémon"));
      this.pokemonSearchField.setMaxLength(100);
      this.pokemonSearchField.setPlaceholder(Text.literal("Search Pokémon..."));
      this.pokemonSearchField.setChangedListener(item -> {
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      });
      this.addDrawableChild(this.pokemonSearchField);
      this.searchClearSize = 16;
      this.searchClearX = this.uiLeft + min - this.searchClearSize - 2;
      this.searchClearY = number3 + 2;
      int number5 = this.uiLeft + min + value4;
      this.pokemonSortButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.pokemonSortMenuOpen = !this.pokemonSortMenuOpen).dimensions(number5, number3, value3, 20).build()
      );
      int value5 = number5 + value3 + value4;
      this.pokemonNamesButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("N"), item -> {
         this.pokemonNamesShown = !this.pokemonNamesShown;
         this.saveBrowserPreferences();
         this.updateMainPokemonControls();
      }).dimensions(value5, number3, number4, 20).build());
      int number6 = value5 + number4 + value4;
      this.pokemonFormsButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("F"), item -> {
         this.pokemonFormsOnly = !this.pokemonFormsOnly;
         this.saveBrowserPreferences();
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      }).dimensions(number6, number3, number4, 20).build());
      int value6 = number6 + number4 + value4;
      this.pokemonRegionButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("R"), item -> {
         this.pokemonRegionGrouped = !this.pokemonRegionGrouped;
         this.saveBrowserPreferences();
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      }).dimensions(value6, number3, number4, 20).build());
      int number7 = value6 + number4 + value4;
      this.pokemonFavoritesButton = this.addDrawableChild(ButtonWidget.builder(Text.empty(), item -> {
         this.pokemonFavoriteMode = this.pokemonFavoriteMode.next();
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      }).dimensions(number7, number3, number4, 20).build());
      this.pokemonGridX = this.uiLeft;
      this.pokemonGridTop = number3 + 26;
      this.pokemonGridBottom = Math.max(this.pokemonGridTop + 48, this.height - 86);
      this.pokemonGridWidth = this.leftPanelWidth - 7;
      this.pokemonColumns = Math.max(1, (this.pokemonGridWidth + 2) / (this.pokemonCellSize + 2));
      this.pokemonCellWidth = this.pokemonCellSize;
      int value7 = this.pokemonLowerControlsY = this.pokemonGridBottom + 30;
      byte number8 = 20;
      byte value8 = 20;
      byte number9 = 20;
      byte value9 = 20;
      int max3 = Math.max(112, this.textRenderer.getWidth("Calculate best PokéSnack") + 14);
      byte number10 = 20;
      int max4 = Math.max(108, Math.min(this.longestSelectedPokemonButtonWidth(), this.leftPanelWidth - number10 - max3 - number8 - value8 - number9 - value9 - 30));
      int value10 = this.uiLeft + number10 + 4;
      this.deselectPokemonButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("×"), item -> this.deselectPokemon()).dimensions(this.uiLeft, value7, number10, 20).build()
      );
      this.deselectPokemonButton.active = this.selectedPokemon != null;
      this.pokemonButton = this.addDrawableChild(
         ButtonWidget.builder(this.selectedPokemonButtonText(), item -> this.openSelectedFormPicker()).dimensions(value10, value7, max4, 20).build()
      );
      this.pokemonButton.active = this.selectedPokemon != null && !this.allFormChoices(this.selectedPokemon).isEmpty();
      int number11 = value10 + max4 + 6;
      this.calculateButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal(this.calculating ? "Calculating..." : "Calculate best PokéSnack"), item -> this.calculateBestPokeSnack())
            .dimensions(number11, value7, max3, 20)
            .build()
      );
      this.calculateButton.active = !this.calculating;
      int value11 = number11 + max3 + 4;
      this.ownedOnlyButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleOnlyOwnedIngredients()).dimensions(value11, value7, number8, 20).build()
      );
      int number12 = value11 + number8 + 4;
      this.habitatButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.togglePracticalHabitats()).dimensions(number12, value7, value8, 20).build()
      );
      int value12 = number12 + value8 + 4;
      this.exclusionsButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.openIngredientExclusions()).dimensions(value12, value7, number9, 20).build()
      );
      int number13 = value12 + number9 + 4;
      this.shinyChanceButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleMaximizeShinyChance()).dimensions(number13, value7, value9, 20).build()
      );
      int value13 = this.uiTop + 36;
      int max5 = Math.max(72, Math.min(longestSeasoningButtonWidth, Math.max(72, this.rightPanelWidth - 122)));
      int number14 = max5 + 30;
      this.seasoningButtons.clear();

      for (int i = 0; i < 3; i++) {
         int value21 = i;
         ButtonWidget button = ButtonWidget.builder(Text.literal(shortName(this.selected[i])), item -> this.openSeasoningPicker(value21))
            .dimensions(this.rightPanelX + 20 + 10, value13 + i * 28, max5, 20)
            .build();
         this.seasoningButtons.add(button);
         this.addDrawableChild(button);
      }

      int value14 = this.rightPanelX + number14 + 10;
      int max6 = Math.max(44, this.rightPanelX + this.rightPanelWidth - value14);
      this.biomeHeaderX = value14 + 4;
      this.biomeButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal(this.biomeButtonText()), item -> this.openBiomePicker()).dimensions(value14, value13, max6, 20).build()
      );
      this.currentBiomeButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Current biome"), item -> this.useCurrentBiome())
            .dimensions(value14, value13 + 28, Math.max(20, max6 - 26), 20)
            .build()
      );
      this.clearInputsButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("×"), item -> {
         TomStorageBridge.clearInputs(this);
         this.refreshButtonLabels();
      }).dimensions(value14 + max6 - 22, value13 + 28, 22, 20).build());
      int number15 = value13 + 92;
      int[] numbers = new int[]{1, 16, 32, 64};
      int[] numbers2 = new int[]{18, 24, 24, 24};
      byte value15 = 3;
      this.snackPreviewX = this.rightPanelX + 2;
      this.snackPreviewY = number15;
      int number16 = this.snackPreviewX + 26;
      boolean flag = this.rightPanelWidth < (tomTerminalScreen ? 314 : 278);
      int value16 = this.textRenderer.getWidth("Give") + 12;
      this.giveSnackButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Give"), item -> this.giveSelectedSnack()).dimensions(number16, number15, value16, 20).build()
      );
      int number17 = number16 + value16 + 3;
      this.copyItemButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.copySelectedSnackItem()).dimensions(number17, number15, 20, 20).build()
      );
      int value17 = number17 + 23;
      if (tomTerminalScreen) {
         int value21 = this.textRenderer.getWidth("Pull") + 12;
         this.pullIngredientsButton = this.addDrawableChild(
            ButtonWidget.builder(Text.literal("Pull"), item -> TomStorageBridge.beginPull(this)).dimensions(value17, number15, value21, 20).build()
         );
         value17 += value21 + 3;
      } else {
         this.pullIngredientsButton = null;
         this.pullFullRecipeButton = null;
      }

      int number18 = flag ? number15 + 24 : number15;
      int value18 = flag ? this.rightPanelX + 2 : value17;
      this.giveMinusButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("-"), item -> this.changeGiveAmount(-1)).dimensions(value18, number18, 18, 20).build()
      );
      int number19 = value18 + 21;
      this.giveAmountField = new TextFieldWidget(this.textRenderer, number19, number18, 24, 20, Text.literal("Give amount"));
      this.giveAmountField.setMaxLength(2);
      this.giveAmountField.setText(String.valueOf(this.giveAmount));
      this.giveAmountField.setChangedListener(this::onGiveAmountTyped);
      this.addDrawableChild(this.giveAmountField);
      int value19 = number19 + 27;
      this.givePlusButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("+"), item -> this.changeGiveAmount(1)).dimensions(value19, number18, 18, 20).build()
      );
      int number20 = value19 + 24;
      this.givePresetButtons.clear();

      for (int i = 0; i < numbers.length; i++) {
         int value21 = numbers[i];
         ButtonWidget addDrawableChild = this.addDrawableChild(
            ButtonWidget.builder(Text.literal(String.valueOf(value21)), item -> this.setGiveAmount(value21))
               .dimensions(number20, number18 + 1, numbers2[i], 18)
               .build()
         );
         this.givePresetButtons.add(addDrawableChild);
         number20 += numbers2[i] + value15;
      }

      int value20 = number18 + 28;
      this.simulateButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Simulate snack"), item -> this.simulate()).dimensions(this.rightPanelX + 2, value20, 112, 20).build()
      );
      if (tomTerminalScreen) {
         this.pullFullRecipeButton = this.addDrawableChild(
            ButtonWidget.builder(Text.empty(), item -> this.togglePullFullRecipeAmount()).dimensions(this.rightPanelX + 120, value20, 126, 20).build()
         );
      }

      int simulateHereY = value20 + 24;
      this.simulateHereButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Simulate here"), item -> this.simulateHere()).dimensions(this.rightPanelX + 2, simulateHereY, 112, 20).build()
      );
      this.structureButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.openStructurePicker())
            .dimensions(this.rightPanelX + 120, simulateHereY, Math.max(60, this.rightPanelWidth - 122), 20)
            .build()
      );
      this.resultsX = this.rightPanelX;
      this.resultsY = simulateHereY + 32;
      this.resultsWidth = this.rightPanelWidth;
      this.resultsHeight = Math.max(100, this.height - this.resultsY - 38);
      this.rememberButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleRememberState()).dimensions(this.uiLeft, this.height - 28, 20, 20).build()
      );
      this.cycleSpritesButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleSpriteCycling()).dimensions(this.uiLeft + 24, this.height - 28, 20, 20).build()
      );
      if (!this.refreshingVisualLayout) {
         MinimapSpriteResolver.auditInstalledMappings();
      }

      int number21 = this.uiLeft + 48;
      this.reloadButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.reloadData()).dimensions(number21, this.height - 28, 20, 20).build()
      );
      this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Done"), item -> this.close()).dimensions(this.uiLeft + this.uiWidth - 50, this.height - 28, 50, 20).build()
      );
      if (this.availableBiomes.isEmpty()) {
         this.refreshAvailableBiomes();
      }

      if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
         this.selectedBiomeId = null;
         if (this.hasComputedResults()) {
            this.statusLine = "Saved biome is not available in this world/server.";
            this.outputLines = List.of("Your Pokémon and seasonings were kept. Calculate again for an accessible location.");
            this.resultsScrollOffset = 0;
         }
      }

      DataIndex index = DataIndex.get();
      if (!this.refreshingVisualLayout) {
         StructureSelectorPolicy.logAudit(index);
      }

      if (this.statusLine.isBlank() && !this.restoredRememberedState) {
         this.statusLine = index.browserSpecies().size() + " wild Pokémon detected";
         this.outputLines = List.of(
            "Select seasonings and a biome to simulate a snack.",
            "Or select a Pokémon and click Calculate best PokéSnack to auto-fill the best seasonings and biome."
         );
      }

      if (!value.isEmpty()) {
         this.pokemonSearchField.setText(value);
      }

      this.rebuildMainPokemonFilter();
      this.refreshButtonLabels();
   }

   private void configurePresentationSpace() {
      if (!this.refreshingVisualLayout
         || this.presentationVirtualWidth <= 0
         || this.presentationVirtualHeight <= 0
         || this.width != this.presentationVirtualWidth
         || this.height != this.presentationVirtualHeight) {
         double amount = 2.0;

         try {
            amount = Math.max(1.0, this.client.getWindow().getScaleFactor());
         } catch (Throwable error) {
         }

         double value = this.width * amount;
         double amount2 = this.height * amount;
         double min = Math.min(2.0, Math.min(value / 800.0, amount2 / 450.0));
         min = Math.max(0.1, min);
         this.presentationScale = min / amount;
         this.presentationVirtualWidth = Math.max(1, (int)Math.round(this.width / this.presentationScale));
         this.presentationVirtualHeight = Math.max(1, (int)Math.round(this.height / this.presentationScale));
         this.width = this.presentationVirtualWidth;
         this.height = this.presentationVirtualHeight;
      }
   }

   private double presentationMouseX(double amount) {
      return amount / Math.max(1.0E-4, this.presentationScale);
   }

   private double presentationMouseY(double amount) {
      return amount / Math.max(1.0E-4, this.presentationScale);
   }

   private int presentationClipFloor(int number) {
      return (int)Math.floor(number * this.presentationScale);
   }

   private int presentationClipCeil(int number) {
      return (int)Math.ceil(number * this.presentationScale);
   }

   private void rebuildMainPokemonFilter() {
      if (this.pokemonSearchField != null) {
         String normalize = SpeciesInfo.normalize(this.pokemonSearchField.getText());
         Set<String> favoritePokemonKeys = MenuStateStore.favoritePokemonKeys();
         Set<String> texts = this.pokemonFormsOnly ? this.selectableFormPokemonKeys() : Set.of();
         List<SnackCalculatorScreen.MainScoredPokemon> mainScoredPokemons = new ArrayList<>();

         for (SpeciesInfo species : PerformanceWarmup.species()) {
            int number;
            if ((!this.pokemonFormsOnly || texts.contains(species.key()))
               && (this.pokemonFavoriteMode != SnackCalculatorScreen.PokemonFavoriteMode.ONLY || favoritePokemonKeys.contains(species.key()))
               && (number = normalize.isBlank() ? 0 : mainPokemonScore(species, normalize)) < 1000) {
               mainScoredPokemons.add(new SnackCalculatorScreen.MainScoredPokemon(species, number));
            }
         }

         Comparator<SnackCalculatorScreen.MainScoredPokemon> mainPokemonComparator = this.mainPokemonComparator(this.pokemonSortMode);
         Comparator<SnackCalculatorScreen.MainScoredPokemon> comparator = mainPokemonComparator;
         if (this.pokemonFavoriteMode == SnackCalculatorScreen.PokemonFavoriteMode.FIRST) {
            comparator = Comparator.<SnackCalculatorScreen.MainScoredPokemon>comparingInt(value -> favoritePokemonKeys.contains(value.info().key()) ? 0 : 1).thenComparing(comparator);
         }

         if (this.pokemonRegionGrouped) {
            comparator = Comparator.<SnackCalculatorScreen.MainScoredPokemon>comparingInt(value -> regionOrder(value.info())).thenComparing(comparator);
         }

         this.mainPokemonFiltered = mainScoredPokemons.stream().sorted(comparator).map(SnackCalculatorScreen.MainScoredPokemon::info).toList();
         this.rebuildPokemonLayoutRows();
         double mainPokemonMaxScrollPixels = this.mainPokemonMaxScrollPixels();
         this.pokemonScrollTarget = Math.max(0.0, Math.min(mainPokemonMaxScrollPixels, this.pokemonScrollTarget));
         this.pokemonScrollPixels = Math.max(0.0, Math.min(mainPokemonMaxScrollPixels, this.pokemonScrollPixels));
         this.updateMainPokemonControls();
         this.updatePokemonLowerControlsPosition();
      }
   }

   private Comparator<SnackCalculatorScreen.MainScoredPokemon> mainPokemonComparator(SnackCalculatorScreen.PokemonSortMode value) {
      Comparator thenComparing = Comparator.comparingInt(SpeciesInfo::nationalPokedexNumber).thenComparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER);

      Comparator comparator = switch (value) {
         case POKEDEX -> thenComparing;
         case NAME_AZ -> Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER);
         case NAME_ZA -> Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER).reversed();
      };
      return Comparator.comparing(SnackCalculatorScreen.MainScoredPokemon::info, comparator);
   }

   private Set<String> selectableFormPokemonKeys() {
      if (this.selectableFormPokemonKeys != null) {
         return this.selectableFormPokemonKeys;
      }

      HashSet hashSet = new HashSet<>(DataIndex.get().selectableSpawnFormSpeciesKeys());
      hashSet.remove("spinda");
      this.selectableFormPokemonKeys = Set.copyOf(hashSet);
      return this.selectableFormPokemonKeys;
   }

   private void rebuildPokemonLayoutRows() {
      ArrayList arrayList = new ArrayList();
      if (!this.pokemonRegionGrouped) {
         for (int i = 0; i < this.mainPokemonFiltered.size(); i += this.pokemonColumns) {
            arrayList.add(
               SnackCalculatorScreen.PokemonLayoutRow.pokemon(
                  this.mainPokemonFiltered.subList(i, Math.min(i + this.pokemonColumns, this.mainPokemonFiltered.size())), this.pokemonCellSize + 2
               )
            );
         }
      } else {
         String value = null;
         ArrayList arrayList2 = new ArrayList();

         for (SpeciesInfo species : this.mainPokemonFiltered) {
            String regionFor = regionFor(species);
            if (!Objects.equals(value, regionFor)) {
               if (value != null) {
                  this.appendRegionRows(arrayList, value, arrayList2);
               }

               value = regionFor;
               arrayList2 = new ArrayList();
            }

            arrayList2.add(species);
         }

         if (value != null) {
            this.appendRegionRows(arrayList, value, arrayList2);
         }
      }

      this.pokemonLayoutRows = List.copyOf(arrayList);
   }

   private void appendRegionRows(List<SnackCalculatorScreen.PokemonLayoutRow> value, String text2, List<SpeciesInfo> species) {
      value.add(SnackCalculatorScreen.PokemonLayoutRow.header(text2));
      int number = 0;

      while (number < species.size()) {
         value.add(
            SnackCalculatorScreen.PokemonLayoutRow.pokemon(species.subList(number, Math.min(number + this.pokemonColumns, species.size())), this.pokemonCellSize + 2)
         );
         number += this.pokemonColumns;
      }
   }

   private void updateMainPokemonControls() {
      if (this.pokemonSortButton != null) {
         this.pokemonSortButton.setMessage(Text.literal(this.pokemonSortMode.label + " ▾"));
      }

      if (this.pokemonNamesButton != null) {
         this.pokemonNamesButton.setMessage(Text.literal("N"));
      }

      if (this.pokemonFormsButton != null) {
         this.pokemonFormsButton.setMessage(Text.literal("F"));
      }

      if (this.pokemonRegionButton != null) {
         this.pokemonRegionButton.setMessage(Text.literal("R"));
      }

      if (this.pokemonFavoritesButton != null) {
         this.pokemonFavoritesButton.setMessage(Text.empty());
      }
   }

   private void selectMainPokemon(SpeciesInfo species) {
      if (species != null) {
         if (this.selectedPokemon != null && this.selectedPokemon.key().equals(species.key())) {
            this.deselectPokemon();
         } else {
            this.selectPokemon(species);
         }
      }
   }

   private void deselectPokemon() {
      if (this.selectedPokemon != null) {
         this.selectedPokemon = null;
         this.selectedSpawnForm = null;
         this.refreshAvailableBiomes();
         this.statusLine = PerformanceWarmup.species().size() + " Pokémon detected";
         this.outputLines = List.of(
            "Select seasonings and a biome to simulate a snack.",
            "Or select a Pokémon and click Calculate best PokéSnack to auto-fill the best recipe and biome."
         );
         this.refreshButtonLabels();
         this.rebuildMainPokemonFilter();
         this.saveRememberedState();
      }
   }

   private void updatePokemonLowerControlsPosition() {
      int number;
      this.pokemonLowerControlsY = number = Math.min(this.pokemonGridBottom, this.currentVisiblePokemonContentBottom()) + 30;
      if (this.pokemonButton != null) {
         this.pokemonButton.setY(number);
      }

      if (this.calculateButton != null) {
         this.calculateButton.setY(number);
      }

      if (this.deselectPokemonButton != null) {
         this.deselectPokemonButton.setY(number);
      }

      if (this.ownedOnlyButton != null) {
         this.ownedOnlyButton.setY(number);
      }

      if (this.habitatButton != null) {
         this.habitatButton.setY(number);
      }

      if (this.exclusionsButton != null) {
         this.exclusionsButton.setY(number);
      }

      if (this.shinyChanceButton != null) {
         this.shinyChanceButton.setY(number);
      }
   }

   private void onPokemonBoxScaleChanged() {
      int boxSize = PokemonZoomOverlay.boxSize();
      if (boxSize != this.pokemonCellSize) {
         if (!this.refreshingVisualLayout) {
            this.refreshingVisualLayout = true;

            try {
               this.clearChildren();
               this.init();
            } finally {
               this.refreshingVisualLayout = false;
            }
         }
      }
   }

   private int currentVisiblePokemonContentBottom() {
      if (this.pokemonLayoutRows.isEmpty()) {
         return this.pokemonGridTop;
      }

      int total = this.pokemonLayoutRows.stream().mapToInt(SnackCalculatorScreen.PokemonLayoutRow::height).sum();
      return Math.max(this.pokemonGridTop, Math.min(this.pokemonGridBottom, this.pokemonGridTop + total - (int)Math.round(this.pokemonScrollPixels)));
   }

   private int mainPokemonTotalRows() {
      return this.pokemonLayoutRows.size();
   }

   private int mainPokemonMaxScrollPixels() {
      int max = Math.max(1, this.pokemonGridBottom - this.pokemonGridTop);
      int total = this.pokemonLayoutRows.stream().mapToInt(SnackCalculatorScreen.PokemonLayoutRow::height).sum();
      return Math.max(0, total - max);
   }

   private void resetPokemonScroll() {
      this.pokemonScrollPixels = 0.0;
      this.pokemonScrollTarget = 0.0;
      this.pokemonLastScrollNanos = 0L;
   }

   private void animatePokemonScroll() {
      int mainPokemonMaxScrollPixels = this.mainPokemonMaxScrollPixels();
      this.pokemonScrollTarget = Math.max(0.0, Math.min(mainPokemonMaxScrollPixels, this.pokemonScrollTarget));
      long startNanos = System.nanoTime();
      if (this.pokemonLastScrollNanos == 0L) {
         this.pokemonLastScrollNanos = startNanos;
      }

      double min = Math.min(0.05, Math.max(0.0, (startNanos - this.pokemonLastScrollNanos) / 1.0E9));
      this.pokemonLastScrollNanos = startNanos;
      double amount = 1.0 - Math.exp(-14.0 * min);
      this.pokemonScrollPixels = this.pokemonScrollPixels + (this.pokemonScrollTarget - this.pokemonScrollPixels) * amount;
      if (Math.abs(this.pokemonScrollTarget - this.pokemonScrollPixels) < 0.1) {
         this.pokemonScrollPixels = this.pokemonScrollTarget;
      }

      this.pokemonScrollPixels = Math.max(0.0, Math.min(mainPokemonMaxScrollPixels, this.pokemonScrollPixels));
   }

   private static int mainPokemonScore(SpeciesInfo species, String value) {
      String normalize = SpeciesInfo.normalize(species.displayName());
      String normalize2 = SpeciesInfo.normalize(species.key());
      if (normalize.equals(value) || normalize2.equals(value)) {
         return 0;
      }

      if (!normalize.startsWith(value) && !normalize2.startsWith(value)) {
         int index = normalize.indexOf(value);
         int number = normalize2.indexOf(value);
         int number2 = index >= 0 ? index : number;
         if (number2 >= 0) {
            return 100 + number2;
         }

         if (value.length() >= 3) {
            int min = Math.min(mainLevenshtein(value, normalize), mainLevenshtein(value, normalize2));
            int value2 = value.length() <= 5 ? 2 : 3;
            if (min <= value2) {
               return 300 + min * 20 + Math.abs(normalize.length() - value.length());
            }
         }

         return 1000;
      } else {
         return 10 + Math.min(normalize.length(), normalize2.length()) - value.length();
      }
   }

   private static int mainLevenshtein(String value, String text2) {
      int[] numbers = new int[text2.length() + 1];
      int[] numbers2 = new int[text2.length() + 1];
      int number = 0;

      while (number <= text2.length()) {
         numbers[number] = number++;
      }

      for (int i = 1; i <= value.length(); i++) {
         numbers2[0] = i;

         for (int j = 1; j <= text2.length(); j++) {
            int number2 = value.charAt(i - 1) == text2.charAt(j - 1) ? 0 : 1;
            numbers2[j] = Math.min(Math.min(numbers2[j - 1] + 1, numbers[j] + 1), numbers[j - 1] + number2);
         }

         int[] value2 = numbers;
         numbers = numbers2;
         numbers2 = value2;
      }

      return numbers[text2.length()];
   }

   private String mainPokemonLabel(SpeciesInfo species) {
      if (this.pokemonNamesShown) {
         return species.displayName();
      } else {
         return species.nationalPokedexNumber() == Integer.MAX_VALUE ? "—" : String.format(Locale.ROOT, "#%03d", species.nationalPokedexNumber());
      }
   }

   private static String regionFor(SpeciesInfo species) {
      int number = species == null ? Integer.MAX_VALUE : species.nationalPokedexNumber();
      if (number < 1) {
         return "Other";
      } else if (number <= 151) {
         return "Kanto";
      } else if (number <= 251) {
         return "Johto";
      } else if (number <= 386) {
         return "Hoenn";
      } else if (number <= 493) {
         return "Sinnoh";
      } else if (number <= 649) {
         return "Unova";
      } else if (number <= 721) {
         return "Kalos";
      } else if (number <= 809) {
         return "Alola";
      } else if (number <= 898) {
         return "Galar";
      } else if (number <= 905) {
         return "Hisui";
      } else if ((number < 1011 || number > 1017) && number != 1025) {
         return number <= 1024 ? "Paldea" : "Other";
      } else {
         return "Kitakami";
      }
   }

   private static int regionOrder(SpeciesInfo species) {
      return switch (regionFor(species)) {
         case "Kanto" -> 0;
         case "Johto" -> 1;
         case "Hoenn" -> 2;
         case "Sinnoh" -> 3;
         case "Unova" -> 4;
         case "Kalos" -> 5;
         case "Alola" -> 6;
         case "Galar" -> 7;
         case "Hisui" -> 8;
         case "Paldea" -> 9;
         case "Kitakami" -> 10;
         default -> 11;
      };
   }

   private String trimToPixelWidth(String value, int number) {
      if (value == null) {
         return "";
      }

      if (this.textRenderer.getWidth(value) <= number) {
         return value;
      }

      String text2 = "…";
      return this.textRenderer.trimToWidth(value, Math.max(0, number - this.textRenderer.getWidth(text2))) + text2;
   }

   private List<String> wrapToPixelWidth(String value, int number) {
      if (value != null && !value.isBlank()) {
         if (this.textRenderer.getWidth(value) <= number) {
            return List.of(value);
         }

         ArrayList arrayList = new ArrayList();
         StringBuilder builder = new StringBuilder();

         for (String text2 : value.split(" +")) {
            String value2 = builder.isEmpty() ? text2 : builder + " " + text2;
            if (this.textRenderer.getWidth(value2) <= number) {
               builder.setLength(0);
               builder.append(value2);
            } else {
               if (!builder.isEmpty()) {
                  arrayList.add(builder.toString());
                  builder.setLength(0);
               }

               if (this.textRenderer.getWidth(text2) <= number) {
                  builder.append(text2);
               } else {
                  String text3 = text2;

                  String value3;
                  while (!text3.isEmpty() && !(value3 = this.textRenderer.trimToWidth(text3, number)).isEmpty()) {
                     arrayList.add(value3);
                     text3 = text3.substring(value3.length());
                  }
               }
            }
         }

         if (!builder.isEmpty()) {
            arrayList.add(builder.toString());
         }

         return arrayList.isEmpty() ? List.of(value) : arrayList;
      } else {
         return List.of("");
      }
   }

   private String routeOutputLineForSummary(String value, int number) {
      if (this.selectedPokemon != null) {
         String text2 = value == null ? "" : value.trim();

         for (SpawnEntry entry : DataIndex.get().spawnsForSpecies(this.selectedPokemon.key(), this.selectedSpawnFilter())) {
            String value2 = String.join(" • ", entry.requirementSummaryParts());
            if (value2.equals(text2)) {
               SessionDiagnostics.event(
                  "result-route",
                  "pokemon="
                     + this.selectedPokemon.key()
                     + " biome="
                     + this.selectedBiomeId
                     + " route="
                     + entry.id
                     + " context="
                     + entry.context
                     + " habitatRank="
                     + number
                     + " baseSelectors="
                     + entry.conditions.stream().mapToInt(condition -> condition.neededBaseBlocks.size()).sum()
                     + " nearbySelectors="
                     + entry.conditions.stream().mapToInt(condition -> condition.neededNearbyBlocks.size()).sum()
                     + " betterChance="
                     + chanceModifierOutput(entry, true)
                     + " lowerChance="
                     + chanceModifierOutput(entry, false)
               );
               return this.routeOutputLine(entry);
            }
         }
      }

      return "ROUTE|" + trim(value, 180) + "|||";
   }

   private String routeOutputLine(SpawnEntry entry) {
      return this.routeOutputLine(entry, false);
   }

   private String fishingConditionsOutputLine(SpawnEntry entry) {
      return this.routeOutputLine(entry, true);
   }

   private String routeOutputLine(SpawnEntry entry, boolean flag) {
      if (entry == null) {
         return "ROUTE|No extra conditions|||||";
      }

      LinkedHashSet linkedHashSet = new LinkedHashSet();
      LinkedHashSet value = new LinkedHashSet();
      LinkedHashSet linkedHashSet2 = new LinkedHashSet();
      LinkedHashSet value2 = new LinkedHashSet();
      List requirementSummaryParts = entry.requirementSummaryParts();
      if (entry.isFishingRoute() && !flag) {
         linkedHashSet.add("Fishing");
      } else if (!entry.isFishingRoute() && !requirementSummaryParts.isEmpty()) {
         linkedHashSet.add((String)requirementSummaryParts.get(0));
      }

      for (SpawnCondition condition : entry.conditions) {
         value.addAll(condition.neededBaseBlocks);
         linkedHashSet2.addAll(condition.neededNearbyBlocks);
         value2.addAll(condition.fluid);

         for (String text3 : condition.conciseSummaryParts()) {
            if (!text3.startsWith("On: ")
               && !text3.startsWith("Near: ")
               && !text3.startsWith("Fluid: ")
               && !text3.startsWith("Structure: ")
               && (!flag || !text3.startsWith("Needs a "))) {
               linkedHashSet.add(friendlyRequirement(text3));
            }
         }
      }

      for (SpawnCondition condition : entry.antiConditions) {
         for (String text3 : condition.conciseAvoidSummaryParts()) {
            linkedHashSet.add(friendlyRequirement(text3));
         }
      }

      List<String> displaySelectors = StructureSelectorPolicy.displaySelectors(List.of(entry));
      if (!displaySelectors.isEmpty()) {
         linkedHashSet.add("Structure: " + StructureSelectorPolicy.displaySummary(displaySelectors));
      }

      String text2 = linkedHashSet.isEmpty() ? "No extra conditions" : String.join(" • ", linkedHashSet);
      return "ROUTE|"
         + text2
         + "|"
         + String.join(",", value)
         + "|"
         + String.join(",", linkedHashSet2)
         + "|"
         + String.join(",", value2)
         + "|"
         + chanceModifierOutput(entry, true)
         + "|"
         + chanceModifierOutput(entry, false);
   }

   private static String chanceModifierOutput(SpawnEntry entry, boolean flag) {
      LinkedHashSet<String> texts = new LinkedHashSet<>();

      for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
         boolean value = multiplier.multiplier() > 1.0;
         boolean flag2 = multiplier.multiplier() < 1.0;
         if ((flag && value) || (!flag && flag2)) {
            LinkedHashSet<String> texts2 = new LinkedHashSet<>();

            for (SpawnCondition condition : multiplier.conditions()) {
               for (String text2 : condition.conciseSummaryParts()) {
                  String friendlyChanceModifierRequirement = friendlyChanceModifierRequirement(text2);
                  if (!friendlyChanceModifierRequirement.isBlank()) {
                     texts2.add(friendlyChanceModifierRequirement);
                  }
               }
            }

            for (SpawnCondition condition : multiplier.antiConditions()) {
               for (String text2 : condition.conciseSummaryParts()) {
                  String negatedChanceModifierRequirement = negatedChanceModifierRequirement(text2);
                  if (!negatedChanceModifierRequirement.isBlank()) {
                     texts2.add(negatedChanceModifierRequirement);
                  }
               }
            }

            if (!texts2.isEmpty()) {
               texts.add(String.join(" • ", texts2) + " (x" + chanceMultiplierText(multiplier.multiplier()) + ")");
            }
         }
      }

      return String.join(" • ", texts);
   }

   private static String friendlyChanceModifierRequirement(String value) {
      if (value == null || value.isBlank()) {
         return "";
      } else if (value.startsWith("Moon: ")) {
         return value.substring("Moon: ".length()) + " moon";
      } else if (value.startsWith("Time: ")) {
         return titleWords(value.substring("Time: ".length()));
      } else {
         return value;
      }
   }

   private static String negatedChanceModifierRequirement(String value) {
      String friendlyChanceModifierRequirement = friendlyChanceModifierRequirement(value);
      if (friendlyChanceModifierRequirement.isBlank()) {
         return "";
      } else if (friendlyChanceModifierRequirement.equals("Rain")) {
         return "No rain";
      } else if (friendlyChanceModifierRequirement.equals("No rain")) {
         return "Rain";
      } else if (friendlyChanceModifierRequirement.equals("Thunder")) {
         return "No thunder";
      } else if (friendlyChanceModifierRequirement.equals("No thunder")) {
         return "Thunder";
      } else if (friendlyChanceModifierRequirement.equals("Sky visible")) {
         return "No sky visibility";
      } else if (friendlyChanceModifierRequirement.equals("No sky visibility")) {
         return "Sky visible";
      } else if (friendlyChanceModifierRequirement.equals("Slime chunk")) {
         return "Not a slime chunk";
      } else if (friendlyChanceModifierRequirement.equals("Not a slime chunk")) {
         return "Slime chunk";
      } else {
         return "Not " + friendlyChanceModifierRequirement;
      }
   }

   private static String chanceMultiplierText(double amount) {
      double rint = Math.rint(amount);
      return Math.abs(amount - rint) < 1.0E-6 ? String.valueOf((long)rint) : String.format(Locale.ROOT, "%.2f", amount).replaceAll("0+$", "").replaceAll("\\.$", "");
   }

   private List<SpawnEntry> selectedStructureFallbackRoutes(boolean flag) {
      if (this.selectedPokemon == null) {
         return List.of();
      }

      List<SpawnEntry> entries = DataIndex.get()
         .spawnsForSpecies(this.selectedPokemon.key(), this.selectedSpawnFilter())
         .stream()
         .filter(entry -> !entry.isFishingRoute())
         .toList();
      List<SpawnEntry> value = entries.stream().filter(SpawnEntry::hasStructureConstraint).filter(StructureSelectorPolicy::routeIsUsable).toList();
      boolean flag2 = !entries.isEmpty() && entries.stream().allMatch(SpawnEntry::hasStructureConstraint);
      return StructureResultPolicy.shouldPresent(flag, flag2, !value.isEmpty()) ? value : List.of();
   }

   private static String structureDestination(List<SpawnEntry> entries) {
      List<String> displaySelectors = StructureSelectorPolicy.displaySelectors(entries);
      String displaySummary = StructureSelectorPolicy.displaySummary(displaySelectors);
      return displaySummary.isBlank() ? "Required structure" : displaySummary;
   }

   private static String friendlyRequirement(String value) {
      if (value != null && !value.isBlank()) {
         int index = value.indexOf(58);
         if (index >= 0 && index + 1 < value.length()) {
            String part = value.substring(0, index + 1);
            String trimmed = value.substring(index + 1).trim();
            if (trimmed.contains(":")) {
               return part + " " + friendlySelectorLabel(trimmed);
            }
         }

         return value;
      } else {
         return "";
      }
   }

   private static List<String> selectorsFromPart(String value) {
      return value != null && !value.isBlank() ? Arrays.stream(value.split(",")).map(String::trim).filter(item -> !item.isBlank()).toList() : List.of();
   }

   private static String friendlySelectorSummary(List<String> texts) {
      List<String> value = texts.stream().map(SnackCalculatorScreen::friendlySelectorLabel).distinct().toList();
      if (value.isEmpty()) {
         return "";
      }

      int min = Math.min(2, value.size());
      String text2 = String.join(", ", value.subList(0, min));
      return value.size() > min ? text2 + " +" + (value.size() - min) : text2;
   }

   private static String friendlySelectorLabel(String value) {
      if (value != null && !value.isBlank()) {
         String trimmed = value.trim();
         if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
         }

         int index = trimmed.indexOf(58);
         String text2 = index >= 0 ? trimmed.substring(index + 1) : trimmed;
         String lower = text2.toLowerCase(Locale.ROOT);
         if (!lower.equals("natural") && !lower.endsWith("/natural")) {
            String[] parts = lower.split("/");
            String value2 = parts.length == 0 ? lower : parts[parts.length - 1];
            String text3 = parts.length > 1 ? parts[parts.length - 2] : "";
            if (!text3.contains("flower") && !value2.contains("flower")) {
               return titleWords(value2.replace('_', ' '));
            }

            String value3 = value2.contains("flower") ? value2.replace("flowers", "").replace("flower", "") : value2;
            value3 = value3.replace('_', ' ').trim();
            return value3.isBlank() ? "Flowers" : titleWords(value3) + " flowers";
         } else {
            return "Natural ground";
         }
      } else {
         return "Blocks";
      }
   }

   private static String titleWords(String value) {
      StringBuilder builder = new StringBuilder();
      boolean flag = true;

      for (char character : value.toCharArray()) {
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

      return builder.toString();
   }

   private List<ItemStack> selectorTooltip(List<String> texts, boolean flag) {
      if (texts.isEmpty()) {
         return List.of();
      }

      LinkedHashMap<String, Block> blockByKey = new LinkedHashMap<>();
      LinkedHashSet<String> value = new LinkedHashSet<>();

      for (String text2 : texts) {
         try {
            String fluidSelectorId = fluidSelectorId(text2);
            if (fluidSelectorId != null) {
               value.add(fluidSelectorId);
               continue;
            }

            if (text2.startsWith("#")) {
               boolean addBlockTag = addBlockTag(text2.substring(1), blockByKey);
               if (!addBlockTag) {
                  switch (text2) {
                     case "#c:leaves":
                        addBlockTag("minecraft:leaves", blockByKey);
                        break;
                     case "#c:redstone_ores":
                        addBlockTag("minecraft:redstone_ores", blockByKey);
                        break;
                     case "#minecraft:mossy_cobblestone":
                        addDirectBlock("minecraft:mossy_cobblestone", blockByKey);
                        break;
                  }
               }
            } else {
               boolean addDirectBlock = addDirectBlock(text2, blockByKey);
               if (!addDirectBlock) {
                  switch (text2) {
                     case "minecraft:double_smooth_stone_slab":
                        addDirectBlock("minecraft:smooth_stone_slab", blockByKey);
                        break;
                     case "minecraft:light_grey_carpet":
                        addDirectBlock("minecraft:light_gray_carpet", blockByKey);
                        break;
                  }
               }
            }
         } catch (Throwable error) {
         }
      }

      List<Entry<String, Block>> entries = new ArrayList<>(blockByKey.entrySet());
      if (flag) {
         entries.sort(Comparator.comparingInt(item -> this.blockBiomePriority(item.getKey())));
      }

      Map<String, ItemStack> stackByKey = new LinkedHashMap<>();

      for (Entry<String, Block> entry : entries) {
         ItemStack stack = new ItemStack(entry.getValue());
         if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
            Identifier id = Registries.ITEM.getId(stack.getItem());
            if (id != null) {
               stackByKey.putIfAbsent(id.toString(), stack);
            }
         }
      }

      for (String text2 : value) {
         ItemStack registeredItemStack = registeredItemStack(text2 + "_bucket");
         if (!registeredItemStack.isEmpty()) {
            stackByKey.putIfAbsent(text2 + "_bucket", registeredItemStack);
         }
      }

      return List.copyOf(stackByKey.values());
   }

   private static String fluidSelectorId(String value) {
      if (value == null || value.isBlank()) {
         return null;
      }

      String lower = value.trim().toLowerCase(Locale.ROOT);
      if (lower.startsWith("#")) {
         lower = lower.substring(1);
      }

      int index = lower.indexOf(58);
      String text2 = index >= 0 ? lower.substring(index + 1) : lower;
      if (text2.startsWith("flowing_")) {
         text2 = text2.substring("flowing_".length());
      }

      return text2.equals("water") || text2.equals("lava") ? "minecraft:" + text2 : null;
   }

   private List<ItemStack> fluidSourceTooltip(List<String> texts) {
      if (texts != null && !texts.isEmpty()) {
         LinkedHashMap map = new LinkedHashMap();

         for (String value : texts) {
            if (value != null && !value.isBlank()) {
               String lower = value.trim().toLowerCase(Locale.ROOT);
               if (lower.startsWith("#")) {
                  lower = lower.substring(1);
               }

               if (!lower.contains(":")) {
                  lower = "minecraft:" + lower;
               }

               int index = lower.indexOf(58);
               String part = lower.substring(0, index);
               String part2 = lower.substring(index + 1);
               if (part2.startsWith("flowing_")) {
                  part2 = part2.substring("flowing_".length());
               }

               if (part2.equals("water") || part2.equals("lava")) {
                  part = "minecraft";
               }

               String text2 = part2.endsWith("_bucket") ? part + ":" + part2 : part + ":" + part2 + "_bucket";
               ItemStack registeredItemStack = registeredItemStack(text2);
               if (!registeredItemStack.isEmpty()) {
                  map.putIfAbsent(text2, registeredItemStack);
               } else {
                  Identifier id = Identifier.of(part + ":" + part2);
                  Block block = Registries.BLOCK.get(id);
                  if (block != null) {
                     ItemStack stack = new ItemStack(block);
                     if (!stack.isEmpty()) {
                        map.putIfAbsent(part + ":" + part2, stack);
                     }
                  }
               }
            }
         }

         return List.copyOf(map.values());
      } else {
         return List.of();
      }
   }

   private static ItemStack registeredItemStack(String value) {
      Identifier id = Identifier.of(value);
      Item item = Registries.ITEM.get(id);
      if (item == null) {
         return ItemStack.EMPTY;
      }

      Identifier id2 = Registries.ITEM.getId(item);
      return id.equals(id2) ? new ItemStack(item) : ItemStack.EMPTY;
   }

   private static boolean addBlockTag(String value, LinkedHashMap<String, Block> blockByKey) {
      Identifier id = Identifier.of(value);
      TagKey<Block> tagKey = TagKey.of(RegistryKeys.BLOCK, id);
      Optional<Named<Block>> entryList = Registries.BLOCK.getEntryList(tagKey);
      if (entryList.isEmpty()) {
         return false;
      }

      boolean flag = false;

      for (RegistryEntry<Block> registryEntry : entryList.get()) {
         Block block = registryEntry.value();
         Identifier id2 = Registries.BLOCK.getId(block);
         if (id2 != null) {
            blockByKey.putIfAbsent(id2.toString(), block);
            flag = true;
         }
      }

      return flag;
   }

   private static boolean addDirectBlock(String value, LinkedHashMap<String, Block> blockByKey) {
      Identifier id = Identifier.of(value);
      Block block = Registries.BLOCK.get(id);
      if (block == null) {
         return false;
      } else {
         Identifier id2 = Registries.BLOCK.getId(block);
         if (id2 != null && id2.equals(id)) {
            blockByKey.putIfAbsent(id2.toString(), block);
            return true;
         } else {
            return false;
         }
      }
   }

   private int blockBiomePriority(String value) {
      String lower = ((this.selectedBiomeId == null ? "" : this.selectedBiomeId)
            + " "
            + (this.selectedBiomeId == null ? "" : BiomeCatalog.friendlyName(this.selectedBiomeId)))
         .toLowerCase(Locale.ROOT);
      String text2 = value == null ? "" : value.toLowerCase(Locale.ROOT);
      if (lower.contains("nether")) {
         if (text2.contains("netherrack")) {
            return 0;
         }

         if (text2.contains("basalt") || text2.contains("blackstone")) {
            return 1;
         }
      }

      if (lower.contains("end") && text2.contains("end_stone")) {
         return 0;
      }

      if (lower.contains("cave") || lower.contains("underground") || lower.contains("dripstone") || lower.contains("deep")) {
         if (text2.endsWith(":stone") || text2.contains("deepslate")) {
            return 0;
         }

         if (text2.contains("tuff") || text2.contains("dripstone")) {
            return 1;
         }
      }

      if (lower.contains("desert") || lower.contains("badlands")) {
         if (text2.contains("sand")) {
            return 0;
         }

         if (text2.contains("terracotta")) {
            return 1;
         }
      }

      if (lower.contains("snow") || lower.contains("frozen") || lower.contains("ice")) {
         if (text2.contains("snow")) {
            return 0;
         }

         if (text2.contains("ice")) {
            return 1;
         }
      }

      if (lower.contains("beach") || lower.contains("ocean") || lower.contains("river")) {
         if (text2.contains("sand")) {
            return 0;
         }

         if (text2.contains("gravel") || text2.contains("clay")) {
            return 1;
         }
      }

      if (lower.contains("swamp")) {
         if (text2.contains("mud") || text2.contains("grass_block")) {
            return 0;
         }

         if (text2.endsWith(":dirt")) {
            return 1;
         }
      }

      if (lower.contains("plain") || lower.contains("forest") || lower.contains("meadow") || lower.contains("field") || lower.contains("grove")) {
         if (text2.contains("grass_block")) {
            return 0;
         }

         if (text2.endsWith(":dirt")) {
            return 1;
         }
      }

      return 100;
   }

   private List<SnackCalculatorScreen.ResultVisualLine> resultVisualLines(int number) {
      ArrayList arrayList = new ArrayList();
      this.addResultWrapped(arrayList, this.statusLine, 10551200, number);
      if (!this.statusLine.isBlank() && !this.outputLines.isEmpty()) {
         arrayList.add(new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of()));
      }

      for (String value : this.outputLines) {
         if (value != null) {
            String[] parts = value.split("\\|", -1);
            switch (parts.length > 1 ? parts[0] : "TEXT") {
               case "TARGET":
                  this.addResultWrapped(arrayList, "Target: " + part(parts, 1), 5636095, number);
                  break;
               case "BIOME":
                  this.addResultWrapped(arrayList, "Go to: " + part(parts, 1), 8454016, number, 1.1F, List.of());
                  break;
               case "CHANCE":
                  this.addResultWrappedTextTooltip(
                     arrayList,
                     "Target odds: " + part(parts, 1),
                     16777045,
                     number,
                     1.1F,
                     List.of("Target odds", "Chance that one spawn attempt is this Pokémon.", "Attempts whose rarity bucket has no spawn here produce nothing.")
                  );
                  break;
               case "STRUCTURECHANCE":
                  this.addResultWrappedTextTooltip(
                     arrayList, "Target odds: " + part(parts, 1), 16777045, number, 1.1F, List.of("Actual odds depend on the biome and where you place the snack.")
                  );
                  break;
               case "RECIPE":
                  this.addResultWrapped(arrayList, "Use: " + part(parts, 1), 16755200, number, 1.1F, List.of());
                  break;
               case "CATCH":
                  this.addResultWrapped(arrayList, "Catch by: " + part(parts, 1), 8454016, number, 1.1F, List.of());
                  break;
               case "FISHROUTE":
                  arrayList.add(new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of()));
                  this.addResultWrapped(arrayList, "#" + part(parts, 1), 16777130, number);
                  break;
               case "FISHUSE":
                  String part = part(parts, 1);
                  List list = selectorsFromPart(part(parts, 2))
                     .stream()
                     .map(SnackCalculatorScreen::registeredItemStack)
                     .filter(item -> !item.isEmpty())
                     .toList();
                  this.addResultWrappedTooltipSpan(arrayList, "Use: Poké Bait + " + part, 16755200, number, 1.1F, part, list);
                  break;
               case "RATE":
                  this.addResultWrappedTextTooltip(
                     arrayList,
                     "Expect: " + part(parts, 1),
                     16777045,
                     number,
                     1.1F,
                     List.of("Expected target spawns", "Chance per attempt divided by the time between attempts.", "Real results vary a lot from snack to snack.")
                  );
                  break;
               case "ASSUME":
                  this.addResultWrapped(arrayList, part(parts, 1), 9474192, number);
                  break;
               case "BITE":
                  this.addResultWrapped(arrayList, "Bite speed: " + part(parts, 1), 10551200, number);
                  break;
               case "SHINY":
                  this.addResultWrapped(arrayList, "Shiny odds: " + part(parts, 1), 16777215, number);
                  break;
               case "ROUTE":
                  String part2 = part(parts, 1);
                  String cleanLegacyRouteSummary = cleanLegacyRouteSummary(part2);
                  List selectorsFromPart = selectorsFromPart(part(parts, 4));
                  String text2 = "";
                  if (!selectorsFromPart.isEmpty()) {
                     text2 = "Fluid: " + friendlySelectorSummary(selectorsFromPart);
                     cleanLegacyRouteSummary = !cleanLegacyRouteSummary.isBlank() && !"No extra conditions".equals(cleanLegacyRouteSummary) ? cleanLegacyRouteSummary + " • " + text2 : text2;
                  } else if (cleanLegacyRouteSummary.contains("Fluid: Water")) {
                     selectorsFromPart = List.of("minecraft:water");
                     text2 = "Fluid: Water";
                  } else if (cleanLegacyRouteSummary.contains("Fluid: Lava")) {
                     selectorsFromPart = List.of("minecraft:lava");
                     text2 = "Fluid: Lava";
                  }

                  List fluidSourceTooltip = this.fluidSourceTooltip(selectorsFromPart);
                  if (fluidSourceTooltip.isEmpty()) {
                     this.addResultWrapped(arrayList, "Conditions: " + cleanLegacyRouteSummary, 14737632, number, 1.1F, List.of());
                  } else {
                     this.addResultWrappedTooltipSpan(arrayList, "Conditions: " + cleanLegacyRouteSummary, 14737632, number, 1.1F, text2, fluidSourceTooltip);
                  }

                  List selectorsFromPart2 = selectorsFromPart(part(parts, 2));
                  if (!selectorsFromPart2.isEmpty()) {
                     this.addResultWrapped(arrayList, "On: " + friendlySelectorSummary(selectorsFromPart2), 12114104, number, 1.0F, this.selectorTooltip(selectorsFromPart2, true));
                  }

                  List list2 = selectorsFromPart(part(parts, 3));
                  if (!list2.isEmpty()) {
                     this.addResultWrapped(arrayList, "Near: " + friendlySelectorSummary(list2), 12114175, number, 1.0F, this.selectorTooltip(list2, false));
                  }

                  String value2 = part(parts, 5);
                  if (!value2.isBlank()) {
                     this.addResultWrappedTextTooltip(
                        arrayList,
                        "Better chance: " + value2,
                        8454016,
                        number,
                        1.0F,
                        List.of("This route is more common when these rules are true.", "The shown odds do not assume this boost.")
                     );
                  }

                  String part3 = part(parts, 6);
                  if (!part3.isBlank()) {
                     this.addResultWrappedTextTooltip(
                        arrayList,
                        "Lower chance: " + part3,
                        16755200,
                        number,
                        1.0F,
                        List.of("This route is less common when these rules are true.")
                     );
                  }
                  break;
               case "FORMNOTE":
                  this.addResultWrapped(arrayList, part(parts, 1), 16755455, number);
                  break;
               case "HEADER":
                  arrayList.add(new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of()));
                  this.addResultWrapped(arrayList, part(parts, 1) + ":", 16777215, number);
                  break;
               case "ALT":
                  String text3 = "#" + part(parts, 1) + "  " + part(parts, 2) + "  •  " + part(parts, 3);
                  String value3 = !part(parts, 6).isBlank()
                     ? String.join("\u001f", part(parts, 1), part(parts, 5), part(parts, 6))
                     : null;
                  this.addResultWrappedAction(arrayList, text3, 16777130, number, value3);
                  this.addResultWrapped(arrayList, "   " + part(parts, 4), 14211288, number);
                  break;
               case "STALE":
                  this.addResultWrapped(arrayList, "⚠ " + part(parts, 1), 16755200, number);
                  break;
               case "SPAWN":
                  this.addResultWrapped(arrayList, "#" + part(parts, 1) + "  " + part(parts, 2) + "  " + part(parts, 3), 15263976, number);
                  break;
               case "NOTE":
                  this.addResultWrapped(arrayList, part(parts, 1), 13158600, number);
                  break;
               default:
                  this.addResultWrapped(arrayList, value, 15263976, number);
            }
         }
      }

      return arrayList;
   }

   private static String part(String[] texts, int number) {
      return number >= 0 && number < texts.length ? texts[number] : "";
   }

   private void addResultWrapped(List<SnackCalculatorScreen.ResultVisualLine> resultVisualLines, String value, int number, int number2) {
      this.addResultWrapped(resultVisualLines, value, number, number2, 1.0F, List.of());
   }

   private void addResultWrapped(List<SnackCalculatorScreen.ResultVisualLine> resultVisualLines, String value, int number, int number2, float amount, List<ItemStack> stacks) {
      int max = Math.max(12, (int)Math.floor((double)number2 / Math.max(0.1F, amount)));

      for (String text2 : this.wrapToPixelWidth(value == null ? "" : value, max)) {
         resultVisualLines.add(new SnackCalculatorScreen.ResultVisualLine(text2, number, amount, stacks == null ? List.of() : stacks));
      }
   }

   private void addResultWrappedTextTooltip(List<SnackCalculatorScreen.ResultVisualLine> resultVisualLines, String value, int number, int number2, float amount, List<String> texts) {
      int max = Math.max(12, (int)Math.floor((double)number2 / Math.max(0.1F, amount)));

      for (String text2 : this.wrapToPixelWidth(value == null ? "" : value, max)) {
         resultVisualLines.add(new SnackCalculatorScreen.ResultVisualLine(text2, number, amount, List.of(), -1, -1, texts == null ? List.of() : List.copyOf(texts), null, -1, -1));
      }
   }

   private void addResultWrappedAction(List<SnackCalculatorScreen.ResultVisualLine> resultVisualLines, String value, int number, int number2, String text2) {
      String value2 = value == null ? "" : value;
      int index = value2.indexOf(32);
      String text3 = index < 0 ? value2 : value2.substring(0, index);
      boolean flag = false;

      for (String value3 : this.wrapToPixelWidth(value2, Math.max(12, number2))) {
         int number3 = text2 != null && !flag && !text3.isEmpty() ? value3.indexOf(text3) : -1;
         int number4 = number3 < 0 ? -1 : number3 + text3.length();
         if (number3 >= 0) {
            flag = true;
         }

         List list = number3 < 0 ? List.of() : List.of("Click the number to use this alternative.");
         resultVisualLines.add(new SnackCalculatorScreen.ResultVisualLine(value3, number, 1.0F, List.of(), -1, -1, list, number3 < 0 ? null : text2, number3, number4));
      }
   }

   private void addResultWrappedTooltipSpan(
      List<SnackCalculatorScreen.ResultVisualLine> resultVisualLines, String value, int number, int number2, float amount, String text2, List<ItemStack> stacks
   ) {
      int max = Math.max(12, (int)Math.floor((double)number2 / Math.max(0.1F, amount)));

      for (String value2 : this.wrapToPixelWidth(value == null ? "" : value, max)) {
         int number3 = text2 == null ? -1 : value2.indexOf(text2);
         int value3 = number3 < 0 ? -1 : number3 + text2.length();
         resultVisualLines.add(new SnackCalculatorScreen.ResultVisualLine(value2, number, amount, number3 < 0 ? List.of() : stacks, number3, value3));
      }
   }

   private static String cleanLegacyRouteSummary(String value) {
      return value != null && !value.isBlank()
         ? Arrays.stream(value.split(" \\u2022 "))
            .filter(item -> !item.startsWith("On: ") && !item.startsWith("Near: "))
            .map(SnackCalculatorScreen::friendlyRequirement)
            .collect(Collectors.joining(" • "))
         : "No extra conditions";
   }

   private int resultsVisibleLineCount() {
      return Math.max(1, (this.resultsHeight - 14) / 12);
   }

   private int resultsMaxScrollOffset() {
      int max = Math.max(20, this.resultsWidth - 22);
      return Math.max(0, this.resultVisualLines(max).size() - this.resultsVisibleLineCount());
   }

   private boolean resultsOnScrollbar(double amount, double value) {
      int number = this.resultsX + this.resultsWidth - 5;
      return amount >= number && amount <= number + 4 && value >= this.resultsY + 4 && value <= this.resultsY + this.resultsHeight - 4;
   }

   private int resultsThumbHeight() {
      int max = Math.max(1, this.resultsHeight - 8);
      int number = Math.max(1, this.resultVisualLines(Math.max(20, this.resultsWidth - 22)).size());
      return Math.max(18, Math.min(max, (int)Math.round(max * ((double)this.resultsVisibleLineCount() / number))));
   }

   private void setResultsScrollFromMouse(double amount) {
      int resultsMaxScrollOffset = this.resultsMaxScrollOffset();
      if (resultsMaxScrollOffset > 0) {
         int max = Math.max(1, this.resultsHeight - 8);
         int resultsThumbHeight = this.resultsThumbHeight();
         double value = (amount - (this.resultsY + 4) - resultsThumbHeight / 2.0) / Math.max(1.0, max - resultsThumbHeight);
         this.resultsScrollOffset = (int)Math.round(Math.max(0.0, Math.min(1.0, value)) * resultsMaxScrollOffset);
      }
   }

   private boolean mainPokemonOnScrollbar(double amount, double value) {
      int number = this.pokemonGridX + this.pokemonGridWidth + 2;
      return amount >= number && amount <= number + 4 && value >= this.pokemonGridTop && value <= this.pokemonGridBottom;
   }

   private int mainPokemonThumbHeight() {
      int max = Math.max(1, this.pokemonGridBottom - this.pokemonGridTop);
      int total = this.pokemonLayoutRows.stream().mapToInt(SnackCalculatorScreen.PokemonLayoutRow::height).sum();
      return total <= 0 ? max : Math.max(16, Math.min(max, (int)Math.round(max * ((double)max / total))));
   }

   private void setMainPokemonScrollFromMouse(double amount) {
      int mainPokemonMaxScrollPixels = this.mainPokemonMaxScrollPixels();
      if (mainPokemonMaxScrollPixels > 0) {
         int max = Math.max(1, this.pokemonGridBottom - this.pokemonGridTop);
         int mainPokemonThumbHeight = this.mainPokemonThumbHeight();
         double value = Math.max(1, max - mainPokemonThumbHeight);
         double amount2 = (amount - this.pokemonGridTop - mainPokemonThumbHeight / 2.0) / value;
         this.pokemonScrollPixels = Math.max(0.0, Math.min(1.0, amount2)) * mainPokemonMaxScrollPixels;
         this.pokemonScrollTarget = this.pokemonScrollPixels;
         this.updatePokemonLowerControlsPosition();
      }
   }

   private void selectPokemon(SpeciesInfo species) {
      this.selectedPokemon = species;
      this.selectedSpawnForm = null;
      this.refreshAvailableBiomes();
      if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
         this.selectedBiomeId = null;
      }

      this.statusLine = species.displayName() + " • " + this.availableBiomes.size() + " viable biome(s)";
      this.outputLines = List.of(
         "Click Calculate best PokéSnack to auto-fill the best seasonings and biome.", "Or pick seasonings manually and simulate them in a biome."
      );
      this.resultsScrollOffset = 0;
      this.refreshButtonLabels();
      this.rebuildMainPokemonFilter();
   }

   private void openBiomePicker() {
      MinecraftClient instance = MinecraftClient.getInstance();
      if (instance.world == null) {
         this.statusLine = "Join a world/server first so the synced biome registry is available.";
      } else {
         if (this.availableBiomes.isEmpty()) {
            this.refreshAvailableBiomes();
         }

         instance.setScreen(new BiomeSelectionScreen(this, this.availableBiomes, this.selectedBiomeId, this::selectBiome));
      }
   }

   private void selectBiome(String value) {
      this.selectedBiomeId = value;
      this.statusLine = "Selected biome: " + BiomeCatalog.friendlyName(value);
      this.showTargetRequirements();
      this.resultsScrollOffset = 0;
      this.refreshButtonLabels();
   }

   private void refreshAvailableBiomes() {
      InlineFormDropdown.ensureSelectedForm(this);
      MinecraftClient instance = MinecraftClient.getInstance();
      if (instance.world == null) {
         this.availableBiomes = List.of();
      } else {
         if (this.selectedPokemon != null
            && this.selectedSpawnForm != null
            && !this.allFormChoices(this.selectedPokemon).stream().anyMatch(formSelectionScreenFormOption -> formKeysMatch(formSelectionScreenFormOption.key(), this.selectedSpawnForm))) {
            this.selectedSpawnForm = null;
         }

         BiomeLookup biomeLookup = BiomeLookup.of(instance.world.getRegistryManager().get(RegistryKeys.BIOME));
         this.availableBiomes = this.selectedPokemon == null
            ? BiomeCatalog.naturallySupportedBiomeIds(biomeLookup, DataIndex.get())
            : BiomeCatalog.possibleBiomesForSpecies(biomeLookup, DataIndex.get(), this.selectedPokemon, this.selectedSpawnFilter(), MenuStateStore.practicalHabitats());
      }
   }

   private void useCurrentBiome() {
      MinecraftClient instance = MinecraftClient.getInstance();
      if (instance.world != null && instance.player != null) {
         Optional key = instance.world.getBiome(instance.player.getBlockPos()).getKey();
         if (!key.isEmpty()) {
            String value = ((RegistryKey)key.get()).getValue().toString();
            if (this.selectedPokemon != null && !this.availableBiomes.contains(value)) {
               this.statusLine = this.selectedPokemon.displayName() + " has no viable Poké Snack spawn route in your current biome.";
            } else {
               this.selectedBiomeId = value;
               this.statusLine = "Using current biome: " + BiomeCatalog.friendlyName(value);
               this.showTargetRequirements();
               this.resultsScrollOffset = 0;
               this.refreshButtonLabels();
            }
         }
      } else {
         this.statusLine = "Join a world/server first.";
      }
   }

   private void openSeasoningPicker(int number) {
      MinecraftClient.getInstance().setScreen(new SeasoningSelectionScreen(this, this.selected[number], item -> {
         this.selected[number] = item;
         this.refreshButtonLabels();
         this.saveRememberedState();
      }));
   }

   private List<Seasoning> currentSeasoningSignature() {
      return List.copyOf(Arrays.asList((Seasoning[])this.selected.clone()));
   }

   private boolean hasComputedResults() {
      return this.outputLines
         .stream()
         .anyMatch(item -> item != null && (item.startsWith("CHANCE|") || item.startsWith("STRUCTURECHANCE|") || item.startsWith("SPAWN|")));
   }

   private void rememberCurrentResultIngredients() {
      this.resultSeasoningSignature = this.currentSeasoningSignature();
   }

   private void invalidateResultsForInputChange() {
      if (!this.resultSeasoningSignature.isEmpty()
         && !this.resultSeasoningSignature.equals(this.currentSeasoningSignature())
         && this.hasComputedResults()
         && !this.outputLines.stream().anyMatch(item -> item != null && item.startsWith("STALE|"))) {
         ArrayList arrayList = new ArrayList();
         arrayList.add("STALE|Ingredients changed — simulate or calculate again to update these results.");
         arrayList.addAll(this.outputLines);
         this.outputLines = List.copyOf(arrayList);
         this.statusLine = "Results are out of date";
         this.resultsScrollOffset = 0;
      }
   }

   private void applyAlternativeAction(String value) {
      if (value != null && !value.isBlank()) {
         String[] parts = value.split("\u001f", -1);
         if (parts.length >= 3) {
            String text2 = parts[0];
            String value2 = parts[1];
            boolean keepBiome = value2.isBlank();
            if (!keepBiome && !this.availableBiomes.contains(value2)) {
               this.refreshAvailableBiomes();
            }

            if (!keepBiome && !this.availableBiomes.contains(value2)) {
               this.statusLine = "That alternative's biome is no longer available. Recalculate to refresh the results.";
            } else {
               Seasoning[] seasonings = new Seasoning[]{Seasoning.NONE, Seasoning.NONE, Seasoning.NONE};
               String[] texts = parts[2].split(",", -1);

               for (int i = 0; i < Math.min(seasonings.length, texts.length); i++) {
                  try {
                     seasonings[i] = java.util.Objects.requireNonNullElse(Seasoning.find(texts[i]), Seasoning.NONE);
                  } catch (IllegalArgumentException error) {
                     seasonings[i] = Seasoning.NONE;
                  }
               }

               if (!keepBiome) {
                  this.selectedBiomeId = value2;
               }

               System.arraycopy(seasonings, 0, this.selected, 0, this.selected.length);
               this.rememberCurrentResultIngredients();
               this.outputLines = this.outputLines.stream().filter(item -> item == null || !item.startsWith("STALE|")).toList();
               this.statusLine = keepBiome
                  ? "Applied snack #" + text2 + " • Simulate here again to see its spawns"
                  : "Applied alternative #" + text2 + " • " + BiomeCatalog.friendlyName(value2);
               this.refreshButtonLabels();
               this.saveRememberedState();
            }
         }
      }
   }

   private void giveSelectedSnack() {
      PokeSnackGiver.GiveResult giveSelected = PokeSnackGiver.giveSelected(MinecraftClient.getInstance(), this.selected, this.giveAmount);
      this.statusLine = giveSelected.message();
      this.saveRememberedState();
      this.refreshGiveControls();
   }

   private void copySelectedSnackItem() {
      PokeSnackGiver.GiveResult copySelectedItemArgument = PokeSnackGiver.copySelectedItemArgument(MinecraftClient.getInstance(), this.selected);
      this.statusLine = copySelectedItemArgument.message();
      this.saveRememberedState();
   }

   private void changeGiveAmount(int number) {
      this.giveAmount = Math.max(1, Math.min(64, this.giveAmount + number));
      this.refreshGiveControls();
      this.saveRememberedState();
   }

   private void setGiveAmount(int number) {
      this.giveAmount = Math.max(1, Math.min(64, number));
      if (this.giveAmountField != null) {
         this.giveAmountField.setText(String.valueOf(this.giveAmount));
      }

      this.refreshGiveControls();
      this.saveRememberedState();
   }

   private void commitGiveAmountField() {
      if (this.giveAmountField != null) {
         String value = this.giveAmountField.getText().replaceAll("[^0-9]", "");
         int number = 1;
         if (!value.isBlank()) {
            try {
               number = Integer.parseInt(value);
            } catch (NumberFormatException error) {
               number = 1;
            }
         }

         this.giveAmount = Math.max(1, Math.min(64, number));
         this.giveAmountField.setText(String.valueOf(this.giveAmount));
         this.refreshGiveControls();
         this.saveRememberedState();
      }
   }

   private void onGiveAmountTyped(String value) {
      if (value == null) {
         value = "";
      }

      String text2;
      if (!(text2 = value.replaceAll("[^0-9]", "")).equals(value) && this.giveAmountField != null) {
         this.giveAmountField.setText(text2);
      } else if (!text2.isBlank()) {
         try {
            int number = Integer.parseInt(text2);
            this.giveAmount = Math.max(1, Math.min(64, number));
            this.refreshGiveControls();
            this.saveRememberedState();
         } catch (NumberFormatException error) {
         }
      }
   }

   private Optional<BiomeMatcher> resolveBiome() {
      MinecraftClient instance = MinecraftClient.getInstance();
      if (instance.world == null) {
         this.statusLine = "Join a world/server first.";
         return Optional.empty();
      }

      if (this.selectedBiomeId != null && !this.selectedBiomeId.isBlank()) {
         BiomeLookup biomeLookup = BiomeLookup.of(instance.world.getRegistryManager().get(RegistryKeys.BIOME));
         Optional optional = BiomeMatcher.create(biomeLookup, this.selectedBiomeId);
         if (optional.isEmpty()) {
            this.statusLine = "Biome is no longer present in the synced registry: " + this.selectedBiomeId;
         }

         return optional;
      } else {
         this.statusLine = "Select a biome first.";
         return Optional.empty();
      }
   }

   private void simulate() {
      Optional biome = this.resolveBiome();
      if (!biome.isEmpty()) {
         SpawnCalculator spawnCalculator = new SpawnCalculator(DataIndex.get());
         List<Seasoning> list = Arrays.asList(this.selected.clone());
         SpawnEnvironmentProfile profile = null;
         SpawnCalculator.SimulationResult simulation;
         if (this.selectedPokemon != null) {
            SpawnCalculator.TargetedSimulationResult simulateForTarget = spawnCalculator.simulateForTarget(
               (BiomeMatcher)biome.get(), list, this.selectedPokemon.key(), this.selectedSpawnFilter(), MenuStateStore.practicalHabitats()
            );
            simulation = simulateForTarget.simulation();
            profile = simulateForTarget.profile();
         } else {
            simulation = spawnCalculator.simulate((BiomeMatcher)biome.get(), list);
         }

         if (simulation == null) {
            this.outputLines = List.of("No viable Poké Snack spawn route was found for this Pokémon in the selected biome.");
            this.statusLine = "No condition-compatible spawn route.";
         } else {
            List<String> arrayList = new ArrayList<>();
            arrayList.add("HEADER|Simulation");
            arrayList.add("BIOME|" + BiomeCatalog.friendlyName(this.selectedBiomeId));
            if (this.selectedPokemon != null) {
               arrayList.add("TARGET|" + this.selectedTargetDisplayName());
            }

            if (profile != null) {
               arrayList.add(this.routeOutputLine(profile.targetEntry));
            }

            arrayList.add("HEADER|Likely spawns");

            for (int i = 0; i < Math.min(20, simulation.results().size()); i++) {
               SpawnCalculator.SpeciesChance speciesChance = simulation.results().get(i);
               arrayList.add(String.format(Locale.ROOT, "SPAWN|%d|%.2f%%|%s", i + 1, speciesChance.chance() * 100.0, speciesChance.displayName()));
            }

            if (simulation.results().isEmpty()) {
               arrayList.add("NOTE|No condition-compatible local spawn entries were found.");
            }

            if (simulation.emptyAttemptChance() > 0.0) {
               arrayList.add(String.format(Locale.ROOT, "SPAWN|-|%.2f%%|Nothing (rarity bucket with no spawn here)", simulation.emptyAttemptChance() * 100.0));
            }

            arrayList.add("HEADER|This snack");
            if (this.selectedPokemon != null) {
               arrayList.addAll(snackOutcomeLines(list, simulation.chanceOf(this.selectedPokemon.key()), MenuStateStore.maximizeShinyChance()));
            } else {
               snackOutcomeLines(list, 0.0, MenuStateStore.maximizeShinyChance()).stream().filter(line -> !line.startsWith("CHANCE|")).forEach(arrayList::add);
            }

            arrayList.add("ASSUME|" + BIOME_MODEL_ASSUMPTIONS);

            this.outputLines = List.copyOf(arrayList);
            this.statusLine = profile == null
               ? "Simulation ready"
               : "Simulation ready • " + simulation.conditionFilteredSpawnEntries() + " incompatible entries filtered";
            this.rememberCurrentResultIngredients();
            this.resultsScrollOffset = 0;
         }
      }
   }

   private void calculateBestPokeSnack() {
      if (this.calculating) {
         return;
      }

      if (this.selectedPokemon == null) {
         this.statusLine = "Select a Pokémon first.";
         return;
      }

      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world == null) {
         this.statusLine = "Join a world/server first so the synced biome registry is available.";
         return;
      }

      String pokemonKey = this.selectedPokemon.key();
      String targetName = this.selectedTargetDisplayName();
      DataIndex index = DataIndex.get();
      StructureSelectorPolicy.logAudit(index);
      BiomeLookup biomeLookup = BiomeLookup.of(client.world.getRegistryManager().get(RegistryKeys.BIOME));
      boolean onlyOwned = MenuStateStore.onlyOwnedIngredients();
      RecipeCandidates.Options options = new RecipeCandidates.Options(
         MenuStateStore.practicalHabitats(),
         MenuStateStore.maximizeShinyChance(),
         MenuStateStore.excludedIngredients(),
         onlyOwned ? this.ownedIngredientIds() : null
      );
      String spawnFilter = this.selectedSpawnFilter();
      List<SpawnEntry> routes = index.spawnsForSpecies(pokemonKey, spawnFilter);
      List<SpawnEntry> fishingRoutes = routes.stream().filter(SpawnEntry::isFishingRoute).toList();
      if (!routes.isEmpty() && fishingRoutes.size() == routes.size()) {
         this.showFishingOnlyRoutes(targetName, pokemonKey, fishingRoutes);
         return;
      }

      this.calculating = true;
      this.statusLine = "Searching all viable biomes for the best " + (options.shinyMode() ? "shiny-boosting " : "") + "PokéSnack for " + targetName + "...";
      this.outputLines = List.of("NOTE|Searching viable biomes and recipes...", "NOTE|The best seasonings and biome will be filled automatically.");
      this.resultsScrollOffset = 0;
      this.refreshButtonLabels();
      CompletableFuture.supplyAsync(() -> {
         BestPokeSnackOptimizer.OptimizationResult biomeResult = new BestPokeSnackOptimizer(index).optimizeAllBiomes(biomeLookup, pokemonKey, spawnFilter, 10, options);
         StructureEstimateOptimizer.Result structureEstimate = null;
         if (biomeResult.combinations().isEmpty() || biomeResult.combinations().get(0).chance() <= 0.0) {
            structureEstimate = new StructureEstimateOptimizer(index).optimize(biomeLookup, pokemonKey, spawnFilter, options);
         }

         return new SnackCalculatorScreen.BestCalculation(biomeResult, structureEstimate);
      }, OPTIMIZER_EXECUTOR).whenComplete((calculation, error) -> MinecraftClient.getInstance().execute(() -> {
         this.calculating = false;
         if (error != null) {
            this.statusLine = "Calculation failed: " + error.getClass().getSimpleName();
            this.outputLines = List.of(error.getMessage() == null ? "Unknown calculation error." : error.getMessage());
            this.refreshButtonLabels();
            return;
         }

         List<String> lines = new ArrayList<>();
         BestPokeSnackOptimizer.OptimizationResult biomeResult = calculation.biomeResult();
         if (!biomeResult.combinations().isEmpty() && biomeResult.combinations().get(0).chance() > 0.0) {
            this.showBiomeResult(lines, biomeResult, targetName, pokemonKey, options);
         } else {
            this.showStructureResult(lines, calculation.structureEstimate(), targetName, pokemonKey, options);
         }

         if (onlyOwned && options.onlyItems().isEmpty()) {
            lines.add("NOTE|\"Only ingredients I own\" is on, but none were found in your inventory or Tom's storage.");
         }

         this.outputLines = List.copyOf(lines);
         this.resultsScrollOffset = 0;
         this.refreshButtonLabels();
         this.saveRememberedState();
      }));
   }

   private void showBiomeResult(
      List<String> lines, BestPokeSnackOptimizer.OptimizationResult result, String targetName, String pokemonKey, RecipeCandidates.Options options
   ) {
      BestPokeSnackOptimizer.GlobalCombinationResult best = result.combinations().get(0);
      this.selectedBiomeId = best.biomeId();
      Arrays.fill(this.selected, Seasoning.NONE);
      for (int i = 0; i < Math.min(this.selected.length, best.seasonings().size()); i++) {
         this.selected[i] = best.seasonings().get(i);
      }

      this.rememberCurrentResultIngredients();
      lines.add("TARGET|" + targetName);
      lines.add("BIOME|" + BiomeCatalog.friendlyName(best.biomeId()));
      lines.add("RECIPE|" + comboText(best.seasonings()));
      lines.addAll(snackOutcomeLines(best.seasonings(), best.chance(), options.shinyMode()));
      long ingredientCount = best.seasonings().stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).count();
      if (ingredientCount == 1L) {
         lines.add("NOTE|One seasoning is best here. Adding more would not help.");
      } else if (ingredientCount == 2L) {
         lines.add("NOTE|Two seasonings are best here. A third would not help.");
      }

      for (int i = 0; i < result.combinations().size(); i++) {
         BestPokeSnackOptimizer.GlobalCombinationResult combination = result.combinations().get(i);
         SessionDiagnostics.event(
            "optimizer-result",
            String.format(
               Locale.ROOT,
               "pokemon=%s rank=%d chance=%.4f%% perHour=%.3f biome=%s recipe=%s habitatRank=%d %s",
               pokemonKey,
               i + 1,
               combination.chance() * 100.0,
               combination.spawnsPerHour(),
               combination.biomeId(),
               recipeIds(combination.seasonings()),
               combination.habitatRank(),
               options.cacheKey()
            )
         );
      }

      if (this.selectedSpawnForm != null && this.selectedSpawnFilter() == null) {
         lines.add("FORMNOTE|Selected form uses the species' shared spawn pool in the installed data.");
      }

      lines.add(this.routeOutputLineForSummary(best.routeSummary(), best.habitatRank()));
      lines.add("ASSUME|" + BIOME_MODEL_ASSUMPTIONS);
      if (result.combinations().size() > 1) {
         lines.add("HEADER|Alternatives");
         for (int i = 1; i < result.combinations().size(); i++) {
            BestPokeSnackOptimizer.GlobalCombinationResult combination = result.combinations().get(i);
            lines.add(String.format(
               Locale.ROOT,
               "ALT|%d|%s|%s|%s|%s|%s",
               i + 1,
               rateText(combination.spawnsPerHour(), options.shinyMode()),
               BiomeCatalog.friendlyName(combination.biomeId()),
               comboText(combination.seasonings()) + String.format(Locale.ROOT, " • %.2f%% per attempt", combination.chance() * 100.0),
               combination.biomeId(),
               recipeIds(combination.seasonings())
            ));
         }
      }

      this.statusLine = (options.shinyMode() ? "Best shiny-focused match found" : "Best match found")
         + " • " + result.biomeCount() + " biome(s) / " + result.preparedRouteCount() + " route(s) checked";
   }

   private void showStructureResult(
      List<String> lines, StructureEstimateOptimizer.Result estimate, String targetName, String pokemonKey, RecipeCandidates.Options options
   ) {
      String replacedIngredients = recipeIds(Arrays.asList(this.selected));
      Arrays.fill(this.selected, Seasoning.NONE);
      this.selectedBiomeId = null;
      this.resultSeasoningSignature = List.of();
      lines.add("TARGET|" + targetName);
      boolean estimated = estimate != null && estimate.available();
      List<SpawnEntry> structureRoutes = this.selectedStructureFallbackRoutes(estimated);
      if (structureRoutes.isEmpty()) {
         lines.add("NOTE|No condition-compatible PokéSnack route was found in the available biomes.");
         this.statusLine = "No viable route found";
         SessionDiagnostics.event("optimizer-no-result", "pokemon=" + pokemonKey + " recipe=not-calculated clearedIngredients=" + replacedIngredients + " " + options.cacheKey());
         return;
      }

      SpawnEntry route = structureRoutes.get(0);
      List<Seasoning> recipe = estimated ? estimate.recipe() : StructureSnackAdvisor.recommend(this.selectedPokemon, structureRoutes, options);
      for (int i = 0; i < Math.min(this.selected.length, recipe.size()); i++) {
         this.selected[i] = recipe.get(i);
      }

      this.rememberCurrentResultIngredients();
      lines.add("BIOME|" + structureDestination(structureRoutes));
      lines.add("RECIPE|" + comboText(recipe));
      lines.add("STRUCTURECHANCE|" + (estimated ? structureEstimateText(estimate) : "Varies by location"));
      List<String> outcome = snackOutcomeLines(recipe, estimated ? estimate.typicalChance() : 0.0, options.shinyMode());
      outcome.stream().filter(line -> !line.startsWith("CHANCE|") && (estimated || !line.startsWith("RATE|"))).forEach(lines::add);
      lines.add("NOTE|Place this snack inside the required structure.");
      lines.add(this.routeOutputLine(route));
      this.statusLine = estimated
         ? "Structure estimate ready • " + estimate.biomeCount() + " biome(s) checked"
         : "Structure recipe ready • exact odds vary by location";
      SessionDiagnostics.event(
         "structure-only-route",
         "pokemon=" + pokemonKey
            + " route=" + route.id
            + " structures=" + structureRoutes.stream().flatMap(entry -> entry.conditions.stream()).mapToInt(condition -> condition.structures.size()).sum()
            + " recipe=" + recipeIds(recipe)
            + (estimated
               ? String.format(
                  Locale.ROOT,
                  " estimateLow=%.4f%% estimateTypical=%.4f%% estimateHigh=%.4f%% estimateBiomes=%d",
                  estimate.lowChance() * 100.0,
                  estimate.typicalChance() * 100.0,
                  estimate.highChance() * 100.0,
                  estimate.biomeCount()
               )
               : " odds=location-dependent")
            + " replacedIngredients=" + replacedIngredients
            + " " + options.cacheKey()
      );
   }

   private void openStructurePicker() {
      MinecraftClient.getInstance().setScreen(new BiomeSelectionScreen(
         this, "structure", StructureChoices.from(DataIndex.get()), this.localStructure, StructureChoices::label, structure -> {
            this.localStructure = structure;
            this.statusLine = "Inside: " + StructureChoices.label(structure) + " • used by Simulate here";
            this.refreshButtonLabels();
         }
      ));
   }

   /**
    * Scans the 8-block zone around the looked-at spot (or the player's feet) and scores the selected snack there with
    * Cobblemon's own selection rules. With a Pokémon selected it also ranks the best snacks for that spot.
    */
   private void simulateHere() {
      MinecraftClient client = MinecraftClient.getInstance();
      if (this.calculating) {
         return;
      }

      if (client.world == null || client.player == null) {
         this.statusLine = "Join a world/server first.";
         return;
      }

      SnackConfig config = SnackConfig.current();
      ClientWorldScanner.Anchor anchor = ClientWorldScanner.anchor(client);
      WorldState world = new WorldState(
         client.world.getTimeOfDay(),
         client.world.getMoonPhase(),
         client.world.isRaining(),
         client.world.isThundering(),
         client.world.getRegistryKey().getValue().toString(),
         StructureChoices.NONE.equals(this.localStructure) ? Set.of() : Set.of(this.localStructure),
         false
      );
      ClientWorldScanner.Result capture = ClientWorldScanner.capture(client, anchor, world, config);
      if (capture.failure() != null) {
         this.statusLine = "Can't simulate here";
         this.outputLines = List.of("NOTE|" + capture.failure());
         this.resultsScrollOffset = 0;
         return;
      }

      int nearbyPokemon = ClientWorldScanner.nearbyPokemon(client, anchor.pos());
      DataIndex index = DataIndex.get();
      List<Seasoning> seasonings = List.copyOf(Arrays.asList(this.selected.clone()));
      String targetName = this.selectedPokemon == null ? null : this.selectedTargetDisplayName();
      List<SpawnEntry> targetEntries = this.selectedPokemon == null ? List.of() : index.spawnsForSpecies(this.selectedPokemon.key(), this.selectedSpawnFilter());
      boolean shinyMode = MenuStateStore.maximizeShinyChance();
      RecipeCandidates.Options options = new RecipeCandidates.Options(
         MenuStateStore.practicalHabitats(),
         shinyMode,
         MenuStateStore.excludedIngredients(),
         MenuStateStore.onlyOwnedIngredients() ? this.ownedIngredientIds() : null
      );
      this.calculating = true;
      this.statusLine = "Scanning the snack's surroundings...";
      this.refreshButtonLabels();
      CompletableFuture.supplyAsync(() -> {
         LocalSnapshot snapshot = capture.capture().resolve(false);
         // Every spot blocked by mobs: model the area as if they were gone, so the result still says what the snack does.
         LocalSnapshot modelled = snapshot.fullyBlocked() ? capture.capture().resolve(true) : snapshot;
         LocalSpawnModel model = LocalSpawnModel.build(index, modelled, config);
         LocalSpawnModel.Outcome current = model.evaluate(SnackRecipe.of(seasonings, config));
         List<LocalSpawnModel.RankedRecipe> best = targetName == null ? List.of() : model.rank(targetEntries, options, 5);
         return new SnackCalculatorScreen.LocalCalculation(snapshot, modelled, current, best);
      }, OPTIMIZER_EXECUTOR).whenComplete((calculation, error) -> client.execute(() -> {
         this.calculating = false;
         if (error != null) {
            this.statusLine = "Simulation failed: " + error.getClass().getSimpleName();
            this.outputLines = List.of(error.getMessage() == null ? "Unknown simulation error." : error.getMessage());
         } else {
            this.outputLines = List.copyOf(localResultLines(calculation, anchor, targetName, targetEntries, seasonings, shinyMode, nearbyPokemon, config));
            this.statusLine = calculation.snapshot().fullyBlocked()
               ? "Simulated here • all " + calculation.snapshot().blockedByEntities() + " spawn spots blocked by nearby mobs"
               : "Simulated here • " + calculation.snapshot().positions().size() + " spawn spots, " + calculation.current().bySpecies().size() + " species";
            this.rememberCurrentResultIngredients();
         }

         this.resultsScrollOffset = 0;
         this.refreshButtonLabels();
      }));
   }

   private List<String> localResultLines(
      SnackCalculatorScreen.LocalCalculation calculation,
      ClientWorldScanner.Anchor anchor,
      String targetName,
      List<SpawnEntry> targetEntries,
      List<Seasoning> seasonings,
      boolean shinyMode,
      int nearbyPokemon,
      SnackConfig config
   ) {
      LocalSnapshot snapshot = calculation.snapshot();
      LocalSnapshot modelled = calculation.modelled();
      boolean ifClear = modelled.ignoringEntities();
      LocalSpawnModel.Outcome current = calculation.current();
      List<String> lines = new ArrayList<>();
      lines.add("HEADER|Simulate here");
      String where = !anchor.virtualSnack() ? "the snack you're looking at" : anchor.fromCrosshair() ? "where a snack would go on the block you're looking at" : "at your feet";
      lines.add(String.format(Locale.ROOT, "NOTE|Snack at %d, %d, %d (%s)", snapshot.anchorX(), snapshot.anchorY(), snapshot.anchorZ(), where));
      int total = modelled.positions().size();
      if (total > 0) {
         lines.add("NOTE|Biomes in range: " + modelled.biomeCounts()
            .entrySet()
            .stream()
            .map(entry -> String.format(Locale.ROOT, "%s %.0f%%", BiomeCatalog.friendlyName(entry.getKey()), 100.0 * entry.getValue() / total))
            .collect(Collectors.joining(", ")));
      }

      String spots = snapshot.positionCounts().entrySet().stream().map(entry -> entry.getValue() + " " + entry.getKey().id()).collect(Collectors.joining(", "));
      lines.add("NOTE|Spawn spots: " + (spots.isEmpty() ? "none" : spots)
         + (snapshot.blockedByEntities() > 0 ? " • " + snapshot.blockedByEntities() + " blocked by nearby mobs" : ""));
      if (snapshot.blockedByEntities() > 0) {
         lines.add("NOTE|" + blockerText(snapshot, config));
      }

      lines.add("NOTE|Inside structure: " + StructureChoices.label(this.localStructure));
      int spawnCap = (int)Math.round(9 * Math.max(1.0, config.pokemonPerChunk()));
      if (nearbyPokemon >= spawnCap) {
         lines.add("NOTE|" + nearbyPokemon + " Pokémon are nearby. Snacks stop spawning while " + spawnCap + "+ wild Pokémon are within ~24 blocks (your own don't count).");
      }

      if (targetName != null) {
         lines.add("TARGET|" + targetName);
      }

      lines.add(ifClear ? "HEADER|Likely spawns once the mobs are gone" : "HEADER|Likely spawns with this snack");
      List<LocalSpawnModel.SpeciesChance> chances = current.bySpecies();
      for (int i = 0; i < Math.min(20, chances.size()); i++) {
         LocalSpawnModel.SpeciesChance chance = chances.get(i);
         lines.add(String.format(Locale.ROOT, "SPAWN|%d|%.2f%%|%s", i + 1, chance.chance() * 100.0, chance.displayName()));
      }

      if (chances.size() > 20) {
         lines.add("NOTE|+" + (chances.size() - 20) + " less likely species");
      }

      if (current.emptyChance() > 0.0) {
         lines.add(String.format(Locale.ROOT, "SPAWN|-|%.2f%%|Nothing (no spawn fits the rolled rarity here)", current.emptyChance() * 100.0));
      }

      if (chances.isEmpty()) {
         lines.add("NOTE|Nothing can spawn from a snack here" + (ifClear ? ", even with the mobs gone." : " right now."));
      }

      lines.add("HEADER|This snack");
      if (targetName != null) {
         lines.addAll(snackOutcomeLines(seasonings, current.chanceOf(targetEntries), shinyMode));
      } else {
         snackOutcomeLines(seasonings, 0.0, shinyMode).stream().filter(line -> !line.startsWith("CHANCE|")).forEach(lines::add);
      }

      if (targetName != null) {
         if (calculation.best().isEmpty()) {
            lines.add("NOTE|" + targetName + " can't spawn from a snack here" + (ifClear ? ", even with the mobs gone" : " right now")
               + ": none of its spawn routes fit this spot's biome, blocks, light, time, weather or structure.");
         } else {
            lines.add(ifClear ? "HEADER|Best snacks here once the mobs are gone (click to use)" : "HEADER|Best snacks here (click to use)");
            for (int i = 0; i < calculation.best().size(); i++) {
               LocalSpawnModel.RankedRecipe ranked = calculation.best().get(i);
               lines.add(String.format(
                  Locale.ROOT,
                  "ALT|%d|%s|%s|%s||%s",
                  i + 1,
                  rateText(ranked.perHour(), shinyMode),
                  comboText(ranked.seasonings()),
                  String.format(Locale.ROOT, "%.2f%% per attempt • nothing %.0f%% of attempts", ranked.chance() * 100.0, ranked.outcome().emptyChance() * 100.0),
                  recipeIds(ranked.seasonings()).isEmpty() ? "none" : recipeIds(ranked.seasonings())
               ));
            }
         }
      }

      lines.add("ASSUME|" + LOCAL_MODEL_NOTES);
      return lines;
   }

   /** Explains Cobblemon's entity gap and names the mobs to move, kill or recall. */
   private static String blockerText(LocalSnapshot snapshot, SnackConfig config) {
      List<LocalSnapshot.Blocker> blockers = snapshot.blockers();
      String names = blockers.stream()
         .limit(5)
         .map(blocker -> String.format(Locale.ROOT, "%s %.0f m (%d)", blocker.name(), blocker.distance(), blocker.spots()))
         .collect(Collectors.joining(", "));
      String more = blockers.size() > 5 ? " +" + (blockers.size() - 5) + " more" : "";
      String lead = snapshot.fullyBlocked()
         ? "Nothing can spawn until these mobs leave: "
         : "Some spots are blocked: ";
      return String.format(
         Locale.ROOT,
         "%sCobblemon skips spawn spots within %.0f blocks of any mob (minimumDistanceBetweenEntities in Cobblemon's main.json). Blocking, by distance from the snack and spots blocked: %s%s. Your own sent-out Pokémon count too; other players count if you're the nearest player.",
         lead,
         config.minimumDistanceBetweenEntities(),
         names,
         more
      );
   }

   /** What Simulate here can't see; shown under every local result. */
   private static final String LOCAL_MODEL_NOTES =
      "Uses what your client sees right now: blocks, light, time, weather, biomes and nearby mobs. It can't see structures (set Inside if the snack is in one) or slime chunks, and ignores Saccharine logs, incense and habitat blocks. A snack only spawns with a player within 64 blocks and its chunk loaded.";

   /** What the biome model assumes; shown under every biome result. */
   private static final String BIOME_MODEL_ASSUMPTIONS =
      "Assumes the snack sits fully inside this biome, only this route's spawn spot type is nearby (e.g. no water for a land route), no special blocks are nearby (iron blocks, pyramid blocks), it is not in a structure, a player stays within 64 blocks, and randomTickSpeed is 3.";

   /** Result lines for a snack: chance per attempt, expected rate, attempt interval and shiny odds. */
   private static List<String> snackOutcomeLines(List<Seasoning> seasonings, double chancePerAttempt, boolean shinyMode) {
      List<String> lines = new ArrayList<>();
      double seconds = Seasoning.secondsBetweenAttempts(seasonings);
      double shinyChance = Seasoning.shinyChance(seasonings);
      lines.add(String.format(Locale.ROOT, "CHANCE|%.2f%% per spawn attempt", chancePerAttempt * 100.0));
      if (chancePerAttempt > 0.0 && seconds > 0.0) {
         double perHour = chancePerAttempt * 3600.0 / seconds;
         lines.add("RATE|" + rateText(perHour, false) + (shinyMode ? " • shiny: " + rateText(perHour * shinyChance, true) : ""));
      }

      double speedup = Seasoning.biteSpeedup(seasonings);
      lines.add("BITE|One attempt every " + durationText(seconds) + (speedup > 0.0 ? String.format(Locale.ROOT, " (%.0f%% faster)", speedup * 100.0) : ""));
      if (Seasoning.hasIneffectiveBiteEffects(seasonings)) {
        lines.add("NOTE|Bite-time effects under 50% (e.g. Oran Berry, Glow Berries) don't shorten the wait in Cobblemon, and they dilute stronger ones in the same snack.");
      }

      double multiplier = Seasoning.shinyMultiplier(seasonings);
      if (shinyMode || multiplier > 1.0001) {
         lines.add(String.format(Locale.ROOT, "SHINY|1 in %.0f per spawn (×%.1f)", shinyChance <= 0.0 ? 0.0 : 1.0 / shinyChance, multiplier));
      }

      return lines;
   }

   /** "about 1 every 12 min (5.0 per hour)". */
   private static String rateText(double perHour, boolean shiny) {
      if (perHour <= 0.0) {
         return "never";
      }

      String every = durationText(3600.0 / perHour);
      return perHour >= 0.1
         ? String.format(Locale.ROOT, "about 1 every %s (%.1f per hour)", every, perHour)
         : "about 1 every " + every;
   }

   private static String durationText(double seconds) {
      if (seconds < 90.0) {
         return String.format(Locale.ROOT, "%.0f s", seconds);
      } else if (seconds < 5400.0) {
         return String.format(Locale.ROOT, "%.0f min", seconds / 60.0);
      } else if (seconds < 172800.0) {
         return String.format(Locale.ROOT, "%.1f h", seconds / 3600.0);
      } else {
         return String.format(Locale.ROOT, "%.0f days", seconds / 86400.0);
      }
   }

   private static String recipeIds(List<Seasoning> seasonings) {
      return seasonings.stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).map(Seasoning::name).collect(Collectors.joining(","));
   }

   /** Ingredient item ids in the player's inventory and, when opened from a terminal, in Tom's storage. */
   private Set<String> ownedIngredientIds() {
      Set<String> itemIds = new LinkedHashSet<>();
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.player != null) {
         for (int slot = 0; slot < client.player.getInventory().size(); slot++) {
            ItemStack stack = client.player.getInventory().getStack(slot);
            if (!stack.isEmpty()) {
               itemIds.add(Registries.ITEM.getId(stack.getItem()).toString());
            }
         }
      }

      itemIds.addAll(TomStorageBridge.storedItemIds(this));
      return itemIds;
   }

   private void showFishingOnlyRoutes(String value, String text2, List<SpawnEntry> entries) {
      String value2 = Arrays.stream(this.selected).filter(item -> item != null && item != Seasoning.NONE).map(Seasoning::name).collect(Collectors.joining(","));
      Arrays.fill(this.selected, Seasoning.NONE);
      this.resultSeasoningSignature = List.of();
      ArrayList arrayList = new ArrayList();
      arrayList.add("TARGET|" + value);
      arrayList.add("CATCH|Fishing");
      arrayList.add("NOTE|PokéSnacks do not affect fishing. Seasonings cleared.");

      for (int i = 0; i < entries.size(); i++) {
         SpawnEntry entry = (SpawnEntry)entries.get(i);
         arrayList.add("FISHROUTE|" + (i + 1));
         arrayList.add(FishingRoutePresentation.useOutputLine(entry));
         arrayList.add(this.fishingConditionsOutputLine(entry));
      }

      this.outputLines = List.copyOf(arrayList);
      this.statusLine = "Fishing route found";
      this.resultsScrollOffset = 0;
      SessionDiagnostics.event(
         "fishing-only-route",
         "pokemon="
            + text2
            + " routes="
            + entries.size()
            + " rods="
            + entries.stream().flatMap(entry -> entry.conditions.stream()).flatMap(condition -> condition.rodTypes.stream()).distinct().collect(Collectors.joining(","))
            + " clearedIngredients="
            + value2
      );
      this.refreshButtonLabels();
      this.saveRememberedState();
   }

   private void showTargetRequirements() {
      if (this.selectedPokemon != null && this.selectedBiomeId != null) {
         Optional biome = this.resolveBiome();
         if (!biome.isEmpty()) {
            List list = DataIndex.get()
               .spawnsForSpecies(this.selectedPokemon.key(), this.selectedSpawnFilter())
               .stream()
               .filter(entry -> !entry.isFishingRoute())
               .filter(StructureSelectorPolicy::routeIsAvailable)
               .filter(((BiomeMatcher)biome.get())::satisfiesEntryBiome)
               .filter(entry -> HabitatPolicy.allows((BiomeMatcher)biome.get(), entry, MenuStateStore.practicalHabitats()))
               .toList();
            ArrayList arrayList = new ArrayList();
            arrayList.add("HEADER|Spawn requirements");

            for (int i = 0; i < Math.min(4, list.size()); i++) {
               SpawnEntry entry = (SpawnEntry)list.get(i);
               arrayList.add(this.routeOutputLine(entry));
            }

            if (list.size() > 4) {
               arrayList.add("+ " + (list.size() - 4) + " more spawn route(s)");
            }

            if (list.isEmpty()) {
               arrayList.add("No placed-snack route matches this biome.");
            }

            this.outputLines = arrayList;
         }
      }
   }

   private void reloadData() {
      if (this.calculating) {
         this.statusLine = "Wait for the current calculation to finish before reloading data.";
      } else {
         DataIndex.reload();
         PerformanceWarmup.refreshDataSnapshot();
         BiomeCatalog.clearCache();
         BestPokeSnackOptimizer.clearCache();
         MinimapSpriteResolver.invalidate();
         PerformanceWarmup.resetSpriteWarmup();
         this.selectableFormPokemonKeys = null;
         if (this.selectedPokemon != null) {
            this.selectedPokemon = DataIndex.get().findSpecies(this.selectedPokemon.key());
         }

         this.refreshAvailableBiomes();
         if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
            this.selectedBiomeId = null;
         }

         this.statusLine = "Reloaded " + PerformanceWarmup.species().size() + " Pokémon / " + DataIndex.get().spawns().size() + " spawn entries.";
         this.outputLines = DataIndex.get().warnings().stream().limit(8L).toList();
         this.refreshButtonLabels();
         this.rebuildMainPokemonFilter();
      }
   }

   private void refreshButtonLabels() {
      this.invalidateResultsForInputChange();
      if (this.pokemonButton != null) {
         this.pokemonButton.setMessage(this.selectedPokemonButtonText());
      }

      if (this.pokemonButton != null) {
         boolean flag = this.pokemonButton.active = this.selectedPokemon != null && !this.allFormChoices(this.selectedPokemon).isEmpty();
      }

      if (this.deselectPokemonButton != null) {
         boolean flag = this.deselectPokemonButton.active = this.selectedPokemon != null;
      }

      if (this.biomeButton != null) {
         this.biomeButton.setMessage(Text.literal(this.biomeButtonText()));
      }

      this.refreshCurrentBiomeButtonState();
      if (this.calculateButton != null) {
         this.calculateButton.setMessage(Text.literal(this.calculating ? "Calculating..." : "Calculate best PokéSnack"));
         this.calculateButton.active = !this.calculating;
      }

      if (this.simulateHereButton != null) {
         this.simulateHereButton.active = !this.calculating;
      }

      if (this.structureButton != null) {
         this.structureButton.setMessage(Text.literal(this.trimToPixelWidth("Inside: " + StructureChoices.label(this.localStructure), this.structureButton.getWidth() - 8)));
      }

      for (int i = 0; i < this.seasoningButtons.size(); i++) {
         this.seasoningButtons.get(i).setMessage(Text.literal(shortName(this.selected[i])));
      }

      if (this.rememberButton != null) {
         this.rememberButton.setMessage(Text.empty());
      }

      if (this.cycleSpritesButton != null) {
         this.cycleSpritesButton.setMessage(Text.empty());
      }

      if (this.ownedOnlyButton != null) {
         this.ownedOnlyButton.setMessage(Text.empty());
      }

      if (this.habitatButton != null) {
         this.habitatButton.setMessage(Text.empty());
      }

      if (this.exclusionsButton != null) {
         this.exclusionsButton.setMessage(Text.empty());
      }

      if (this.shinyChanceButton != null) {
         this.shinyChanceButton.setMessage(Text.empty());
      }

      if (this.pullFullRecipeButton != null) {
         this.pullFullRecipeButton.setMessage(Text.literal("Full recipe: " + (this.pullFullRecipeAmount() ? "ON" : "OFF")));
      }

      this.refreshSnackPreview();
      this.refreshGiveControls();
      InlineFormDropdown.updateButtonState(this);
   }

   private void refreshSnackPreview() {
      List list = List.copyOf(Arrays.asList((Seasoning[])this.selected.clone()));
      if (!list.equals(this.snackPreviewSignature)) {
         try {
            Method method = PokeSnackGiver.class.getDeclaredMethod("buildSelected", Seasoning[].class);
            method.setAccessible(true);
            Object value = method.invoke(null, (Object)this.selected.clone());
            Method method2 = value.getClass().getDeclaredMethod("stack");
            method2.setAccessible(true);
            Object value2 = method2.invoke(value);
            this.snackPreviewStack = value2 instanceof ItemStack ? (ItemStack)value2 : ItemStack.EMPTY;
            this.snackPreviewSignature = list;
         } catch (Throwable error) {
            this.snackPreviewStack = ItemStack.EMPTY;
            this.snackPreviewSignature = List.of();
            SessionDiagnostics.event(
               "snack-preview-error",
               "type=" + error.getClass().getSimpleName() + " message=" + String.valueOf(error.getMessage())
            );
         }
      }
   }

   private boolean pullFullRecipeAmount() {
      try {
         Field field = TomStorageBridge.class.getDeclaredField("pullFullRecipeAmount");
         field.setAccessible(true);
         return field.getBoolean(null);
      } catch (Throwable error) {
         return false;
      }
   }

   private void togglePullFullRecipeAmount() {
      try {
         Field field = TomStorageBridge.class.getDeclaredField("pullFullRecipeAmount");
         field.setAccessible(true);
         field.setBoolean(null, !field.getBoolean(null));
      } catch (Throwable error) {
      }

      this.refreshButtonLabels();
   }

   private void refreshGiveControls() {
      MinecraftClient instance = MinecraftClient.getInstance();
      if (this.giveSnackButton != null) {
         this.giveSnackButton.setMessage(Text.literal("Give"));
         this.giveSnackButton.active = PokeSnackGiver.canGive(instance);
      }

      if (this.copyItemButton != null) {
         boolean flag = this.copyItemButton.active = instance != null;
      }

      if (this.giveMinusButton != null) {
         boolean flag = this.giveMinusButton.active = this.giveAmount > 1;
      }

      String value;
      if (this.giveAmountField != null && !this.giveAmountField.isFocused() && !(value = String.valueOf(this.giveAmount)).equals(this.giveAmountField.getText())
         )
       {
         this.giveAmountField.setText(value);
      }

      if (this.givePlusButton != null) {
         this.givePlusButton.active = this.giveAmount < 64;
      }
   }

   @Override
   public void tick() {
      super.tick();
      this.refreshGiveControls();
      this.refreshCurrentBiomeButtonState();
   }

   private void toggleRememberState() {
      boolean flag = !MenuStateStore.rememberEnabled();
      MenuStateStore.setRememberEnabled(flag);
      if (flag) {
         this.saveRememberedState();
         this.statusLine = "Remember choices on - saving your Pokémon, seasonings, biome, and results";
      } else {
         this.statusLine = "Remember choices off - saved Pokémon, seasonings, biome, and results cleared";
      }

      this.refreshButtonLabels();
   }

   private String rememberButtonText() {
      return "M";
   }

   private void toggleSpriteCycling() {
      this.pokemonSpritesCycle = !this.pokemonSpritesCycle;
      MenuStateStore.setCyclePokemonSprites(this.pokemonSpritesCycle);
      this.refreshButtonLabels();
   }

   private void toggleOnlyOwnedIngredients() {
      if (this.calculating) {
         this.statusLine = "Wait for the current calculation to finish before changing optimizer options.";
      } else {
         boolean flag = !MenuStateStore.onlyOwnedIngredients();
         MenuStateStore.setOnlyOwnedIngredients(flag);
         BestPokeSnackOptimizer.clearCache();
         this.markOptimizerResultsStale("Ingredient setting changed - calculate again to update these results.");
         this.statusLine = flag
            ? "Only ingredients in your inventory or Tom's storage will be used"
            : "Any ingredient may be used";
         SessionDiagnostics.event("optimizer-option", "onlyOwned=" + flag);
         this.refreshButtonLabels();
         this.saveRememberedState();
      }
   }

   private void togglePracticalHabitats() {
      if (this.calculating) {
         this.statusLine = "Wait for the current calculation to finish before changing optimizer options.";
      } else {
         boolean flag = !MenuStateStore.practicalHabitats();
         MenuStateStore.setPracticalHabitats(flag);
         BiomeCatalog.clearCache();
         BestPokeSnackOptimizer.clearCache();
         this.refreshAvailableBiomes();
         if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
            this.selectedBiomeId = null;
         }

         if (this.hasComputedResults()) {
            ArrayList arrayList = new ArrayList();
            arrayList.add("STALE|Habitat mode changed - simulate or calculate again to update these results.");
            this.outputLines.stream().filter(item -> item == null || !item.startsWith("STALE|")).forEach(arrayList::add);
            this.outputLines = List.copyOf(arrayList);
         }

         this.statusLine = flag
            ? "Realistic habitats on - skipping odd land, water, and open-sky cave matches"
            : "Realistic habitats off - showing every location in the spawn files";
         this.resultsScrollOffset = 0;
         SessionDiagnostics.event(
            "habitat-mode",
            "mode="
               + (flag ? "practical" : "raw")
               + " pokemon="
               + (this.selectedPokemon == null ? "none" : this.selectedPokemon.key())
               + " biomes="
               + this.availableBiomes.size()
         );
         this.refreshButtonLabels();
         this.saveRememberedState();
      }
   }

   private void openIngredientExclusions() {
      if (this.calculating) {
         this.statusLine = "Wait for the current calculation to finish before changing options.";
         return;
      }

      MinecraftClient.getInstance().setScreen(SeasoningSelectionScreen.forExclusions(this, MenuStateStore.excludedIngredients(), excluded -> {
         MenuStateStore.setExcludedIngredients(excluded);
         BestPokeSnackOptimizer.clearCache();
         this.markOptimizerResultsStale("Excluded ingredients changed - calculate again to update these results.");
         this.statusLine = excluded.isEmpty() ? "No ingredients excluded" : excluded.size() + " ingredient(s) excluded from best-snack recipes";
         SessionDiagnostics.event("optimizer-option", "excluded=" + excluded.size());
      }));
   }

   private void toggleMaximizeShinyChance() {
      if (this.calculating) {
         this.statusLine = "Wait for the current calculation to finish before changing options.";
      } else {
         boolean flag = !MenuStateStore.maximizeShinyChance();
         MenuStateStore.setMaximizeShinyChance(flag);
         BestPokeSnackOptimizer.clearCache();
         this.markOptimizerResultsStale("Shiny setting changed - calculate again to update these results.");
         this.statusLine = flag ? "Shiny boost on - keeping one matching spawn ingredient" : "Shiny boost off - focusing on the highest spawn odds";
         SessionDiagnostics.event("optimizer-option", "maximizeShiny=" + flag);
         this.refreshButtonLabels();
         this.saveRememberedState();
      }
   }

   private void markOptimizerResultsStale(String value) {
      if (this.hasComputedResults() && !this.outputLines.stream().anyMatch(item -> item != null && item.startsWith("STALE|"))) {
         ArrayList arrayList = new ArrayList();
         arrayList.add("STALE|" + value);
         arrayList.addAll(this.outputLines);
         this.outputLines = List.copyOf(arrayList);
         this.resultsScrollOffset = 0;
      }
   }

   private void restoreRememberedState() {
      if (MenuStateStore.rememberEnabled()) {
         MenuStateStore.Snapshot snapshot = MenuStateStore.loadSnapshot();
         if (snapshot != null) {
            if (snapshot.pokemonKey != null && !snapshot.pokemonKey.isBlank()) {
               this.selectedPokemon = DataIndex.get().findSpecies(snapshot.pokemonKey);
            }

            this.selectedSpawnForm = snapshot.pokemonForm;
            this.selectedBiomeId = snapshot.biomeId;
            if (snapshot.seasonings != null) {
               for (int i = 0; i < Math.min(this.selected.length, snapshot.seasonings.size()); i++) {
                  try {
                     this.selected[i] = java.util.Objects.requireNonNullElse(Seasoning.find(snapshot.seasonings.get(i)), Seasoning.NONE);
                  } catch (Exception error) {
                     this.selected[i] = Seasoning.NONE;
                  }
               }
            }

            boolean flag = snapshot.outputLines != null
               && snapshot.outputLines
                  .stream()
                  .anyMatch(item -> item != null && (item.startsWith("CHANCE|") || item.startsWith("BIOME|") || item.startsWith("ALT|")));
            boolean value = snapshot.environmentIdentity != null && snapshot.environmentIdentity.equals(BiomeReplacementPolicy.cacheIdentity());
            if ((!flag || value) && snapshot.outputLines != null && !snapshot.outputLines.isEmpty()) {
               this.outputLines = List.copyOf(snapshot.outputLines);
            }

            if (flag && !value) {
               this.statusLine = "World/server changed. Recalculate for accurate locations.";
               this.outputLines = List.of("Your Pokémon, seasonings, and valid biome selection were kept.");
            } else {
               this.statusLine = snapshot.statusLine == null ? "" : snapshot.statusLine;
            }

            this.giveAmount = Math.max(1, Math.min(64, snapshot.giveAmount));
            if (value && this.hasComputedResults()) {
               this.rememberCurrentResultIngredients();
            }

            this.restoredRememberedState = true;
         }
      }
   }

   private void saveRememberedState() {
      if (MenuStateStore.rememberEnabled()) {
         MenuStateStore.saveSnapshot(
            MenuStateStore.Snapshot.of(
               this.selectedPokemon == null ? null : this.selectedPokemon.key(),
               this.selectedSpawnForm,
               this.selectedBiomeId,
               this.selected,
               this.outputLines,
               this.statusLine,
               this.giveAmount,
               BiomeReplacementPolicy.cacheIdentity()
            )
         );
      }
   }

   private void saveBrowserPreferences() {
      MenuStateStore.setBrowserPreferences(this.pokemonSortMode.name(), this.pokemonNamesShown, this.pokemonFormsOnly, this.pokemonRegionGrouped);
   }

   private Text selectedPokemonButtonText() {
      if (this.selectedPokemon == null) {
         return Text.literal("Select a Pokémon");
      }

      MutableText value = Text.literal("Selected: ").append(Text.literal(this.selectedTargetDisplayName()).formatted(Formatting.YELLOW));
      if (this.allFormChoices(this.selectedPokemon).size() > 1) {
         value.append(Text.literal(" ▾"));
      }

      return value;
   }

   private void openSelectedFormPicker() {
      InlineFormDropdown.toggle(this);
   }

   private List<FormSelectionScreen$FormOption> allFormChoices(SpeciesInfo species) {
      if (species == null) {
         return List.of();
      }

      if ("spinda".equals(SpeciesInfo.normalize(species.key()))) {
         return List.of();
      }

      boolean same = "minior".equals(SpeciesInfo.normalize(species.key()));
      return DataIndex.get()
         .spawnFormOptions(species.key())
         .stream()
         .map(
            formSpawnOption -> new FormSelectionScreen$FormOption(
               formSpawnOption.key(),
               FormDisplayNames.dropdownLabel(
                  "__base__".equals(formSpawnOption.key()) ? baseFormLabel(species) : FormDisplayNames.formLabel(species, formSpawnOption.key(), formSpawnOption.label())
               ),
               true
            )
         )
         .sorted(Comparator.<FormSelectionScreen$FormOption>comparingInt(value -> {
            String normalize = SpeciesInfo.normalize(value.key());
            return !"__base__".equals(value.key()) && (!same || !normalize.contains("meteor") || normalize.contains("core")) ? 1 : 0;
         }).thenComparing(FormSelectionScreen$FormOption::label, String.CASE_INSENSITIVE_ORDER))
         .toList();
   }

   private static String baseFormLabel(SpeciesInfo species) {
      return FormDisplayNames.baseFormLabel(species);
   }

   private static boolean isNonWildBattleForm(String value, String text2) {
      String lower = ((value == null ? "" : value) + " " + (text2 == null ? "" : text2)).toLowerCase(Locale.ROOT);
      String normalize = SpeciesInfo.normalize(lower);
      return normalize.contains("mega")
         || normalize.contains("gigantamax")
         || normalize.contains("gmax")
         || normalize.contains("dynamax")
         || normalize.contains("eternamax")
         || normalize.contains("terastallized")
         || normalize.contains("terastalized");
   }

   private String selectedSpawnFilter() {
      if (this.selectedPokemon != null && this.selectedSpawnForm != null && !this.selectedSpawnForm.isBlank()) {
         String matchingSpawnFormKey = matchingSpawnFormKey(this.selectedSpawnForm, DataIndex.get().spawnFormOptions(this.selectedPokemon.key()));
         if (matchingSpawnFormKey != null) {
            return matchingSpawnFormKey;
         } else {
            return !this.selectedSpawnForm.startsWith("sprite:") && !this.selectedSpawnForm.startsWith("form:")
               ? "__missing_form_route__:" + this.selectedSpawnForm
               : "__missing_form_route__:" + this.selectedSpawnForm;
         }
      } else {
         return null;
      }
   }

   private String selectedFormLabel() {
      return this.selectedPokemon != null && this.selectedSpawnForm != null
         ? this.allFormChoices(this.selectedPokemon)
            .stream()
            .filter(formSelectionScreenFormOption -> formKeysMatch(formSelectionScreenFormOption.key(), this.selectedSpawnForm))
            .map(FormSelectionScreen$FormOption::label)
            .findFirst()
            .orElse(prettyFormLabel(this.selectedSpawnForm))
         : "Any form";
   }

   private static String matchingSpawnFormKey(String value, List<DataIndex.FormSpawnOption> formSpawnOptions) {
      if (value != null && value.equalsIgnoreCase("__base__")) {
         for (DataIndex.FormSpawnOption formSpawnOption : formSpawnOptions) {
            if (formSpawnOption.key().equals("__base__")) {
               return "__base__";
            }
         }

         return null;
      } else {
         String simplifyFormKey = simplifyFormKey(value);
         if (simplifyFormKey.isBlank()) {
            return null;
         }

         for (DataIndex.FormSpawnOption formSpawnOption : formSpawnOptions) {
            String simplifyFormKey2 = simplifyFormKey(formSpawnOption.key());
            if (!simplifyFormKey2.isBlank() && (simplifyFormKey2.equals(simplifyFormKey) || simplifyFormKey2.contains(simplifyFormKey) || simplifyFormKey.contains(simplifyFormKey2))) {
               return formSpawnOption.key();
            }
         }

         return null;
      }
   }

   private static boolean formKeysMatch(String value, String text2) {
      if (!"__base__".equalsIgnoreCase(value) && !"__base__".equalsIgnoreCase(text2)) {
         String simplifyFormKey = simplifyFormKey(value);
         String simplifyFormKey2 = simplifyFormKey(text2);
         return !simplifyFormKey.isBlank() && !simplifyFormKey2.isBlank() && (simplifyFormKey.equals(simplifyFormKey2) || simplifyFormKey.contains(simplifyFormKey2) || simplifyFormKey2.contains(simplifyFormKey));
      } else {
         return "__base__".equalsIgnoreCase(value) && "__base__".equalsIgnoreCase(text2);
      }
   }

   private static String simplifyFormKey(String value) {
      if (value == null) {
         return "";
      }

      String normalize = SpeciesInfo.normalize(value);
      normalize = normalize.replace("hisuian", "hisui").replace("alolan", "alola").replace("galarian", "galar").replace("paldean", "paldea");

      for (String text2 : List.of("flower", "form", "variant", "aspect", "mode", "style", "pattern", "breed", "props", "sprite", "base")) {
         normalize = normalize.replace(text2, "");
      }

      return normalize;
   }

   private static String prettyFormLabel(String value) {
      if (value != null && !value.isBlank()) {
         String text2 = value.replace('_', ' ').replace('-', ' ');
         StringBuilder builder = new StringBuilder();
         boolean flag = true;

         for (char character : text2.toCharArray()) {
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

   private String selectedTargetDisplayName() {
      if (this.selectedPokemon == null) {
         return "Pokémon";
      }

      String displayName = this.selectedPokemon.displayName();
      if (this.selectedSpawnForm != null && !this.selectedSpawnForm.isBlank()) {
         String selectedFormLabel = this.selectedFormLabel();
         if (selectedFormLabel != null && !selectedFormLabel.isBlank() && !selectedFormLabel.equalsIgnoreCase("Any form") && !selectedFormLabel.equalsIgnoreCase("Base form") && !selectedFormLabel.equalsIgnoreCase("Base")) {
            String trimmed = selectedFormLabel.toLowerCase(Locale.ROOT).replace('_', '-').trim();

            for (String[] texts : new String[][]{
               {"kanto", "Kantonian"},
               {"kantonian", "Kantonian"},
               {"johto", "Johtonian"},
               {"johtonian", "Johtonian"},
               {"hoenn", "Hoennian"},
               {"hoennian", "Hoennian"},
               {"sinnoh", "Sinnohan"},
               {"sinnohan", "Sinnohan"},
               {"unova", "Unovan"},
               {"unovan", "Unovan"},
               {"kalos", "Kalosian"},
               {"kalosian", "Kalosian"},
               {"hisui", "Hisuian"},
               {"hisuian", "Hisuian"},
               {"alola", "Alolan"},
               {"alolan", "Alolan"},
               {"galar", "Galarian"},
               {"galarian", "Galarian"},
               {"paldea", "Paldean"},
               {"paldean", "Paldean"}
            }) {
               String value = texts[0];
               if (trimmed.equals(value) || trimmed.startsWith(value + "-") || trimmed.startsWith(value + " ")) {
                  String trimmed2 = selectedFormLabel.substring(Math.min(selectedFormLabel.length(), value.length())).replaceFirst("^[\\s_-]+", "").trim();
                  return texts[1] + " " + displayName + (trimmed2.isBlank() ? "" : " (" + prettyFormLabel(trimmed2) + ")");
               }
            }

            if (SpeciesInfo.normalize(displayName).equals("floette") && SpeciesInfo.normalize(selectedFormLabel).contains("eternalflower")) {
               return "Eternal Flower Floette";
            } else {
               return SpeciesInfo.normalize(selectedFormLabel).contains(SpeciesInfo.normalize(displayName)) ? selectedFormLabel : displayName + " (" + selectedFormLabel + ")";
            }
         } else {
            return displayName;
         }
      } else {
         return displayName;
      }
   }

   private String biomeButtonText() {
      if (this.selectedBiomeId != null && !this.selectedBiomeId.isBlank()) {
         return BiomeCatalog.friendlyName(this.selectedBiomeId);
      } else {
         return this.selectedPokemon == null ? "Select biome..." : "Select biome for Pokémon...";
      }
   }

   private void refreshCurrentBiomeButtonState() {
      if (this.currentBiomeButton != null) {
         this.currentBiomeButton.active = this.isCurrentBiomeViable();
      }
   }

   private boolean isCurrentBiomeViable() {
      MinecraftClient instance = MinecraftClient.getInstance();
      if (instance == null || instance.world == null || instance.player == null) {
         return false;
      }

      if (this.selectedPokemon == null) {
         return true;
      }

      Optional key = instance.world.getBiome(instance.player.getBlockPos()).getKey();
      return key.isEmpty() ? false : this.availableBiomes.contains(((RegistryKey)key.get()).getValue().toString());
   }

   private static String comboText(List<Seasoning> seasonings) {
      if (seasonings != null && !seasonings.isEmpty()) {
         ArrayList arrayList = new ArrayList();

         for (Seasoning seasoning : seasonings) {
            if (seasoning != Seasoning.NONE) {
               arrayList.add(shortName(seasoning));
            }
         }

         return arrayList.isEmpty() ? "No seasoning" : String.join(" + ", arrayList);
      } else {
         return "No seasoning";
      }
   }

   private static String structureEstimateText(StructureEstimateOptimizer.Result result) {
      double amount = result.lowChance() * 100.0;
      double value = result.highChance() * 100.0;
      return Math.abs(value - amount) < 0.005
         ? String.format(Locale.ROOT, "About %.2f%% (estimate)", result.typicalChance() * 100.0)
         : String.format(Locale.ROOT, "%.2f%%–%.2f%% estimate", amount, value);
   }

   private static String shortName(Seasoning seasoning) {
      String displayName = seasoning.displayName;
      int index = displayName.indexOf(" (");
      return index > 0 ? displayName.substring(0, index) : displayName;
   }

   private int longestSeasoningButtonWidth() {
      int number = this.textRenderer.getWidth("No seasoning");

      for (Seasoning seasoning : Seasoning.values()) {
         number = Math.max(number, this.textRenderer.getWidth(shortName(seasoning)));
      }

      return number + 14;
   }

   private int longestSelectedPokemonButtonWidth() {
      int number = this.textRenderer.getWidth("Select a Pokémon");
      Set selectableSpawnFormSpeciesKeys = DataIndex.get().selectableSpawnFormSpeciesKeys();

      for (SpeciesInfo species : PerformanceWarmup.species()) {
         number = Math.max(number, this.textRenderer.getWidth("Selected: " + species.displayName()));
         if (selectableSpawnFormSpeciesKeys.contains(species.key()) && !"spinda".equals(species.key())) {
            for (FormSelectionScreen$FormOption formSelectionScreenFormOption : this.allFormChoices(species)) {
               number = Math.max(number, this.textRenderer.getWidth("Selected: " + species.displayName() + " (" + formSelectionScreenFormOption.label() + ") ▾"));
            }
         }
      }

      return number + 14;
   }

   private static String trim(String value, int number) {
      if (value == null) {
         return "";
      } else {
         return value.length() <= number ? value : value.substring(0, Math.max(0, number - 3)) + "...";
      }
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      mouseX = this.presentationMouseX(mouseX);
      mouseY = this.presentationMouseY(mouseY);
      if (PokemonZoomOverlay.mouseScrolled(this, mouseX, mouseY, horizontalAmount, verticalAmount)) {
         return true;
      } else if (InlineFormDropdown.mouseScrolled(this, mouseX, mouseY, horizontalAmount, verticalAmount)) {
         return true;
      } else if (mouseX >= this.resultsX
         && mouseX <= this.resultsX + this.resultsWidth
         && mouseY >= this.resultsY
         && mouseY <= this.resultsY + this.resultsHeight
         && verticalAmount != 0.0
         && this.resultsMaxScrollOffset() > 0) {
         this.resultsScrollOffset = Math.max(0, Math.min(this.resultsMaxScrollOffset(), this.resultsScrollOffset + (verticalAmount < 0.0 ? 2 : -2)));
         return true;
      } else if (mouseX >= this.pokemonGridX
         && mouseX <= this.pokemonGridX + this.pokemonGridWidth + 6
         && mouseY >= this.pokemonGridTop
         && mouseY <= this.pokemonGridBottom
         && verticalAmount != 0.0
         && this.mainPokemonMaxScrollPixels() > 0) {
         this.pokemonScrollTarget = Math.max(0.0, Math.min(this.mainPokemonMaxScrollPixels(), this.pokemonScrollTarget - verticalAmount * 42.0));
         this.updatePokemonLowerControlsPosition();
         return true;
      } else {
         return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
      }
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      mouseX = this.presentationMouseX(mouseX);
      mouseY = this.presentationMouseY(mouseY);
      if (button == 0 && this.giveAmountField != null && this.giveAmountField.isFocused() && !isInsideWidget(this.giveAmountField, mouseX, mouseY)) {
         this.commitGiveAmountField();
         this.giveAmountField.setFocused(false);
      }

      if (InlineFormDropdown.mouseClicked(this, mouseX, mouseY, button)) {
         return true;
      }

      if (PokemonZoomOverlay.mouseClicked(this, mouseX, mouseY, button)) {
         return true;
      }

      if (button == 0 && this.hoveredResultAction != null) {
         this.applyAlternativeAction(this.hoveredResultAction);
         return true;
      }

      if (button == 1) {
         if (isInsideButton(this.pokemonButton, mouseX, mouseY)) {
            this.deselectPokemon();
            return true;
         }

         if (isInsideButton(this.biomeButton, mouseX, mouseY)) {
            this.selectedBiomeId = null;
            this.statusLine = "Biome cleared";
            this.refreshButtonLabels();
            this.saveRememberedState();
            return true;
         }

         int number = this.uiTop + 36;

         for (int i = 0; i < this.seasoningButtons.size(); i++) {
            boolean flag = mouseX >= this.rightPanelX + 6 && mouseX < this.rightPanelX + 26 && mouseY >= number + i * 28 && mouseY < number + i * 28 + 20;
            if (flag || isInsideButton(this.seasoningButtons.get(i), mouseX, mouseY)) {
               this.selected[i] = Seasoning.NONE;
               this.refreshButtonLabels();
               this.saveRememberedState();
               return true;
            }
         }
      }

      if (button == 0
         && this.searchClearVisible()
         && mouseX >= this.searchClearX
         && mouseX < this.searchClearX + this.searchClearSize
         && mouseY >= this.searchClearY
         && mouseY < this.searchClearY + this.searchClearSize) {
         this.pokemonSearchField.setText("");
         this.pokemonSearchField.setFocused(false);
         this.pokemonSortMenuOpen = false;
         return true;
      }

      if (button == 0 && this.pokemonSearchField != null && !isInsideWidget(this.pokemonSearchField, mouseX, mouseY)) {
         this.pokemonSearchField.setFocused(false);
      }

      if (button == 0) {
         if (this.resultsOnScrollbar(mouseX, mouseY) && this.resultsMaxScrollOffset() > 0) {
            this.draggingResultsScrollbar = true;
            this.setResultsScrollFromMouse(mouseY);
            return true;
         }

         if (this.pokemonSortMenuOpen) {
            if (this.handlePokemonSortMenuClick(mouseX, mouseY)) {
               return true;
            }

            if (!isInsideButton(this.pokemonSortButton, mouseX, mouseY)) {
               this.pokemonSortMenuOpen = false;
            }
         }

         for (SnackCalculatorScreen.RenderedPokemonCell renderedPokemonCell : this.renderedPokemonCells) {
            if (!(mouseY < this.pokemonGridTop) && !(mouseY >= this.pokemonGridBottom) && renderedPokemonCell.contains(mouseX, mouseY)) {
               if (renderedPokemonCell.isOnStar(mouseX, mouseY)) {
                  MenuStateStore.toggleFavoritePokemon(renderedPokemonCell.info().key());
                  this.rebuildMainPokemonFilter();
               } else {
                  this.selectMainPokemon(renderedPokemonCell.info());
               }

               return true;
            }
         }

         if (this.mainPokemonOnScrollbar(mouseX, mouseY) && this.mainPokemonMaxScrollPixels() > 0) {
            this.draggingPokemonScrollbar = true;
            this.setMainPokemonScrollFromMouse(mouseY);
            return true;
         }
      }

      boolean afterMouseClicked = SeasoningUiHelper.afterMouseClicked(super.mouseClicked(mouseX, mouseY, button), this, button);
      if (button == 0 && this.getFocused() instanceof ButtonWidget) {
         this.setFocused((Element)null);
      }

      return afterMouseClicked;
   }

   @Override
   public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      mouseX = this.presentationMouseX(mouseX);
      mouseY = this.presentationMouseY(mouseY);
      deltaX /= Math.max(1.0E-4, this.presentationScale);
      deltaY /= Math.max(1.0E-4, this.presentationScale);
      if (PokemonZoomOverlay.mouseDragged(this, mouseX, mouseY, button, deltaX, deltaY)) {
         return true;
      } else if (button == 0 && this.draggingResultsScrollbar) {
         this.setResultsScrollFromMouse(mouseY);
         return true;
      } else if (button == 0 && this.draggingPokemonScrollbar) {
         this.setMainPokemonScrollFromMouse(mouseY);
         return true;
      } else {
         return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
      }
   }

   @Override
   public boolean mouseReleased(double mouseX, double mouseY, int button) {
      mouseX = this.presentationMouseX(mouseX);
      mouseY = this.presentationMouseY(mouseY);
      if (PokemonZoomOverlay.mouseReleased(this, mouseX, mouseY, button)) {
         return true;
      } else if (button == 0 && this.draggingResultsScrollbar) {
         this.draggingResultsScrollbar = false;
         return true;
      } else if (button == 0 && this.draggingPokemonScrollbar) {
         this.draggingPokemonScrollbar = false;
         return true;
      } else {
         return super.mouseReleased(mouseX, mouseY, button);
      }
   }

   @Override
   public void mouseMoved(double mouseX, double mouseY) {
      super.mouseMoved(this.presentationMouseX(mouseX), this.presentationMouseY(mouseY));
   }

   @Override
   public void render(DrawContext context, int mouseX, int mouseY, float delta) {
      mouseX = (int)Math.floor(this.presentationMouseX(mouseX));
      mouseY = (int)Math.floor(this.presentationMouseY(mouseY));
      context.getMatrices().push();
      context.getMatrices().scale((float)this.presentationScale, (float)this.presentationScale, 1.0F);
      this.animatePokemonScroll();
      this.updatePokemonLowerControlsPosition();
      int number = this.pokemonLowerControlsY;
      context.fill(this.uiLeft - 4, this.uiTop - 2, this.uiLeft + this.leftPanelWidth + 4, number + 26, 1478694198);
      context.fill(this.rightPanelX - 5, this.uiTop + 20, this.rightPanelX + this.rightPanelWidth + 5, this.resultsY - 9, 1478694198);
      context.fill(this.resultsX - 5, this.resultsY - 5, this.resultsX + this.resultsWidth + 5, this.resultsY + this.resultsHeight + 5, 1880625693);
      super.render(context, mouseX, mouseY, delta);
      this.renderMainControlHighlights(context);
      context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 7, 16777215);
      context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Select Pokémon"), this.uiLeft + this.leftPanelWidth / 2, this.uiTop + 2, 16777215);
      context.drawTextWithShadow(this.textRenderer, Text.literal("Seasonings:"), this.rightPanelX + 4, this.uiTop + 22, 15921906);
      context.drawTextWithShadow(this.textRenderer, Text.literal("Biome:"), this.biomeHeaderX, this.uiTop + 22, 15921906);
      this.renderSearchClear(context, mouseX, mouseY);
      this.renderSeasoningIcons(context);
      boolean renderSnackPreview = this.renderSnackPreview(context, mouseX, mouseY);
      SnackCalculatorScreen.RenderedPokemonCell renderMainPokemonGrid = this.renderMainPokemonGrid(context, mouseX, mouseY);
      int value = this.resultsX + 7;
      int number2 = this.resultsY + 7;
      int max = Math.max(20, this.resultsWidth - 22);
      List resultVisualLines = this.resultVisualLines(max);
      this.resultsScrollOffset = Math.max(0, Math.min(this.resultsMaxScrollOffset(), this.resultsScrollOffset));
      int resultsVisibleLineCount = this.resultsVisibleLineCount();
      List list = List.of();
      List list2 = List.of();
      this.hoveredResultAction = null;

      for (int i = this.resultsScrollOffset; i < Math.min(resultVisualLines.size(), this.resultsScrollOffset + resultsVisibleLineCount); i++) {
         SnackCalculatorScreen.ResultVisualLine resultVisualLine = (SnackCalculatorScreen.ResultVisualLine)resultVisualLines.get(i);
         boolean flag = mouseY >= number2 && mouseY < number2 + 12 && mouseX >= value && mouseX < this.resultsX + this.resultsWidth - 7;
         if (!resultVisualLine.text().isEmpty()) {
            if (flag && resultVisualLine.actionKey() != null && resultVisualLine.actionStart() >= 0 && resultVisualLine.actionEnd() > resultVisualLine.actionStart()) {
               int value3 = value + (int)Math.floor(this.textRenderer.getWidth(resultVisualLine.text().substring(0, resultVisualLine.actionStart())) * resultVisualLine.scale());
               int number4 = value + (int)Math.ceil(this.textRenderer.getWidth(resultVisualLine.text().substring(0, resultVisualLine.actionEnd())) * resultVisualLine.scale());
               if (mouseX >= value3 && mouseX <= number4) {
                  context.fill(value3 - 1, number2 - 1, number4 + 1, number2 + 11, 1346322208);
                  this.hoveredResultAction = resultVisualLine.actionKey();
                  list2 = resultVisualLine.textTooltip();
               }
            }

            this.drawScaledLeftText(context, resultVisualLine.text(), value, number2, resultVisualLine.color(), resultVisualLine.scale());
            int number3 = value + (int)Math.ceil(this.textRenderer.getWidth(resultVisualLine.text()) * resultVisualLine.scale());
            if (flag && mouseX <= number3 && resultVisualLine.actionKey() == null && !resultVisualLine.textTooltip().isEmpty()) {
               list2 = resultVisualLine.textTooltip();
            }

            if (!resultVisualLine.tooltip().isEmpty() && resultVisualLine.tooltipStart() >= 0 && resultVisualLine.tooltipEnd() > resultVisualLine.tooltipStart() && mouseY >= number2 && mouseY < number2 + 12) {
               int value3 = value + (int)Math.floor(this.textRenderer.getWidth(resultVisualLine.text().substring(0, resultVisualLine.tooltipStart())) * resultVisualLine.scale());
               int number4 = value + (int)Math.ceil(this.textRenderer.getWidth(resultVisualLine.text().substring(0, resultVisualLine.tooltipEnd())) * resultVisualLine.scale());
               if (mouseX >= value3 && mouseX <= number4) {
                  list = resultVisualLine.tooltip();
               }
            }
         }

         number2 += 12;
      }

      int value2 = this.resultsX + this.resultsWidth - 5;
      context.fill(value2, this.resultsY + 4, value2 + 4, this.resultsY + this.resultsHeight - 4, 1345664309);
      if (this.resultsMaxScrollOffset() > 0) {
         int number3 = this.resultsHeight - 8;
         int resultsThumbHeight = this.resultsThumbHeight();
         int value3 = this.resultsY + 4 + (int)Math.round((number3 - resultsThumbHeight) * ((double)this.resultsScrollOffset / this.resultsMaxScrollOffset()));
         context.fill(value2, value3, value2 + 4, value3 + resultsThumbHeight, this.draggingResultsScrollbar ? -1644826 : -4671304);
      }

      this.renderPokemonSortDropdown(context, mouseX, mouseY);
      if (renderMainPokemonGrid != null && !this.pokemonSortMenuOpen) {
         ArrayList arrayList = new ArrayList();
         arrayList.add(Text.literal(renderMainPokemonGrid.info.displayName()));
         if (renderMainPokemonGrid.info.nationalPokedexNumber() != Integer.MAX_VALUE) {
            arrayList.add(Text.literal(String.format(Locale.ROOT, "#%03d", renderMainPokemonGrid.info.nationalPokedexNumber())));
         }

         arrayList.add(Text.literal(MenuStateStore.isFavoritePokemon(renderMainPokemonGrid.info.key()) ? "★ Favorite" : "☆ Click star to favorite"));
         context.drawTooltip(this.textRenderer, arrayList, mouseX, mouseY);
      }

      PokemonZoomOverlay.render(this, context, mouseX, mouseY);
      InlineFormDropdown.render(this, context, mouseX, mouseY);
      SeasoningUiHelper.afterCalculatorRender(this, context, mouseX, mouseY);
      if (renderSnackPreview && !this.snackPreviewStack.isEmpty()) {
         context.drawItemTooltip(this.textRenderer, this.snackPreviewStack, mouseX, mouseY);
      } else if (!list.isEmpty()) {
         this.renderBlockIconTooltip(context, list, mouseX, mouseY);
      } else if (!list2.isEmpty()) {
         this.renderTextTooltip(context, list2, mouseX, mouseY);
      } else {
         this.renderControlTooltip(context, mouseX, mouseY);
      }

      context.getMatrices().pop();
   }

   private void renderTextTooltip(DrawContext context, List<String> texts, int number, int value) {
      ArrayList arrayList = new ArrayList();

      for (String text2 : texts) {
         arrayList.add(Text.literal(text2));
      }

      if (!arrayList.isEmpty()) {
         context.drawTooltip(this.textRenderer, arrayList, number, value);
      }
   }

   private void renderBlockIconTooltip(DrawContext context, List<ItemStack> stacks, int number, int value) {
      int min = Math.min(48, stacks.size());
      if (min > 0) {
         OverlayZ.push(context);

         try {
            int min2 = Math.min(8, min);
            int number2 = (min + min2 - 1) / min2;
            int value2 = min2 * 18 + 8;
            int number3 = number2 * 18 + 8;
            int max = Math.max(4, Math.min(number + 10, this.width - value2 - 4));
            int max2 = Math.max(4, Math.min(value + 10, this.height - number3 - 4));
            context.fill(max - 1, max2 - 1, max + value2 + 1, max2 + number3 + 1, -11513856);
            context.fill(max, max2, max + value2, max2 + number3, -15728624);

            for (int i = 0; i < min; i++) {
               int value3 = max + 4 + i % min2 * 18;
               int number4 = max2 + 4 + i / min2 * 18;
               ItemStack stack = (ItemStack)stacks.get(i);
               String fluidIdForSourceIcon = fluidIdForSourceIcon(stack);
               if (fluidIdForSourceIcon != null) {
                  renderFluidSourceIcon(context, value3, number4, fluidIdForSourceIcon);
               } else {
                  context.drawItem(stack, value3, number4);
               }
            }
         } finally {
            OverlayZ.pop(context);
         }
      }
   }

   private static String fluidIdForSourceIcon(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         Identifier id = Registries.ITEM.getId(stack.getItem());
         return id != null && id.getPath().endsWith("_bucket") && !id.getPath().equals("bucket")
            ? id.getNamespace() + ":" + id.getPath().substring(0, id.getPath().length() - "_bucket".length())
            : null;
      } else {
         return null;
      }
   }

   private static void renderFluidSourceIcon(DrawContext context, int number, int value, String text2) {
      String value2 = text2 == null ? "" : text2.toLowerCase(Locale.ROOT);
      if (value2.endsWith(":water")) {
         renderWaterSourceIcon(context, number, value);
      } else if (value2.endsWith(":lava")) {
         renderLavaSourceIcon(context, number, value);
      } else {
         int number2 = value2.hashCode();
         int number3 = 72 + (number2 >>> 16 & 127);
         int value3 = 72 + (number2 >>> 8 & 127);
         int number4 = 72 + (number2 & 127);
         int value4 = 0xFF000000 | number3 << 16 | value3 << 8 | number4;
         int number5 = 0xFF000000 | Math.min(255, number3 + 45) << 16 | Math.min(255, value3 + 45) << 8 | Math.min(255, number4 + 45);
         context.fill(number + 1, value + 3, number + 15, value + 15, -14671840);
         context.fill(number + 2, value + 4, number + 14, value + 14, value4);
         context.fill(number + 3, value + 5, number + 10, value + 7, number5);
         context.fill(number + 5, value + 10, number + 13, value + 12, number5);
      }
   }

   private static void renderWaterSourceIcon(DrawContext context, int number, int value) {
      context.fill(number + 1, value + 3, number + 15, value + 15, -16175778);
      context.fill(number + 2, value + 4, number + 14, value + 14, -534480696);
      context.fill(number + 2, value + 4, number + 14, value + 7, -263542552);
      context.fill(number + 3, value + 5, number + 8, value + 6, -4133121);
      context.fill(number + 9, value + 7, number + 13, value + 8, -8925185);
      context.fill(number + 3, value + 10, number + 7, value + 11, -11160082);
      context.fill(number + 12, value + 7, number + 14, value + 14, -1072276322);
      context.fill(number + 2, value + 14, number + 14, value + 15, -16375995);
   }

   private static void renderLavaSourceIcon(DrawContext context, int number, int value) {
      context.fill(number + 1, value + 3, number + 15, value + 15, -10873088);
      context.fill(number + 2, value + 4, number + 14, value + 14, -960000);
      context.fill(number + 2, value + 4, number + 14, value + 7, -22528);
      context.fill(number + 3, value + 5, number + 8, value + 6, -154);
      context.fill(number + 9, value + 8, number + 13, value + 10, -12246);
      context.fill(number + 3, value + 11, number + 7, value + 13, -30208);
      context.fill(number + 11, value + 5, number + 13, value + 7, -103);
      context.fill(number + 2, value + 14, number + 14, value + 15, -8773376);
   }

   private void drawScaledLeftText(DrawContext context, String value, int number, int number2, int value2, float amount) {
      if (Math.abs(amount - 1.0F) < 0.001F) {
         context.drawTextWithShadow(this.textRenderer, Text.literal(value), number, number2, value2);
      } else {
         context.getMatrices().push();
         context.getMatrices().translate(number, number2, 0.0F);
         context.getMatrices().scale(amount, amount, 1.0F);
         context.drawTextWithShadow(this.textRenderer, Text.literal(value), 0, 0, value2);
         context.getMatrices().pop();
      }
   }

   private boolean searchClearVisible() {
      return this.pokemonSearchField != null && !this.pokemonSearchField.getText().isBlank();
   }

   private void renderMainControlHighlights(DrawContext context) {
      if (this.pokemonNamesShown) {
         this.drawButtonHighlight(context, this.pokemonNamesButton, -171);
      }

      if (this.pokemonFormsOnly) {
         this.drawButtonHighlight(context, this.pokemonFormsButton, -43521);
      }

      if (this.pokemonRegionGrouped) {
         this.drawButtonHighlight(context, this.pokemonRegionButton, -22016);
      }

      if (MenuStateStore.onlyOwnedIngredients()) {
         this.drawButtonHighlight(context, this.ownedOnlyButton, -43691);
      }

      if (MenuStateStore.practicalHabitats()) {
         this.drawButtonHighlight(context, this.habitatButton, -11141121);
      }

      if (MenuStateStore.rememberEnabled()) {
         this.drawButtonHighlight(context, this.rememberButton, -11141291);
      }

      if (this.pokemonSpritesCycle) {
         this.drawButtonHighlight(context, this.cycleSpritesButton, -11184641);
      }

      if (!MenuStateStore.excludedIngredients().isEmpty()) {
         this.drawButtonHighlight(context, this.exclusionsButton, -5635926);
      }

      if (MenuStateStore.maximizeShinyChance()) {
         this.drawButtonHighlight(context, this.shinyChanceButton, -1);
      }

      if (this.pokemonFavoritesButton != null) {
         String value = this.pokemonFavoriteMode == SnackCalculatorScreen.PokemonFavoriteMode.OFF ? "☆" : "★";

         int number = switch (this.pokemonFavoriteMode) {
            case OFF -> 12105912;
            case FIRST -> 16777045;
            case ONLY -> 16755200;
         };
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal(value),
            this.pokemonFavoritesButton.getX() + this.pokemonFavoritesButton.getWidth() / 2,
            this.pokemonFavoritesButton.getY() + 6,
            number
         );
      }

      this.renderCopyIcon(context);
      this.renderReloadIcon(context);
      this.renderCalculationOptionIcons(context);
   }

   private void renderCalculationOptionIcons(DrawContext context) {
      this.renderButtonItemIcon(context, this.ownedOnlyButton, "minecraft:chest");
      this.renderButtonItemIcon(context, this.habitatButton, "minecraft:compass");
      this.renderButtonItemIcon(context, this.rememberButton, "minecraft:book");
      this.renderCycleIcon(context);
      if (this.exclusionsButton != null) {
         this.renderButtonItemIcon(context, this.exclusionsButton, "minecraft:barrier");
      }

      if (this.shinyChanceButton != null) {
         int number = MenuStateStore.maximizeShinyChance() ? -1 : -2565928;
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal("✦"),
            this.shinyChanceButton.getX() + this.shinyChanceButton.getWidth() / 2,
            this.shinyChanceButton.getY() + 6,
            number
         );
      }
   }

   private void renderButtonItemIcon(DrawContext context, ButtonWidget button, String value) {
      if (button != null) {
         ItemStack registeredItemStack = registeredItemStack(value);
         if (!registeredItemStack.isEmpty()) {
            context.drawItem(registeredItemStack, button.getX() + 2, button.getY() + 2);
         }
      }
   }

   private void renderCycleIcon(DrawContext context) {
      if (this.cycleSpritesButton != null) {
         int number = this.cycleSpritesButton.getX() + 4;
         int value = this.cycleSpritesButton.getY() + 5;
         int number2 = -1513240;
         context.fill(number + 2, value, number + 9, value + 1, number2);
         context.fill(number + 8, value + 1, number + 10, value + 3, number2);
         context.fill(number + 7, value + 3, number + 9, value + 4, number2);
         context.fill(number + 1, value + 7, number + 8, value + 8, number2);
         context.fill(number, value + 5, number + 2, value + 7, number2);
         context.fill(number + 1, value + 4, number + 3, value + 5, number2);
      }
   }

   private void renderReloadIcon(DrawContext context) {
      if (this.reloadButton != null) {
         int number = this.reloadButton.getX() + 5;
         int value = this.reloadButton.getY() + 5;
         int number2 = -1513240;
         context.fill(number + 2, value, number + 8, value + 1, number2);
         context.fill(number + 1, value + 1, number + 3, value + 3, number2);
         context.fill(number, value + 2, number + 1, value + 7, number2);
         context.fill(number + 7, value, number + 10, value + 3, number2);
         context.fill(number + 2, value + 9, number + 8, value + 10, number2);
         context.fill(number + 7, value + 7, number + 9, value + 9, number2);
         context.fill(number + 9, value + 3, number + 10, value + 8, number2);
         context.fill(number, value + 7, number + 3, value + 10, number2);
      }
   }

   private void renderCopyIcon(DrawContext context) {
      if (this.copyItemButton != null) {
         int number = this.copyItemButton.getX() + 6;
         int value = this.copyItemButton.getY() + 5;
         int number2 = this.copyItemButton.active ? -1513240 : -7829368;
         context.fill(number + 2, value, number + 8, value + 1, number2);
         context.fill(number + 7, value, number + 8, value + 7, number2);
         context.fill(number + 2, value, number + 3, value + 3, number2);
         context.fill(number, value + 3, number + 6, value + 4, number2);
         context.fill(number, value + 3, number + 1, value + 10, number2);
         context.fill(number, value + 9, number + 6, value + 10, number2);
         context.fill(number + 5, value + 6, number + 6, value + 10, number2);
      }
   }

   private void renderControlTooltip(DrawContext context, int number, int value) {
      String text2 = null;
      String value2 = null;
      String text3 = "gray";
      if (isInsideButton(this.pokemonNamesButton, number, value)) {
         text2 = "Names: " + (this.pokemonNamesShown ? "on" : "off");
         value2 = "Show names instead of Pokédex numbers.";
         text3 = this.pokemonNamesShown ? "yellow" : "gray";
      } else if (isInsideButton(this.pokemonFormsButton, number, value)) {
         text2 = "Forms filter: " + (this.pokemonFormsOnly ? "on" : "off");
         value2 = this.pokemonFormsOnly ? "Show only Pokémon with a form menu." : "Show every Pokémon.";
         text3 = this.pokemonFormsOnly ? "light_purple" : "gray";
      } else if (isInsideButton(this.pokemonRegionButton, number, value)) {
         text2 = "Region groups: " + (this.pokemonRegionGrouped ? "on" : "off");
         value2 = "Split the list into Kanto, Johto, and other regions.";
         text3 = this.pokemonRegionGrouped ? "gold" : "gray";
      } else if (isInsideButton(this.pokemonFavoritesButton, number, value)) {
         text2 = switch (this.pokemonFavoriteMode) {
            case OFF -> "Favorites: off";
            case FIRST -> "Favorites: first";
            case ONLY -> "Favorites: only";
         };

         value2 = switch (this.pokemonFavoriteMode) {
            case OFF -> "Click to put favorites first.";
            case FIRST -> "Click to show only favorites.";
            case ONLY -> "Click to turn this filter off.";
         };

         text3 = switch (this.pokemonFavoriteMode) {
            case OFF -> "gray";
            case FIRST -> "yellow";
            case ONLY -> "gold";
         };
      } else if (isInsideButton(this.ownedOnlyButton, number, value)) {
         boolean onlyOwned = MenuStateStore.onlyOwnedIngredients();
         text2 = "Only ingredients I own: " + (onlyOwned ? "on" : "off");
         value2 = onlyOwned
            ? "Best-snack search only uses items in your inventory or the Tom's storage terminal you opened this from."
            : "Best-snack search may use any ingredient.";
         text3 = onlyOwned ? "gold" : "gray";
      } else if (isInsideButton(this.habitatButton, number, value)) {
         boolean practicalHabitats = MenuStateStore.practicalHabitats();
         text2 = "Realistic habitats: " + (practicalHabitats ? "on" : "off");
         value2 = practicalHabitats ? "Skip odd results, like land Pokémon in oceans." : "Show every location allowed by the spawn files.";
         text3 = practicalHabitats ? "aqua" : "gray";
      } else if (isInsideButton(this.exclusionsButton, number, value)) {
         int excludedCount = MenuStateStore.excludedIngredients().size();
         text2 = "Excluded ingredients: " + excludedCount;
         value2 = "Click to choose ingredients the best-snack search must never use.";
         text3 = excludedCount > 0 ? "dark_purple" : "gray";
      } else if (isInsideButton(this.shinyChanceButton, number, value)) {
         boolean maximizeShinyChance = MenuStateStore.maximizeShinyChance();
         text2 = "Shiny boost: " + (maximizeShinyChance ? "on" : "off");
         value2 = maximizeShinyChance ? "Use the best shiny boosts, plus one ingredient for this Pokémon." : "Focus on the highest spawn odds.";
         text3 = maximizeShinyChance ? "white" : "gray";
      } else if (isInsideButton(this.copyItemButton, number, value)) {
         text2 = "Copy /give command";
         value2 = "Copy a ready-to-paste command. Colors are removed.";
         text3 = "aqua";
      } else if (isInsideButton(this.rememberButton, number, value)) {
         boolean rememberEnabled = MenuStateStore.rememberEnabled();
         text2 = "Remember choices: " + (rememberEnabled ? "on" : "off");
         value2 = "Save your Pokémon, seasonings, biome, and results.";
         text3 = rememberEnabled ? "green" : "gray";
      } else if (isInsideButton(this.cycleSpritesButton, number, value)) {
         text2 = "Moving sprites: " + (this.pokemonSpritesCycle ? "on" : "off");
         value2 = "Let Pokémon pictures switch between their forms.";
         text3 = this.pokemonSpritesCycle ? "blue" : "gray";
      } else if (isInsideButton(this.reloadButton, number, value)) {
         text2 = "Reload Pokémon data";
         value2 = "Check your installed mods again for Pokémon and spawn changes.";
         text3 = "aqua";
      }

      if (text2 != null) {
         ArrayList arrayList = new ArrayList();
         Formatting byName = Formatting.byName(text3);
         MutableText value3 = Text.literal(text2);
         if (byName != null) {
            value3 = value3.formatted(byName);
         }

         arrayList.add(value3);
         if (value2 != null) {
            arrayList.add(Text.literal(value2));
         }

         context.drawTooltip(this.textRenderer, arrayList, number, value);
      }
   }

   private void drawButtonHighlight(DrawContext context, ButtonWidget button, int number) {
      if (button != null) {
         int value = button.getX();
         int y2 = button.getY();
         int width2 = button.getWidth();
         int height2 = button.getHeight();
         context.fill(value, y2, value + width2, y2 + 1, number);
         context.fill(value, y2 + height2 - 1, value + width2, y2 + height2, number);
         context.fill(value, y2, value + 1, y2 + height2, number);
         context.fill(value + width2 - 1, y2, value + width2, y2 + height2, number);
      }
   }

   private void renderSearchClear(DrawContext context, int number, int value) {
      if (this.searchClearVisible()) {
         boolean flag = number >= this.searchClearX
            && number < this.searchClearX + this.searchClearSize
            && value >= this.searchClearY
            && value < this.searchClearY + this.searchClearSize;
         context.fill(
            this.searchClearX,
            this.searchClearY,
            this.searchClearX + this.searchClearSize,
            this.searchClearY + this.searchClearSize,
            flag ? -8947849 : -11250604
         );
         context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("×"), this.searchClearX + this.searchClearSize / 2, this.searchClearY + 4, 16777215);
      }
   }

   private boolean renderSnackPreview(DrawContext context, int number, int value) {
      int snackPreviewX2 = this.snackPreviewX;
      int snackPreviewY2 = this.snackPreviewY;
      context.fill(snackPreviewX2, snackPreviewY2, snackPreviewX2 + 20, snackPreviewY2 + 20, -1067491489);
      context.fill(snackPreviewX2, snackPreviewY2, snackPreviewX2 + 20, snackPreviewY2 + 1, -4737097);
      context.fill(snackPreviewX2, snackPreviewY2 + 19, snackPreviewX2 + 20, snackPreviewY2 + 20, -4737097);
      context.fill(snackPreviewX2, snackPreviewY2, snackPreviewX2 + 1, snackPreviewY2 + 20, -4737097);
      context.fill(snackPreviewX2 + 19, snackPreviewY2, snackPreviewX2 + 20, snackPreviewY2 + 20, -4737097);
      if (!this.snackPreviewStack.isEmpty()) {
         context.drawItem(this.snackPreviewStack, snackPreviewX2 + 2, snackPreviewY2 + 2);
      }

      return number >= snackPreviewX2 && number < snackPreviewX2 + 20 && value >= snackPreviewY2 && value < snackPreviewY2 + 20;
   }

   private void renderSeasoningIcons(DrawContext context) {
      int number = this.uiTop + 36;

      for (int i = 0; i < 3; i++) {
         int value = this.rightPanelX + 6;
         int number2 = number + i * 28;
         context.fill(value, number2, value + 20, number2 + 20, -1067491489);
         context.fill(value, number2, value + 20, number2 + 1, -4737097);
         context.fill(value, number2 + 20 - 1, value + 20, number2 + 20, -4737097);
         context.fill(value, number2, value + 1, number2 + 20, -4737097);
         context.fill(value + 20 - 1, number2, value + 20, number2 + 20, -4737097);
         ItemStack seasoningStack = this.seasoningStack(this.selected[i]);
         if (!seasoningStack.isEmpty()) {
            context.drawItem(seasoningStack, value + 2, number2 + 2);
         }
      }
   }

   private ItemStack seasoningStack(Seasoning seasoning) {
      if (seasoning != null && seasoning != Seasoning.NONE) {
         String itemId = seasoning.itemId();
         if (itemId != null && !itemId.isBlank()) {
            Item item = Registries.ITEM.get(Identifier.of(itemId));
            return item == null ? ItemStack.EMPTY : new ItemStack(item);
         } else {
            return ItemStack.EMPTY;
         }
      } else {
         return ItemStack.EMPTY;
      }
   }

   private SnackCalculatorScreen.RenderedPokemonCell renderMainPokemonGrid(DrawContext context, int number, int value) {
      this.renderedPokemonCells.clear();
      SnackCalculatorScreen.RenderedPokemonCell renderedPokemonCell = null;
      int number2 = this.pokemonGridTop - (int)Math.round(this.pokemonScrollPixels);
      context.enableScissor(
         this.presentationClipFloor(this.pokemonGridX),
         this.presentationClipFloor(this.pokemonGridTop),
         this.presentationClipCeil(this.pokemonGridX + this.pokemonGridWidth),
         this.presentationClipCeil(this.pokemonGridBottom)
      );

      try {
         for (SnackCalculatorScreen.PokemonLayoutRow pokemonLayoutRow : this.pokemonLayoutRows) {
            if (number2 + pokemonLayoutRow.height() > this.pokemonGridTop && number2 < this.pokemonGridBottom) {
               if (pokemonLayoutRow.header() != null) {
                  int number3 = number2 + 5;
                  context.drawTextWithShadow(this.textRenderer, Text.literal(pokemonLayoutRow.header()), this.pokemonGridX + 4, number3, -921103);
                  int value3 = number2 + 20 - 3;
                  context.fill(this.pokemonGridX + 4, value3, this.pokemonGridX + this.pokemonGridWidth - 4, value3 + 1, 1888121487);
               } else {
                  for (int i = 0; i < pokemonLayoutRow.pokemon().size(); i++) {
                     SpeciesInfo species = pokemonLayoutRow.pokemon().get(i);
                     int number3 = this.pokemonGridX + i * (this.pokemonCellWidth + 2);
                     SnackCalculatorScreen.RenderedPokemonCell renderedPokemonCell2 = new SnackCalculatorScreen.RenderedPokemonCell(
                        species, number3, number2, this.pokemonCellWidth, this.pokemonCellSize
                     );
                     this.renderedPokemonCells.add(renderedPokemonCell2);
                     boolean flag = value >= this.pokemonGridTop && value < this.pokemonGridBottom && renderedPokemonCell2.contains(number, value);
                     if (flag) {
                        renderedPokemonCell = renderedPokemonCell2;
                     }

                     this.renderPokemonTile(context, renderedPokemonCell2, flag);
                  }
               }
            }

            number2 += pokemonLayoutRow.height();
         }
      } finally {
         context.disableScissor();
      }

      int value2 = this.pokemonGridX + this.pokemonGridWidth + 2;
      context.fill(value2, this.pokemonGridTop, value2 + 4, this.pokemonGridBottom, 1345664309);
      int mainPokemonMaxScrollPixels = this.mainPokemonMaxScrollPixels();
      if (mainPokemonMaxScrollPixels > 0) {
         int number3 = this.pokemonGridBottom - this.pokemonGridTop;
         int mainPokemonThumbHeight = this.mainPokemonThumbHeight();
         int value3 = this.pokemonGridTop + (int)Math.round((number3 - mainPokemonThumbHeight) * (this.pokemonScrollPixels / mainPokemonMaxScrollPixels));
         context.fill(value2, value3, value2 + 4, value3 + mainPokemonThumbHeight, this.draggingPokemonScrollbar ? -1644826 : -4671304);
      }

      return renderedPokemonCell;
   }

   private void renderPokemonTile(DrawContext context, SnackCalculatorScreen.RenderedPokemonCell renderedPokemonCell, boolean flag) {
      int number = renderedPokemonCell.x();
      int value = renderedPokemonCell.y();
      boolean flag2 = this.selectedPokemon != null && this.selectedPokemon.key().equals(renderedPokemonCell.info().key());
      int number2 = flag ? -797477001 : -1067491489;
      context.fill(number, value, number + renderedPokemonCell.width(), value + renderedPokemonCell.height(), number2);
      int value2 = flag2 ? -171 : -4737097;
      context.fill(number, value, number + renderedPokemonCell.width(), value + 1, value2);
      context.fill(number, value + renderedPokemonCell.height() - 1, number + renderedPokemonCell.width(), value + renderedPokemonCell.height(), value2);
      context.fill(number, value, number + 1, value + renderedPokemonCell.height(), value2);
      context.fill(number + renderedPokemonCell.width() - 1, value, number + renderedPokemonCell.width(), value + renderedPokemonCell.height(), value2);
      int iconSize = PokemonZoomOverlay.iconSize();
      int number3 = number + (renderedPokemonCell.width() - iconSize) / 2;
      int max = Math.max(8, Math.min(renderedPokemonCell.height() - 8, (int)Math.round(renderedPokemonCell.height() * 0.38)));
      int value3 = value + max - iconSize / 2;
      MinimapSpriteResolver.SpriteRef spriteRef = flag2 && this.selectedSpawnForm != null
         ? MinimapSpriteResolver.spriteForSpawnForm(renderedPokemonCell.info(), this.selectedSpawnForm, this.selectedFormLabel())
         : MinimapSpriteResolver.spriteFor(renderedPokemonCell.info(), this.pokemonSpritesCycle);
      if (spriteRef != null) {
         MinimapSpriteResolver.useNearest(spriteRef);
         context.drawTexture(
            spriteRef.texture(), number3, value3, iconSize, iconSize, 0.0F, 0.0F, spriteRef.textureWidth(), spriteRef.textureHeight(), spriteRef.textureWidth(), spriteRef.textureHeight()
         );
      } else {
         ItemStack iconFor = PokemonIconFactory.iconFor(renderedPokemonCell.info());
         if (!iconFor.isEmpty()) {
            this.drawScaledPokemonItemIcon(context, iconFor, number3, value3, iconSize);
         }
      }

      if (renderedPokemonCell.height() >= 26) {
         String mainPokemonLabel = this.mainPokemonLabel(renderedPokemonCell.info());
         int number4 = flag2 ? 16777045 : 16777215;
         int value4 = value + Math.max(4, renderedPokemonCell.height() - 11);
         this.drawAdaptiveCenteredText(context, mainPokemonLabel, number + renderedPokemonCell.width() / 2, value4, Math.max(8, renderedPokemonCell.width() - 4), number4);
      }

      boolean favoritePokemon = MenuStateStore.isFavoritePokemon(renderedPokemonCell.info().key());
      if (renderedPokemonCell.width() >= 14 && renderedPokemonCell.height() >= 14) {
         context.drawTextWithShadow(this.textRenderer, favoritePokemon ? "★" : "☆", number + renderedPokemonCell.width() - 8, value + 1, favoritePokemon ? 16777045 : 14211288);
      }
   }

   private void drawScaledPokemonItemIcon(DrawContext context, ItemStack stack, int number, int value, int number2) {
      float max = Math.max(1.0F, number2 / 16.0F);
      context.getMatrices().push();

      try {
         context.getMatrices().translate(number, value, 0.0F);
         context.getMatrices().scale(max, max, 1.0F);
         context.drawItem(stack, 0, 0);
      } finally {
         context.getMatrices().pop();
      }
   }

   private boolean handlePokemonSortMenuClick(double amount, double value) {
      if (this.pokemonSortButton == null) {
         return false;
      }

      int number = this.pokemonSortButton.getX();
      int number2 = this.pokemonSortButton.getY() + this.pokemonSortButton.getHeight() + 1;
      int max = Math.max(86, this.pokemonSortButton.getWidth());
      byte value2 = 18;
      SnackCalculatorScreen.PokemonSortMode[] values = SnackCalculatorScreen.PokemonSortMode.values();
      if (!(amount < number) && !(amount >= number + max) && !(value < number2) && !(value >= number2 + value2 * values.length)) {
         int number3 = (int)((value - number2) / value2);
         if (number3 >= 0 && number3 < values.length) {
            this.pokemonSortMode = values[number3];
            this.saveBrowserPreferences();
            this.pokemonSortMenuOpen = false;
            this.resetPokemonScroll();
            this.rebuildMainPokemonFilter();
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private void renderPokemonSortDropdown(DrawContext context, int number, int value) {
      OverlayZ.push(context);
      if (this.pokemonSortMenuOpen && this.pokemonSortButton != null) {
         int x2 = this.pokemonSortButton.getX();
         int number2 = this.pokemonSortButton.getY() + this.pokemonSortButton.getHeight() + 1;
         int max = Math.max(86, this.pokemonSortButton.getWidth());
         byte value2 = 18;
         SnackCalculatorScreen.PokemonSortMode[] values = SnackCalculatorScreen.PokemonSortMode.values();
         context.fill(x2 - 2, number2 - 2, x2 + max + 2, number2 + value2 * values.length + 2, -15265255);

         for (int i = 0; i < values.length; i++) {
            int number3 = number2 + i * value2;
            boolean flag = number >= x2 && number < x2 + max && value >= number3 && value < number3 + value2;
            context.fill(x2, number3, x2 + max, number3 + value2, flag ? -8947849 : -11250604);
            context.fill(x2, number3 + value2 - 1, x2 + max, number3 + value2, 1883258944);
            int value3 = values[i] == this.pokemonSortMode ? 16777045 : 16777215;
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(values[i].label), x2 + max / 2, number3 + 5, value3);
         }

         OverlayZ.pop(context);
      } else {
         OverlayZ.pop(context);
      }
   }

   private static boolean isInsideWidget(TextFieldWidget field, double amount, double value) {
      return field != null && amount >= field.getX() && amount < field.getX() + field.getWidth() && value >= field.getY() && value < field.getY() + field.getHeight();
   }

   private static boolean isInsideButton(ButtonWidget button, double amount, double value) {
      return button != null && amount >= button.getX() && amount < button.getX() + button.getWidth() && value >= button.getY() && value < button.getY() + button.getHeight();
   }

   private void drawAdaptiveCenteredText(DrawContext context, String value, int number, int number2, int value2, int number3) {
      if (value != null && !value.isBlank()) {
         int width2 = this.textRenderer.getWidth(value);
         if (width2 <= value2) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(value), number, number2, number3);
         } else {
            float max = Math.max(0.38F, (float)value2 / width2);
            context.getMatrices().push();
            context.getMatrices().translate(number, number2, 0.0F);
            context.getMatrices().scale(max, max, 1.0F);
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(value), 0, 0, number3);
            context.getMatrices().pop();
         }
      }
   }

   public boolean isTypingInSearch() {
      return this.pokemonSearchField != null && this.pokemonSearchField.isFocused();
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if (InlineFormDropdown.keyPressed(this, keyCode)) {
         return true;
      }

      MinecraftClient instance = MinecraftClient.getInstance();
      if (this.giveAmountField != null && this.giveAmountField.isFocused()) {
         if (keyCode == 257 || keyCode == 335) {
            this.commitGiveAmountField();
            this.giveAmountField.setFocused(false);
            return true;
         } else if (keyCode == 256) {
            this.close();
            return true;
         } else {
            super.keyPressed(keyCode, scanCode, modifiers);
            return true;
         }
      } else if (this.isTypingInSearch()) {
         if (keyCode == 256) {
            this.close();
            return true;
         } else {
            super.keyPressed(keyCode, scanCode, modifiers);
            return true;
         }
      } else {
         if (!PokeSnackCalcClient.matchesOpenCalculatorKey(keyCode, scanCode) && (instance == null || !instance.options.inventoryKey.matchesKey(keyCode, scanCode))) {
            return super.keyPressed(keyCode, scanCode, modifiers);
         }

         this.close();
         return true;
      }
   }

   @Override
   public void close() {
      if (this.giveAmountField != null) {
         this.commitGiveAmountField();
      }

      this.saveBrowserPreferences();
      this.saveRememberedState();
      MinecraftClient.getInstance().setScreen(this.parent);
      DiskCacheStore.releaseRuntimeCaches();
   }

   @Override
   public boolean shouldPause() {
      return false;
   }

   private static boolean lambda$matchingSpawnFormKey$30(DataIndex.FormSpawnOption formSpawnOption) {
      return formSpawnOption.key().equals("__base__");
   }

   private void lambda$openSelectedFormPicker$26(String value) {
      this.selectedSpawnForm = value != null && !value.isBlank() ? value : null;
      this.refreshAvailableBiomes();
      if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
         this.selectedBiomeId = null;
      }

      if (this.selectedSpawnForm == null) {
         String text2 = "Any form";
      } else {
         this.selectedFormLabel();
      }

      this.statusLine = this.selectedTargetDisplayName();
      String selectedSpawnFilter = this.selectedSpawnFilter();
      this.outputLines = List.of(
         selectedSpawnFilter == null && this.selectedSpawnForm != null
            ? "This is a cosmetic form and uses the species' shared spawn pool."
            : (
               selectedSpawnFilter != null && selectedSpawnFilter.startsWith("__missing_form_route__:")
                  ? "No installed wild spawn route was found for this form. Reload Data after checking the installed datapacks."
                  : "This form has a distinct installed spawn route and will be targeted separately."
            )
      );
      this.resultsScrollOffset = 0;
      this.refreshButtonLabels();
      this.saveRememberedState();
   }

   /**
    * @param snapshot the zone as the server would see it now
    * @param modelled the zone the odds were computed on: {@code snapshot}, or the same zone ignoring mobs when they block every spot
    */
   private record LocalCalculation(LocalSnapshot snapshot, LocalSnapshot modelled, LocalSpawnModel.Outcome current, List<LocalSpawnModel.RankedRecipe> best) {
   }

   private record BestCalculation(BestPokeSnackOptimizer.OptimizationResult biomeResult, StructureEstimateOptimizer.Result structureEstimate) {
   }

   private record MainScoredPokemon(SpeciesInfo info, int score) {
   }

   private enum PokemonFavoriteMode {
      OFF,
      FIRST,
      ONLY;

      SnackCalculatorScreen.PokemonFavoriteMode next() {
         return switch (this) {
            case OFF -> FIRST;
            case FIRST -> ONLY;
            case ONLY -> OFF;
         };
      }
   }

   private record PokemonLayoutRow(String header, List<SpeciesInfo> pokemon, int height) {
      static SnackCalculatorScreen.PokemonLayoutRow header(String value) {
         return new SnackCalculatorScreen.PokemonLayoutRow(value, List.of(), 20);
      }

      static SnackCalculatorScreen.PokemonLayoutRow pokemon(List<SpeciesInfo> species, int number) {
         return new SnackCalculatorScreen.PokemonLayoutRow(null, List.copyOf(species), number);
      }
   }

   private enum PokemonSortMode {
      POKEDEX("Dex #"),
      NAME_AZ("A-Z"),
      NAME_ZA("Z-A");

      private final String label;

      PokemonSortMode(String label) {
         this.label = label;
      }
   }

   private record RenderedPokemonCell(SpeciesInfo info, int x, int y, int width, int height) {
      boolean contains(double amount, double value) {
         return amount >= this.x && amount < this.x + this.width && value >= this.y && value < this.y + this.height;
      }

      boolean isOnStar(double amount, double value) {
         return amount >= this.x + this.width - 11 && amount < this.x + this.width && value >= this.y && value < this.y + 11;
      }
   }

   private record ResultVisualLine(
      String text,
      int color,
      float scale,
      List<ItemStack> tooltip,
      int tooltipStart,
      int tooltipEnd,
      List<String> textTooltip,
      String actionKey,
      int actionStart,
      int actionEnd
   ) {
      ResultVisualLine(String value, int number, float amount, List<ItemStack> stacks) {
         this(
            value,
            number,
            amount,
            stacks,
            stacks != null && !stacks.isEmpty() ? 0 : -1,
            stacks != null && !stacks.isEmpty() && value != null ? value.length() : -1,
            List.of(),
            null,
            -1,
            -1
         );
      }

      ResultVisualLine(String value, int number, float amount, List<ItemStack> stacks, int number2, int value2) {
         this(value, number, amount, stacks, number2, value2, List.of(), null, -1, -1);
      }
   }
}
