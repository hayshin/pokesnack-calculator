package dev.hayshin.pokesnackcalc.client;

import static dev.hayshin.pokesnackcalc.client.GuiPanels.PANEL_COLOR;
import static dev.hayshin.pokesnackcalc.client.GuiPanels.PANEL_TEXT_COLOR;
import static dev.hayshin.pokesnackcalc.client.GuiPanels.TAB_HEIGHT;
import static dev.hayshin.pokesnackcalc.client.GuiPanels.WINDOW_MARGIN;
import static dev.hayshin.pokesnackcalc.client.GuiPanels.WINDOW_PADDING;
import static dev.hayshin.pokesnackcalc.client.GuiPanels.drawInset;
import static dev.hayshin.pokesnackcalc.client.GuiPanels.drawPanel;

import dev.hayshin.pokesnackcalc.cache.DiskCacheStore;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.calc.BaitRecipe;
import dev.hayshin.pokesnackcalc.calc.BestBaitOptimizer;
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
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SnackConfig;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import dev.hayshin.pokesnackcalc.local.ClientWorldScanner;
import dev.hayshin.pokesnackcalc.local.LocalSnapshot;
import dev.hayshin.pokesnackcalc.local.LocalSpawnModel;
import dev.hayshin.pokesnackcalc.local.StructureChoices;
import dev.hayshin.pokesnackcalc.local.WorldState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.sound.SoundEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.MutableText;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;

public final class SnackCalculatorScreen extends FittedScreen {
   static final ExecutorService OPTIMIZER_EXECUTOR = Executors.newSingleThreadExecutor(item -> {
      Thread thread = new Thread(item, "PokeSnack Calculator Optimizer");
      thread.setDaemon(true);
      thread.setPriority(1);
      return thread;
   });
   private final Screen parent;
   private final FormChoices formChoices = new FormChoices();
   private final ResultsView results = new ResultsView(MinecraftClient.getInstance().textRenderer, new ResultsView.Source() {
      @Override
      public String statusLine() {
         return SnackCalculatorScreen.this.statusLine;
      }

      @Override
      public List<String> outputLines() {
         return SnackCalculatorScreen.this.outputLines;
      }

      @Override
      public SpeciesInfo target() {
         return SnackCalculatorScreen.this.selectedPokemon;
      }

      @Override
      public String biomeId() {
         return SnackCalculatorScreen.this.selectedBiomeId;
      }
   });
   private SpeciesInfo selectedPokemon;
   private String selectedSpawnForm;
   private String selectedBiomeId;
   private List<String> availableBiomes = List.of();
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
   private ButtonWidget simulateButton;
   private ButtonWidget simulateHereButton;
   private ButtonWidget structureButton;
   private String localStructure = StructureChoices.NONE;
   private ButtonWidget clearInputsButton;
   private ButtonWidget pullIngredientsButton;
   private ButtonWidget pullFullRecipeButton;
   private ItemStack snackPreviewStack = ItemStack.EMPTY;
   private List<Object> snackPreviewSignature = List.of();
   private int snackPreviewX;
   private int snackPreviewY;
   private final Seasoning[] selected = new Seasoning[]{Seasoning.NONE, Seasoning.NONE, Seasoning.NONE};
   private final List<ButtonWidget> seasoningButtons = new ArrayList<>();
   private List<String> outputLines = List.of();
   private String statusLine = "";
   private List<Seasoning> resultSeasoningSignature = List.of();
   /** What Give hands out after a fishing-only result: Poké Bait, the raw item, or (NONE) a PokéSnack. */
   private BaitMode resultBaitMode = BaitMode.NONE;
   /** True on the Poké Bait tab, false on the PokéSnack tab. */
   private boolean baitTab = MenuStateStore.baitTab();
   /** The hidden tab's results, ingredients and biome, put back when the player switches to it. */
   private TabState hiddenTabState;
   private ButtonWidget snackTabButton;
   private ButtonWidget baitTabButton;
   private String hoveredResultAction;
   private boolean calculating;
   /**
    * The K screen opened last. A calculation still running when the player reopens K belongs to the old screen, and
    * its result must not overwrite the remembered state the new one restored.
    */
   private static SnackCalculatorScreen live;
   private boolean restoredRememberedState;
   private int giveAmount = 1;
   private static final int ROW_HEIGHT = 24;
   private static final int GROUP_GAP = 8;
   /** Seasoning clear button and slots, a usable biome button, current biome and structure. */
   private static final int INPUTS_ROW_MIN_WIDTH = 24 + 3 * 22 - 2 + GROUP_GAP + 80 + 48;
   /** Width of the form arrows at the right end of the Pokémon chip. */
   private static final int FORM_ARROWS_WIDTH = 22;
   private static final int CHIP_ICON_SIZE = 16;
   private ButtonWidget choosePokemonButton;
   private boolean pokemonSpritesCycle;
   private int uiLeft;
   private int uiTop;
   private int uiWidth;
   private int windowX;
   private int windowY;
   private int windowWidth;
   private int windowHeight;
   private int biomeX;
   private int biomeWidth;

   public SnackCalculatorScreen() {
      this(null);
   }

   public SnackCalculatorScreen(Screen parent) {
      super(Text.literal("PokeSnack Calculator"));
      this.parent = parent;
      this.pokemonSpritesCycle = MenuStateStore.cyclePokemonSprites();
      BiomeReplacementPolicy.refreshForCurrentConnection();
      this.restoreRememberedState();
      live = this;
   }

   /** Whether this screen's finished calculation may still show its result and save state; see {@link #live}. */
   private boolean isLive() {
      return live == this;
   }

   /** The exception a calculation threw, without the CompletableFuture wrapper around it. */
   static Throwable calculationError(Throwable error) {
      Throwable cause = error;
      while ((cause instanceof java.util.concurrent.CompletionException || cause instanceof java.util.concurrent.ExecutionException) && cause.getCause() != null) {
         cause = cause.getCause();
      }

      return cause;
   }

   @Override
   protected int minLayoutWidth() {
      return 2 * WINDOW_MARGIN + this.minWindowWidth();
   }

   @Override
   protected int minLayoutHeight() {
      return 260;
   }

   /** The narrowest window whose rows still fit: the Pokémon column plus the inputs row, inside the padding. */
   private int minWindowWidth() {
      return 2 * WINDOW_PADDING + this.leftColumnMinWidth() + GROUP_GAP + INPUTS_ROW_MIN_WIDTH;
   }

   private int calculateButtonMinWidth() {
      return Math.max(112, Math.max(this.textRenderer.getWidth(SNACK_CALCULATE_LABEL), this.textRenderer.getWidth(BAIT_CALCULATE_LABEL)) + 14);
   }

   /** Calculate plus its four 20-wide toggles; the Pokémon chip above it gets the same width. */
   private int leftColumnMinWidth() {
      return this.calculateButtonMinWidth() + 4 * 24;
   }

   @Override
   protected void initLayout() {
      // A centered window: as wide as the rows need, growing up to GuiPanels.WINDOW_MAX_WIDTH, with the tabs on its top edge.
      this.windowWidth = Math.max(this.minWindowWidth(), GuiPanels.maxWindowWidth(this.width));
      this.windowHeight = GuiPanels.windowHeight(this.height);
      this.windowX = (this.width - this.windowWidth) / 2;
      this.windowY = GuiPanels.windowY(this.height, this.windowHeight);
      this.uiLeft = this.windowX + WINDOW_PADDING;
      this.uiWidth = this.windowWidth - 2 * WINDOW_PADDING;
      this.uiTop = this.windowY + WINDOW_PADDING;
      int right = this.uiLeft + this.uiWidth;
      boolean fromTomTerminal = TomStorageBridge.isTomTerminalScreen(this.parent);
      int spare = Math.max(0, this.uiWidth - GROUP_GAP - this.leftColumnMinWidth() - INPUTS_ROW_MIN_WIDTH);
      int leftWidth = this.leftColumnMinWidth() + Math.min(spare / 3, 80);
      int columnX = this.uiLeft + leftWidth + GROUP_GAP;
      if (this.outputLines.isEmpty()) {
         this.statusLine = PerformanceWarmup.species().size() + " Pokémon detected";
         this.outputLines = List.of(this.tabHint());
      }

      // Tabs on the window's top edge, from its left corner.
      int tabWidth = Math.max(this.textRenderer.getWidth(SNACK_TAB_LABEL), this.textRenderer.getWidth(BAIT_TAB_LABEL)) + 20;
      int tabsX = this.windowX + 4;
      this.snackTabButton = this.addDrawableChild(this.tabButton(SNACK_TAB_LABEL, false, tabsX, tabWidth));
      this.baitTabButton = this.addDrawableChild(this.tabButton(BAIT_TAB_LABEL, true, tabsX + tabWidth + 2, tabWidth));

      // Row 1: Pokémon chip (form arrows inside it), seasoning slots, biome.
      int rowY = this.uiTop;
      this.deselectPokemonButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("×"), item -> this.deselectPokemon()).dimensions(this.uiLeft, rowY, 20, 20).build()
      );
      this.deselectPokemonButton.active = this.selectedPokemon != null;
      this.choosePokemonButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.openPokemonPicker()).dimensions(this.uiLeft + 24, rowY, leftWidth - 24, 20).build()
      );
      this.clearInputsButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("×"), item -> this.clearInputs()).dimensions(columnX, rowY, 20, 20).build()
      );
      this.seasoningButtons.clear();
      for (int i = 0; i < 3; i++) {
         int slot = i;
         ButtonWidget button = ButtonWidget.builder(Text.empty(), item -> this.openSeasoningPicker(slot))
            .dimensions(columnX + 24 + i * 22, rowY, 20, 20)
            .build();
         this.seasoningButtons.add(button);
         this.addDrawableChild(button);
      }

      this.biomeX = columnX + 24 + 3 * 22 - 2 + GROUP_GAP;
      this.biomeWidth = Math.max(60, right - 48 - this.biomeX);
      this.biomeButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal(this.biomeButtonText()), item -> this.openBiomePicker()).dimensions(this.biomeX, rowY, this.biomeWidth, 20).build()
      );
      this.currentBiomeButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.useCurrentBiome()).dimensions(this.biomeX + this.biomeWidth + 4, rowY, 20, 20).build()
      );
      this.structureButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.openStructurePicker()).dimensions(this.biomeX + this.biomeWidth + 28, rowY, 20, 20).build()
      );

      // Row 2: calculate and its toggles, simulate, then the give group on the right.
      int actionY = rowY + ROW_HEIGHT;
      int calculateWidth = leftWidth - 4 * 24;
      this.calculateButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal(this.calculateLabel()), item -> this.calculateForTab())
            .dimensions(this.uiLeft, actionY, calculateWidth, 20)
            .build()
      );
      this.calculateButton.active = !this.calculating;
      int ownedX = this.uiLeft + calculateWidth + 4;
      this.ownedOnlyButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleOnlyOwnedIngredients()).dimensions(ownedX, actionY, 20, 20).build()
      );
      this.habitatButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.togglePracticalHabitats()).dimensions(ownedX + 24, actionY, 20, 20).build()
      );
      this.exclusionsButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.openIngredientExclusions()).dimensions(ownedX + 48, actionY, 20, 20).build()
      );
      this.shinyChanceButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleMaximizeShinyChance()).dimensions(ownedX + 72, actionY, 20, 20).build()
      );
      int simulateWidth = this.textRenderer.getWidth("Simulate") + 14;
      this.simulateButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Simulate"), item -> this.simulateForTab()).dimensions(columnX, actionY, simulateWidth, 20).build()
      );
      int simulateHereX = columnX + simulateWidth + 4;
      int simulateHereWidth = this.textRenderer.getWidth("Here") + 14;
      this.simulateHereButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Here"), item -> this.simulateHere()).dimensions(simulateHereX, actionY, simulateHereWidth, 20).build()
      );

      // Give group: preview slot, Give, copy, and in a Tom's Storage terminal Pull and Full. Wraps to a third row when narrow.
      int giveWidth = this.textRenderer.getWidth("Give ×64") + 12;
      int pullWidth = this.textRenderer.getWidth("Pull") + 12;
      int fullWidth = this.textRenderer.getWidth("Full") + 12;
      int groupWidth = 23 + giveWidth + 3 + 20 + (fromTomTerminal ? 3 + pullWidth + 3 + fullWidth : 0);
      int groupX = right - groupWidth;
      int giveY = groupX >= simulateHereX + simulateHereWidth + GROUP_GAP ? actionY : actionY + ROW_HEIGHT;
      this.snackPreviewX = groupX;
      this.snackPreviewY = giveY;
      int x = groupX + 23;
      this.giveSnackButton = this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Give"), item -> this.giveSelectedSnack()).dimensions(x, giveY, giveWidth, 20).build()
      );
      x += giveWidth + 3;
      this.copyItemButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.copySelectedSnackItem()).dimensions(x, giveY, 20, 20).build()
      );
      x += 23;
      if (fromTomTerminal) {
         this.pullIngredientsButton = this.addDrawableChild(
            ButtonWidget.builder(Text.literal("Pull"), item -> TomStorageBridge.beginPull(this)).dimensions(x, giveY, pullWidth, 20).build()
         );
         x += pullWidth + 3;
         this.pullFullRecipeButton = this.addDrawableChild(
            ButtonWidget.builder(Text.literal("Full"), item -> this.togglePullFullRecipeAmount()).dimensions(x, giveY, fullWidth, 20).build()
         );
      } else {
         this.pullIngredientsButton = null;
         this.pullFullRecipeButton = null;
      }

      int bottomBarY = this.windowY + this.windowHeight - WINDOW_PADDING - 20;
      int resultsY = giveY + 20 + 6;
      this.results.setBounds(this.uiLeft, resultsY, this.uiWidth, Math.max(40, bottomBarY - 6 - resultsY));
      this.rememberButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleRememberState()).dimensions(this.uiLeft, bottomBarY, 20, 20).build()
      );
      this.cycleSpritesButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.toggleSpriteCycling()).dimensions(this.uiLeft + 24, bottomBarY, 20, 20).build()
      );
      this.reloadButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), item -> this.reloadData()).dimensions(this.uiLeft + 48, bottomBarY, 20, 20).build()
      );
      this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Done"), item -> this.close()).dimensions(this.uiLeft + this.uiWidth - 50, bottomBarY, 50, 20).build()
      );
      if (this.availableBiomes.isEmpty()) {
         this.refreshAvailableBiomes();
      }

      if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
         this.selectedBiomeId = null;
         if (this.hasComputedResults()) {
            this.statusLine = "Saved biome isn't in this world";
            this.outputLines = List.of("Calculate again to find a location here.");
            this.results.scrollToTop();
         }
      }

      DataIndex index = DataIndex.get();
      StructureSelectorPolicy.logAudit(index);
      if (this.statusLine.isBlank() && !this.restoredRememberedState) {
         this.statusLine = index.browserSpecies().size() + " wild Pokémon detected";
         this.outputLines = List.of(this.tabHint());
      }

      this.refreshButtonLabels();
   }

   private void openPokemonPicker() {
      PokemonModelIcons.Look selectedSprite = this.selectedPokemon == null ? null : this.selectedPokemonSprite();
      MinecraftClient.getInstance()
         .setScreen(
            this.baitTab
               ? new PokemonPickerScreen(this, this.selectedPokemon, selectedSprite, this::selectMainPokemon, fishableFilter(DataIndex.get()))
               : new PokemonPickerScreen(this, this.selectedPokemon, selectedSprite, this::selectMainPokemon)
         );
   }

   /** Keeps only Pokémon with at least one fishing route, for the Poké Bait tab's picker. */
   private static Predicate<SpeciesInfo> fishableFilter(DataIndex index) {
      Set<String> fishable = index.spawns()
         .stream()
         .filter(SpawnEntry::isFishingRoute)
         .map(index::speciesOf)
         .filter(Objects::nonNull)
         .map(SpeciesInfo::key)
         .collect(Collectors.toSet());
      return species -> fishable.contains(species.key());
   }

   private PokemonModelIcons.Look selectedPokemonSprite() {
      return this.selectedSpawnForm != null
         ? PokemonModelIcons.shiny(
            PokemonModelIcons.lookForSpawnForm(this.selectedPokemon, this.selectedSpawnForm, this.selectedFormLabel()), MenuStateStore.maximizeShinyChance()
         )
         : PokemonModelIcons.shiny(PokemonModelIcons.lookFor(this.selectedPokemon, this.pokemonSpritesCycle), MenuStateStore.maximizeShinyChance());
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
         this.resultBaitMode = BaitMode.NONE;
         this.refreshAvailableBiomes();
         this.statusLine = PerformanceWarmup.species().size() + " Pokémon detected";
         this.outputLines = List.of(this.tabHint());
         this.refreshButtonLabels();
         this.saveRememberedState();
      }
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
                     + RouteText.chanceModifierOutput(entry, true)
                     + " lowerChance="
                     + RouteText.chanceModifierOutput(entry, false)
               );
               return this.routeOutputLine(entry);
            }
         }
      }

      return "ROUTE|" + ResultLines.trim(summary, 180) + "|||";
   }

   private String routeOutputLine(SpawnEntry entry) {
      return RouteText.routeOutputLine(entry, false);
   }

   private String fishingConditionsOutputLine(SpawnEntry entry) {
      return RouteText.routeOutputLine(entry, true);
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

   private void selectPokemon(SpeciesInfo species) {
      this.selectedPokemon = species;
      this.selectedSpawnForm = null;
      this.resultBaitMode = BaitMode.NONE;
      this.refreshAvailableBiomes();
      if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
         this.selectedBiomeId = null;
      }

      this.statusLine = species.displayName() + " • " + this.availableBiomes.size() + " biomes";
      this.outputLines = List.of("Press Calculate best PokéSnack.");
      this.results.scrollToTop();
      this.refreshButtonLabels();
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
      this.results.scrollToTop();
      this.refreshButtonLabels();
   }

   private void refreshAvailableBiomes() {
      this.ensureSelectedForm();
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world == null) {
         this.availableBiomes = List.of();
      } else {
         if (this.selectedPokemon != null
            && this.selectedSpawnForm != null
            && !this.formChoices.of(this.selectedPokemon).stream().anyMatch(option -> FormChoices.formKeysMatch(option.key(), this.selectedSpawnForm))) {
            this.selectedSpawnForm = null;
         }

         BiomeLookup biomeLookup = BiomeLookup.of(client.world.getRegistryManager().get(RegistryKeys.BIOME));
         this.availableBiomes = this.baitTab
            ? BestBaitOptimizer.fishingBiomes(biomeLookup, DataIndex.get(), this.selectedPokemon, this.selectedSpawnFilter())
            : this.selectedPokemon == null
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
               this.statusLine = this.selectedPokemon.displayName() + (this.baitTab ? " can't be fished in this biome." : " can't spawn from a snack in this biome.");
            } else {
               this.selectedBiomeId = biomeId;
               this.statusLine = "Using current biome: " + BiomeCatalog.friendlyName(biomeId);
               this.showTargetRequirements();
               this.results.scrollToTop();
               this.refreshButtonLabels();
            }
         }
      } else {
         this.statusLine = "Join a world first.";
      }
   }

   private void openSeasoningPicker(int slot) {
      MinecraftClient.getInstance().setScreen(new SeasoningSelectionScreen(this, this.selected[slot], List.of(this.selected), item -> {
         this.selected[slot] = item;
         this.refreshButtonLabels();
         this.saveRememberedState();
      }));
   }

   private void clearInputs() {
      Arrays.fill(this.selected, Seasoning.NONE);
      this.selectedBiomeId = null;
      this.statusLine = "Cleared seasonings and biome.";
      this.refreshButtonLabels();
      this.saveRememberedState();
   }

   /** The screen the calculator was opened from, such as a Tom's Storage terminal; null when opened in the world. */
   Screen parentScreen() {
      return this.parent;
   }

   int giveAmount() {
      return this.giveAmount;
   }

   List<Seasoning> selectedSeasonings() {
      return List.of(this.selected);
   }

   void setStatusLine(String statusLine) {
      this.statusLine = statusLine;
   }

   private List<Seasoning> currentSeasoningSignature() {
      return List.copyOf(Arrays.asList((Seasoning[])this.selected.clone()));
   }

   private boolean hasComputedResults() {
      return this.outputLines
         .stream()
         .anyMatch(item -> item != null && (item.startsWith("STATS|") || item.startsWith("SPAWN|")));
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
         this.results.scrollToTop();
      }
   }

   /**
    * Runs a clicked result row: {@code FISH} opens the Poké Bait tab and finds the best bait; anything else is
    * {@code rank␟biomeId␟recipe␟mode} from an alternative row, which loads that recipe (and biome).
    */
   private void applyAlternativeAction(String action) {
      if ("FISH".equals(action)) {
         this.switchTab(true);
         this.calculateBestBait();
         return;
      }

      if (action != null && !action.isBlank()) {
         String[] parts = action.split(ResultsView.ACTION_SEPARATOR, -1);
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
               String mode = parts.length > 3 ? parts[3] : "";
               if (!mode.isBlank()) {
                  this.resultBaitMode = "RAW".equals(mode) ? BaitMode.RAW : BaitMode.COOKED;
               }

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

   /** What Give and Copy hand out: the snack, or after a fishing result, the Poké Bait or raw item it recommends. */
   private PokeSnackGiver.Product giveProduct() {
      long ingredients = Arrays.stream(this.selected).filter(item -> item != null && item != Seasoning.NONE).count();
      if (!this.baitTab) {
         return PokeSnackGiver.Product.SNACK;
      }

      return this.resultBaitMode == BaitMode.RAW && ingredients == 1L ? PokeSnackGiver.Product.RAW : PokeSnackGiver.Product.BAIT;
   }

   /** Gives the chosen amount, or a full stack on shift-click. */
   private void giveSelectedSnack() {
      int amount = Screen.hasShiftDown() ? 64 : this.giveAmount;
      PokeSnackGiver.GiveResult result = PokeSnackGiver.giveSelected(MinecraftClient.getInstance(), this.selected, amount, this.giveProduct());
      this.statusLine = result.message();
      this.saveRememberedState();
      this.refreshGiveControls();
   }

   private void copySelectedSnackItem() {
      PokeSnackGiver.GiveResult result = PokeSnackGiver.copySelectedItemArgument(MinecraftClient.getInstance(), this.selected, this.giveProduct());
      this.statusLine = result.message();
      this.saveRememberedState();
   }

   /** Scroll over Give: one at a time, or with Shift through 1, 16, 32, 48, 64. */
   private void scrollGiveAmount(boolean up) {
      int amount = this.giveAmount;
      if (Screen.hasShiftDown()) {
         amount = up ? (amount / 16 + 1) * 16 : (amount - 1) / 16 * 16;
      } else {
         amount += up ? 1 : -1;
      }

      this.giveAmount = Math.max(1, Math.min(64, amount));
      this.refreshGiveControls();
      this.saveRememberedState();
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
      this.resultBaitMode = BaitMode.NONE;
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
            boolean shinyMode = MenuStateStore.maximizeShinyChance();
            String biomeName = BiomeCatalog.friendlyName(this.selectedBiomeId);
            List<String> tooltip = new ArrayList<>();
            if (this.selectedPokemon != null) {
               double chance = simulation.chanceOf(this.selectedPokemon.key());
               double perHour = ResultLines.snackPerHour(seasonings, chance);
               tooltip.addAll(ResultLines.rateTooltip(perHour, Seasoning.shinyChance(seasonings), shinyMode));
               tooltip.add(BIOME_MODEL_ASSUMPTIONS);
               lines.add(this.targetCard(this.selectedTargetDisplayName() + " · " + biomeName, CalcFormat.shortRate(perHour), tooltip, shinyMode));
               lines.add(ResultLines.snackStats(seasonings, CalcFormat.percent(chance) + " per try", shinyMode));
            } else {
               tooltip.add(BIOME_MODEL_ASSUMPTIONS);
               lines.add(ResultLines.card(null, biomeName, "", tooltip));
               lines.add(ResultLines.snackStats(seasonings, null, shinyMode));
            }

            if (profile != null) {
               lines.add(this.routeOutputLine(profile.targetEntry));
            }

            lines.add("HEADER|Likely spawns");
            for (int i = 0; i < Math.min(20, simulation.results().size()); i++) {
               SpawnCalculator.SpeciesChance chance = simulation.results().get(i);
               lines.add(String.format(Locale.ROOT, "SPAWN|%d|%.2f%%|%s|%s", i + 1, chance.chance() * 100.0, chance.displayName(), chance.speciesKey()));
            }

            if (simulation.results().isEmpty()) {
               lines.add("NOTE|Nothing can spawn here.");
            }

            if (simulation.emptyAttemptChance() > 0.0) {
               lines.add(String.format(Locale.ROOT, "SPAWN|-|%.2f%%|Nothing", simulation.emptyAttemptChance() * 100.0));
            }

            this.outputLines = List.copyOf(lines);
            this.statusLine = "";
            this.rememberCurrentResultIngredients();
            this.results.scrollToTop();
         }
      }
   }

   private static final String SNACK_TAB_LABEL = "PokéSnack";
   private static final String BAIT_TAB_LABEL = "Poké Bait";
   private static final String SNACK_CALCULATE_LABEL = "Calculate best PokéSnack";
   private static final String BAIT_CALCULATE_LABEL = "Calculate best Poké Bait";

   private String calculateLabel() {
      return this.calculating ? "Calculating..." : this.baitTab ? BAIT_CALCULATE_LABEL : SNACK_CALCULATE_LABEL;
   }

   private String tabHint() {
      return this.baitTab
         ? "Pick a Pokémon and press Calculate best Poké Bait, or pick seasonings and a biome and press Simulate bait."
         : "Pick a Pokémon and press Calculate best PokéSnack, or pick seasonings and a biome and press Simulate snack.";
   }

   private void calculateForTab() {
      if (this.baitTab) {
         this.calculateBestBait();
      } else {
         this.calculateBestPokeSnack();
      }
   }

   private void simulateForTab() {
      if (this.baitTab) {
         this.simulateBait();
      } else {
         this.simulate();
      }
   }

   /**
    * Shows the other tab. Each tab keeps its own results, ingredient slots and biome; the Pokémon is shared, so a
    * tab's results are dropped when the Pokémon changed while it was hidden.
    */
   private void switchTab(boolean bait) {
      if (this.baitTab == bait || this.calculating) {
         return;
      }

      TabState current = new TabState(
         this.selectedPokemon == null ? null : this.selectedPokemon.key(),
         this.outputLines,
         this.statusLine,
         this.selected.clone(),
         this.resultSeasoningSignature,
         this.selectedBiomeId,
         this.results.scrollOffset(),
         this.resultBaitMode
      );
      TabState restored = this.hiddenTabState;
      this.hiddenTabState = current;
      this.baitTab = bait;
      MenuStateStore.setBaitTab(bait);
      String pokemonKey = this.selectedPokemon == null ? null : this.selectedPokemon.key();
      if (restored != null && Objects.equals(restored.pokemonKey(), pokemonKey)) {
         this.outputLines = restored.outputLines();
         this.statusLine = restored.statusLine();
         System.arraycopy(restored.selected(), 0, this.selected, 0, this.selected.length);
         this.resultSeasoningSignature = restored.resultSeasoningSignature();
         this.selectedBiomeId = restored.biomeId();
         this.results.setScrollOffset(restored.scrollOffset());
         this.resultBaitMode = restored.baitMode();
      } else {
         Arrays.fill(this.selected, Seasoning.NONE);
         this.resultSeasoningSignature = List.of();
         this.outputLines = List.of(this.tabHint());
         this.statusLine = bait ? "Poké Bait: what to put on your Poké Rod" : "PokéSnack: what to place for wild spawns";
         this.results.scrollToTop();
         this.resultBaitMode = BaitMode.NONE;
      }

      this.refreshAvailableBiomes();
      if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
         this.selectedBiomeId = null;
      }

      this.refreshButtonLabels();
      this.saveRememberedState();
   }

   private void calculateBestBait() {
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
      String spawnFilter = this.selectedSpawnFilter();
      DataIndex index = DataIndex.get();
      List<SpawnEntry> fishingRoutes = index.spawnsForSpecies(pokemonKey, spawnFilter).stream().filter(SpawnEntry::isFishingRoute).toList();
      if (fishingRoutes.isEmpty()) {
         this.statusLine = targetName + " can't be caught by fishing.";
         this.outputLines = List.of("NOTE|Use the PokéSnack tab for this Pokémon.");
         this.results.scrollToTop();
         return;
      }

      this.resultBaitMode = BaitMode.NONE;
      BiomeLookup biomeLookup = BiomeLookup.of(client.world.getRegistryManager().get(RegistryKeys.BIOME));
      this.calculateBait(targetName, pokemonKey, spawnFilter, fishingRoutes, index, biomeLookup, this.currentOptions(), HeldRodReader.read(client));
   }

   /** Likely bites for the slotted ingredients as Poké Bait (or an empty hook) in the selected biome. */
   private void simulateBait() {
      this.resultBaitMode = BaitMode.NONE;
      if (this.calculating) {
         return;
      }

      Optional<BiomeMatcher> biome = this.resolveBiome();
      if (biome.isEmpty()) {
         return;
      }

      BaitRecipe.RodSetup heldRod = HeldRodReader.read(MinecraftClient.getInstance());
      String targetName = this.selectedPokemon == null ? null : this.selectedTargetDisplayName();
      BestBaitOptimizer.Simulation simulation = new BestBaitOptimizer(DataIndex.get()).simulate(
         biome.get(), this.selectedPokemon == null ? null : this.selectedPokemon.key(), this.selectedSpawnFilter(), heldRod, Arrays.asList(this.selected.clone())
      );
      this.results.scrollToTop();
      if (simulation == null) {
         this.statusLine = "No fishing route";
         this.outputLines = List.of("NOTE|" + targetName + " can't be fished in " + BiomeCatalog.friendlyName(this.selectedBiomeId) + ".");
         this.refreshButtonLabels();
         return;
      }

      BaitRecipe recipe = simulation.recipe();
      boolean shinyMode = MenuStateStore.maximizeShinyChance();
      String biomeName = BiomeCatalog.friendlyName(this.selectedBiomeId);
      List<String> lines = new ArrayList<>();
      List<String> tooltip = new ArrayList<>();
      if (targetName != null) {
         double perHour = recipe.catchesPerHour(simulation.targetChance(), false);
         tooltip.addAll(ResultLines.rateTooltip(perHour, recipe.shinyChance(), shinyMode));
         tooltip.add(BAIT_MODEL_ASSUMPTIONS);
         lines.add(this.targetCard(targetName + " · " + biomeName, CalcFormat.shortRate(perHour), tooltip, shinyMode));
      } else {
         tooltip.add(BAIT_MODEL_ASSUMPTIONS);
         lines.add(ResultLines.card(null, biomeName, "", tooltip));
      }

      lines.add(ResultLines.baitStats(recipe, simulation.rod(), heldRod, targetName == null ? null : simulation.targetChance(), shinyMode));
      if (simulation.route() != null) {
         lines.add(this.fishingConditionsOutputLine(simulation.route()));
      }

      lines.add("HEADER|Likely bites");
      for (int i = 0; i < Math.min(20, simulation.species().size()); i++) {
         BestBaitOptimizer.SpeciesOdds odds = simulation.species().get(i);
         lines.add(String.format(Locale.ROOT, "SPAWN|%d|%.2f%%|%s|%s", i + 1, odds.chance() * 100.0, odds.displayName(), odds.speciesKey()));
      }

      if (simulation.species().isEmpty()) {
         lines.add("NOTE|Nothing can be fished here with this rod and bait.");
      }

      this.outputLines = List.copyOf(lines);
      this.statusLine = "";
      this.rememberCurrentResultIngredients();
      this.refreshButtonLabels();
      this.saveRememberedState();
   }

   /** One tab's results and inputs while the other tab is shown. */
   private record TabState(
      String pokemonKey,
      List<String> outputLines,
      String statusLine,
      Seasoning[] selected,
      List<Seasoning> resultSeasoningSignature,
      String biomeId,
      int scrollOffset,
      BaitMode baitMode
   ) {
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
      BaitRecipe.RodSetup heldRod = HeldRodReader.read(client);
      this.resultBaitMode = BaitMode.NONE;
      if (!routes.isEmpty() && fishingRoutes.size() == routes.size()) {
         this.switchTab(true);
         this.calculateBait(targetName, pokemonKey, spawnFilter, fishingRoutes, index, biomeLookup, options, heldRod);
         this.statusLine = targetName + " is only caught by fishing. Finding the best bait...";
         return;
      }

      boolean alsoFishing = !fishingRoutes.isEmpty();
      this.calculating = true;
      this.statusLine = "Finding the best " + (options.shinyMode() ? "shiny " : "") + "snack for " + targetName + "...";
      this.outputLines = List.of("NOTE|Checking every biome and recipe.");
      this.results.scrollToTop();
      this.refreshButtonLabels();
      CompletableFuture.supplyAsync(() -> {
         BestPokeSnackOptimizer.OptimizationResult biomeResult = new BestPokeSnackOptimizer(index).optimizeAllBiomes(biomeLookup, pokemonKey, spawnFilter, 10, options);
         StructureEstimateOptimizer.Result structureEstimate = null;
         if (biomeResult.combinations().isEmpty() || biomeResult.combinations().get(0).chance() <= 0.0) {
            structureEstimate = new StructureEstimateOptimizer(index).optimize(biomeLookup, pokemonKey, spawnFilter, options);
         }

         return new SnackCalculatorScreen.BestCalculation(biomeResult, structureEstimate);
      }, OPTIMIZER_EXECUTOR).whenComplete((calculation, error) -> MinecraftClient.getInstance().execute(() -> {
         if (!this.isLive()) {
            return;
         }

         this.calculating = false;
         if (error != null) {
            Throwable cause = calculationError(error);
            SessionDiagnostics.error("snack-optimizer", cause);
            this.statusLine = "Calculation failed: " + cause.getClass().getSimpleName();
            this.outputLines = List.of(cause.getMessage() == null ? "Unknown calculation error." : cause.getMessage());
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

         if (alsoFishing) {
            lines.add("GAP|");
            lines.add("LINK|" + BestBaitOptimizer.DEFAULT_ROD_ID + "|Can also be fished: find the best bait|FISH");
         }

         if (options.onlyItems() != null && options.onlyItems().isEmpty()) {
            lines.add("NOTE|\"Only ingredients I own\" is on, but you don't have any.");
         }

         this.outputLines = List.copyOf(lines);
         this.results.scrollToTop();
         this.refreshButtonLabels();
         this.saveRememberedState();
      }));
   }

   /** Finds the best Poké Bait for the target's fishing routes and loads it into the ingredient slots and biome. */
   private void calculateBait(
      String targetName,
      String pokemonKey,
      String spawnFilter,
      List<SpawnEntry> fishingRoutes,
      DataIndex index,
      BiomeLookup biomeLookup,
      RecipeCandidates.Options options,
      BaitRecipe.RodSetup heldRod
   ) {
      // The worker checks structures with what the client thread read last; read the current world now.
      StructureSelectorPolicy.refresh();
      this.calculating = true;
      this.statusLine = "Finding the best " + (options.shinyMode() ? "shiny " : "") + "bait for " + targetName + "...";
      this.outputLines = List.of("NOTE|Checking every biome and bait.");
      this.results.scrollToTop();
      this.refreshButtonLabels();
      CompletableFuture.supplyAsync(
         () -> new BestBaitOptimizer(index).optimize(biomeLookup, pokemonKey, spawnFilter, heldRod, BAIT_RESULT_LIMIT, options), OPTIMIZER_EXECUTOR
      ).whenComplete((result, error) -> MinecraftClient.getInstance().execute(() -> {
         if (!this.isLive()) {
            return;
         }

         this.calculating = false;
         if (error != null || result == null || result.biomes().isEmpty()) {
            if (error != null) {
               SessionDiagnostics.event("bait-optimizer-error", "pokemon=" + pokemonKey + " error=" + calculationError(error));
            }

            this.showFishingOnlyRoutes(targetName, pokemonKey, fishingRoutes);
            return;
         }

         BestBaitOptimizer.BiomeResult best = result.biomes().get(0);
         this.applyRecipe(best.recipe().seasonings());
         this.selectedBiomeId = best.biomeId();
         this.rememberCurrentResultIngredients();
         this.resultBaitMode = best.recipe().cooked() ? BaitMode.COOKED : BaitMode.RAW;
         List<String> lines = new ArrayList<>(this.baitResultLines(result, targetName, heldRod, options));
         if (options.onlyItems() != null && options.onlyItems().isEmpty()) {
            lines.add("NOTE|\"Only ingredients I own\" is on, but you don't have any.");
         }

         this.outputLines = List.copyOf(lines);
         this.statusLine = "";
         this.results.scrollToTop();
         this.refreshButtonLabels();
         this.saveRememberedState();
      }));
   }

   /** Result lines for the best bait: where to fish, what to put on the rod, which rod, the odds and the other spots. */
   private List<String> baitResultLines(
      BestBaitOptimizer.Result result, String targetName, BaitRecipe.RodSetup heldRod, RecipeCandidates.Options options
   ) {
      List<String> lines = new ArrayList<>();
      BestBaitOptimizer.BiomeResult best = result.biomes().get(0);
      BaitRecipe recipe = best.recipe();
      double perHour = recipe.catchesPerHour(best.chancePerBite(), false);
      List<String> tooltip = new ArrayList<>(ResultLines.rateTooltip(perHour, recipe.shinyChance(), options.shinyMode()));
      if (best.rawAlternative() != null && best.rawAlternativePerHour() >= best.catchesPerHour() * 0.8) {
         tooltip.add(String.format(
            Locale.ROOT, "%s gets %.0f%% of that without cooking.", ResultLines.baitText(best.rawAlternative()), best.rawAlternativePerHour() / best.catchesPerHour() * 100.0
         ));
      }

      tooltip.add(BAIT_MODEL_ASSUMPTIONS);
      lines.add(this.targetCard(targetName + " · " + BiomeCatalog.friendlyName(best.biomeId()), CalcFormat.shortRate(perHour), tooltip, options.shinyMode()));
      lines.add(ResultLines.baitStats(recipe, best.rod(), heldRod, best.chancePerBite(), options.shinyMode()));
      lines.add(this.fishingConditionsOutputLine(best.route()));
      if (result.biomes().size() > 1) {
         lines.add("GAP|");
      }

      for (int i = 1; i < result.biomes().size(); i++) {
         BestBaitOptimizer.BiomeResult other = result.biomes().get(i);
         BaitRecipe otherRecipe = other.recipe();
         String need = ResultLines.rodNeed(other.rod(), heldRod);
         lines.add(ResultLines.altLine(
            i + 1,
            CalcFormat.shortRate(otherRecipe.catchesPerHour(other.chancePerBite(), false)),
            BiomeCatalog.friendlyName(other.biomeId()),
            CalcFormat.percent(other.chancePerBite()) + " per bite",
            other.biomeId(),
            otherRecipe.seasonings(),
            otherRecipe.cooked() ? "COOKED" : "RAW",
            List.of(ResultLines.baitText(otherRecipe), ResultLines.rodText(other.rod()) + (need == null ? "" : " (" + need + ")"))
         ));
      }

      SessionDiagnostics.event(
         "bait-result",
         String.format(
            Locale.ROOT,
            "biome=%s bait=%s cooked=%s tier=%d chance=%.4f%% perHour=%.3f rod=%s held=%s route=%s",
            best.biomeId(),
            ResultLines.recipeIds(recipe.seasonings()),
            recipe.cooked(),
            recipe.bucketTier(),
            best.chancePerBite() * 100.0,
            best.catchesPerHour(),
            best.rod().cacheKey(),
            heldRod.cacheKey(),
            best.route().id
         )
      );
      return lines;
   }

   private void showBiomeResult(
      List<String> lines, BestPokeSnackOptimizer.OptimizationResult result, String targetName, String pokemonKey, RecipeCandidates.Options options
   ) {
      BestPokeSnackOptimizer.GlobalCombinationResult best = result.combinations().get(0);
      this.selectedBiomeId = best.biomeId();
      this.applyRecipe(best.seasonings());

      this.rememberCurrentResultIngredients();
      double perHour = ResultLines.snackPerHour(best.seasonings(), best.chance());
      List<String> tooltip = new ArrayList<>(ResultLines.rateTooltip(perHour, Seasoning.shinyChance(best.seasonings()), options.shinyMode()));
      tooltip.add("Best of " + result.biomeCount() + " biomes checked.");
      long ingredientCount = best.seasonings().stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).count();
      if (ingredientCount == 1L || ingredientCount == 2L) {
         tooltip.add("More seasonings wouldn't help.");
      }

      if (this.selectedSpawnForm != null && this.selectedSpawnFilter() == null) {
         tooltip.add("This form spawns like the base species.");
      }

      tooltip.add(BIOME_MODEL_ASSUMPTIONS);
      lines.add(this.targetCard(targetName + " · " + BiomeCatalog.friendlyName(best.biomeId()), CalcFormat.shortRate(perHour), tooltip, options.shinyMode()));
      lines.add(ResultLines.snackStats(best.seasonings(), CalcFormat.percent(best.chance()) + " per try", options.shinyMode()));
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
               ResultLines.recipeIds(combination.seasonings()),
               combination.habitatRank(),
               options.cacheKey()
            )
         );
      }

      lines.add(this.routeOutputLineForSummary(best.routeSummary(), best.habitatRank()));
      if (result.combinations().size() > 1) {
         lines.add("GAP|");
         for (int i = 1; i < result.combinations().size(); i++) {
            BestPokeSnackOptimizer.GlobalCombinationResult combination = result.combinations().get(i);
            lines.add(ResultLines.altLine(
               i + 1,
               CalcFormat.shortRate(combination.spawnsPerHour()),
               BiomeCatalog.friendlyName(combination.biomeId()),
               CalcFormat.percent(combination.chance()) + " per try",
               combination.biomeId(),
               combination.seasonings(),
               "",
               List.of(ResultLines.comboText(combination.seasonings()))
            ));
         }
      }

      this.statusLine = "";
   }

   private void showStructureResult(
      List<String> lines, StructureEstimateOptimizer.Result estimate, String targetName, String pokemonKey, RecipeCandidates.Options options
   ) {
      String replacedIngredients = ResultLines.recipeIds(Arrays.asList(this.selected));
      Arrays.fill(this.selected, Seasoning.NONE);
      this.selectedBiomeId = null;
      this.resultSeasoningSignature = List.of();
      boolean estimated = estimate != null && estimate.available();
      List<SpawnEntry> structureRoutes = this.selectedStructureFallbackRoutes(estimated);
      if (structureRoutes.isEmpty()) {
         lines.add(this.targetCard(targetName, "", List.of(), options.shinyMode()));
         lines.add("NOTE|No snack can spawn this Pokémon in this world.");
         this.statusLine = "";
         SessionDiagnostics.event("optimizer-no-result", "pokemon=" + pokemonKey + " recipe=not-calculated clearedIngredients=" + replacedIngredients + " " + options.cacheKey());
         return;
      }

      SpawnEntry route = structureRoutes.get(0);
      List<Seasoning> recipe = estimated ? estimate.recipe() : StructureSnackAdvisor.recommend(this.selectedPokemon, structureRoutes, options);
      this.applyRecipe(recipe);
      this.rememberCurrentResultIngredients();
      double typical = estimated ? estimate.typicalChance() : 0.0;
      double perHour = ResultLines.snackPerHour(recipe, typical);
      List<String> tooltip = new ArrayList<>(ResultLines.rateTooltip(perHour, Seasoning.shinyChance(recipe), options.shinyMode()));
      tooltip.add("Place this snack inside the structure.");
      tooltip.add(estimated ? ResultLines.structureEstimateText(estimate) + " • " + estimate.biomeCount() + " biomes checked" : "The chance depends on the biome and where you place the snack.");
      lines.add(this.targetCard(targetName + " · " + RouteText.structureDestination(structureRoutes), estimated ? CalcFormat.shortRate(perHour) : "", tooltip, options.shinyMode()));
      lines.add(ResultLines.snackStats(recipe, estimated ? "~" + CalcFormat.percent(typical) + " inside" : "chance varies", options.shinyMode()));
      lines.add(this.routeOutputLine(route));
      this.statusLine = "";
      SessionDiagnostics.event(
         "structure-only-route",
         "pokemon=" + pokemonKey
            + " route=" + route.id
            + " structures=" + structureRoutes.stream().flatMap(entry -> entry.conditions.stream()).mapToInt(condition -> condition.structures.size()).sum()
            + " recipe=" + ResultLines.recipeIds(recipe)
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
      this.resultBaitMode = BaitMode.NONE;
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
         this.results.scrollToTop();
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
         if (!this.isLive()) {
            return;
         }

         this.calculating = false;
         if (error != null) {
            Throwable cause = calculationError(error);
            SessionDiagnostics.error("local-simulation", cause);
            this.statusLine = "Simulation failed: " + cause.getClass().getSimpleName();
            this.outputLines = List.of(cause.getMessage() == null ? "Unknown simulation error." : cause.getMessage());
         } else {
            this.outputLines = List.copyOf(localResultLines(calculation, anchor, targetName, targetEntries, seasonings, shinyMode, nearbyPokemon, config));
            this.statusLine = "";
            this.rememberCurrentResultIngredients();
         }

         this.results.scrollToTop();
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
      int total = modelled.positions().size();
      String where = !anchor.virtualSnack() ? "looked-at snack" : anchor.fromCrosshair() ? "looked-at block" : "your feet";
      List<String> info = new ArrayList<>();
      info.add(String.format(Locale.ROOT, "Snack at %d, %d, %d (%s)", anchor.pos().getX(), anchor.pos().getY(), anchor.pos().getZ(), where));
      String biomes = modelled.biomeCounts()
         .entrySet()
         .stream()
         .map(entry -> String.format(Locale.ROOT, "%s %.0f%%", BiomeCatalog.friendlyName(entry.getKey()), 100.0 * entry.getValue() / Math.max(1, total)))
         .collect(Collectors.joining(", "));
      if (total > 0) {
         info.add("Biomes in range: " + biomes);
      }

      String spots = snapshot.positionCounts().entrySet().stream().map(entry -> entry.getValue() + " " + entry.getKey().id()).collect(Collectors.joining(", "));
      info.add("Spawn spots: " + (spots.isEmpty() ? "none" : spots));
      if (!StructureChoices.NONE.equals(this.localStructure)) {
         info.add("Inside: " + StructureChoices.label(this.localStructure));
      }

      info.add(LOCAL_MODEL_NOTES);
      List<String> warnings = new ArrayList<>();
      List<String> warningTooltip = new ArrayList<>();
      if (snapshot.blockedByEntities() > 0) {
         warnings.add("⚠ " + snapshot.blockedByEntities() + " spots blocked");
         warningTooltip.add(blockerText(snapshot, config));
      }

      int spawnCap = (int)Math.ceil(9 * Math.max(1.0, config.pokemonPerChunk()));
      if (nearbyPokemon >= spawnCap) {
         warnings.add("⚠ " + nearbyPokemon + " Pokémon nearby");
         warningTooltip.add("Snacks stop at " + spawnCap + " Pokémon within ~24 blocks, counting your sent-out ones.");
      }

      if (!warningTooltip.isEmpty()) {
         warningTooltip.add(SKY_PLATFORM_TIP.trim());
      }

      String place = total == 0 ? "Here" : "Here · " + biomes.replaceAll(" 100%$", "");
      lines.add("HERE|" + place + " · " + snapshot.positions().size() + " spots · " + current.bySpecies().size() + " species|"
         + String.join("\n", info) + "|" + String.join("  ", warnings) + "|" + String.join("\n", warningTooltip));
      if (targetName != null) {
         double chance = current.chanceOf(targetEntries);
         double perHour = ResultLines.snackPerHour(seasonings, chance);
         List<String> tooltip = new ArrayList<>(ResultLines.rateTooltip(perHour, Seasoning.shinyChance(seasonings), shinyMode));
         if (ifClear) {
            tooltip.add("Once the mobs are gone.");
         }

         lines.add("GAP|");
         lines.add(this.targetCard(targetName + " · here", CalcFormat.shortRate(perHour), tooltip, shinyMode));
         lines.add(ResultLines.snackStats(seasonings, CalcFormat.percent(chance) + " per try", shinyMode));
      }

      lines.add(ifClear ? "HEADER|Likely spawns once the mobs are gone" : "HEADER|Likely spawns");
      List<LocalSpawnModel.SpeciesChance> chances = current.bySpecies();
      for (int i = 0; i < Math.min(20, chances.size()); i++) {
         LocalSpawnModel.SpeciesChance chance = chances.get(i);
         lines.add(String.format(Locale.ROOT, "SPAWN|%d|%.2f%%|%s|%s", i + 1, chance.chance() * 100.0, chance.displayName(), chance.speciesKey()));
      }

      if (current.emptyChance() > 0.0) {
         lines.add(String.format(Locale.ROOT, "SPAWN|-|%.2f%%|Nothing", current.emptyChance() * 100.0));
      }

      if (chances.size() > 20) {
         lines.add("NOTE|+" + (chances.size() - 20) + " less likely species");
      }

      if (chances.isEmpty()) {
         lines.add("NOTE|Nothing can spawn from a snack here" + (ifClear ? ", even with the mobs gone." : " right now."));
      }

      if (targetName != null) {
         if (calculation.best().isEmpty()) {
            lines.add("NOTE|" + targetName + " can't spawn from a snack here" + (ifClear ? ", even with the mobs gone." : " right now."));
         } else {
            lines.add(ifClear ? "HEADER|Best snacks here once the mobs are gone" : "HEADER|Best snacks here");
            for (int i = 0; i < calculation.best().size(); i++) {
               LocalSpawnModel.RankedRecipe ranked = calculation.best().get(i);
               lines.add(ResultLines.altLine(
                  i + 1,
                  CalcFormat.shortRate(ranked.perHour()),
                  "",
                  CalcFormat.percent(ranked.chance()) + " per try",
                  "",
                  ranked.seasonings(),
                  "",
                  List.of(ResultLines.comboText(ranked.seasonings()), String.format(Locale.ROOT, "Nothing spawns on %.0f%% of attempts.", ranked.outcome().emptyChance() * 100.0))
               ));
            }
         }
      }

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
   private static final int BAIT_RESULT_LIMIT = 5;
   private static final String BAIT_MODEL_ASSUMPTIONS =
      "Assumes open water in this biome, the route's conditions met, and fast reeling. Rain and covered water change bite speed.";

   /** What the Give button hands out. */
   private enum BaitMode {
      NONE,
      COOKED,
      RAW;
   }

   private static final String BIOME_MODEL_ASSUMPTIONS =
      "Assumes the snack is fully in this biome, outside structures, with no water nearby for land routes and no special blocks.";

   /** A card for the selected Pokémon, drawn in the form it was calculated for, and shiny when shiny priority was on. */
   private String targetCard(String title, String rate, List<String> tooltip, boolean shiny) {
      boolean hasForm = this.selectedPokemon != null && this.selectedSpawnForm != null;
      return ResultLines.card(this.selectedPokemon, title, rate, tooltip)
         + "|" + (hasForm ? this.selectedSpawnForm : "")
         + "|" + (hasForm ? this.selectedFormLabel() : "")
         + "|" + (shiny ? "shiny" : "");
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

      itemIds.addAll(TomStorageBridge.storedItemIds(this.parent));
      return itemIds;
   }

   private void showFishingOnlyRoutes(String targetName, String pokemonKey, List<SpawnEntry> entries) {
      String replacedIngredients = Arrays.stream(this.selected).filter(item -> item != null && item != Seasoning.NONE).map(Seasoning::name).collect(Collectors.joining(","));
      Arrays.fill(this.selected, Seasoning.NONE);
      this.resultSeasoningSignature = List.of();
      ArrayList lines = new ArrayList();
      lines.add(this.targetCard(targetName + " · fishing", "", List.of(), MenuStateStore.maximizeShinyChance()));
      lines.add("NOTE|No bait or biome could be worked out for these routes. Seasonings cleared.");

      for (int i = 0; i < entries.size(); i++) {
         SpawnEntry entry = (SpawnEntry)entries.get(i);
         lines.add("FISHROUTE|" + (i + 1));
         lines.add(FishingRoutePresentation.useOutputLine(entry));
         lines.add(this.fishingConditionsOutputLine(entry));
      }

      this.outputLines = List.copyOf(lines);
      this.statusLine = "Fishing route found";
      this.results.scrollToTop();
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
         BestBaitOptimizer.clearCache();
         PokemonModelIcons.invalidate();
         PerformanceWarmup.resetSpriteWarmup();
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
      }
   }

   private void refreshButtonLabels() {
      this.invalidateResultsForInputChange();
      if (this.deselectPokemonButton != null) {
         this.deselectPokemonButton.active = this.selectedPokemon != null;
      }

      if (this.biomeButton != null) {
         // The Bait tab has no structure button, so the biome button takes its place.
         int width = this.baitTab ? this.biomeWidth + 24 : this.biomeWidth;
         this.biomeButton.setWidth(width);
         this.biomeButton.setMessage(Text.literal(this.trimToPixelWidth(this.biomeButtonText(), width - 8)));
         this.currentBiomeButton.setX(this.biomeX + width + 4);
      }

      this.refreshCurrentBiomeButtonState();
      if (this.calculateButton != null) {
         this.calculateButton.setMessage(Text.literal(this.calculateLabel()));
         this.calculateButton.active = !this.calculating;
      }

      if (this.snackTabButton != null) {
         this.snackTabButton.active = !this.calculating;
         this.baitTabButton.active = !this.calculating;
      }

      if (this.simulateHereButton != null) {
         this.simulateHereButton.active = !this.calculating;
         this.simulateHereButton.visible = !this.baitTab;
      }

      if (this.habitatButton != null) {
         this.habitatButton.visible = !this.baitTab;
      }

      if (this.structureButton != null) {
         this.structureButton.visible = !this.baitTab;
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

      this.refreshSnackPreview();
      this.refreshGiveControls();
   }

   private void refreshSnackPreview() {
      List<Object> signature = new ArrayList<>(Arrays.asList((Object[])this.selected.clone()));
      signature.add(this.giveProduct());
      if (!signature.equals(this.snackPreviewSignature)) {
         try {
            this.snackPreviewStack = PokeSnackGiver.previewStack(this.selected.clone(), this.giveProduct());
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
      return TomStorageBridge.pullFullRecipeAmount();
   }

   private void togglePullFullRecipeAmount() {
      TomStorageBridge.setPullFullRecipeAmount(!TomStorageBridge.pullFullRecipeAmount());
      this.refreshButtonLabels();
   }

   private void refreshGiveControls() {
      MinecraftClient client = MinecraftClient.getInstance();
      if (this.giveSnackButton != null) {
         this.giveSnackButton.setMessage(Text.literal("Give ×" + this.giveAmount));
         this.giveSnackButton.active = PokeSnackGiver.canGive(client);
      }

      if (this.copyItemButton != null) {
         this.copyItemButton.active = client != null;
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
         BestBaitOptimizer.clearCache();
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
         BestBaitOptimizer.clearCache();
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
         this.results.scrollToTop();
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

      MinecraftClient.getInstance().setScreen(SeasoningSelectionScreen.forExclusions(this, List.of(this.selected), MenuStateStore.excludedIngredients(), excluded -> {
         MenuStateStore.setExcludedIngredients(excluded);
         BestPokeSnackOptimizer.clearCache();
         BestBaitOptimizer.clearCache();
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
         BestBaitOptimizer.clearCache();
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
         this.results.scrollToTop();
      }
   }

   private static final Set<String> LEGACY_RESULT_TAGS = Set.of(
      "TARGET", "BIOME", "CHANCE", "STRUCTURECHANCE", "RECIPE", "CATCH", "FISHAT", "BAIT", "ROD", "FISHCHANCE", "FISHALT", "RATE", "ASSUME", "BITE", "SHINY", "FORMNOTE"
   );

   private static boolean isLegacyResultLine(String line) {
      int bar = line == null ? -1 : line.indexOf('|');
      return bar > 0 && LEGACY_RESULT_TAGS.contains(line.substring(0, bar));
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

            // Results saved before the icon layout use tags this screen no longer draws: calculate them again.
            if (snapshot.outputLines != null && snapshot.outputLines.stream().anyMatch(SnackCalculatorScreen::isLegacyResultLine)) {
               snapshot.outputLines = null;
               snapshot.statusLine = "";
            }

            boolean hasLocationResults = snapshot.outputLines != null
               && snapshot.outputLines.stream().anyMatch(item -> item != null && (item.startsWith("CARD|") || item.startsWith("ALT|")));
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

   private String selectedSpawnFilter() {
      return FormChoices.spawnFilter(this.selectedPokemon, this.selectedSpawnForm);
   }

   private String selectedFormLabel() {
      return this.formChoices.label(this.selectedPokemon, this.selectedSpawnForm);
   }

   private String selectedTargetDisplayName() {
      boolean hasForm = this.selectedSpawnForm != null && !this.selectedSpawnForm.isBlank();
      return FormChoices.targetDisplayName(this.selectedPokemon, hasForm ? this.selectedFormLabel() : null);
   }

   private int selectedFormIndex(List<FormSelectionScreen$FormOption> forms) {
      return FormChoices.indexOf(forms, this.selectedSpawnForm);
   }


   private boolean hasOtherForms() {
      return this.selectedPokemon != null && this.formChoices.of(this.selectedPokemon).size() > 1;
   }


   /** Keeps {@link #selectedSpawnForm} one of the selected Pokémon's forms: the base form, else the first one. */
   private void ensureSelectedForm() {
      List<FormSelectionScreen$FormOption> forms = this.formChoices.of(this.selectedPokemon);
      if (forms.isEmpty()) {
         this.selectedSpawnForm = null;
      } else if (this.selectedFormIndex(forms) < 0) {
         this.selectedSpawnForm = forms.stream()
            .map(FormSelectionScreen$FormOption::key)
            .filter("__base__"::equalsIgnoreCase)
            .findFirst()
            .orElse(forms.get(0).key());
      }
   }

   /** Steps to the previous or next form with the chip's ‹ › arrows or the scroll wheel. */
   private void cycleForm(int step) {
      List<FormSelectionScreen$FormOption> forms = this.formChoices.of(this.selectedPokemon);
      if (forms.size() <= 1) {
         return;
      }

      int index = Math.floorMod(Math.max(0, this.selectedFormIndex(forms)) + step, forms.size());
      this.selectedSpawnForm = forms.get(index).key();
      this.refreshAvailableBiomes();
      if (this.selectedBiomeId != null && !this.availableBiomes.contains(this.selectedBiomeId)) {
         this.selectedBiomeId = null;
      }

      this.statusLine = this.selectedTargetDisplayName();
      this.outputLines = List.of("This form has its own spawn routes.");
      this.results.scrollToTop();
      this.refreshButtonLabels();
      this.saveRememberedState();
   }

   /** -1 or 1 when the mouse is over the chip's ‹ or › form arrow, else 0. */
   private int formArrowAt(double mouseX, double mouseY) {
      ButtonWidget chip = this.choosePokemonButton;
      if (!isInsideButton(chip, mouseX, mouseY) || !this.hasOtherForms()) {
         return 0;
      }

      int arrowsX = chip.getX() + chip.getWidth() - FORM_ARROWS_WIDTH;
      if (mouseX < arrowsX) {
         return 0;
      }

      return mouseX < arrowsX + FORM_ARROWS_WIDTH / 2 ? -1 : 1;
   }

   /**
    * A Snack/Bait tab on the window's top edge, cut from the same panel art. The open tab joins the window (its bottom
    * border is painted over); the other sits behind it, a little lower and darker.
    */
   private ButtonWidget tabButton(String label, boolean bait, int x, int width) {
      return new ButtonWidget(x, this.windowY - TAB_HEIGHT, width, TAB_HEIGHT, Text.literal(label), item -> this.switchTab(bait), Supplier::get) {
         @Override
         protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            SnackCalculatorScreen screen = SnackCalculatorScreen.this;
            boolean open = screen.baitTab == bait;
            int x = this.getX();
            int top = this.getY() + (open ? 0 : 2);
            int joinY = screen.windowY;
            // Draw a taller panel and clip it at the window, so the tab has no bottom border of its own.
            screen.enableLayoutScissor(context, x, top, x + this.getWidth(), open ? joinY + 3 : joinY);
            if (!open) {
               context.setShaderColor(0.82F, 0.82F, 0.82F, 1.0F);
            }

            drawPanel(context, x, top, this.getWidth(), joinY - top + 8);
            context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            context.disableScissor();
            if (open) {
               context.fill(x + 3, joinY, x + this.getWidth() - 3, joinY + 3, PANEL_COLOR);
            }

            int color = open || this.active && this.isHovered() ? PANEL_TEXT_COLOR : 0x5A5A5A;
            int textX = x + (this.getWidth() - screen.textRenderer.getWidth(this.getMessage())) / 2;
            context.drawText(screen.textRenderer, this.getMessage(), textX, top + 5, color, false);
         }
      };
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

   @Override
   protected boolean onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (verticalAmount != 0.0 && isInsideButton(this.giveSnackButton, mouseX, mouseY)) {
         this.scrollGiveAmount(verticalAmount > 0.0);
         return true;
      } else if (verticalAmount != 0.0 && isInsideButton(this.choosePokemonButton, mouseX, mouseY) && this.hasOtherForms()) {
         this.cycleForm(verticalAmount < 0.0 ? 1 : -1);
         return true;
      } else if (this.results.mouseScrolled(mouseX, mouseY, verticalAmount)) {
         return true;
      } else {
         return super.onMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
      }
   }

   @Override
   protected boolean onMouseClicked(double mouseX, double mouseY, int button) {
      int formStep = button == 0 ? this.formArrowAt(mouseX, mouseY) : 0;
      if (formStep != 0) {
         this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
         this.cycleForm(formStep);
         return true;
      }

      if (button == 0 && this.hoveredResultAction != null) {
         this.applyAlternativeAction(this.hoveredResultAction);
         return true;
      }

      if (button == 1) {
         if (isInsideButton(this.choosePokemonButton, mouseX, mouseY)) {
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

         for (int i = 0; i < this.seasoningButtons.size(); i++) {
            if (isInsideButton(this.seasoningButtons.get(i), mouseX, mouseY)) {
               this.selected[i] = Seasoning.NONE;
               this.refreshButtonLabels();
               this.saveRememberedState();
               return true;
            }
         }

         if (this.structureButton != null && this.structureButton.visible && isInsideButton(this.structureButton, mouseX, mouseY)) {
            this.localStructure = StructureChoices.NONE;
            this.statusLine = "Inside: " + StructureChoices.label(this.localStructure);
            this.refreshButtonLabels();
            return true;
         }
      }

      if (button == 0 && this.results.startScrollbarDrag(mouseX, mouseY)) {
         return true;
      }

      boolean handled = ButtonFocus.clearAfterClick(super.onMouseClicked(mouseX, mouseY, button), this, button);
      if (button == 0 && this.getFocused() instanceof ButtonWidget) {
         this.setFocused((Element)null);
      }

      return handled;
   }

   @Override
   protected boolean onMouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      if (button == 0 && this.results.dragScrollbar(mouseY)) {
         return true;
      } else {
         return super.onMouseDragged(mouseX, mouseY, button, deltaX, deltaY);
      }
   }

   @Override
   protected boolean onMouseReleased(double mouseX, double mouseY, int button) {
      if (button == 0 && this.results.stopScrollbarDrag()) {
         return true;
      } else {
         return super.onMouseReleased(mouseX, mouseY, button);
      }
   }

   /** The screen's usual blurred background, then the window panel and the results box, under the widgets. */
   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
      super.renderBackground(context, mouseX, mouseY, delta);
      drawPanel(context, this.windowX, this.windowY, this.windowWidth, this.windowHeight);
      this.results.renderBackground(context);
   }

   @Override
   protected void renderLayout(DrawContext context, int mouseX, int mouseY, float delta) {
      this.renderWidgets(context, mouseX, mouseY, delta);
      this.renderMainControlHighlights(context);
      this.renderPokemonChip(context, mouseX, mouseY);
      this.renderSeasoningIcons(context);
      boolean snackPreviewHovered = this.renderSnackPreview(context, mouseX, mouseY);
      ResultsView.Hover results = this.results.render(this, context, mouseX, mouseY);
      this.hoveredResultAction = results.action();

      ItemStack seasoningTooltip = this.hoveredSeasoningStack(mouseX, mouseY);
      if (snackPreviewHovered && !this.snackPreviewStack.isEmpty()) {
         context.drawItemTooltip(this.textRenderer, this.snackPreviewStack, mouseX, mouseY);
      } else if (!seasoningTooltip.isEmpty()) {
         context.drawItemTooltip(this.textRenderer, seasoningTooltip, mouseX, mouseY);
      } else if (!results.item().isEmpty()) {
         context.drawItemTooltip(this.textRenderer, results.item(), mouseX, mouseY);
      } else if (!results.blocks().isEmpty()) {
         BlockIcons.renderBlockGrid(context, results.blocks(), mouseX, mouseY, this.width, this.height);
      } else if (!results.text().isEmpty()) {
         this.renderTextTooltip(context, results.text(), mouseX, mouseY);
      } else {
         this.renderControlTooltip(context, mouseX, mouseY);
      }
   }

   /** Sprite and name of the selected Pokémon; with several forms, the form's name and ‹ › arrows to switch it. */
   private void renderPokemonChip(DrawContext context, int mouseX, int mouseY) {
      ButtonWidget chip = this.choosePokemonButton;
      if (chip == null) {
         return;
      }

      int textX = chip.getX() + 6;
      if (this.selectedPokemon != null) {
         int iconX = chip.getX() + 3;
         int iconY = chip.getY() + (chip.getHeight() - CHIP_ICON_SIZE) / 2;
         PokemonPickerScreen.drawPokemonIcon(context, this.selectedPokemon, this.selectedPokemonSprite(), iconX, iconY, CHIP_ICON_SIZE);
         textX = iconX + CHIP_ICON_SIZE + 4;
      }

      boolean forms = this.hasOtherForms();
      String label = this.selectedPokemon == null ? "Choose a Pokémon…" : forms ? this.selectedTargetDisplayName() : this.selectedPokemon.displayName();
      int color = this.selectedPokemon == null ? 0xA0A0A0 : 0xFFFF55;
      int textRight = chip.getX() + chip.getWidth() - (forms ? FORM_ARROWS_WIDTH + 2 : 4);
      context.drawTextWithShadow(this.textRenderer, Text.literal(this.trimToPixelWidth(label, textRight - textX)), textX, chip.getY() + 6, color);
      if (forms) {
         int hovered = this.formArrowAt(mouseX, mouseY);
         int arrowsX = chip.getX() + chip.getWidth() - FORM_ARROWS_WIDTH;
         context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("‹"), arrowsX + 5, chip.getY() + 6, hovered < 0 ? 0xFFFFFF : 0xA0A0A0);
         context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("›"), arrowsX + 16, chip.getY() + 6, hovered > 0 ? 0xFFFFFF : 0xA0A0A0);
      }
   }

   /** The seasoning in the slot under the mouse, for its item tooltip; empty for an empty slot. */
   private ItemStack hoveredSeasoningStack(int mouseX, int mouseY) {
      for (int i = 0; i < this.seasoningButtons.size(); i++) {
         if (isInsideButton(this.seasoningButtons.get(i), mouseX, mouseY)) {
            return this.seasoningStack(this.selected[i]);
         }
      }

      return ItemStack.EMPTY;
   }

   /** Draws text lines as a tooltip, wrapping long ones; lines after the first are gray, like vanilla item tooltips. */
   private void renderTextTooltip(DrawContext context, List<String> lines, int mouseX, int mouseY) {
      List<OrderedText> texts = new ArrayList<>();
      for (int i = 0; i < lines.size(); i++) {
         Text line = i == 0 ? Text.literal(lines.get(i)) : Text.literal(lines.get(i)).formatted(Formatting.GRAY);
         texts.addAll(this.textRenderer.wrapLines(line, TOOLTIP_WIDTH));
      }

      if (!texts.isEmpty()) {
         context.drawOrderedTooltip(this.textRenderer, texts, mouseX, mouseY);
      }
   }

   private static final int TOOLTIP_WIDTH = 240;

   private void renderMainControlHighlights(DrawContext context) {
      if (MenuStateStore.onlyOwnedIngredients()) {
         ButtonGlyphs.highlight(context, this.ownedOnlyButton, -43691);
      }

      if (MenuStateStore.practicalHabitats()) {
         ButtonGlyphs.highlight(context, this.habitatButton, -11141121);
      }

      if (MenuStateStore.rememberEnabled()) {
         ButtonGlyphs.highlight(context, this.rememberButton, -11141291);
      }

      if (this.pokemonSpritesCycle) {
         ButtonGlyphs.highlight(context, this.cycleSpritesButton, -11184641);
      }

      if (!MenuStateStore.excludedIngredients().isEmpty()) {
         ButtonGlyphs.highlight(context, this.exclusionsButton, -5635926);
      }

      if (MenuStateStore.maximizeShinyChance()) {
         ButtonGlyphs.highlight(context, this.shinyChanceButton, -1);
      }

      if (this.structureButton != null && this.structureButton.visible && !StructureChoices.NONE.equals(this.localStructure)) {
         ButtonGlyphs.highlight(context, this.structureButton, -1);
      }

      if (this.pullFullRecipeButton != null && this.pullFullRecipeAmount()) {
         ButtonGlyphs.highlight(context, this.pullFullRecipeButton, -11141291);
      }

      if (this.structureButton != null && this.structureButton.visible) {
         this.renderButtonItemIcon(context, this.structureButton, "minecraft:stone_bricks");
      }

      ButtonGlyphs.crosshair(context, this.currentBiomeButton);
      ButtonGlyphs.copy(context, this.copyItemButton);
      ButtonGlyphs.reload(context, this.reloadButton);
      this.renderCalculationOptionIcons(context);
   }

   private void renderCalculationOptionIcons(DrawContext context) {
      this.renderButtonItemIcon(context, this.ownedOnlyButton, "minecraft:chest");
      this.renderButtonItemIcon(context, this.habitatButton, "minecraft:compass");
      this.renderButtonItemIcon(context, this.rememberButton, "minecraft:book");
      ButtonGlyphs.cycle(context, this.cycleSpritesButton);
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
         ItemStack stack = BlockIcons.registeredItemStack(itemId);
         if (!stack.isEmpty()) {
            context.drawItem(stack, button.getX() + 2, button.getY() + 2);
         }
      }
   }

   private void renderControlTooltip(DrawContext context, int mouseX, int mouseY) {
      String title = null;
      String detail = null;
      String extra = null;
      String titleColor = "gray";
      int seasoningSlot = -1;
      for (int i = 0; i < this.seasoningButtons.size(); i++) {
         if (isInsideButton(this.seasoningButtons.get(i), mouseX, mouseY)) {
            seasoningSlot = i;
         }
      }

      if (this.formArrowAt(mouseX, mouseY) != 0) {
         List<FormSelectionScreen$FormOption> forms = this.formChoices.of(this.selectedPokemon);
         title = this.selectedFormLabel();
         detail = "Form " + (this.selectedFormIndex(forms) + 1) + " of " + forms.size() + ". Click ‹ › or scroll to switch.";
         titleColor = "yellow";
      } else if (isInsideButton(this.choosePokemonButton, mouseX, mouseY)) {
         title = this.selectedPokemon == null ? "Choose a Pokémon" : this.selectedTargetDisplayName();
         detail = this.selectedPokemon == null ? "Open the Pokémon list." : "Click to pick another. Right-click to clear.";
         extra = this.hasOtherForms() ? "Scroll to switch form." : null;
         titleColor = this.selectedPokemon == null ? "gray" : "yellow";
      } else if (seasoningSlot >= 0) {
         // A filled slot shows the seasoning's item tooltip instead (renderLayout).
         title = "Seasoning slot " + (seasoningSlot + 1);
         detail = "Click to choose. Right-click to clear.";
      } else if (isInsideButton(this.clearInputsButton, mouseX, mouseY)) {
         title = "Clear seasonings and biome";
      } else if (isInsideButton(this.biomeButton, mouseX, mouseY)) {
         title = this.biomeButtonText();
         detail = "Click to choose. Right-click to clear.";
         titleColor = this.selectedBiomeId == null ? "gray" : "white";
      } else if (isInsideButton(this.currentBiomeButton, mouseX, mouseY)) {
         title = "Use current biome";
         detail = this.currentBiomeButton.active
            ? "Pick the biome you're standing in."
            : this.selectedPokemon == null ? "Join a world first." : "The biome you're in doesn't work for this Pokémon.";
         titleColor = this.currentBiomeButton.active ? "white" : "gray";
      } else if (this.structureButton != null && this.structureButton.visible && isInsideButton(this.structureButton, mouseX, mouseY)) {
         title = "Inside: " + StructureChoices.label(this.localStructure);
         detail = "The structure Here simulates you in. Click to choose. Right-click to clear.";
         titleColor = StructureChoices.NONE.equals(this.localStructure) ? "gray" : "white";
      } else if (isInsideButton(this.simulateButton, mouseX, mouseY)) {
         title = this.baitTab ? "Simulate bait" : "Simulate snack";
         detail = this.baitTab ? "Show what this bait catches in the chosen biome." : "Show what this snack spawns in the chosen biome.";
         titleColor = "white";
      } else if (this.simulateHereButton != null && this.simulateHereButton.visible && isInsideButton(this.simulateHereButton, mouseX, mouseY)) {
         title = "Simulate here";
         detail = "Score this snack at the spot you're looking at, with the blocks around it.";
         titleColor = "white";
      } else if (isInsideButton(this.giveSnackButton, mouseX, mouseY)) {
         title = "Give ×" + this.giveAmount;
         detail = "Scroll to change the amount, with Shift in steps of 16.";
         extra = "Shift-click to give 64.";
         titleColor = "white";
      } else if (isInsideButton(this.pullIngredientsButton, mouseX, mouseY)) {
         title = "Pull ingredients";
         detail = "Pull the ingredients from this Tom's Storage network.";
         titleColor = "white";
      } else if (isInsideButton(this.pullFullRecipeButton, mouseX, mouseY)) {
         boolean full = this.pullFullRecipeAmount();
         title = "Pull full recipe: " + (full ? "on" : "off");
         detail = full ? "Pull a whole batch, even what you already carry." : "Pull only what your inventory is missing.";
         titleColor = full ? "green" : "gray";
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
         title = "Moving Pokémon: " + (this.pokemonSpritesCycle ? "on" : "off");
         detail = "Animate Pokémon models and let them switch between their forms.";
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

         if (extra != null) {
            lines.add(Text.literal(extra));
         }

         context.drawTooltip(this.textRenderer, lines, mouseX, mouseY);
      }
   }

   private boolean renderSnackPreview(DrawContext context, int mouseX, int mouseY) {
      int x = this.snackPreviewX;
      int y = this.snackPreviewY;
      drawInset(context, x + 1, y + 1, 18, 18, 0xFF8B8B8B);
      if (!this.snackPreviewStack.isEmpty()) {
         context.drawItem(this.snackPreviewStack, x + 2, y + 2);
      }

      return mouseX >= x && mouseX < x + 20 && mouseY >= y && mouseY < y + 20;
   }

   private void renderSeasoningIcons(DrawContext context) {
      for (int i = 0; i < this.seasoningButtons.size(); i++) {
         ButtonWidget slot = this.seasoningButtons.get(i);
         ItemStack stack = this.seasoningStack(this.selected[i]);
         if (!stack.isEmpty()) {
            context.drawItem(stack, slot.getX() + 2, slot.getY() + 2);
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

   private static boolean isInsideButton(ButtonWidget button, double x, double y) {
      return button != null && x >= button.getX() && x < button.getX() + button.getWidth() && y >= button.getY() && y < button.getY() + button.getHeight();
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      MinecraftClient client = MinecraftClient.getInstance();
      if (!PokeSnackCalcClient.matchesOpenCalculatorKey(keyCode, scanCode) && (client == null || !client.options.inventoryKey.matchesKey(keyCode, scanCode))) {
         return super.keyPressed(keyCode, scanCode, modifiers);
      }

      this.close();
      return true;
   }

   @Override
   public void close() {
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

}
