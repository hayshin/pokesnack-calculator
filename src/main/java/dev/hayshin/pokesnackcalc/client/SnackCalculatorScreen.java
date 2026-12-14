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
      String searchText = this.pokemonSearchField == null ? "" : this.pokemonSearchField.getText();
      this.uiWidth = Math.max(280, this.width - 16);
      this.uiLeft = Math.max(8, (this.width - this.uiWidth) / 2);
      this.uiTop = 24;
      boolean fromTomTerminal = TomStorageBridge.isTomTerminalScreen(this.parent);
      this.pokemonCellSize = PokemonZoomOverlay.boxSize();
      int seasoningLabelWidth = this.longestSeasoningButtonWidth();
      int biomeButtonWidth = Math.max(144, this.textRenderer.getWidth("Select biome for Pokémon...") + 16);
      int wantedRightWidth = Math.max(seasoningLabelWidth + 30 + 10 + biomeButtonWidth, fromTomTerminal ? 326 : 290);
      this.rightPanelWidth = Math.max(250, Math.min(wantedRightWidth, Math.max(250, this.uiWidth - 270 - 12)));
      this.leftPanelWidth = Math.max(220, this.uiWidth - this.rightPanelWidth - 12);
      int gridWidth = Math.max(1, this.leftPanelWidth - 7);
      int columns = Math.max(1, (gridWidth + 2) / (this.pokemonCellSize + 2));
      int snappedGridWidth = columns * (this.pokemonCellSize + 2) - 2;
      if (snappedGridWidth + 7 >= 220 && snappedGridWidth < gridWidth) {
         this.leftPanelWidth = snappedGridWidth + 7;
      }

      this.rightPanelX = this.uiLeft + this.leftPanelWidth + 12;
      this.rightPanelWidth = Math.max(1, this.uiWidth - this.leftPanelWidth - 12);
      if (this.outputLines.isEmpty()) {
         this.statusLine = PerformanceWarmup.species().size() + " Pokémon detected";
         this.outputLines = List.of("Pick a Pokémon and press Calculate best PokéSnack, or pick seasonings and a biome and press Simulate snack.");
      }

      int searchY = this.uiTop + 18;
      byte sortWidth = 68;
      byte toggleWidth = 20;
      byte gap = 4;
      int searchWidth = Math.min(260, Math.max(112, this.leftPanelWidth - sortWidth - toggleWidth * 4 - gap * 5));
      this.pokemonSearchField = new TextFieldWidget(this.textRenderer, this.uiLeft, searchY, searchWidth, 20, Text.literal("Search Pokémon"));
      this.pokemonSearchField.setMaxLength(100);
      this.pokemonSearchField.setPlaceholder(Text.literal("Search Pokémon..."));
      this.pokemonSearchField.setChangedListener(item -> {
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      });
      this.addDrawableChild(this.pokemonSearchField);
      this.searchClearSize = 16;
      this.searchClearX = this.uiLeft + searchWidth - this.searchClearSize - 2;
      this.searchClearY = searchY + 2;
      int sortX = this.uiLeft + searchWidth + gap;
      this.pokemonSortButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.pokemonSortMenuOpen = !this.pokemonSortMenuOpen).dimensions(sortX, searchY, sortWidth, 20).build()
      );
      int namesX = sortX + sortWidth + gap;
      this.pokemonNamesButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("N"), item -> {
         this.pokemonNamesShown = !this.pokemonNamesShown;
         this.saveBrowserPreferences();
         this.updateMainPokemonControls();
      }).dimensions(namesX, searchY, toggleWidth, 20).build());
      int formsX = namesX + toggleWidth + gap;
      this.pokemonFormsButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("F"), item -> {
         this.pokemonFormsOnly = !this.pokemonFormsOnly;
         this.saveBrowserPreferences();
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      }).dimensions(formsX, searchY, toggleWidth, 20).build());
      int regionX = formsX + toggleWidth + gap;
      this.pokemonRegionButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("R"), item -> {
         this.pokemonRegionGrouped = !this.pokemonRegionGrouped;
         this.saveBrowserPreferences();
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      }).dimensions(regionX, searchY, toggleWidth, 20).build());
      int favoritesX = regionX + toggleWidth + gap;
      this.pokemonFavoritesButton = this.addDrawableChild(ButtonWidget.builder(Text.empty(), item -> {
         this.pokemonFavoriteMode = this.pokemonFavoriteMode.next();
         this.resetPokemonScroll();
         this.rebuildMainPokemonFilter();
      }).dimensions(favoritesX, searchY, toggleWidth, 20).build());
      this.pokemonGridX = this.uiLeft;
      this.pokemonGridTop = searchY + 26;
      this.pokemonGridBottom = Math.max(this.pokemonGridTop + 48, this.height - 86);
      this.pokemonGridWidth = this.leftPanelWidth - 7;
      this.pokemonColumns = Math.max(1, (this.pokemonGridWidth + 2) / (this.pokemonCellSize + 2));
      this.pokemonCellWidth = this.pokemonCellSize;
      int lowerY = this.pokemonLowerControlsY = this.pokemonGridBottom + 30;
      byte ownedWidth = 20;
      byte habitatWidth = 20;
      byte exclusionsWidth = 20;
      byte shinyWidth = 20;
      int calculateWidth = Math.max(112, this.textRenderer.getWidth("Calculate best PokéSnack") + 14);
      byte deselectWidth = 20;
      int pokemonButtonWidth = Math.max(108, Math.min(this.longestSelectedPokemonButtonWidth(), this.leftPanelWidth - deselectWidth - calculateWidth - ownedWidth - habitatWidth - exclusionsWidth - shinyWidth - 30));
      int pokemonButtonX = this.uiLeft + deselectWidth + 4;
      this.deselectPokemonButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("×"), item -> this.deselectPokemon()).dimensions(this.uiLeft, lowerY, deselectWidth, 20).build()
      );
      this.deselectPokemonButton.active = this.selectedPokemon != null;
      this.pokemonButton = this.addDrawableChild(
         ButtonWidget.builder(this.selectedPokemonButtonText(), item -> this.openSelectedFormPicker()).dimensions(pokemonButtonX, lowerY, pokemonButtonWidth, 20).build()
      );
      this.pokemonButton.active = this.selectedPokemon != null && !this.allFormChoices(this.selectedPokemon).isEmpty();
      int calculateX = pokemonButtonX + pokemonButtonWidth + 6;
      this.calculateButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal(this.calculating ? "Calculating..." : "Calculate best PokéSnack"), item -> this.calculateBestPokeSnack())
            .dimensions(calculateX, lowerY, calculateWidth, 20)
            .build()
      );
      this.calculateButton.active = !this.calculating;
      int ownedX = calculateX + calculateWidth + 4;
      this.ownedOnlyButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleOnlyOwnedIngredients()).dimensions(ownedX, lowerY, ownedWidth, 20).build()
      );
      int habitatX = ownedX + ownedWidth + 4;
      this.habitatButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.togglePracticalHabitats()).dimensions(habitatX, lowerY, habitatWidth, 20).build()
      );
      int exclusionsX = habitatX + habitatWidth + 4;
      this.exclusionsButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.openIngredientExclusions()).dimensions(exclusionsX, lowerY, exclusionsWidth, 20).build()
      );
      int shinyX = exclusionsX + exclusionsWidth + 4;
      this.shinyChanceButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleMaximizeShinyChance()).dimensions(shinyX, lowerY, shinyWidth, 20).build()
      );
      int seasoningTop = this.uiTop + 36;
      int seasoningButtonWidth = Math.max(72, Math.min(seasoningLabelWidth, Math.max(72, this.rightPanelWidth - 122)));
      int seasoningColumnWidth = seasoningButtonWidth + 30;
      this.seasoningButtons.clear();

      for (int i = 0; i < 3; i++) {
         int slot = i;
         ButtonWidget button = ButtonWidget.builder(Text.literal(shortName(this.selected[i])), item -> this.openSeasoningPicker(slot))
            .dimensions(this.rightPanelX + 20 + 10, seasoningTop + i * 28, seasoningButtonWidth, 20)
            .build();
         this.seasoningButtons.add(button);
         this.addDrawableChild(button);
      }

      int biomeX = this.rightPanelX + seasoningColumnWidth + 10;
      int biomeWidth = Math.max(44, this.rightPanelX + this.rightPanelWidth - biomeX);
      this.biomeHeaderX = biomeX + 4;
      this.biomeButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal(this.biomeButtonText()), item -> this.openBiomePicker()).dimensions(biomeX, seasoningTop, biomeWidth, 20).build()
      );
      this.currentBiomeButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Current biome"), item -> this.useCurrentBiome())
            .dimensions(biomeX, seasoningTop + 28, Math.max(20, biomeWidth - 26), 20)
            .build()
      );
      this.clearInputsButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("×"), item -> {
         TomStorageBridge.clearInputs(this);
         this.refreshButtonLabels();
      }).dimensions(biomeX + biomeWidth - 22, seasoningTop + 28, 22, 20).build());
      int giveY = seasoningTop + 92;
      int[] presetAmounts = new int[]{1, 16, 32, 64};
      int[] presetWidths = new int[]{18, 24, 24, 24};
      byte presetGap = 3;
      this.snackPreviewX = this.rightPanelX + 2;
      this.snackPreviewY = giveY;
      int giveX = this.snackPreviewX + 26;
      boolean wrapAmountRow = this.rightPanelWidth < (fromTomTerminal ? 314 : 278);
      int giveWidth = this.textRenderer.getWidth("Give") + 12;
      this.giveSnackButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Give"), item -> this.giveSelectedSnack()).dimensions(giveX, giveY, giveWidth, 20).build()
      );
      int copyX = giveX + giveWidth + 3;
      this.copyItemButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.copySelectedSnackItem()).dimensions(copyX, giveY, 20, 20).build()
      );
      int afterCopyX = copyX + 23;
      if (fromTomTerminal) {
         int pullWidth = this.textRenderer.getWidth("Pull") + 12;
         this.pullIngredientsButton = this.addDrawableChild(
            ButtonWidget.builder(Text.literal("Pull"), item -> TomStorageBridge.beginPull(this)).dimensions(afterCopyX, giveY, pullWidth, 20).build()
         );
         afterCopyX += pullWidth + 3;
      } else {
         this.pullIngredientsButton = null;
         this.pullFullRecipeButton = null;
      }

      int amountY = wrapAmountRow ? giveY + 24 : giveY;
      int minusX = wrapAmountRow ? this.rightPanelX + 2 : afterCopyX;
      this.giveMinusButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("-"), item -> this.changeGiveAmount(-1)).dimensions(minusX, amountY, 18, 20).build()
      );
      int amountFieldX = minusX + 21;
      this.giveAmountField = new TextFieldWidget(this.textRenderer, amountFieldX, amountY, 24, 20, Text.literal("Give amount"));
      this.giveAmountField.setMaxLength(2);
      this.giveAmountField.setText(String.valueOf(this.giveAmount));
      this.giveAmountField.setChangedListener(this::onGiveAmountTyped);
      this.addDrawableChild(this.giveAmountField);
      int plusX = amountFieldX + 27;
      this.givePlusButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("+"), item -> this.changeGiveAmount(1)).dimensions(plusX, amountY, 18, 20).build()
      );
      int presetX = plusX + 24;
      this.givePresetButtons.clear();

      for (int i = 0; i < presetAmounts.length; i++) {
         int presetAmount = presetAmounts[i];
         ButtonWidget presetButton = this.addDrawableChild(
            ButtonWidget.builder(Text.literal(String.valueOf(presetAmount)), item -> this.setGiveAmount(presetAmount))
               .dimensions(presetX, amountY + 1, presetWidths[i], 18)
               .build()
         );
         this.givePresetButtons.add(presetButton);
         presetX += presetWidths[i] + presetGap;
      }

      int simulateY = amountY + 28;
      this.simulateButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Simulate snack"), item -> this.simulate()).dimensions(this.rightPanelX + 2, simulateY, 112, 20).build()
      );
      if (fromTomTerminal) {
         this.pullFullRecipeButton = this.addDrawableChild(
            ButtonWidget.builder(Text.empty(), item -> this.togglePullFullRecipeAmount()).dimensions(this.rightPanelX + 120, simulateY, 126, 20).build()
         );
      }

      int simulateHereY = simulateY + 24;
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

      int reloadX = this.uiLeft + 48;
      this.reloadButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.reloadData()).dimensions(reloadX, this.height - 28, 20, 20).build()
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
            this.statusLine = "Saved biome isn't in this world";
            this.outputLines = List.of("Calculate again to find a location here.");
            this.resultsScrollOffset = 0;
         }
      }

      DataIndex index = DataIndex.get();
      if (!this.refreshingVisualLayout) {
         StructureSelectorPolicy.logAudit(index);
      }

      if (this.statusLine.isBlank() && !this.restoredRememberedState) {
         this.statusLine = index.browserSpecies().size() + " wild Pokémon detected";
         this.outputLines = List.of("Pick a Pokémon and press Calculate best PokéSnack, or pick seasonings and a biome and press Simulate snack.");
      }

      if (!searchText.isEmpty()) {
         this.pokemonSearchField.setText(searchText);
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
         double guiScale = 2.0;

         try {
            guiScale = Math.max(1.0, this.client.getWindow().getScaleFactor());
         } catch (Throwable error) {
         }

         double pixelWidth = this.width * guiScale;
         double pixelHeight = this.height * guiScale;
         double pixelScale = Math.min(2.0, Math.min(pixelWidth / 800.0, pixelHeight / 450.0));
         pixelScale = Math.max(0.1, pixelScale);
         this.presentationScale = pixelScale / guiScale;
         this.presentationVirtualWidth = Math.max(1, (int)Math.round(this.width / this.presentationScale));
         this.presentationVirtualHeight = Math.max(1, (int)Math.round(this.height / this.presentationScale));
         this.width = this.presentationVirtualWidth;
         this.height = this.presentationVirtualHeight;
      }
   }

   private double presentationMouseX(double mouseX) {
      return mouseX / Math.max(1.0E-4, this.presentationScale);
   }

   private double presentationMouseY(double mouseY) {
      return mouseY / Math.max(1.0E-4, this.presentationScale);
   }

   private int presentationClipFloor(int coordinate) {
      return (int)Math.floor(coordinate * this.presentationScale);
   }

   private int presentationClipCeil(int coordinate) {
      return (int)Math.ceil(coordinate * this.presentationScale);
   }

   private void rebuildMainPokemonFilter() {
      if (this.pokemonSearchField != null) {
         String query = SpeciesInfo.normalize(this.pokemonSearchField.getText());
         Set<String> favorites = MenuStateStore.favoritePokemonKeys();
         Set<String> formSpecies = this.pokemonFormsOnly ? this.selectableFormPokemonKeys() : Set.of();
         List<SnackCalculatorScreen.MainScoredPokemon> scored = new ArrayList<>();

         for (SpeciesInfo species : PerformanceWarmup.species()) {
            int score;
            if ((!this.pokemonFormsOnly || formSpecies.contains(species.key()))
               && (this.pokemonFavoriteMode != SnackCalculatorScreen.PokemonFavoriteMode.ONLY || favorites.contains(species.key()))
               && (score = query.isBlank() ? 0 : mainPokemonScore(species, query)) < 1000) {
               scored.add(new SnackCalculatorScreen.MainScoredPokemon(species, score));
            }
         }

         Comparator<SnackCalculatorScreen.MainScoredPokemon> baseComparator = this.mainPokemonComparator(this.pokemonSortMode);
         Comparator<SnackCalculatorScreen.MainScoredPokemon> comparator = baseComparator;
         if (this.pokemonFavoriteMode == SnackCalculatorScreen.PokemonFavoriteMode.FIRST) {
            comparator = Comparator.<SnackCalculatorScreen.MainScoredPokemon>comparingInt(entry -> favorites.contains(entry.info().key()) ? 0 : 1).thenComparing(comparator);
         }

         if (this.pokemonRegionGrouped) {
            comparator = Comparator.<SnackCalculatorScreen.MainScoredPokemon>comparingInt(entry -> regionOrder(entry.info())).thenComparing(comparator);
         }

         this.mainPokemonFiltered = scored.stream().sorted(comparator).map(SnackCalculatorScreen.MainScoredPokemon::info).toList();
         this.rebuildPokemonLayoutRows();
         double maxScroll = this.mainPokemonMaxScrollPixels();
         this.pokemonScrollTarget = Math.max(0.0, Math.min(maxScroll, this.pokemonScrollTarget));
         this.pokemonScrollPixels = Math.max(0.0, Math.min(maxScroll, this.pokemonScrollPixels));
         this.updateMainPokemonControls();
         this.updatePokemonLowerControlsPosition();
      }
   }

   private Comparator<SnackCalculatorScreen.MainScoredPokemon> mainPokemonComparator(SnackCalculatorScreen.PokemonSortMode mode) {
      Comparator byDex = Comparator.comparingInt(SpeciesInfo::nationalPokedexNumber).thenComparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER);

      Comparator bySpecies = switch (mode) {
         case POKEDEX -> byDex;
         case NAME_AZ -> Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER);
         case NAME_ZA -> Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER).reversed();
      };
      return Comparator.comparing(SnackCalculatorScreen.MainScoredPokemon::info, bySpecies);
   }

   private Set<String> selectableFormPokemonKeys() {
      if (this.selectableFormPokemonKeys != null) {
         return this.selectableFormPokemonKeys;
      }

      HashSet keys = new HashSet<>(DataIndex.get().selectableSpawnFormSpeciesKeys());
      keys.remove("spinda");
      this.selectableFormPokemonKeys = Set.copyOf(keys);
      return this.selectableFormPokemonKeys;
   }

   private void rebuildPokemonLayoutRows() {
      ArrayList rows = new ArrayList();
      if (!this.pokemonRegionGrouped) {
         for (int i = 0; i < this.mainPokemonFiltered.size(); i += this.pokemonColumns) {
            rows.add(
               SnackCalculatorScreen.PokemonLayoutRow.pokemon(
                  this.mainPokemonFiltered.subList(i, Math.min(i + this.pokemonColumns, this.mainPokemonFiltered.size())), this.pokemonCellSize + 2
               )
            );
         }
      } else {
         String region = null;
         ArrayList regionSpecies = new ArrayList();

         for (SpeciesInfo species : this.mainPokemonFiltered) {
            String speciesRegion = regionFor(species);
            if (!Objects.equals(region, speciesRegion)) {
               if (region != null) {
                  this.appendRegionRows(rows, region, regionSpecies);
               }

               region = speciesRegion;
               regionSpecies = new ArrayList();
            }

            regionSpecies.add(species);
         }

         if (region != null) {
            this.appendRegionRows(rows, region, regionSpecies);
         }
      }

      this.pokemonLayoutRows = List.copyOf(rows);
   }

   private void appendRegionRows(List<SnackCalculatorScreen.PokemonLayoutRow> rows, String region, List<SpeciesInfo> species) {
      rows.add(SnackCalculatorScreen.PokemonLayoutRow.header(region));
      int start = 0;

      while (start < species.size()) {
         rows.add(
            SnackCalculatorScreen.PokemonLayoutRow.pokemon(species.subList(start, Math.min(start + this.pokemonColumns, species.size())), this.pokemonCellSize + 2)
         );
         start += this.pokemonColumns;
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
         this.outputLines = List.of("Pick a Pokémon and press Calculate best PokéSnack, or pick seasonings and a biome and press Simulate snack.");
         this.refreshButtonLabels();
         this.rebuildMainPokemonFilter();
         this.saveRememberedState();
      }
   }

   private void updatePokemonLowerControlsPosition() {
      int y;
      this.pokemonLowerControlsY = y = Math.min(this.pokemonGridBottom, this.currentVisiblePokemonContentBottom()) + 30;
      if (this.pokemonButton != null) {
         this.pokemonButton.setY(y);
      }

      if (this.calculateButton != null) {
         this.calculateButton.setY(y);
      }

      if (this.deselectPokemonButton != null) {
         this.deselectPokemonButton.setY(y);
      }

      if (this.ownedOnlyButton != null) {
         this.ownedOnlyButton.setY(y);
      }

      if (this.habitatButton != null) {
         this.habitatButton.setY(y);
      }

      if (this.exclusionsButton != null) {
         this.exclusionsButton.setY(y);
      }

      if (this.shinyChanceButton != null) {
         this.shinyChanceButton.setY(y);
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
      int viewport = Math.max(1, this.pokemonGridBottom - this.pokemonGridTop);
      int total = this.pokemonLayoutRows.stream().mapToInt(SnackCalculatorScreen.PokemonLayoutRow::height).sum();
      return Math.max(0, total - viewport);
   }

   private void resetPokemonScroll() {
      this.pokemonScrollPixels = 0.0;
      this.pokemonScrollTarget = 0.0;
      this.pokemonLastScrollNanos = 0L;
   }

   private void animatePokemonScroll() {
      int maxScroll = this.mainPokemonMaxScrollPixels();
      this.pokemonScrollTarget = Math.max(0.0, Math.min(maxScroll, this.pokemonScrollTarget));
      long now = System.nanoTime();
      if (this.pokemonLastScrollNanos == 0L) {
         this.pokemonLastScrollNanos = now;
      }

      double elapsedSeconds = Math.min(0.05, Math.max(0.0, (now - this.pokemonLastScrollNanos) / 1.0E9));
      this.pokemonLastScrollNanos = now;
      double ease = 1.0 - Math.exp(-14.0 * elapsedSeconds);
      this.pokemonScrollPixels = this.pokemonScrollPixels + (this.pokemonScrollTarget - this.pokemonScrollPixels) * ease;
      if (Math.abs(this.pokemonScrollTarget - this.pokemonScrollPixels) < 0.1) {
         this.pokemonScrollPixels = this.pokemonScrollTarget;
      }

      this.pokemonScrollPixels = Math.max(0.0, Math.min(maxScroll, this.pokemonScrollPixels));
   }

   private static int mainPokemonScore(SpeciesInfo species, String query) {
      String name = SpeciesInfo.normalize(species.displayName());
      String key = SpeciesInfo.normalize(species.key());
      if (name.equals(query) || key.equals(query)) {
         return 0;
      }

      if (!name.startsWith(query) && !key.startsWith(query)) {
         int nameIndex = name.indexOf(query);
         int keyIndex = key.indexOf(query);
         int matchIndex = nameIndex >= 0 ? nameIndex : keyIndex;
         if (matchIndex >= 0) {
            return 100 + matchIndex;
         }

         if (query.length() >= 3) {
            int distance = Math.min(mainLevenshtein(query, name), mainLevenshtein(query, key));
            int maxDistance = query.length() <= 5 ? 2 : 3;
            if (distance <= maxDistance) {
               return 300 + distance * 20 + Math.abs(name.length() - query.length());
            }
         }

         return 1000;
      } else {
         return 10 + Math.min(name.length(), key.length()) - query.length();
      }
   }

   private static int mainLevenshtein(String left, String right) {
      int[] previous = new int[right.length() + 1];
      int[] current = new int[right.length() + 1];
      int column = 0;

      while (column <= right.length()) {
         previous[column] = column++;
      }

      for (int i = 1; i <= left.length(); i++) {
         current[0] = i;

         for (int j = 1; j <= right.length(); j++) {
            int cost = left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1;
            current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
         }

         int[] swap = previous;
         previous = current;
         current = swap;
      }

      return previous[right.length()];
   }

   private String mainPokemonLabel(SpeciesInfo species) {
      if (this.pokemonNamesShown) {
         return species.displayName();
      } else {
         return species.nationalPokedexNumber() == Integer.MAX_VALUE ? "—" : String.format(Locale.ROOT, "#%03d", species.nationalPokedexNumber());
      }
   }

   private static String regionFor(SpeciesInfo species) {
      int dex = species == null ? Integer.MAX_VALUE : species.nationalPokedexNumber();
      if (dex < 1) {
         return "Other";
      } else if (dex <= 151) {
         return "Kanto";
      } else if (dex <= 251) {
         return "Johto";
      } else if (dex <= 386) {
         return "Hoenn";
      } else if (dex <= 493) {
         return "Sinnoh";
      } else if (dex <= 649) {
         return "Unova";
      } else if (dex <= 721) {
         return "Kalos";
      } else if (dex <= 809) {
         return "Alola";
      } else if (dex <= 898) {
         return "Galar";
      } else if (dex <= 905) {
         return "Hisui";
      } else if ((dex < 1011 || dex > 1017) && dex != 1025) {
         return dex <= 1024 ? "Paldea" : "Other";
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

   private String trimToPixelWidth(String text, int maxWidth) {
      if (text == null) {
         return "";
      }

      if (this.textRenderer.getWidth(text) <= maxWidth) {
         return text;
      }

      String ellipsis = "…";
      return this.textRenderer.trimToWidth(text, Math.max(0, maxWidth - this.textRenderer.getWidth(ellipsis))) + ellipsis;
   }

   private List<String> wrapToPixelWidth(String text, int maxWidth) {
      if (text != null && !text.isBlank()) {
         if (this.textRenderer.getWidth(text) <= maxWidth) {
            return List.of(text);
         }

         ArrayList lines = new ArrayList();
         StringBuilder builder = new StringBuilder();

         for (String word : text.split(" +")) {
            String candidate = builder.isEmpty() ? word : builder + " " + word;
            if (this.textRenderer.getWidth(candidate) <= maxWidth) {
               builder.setLength(0);
               builder.append(candidate);
            } else {
               if (!builder.isEmpty()) {
                  lines.add(builder.toString());
                  builder.setLength(0);
               }

               if (this.textRenderer.getWidth(word) <= maxWidth) {
                  builder.append(word);
               } else {
                  String rest = word;

                  String piece;
                  while (!rest.isEmpty() && !(piece = this.textRenderer.trimToWidth(rest, maxWidth)).isEmpty()) {
                     lines.add(piece);
                     rest = rest.substring(piece.length());
                  }
               }
            }
         }

         if (!builder.isEmpty()) {
            lines.add(builder.toString());
         }

         return lines.isEmpty() ? List.of(text) : lines;
      } else {
         return List.of("");
      }
   }

   private String routeOutputLineForSummary(String summary, int habitatRank) {
      if (this.selectedPokemon != null) {
         String trimmed = summary == null ? "" : summary.trim();

         for (SpawnEntry entry : DataIndex.get().spawnsForSpecies(this.selectedPokemon.key(), this.selectedSpawnFilter())) {
            String entrySummary = String.join(" • ", entry.requirementSummaryParts());
            if (entrySummary.equals(trimmed)) {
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
                     + habitatRank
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

      return "ROUTE|" + trim(summary, 180) + "|||";
   }

   private String routeOutputLine(SpawnEntry entry) {
      return this.routeOutputLine(entry, false);
   }

   private String fishingConditionsOutputLine(SpawnEntry entry) {
      return this.routeOutputLine(entry, true);
   }

   private String routeOutputLine(SpawnEntry entry, boolean forFishing) {
      if (entry == null) {
         return "ROUTE|No extra conditions|||||";
      }

      LinkedHashSet parts = new LinkedHashSet();
      LinkedHashSet baseBlocks = new LinkedHashSet();
      LinkedHashSet nearbyBlocks = new LinkedHashSet();
      LinkedHashSet fluids = new LinkedHashSet();
      List summaryParts = entry.requirementSummaryParts();
      if (entry.isFishingRoute() && !forFishing) {
         parts.add("Fishing");
      } else if (!entry.isFishingRoute() && !summaryParts.isEmpty()) {
         parts.add((String)summaryParts.get(0));
      }

      for (SpawnCondition condition : entry.conditions) {
         baseBlocks.addAll(condition.neededBaseBlocks);
         nearbyBlocks.addAll(condition.neededNearbyBlocks);
         fluids.addAll(condition.fluid);

         for (String part : condition.conciseSummaryParts()) {
            if (!part.startsWith("On: ")
               && !part.startsWith("Near: ")
               && !part.startsWith("Fluid: ")
               && !part.startsWith("Structure: ")
               && (!forFishing || !part.startsWith("Needs a "))) {
               parts.add(friendlyRequirement(part));
            }
         }
      }

      for (SpawnCondition condition : entry.antiConditions) {
         for (String part : condition.conciseAvoidSummaryParts()) {
            parts.add(friendlyRequirement(part));
         }
      }

      List<String> displaySelectors = StructureSelectorPolicy.displaySelectors(List.of(entry));
      if (!displaySelectors.isEmpty()) {
         parts.add("Structure: " + StructureSelectorPolicy.displaySummary(displaySelectors));
      }

      String summary = parts.isEmpty() ? "No extra conditions" : String.join(" • ", parts);
      return "ROUTE|"
         + summary
         + "|"
         + String.join(",", baseBlocks)
         + "|"
         + String.join(",", nearbyBlocks)
         + "|"
         + String.join(",", fluids)
         + "|"
         + chanceModifierOutput(entry, true)
         + "|"
         + chanceModifierOutput(entry, false);
   }

   private static String chanceModifierOutput(SpawnEntry entry, boolean boosts) {
      LinkedHashSet<String> modifiers = new LinkedHashSet<>();

      for (SpawnEntry.WeightMultiplier multiplier : entry.weightMultipliers) {
         boolean raises = multiplier.multiplier() > 1.0;
         boolean lowers = multiplier.multiplier() < 1.0;
         if ((boosts && raises) || (!boosts && lowers)) {
            LinkedHashSet<String> requirements = new LinkedHashSet<>();

            for (SpawnCondition condition : multiplier.conditions()) {
               for (String part : condition.conciseSummaryParts()) {
                  String requirement = friendlyChanceModifierRequirement(part);
                  if (!requirement.isBlank()) {
                     requirements.add(requirement);
                  }
               }
            }

            for (SpawnCondition condition : multiplier.antiConditions()) {
               for (String part : condition.conciseSummaryParts()) {
                  String requirement = negatedChanceModifierRequirement(part);
                  if (!requirement.isBlank()) {
                     requirements.add(requirement);
                  }
               }
            }

            if (!requirements.isEmpty()) {
               modifiers.add(String.join(" • ", requirements) + " (x" + chanceMultiplierText(multiplier.multiplier()) + ")");
            }
         }
      }

      return String.join(" • ", modifiers);
   }

   private static String friendlyChanceModifierRequirement(String part) {
      if (part == null || part.isBlank()) {
         return "";
      } else if (part.startsWith("Moon: ")) {
         return part.substring("Moon: ".length()) + " moon";
      } else if (part.startsWith("Time: ")) {
         return titleWords(part.substring("Time: ".length()));
      } else {
         return part;
      }
   }

   private static String negatedChanceModifierRequirement(String part) {
      String requirement = friendlyChanceModifierRequirement(part);
      if (requirement.isBlank()) {
         return "";
      } else if (requirement.equals("Rain")) {
         return "No rain";
      } else if (requirement.equals("No rain")) {
         return "Rain";
      } else if (requirement.equals("Thunder")) {
         return "No thunder";
      } else if (requirement.equals("No thunder")) {
         return "Thunder";
      } else if (requirement.equals("Sky visible")) {
         return "No sky visibility";
      } else if (requirement.equals("No sky visibility")) {
         return "Sky visible";
      } else if (requirement.equals("Slime chunk")) {
         return "Not a slime chunk";
      } else if (requirement.equals("Not a slime chunk")) {
         return "Slime chunk";
      } else {
         return "Not " + requirement;
      }
   }

   private static String chanceMultiplierText(double multiplier) {
      double rounded = Math.rint(multiplier);
      return Math.abs(multiplier - rounded) < 1.0E-6 ? String.valueOf((long)rounded) : String.format(Locale.ROOT, "%.2f", multiplier).replaceAll("0+$", "").replaceAll("\\.$", "");
   }

   private List<SpawnEntry> selectedStructureFallbackRoutes(boolean estimateAvailable) {
      if (this.selectedPokemon == null) {
         return List.of();
      }

      List<SpawnEntry> entries = DataIndex.get()
         .spawnsForSpecies(this.selectedPokemon.key(), this.selectedSpawnFilter())
         .stream()
         .filter(entry -> !entry.isFishingRoute())
         .toList();
      List<SpawnEntry> structureRoutes = entries.stream().filter(SpawnEntry::hasStructureConstraint).filter(StructureSelectorPolicy::routeIsUsable).toList();
      boolean allNeedStructures = !entries.isEmpty() && entries.stream().allMatch(SpawnEntry::hasStructureConstraint);
      return StructureResultPolicy.shouldPresent(estimateAvailable, allNeedStructures, !structureRoutes.isEmpty()) ? structureRoutes : List.of();
   }

   private static String structureDestination(List<SpawnEntry> entries) {
      List<String> selectors = StructureSelectorPolicy.displaySelectors(entries);
      String summary = StructureSelectorPolicy.displaySummary(selectors);
      return summary.isBlank() ? "Required structure" : summary;
   }

   private static String friendlyRequirement(String requirement) {
      if (requirement != null && !requirement.isBlank()) {
         int index = requirement.indexOf(58);
         if (index >= 0 && index + 1 < requirement.length()) {
            String label = requirement.substring(0, index + 1);
            String trimmed = requirement.substring(index + 1).trim();
            if (trimmed.contains(":")) {
               return label + " " + friendlySelectorLabel(trimmed);
            }
         }

         return requirement;
      } else {
         return "";
      }
   }

   private static List<String> selectorsFromPart(String part) {
      return part != null && !part.isBlank() ? Arrays.stream(part.split(",")).map(String::trim).filter(item -> !item.isBlank()).toList() : List.of();
   }

   private static String friendlySelectorSummary(List<String> selectors) {
      List<String> labels = selectors.stream().map(SnackCalculatorScreen::friendlySelectorLabel).distinct().toList();
      if (labels.isEmpty()) {
         return "";
      }

      int shown = Math.min(2, labels.size());
      String summary = String.join(", ", labels.subList(0, shown));
      return labels.size() > shown ? summary + " +" + (labels.size() - shown) : summary;
   }

   private static String friendlySelectorLabel(String selector) {
      if (selector != null && !selector.isBlank()) {
         String trimmed = selector.trim();
         if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
         }

         int index = trimmed.indexOf(58);
         String path = index >= 0 ? trimmed.substring(index + 1) : trimmed;
         String lowerPath = path.toLowerCase(Locale.ROOT);
         if (!lowerPath.equals("natural") && !lowerPath.endsWith("/natural")) {
            String[] parts = lowerPath.split("/");
            String leaf = parts.length == 0 ? lowerPath : parts[parts.length - 1];
            String folder = parts.length > 1 ? parts[parts.length - 2] : "";
            if (!folder.contains("flower") && !leaf.contains("flower")) {
               return titleWords(leaf.replace('_', ' '));
            }

            String flower = leaf.contains("flower") ? leaf.replace("flowers", "").replace("flower", "") : leaf;
            flower = flower.replace('_', ' ').trim();
            return flower.isBlank() ? "Flowers" : titleWords(flower) + " flowers";
         } else {
            return "Natural ground";
         }
      } else {
         return "Blocks";
      }
   }

   private static String titleWords(String text) {
      StringBuilder builder = new StringBuilder();
      boolean capitalizeNext = true;

      for (char character : text.toCharArray()) {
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

      return builder.toString();
   }

   private List<ItemStack> selectorTooltip(List<String> selectors, boolean sortByBiome) {
      if (selectors.isEmpty()) {
         return List.of();
      }

      LinkedHashMap<String, Block> blockById = new LinkedHashMap<>();
      LinkedHashSet<String> fluidIds = new LinkedHashSet<>();

      for (String selector : selectors) {
         try {
            String fluidId = fluidSelectorId(selector);
            if (fluidId != null) {
               fluidIds.add(fluidId);
               continue;
            }

            if (selector.startsWith("#")) {
               boolean added = addBlockTag(selector.substring(1), blockById);
               if (!added) {
                  switch (selector) {
                     case "#c:leaves":
                        addBlockTag("minecraft:leaves", blockById);
                        break;
                     case "#c:redstone_ores":
                        addBlockTag("minecraft:redstone_ores", blockById);
                        break;
                     case "#minecraft:mossy_cobblestone":
                        addDirectBlock("minecraft:mossy_cobblestone", blockById);
                        break;
                  }
               }
            } else {
               boolean added = addDirectBlock(selector, blockById);
               if (!added) {
                  switch (selector) {
                     case "minecraft:double_smooth_stone_slab":
                        addDirectBlock("minecraft:smooth_stone_slab", blockById);
                        break;
                     case "minecraft:light_grey_carpet":
                        addDirectBlock("minecraft:light_gray_carpet", blockById);
                        break;
                  }
               }
            }
         } catch (Throwable error) {
         }
      }

      List<Entry<String, Block>> entries = new ArrayList<>(blockById.entrySet());
      if (sortByBiome) {
         entries.sort(Comparator.comparingInt(item -> this.blockBiomePriority(item.getKey())));
      }

      Map<String, ItemStack> stackById = new LinkedHashMap<>();

      for (Entry<String, Block> entry : entries) {
         ItemStack stack = new ItemStack(entry.getValue());
         if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
            Identifier id = Registries.ITEM.getId(stack.getItem());
            if (id != null) {
               stackById.putIfAbsent(id.toString(), stack);
            }
         }
      }

      for (String fluid : fluidIds) {
         ItemStack bucket = registeredItemStack(fluid + "_bucket");
         if (!bucket.isEmpty()) {
            stackById.putIfAbsent(fluid + "_bucket", bucket);
         }
      }

      return List.copyOf(stackById.values());
   }

   private static String fluidSelectorId(String selector) {
      if (selector == null || selector.isBlank()) {
         return null;
      }

      String id = selector.trim().toLowerCase(Locale.ROOT);
      if (id.startsWith("#")) {
         id = id.substring(1);
      }

      int index = id.indexOf(58);
      String path = index >= 0 ? id.substring(index + 1) : id;
      if (path.startsWith("flowing_")) {
         path = path.substring("flowing_".length());
      }

      return path.equals("water") || path.equals("lava") ? "minecraft:" + path : null;
   }

   private List<ItemStack> fluidSourceTooltip(List<String> fluids) {
      if (fluids != null && !fluids.isEmpty()) {
         LinkedHashMap stackById = new LinkedHashMap();

         for (String fluid : fluids) {
            if (fluid != null && !fluid.isBlank()) {
               String fluidId = fluid.trim().toLowerCase(Locale.ROOT);
               if (fluidId.startsWith("#")) {
                  fluidId = fluidId.substring(1);
               }

               if (!fluidId.contains(":")) {
                  fluidId = "minecraft:" + fluidId;
               }

               int index = fluidId.indexOf(58);
               String namespace = fluidId.substring(0, index);
               String path = fluidId.substring(index + 1);
               if (path.startsWith("flowing_")) {
                  path = path.substring("flowing_".length());
               }

               if (path.equals("water") || path.equals("lava")) {
                  namespace = "minecraft";
               }

               String bucketId = path.endsWith("_bucket") ? namespace + ":" + path : namespace + ":" + path + "_bucket";
               ItemStack bucket = registeredItemStack(bucketId);
               if (!bucket.isEmpty()) {
                  stackById.putIfAbsent(bucketId, bucket);
               } else {
                  Identifier id = Identifier.of(namespace + ":" + path);
                  Block block = Registries.BLOCK.get(id);
                  if (block != null) {
                     ItemStack stack = new ItemStack(block);
                     if (!stack.isEmpty()) {
                        stackById.putIfAbsent(namespace + ":" + path, stack);
                     }
                  }
               }
            }
         }

         return List.copyOf(stackById.values());
      } else {
         return List.of();
      }
   }

   private static ItemStack registeredItemStack(String itemId) {
      Identifier id = Identifier.of(itemId);
      Item item = Registries.ITEM.get(id);
      if (item == null) {
         return ItemStack.EMPTY;
      }

      Identifier registeredId = Registries.ITEM.getId(item);
      return id.equals(registeredId) ? new ItemStack(item) : ItemStack.EMPTY;
   }

   private static boolean addBlockTag(String tag, LinkedHashMap<String, Block> blockById) {
      Identifier id = Identifier.of(tag);
      TagKey<Block> tagKey = TagKey.of(RegistryKeys.BLOCK, id);
      Optional<Named<Block>> entryList = Registries.BLOCK.getEntryList(tagKey);
      if (entryList.isEmpty()) {
         return false;
      }

      boolean added = false;

      for (RegistryEntry<Block> registryEntry : entryList.get()) {
         Block block = registryEntry.value();
         Identifier blockId = Registries.BLOCK.getId(block);
         if (blockId != null) {
            blockById.putIfAbsent(blockId.toString(), block);
            added = true;
         }
      }

      return added;
   }

   private static boolean addDirectBlock(String blockId, LinkedHashMap<String, Block> blockById) {
      Identifier id = Identifier.of(blockId);
      Block block = Registries.BLOCK.get(id);
      if (block == null) {
         return false;
      } else {
         Identifier registeredId = Registries.BLOCK.getId(block);
         if (registeredId != null && registeredId.equals(id)) {
            blockById.putIfAbsent(registeredId.toString(), block);
            return true;
         } else {
            return false;
         }
      }
   }

   private int blockBiomePriority(String blockId) {
      String biome = ((this.selectedBiomeId == null ? "" : this.selectedBiomeId)
            + " "
            + (this.selectedBiomeId == null ? "" : BiomeCatalog.friendlyName(this.selectedBiomeId)))
         .toLowerCase(Locale.ROOT);
      String block = blockId == null ? "" : blockId.toLowerCase(Locale.ROOT);
      if (biome.contains("nether")) {
         if (block.contains("netherrack")) {
            return 0;
         }

         if (block.contains("basalt") || block.contains("blackstone")) {
            return 1;
         }
      }

      if (biome.contains("end") && block.contains("end_stone")) {
         return 0;
      }

      if (biome.contains("cave") || biome.contains("underground") || biome.contains("dripstone") || biome.contains("deep")) {
         if (block.endsWith(":stone") || block.contains("deepslate")) {
            return 0;
         }

         if (block.contains("tuff") || block.contains("dripstone")) {
            return 1;
         }
      }

      if (biome.contains("desert") || biome.contains("badlands")) {
         if (block.contains("sand")) {
            return 0;
         }

         if (block.contains("terracotta")) {
            return 1;
         }
      }

      if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice")) {
         if (block.contains("snow")) {
            return 0;
         }

         if (block.contains("ice")) {
            return 1;
         }
      }

      if (biome.contains("beach") || biome.contains("ocean") || biome.contains("river")) {
         if (block.contains("sand")) {
            return 0;
         }

         if (block.contains("gravel") || block.contains("clay")) {
            return 1;
         }
      }

      if (biome.contains("swamp")) {
         if (block.contains("mud") || block.contains("grass_block")) {
            return 0;
         }

         if (block.endsWith(":dirt")) {
            return 1;
         }
      }

      if (biome.contains("plain") || biome.contains("forest") || biome.contains("meadow") || biome.contains("field") || biome.contains("grove")) {
         if (block.contains("grass_block")) {
            return 0;
         }

         if (block.endsWith(":dirt")) {
            return 1;
         }
      }

      return 100;
   }

   private List<SnackCalculatorScreen.ResultVisualLine> resultVisualLines(int width) {
      ArrayList lines = new ArrayList();
      this.addResultWrapped(lines, this.statusLine, 10551200, width);
      if (!this.statusLine.isBlank() && !this.outputLines.isEmpty()) {
         lines.add(new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of()));
      }

      for (String line : this.outputLines) {
         if (line != null) {
            String[] parts = line.split("\\|", -1);
            switch (parts.length > 1 ? parts[0] : "TEXT") {
               case "TARGET":
                  this.addResultWrapped(lines, "Target: " + part(parts, 1), 5636095, width);
                  break;
               case "BIOME":
                  this.addResultWrapped(lines, "Go to: " + part(parts, 1), 8454016, width, 1.1F, List.of());
                  break;
               case "CHANCE":
                  this.addResultWrappedTextTooltip(
                     lines,
                     "Target odds: " + part(parts, 1),
                     16777045,
                     width,
                     1.1F,
                     List.of("Chance that one spawn attempt is this Pokémon.")
                  );
                  break;
               case "STRUCTURECHANCE":
                  this.addResultWrappedTextTooltip(
                     lines, "Target odds: " + part(parts, 1), 16777045, width, 1.1F, List.of("Actual odds depend on the biome and where you place the snack.")
                  );
                  break;
               case "RECIPE":
                  this.addResultWrapped(lines, "Use: " + part(parts, 1), 16755200, width, 1.1F, List.of());
                  break;
               case "CATCH":
                  this.addResultWrapped(lines, "Catch by: " + part(parts, 1), 8454016, width, 1.1F, List.of());
                  break;
               case "FISHROUTE":
                  lines.add(new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of()));
                  this.addResultWrapped(lines, "#" + part(parts, 1), 16777130, width);
                  break;
               case "FISHUSE":
                  String bait = part(parts, 1);
                  List baitStacks = selectorsFromPart(part(parts, 2))
                     .stream()
                     .map(SnackCalculatorScreen::registeredItemStack)
                     .filter(item -> !item.isEmpty())
                     .toList();
                  this.addResultWrappedTooltipSpan(lines, "Use: Poké Bait + " + bait, 16755200, width, 1.1F, bait, baitStacks);
                  break;
               case "RATE":
                  this.addResultWrappedTextTooltip(
                     lines,
                     "Expect: " + part(parts, 1),
                     16777045,
                     width,
                     1.1F,
                     List.of("Chance per attempt ÷ time between attempts. Real results vary a lot.")
                  );
                  break;
               case "ASSUME":
                  this.addResultWrapped(lines, part(parts, 1), 9474192, width);
                  break;
               case "BITE":
                  this.addResultWrapped(lines, "Bite speed: " + part(parts, 1), 10551200, width);
                  break;
               case "SHINY":
                  this.addResultWrapped(lines, "Shiny odds: " + part(parts, 1), 16777215, width);
                  break;
               case "ROUTE":
                  String summary = part(parts, 1);
                  String conditions = cleanLegacyRouteSummary(summary);
                  List fluids = selectorsFromPart(part(parts, 4));
                  String fluidLabel = "";
                  if (!fluids.isEmpty()) {
                     fluidLabel = "Fluid: " + friendlySelectorSummary(fluids);
                     conditions = !conditions.isBlank() && !"No extra conditions".equals(conditions) ? conditions + " • " + fluidLabel : fluidLabel;
                  } else if (conditions.contains("Fluid: Water")) {
                     fluids = List.of("minecraft:water");
                     fluidLabel = "Fluid: Water";
                  } else if (conditions.contains("Fluid: Lava")) {
                     fluids = List.of("minecraft:lava");
                     fluidLabel = "Fluid: Lava";
                  }

                  List fluidStacks = this.fluidSourceTooltip(fluids);
                  if (fluidStacks.isEmpty()) {
                     this.addResultWrapped(lines, "Conditions: " + conditions, 14737632, width, 1.1F, List.of());
                  } else {
                     this.addResultWrappedTooltipSpan(lines, "Conditions: " + conditions, 14737632, width, 1.1F, fluidLabel, fluidStacks);
                  }

                  List baseBlocks = selectorsFromPart(part(parts, 2));
                  if (!baseBlocks.isEmpty()) {
                     this.addResultWrapped(lines, "On: " + friendlySelectorSummary(baseBlocks), 12114104, width, 1.0F, this.selectorTooltip(baseBlocks, true));
                  }

                  List nearbyBlocks = selectorsFromPart(part(parts, 3));
                  if (!nearbyBlocks.isEmpty()) {
                     this.addResultWrapped(lines, "Near: " + friendlySelectorSummary(nearbyBlocks), 12114175, width, 1.0F, this.selectorTooltip(nearbyBlocks, false));
                  }

                  String boosts = part(parts, 5);
                  if (!boosts.isBlank()) {
                     this.addResultWrappedTextTooltip(
                        lines,
                        "Better chance: " + boosts,
                        8454016,
                        width,
                        1.0F,
                        List.of("Spawns more often when these hold. Not counted in the odds.")
                     );
                  }

                  String penalties = part(parts, 6);
                  if (!penalties.isBlank()) {
                     this.addResultWrappedTextTooltip(
                        lines,
                        "Lower chance: " + penalties,
                        16755200,
                        width,
                        1.0F,
                        List.of("Spawns less often when these hold.")
                     );
                  }
                  break;
               case "FORMNOTE":
                  this.addResultWrapped(lines, part(parts, 1), 16755455, width);
                  break;
               case "HEADER":
                  lines.add(new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of()));
                  this.addResultWrapped(lines, part(parts, 1) + ":", 16777215, width);
                  break;
               case "ALT":
                  String altLabel = "#" + part(parts, 1) + "  " + part(parts, 2) + "  •  " + part(parts, 3);
                  String action = !part(parts, 6).isBlank()
                     ? String.join("\u001f", part(parts, 1), part(parts, 5), part(parts, 6))
                     : null;
                  this.addResultWrappedAction(lines, altLabel, 16777130, width, action);
                  this.addResultWrapped(lines, "   " + part(parts, 4), 14211288, width);
                  break;
               case "STALE":
                  this.addResultWrapped(lines, "⚠ " + part(parts, 1), 16755200, width);
                  break;
               case "SPAWN":
                  this.addResultWrapped(lines, "#" + part(parts, 1) + "  " + part(parts, 2) + "  " + part(parts, 3), 15263976, width);
                  break;
               case "NOTE":
                  this.addResultWrapped(lines, part(parts, 1), 13158600, width);
                  break;
               default:
                  this.addResultWrapped(lines, line, 15263976, width);
            }
         }
      }

      return lines;
   }

   private static String part(String[] parts, int index) {
      return index >= 0 && index < parts.length ? parts[index] : "";
   }

   private void addResultWrapped(List<SnackCalculatorScreen.ResultVisualLine> lines, String text, int color, int width) {
      this.addResultWrapped(lines, text, color, width, 1.0F, List.of());
   }

   private void addResultWrapped(List<SnackCalculatorScreen.ResultVisualLine> lines, String text, int color, int width, float scale, List<ItemStack> stacks) {
      int scaledWidth = Math.max(12, (int)Math.floor((double)width / Math.max(0.1F, scale)));

      for (String wrapped : this.wrapToPixelWidth(text == null ? "" : text, scaledWidth)) {
         lines.add(new SnackCalculatorScreen.ResultVisualLine(wrapped, color, scale, stacks == null ? List.of() : stacks));
      }
   }

   private void addResultWrappedTextTooltip(List<SnackCalculatorScreen.ResultVisualLine> lines, String text, int color, int width, float scale, List<String> tooltip) {
      int scaledWidth = Math.max(12, (int)Math.floor((double)width / Math.max(0.1F, scale)));

      for (String wrapped : this.wrapToPixelWidth(text == null ? "" : text, scaledWidth)) {
         lines.add(new SnackCalculatorScreen.ResultVisualLine(wrapped, color, scale, List.of(), -1, -1, tooltip == null ? List.of() : List.copyOf(tooltip), null, -1, -1));
      }
   }

   private void addResultWrappedAction(List<SnackCalculatorScreen.ResultVisualLine> lines, String text, int color, int width, String action) {
      String safeText = text == null ? "" : text;
      int space = safeText.indexOf(32);
      String clickable = space < 0 ? safeText : safeText.substring(0, space);
      boolean placed = false;

      for (String wrapped : this.wrapToPixelWidth(safeText, Math.max(12, width))) {
         int start = action != null && !placed && !clickable.isEmpty() ? wrapped.indexOf(clickable) : -1;
         int end = start < 0 ? -1 : start + clickable.length();
         if (start >= 0) {
            placed = true;
         }

         List tooltip = start < 0 ? List.of() : List.of("Click the number to use it.");
         lines.add(new SnackCalculatorScreen.ResultVisualLine(wrapped, color, 1.0F, List.of(), -1, -1, tooltip, start < 0 ? null : action, start, end));
      }
   }

   private void addResultWrappedTooltipSpan(
      List<SnackCalculatorScreen.ResultVisualLine> lines, String text, int color, int width, float scale, String span, List<ItemStack> stacks
   ) {
      int scaledWidth = Math.max(12, (int)Math.floor((double)width / Math.max(0.1F, scale)));

      for (String wrapped : this.wrapToPixelWidth(text == null ? "" : text, scaledWidth)) {
         int start = span == null ? -1 : wrapped.indexOf(span);
         int end = start < 0 ? -1 : start + span.length();
         lines.add(new SnackCalculatorScreen.ResultVisualLine(wrapped, color, scale, start < 0 ? List.of() : stacks, start, end));
      }
   }

   private static String cleanLegacyRouteSummary(String summary) {
      return summary != null && !summary.isBlank()
         ? Arrays.stream(summary.split(" \\u2022 "))
            .filter(item -> !item.startsWith("On: ") && !item.startsWith("Near: "))
            .map(SnackCalculatorScreen::friendlyRequirement)
            .collect(Collectors.joining(" • "))
         : "No extra conditions";
   }

   private int resultsVisibleLineCount() {
      return Math.max(1, (this.resultsHeight - 14) / 12);
   }

   private int resultsMaxScrollOffset() {
      int width = Math.max(20, this.resultsWidth - 22);
      return Math.max(0, this.resultVisualLines(width).size() - this.resultsVisibleLineCount());
   }

   private boolean resultsOnScrollbar(double mouseX, double mouseY) {
      int barX = this.resultsX + this.resultsWidth - 5;
      return mouseX >= barX && mouseX <= barX + 4 && mouseY >= this.resultsY + 4 && mouseY <= this.resultsY + this.resultsHeight - 4;
   }

   private int resultsThumbHeight() {
      int trackHeight = Math.max(1, this.resultsHeight - 8);
      int lineCount = Math.max(1, this.resultVisualLines(Math.max(20, this.resultsWidth - 22)).size());
      return Math.max(18, Math.min(trackHeight, (int)Math.round(trackHeight * ((double)this.resultsVisibleLineCount() / lineCount))));
   }

   private void setResultsScrollFromMouse(double mouseY) {
      int maxOffset = this.resultsMaxScrollOffset();
      if (maxOffset > 0) {
         int trackHeight = Math.max(1, this.resultsHeight - 8);
         int thumbHeight = this.resultsThumbHeight();
         double fraction = (mouseY - (this.resultsY + 4) - thumbHeight / 2.0) / Math.max(1.0, trackHeight - thumbHeight);
         this.resultsScrollOffset = (int)Math.round(Math.max(0.0, Math.min(1.0, fraction)) * maxOffset);
      }
   }

   private boolean mainPokemonOnScrollbar(double mouseX, double mouseY) {
      int barX = this.pokemonGridX + this.pokemonGridWidth + 2;
      return mouseX >= barX && mouseX <= barX + 4 && mouseY >= this.pokemonGridTop && mouseY <= this.pokemonGridBottom;
   }

   private int mainPokemonThumbHeight() {
      int trackHeight = Math.max(1, this.pokemonGridBottom - this.pokemonGridTop);
      int total = this.pokemonLayoutRows.stream().mapToInt(SnackCalculatorScreen.PokemonLayoutRow::height).sum();
      return total <= 0 ? trackHeight : Math.max(16, Math.min(trackHeight, (int)Math.round(trackHeight * ((double)trackHeight / total))));
   }

   private void setMainPokemonScrollFromMouse(double mouseY) {
      int maxScroll = this.mainPokemonMaxScrollPixels();
      if (maxScroll > 0) {
         int trackHeight = Math.max(1, this.pokemonGridBottom - this.pokemonGridTop);
         int thumbHeight = this.mainPokemonThumbHeight();
         double travel = Math.max(1, trackHeight - thumbHeight);
         double fraction = (mouseY - this.pokemonGridTop - thumbHeight / 2.0) / travel;
         this.pokemonScrollPixels = Math.max(0.0, Math.min(1.0, fraction)) * maxScroll;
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

      this.statusLine = species.displayName() + " • " + this.availableBiomes.size() + " biomes";
      this.outputLines = List.of("Press Calculate best PokéSnack.");
      this.resultsScrollOffset = 0;
      this.refreshButtonLabels();
      this.rebuildMainPokemonFilter();
   }

   private void openBiomePicker() {
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world == null) {
         this.statusLine = "Join a world first.";
      } else {
         if (this.availableBiomes.isEmpty()) {
            this.refreshAvailableBiomes();
         }

         client.setScreen(new BiomeSelectionScreen(this, this.availableBiomes, this.selectedBiomeId, this::selectBiome));
      }
   }

   private void selectBiome(String biomeId) {
      this.selectedBiomeId = biomeId;
      this.statusLine = "Selected biome: " + BiomeCatalog.friendlyName(biomeId);
      this.showTargetRequirements();
      this.resultsScrollOffset = 0;
      this.refreshButtonLabels();
   }

   private void refreshAvailableBiomes() {
      InlineFormDropdown.ensureSelectedForm(this);
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world == null) {
         this.availableBiomes = List.of();
      } else {
         if (this.selectedPokemon != null
            && this.selectedSpawnForm != null
            && !this.allFormChoices(this.selectedPokemon).stream().anyMatch(option -> formKeysMatch(option.key(), this.selectedSpawnForm))) {
            this.selectedSpawnForm = null;
         }

         BiomeLookup biomeLookup = BiomeLookup.of(client.world.getRegistryManager().get(RegistryKeys.BIOME));
         this.availableBiomes = this.selectedPokemon == null
            ? BiomeCatalog.naturallySupportedBiomeIds(biomeLookup, DataIndex.get())
            : BiomeCatalog.possibleBiomesForSpecies(biomeLookup, DataIndex.get(), this.selectedPokemon, this.selectedSpawnFilter(), MenuStateStore.practicalHabitats());
      }
   }

   private void useCurrentBiome() {
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world != null && client.player != null) {
         Optional biomeKey = client.world.getBiome(client.player.getBlockPos()).getKey();
         if (!biomeKey.isEmpty()) {
            String biomeId = ((RegistryKey)biomeKey.get()).getValue().toString();
            if (this.selectedPokemon != null && !this.availableBiomes.contains(biomeId)) {
               this.statusLine = this.selectedPokemon.displayName() + " can't spawn from a snack in this biome.";
            } else {
               this.selectedBiomeId = biomeId;
               this.statusLine = "Using current biome: " + BiomeCatalog.friendlyName(biomeId);
               this.showTargetRequirements();
               this.resultsScrollOffset = 0;
               this.refreshButtonLabels();
            }
         }
      } else {
         this.statusLine = "Join a world first.";
      }
   }

   private void openSeasoningPicker(int slot) {
      MinecraftClient.getInstance().setScreen(new SeasoningSelectionScreen(this, this.selected[slot], item -> {
         this.selected[slot] = item;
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
         ArrayList lines = new ArrayList();
         lines.add("STALE|Ingredients changed. Simulate or calculate again.");
         lines.addAll(this.outputLines);
         this.outputLines = List.copyOf(lines);
         this.statusLine = "Results are out of date";
         this.resultsScrollOffset = 0;
      }
   }

   private void applyAlternativeAction(String action) {
      if (action != null && !action.isBlank()) {
         String[] parts = action.split("\u001f", -1);
         if (parts.length >= 3) {
            String rank = parts[0];
            String biomeId = parts[1];
            boolean keepBiome = biomeId.isBlank();
            if (!keepBiome && !this.availableBiomes.contains(biomeId)) {
               this.refreshAvailableBiomes();
            }

            if (!keepBiome && !this.availableBiomes.contains(biomeId)) {
               this.statusLine = "That biome isn't available anymore. Calculate again.";
            } else {
               Seasoning[] seasonings = new Seasoning[]{Seasoning.NONE, Seasoning.NONE, Seasoning.NONE};
               String[] seasoningNames = parts[2].split(",", -1);

               for (int i = 0; i < Math.min(seasonings.length, seasoningNames.length); i++) {
                  seasonings[i] = Seasoning.findOrNone(seasoningNames[i]);
               }

               if (!keepBiome) {
                  this.selectedBiomeId = biomeId;
               }

               System.arraycopy(seasonings, 0, this.selected, 0, this.selected.length);
               this.rememberCurrentResultIngredients();
               this.outputLines = this.outputLines.stream().filter(item -> item == null || !item.startsWith("STALE|")).toList();
               this.statusLine = keepBiome
                  ? "Using snack #" + rank + ". Press Simulate here to see its spawns."
                  : "Using alternative #" + rank + " in " + BiomeCatalog.friendlyName(biomeId);
               this.refreshButtonLabels();
               this.saveRememberedState();
            }
         }
      }
   }

   private void giveSelectedSnack() {
      PokeSnackGiver.GiveResult result = PokeSnackGiver.giveSelected(MinecraftClient.getInstance(), this.selected, this.giveAmount);
      this.statusLine = result.message();
      this.saveRememberedState();
      this.refreshGiveControls();
   }

   private void copySelectedSnackItem() {
      PokeSnackGiver.GiveResult result = PokeSnackGiver.copySelectedItemArgument(MinecraftClient.getInstance(), this.selected);
      this.statusLine = result.message();
      this.saveRememberedState();
   }

   private void changeGiveAmount(int delta) {
      this.giveAmount = Math.max(1, Math.min(64, this.giveAmount + delta));
      this.refreshGiveControls();
      this.saveRememberedState();
   }

   private void setGiveAmount(int amount) {
      this.giveAmount = Math.max(1, Math.min(64, amount));
      if (this.giveAmountField != null) {
         this.giveAmountField.setText(String.valueOf(this.giveAmount));
      }

      this.refreshGiveControls();
      this.saveRememberedState();
   }

   private void commitGiveAmountField() {
      if (this.giveAmountField != null) {
         String digits = this.giveAmountField.getText().replaceAll("[^0-9]", "");
         int amount = 1;
         if (!digits.isBlank()) {
            try {
               amount = Integer.parseInt(digits);
            } catch (NumberFormatException error) {
               amount = 1;
            }
         }

         this.giveAmount = Math.max(1, Math.min(64, amount));
         this.giveAmountField.setText(String.valueOf(this.giveAmount));
         this.refreshGiveControls();
         this.saveRememberedState();
      }
   }

   private void onGiveAmountTyped(String text) {
      if (text == null) {
         text = "";
      }

      String digits;
      if (!(digits = text.replaceAll("[^0-9]", "")).equals(text) && this.giveAmountField != null) {
         this.giveAmountField.setText(digits);
      } else if (!digits.isBlank()) {
         try {
            int amount = Integer.parseInt(digits);
            this.giveAmount = Math.max(1, Math.min(64, amount));
            this.refreshGiveControls();
            this.saveRememberedState();
         } catch (NumberFormatException error) {
         }
      }
   }

   private Optional<BiomeMatcher> resolveBiome() {
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world == null) {
         this.statusLine = "Join a world first.";
         return Optional.empty();
      }

      if (this.selectedBiomeId != null && !this.selectedBiomeId.isBlank()) {
         BiomeLookup biomeLookup = BiomeLookup.of(client.world.getRegistryManager().get(RegistryKeys.BIOME));
         Optional matcher = BiomeMatcher.create(biomeLookup, this.selectedBiomeId);
         if (matcher.isEmpty()) {
            this.statusLine = "Biome isn't in this world: " + this.selectedBiomeId;
         }

         return matcher;
      } else {
         this.statusLine = "Select a biome first.";
         return Optional.empty();
      }
   }

   private void simulate() {
      Optional biome = this.resolveBiome();
      if (!biome.isEmpty()) {
         SpawnCalculator spawnCalculator = new SpawnCalculator(DataIndex.get());
         List<Seasoning> seasonings = Arrays.asList(this.selected.clone());
         SpawnEnvironmentProfile profile = null;
         SpawnCalculator.SimulationResult simulation;
         if (this.selectedPokemon != null) {
            SpawnCalculator.TargetedSimulationResult targeted = spawnCalculator.simulateForTarget(
               (BiomeMatcher)biome.get(), seasonings, this.selectedPokemon.key(), this.selectedSpawnFilter(), MenuStateStore.practicalHabitats()
            );
            simulation = targeted.simulation();
            profile = targeted.profile();
         } else {
            simulation = spawnCalculator.simulate((BiomeMatcher)biome.get(), seasonings);
         }

         if (simulation == null) {
            this.outputLines = List.of("This Pokémon can't spawn from a snack in this biome.");
            this.statusLine = "No spawn route";
         } else {
            List<String> lines = new ArrayList<>();
            lines.add("HEADER|Simulation");
            lines.add("BIOME|" + BiomeCatalog.friendlyName(this.selectedBiomeId));
            if (this.selectedPokemon != null) {
               lines.add("TARGET|" + this.selectedTargetDisplayName());
            }

            if (profile != null) {
               lines.add(this.routeOutputLine(profile.targetEntry));
            }

            lines.add("HEADER|Likely spawns");

            for (int i = 0; i < Math.min(20, simulation.results().size()); i++) {
               SpawnCalculator.SpeciesChance chance = simulation.results().get(i);
               lines.add(String.format(Locale.ROOT, "SPAWN|%d|%.2f%%|%s", i + 1, chance.chance() * 100.0, chance.displayName()));
            }

            if (simulation.results().isEmpty()) {
               lines.add("NOTE|Nothing can spawn here.");
            }

            if (simulation.emptyAttemptChance() > 0.0) {
               lines.add(String.format(Locale.ROOT, "SPAWN|-|%.2f%%|Nothing", simulation.emptyAttemptChance() * 100.0));
            }

            lines.add("HEADER|This snack");
            if (this.selectedPokemon != null) {
               lines.addAll(snackOutcomeLines(seasonings, simulation.chanceOf(this.selectedPokemon.key()), MenuStateStore.maximizeShinyChance(), true));
            } else {
               lines.addAll(snackOutcomeLines(seasonings, 0.0, MenuStateStore.maximizeShinyChance(), false));
            }

            lines.add("ASSUME|" + BIOME_MODEL_ASSUMPTIONS);

            this.outputLines = List.copyOf(lines);
            this.statusLine = "Simulated in " + BiomeCatalog.friendlyName(this.selectedBiomeId);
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
         this.statusLine = "Join a world first.";
         return;
      }

      String pokemonKey = this.selectedPokemon.key();
      String targetName = this.selectedTargetDisplayName();
      DataIndex index = DataIndex.get();
      StructureSelectorPolicy.logAudit(index);
      BiomeLookup biomeLookup = BiomeLookup.of(client.world.getRegistryManager().get(RegistryKeys.BIOME));
      RecipeCandidates.Options options = this.currentOptions();
      String spawnFilter = this.selectedSpawnFilter();
      List<SpawnEntry> routes = index.spawnsForSpecies(pokemonKey, spawnFilter);
      List<SpawnEntry> fishingRoutes = routes.stream().filter(SpawnEntry::isFishingRoute).toList();
      if (!routes.isEmpty() && fishingRoutes.size() == routes.size()) {
         this.showFishingOnlyRoutes(targetName, pokemonKey, fishingRoutes);
         return;
      }

      this.calculating = true;
      this.statusLine = "Finding the best " + (options.shinyMode() ? "shiny " : "") + "snack for " + targetName + "...";
      this.outputLines = List.of("NOTE|Checking every biome and recipe.");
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

         if (options.onlyItems() != null && options.onlyItems().isEmpty()) {
            lines.add("NOTE|\"Only ingredients I own\" is on, but you don't have any.");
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
      this.applyRecipe(best.seasonings());

      this.rememberCurrentResultIngredients();
      lines.add("TARGET|" + targetName);
      lines.add("BIOME|" + BiomeCatalog.friendlyName(best.biomeId()));
      lines.add("RECIPE|" + comboText(best.seasonings()));
      lines.addAll(snackOutcomeLines(best.seasonings(), best.chance(), options.shinyMode(), true));
      long ingredientCount = best.seasonings().stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).count();
      if (ingredientCount == 1L || ingredientCount == 2L) {
         lines.add("NOTE|More seasonings wouldn't help.");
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
         lines.add("FORMNOTE|This form spawns like the base species.");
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
               rateText(combination.spawnsPerHour()),
               BiomeCatalog.friendlyName(combination.biomeId()),
               comboText(combination.seasonings()) + String.format(Locale.ROOT, " • %.2f%% per attempt", combination.chance() * 100.0),
               combination.biomeId(),
               recipeIds(combination.seasonings())
            ));
         }
      }

      this.statusLine = (options.shinyMode() ? "Best shiny snack" : "Best snack") + " • " + result.biomeCount() + " biomes checked";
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
         lines.add("NOTE|No snack can spawn this Pokémon in this world.");
         this.statusLine = "No spawn route";
         SessionDiagnostics.event("optimizer-no-result", "pokemon=" + pokemonKey + " recipe=not-calculated clearedIngredients=" + replacedIngredients + " " + options.cacheKey());
         return;
      }

      SpawnEntry route = structureRoutes.get(0);
      List<Seasoning> recipe = estimated ? estimate.recipe() : StructureSnackAdvisor.recommend(this.selectedPokemon, structureRoutes, options);
      this.applyRecipe(recipe);
      this.rememberCurrentResultIngredients();
      lines.add("BIOME|" + structureDestination(structureRoutes));
      lines.add("RECIPE|" + comboText(recipe));
      lines.add("STRUCTURECHANCE|" + (estimated ? structureEstimateText(estimate) : "Varies by location"));
      lines.addAll(snackOutcomeLines(recipe, estimated ? estimate.typicalChance() : 0.0, options.shinyMode(), false));
      lines.add("NOTE|Place this snack inside the required structure.");
      lines.add(this.routeOutputLine(route));
      this.statusLine = estimated ? "Best structure snack • " + estimate.biomeCount() + " biomes checked" : "Best structure snack";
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
            this.statusLine = "Inside: " + StructureChoices.label(structure);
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
         this.statusLine = "Join a world first.";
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
      RecipeCandidates.Options options = this.currentOptions();
      boolean shinyMode = options.shinyMode();
      this.calculating = true;
      this.statusLine = "Scanning...";
      this.refreshButtonLabels();
      CompletableFuture.supplyAsync(() -> {
         LocalSnapshot snapshot = capture.capture().resolve();
         // Every spot blocked by mobs: model the area as if they were gone, so the result still says what the snack does.
         LocalSnapshot modelled = snapshot.fullyBlocked() ? snapshot.withoutEntityGap() : snapshot;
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
      boolean ifClear = modelled != snapshot;
      LocalSpawnModel.Outcome current = calculation.current();
      List<String> lines = new ArrayList<>();
      lines.add("HEADER|Simulate here");
      String where = !anchor.virtualSnack() ? "looked-at snack" : anchor.fromCrosshair() ? "looked-at block" : "your feet";
      lines.add(String.format(Locale.ROOT, "NOTE|Snack at %d, %d, %d (%s)", anchor.pos().getX(), anchor.pos().getY(), anchor.pos().getZ(), where));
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

      if (!StructureChoices.NONE.equals(this.localStructure)) {
         lines.add("NOTE|Inside: " + StructureChoices.label(this.localStructure));
      }
      int spawnCap = (int)Math.ceil(9 * Math.max(1.0, config.pokemonPerChunk()));
      if (nearbyPokemon >= spawnCap) {
         lines.add("NOTE|" + nearbyPokemon + " Pokémon nearby. Snacks stop at " + spawnCap
            + " within ~24 blocks, counting your sent-out ones." + SKY_PLATFORM_TIP);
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
         lines.add(String.format(Locale.ROOT, "SPAWN|-|%.2f%%|Nothing", current.emptyChance() * 100.0));
      }

      if (chances.isEmpty()) {
         lines.add("NOTE|Nothing can spawn from a snack here" + (ifClear ? ", even with the mobs gone." : " right now."));
      }

      lines.add("HEADER|This snack");
      lines.addAll(snackOutcomeLines(seasonings, targetName == null ? 0.0 : current.chanceOf(targetEntries), shinyMode, targetName != null));

      if (targetName != null) {
         if (calculation.best().isEmpty()) {
            lines.add("NOTE|" + targetName + " can't spawn from a snack here" + (ifClear ? ", even with the mobs gone." : " right now."));
         } else {
            lines.add(ifClear ? "HEADER|Best snacks here once the mobs are gone (click to use)" : "HEADER|Best snacks here (click to use)");
            for (int i = 0; i < calculation.best().size(); i++) {
               LocalSpawnModel.RankedRecipe ranked = calculation.best().get(i);
               lines.add(String.format(
                  Locale.ROOT,
                  "ALT|%d|%s|%s|%s||%s",
                  i + 1,
                  rateText(ranked.perHour()),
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

   /** Puts a recipe into the three ingredient slots, clearing the rest. */
   private void applyRecipe(List<Seasoning> recipe) {
      Arrays.fill(this.selected, Seasoning.NONE);
      for (int i = 0; i < Math.min(this.selected.length, recipe.size()); i++) {
         this.selected[i] = recipe.get(i);
      }
   }

   /** The calculation options the menu toggles currently select. */
   private RecipeCandidates.Options currentOptions() {
      return new RecipeCandidates.Options(
         MenuStateStore.practicalHabitats(),
         MenuStateStore.maximizeShinyChance(),
         MenuStateStore.excludedIngredients(),
         MenuStateStore.onlyOwnedIngredients() ? this.ownedIngredientIds() : null
      );
   }

   /** Spawn zones from the player's own spawner search only ±maxVerticalCorrectionBlocks (64) for ground. */
   private static final String SKY_PLATFORM_TIP = " Tip: stand on a ~15×15 grass platform over 64 blocks above the ground and wild Pokémon won't spawn nearby. Cave and no-sky routes won't work there.";

   /** Explains Cobblemon's entity gap and names the mobs to move, kill or recall. */
   private static String blockerText(LocalSnapshot snapshot, SnackConfig config) {
      List<LocalSnapshot.Blocker> blockers = snapshot.blockers();
      String names = blockers.stream()
         .limit(5)
         .map(blocker -> String.format(Locale.ROOT, "%s %.0f m (%d spots)", blocker.name(), blocker.distance(), blocker.spots()))
         .collect(Collectors.joining(", "));
      String more = blockers.size() > 5 ? " +" + (blockers.size() - 5) + " more" : "";
      String lead = snapshot.fullyBlocked()
         ? "Nothing can spawn until these mobs leave. "
         : "Some spots are blocked. ";
      return String.format(
         Locale.ROOT,
         "%sSpots within %.0f blocks of a mob can't spawn (your sent-out Pokémon count). Blocking: %s%s.%s",
         lead,
         config.minimumDistanceBetweenEntities(),
         names,
         more,
         SKY_PLATFORM_TIP
      );
   }

   /** What Simulate here can't see; shown under every local result. */
   private static final String LOCAL_MODEL_NOTES =
      "Can't see structures (set Inside) or slime chunks. Ignores Saccharine logs, incense and habitat blocks.";

   /** What the biome model assumes; shown under every biome result. */
   private static final String BIOME_MODEL_ASSUMPTIONS =
      "Assumes the snack is fully in this biome, outside structures, with no water nearby for land routes and no special blocks.";

   /**
    * Result lines for a snack: chance per attempt, expected rate, attempt interval and shiny odds.
    *
    * @param showChance false when there's no target, or the caller shows its own chance line
    */
   private static List<String> snackOutcomeLines(List<Seasoning> seasonings, double chancePerAttempt, boolean shinyMode, boolean showChance) {
      List<String> lines = new ArrayList<>();
      double seconds = Seasoning.secondsBetweenAttempts(seasonings);
      double shinyChance = Seasoning.shinyChance(seasonings);
      if (showChance) {
         lines.add(String.format(Locale.ROOT, "CHANCE|%.2f%% per spawn attempt", chancePerAttempt * 100.0));
      }

      if (chancePerAttempt > 0.0 && seconds > 0.0) {
         double perHour = chancePerAttempt * 3600.0 / seconds;
         lines.add("RATE|" + rateText(perHour) + (shinyMode ? " • shiny: " + rateText(perHour * shinyChance) : ""));
      }

      double speedup = Seasoning.biteSpeedup(seasonings);
      lines.add("BITE|1 attempt every " + durationText(seconds) + (speedup > 0.0 ? String.format(Locale.ROOT, " (%.0f%% faster)", speedup * 100.0) : ""));
      if (Seasoning.hasIneffectiveBiteEffects(seasonings)) {
        lines.add("NOTE|Bite effects under 50% (Oran Berry, Glow Berries) don't shorten the wait and weaken stronger ones in the same snack.");
      }

      double multiplier = Seasoning.shinyMultiplier(seasonings);
      if (shinyMode || multiplier > 1.0001) {
         lines.add(String.format(Locale.ROOT, "SHINY|1 in %.0f per spawn (×%.1f)", shinyChance <= 0.0 ? 0.0 : 1.0 / shinyChance, multiplier));
      }

      return lines;
   }

   /** "about 1 every 12 min (5.0 per hour)". */
   private static String rateText(double perHour) {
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

   private void showFishingOnlyRoutes(String targetName, String pokemonKey, List<SpawnEntry> entries) {
      String replacedIngredients = Arrays.stream(this.selected).filter(item -> item != null && item != Seasoning.NONE).map(Seasoning::name).collect(Collectors.joining(","));
      Arrays.fill(this.selected, Seasoning.NONE);
      this.resultSeasoningSignature = List.of();
      ArrayList lines = new ArrayList();
      lines.add("TARGET|" + targetName);
      lines.add("CATCH|Fishing");
      lines.add("NOTE|PokéSnacks do not affect fishing. Seasonings cleared.");

      for (int i = 0; i < entries.size(); i++) {
         SpawnEntry entry = (SpawnEntry)entries.get(i);
         lines.add("FISHROUTE|" + (i + 1));
         lines.add(FishingRoutePresentation.useOutputLine(entry));
         lines.add(this.fishingConditionsOutputLine(entry));
      }

      this.outputLines = List.copyOf(lines);
      this.statusLine = "Fishing route found";
      this.resultsScrollOffset = 0;
      SessionDiagnostics.event(
         "fishing-only-route",
         "pokemon="
            + pokemonKey
            + " routes="
            + entries.size()
            + " rods="
            + entries.stream().flatMap(entry -> entry.conditions.stream()).flatMap(condition -> condition.rodTypes.stream()).distinct().collect(Collectors.joining(","))
            + " clearedIngredients="
            + replacedIngredients
      );
      this.refreshButtonLabels();
      this.saveRememberedState();
   }

   private void showTargetRequirements() {
      if (this.selectedPokemon != null && this.selectedBiomeId != null) {
         Optional biome = this.resolveBiome();
         if (!biome.isEmpty()) {
            List routes = DataIndex.get()
               .spawnsForSpecies(this.selectedPokemon.key(), this.selectedSpawnFilter())
               .stream()
               .filter(entry -> !entry.isFishingRoute())
               .filter(StructureSelectorPolicy::routeIsAvailable)
               .filter(((BiomeMatcher)biome.get())::satisfiesEntryBiome)
               .filter(entry -> HabitatPolicy.allows((BiomeMatcher)biome.get(), entry, MenuStateStore.practicalHabitats()))
               .toList();
            ArrayList lines = new ArrayList();
            lines.add("HEADER|Spawn requirements");

            for (int i = 0; i < Math.min(4, routes.size()); i++) {
               SpawnEntry entry = (SpawnEntry)routes.get(i);
               lines.add(this.routeOutputLine(entry));
            }

            if (routes.size() > 4) {
               lines.add("+" + (routes.size() - 4) + " more routes");
            }

            if (routes.isEmpty()) {
               lines.add("No snack route in this biome.");
            }

            this.outputLines = lines;
         }
      }
   }

   private void reloadData() {
      if (this.calculating) {
         this.statusLine = "Wait for the calculation to finish.";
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
         this.pokemonButton.active = this.selectedPokemon != null && !this.allFormChoices(this.selectedPokemon).isEmpty();
      }

      if (this.deselectPokemonButton != null) {
         this.deselectPokemonButton.active = this.selectedPokemon != null;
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
      List signature = List.copyOf(Arrays.asList((Seasoning[])this.selected.clone()));
      if (!signature.equals(this.snackPreviewSignature)) {
         try {
            Method buildSelected = PokeSnackGiver.class.getDeclaredMethod("buildSelected", Seasoning[].class);
            buildSelected.setAccessible(true);
            Object builtSnack = buildSelected.invoke(null, (Object)this.selected.clone());
            Method stackAccessor = builtSnack.getClass().getDeclaredMethod("stack");
            stackAccessor.setAccessible(true);
            Object stack = stackAccessor.invoke(builtSnack);
            this.snackPreviewStack = stack instanceof ItemStack ? (ItemStack)stack : ItemStack.EMPTY;
            this.snackPreviewSignature = signature;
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
      MinecraftClient client = MinecraftClient.getInstance();
      if (this.giveSnackButton != null) {
         this.giveSnackButton.setMessage(Text.literal("Give"));
         this.giveSnackButton.active = PokeSnackGiver.canGive(client);
      }

      if (this.copyItemButton != null) {
         this.copyItemButton.active = client != null;
      }

      if (this.giveMinusButton != null) {
         this.giveMinusButton.active = this.giveAmount > 1;
      }

      String amountText;
      if (this.giveAmountField != null && !this.giveAmountField.isFocused() && !(amountText = String.valueOf(this.giveAmount)).equals(this.giveAmountField.getText())
         )
       {
         this.giveAmountField.setText(amountText);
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
      boolean enabled = !MenuStateStore.rememberEnabled();
      MenuStateStore.setRememberEnabled(enabled);
      if (enabled) {
         this.saveRememberedState();
         this.statusLine = "Remember choices: on";
      } else {
         this.statusLine = "Remember choices: off";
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
         this.statusLine = "Wait for the calculation to finish.";
      } else {
         boolean enabled = !MenuStateStore.onlyOwnedIngredients();
         MenuStateStore.setOnlyOwnedIngredients(enabled);
         BestPokeSnackOptimizer.clearCache();
         this.markOptimizerResultsStale("Settings changed. Calculate again.");
         this.statusLine = enabled
            ? "Only ingredients I own: on"
            : "Only ingredients I own: off";
         SessionDiagnostics.event("optimizer-option", "onlyOwned=" + enabled);
         this.refreshButtonLabels();
         this.saveRememberedState();
      }
   }

   private void togglePracticalHabitats() {
      if (this.calculating) {
         this.statusLine = "Wait for the calculation to finish.";
      } else {
         boolean enabled = !MenuStateStore.practicalHabitats();
         MenuStateStore.setPracticalHabitats(enabled);
         BiomeCatalog.clearCache();
         BestPokeSnackOptimizer.clearCache();
         this.refreshAvailableBiomes();
         if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
            this.selectedBiomeId = null;
         }

         if (this.hasComputedResults()) {
            ArrayList lines = new ArrayList();
            lines.add("STALE|Settings changed. Simulate or calculate again.");
            this.outputLines.stream().filter(item -> item == null || !item.startsWith("STALE|")).forEach(lines::add);
            this.outputLines = List.copyOf(lines);
         }

         this.statusLine = enabled
            ? "Realistic habitats: on"
            : "Realistic habitats: off";
         this.resultsScrollOffset = 0;
         SessionDiagnostics.event(
            "habitat-mode",
            "mode="
               + (enabled ? "practical" : "raw")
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
         this.statusLine = "Wait for the calculation to finish.";
         return;
      }

      MinecraftClient.getInstance().setScreen(SeasoningSelectionScreen.forExclusions(this, MenuStateStore.excludedIngredients(), excluded -> {
         MenuStateStore.setExcludedIngredients(excluded);
         BestPokeSnackOptimizer.clearCache();
         this.markOptimizerResultsStale("Settings changed. Calculate again.");
         this.statusLine = excluded.isEmpty() ? "No ingredients excluded" : "Excluded ingredients: " + excluded.size();
         SessionDiagnostics.event("optimizer-option", "excluded=" + excluded.size());
      }));
   }

   private void toggleMaximizeShinyChance() {
      if (this.calculating) {
         this.statusLine = "Wait for the calculation to finish.";
      } else {
         boolean enabled = !MenuStateStore.maximizeShinyChance();
         MenuStateStore.setMaximizeShinyChance(enabled);
         BestPokeSnackOptimizer.clearCache();
         this.markOptimizerResultsStale("Settings changed. Calculate again.");
         this.statusLine = enabled ? "Shiny boost: on" : "Shiny boost: off";
         SessionDiagnostics.event("optimizer-option", "maximizeShiny=" + enabled);
         this.refreshButtonLabels();
         this.saveRememberedState();
      }
   }

   private void markOptimizerResultsStale(String message) {
      if (this.hasComputedResults() && !this.outputLines.stream().anyMatch(item -> item != null && item.startsWith("STALE|"))) {
         ArrayList lines = new ArrayList();
         lines.add("STALE|" + message);
         lines.addAll(this.outputLines);
         this.outputLines = List.copyOf(lines);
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
                     this.selected[i] = Seasoning.findOrNone(snapshot.seasonings.get(i));
                  } catch (Exception error) {
                     this.selected[i] = Seasoning.NONE;
                  }
               }
            }

            boolean hasLocationResults = snapshot.outputLines != null
               && snapshot.outputLines
                  .stream()
                  .anyMatch(item -> item != null && (item.startsWith("CHANCE|") || item.startsWith("BIOME|") || item.startsWith("ALT|")));
            boolean sameWorld = snapshot.environmentIdentity != null && snapshot.environmentIdentity.equals(BiomeReplacementPolicy.cacheIdentity());
            if ((!hasLocationResults || sameWorld) && snapshot.outputLines != null && !snapshot.outputLines.isEmpty()) {
               this.outputLines = List.copyOf(snapshot.outputLines);
            }

            if (hasLocationResults && !sameWorld) {
               this.statusLine = "World changed";
               this.outputLines = List.of("Calculate again to find a location here.");
            } else {
               this.statusLine = snapshot.statusLine == null ? "" : snapshot.statusLine;
            }

            this.giveAmount = Math.max(1, Math.min(64, snapshot.giveAmount));
            if (sameWorld && this.hasComputedResults()) {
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

      MutableText label = Text.literal("Selected: ").append(Text.literal(this.selectedTargetDisplayName()).formatted(Formatting.YELLOW));
      if (this.allFormChoices(this.selectedPokemon).size() > 1) {
         label.append(Text.literal(" ▾"));
      }

      return label;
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

      boolean isMinior = "minior".equals(SpeciesInfo.normalize(species.key()));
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
         .sorted(Comparator.<FormSelectionScreen$FormOption>comparingInt(option -> {
            String key = SpeciesInfo.normalize(option.key());
            return !"__base__".equals(option.key()) && (!isMinior || !key.contains("meteor") || key.contains("core")) ? 1 : 0;
         }).thenComparing(FormSelectionScreen$FormOption::label, String.CASE_INSENSITIVE_ORDER))
         .toList();
   }

   private static String baseFormLabel(SpeciesInfo species) {
      return FormDisplayNames.baseFormLabel(species);
   }

   private static boolean isNonWildBattleForm(String formKey, String formLabel) {
      String combined = ((formKey == null ? "" : formKey) + " " + (formLabel == null ? "" : formLabel)).toLowerCase(Locale.ROOT);
      String normalized = SpeciesInfo.normalize(combined);
      return normalized.contains("mega")
         || normalized.contains("gigantamax")
         || normalized.contains("gmax")
         || normalized.contains("dynamax")
         || normalized.contains("eternamax")
         || normalized.contains("terastallized")
         || normalized.contains("terastalized");
   }

   private String selectedSpawnFilter() {
      if (this.selectedPokemon != null && this.selectedSpawnForm != null && !this.selectedSpawnForm.isBlank()) {
         String match = matchingSpawnFormKey(this.selectedSpawnForm, DataIndex.get().spawnFormOptions(this.selectedPokemon.key()));
         if (match != null) {
            return match;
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
            .filter(option -> formKeysMatch(option.key(), this.selectedSpawnForm))
            .map(FormSelectionScreen$FormOption::label)
            .findFirst()
            .orElse(prettyFormLabel(this.selectedSpawnForm))
         : "Any form";
   }

   private static String matchingSpawnFormKey(String formKey, List<DataIndex.FormSpawnOption> options) {
      if (formKey != null && formKey.equalsIgnoreCase("__base__")) {
         for (DataIndex.FormSpawnOption option : options) {
            if (option.key().equals("__base__")) {
               return "__base__";
            }
         }

         return null;
      } else {
         String wanted = simplifyFormKey(formKey);
         if (wanted.isBlank()) {
            return null;
         }

         for (DataIndex.FormSpawnOption option : options) {
            String candidate = simplifyFormKey(option.key());
            if (!candidate.isBlank() && (candidate.equals(wanted) || candidate.contains(wanted) || wanted.contains(candidate))) {
               return option.key();
            }
         }

         return null;
      }
   }

   private static boolean formKeysMatch(String left, String right) {
      if (!"__base__".equalsIgnoreCase(left) && !"__base__".equalsIgnoreCase(right)) {
         String simpleLeft = simplifyFormKey(left);
         String simpleRight = simplifyFormKey(right);
         return !simpleLeft.isBlank() && !simpleRight.isBlank() && (simpleLeft.equals(simpleRight) || simpleLeft.contains(simpleRight) || simpleRight.contains(simpleLeft));
      } else {
         return "__base__".equalsIgnoreCase(left) && "__base__".equalsIgnoreCase(right);
      }
   }

   private static String simplifyFormKey(String formKey) {
      if (formKey == null) {
         return "";
      }

      String simplified = SpeciesInfo.normalize(formKey);
      simplified = simplified.replace("hisuian", "hisui").replace("alolan", "alola").replace("galarian", "galar").replace("paldean", "paldea");

      for (String noise : List.of("flower", "form", "variant", "aspect", "mode", "style", "pattern", "breed", "props", "sprite", "base")) {
         simplified = simplified.replace(noise, "");
      }

      return simplified;
   }

   private static String prettyFormLabel(String formKey) {
      if (formKey != null && !formKey.isBlank()) {
         String spaced = formKey.replace('_', ' ').replace('-', ' ');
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

   private String selectedTargetDisplayName() {
      if (this.selectedPokemon == null) {
         return "Pokémon";
      }

      String displayName = this.selectedPokemon.displayName();
      if (this.selectedSpawnForm != null && !this.selectedSpawnForm.isBlank()) {
         String formLabel = this.selectedFormLabel();
         if (formLabel != null && !formLabel.isBlank() && !formLabel.equalsIgnoreCase("Any form") && !formLabel.equalsIgnoreCase("Base form") && !formLabel.equalsIgnoreCase("Base")) {
            String lowerLabel = formLabel.toLowerCase(Locale.ROOT).replace('_', '-').trim();

            for (String[] region : new String[][]{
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
               String prefix = region[0];
               if (lowerLabel.equals(prefix) || lowerLabel.startsWith(prefix + "-") || lowerLabel.startsWith(prefix + " ")) {
                  String rest = formLabel.substring(Math.min(formLabel.length(), prefix.length())).replaceFirst("^[\\s_-]+", "").trim();
                  return region[1] + " " + displayName + (rest.isBlank() ? "" : " (" + prettyFormLabel(rest) + ")");
               }
            }

            if (SpeciesInfo.normalize(displayName).equals("floette") && SpeciesInfo.normalize(formLabel).contains("eternalflower")) {
               return "Eternal Flower Floette";
            } else {
               return SpeciesInfo.normalize(formLabel).contains(SpeciesInfo.normalize(displayName)) ? formLabel : displayName + " (" + formLabel + ")";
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
      MinecraftClient client = MinecraftClient.getInstance();
      if (client == null || client.world == null || client.player == null) {
         return false;
      }

      if (this.selectedPokemon == null) {
         return true;
      }

      Optional biomeKey = client.world.getBiome(client.player.getBlockPos()).getKey();
      return biomeKey.isEmpty() ? false : this.availableBiomes.contains(((RegistryKey)biomeKey.get()).getValue().toString());
   }

   private static String comboText(List<Seasoning> seasonings) {
      if (seasonings != null && !seasonings.isEmpty()) {
         ArrayList names = new ArrayList();

         for (Seasoning seasoning : seasonings) {
            if (seasoning != Seasoning.NONE) {
               names.add(shortName(seasoning));
            }
         }

         return names.isEmpty() ? "No seasoning" : String.join(" + ", names);
      } else {
         return "No seasoning";
      }
   }

   private static String structureEstimateText(StructureEstimateOptimizer.Result result) {
      double low = result.lowChance() * 100.0;
      double high = result.highChance() * 100.0;
      return Math.abs(high - low) < 0.005
         ? String.format(Locale.ROOT, "About %.2f%% (estimate)", result.typicalChance() * 100.0)
         : String.format(Locale.ROOT, "%.2f%%–%.2f%% estimate", low, high);
   }

   private static String shortName(Seasoning seasoning) {
      String displayName = seasoning.displayName;
      int index = displayName.indexOf(" (");
      return index > 0 ? displayName.substring(0, index) : displayName;
   }

   private int longestSeasoningButtonWidth() {
      int widest = this.textRenderer.getWidth("No seasoning");

      for (Seasoning seasoning : Seasoning.values()) {
         widest = Math.max(widest, this.textRenderer.getWidth(shortName(seasoning)));
      }

      return widest + 14;
   }

   private int longestSelectedPokemonButtonWidth() {
      int widest = this.textRenderer.getWidth("Select a Pokémon");
      Set formSpecies = DataIndex.get().selectableSpawnFormSpeciesKeys();

      for (SpeciesInfo species : PerformanceWarmup.species()) {
         widest = Math.max(widest, this.textRenderer.getWidth("Selected: " + species.displayName()));
         if (formSpecies.contains(species.key()) && !"spinda".equals(species.key())) {
            for (FormSelectionScreen$FormOption option : this.allFormChoices(species)) {
               widest = Math.max(widest, this.textRenderer.getWidth("Selected: " + species.displayName() + " (" + option.label() + ") ▾"));
            }
         }
      }

      return widest + 14;
   }

   private static String trim(String text, int maxLength) {
      if (text == null) {
         return "";
      } else {
         return text.length() <= maxLength ? text : text.substring(0, Math.max(0, maxLength - 3)) + "...";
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

         int seasoningTop = this.uiTop + 36;

         for (int i = 0; i < this.seasoningButtons.size(); i++) {
            boolean onIcon = mouseX >= this.rightPanelX + 6 && mouseX < this.rightPanelX + 26 && mouseY >= seasoningTop + i * 28 && mouseY < seasoningTop + i * 28 + 20;
            if (onIcon || isInsideButton(this.seasoningButtons.get(i), mouseX, mouseY)) {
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

         for (SnackCalculatorScreen.RenderedPokemonCell cell : this.renderedPokemonCells) {
            if (!(mouseY < this.pokemonGridTop) && !(mouseY >= this.pokemonGridBottom) && cell.contains(mouseX, mouseY)) {
               if (cell.isOnStar(mouseX, mouseY)) {
                  MenuStateStore.toggleFavoritePokemon(cell.info().key());
                  this.rebuildMainPokemonFilter();
               } else {
                  this.selectMainPokemon(cell.info());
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

      boolean handled = SeasoningUiHelper.afterMouseClicked(super.mouseClicked(mouseX, mouseY, button), this, button);
      if (button == 0 && this.getFocused() instanceof ButtonWidget) {
         this.setFocused((Element)null);
      }

      return handled;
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
      int lowerControlsY = this.pokemonLowerControlsY;
      context.fill(this.uiLeft - 4, this.uiTop - 2, this.uiLeft + this.leftPanelWidth + 4, lowerControlsY + 26, 1478694198);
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
      boolean snackPreviewHovered = this.renderSnackPreview(context, mouseX, mouseY);
      SnackCalculatorScreen.RenderedPokemonCell hoveredCell = this.renderMainPokemonGrid(context, mouseX, mouseY);
      int textX = this.resultsX + 7;
      int lineY = this.resultsY + 7;
      int textWidth = Math.max(20, this.resultsWidth - 22);
      List lines = this.resultVisualLines(textWidth);
      this.resultsScrollOffset = Math.max(0, Math.min(this.resultsMaxScrollOffset(), this.resultsScrollOffset));
      int visibleLines = this.resultsVisibleLineCount();
      List iconTooltip = List.of();
      List textTooltip = List.of();
      this.hoveredResultAction = null;

      for (int i = this.resultsScrollOffset; i < Math.min(lines.size(), this.resultsScrollOffset + visibleLines); i++) {
         SnackCalculatorScreen.ResultVisualLine line = (SnackCalculatorScreen.ResultVisualLine)lines.get(i);
         boolean lineHovered = mouseY >= lineY && mouseY < lineY + 12 && mouseX >= textX && mouseX < this.resultsX + this.resultsWidth - 7;
         if (!line.text().isEmpty()) {
            if (lineHovered && line.actionKey() != null && line.actionStart() >= 0 && line.actionEnd() > line.actionStart()) {
               int actionStartX = textX + (int)Math.floor(this.textRenderer.getWidth(line.text().substring(0, line.actionStart())) * line.scale());
               int actionEndX = textX + (int)Math.ceil(this.textRenderer.getWidth(line.text().substring(0, line.actionEnd())) * line.scale());
               if (mouseX >= actionStartX && mouseX <= actionEndX) {
                  context.fill(actionStartX - 1, lineY - 1, actionEndX + 1, lineY + 11, 1346322208);
                  this.hoveredResultAction = line.actionKey();
                  textTooltip = line.textTooltip();
               }
            }

            this.drawScaledLeftText(context, line.text(), textX, lineY, line.color(), line.scale());
            int textEndX = textX + (int)Math.ceil(this.textRenderer.getWidth(line.text()) * line.scale());
            if (lineHovered && mouseX <= textEndX && line.actionKey() == null && !line.textTooltip().isEmpty()) {
               textTooltip = line.textTooltip();
            }

            if (!line.tooltip().isEmpty() && line.tooltipStart() >= 0 && line.tooltipEnd() > line.tooltipStart() && mouseY >= lineY && mouseY < lineY + 12) {
               int tooltipStartX = textX + (int)Math.floor(this.textRenderer.getWidth(line.text().substring(0, line.tooltipStart())) * line.scale());
               int tooltipEndX = textX + (int)Math.ceil(this.textRenderer.getWidth(line.text().substring(0, line.tooltipEnd())) * line.scale());
               if (mouseX >= tooltipStartX && mouseX <= tooltipEndX) {
                  iconTooltip = line.tooltip();
               }
            }
         }

         lineY += 12;
      }

      int barX = this.resultsX + this.resultsWidth - 5;
      context.fill(barX, this.resultsY + 4, barX + 4, this.resultsY + this.resultsHeight - 4, 1345664309);
      if (this.resultsMaxScrollOffset() > 0) {
         int trackHeight = this.resultsHeight - 8;
         int thumbHeight = this.resultsThumbHeight();
         int thumbY = this.resultsY + 4 + (int)Math.round((trackHeight - thumbHeight) * ((double)this.resultsScrollOffset / this.resultsMaxScrollOffset()));
         context.fill(barX, thumbY, barX + 4, thumbY + thumbHeight, this.draggingResultsScrollbar ? -1644826 : -4671304);
      }

      this.renderPokemonSortDropdown(context, mouseX, mouseY);
      if (hoveredCell != null && !this.pokemonSortMenuOpen) {
         ArrayList tooltip = new ArrayList();
         tooltip.add(Text.literal(hoveredCell.info.displayName()));
         if (hoveredCell.info.nationalPokedexNumber() != Integer.MAX_VALUE) {
            tooltip.add(Text.literal(String.format(Locale.ROOT, "#%03d", hoveredCell.info.nationalPokedexNumber())));
         }

         tooltip.add(Text.literal(MenuStateStore.isFavoritePokemon(hoveredCell.info.key()) ? "★ Favorite" : "☆ Click star to favorite"));
         context.drawTooltip(this.textRenderer, tooltip, mouseX, mouseY);
      }

      PokemonZoomOverlay.render(this, context, mouseX, mouseY);
      InlineFormDropdown.render(this, context, mouseX, mouseY);
      SeasoningUiHelper.afterCalculatorRender(this, context, mouseX, mouseY);
      if (snackPreviewHovered && !this.snackPreviewStack.isEmpty()) {
         context.drawItemTooltip(this.textRenderer, this.snackPreviewStack, mouseX, mouseY);
      } else if (!iconTooltip.isEmpty()) {
         this.renderBlockIconTooltip(context, iconTooltip, mouseX, mouseY);
      } else if (!textTooltip.isEmpty()) {
         this.renderTextTooltip(context, textTooltip, mouseX, mouseY);
      } else {
         this.renderControlTooltip(context, mouseX, mouseY);
      }

      context.getMatrices().pop();
   }

   private void renderTextTooltip(DrawContext context, List<String> lines, int mouseX, int mouseY) {
      ArrayList texts = new ArrayList();

      for (String line : lines) {
         texts.add(Text.literal(line));
      }

      if (!texts.isEmpty()) {
         context.drawTooltip(this.textRenderer, texts, mouseX, mouseY);
      }
   }

   private void renderBlockIconTooltip(DrawContext context, List<ItemStack> stacks, int mouseX, int mouseY) {
      int count = Math.min(48, stacks.size());
      if (count > 0) {
         OverlayZ.push(context);

         try {
            int columns = Math.min(8, count);
            int rows = (count + columns - 1) / columns;
            int boxWidth = columns * 18 + 8;
            int boxHeight = rows * 18 + 8;
            int boxX = Math.max(4, Math.min(mouseX + 10, this.width - boxWidth - 4));
            int boxY = Math.max(4, Math.min(mouseY + 10, this.height - boxHeight - 4));
            context.fill(boxX - 1, boxY - 1, boxX + boxWidth + 1, boxY + boxHeight + 1, -11513856);
            context.fill(boxX, boxY, boxX + boxWidth, boxY + boxHeight, -15728624);

            for (int i = 0; i < count; i++) {
               int iconX = boxX + 4 + i % columns * 18;
               int iconY = boxY + 4 + i / columns * 18;
               ItemStack stack = (ItemStack)stacks.get(i);
               String fluidId = fluidIdForSourceIcon(stack);
               if (fluidId != null) {
                  renderFluidSourceIcon(context, iconX, iconY, fluidId);
               } else {
                  context.drawItem(stack, iconX, iconY);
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

   private static void renderFluidSourceIcon(DrawContext context, int x, int y, String fluidId) {
      String lowerId = fluidId == null ? "" : fluidId.toLowerCase(Locale.ROOT);
      if (lowerId.endsWith(":water")) {
         renderWaterSourceIcon(context, x, y);
      } else if (lowerId.endsWith(":lava")) {
         renderLavaSourceIcon(context, x, y);
      } else {
         int hash = lowerId.hashCode();
         int red = 72 + (hash >>> 16 & 127);
         int green = 72 + (hash >>> 8 & 127);
         int blue = 72 + (hash & 127);
         int baseColor = 0xFF000000 | red << 16 | green << 8 | blue;
         int highlight = 0xFF000000 | Math.min(255, red + 45) << 16 | Math.min(255, green + 45) << 8 | Math.min(255, blue + 45);
         context.fill(x + 1, y + 3, x + 15, y + 15, -14671840);
         context.fill(x + 2, y + 4, x + 14, y + 14, baseColor);
         context.fill(x + 3, y + 5, x + 10, y + 7, highlight);
         context.fill(x + 5, y + 10, x + 13, y + 12, highlight);
      }
   }

   private static void renderWaterSourceIcon(DrawContext context, int x, int y) {
      context.fill(x + 1, y + 3, x + 15, y + 15, -16175778);
      context.fill(x + 2, y + 4, x + 14, y + 14, -534480696);
      context.fill(x + 2, y + 4, x + 14, y + 7, -263542552);
      context.fill(x + 3, y + 5, x + 8, y + 6, -4133121);
      context.fill(x + 9, y + 7, x + 13, y + 8, -8925185);
      context.fill(x + 3, y + 10, x + 7, y + 11, -11160082);
      context.fill(x + 12, y + 7, x + 14, y + 14, -1072276322);
      context.fill(x + 2, y + 14, x + 14, y + 15, -16375995);
   }

   private static void renderLavaSourceIcon(DrawContext context, int x, int y) {
      context.fill(x + 1, y + 3, x + 15, y + 15, -10873088);
      context.fill(x + 2, y + 4, x + 14, y + 14, -960000);
      context.fill(x + 2, y + 4, x + 14, y + 7, -22528);
      context.fill(x + 3, y + 5, x + 8, y + 6, -154);
      context.fill(x + 9, y + 8, x + 13, y + 10, -12246);
      context.fill(x + 3, y + 11, x + 7, y + 13, -30208);
      context.fill(x + 11, y + 5, x + 13, y + 7, -103);
      context.fill(x + 2, y + 14, x + 14, y + 15, -8773376);
   }

   private void drawScaledLeftText(DrawContext context, String text, int x, int y, int color, float scale) {
      if (Math.abs(scale - 1.0F) < 0.001F) {
         context.drawTextWithShadow(this.textRenderer, Text.literal(text), x, y, color);
      } else {
         context.getMatrices().push();
         context.getMatrices().translate(x, y, 0.0F);
         context.getMatrices().scale(scale, scale, 1.0F);
         context.drawTextWithShadow(this.textRenderer, Text.literal(text), 0, 0, color);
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
         String star = this.pokemonFavoriteMode == SnackCalculatorScreen.PokemonFavoriteMode.OFF ? "☆" : "★";

         int color = switch (this.pokemonFavoriteMode) {
            case OFF -> 12105912;
            case FIRST -> 16777045;
            case ONLY -> 16755200;
         };
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal(star),
            this.pokemonFavoritesButton.getX() + this.pokemonFavoritesButton.getWidth() / 2,
            this.pokemonFavoritesButton.getY() + 6,
            color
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
         int color = MenuStateStore.maximizeShinyChance() ? -1 : -2565928;
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal("✦"),
            this.shinyChanceButton.getX() + this.shinyChanceButton.getWidth() / 2,
            this.shinyChanceButton.getY() + 6,
            color
         );
      }
   }

   private void renderButtonItemIcon(DrawContext context, ButtonWidget button, String itemId) {
      if (button != null) {
         ItemStack stack = registeredItemStack(itemId);
         if (!stack.isEmpty()) {
            context.drawItem(stack, button.getX() + 2, button.getY() + 2);
         }
      }
   }

   private void renderCycleIcon(DrawContext context) {
      if (this.cycleSpritesButton != null) {
         int x = this.cycleSpritesButton.getX() + 4;
         int y = this.cycleSpritesButton.getY() + 5;
         int color = -1513240;
         context.fill(x + 2, y, x + 9, y + 1, color);
         context.fill(x + 8, y + 1, x + 10, y + 3, color);
         context.fill(x + 7, y + 3, x + 9, y + 4, color);
         context.fill(x + 1, y + 7, x + 8, y + 8, color);
         context.fill(x, y + 5, x + 2, y + 7, color);
         context.fill(x + 1, y + 4, x + 3, y + 5, color);
      }
   }

   private void renderReloadIcon(DrawContext context) {
      if (this.reloadButton != null) {
         int x = this.reloadButton.getX() + 5;
         int y = this.reloadButton.getY() + 5;
         int color = -1513240;
         context.fill(x + 2, y, x + 8, y + 1, color);
         context.fill(x + 1, y + 1, x + 3, y + 3, color);
         context.fill(x, y + 2, x + 1, y + 7, color);
         context.fill(x + 7, y, x + 10, y + 3, color);
         context.fill(x + 2, y + 9, x + 8, y + 10, color);
         context.fill(x + 7, y + 7, x + 9, y + 9, color);
         context.fill(x + 9, y + 3, x + 10, y + 8, color);
         context.fill(x, y + 7, x + 3, y + 10, color);
      }
   }

   private void renderCopyIcon(DrawContext context) {
      if (this.copyItemButton != null) {
         int x = this.copyItemButton.getX() + 6;
         int y = this.copyItemButton.getY() + 5;
         int color = this.copyItemButton.active ? -1513240 : -7829368;
         context.fill(x + 2, y, x + 8, y + 1, color);
         context.fill(x + 7, y, x + 8, y + 7, color);
         context.fill(x + 2, y, x + 3, y + 3, color);
         context.fill(x, y + 3, x + 6, y + 4, color);
         context.fill(x, y + 3, x + 1, y + 10, color);
         context.fill(x, y + 9, x + 6, y + 10, color);
         context.fill(x + 5, y + 6, x + 6, y + 10, color);
      }
   }

   private void renderControlTooltip(DrawContext context, int mouseX, int mouseY) {
      String title = null;
      String detail = null;
      String titleColor = "gray";
      if (isInsideButton(this.pokemonNamesButton, mouseX, mouseY)) {
         title = "Names: " + (this.pokemonNamesShown ? "on" : "off");
         detail = "Show names instead of Pokédex numbers.";
         titleColor = this.pokemonNamesShown ? "yellow" : "gray";
      } else if (isInsideButton(this.pokemonFormsButton, mouseX, mouseY)) {
         title = "Forms filter: " + (this.pokemonFormsOnly ? "on" : "off");
         detail = this.pokemonFormsOnly ? "Show only Pokémon with a form menu." : "Show every Pokémon.";
         titleColor = this.pokemonFormsOnly ? "light_purple" : "gray";
      } else if (isInsideButton(this.pokemonRegionButton, mouseX, mouseY)) {
         title = "Region groups: " + (this.pokemonRegionGrouped ? "on" : "off");
         detail = "Split the list into Kanto, Johto, and other regions.";
         titleColor = this.pokemonRegionGrouped ? "gold" : "gray";
      } else if (isInsideButton(this.pokemonFavoritesButton, mouseX, mouseY)) {
         title = switch (this.pokemonFavoriteMode) {
            case OFF -> "Favorites: off";
            case FIRST -> "Favorites: first";
            case ONLY -> "Favorites: only";
         };

         detail = switch (this.pokemonFavoriteMode) {
            case OFF -> "Click to put favorites first.";
            case FIRST -> "Click to show only favorites.";
            case ONLY -> "Click to turn this filter off.";
         };

         titleColor = switch (this.pokemonFavoriteMode) {
            case OFF -> "gray";
            case FIRST -> "yellow";
            case ONLY -> "gold";
         };
      } else if (isInsideButton(this.ownedOnlyButton, mouseX, mouseY)) {
         boolean onlyOwned = MenuStateStore.onlyOwnedIngredients();
         title = "Only ingredients I own: " + (onlyOwned ? "on" : "off");
         detail = onlyOwned
            ? "Only use items in your inventory or the Tom's storage terminal you opened this from."
            : "Use any ingredient.";
         titleColor = onlyOwned ? "gold" : "gray";
      } else if (isInsideButton(this.habitatButton, mouseX, mouseY)) {
         boolean practicalHabitats = MenuStateStore.practicalHabitats();
         title = "Realistic habitats: " + (practicalHabitats ? "on" : "off");
         detail = practicalHabitats ? "Skip odd results, like land Pokémon in oceans." : "Show every location allowed by the spawn files.";
         titleColor = practicalHabitats ? "aqua" : "gray";
      } else if (isInsideButton(this.exclusionsButton, mouseX, mouseY)) {
         int excludedCount = MenuStateStore.excludedIngredients().size();
         title = "Excluded ingredients: " + excludedCount;
         detail = "Ingredients the search never uses.";
         titleColor = excludedCount > 0 ? "dark_purple" : "gray";
      } else if (isInsideButton(this.shinyChanceButton, mouseX, mouseY)) {
         boolean maximizeShinyChance = MenuStateStore.maximizeShinyChance();
         title = "Shiny boost: " + (maximizeShinyChance ? "on" : "off");
         detail = maximizeShinyChance ? "Use the best shiny boosts, plus one ingredient for this Pokémon." : "Focus on the highest spawn odds.";
         titleColor = maximizeShinyChance ? "white" : "gray";
      } else if (isInsideButton(this.copyItemButton, mouseX, mouseY)) {
         title = "Copy /give command";
         detail = "Copy a ready-to-paste command. Colors are removed.";
         titleColor = "aqua";
      } else if (isInsideButton(this.rememberButton, mouseX, mouseY)) {
         boolean rememberEnabled = MenuStateStore.rememberEnabled();
         title = "Remember choices: " + (rememberEnabled ? "on" : "off");
         detail = "Save your Pokémon, seasonings, biome, and results.";
         titleColor = rememberEnabled ? "green" : "gray";
      } else if (isInsideButton(this.cycleSpritesButton, mouseX, mouseY)) {
         title = "Moving sprites: " + (this.pokemonSpritesCycle ? "on" : "off");
         detail = "Let Pokémon pictures switch between their forms.";
         titleColor = this.pokemonSpritesCycle ? "blue" : "gray";
      } else if (isInsideButton(this.reloadButton, mouseX, mouseY)) {
         title = "Reload Pokémon data";
         detail = "Re-read Pokémon and spawn data from installed mods.";
         titleColor = "aqua";
      }

      if (title != null) {
         ArrayList lines = new ArrayList();
         Formatting formatting = Formatting.byName(titleColor);
         MutableText titleText = Text.literal(title);
         if (formatting != null) {
            titleText = titleText.formatted(formatting);
         }

         lines.add(titleText);
         if (detail != null) {
            lines.add(Text.literal(detail));
         }

         context.drawTooltip(this.textRenderer, lines, mouseX, mouseY);
      }
   }

   private void drawButtonHighlight(DrawContext context, ButtonWidget button, int color) {
      if (button != null) {
         int x = button.getX();
         int y = button.getY();
         int width = button.getWidth();
         int height = button.getHeight();
         context.fill(x, y, x + width, y + 1, color);
         context.fill(x, y + height - 1, x + width, y + height, color);
         context.fill(x, y, x + 1, y + height, color);
         context.fill(x + width - 1, y, x + width, y + height, color);
      }
   }

   private void renderSearchClear(DrawContext context, int mouseX, int mouseY) {
      if (this.searchClearVisible()) {
         boolean hovered = mouseX >= this.searchClearX
            && mouseX < this.searchClearX + this.searchClearSize
            && mouseY >= this.searchClearY
            && mouseY < this.searchClearY + this.searchClearSize;
         context.fill(
            this.searchClearX,
            this.searchClearY,
            this.searchClearX + this.searchClearSize,
            this.searchClearY + this.searchClearSize,
            hovered ? -8947849 : -11250604
         );
         context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("×"), this.searchClearX + this.searchClearSize / 2, this.searchClearY + 4, 16777215);
      }
   }

   private boolean renderSnackPreview(DrawContext context, int mouseX, int mouseY) {
      int x = this.snackPreviewX;
      int y = this.snackPreviewY;
      context.fill(x, y, x + 20, y + 20, -1067491489);
      context.fill(x, y, x + 20, y + 1, -4737097);
      context.fill(x, y + 19, x + 20, y + 20, -4737097);
      context.fill(x, y, x + 1, y + 20, -4737097);
      context.fill(x + 19, y, x + 20, y + 20, -4737097);
      if (!this.snackPreviewStack.isEmpty()) {
         context.drawItem(this.snackPreviewStack, x + 2, y + 2);
      }

      return mouseX >= x && mouseX < x + 20 && mouseY >= y && mouseY < y + 20;
   }

   private void renderSeasoningIcons(DrawContext context) {
      int top = this.uiTop + 36;

      for (int i = 0; i < 3; i++) {
         int x = this.rightPanelX + 6;
         int y = top + i * 28;
         context.fill(x, y, x + 20, y + 20, -1067491489);
         context.fill(x, y, x + 20, y + 1, -4737097);
         context.fill(x, y + 20 - 1, x + 20, y + 20, -4737097);
         context.fill(x, y, x + 1, y + 20, -4737097);
         context.fill(x + 20 - 1, y, x + 20, y + 20, -4737097);
         ItemStack stack = this.seasoningStack(this.selected[i]);
         if (!stack.isEmpty()) {
            context.drawItem(stack, x + 2, y + 2);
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

   private SnackCalculatorScreen.RenderedPokemonCell renderMainPokemonGrid(DrawContext context, int mouseX, int mouseY) {
      this.renderedPokemonCells.clear();
      SnackCalculatorScreen.RenderedPokemonCell hovered = null;
      int rowY = this.pokemonGridTop - (int)Math.round(this.pokemonScrollPixels);
      context.enableScissor(
         this.presentationClipFloor(this.pokemonGridX),
         this.presentationClipFloor(this.pokemonGridTop),
         this.presentationClipCeil(this.pokemonGridX + this.pokemonGridWidth),
         this.presentationClipCeil(this.pokemonGridBottom)
      );

      try {
         for (SnackCalculatorScreen.PokemonLayoutRow row : this.pokemonLayoutRows) {
            if (rowY + row.height() > this.pokemonGridTop && rowY < this.pokemonGridBottom) {
               if (row.header() != null) {
                  int headerY = rowY + 5;
                  context.drawTextWithShadow(this.textRenderer, Text.literal(row.header()), this.pokemonGridX + 4, headerY, -921103);
                  int ruleY = rowY + 20 - 3;
                  context.fill(this.pokemonGridX + 4, ruleY, this.pokemonGridX + this.pokemonGridWidth - 4, ruleY + 1, 1888121487);
               } else {
                  for (int i = 0; i < row.pokemon().size(); i++) {
                     SpeciesInfo species = row.pokemon().get(i);
                     int cellX = this.pokemonGridX + i * (this.pokemonCellWidth + 2);
                     SnackCalculatorScreen.RenderedPokemonCell cell = new SnackCalculatorScreen.RenderedPokemonCell(
                        species, cellX, rowY, this.pokemonCellWidth, this.pokemonCellSize
                     );
                     this.renderedPokemonCells.add(cell);
                     boolean cellHovered = mouseY >= this.pokemonGridTop && mouseY < this.pokemonGridBottom && cell.contains(mouseX, mouseY);
                     if (cellHovered) {
                        hovered = cell;
                     }

                     this.renderPokemonTile(context, cell, cellHovered);
                  }
               }
            }

            rowY += row.height();
         }
      } finally {
         context.disableScissor();
      }

      int barX = this.pokemonGridX + this.pokemonGridWidth + 2;
      context.fill(barX, this.pokemonGridTop, barX + 4, this.pokemonGridBottom, 1345664309);
      int maxScroll = this.mainPokemonMaxScrollPixels();
      if (maxScroll > 0) {
         int trackHeight = this.pokemonGridBottom - this.pokemonGridTop;
         int thumbHeight = this.mainPokemonThumbHeight();
         int thumbY = this.pokemonGridTop + (int)Math.round((trackHeight - thumbHeight) * (this.pokemonScrollPixels / maxScroll));
         context.fill(barX, thumbY, barX + 4, thumbY + thumbHeight, this.draggingPokemonScrollbar ? -1644826 : -4671304);
      }

      return hovered;
   }

   private void renderPokemonTile(DrawContext context, SnackCalculatorScreen.RenderedPokemonCell cell, boolean hovered) {
      int x = cell.x();
      int y = cell.y();
      boolean selected = this.selectedPokemon != null && this.selectedPokemon.key().equals(cell.info().key());
      int background = hovered ? -797477001 : -1067491489;
      context.fill(x, y, x + cell.width(), y + cell.height(), background);
      int border = selected ? -171 : -4737097;
      context.fill(x, y, x + cell.width(), y + 1, border);
      context.fill(x, y + cell.height() - 1, x + cell.width(), y + cell.height(), border);
      context.fill(x, y, x + 1, y + cell.height(), border);
      context.fill(x + cell.width() - 1, y, x + cell.width(), y + cell.height(), border);
      int iconSize = PokemonZoomOverlay.iconSize();
      int iconX = x + (cell.width() - iconSize) / 2;
      int iconCenterOffset = Math.max(8, Math.min(cell.height() - 8, (int)Math.round(cell.height() * 0.38)));
      int iconY = y + iconCenterOffset - iconSize / 2;
      MinimapSpriteResolver.SpriteRef spriteRef = selected && this.selectedSpawnForm != null
         ? MinimapSpriteResolver.spriteForSpawnForm(cell.info(), this.selectedSpawnForm, this.selectedFormLabel())
         : MinimapSpriteResolver.spriteFor(cell.info(), this.pokemonSpritesCycle);
      if (spriteRef != null) {
         MinimapSpriteResolver.useNearest(spriteRef);
         context.drawTexture(
            spriteRef.texture(), iconX, iconY, iconSize, iconSize, 0.0F, 0.0F, spriteRef.textureWidth(), spriteRef.textureHeight(), spriteRef.textureWidth(), spriteRef.textureHeight()
         );
      } else {
         ItemStack icon = PokemonIconFactory.iconFor(cell.info());
         if (!icon.isEmpty()) {
            this.drawScaledPokemonItemIcon(context, icon, iconX, iconY, iconSize);
         }
      }

      if (cell.height() >= 26) {
         String label = this.mainPokemonLabel(cell.info());
         int labelColor = selected ? 16777045 : 16777215;
         int labelY = y + Math.max(4, cell.height() - 11);
         this.drawAdaptiveCenteredText(context, label, x + cell.width() / 2, labelY, Math.max(8, cell.width() - 4), labelColor);
      }

      boolean favorite = MenuStateStore.isFavoritePokemon(cell.info().key());
      if (cell.width() >= 14 && cell.height() >= 14) {
         context.drawTextWithShadow(this.textRenderer, favorite ? "★" : "☆", x + cell.width() - 8, y + 1, favorite ? 16777045 : 14211288);
      }
   }

   private void drawScaledPokemonItemIcon(DrawContext context, ItemStack stack, int x, int y, int size) {
      float scale = Math.max(1.0F, size / 16.0F);
      context.getMatrices().push();

      try {
         context.getMatrices().translate(x, y, 0.0F);
         context.getMatrices().scale(scale, scale, 1.0F);
         context.drawItem(stack, 0, 0);
      } finally {
         context.getMatrices().pop();
      }
   }

   private boolean handlePokemonSortMenuClick(double mouseX, double mouseY) {
      if (this.pokemonSortButton == null) {
         return false;
      }

      int menuX = this.pokemonSortButton.getX();
      int menuY = this.pokemonSortButton.getY() + this.pokemonSortButton.getHeight() + 1;
      int menuWidth = Math.max(86, this.pokemonSortButton.getWidth());
      byte rowHeight = 18;
      SnackCalculatorScreen.PokemonSortMode[] modes = SnackCalculatorScreen.PokemonSortMode.values();
      if (!(mouseX < menuX) && !(mouseX >= menuX + menuWidth) && !(mouseY < menuY) && !(mouseY >= menuY + rowHeight * modes.length)) {
         int row = (int)((mouseY - menuY) / rowHeight);
         if (row >= 0 && row < modes.length) {
            this.pokemonSortMode = modes[row];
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

   private void renderPokemonSortDropdown(DrawContext context, int mouseX, int mouseY) {
      OverlayZ.push(context);
      if (this.pokemonSortMenuOpen && this.pokemonSortButton != null) {
         int menuX = this.pokemonSortButton.getX();
         int menuY = this.pokemonSortButton.getY() + this.pokemonSortButton.getHeight() + 1;
         int menuWidth = Math.max(86, this.pokemonSortButton.getWidth());
         byte rowHeight = 18;
         SnackCalculatorScreen.PokemonSortMode[] modes = SnackCalculatorScreen.PokemonSortMode.values();
         context.fill(menuX - 2, menuY - 2, menuX + menuWidth + 2, menuY + rowHeight * modes.length + 2, -15265255);

         for (int i = 0; i < modes.length; i++) {
            int rowY = menuY + i * rowHeight;
            boolean hovered = mouseX >= menuX && mouseX < menuX + menuWidth && mouseY >= rowY && mouseY < rowY + rowHeight;
            context.fill(menuX, rowY, menuX + menuWidth, rowY + rowHeight, hovered ? -8947849 : -11250604);
            context.fill(menuX, rowY + rowHeight - 1, menuX + menuWidth, rowY + rowHeight, 1883258944);
            int color = modes[i] == this.pokemonSortMode ? 16777045 : 16777215;
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(modes[i].label), menuX + menuWidth / 2, rowY + 5, color);
         }

         OverlayZ.pop(context);
      } else {
         OverlayZ.pop(context);
      }
   }

   private static boolean isInsideWidget(TextFieldWidget field, double x, double y) {
      return field != null && x >= field.getX() && x < field.getX() + field.getWidth() && y >= field.getY() && y < field.getY() + field.getHeight();
   }

   private static boolean isInsideButton(ButtonWidget button, double x, double y) {
      return button != null && x >= button.getX() && x < button.getX() + button.getWidth() && y >= button.getY() && y < button.getY() + button.getHeight();
   }

   private void drawAdaptiveCenteredText(DrawContext context, String text, int centerX, int y, int maxWidth, int color) {
      if (text != null && !text.isBlank()) {
         int textWidth = this.textRenderer.getWidth(text);
         if (textWidth <= maxWidth) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(text), centerX, y, color);
         } else {
            float scale = Math.max(0.38F, (float)maxWidth / textWidth);
            context.getMatrices().push();
            context.getMatrices().translate(centerX, y, 0.0F);
            context.getMatrices().scale(scale, scale, 1.0F);
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(text), 0, 0, color);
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

      MinecraftClient client = MinecraftClient.getInstance();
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
         if (!PokeSnackCalcClient.matchesOpenCalculatorKey(keyCode, scanCode) && (client == null || !client.options.inventoryKey.matchesKey(keyCode, scanCode))) {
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
      static SnackCalculatorScreen.PokemonLayoutRow header(String title) {
         return new SnackCalculatorScreen.PokemonLayoutRow(title, List.of(), 20);
      }

      static SnackCalculatorScreen.PokemonLayoutRow pokemon(List<SpeciesInfo> species, int height) {
         return new SnackCalculatorScreen.PokemonLayoutRow(null, List.copyOf(species), height);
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
      boolean contains(double pointX, double pointY) {
         return pointX >= this.x && pointX < this.x + this.width && pointY >= this.y && pointY < this.y + this.height;
      }

      boolean isOnStar(double pointX, double pointY) {
         return pointX >= this.x + this.width - 11 && pointX < this.x + this.width && pointY >= this.y && pointY < this.y + 11;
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
      ResultVisualLine(String text, int color, float scale, List<ItemStack> tooltip) {
         this(
            text,
            color,
            scale,
            tooltip,
            tooltip != null && !tooltip.isEmpty() ? 0 : -1,
            tooltip != null && !tooltip.isEmpty() && text != null ? text.length() : -1,
            List.of(),
            null,
            -1,
            -1
         );
      }

      ResultVisualLine(String text, int color, float scale, List<ItemStack> tooltip, int tooltipStart, int tooltipEnd) {
         this(text, color, scale, tooltip, tooltipStart, tooltipEnd, List.of(), null, -1, -1);
      }
   }
}
