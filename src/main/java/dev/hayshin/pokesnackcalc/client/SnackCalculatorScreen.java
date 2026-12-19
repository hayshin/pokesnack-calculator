package dev.hayshin.pokesnackcalc.client;

import static dev.hayshin.pokesnackcalc.client.GuiPanels.DARK_INSET_COLOR;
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
import dev.hayshin.pokesnackcalc.calc.FishingMechanics;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.sound.SoundEvents;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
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
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;

public final class SnackCalculatorScreen extends FittedScreen {
   private static final String ALT_ACTION_SEPARATOR = "\u001f";
   static final ExecutorService OPTIMIZER_EXECUTOR = Executors.newSingleThreadExecutor(item -> {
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
   private static final int RESULT_LINE_HEIGHT = 12;
   private static final int SPAWN_TILE_WIDTH = 46;
   private static final int SPAWN_TILE_GAP = 2;
   /** Space for the trimmed sprite above the percentage. */
   private static final int SPAWN_TILE_ICON_WIDTH = SPAWN_TILE_WIDTH - 4;
   /** Result lines one row of spawn tiles covers: icon plus percentage, 46px tall. */
   private static final int SPAWN_TILE_LINES = 4;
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
   private SpeciesInfo formChoicesSpecies;
   private DataIndex formChoicesIndex;
   private List<FormSelectionScreen$FormOption> formChoices = List.of();
   private int resultsX;
   private int resultsY;
   private int resultsWidth;
   private int resultsHeight;
   private int resultsScrollOffset;
   private boolean draggingResultsScrollbar;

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
      this.resultsX = this.uiLeft;
      this.resultsY = giveY + 20 + 6;
      this.resultsWidth = this.uiWidth;
      this.resultsHeight = Math.max(40, bottomBarY - 6 - this.resultsY);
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
            this.resultsScrollOffset = 0;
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
      List<SnackCalculatorScreen.ResultVisualLine> lines = new ArrayList<>();
      this.addResultWrapped(lines, this.statusLine, 10551200, width);
      if (!this.statusLine.isBlank() && !this.outputLines.isEmpty()) {
         lines.add(blankLine());
      }

      // Rows under a result card start after its sprite, so they line up with the title.
      int indent = 0;
      List<SnackCalculatorScreen.SpawnTile> pendingTiles = new ArrayList<>();
      for (String line : this.outputLines) {
         if (line != null) {
            String[] parts = line.split("\\|", -1);
            String kind = parts.length > 1 ? parts[0] : "TEXT";
            if ("SPAWN".equals(kind)) {
               pendingTiles.add(this.spawnTile(parts));
               continue;
            }

            this.addSpawnTileRows(lines, pendingTiles, width);
            switch (kind) {
               case "CARD": {
                  SpeciesInfo species = part(parts, 1).isBlank() ? null : DataIndex.get().species().get(part(parts, 1));
                  List<RowPart> row = new ArrayList<>();
                  if (species != null) {
                     PokemonModelIcons.Look look = part(parts, 5).isBlank()
                        ? PokemonModelIcons.lookFor(species)
                        : PokemonModelIcons.lookForSpawnForm(species, part(parts, 5), part(parts, 6));
                     row.add(RowPart.sprite(species, PokemonModelIcons.shiny(look, "shiny".equals(part(parts, 7)))));
                  }

                  row.add(RowPart.text(part(parts, 2), TEXT_WHITE));
                  if (!part(parts, 3).isBlank()) {
                     row.add(RowPart.text("  " + part(parts, 3), TEXT_RATE));
                  }

                  indent = species == null ? 0 : CARD_INDENT;
                  addRow(lines, new ResultRow(row, 2, tooltipLines(part(parts, 4)), null));
                  break;
               }
               case "STATS": {
                  List<RowPart> row = new ArrayList<>();
                  row.add(RowPart.gap(indent));
                  List<RowPart> icons = itemParts(part(parts, 1));
                  row.addAll(icons);
                  if (!icons.isEmpty()) {
                     row.add(RowPart.gap(4));
                  }

                  row.add(RowPart.text(part(parts, 2), TEXT_GRAY).withTooltip(tooltipLines(part(parts, 3))));
                  if (!part(parts, 4).isBlank()) {
                     row.add(RowPart.gap(6));
                     row.add(RowPart.text(part(parts, 4), TEXT_WARN).withTooltip(tooltipLines(part(parts, 5))));
                  }

                  addRow(lines, new ResultRow(row, icons.isEmpty() ? 1 : 2, List.of(), null));
                  break;
               }
               case "ROUTE":
                  this.addRouteRow(lines, parts, indent);
                  break;
               case "ALT":
                  addRow(lines, altRow(parts));
                  break;
               case "LINK": {
                  List<RowPart> row = new ArrayList<>(itemParts(part(parts, 1)));
                  row.add(RowPart.gap(4));
                  row.add(RowPart.text(part(parts, 2), TEXT_WHITE));
                  row.add(RowPart.text(" ›", TEXT_GRAY));
                  addRow(lines, new ResultRow(row, 2, List.of(), part(parts, 3)));
                  break;
               }
               case "HERE": {
                  List<RowPart> row = new ArrayList<>();
                  row.add(RowPart.text(part(parts, 1), TEXT_WHITE).withTooltip(tooltipLines(part(parts, 2))));
                  if (!part(parts, 3).isBlank()) {
                     row.add(RowPart.gap(8));
                     row.add(RowPart.text(part(parts, 3), TEXT_WARN).withTooltip(tooltipLines(part(parts, 4))));
                  }

                  addRow(lines, new ResultRow(row, 1, List.of(), null));
                  break;
               }
               case "GAP":
                  lines.add(blankLine());
                  break;
               case "FISHROUTE":
                  lines.add(blankLine());
                  this.addResultWrapped(lines, "#" + part(parts, 1), 16777130, width);
                  break;
               case "FISHUSE":
                  String bait = part(parts, 1);
                  List<ItemStack> baitStacks = selectorsFromPart(part(parts, 2))
                     .stream()
                     .map(SnackCalculatorScreen::registeredItemStack)
                     .filter(item -> !item.isEmpty())
                     .toList();
                  this.addResultWrappedTooltipSpan(lines, "Use: Poké Bait + " + bait, 16755200, width, 1.1F, bait, baitStacks);
                  break;
               case "HEADER":
                  lines.add(blankLine());
                  this.addResultWrapped(lines, part(parts, 1) + ":", 16777215, width);
                  break;
               case "STALE":
                  this.addResultWrapped(lines, "⚠ " + part(parts, 1), 16755200, width);
                  break;
               case "NOTE":
                  this.addResultWrapped(lines, part(parts, 1), 13158600, width);
                  break;
               default:
                  this.addResultWrapped(lines, line, 15263976, width);
            }
         }
      }

      this.addSpawnTileRows(lines, pendingTiles, width);
      return lines;
   }

   private static final int TEXT_WHITE = 0xFFFFFF;
   private static final int TEXT_GRAY = 0xA0A0A0;
   private static final int TEXT_RATE = 0xFFFF55;
   private static final int TEXT_WARN = 0xFF5555;
   /** Sprite width plus its gap: where the rows under a card start. */
   private static final int CARD_INDENT = 24;
   /** Width of the "#2" column and of the three-ingredient column in alternative rows, so their text lines up. */
   private static final int ALT_RANK_WIDTH = 18;
   private static final int ALT_ITEMS_WIDTH = 3 * 17 + 4;

   private static SnackCalculatorScreen.ResultVisualLine blankLine() {
      return new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of());
   }

   /** One row plus blank lines for the rest of its height, like the spawn tiles. */
   private static void addRow(List<SnackCalculatorScreen.ResultVisualLine> lines, ResultRow row) {
      lines.add(SnackCalculatorScreen.ResultVisualLine.row(row));
      for (int i = 1; i < row.lines(); i++) {
         lines.add(blankLine());
      }
   }

   /** Tooltip lines stored in one tag field, separated by newlines. */
   private static List<String> tooltipLines(String field) {
      return field.isBlank() ? List.of() : List.of(field.split("\n"));
   }

   /** Item icons for comma-separated item ids; an empty id is a small gap. */
   private static List<RowPart> itemParts(String ids) {
      List<RowPart> parts = new ArrayList<>();
      if (ids.isBlank()) {
         return parts;
      }

      for (String id : ids.split(",", -1)) {
         ItemStack stack = id.isBlank() ? ItemStack.EMPTY : registeredItemStack(id.trim());
         parts.add(stack.isEmpty() ? RowPart.gap(4) : RowPart.item(stack));
      }

      return parts;
   }

   /**
    * {@code ALT|rank|rate|place|chance|biomeId|recipe|mode|tooltip}: "#2 [icons] Swamp  1 per 6.2 h · 0.31%". Clicking it
    * loads the recipe (and biome); {@code mode} is COOKED or RAW for bait, blank for a snack.
    */
   private static ResultRow altRow(String[] parts) {
      String rank = part(parts, 1);
      String recipe = part(parts, 6);
      String mode = part(parts, 7);
      List<RowPart> row = new ArrayList<>();
      row.add(RowPart.text("#" + rank, TEXT_GRAY).withWidth(ALT_RANK_WIDTH));
      List<RowPart> icons = new ArrayList<>();
      for (String name : recipe.isBlank() ? new String[0] : recipe.split(",")) {
         Seasoning seasoning = Seasoning.findOrNone(name);
         if (seasoning != Seasoning.NONE) {
            icons.add(RowPart.item(registeredItemStack(seasoning.itemId())));
         }
      }

      if (icons.isEmpty() && "RAW".equals(mode)) {
         icons.add(RowPart.item(registeredItemStack(BestBaitOptimizer.DEFAULT_ROD_ID)).withTooltip(List.of("Empty hook")));
      }

      row.addAll(icons);
      row.add(RowPart.gap(Math.max(4, ALT_ITEMS_WIDTH - icons.size() * 17)));
      String place = part(parts, 3);
      if (!place.isBlank()) {
         row.add(RowPart.text(place + "  ", TEXT_WHITE));
      }

      row.add(RowPart.text(part(parts, 2) + " · " + part(parts, 4), TEXT_GRAY));
      List<String> tooltip = new ArrayList<>();
      tooltip.add("Click to use.");
      tooltip.addAll(tooltipLines(part(parts, 8)));
      String action = String.join("\u001f", rank, part(parts, 5), recipe.isBlank() ? "none" : recipe, mode);
      return new ResultRow(row, 2, tooltip, action);
   }

   /**
    * {@code ROUTE|summary|baseBlocks|nearbyBlocks|fluids|better|lower} as one row: fluid icon, conditions, then the blocks
    * to stand on and be near as icons. The full wording is in the tooltip. Nothing to show means no row.
    */
   private void addRouteRow(List<SnackCalculatorScreen.ResultVisualLine> lines, String[] parts, int indent) {
      String summary = cleanLegacyRouteSummary(part(parts, 1)).replace(" • ", " · ");
      boolean noConditions = summary.isBlank() || "No extra conditions".equals(summary);
      List<String> baseBlocks = selectorsFromPart(part(parts, 2));
      List<String> nearbyBlocks = selectorsFromPart(part(parts, 3));
      List<String> fluids = selectorsFromPart(part(parts, 4));
      List<String> tooltip = new ArrayList<>();
      if (!noConditions) {
         tooltip.add(summary);
      }

      if (!fluids.isEmpty()) {
         tooltip.add("Fluid: " + friendlySelectorSummary(fluids));
      }

      if (!baseBlocks.isEmpty()) {
         tooltip.add("On: " + friendlySelectorSummary(baseBlocks));
      }

      if (!nearbyBlocks.isEmpty()) {
         tooltip.add("Near: " + friendlySelectorSummary(nearbyBlocks));
      }

      if (!part(parts, 5).isBlank()) {
         tooltip.add("Better chance: " + part(parts, 5) + " (not counted in the odds)");
      }

      if (!part(parts, 6).isBlank()) {
         tooltip.add("Lower chance: " + part(parts, 6));
      }

      if (tooltip.isEmpty()) {
         return;
      }

      List<RowPart> row = new ArrayList<>();
      row.add(RowPart.gap(indent));
      boolean icons = false;
      List<ItemStack> fluidStacks = this.fluidSourceTooltip(fluids);
      if (!fluidStacks.isEmpty()) {
         row.add(RowPart.item(fluidStacks.get(0)).withTooltip(List.of("Fluid: " + friendlySelectorSummary(fluids))));
         row.add(RowPart.gap(4));
         icons = true;
      }

      row.add(RowPart.text(noConditions ? "Conditions" : summary, TEXT_GRAY).withTooltip(tooltip));
      icons |= this.addBlockIcons(row, " · on ", this.selectorTooltip(baseBlocks, true));
      icons |= this.addBlockIcons(row, " · near ", this.selectorTooltip(nearbyBlocks, false));
      addRow(lines, new ResultRow(row, icons ? 2 : 1, List.of(), null));
   }

   /** Up to three block icons after a label; hovering any of them shows all the blocks. */
   private boolean addBlockIcons(List<RowPart> row, String label, List<ItemStack> stacks) {
      if (stacks.isEmpty()) {
         return false;
      }

      row.add(RowPart.text(label, TEXT_GRAY));
      for (ItemStack stack : stacks.subList(0, Math.min(3, stacks.size()))) {
         row.add(RowPart.item(stack).withBlocks(stacks));
      }

      if (stacks.size() > 3) {
         row.add(RowPart.text("+" + (stacks.size() - 3), TEXT_GRAY).withBlocks(stacks));
      }

      return true;
   }

   /** One {@code SPAWN|rank|percent|name|speciesKey} line as a tile; older saved results lack the key and fall back to the name. */
   private SnackCalculatorScreen.SpawnTile spawnTile(String[] parts) {
      String name = part(parts, 3);
      SpeciesInfo species = null;
      if (!"-".equals(part(parts, 1))) {
         DataIndex index = DataIndex.get();
         String key = part(parts, 4);
         species = key.isBlank() ? null : index.species().get(key);
         if (species == null) {
            species = index.findSpecies(key.isBlank() ? name : key);
         }
      }

      return new SnackCalculatorScreen.SpawnTile(part(parts, 1), part(parts, 2), name, species);
   }

   /** Lays the pending tiles out in rows; each row is one line holding the tiles plus blank lines for the rest of their height. */
   private void addSpawnTileRows(List<SnackCalculatorScreen.ResultVisualLine> lines, List<SnackCalculatorScreen.SpawnTile> tiles, int width) {
      if (tiles.isEmpty()) {
         return;
      }

      int columns = Math.max(1, (width + SPAWN_TILE_GAP) / (SPAWN_TILE_WIDTH + SPAWN_TILE_GAP));
      for (int start = 0; start < tiles.size(); start += columns) {
         lines.add(SnackCalculatorScreen.ResultVisualLine.tiles(List.copyOf(tiles.subList(start, Math.min(start + columns, tiles.size())))));
         for (int i = 1; i < SPAWN_TILE_LINES; i++) {
            lines.add(new SnackCalculatorScreen.ResultVisualLine("", 16777215, 1.0F, List.of()));
         }
      }

      tiles.clear();
   }

   /** Draws one row of spawn tiles at {@code y}; returns the hovered tile's tooltip, or an empty list. */
   private List<String> renderSpawnTiles(DrawContext context, List<SnackCalculatorScreen.SpawnTile> tiles, int x, int y, int mouseX, int mouseY) {
      List<String> tooltip = List.of();
      int tileHeight = SPAWN_TILE_LINES * RESULT_LINE_HEIGHT - 2;
      boolean mouseInResults = mouseY >= this.resultsY && mouseY < this.resultsY + this.resultsHeight;
      for (int i = 0; i < tiles.size(); i++) {
         SnackCalculatorScreen.SpawnTile tile = tiles.get(i);
         int tileX = x + i * (SPAWN_TILE_WIDTH + SPAWN_TILE_GAP);
         boolean hovered = mouseInResults && mouseX >= tileX && mouseX < tileX + SPAWN_TILE_WIDTH && mouseY >= y && mouseY < y + tileHeight;
         boolean target = tile.species() != null && this.selectedPokemon != null && tile.species().key().equals(this.selectedPokemon.key());
         context.fill(tileX, y, tileX + SPAWN_TILE_WIDTH, y + tileHeight, hovered ? -797477001 : -1067491489);
         int border = target ? -171 : -12566464;
         context.fill(tileX, y, tileX + SPAWN_TILE_WIDTH, y + 1, border);
         context.fill(tileX, y + tileHeight - 1, tileX + SPAWN_TILE_WIDTH, y + tileHeight, border);
         context.fill(tileX, y, tileX + 1, y + tileHeight, border);
         context.fill(tileX + SPAWN_TILE_WIDTH - 1, y, tileX + SPAWN_TILE_WIDTH, y + tileHeight, border);
         int iconX = tileX + 2;
         int iconY = y + 2;
         int iconHeight = tileHeight - 13;
         if (tile.species() != null) {
            PokemonPickerScreen.drawPokemonIcon(
               context, tile.species(), PokemonModelIcons.lookFor(tile.species()), iconX, iconY, SPAWN_TILE_ICON_WIDTH, iconHeight
            );
         } else {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("-".equals(tile.rank()) ? "∅" : "?"), tileX + SPAWN_TILE_WIDTH / 2, iconY + 14, 10526880);
         }

         PokemonPickerScreen.drawFittedCenteredText(
            context, this.textRenderer, tile.percent(), tileX + SPAWN_TILE_WIDTH / 2, y + tileHeight - 9, SPAWN_TILE_WIDTH - 2, target ? 16777045 : 15263976
         );
         if (hovered) {
            tooltip = "-".equals(tile.rank())
               ? List.of(tile.name(), tile.percent() + " of attempts spawn nothing")
               : List.of("#" + tile.rank() + " " + tile.name(), tile.percent() + " per attempt");
         }
      }

      return tooltip;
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
      this.resultsScrollOffset = 0;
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
      this.resultsScrollOffset = 0;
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
            && !this.allFormChoices(this.selectedPokemon).stream().anyMatch(option -> formKeysMatch(option.key(), this.selectedSpawnForm))) {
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
               this.resultsScrollOffset = 0;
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
         this.resultsScrollOffset = 0;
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
               double perHour = snackPerHour(seasonings, chance);
               tooltip.addAll(rateTooltip(perHour, Seasoning.shinyChance(seasonings), shinyMode));
               tooltip.add(BIOME_MODEL_ASSUMPTIONS);
               lines.add(this.targetCard(this.selectedTargetDisplayName() + " · " + biomeName, CalcFormat.shortRate(perHour), tooltip, shinyMode));
               lines.add(snackStats(seasonings, CalcFormat.percent(chance) + " per try", shinyMode));
            } else {
               tooltip.add(BIOME_MODEL_ASSUMPTIONS);
               lines.add(card(null, biomeName, "", tooltip));
               lines.add(snackStats(seasonings, null, shinyMode));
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
            this.resultsScrollOffset = 0;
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
         this.resultsScrollOffset,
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
         this.resultsScrollOffset = restored.scrollOffset();
         this.resultBaitMode = restored.baitMode();
      } else {
         Arrays.fill(this.selected, Seasoning.NONE);
         this.resultSeasoningSignature = List.of();
         this.outputLines = List.of(this.tabHint());
         this.statusLine = bait ? "Poké Bait: what to put on your Poké Rod" : "PokéSnack: what to place for wild spawns";
         this.resultsScrollOffset = 0;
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
         this.resultsScrollOffset = 0;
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
      this.resultsScrollOffset = 0;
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
         tooltip.addAll(rateTooltip(perHour, recipe.shinyChance(), shinyMode));
         tooltip.add(BAIT_MODEL_ASSUMPTIONS);
         lines.add(this.targetCard(targetName + " · " + biomeName, CalcFormat.shortRate(perHour), tooltip, shinyMode));
      } else {
         tooltip.add(BAIT_MODEL_ASSUMPTIONS);
         lines.add(card(null, biomeName, "", tooltip));
      }

      lines.add(baitStats(recipe, simulation.rod(), heldRod, targetName == null ? null : simulation.targetChance(), shinyMode));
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
         this.resultsScrollOffset = 0;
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
      this.resultsScrollOffset = 0;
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
         this.resultsScrollOffset = 0;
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
      List<String> tooltip = new ArrayList<>(rateTooltip(perHour, recipe.shinyChance(), options.shinyMode()));
      if (best.rawAlternative() != null && best.rawAlternativePerHour() >= best.catchesPerHour() * 0.8) {
         tooltip.add(String.format(
            Locale.ROOT, "%s gets %.0f%% of that without cooking.", baitText(best.rawAlternative()), best.rawAlternativePerHour() / best.catchesPerHour() * 100.0
         ));
      }

      tooltip.add(BAIT_MODEL_ASSUMPTIONS);
      lines.add(this.targetCard(targetName + " · " + BiomeCatalog.friendlyName(best.biomeId()), CalcFormat.shortRate(perHour), tooltip, options.shinyMode()));
      lines.add(baitStats(recipe, best.rod(), heldRod, best.chancePerBite(), options.shinyMode()));
      lines.add(this.fishingConditionsOutputLine(best.route()));
      if (result.biomes().size() > 1) {
         lines.add("GAP|");
      }

      for (int i = 1; i < result.biomes().size(); i++) {
         BestBaitOptimizer.BiomeResult other = result.biomes().get(i);
         BaitRecipe otherRecipe = other.recipe();
         String need = rodNeed(other.rod(), heldRod);
         lines.add(altLine(
            i + 1,
            CalcFormat.shortRate(otherRecipe.catchesPerHour(other.chancePerBite(), false)),
            BiomeCatalog.friendlyName(other.biomeId()),
            CalcFormat.percent(other.chancePerBite()) + " per bite",
            other.biomeId(),
            otherRecipe.seasonings(),
            otherRecipe.cooked() ? "COOKED" : "RAW",
            List.of(baitText(otherRecipe), rodText(other.rod()) + (need == null ? "" : " (" + need + ")"))
         ));
      }

      SessionDiagnostics.event(
         "bait-result",
         String.format(
            Locale.ROOT,
            "biome=%s bait=%s cooked=%s tier=%d chance=%.4f%% perHour=%.3f rod=%s held=%s route=%s",
            best.biomeId(),
            recipeIds(recipe.seasonings()),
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

   /**
    * The row under a bait card: the bait and rod as icons, then "1.71% per bite · every 7 s · ✦ 1/1639", and a red
    * warning when the held rod doesn't fit.
    *
    * @param chancePerBite null when there is no target
    */
   private static String baitStats(BaitRecipe recipe, BaitRecipe.RodSetup rod, BaitRecipe.RodSetup held, Double chancePerBite, boolean shinyMode) {
      List<String> items = new ArrayList<>();
      if (recipe.cooked()) {
         items.add(BestBaitOptimizer.POKE_BAIT_ID);
      }

      items.addAll(recipeItemIds(recipe.ingredients()));
      items.add("");
      items.add(rod.rodId() == null ? BestBaitOptimizer.DEFAULT_ROD_ID : rod.rodId());
      List<String> text = new ArrayList<>();
      List<String> tooltip = new ArrayList<>();
      tooltip.add(baitText(recipe) + " on " + rodText(rod));
      if (chancePerBite != null) {
         text.add(CalcFormat.percent(chancePerBite) + " per bite");
         tooltip.add(CalcFormat.percent(chancePerBite) + ": chance that one bite is this Pokémon. Includes the chance a bite is an item instead.");
      }

      double speedup = FishingMechanics.biteSpeedup(Seasoning.effectsOf(recipe.seasonings()), rod.lure());
      text.add("every " + CalcFormat.duration(recipe.secondsPerBite()));
      tooltip.add("One bite every " + CalcFormat.duration(recipe.secondsPerBite())
         + (speedup > 0.005 ? String.format(Locale.ROOT, " (%.0f%% faster).", speedup * 100.0) : "."));
      addShiny(text, tooltip, recipe.shinyChance(), Seasoning.shinyMultiplier(recipe.seasonings()), shinyMode, "catch");
      String need = rodNeed(rod, held);
      return stats(items, String.join(" · ", text), tooltip, need == null ? "" : "⚠ " + need, need == null ? List.of() : List.of("Use " + rodText(rod) + "."));
   }

   /** "Poké Bait (Oran + Razz)", "Oran Berry on the rod" or "Empty hook". */
   private static String baitText(BaitRecipe recipe) {
      if (recipe.cooked()) {
         return recipe.ingredients().isEmpty() ? "Plain Poké Bait" : "Poké Bait (" + comboText(recipe.seasonings()) + ")";
      }

      return recipe.ingredients().isEmpty() ? "Empty hook" : shortName(recipe.ingredients().get(0)) + " on the rod";
   }

   /** "Poké Rod with Luck of the Sea II, Lure I" or "Poké Rod with no enchantments". */
   private static String rodText(BaitRecipe.RodSetup rod) {
      String name = rod.rodId() == null || BestBaitOptimizer.DEFAULT_ROD_ID.equals(rod.rodId()) ? "Poké Rod" : FishingRoutePresentation.friendlyRodName(rod.rodId());
      List<String> enchantments = new ArrayList<>();
      if (rod.luckOfTheSea() > 0) {
         enchantments.add("Luck of the Sea " + CalcFormat.roman(rod.luckOfTheSea()));
      }

      if (rod.lure() > 0) {
         enchantments.add("Lure " + CalcFormat.roman(rod.lure()));
      }

      return name + " with " + (enchantments.isEmpty() ? "no enchantments" : String.join(", ", enchantments));
   }

   /** What the held rod lacks for this setup: "no rod in your hotbar", "needs this rod", "needs Lure II"; null when it fits. */
   private static String rodNeed(BaitRecipe.RodSetup rod, BaitRecipe.RodSetup held) {
      if (held.rodId() == null) {
         return "no rod in your hotbar";
      } else if (!SpawnEnvironmentProfile.sameRod(held.rodId(), rod.rodId())) {
         return "needs this rod";
      } else if (held.lure() != rod.lure()) {
         return "needs Lure " + CalcFormat.roman(rod.lure());
      }

      return null;
   }

   /** One {@code ALT} line; see {@link #altRow}. */
   private static String altLine(int rank, String rate, String place, String chance, String biomeId, List<Seasoning> recipe, String mode, List<String> tooltip) {
      return "ALT|" + rank + "|" + rate + "|" + place + "|" + chance + "|" + (biomeId == null ? "" : biomeId) + "|" + recipeIds(recipe) + "|" + mode + "|"
         + String.join("\n", tooltip);
   }

   private void showBiomeResult(
      List<String> lines, BestPokeSnackOptimizer.OptimizationResult result, String targetName, String pokemonKey, RecipeCandidates.Options options
   ) {
      BestPokeSnackOptimizer.GlobalCombinationResult best = result.combinations().get(0);
      this.selectedBiomeId = best.biomeId();
      this.applyRecipe(best.seasonings());

      this.rememberCurrentResultIngredients();
      double perHour = snackPerHour(best.seasonings(), best.chance());
      List<String> tooltip = new ArrayList<>(rateTooltip(perHour, Seasoning.shinyChance(best.seasonings()), options.shinyMode()));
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
      lines.add(snackStats(best.seasonings(), CalcFormat.percent(best.chance()) + " per try", options.shinyMode()));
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

      lines.add(this.routeOutputLineForSummary(best.routeSummary(), best.habitatRank()));
      if (result.combinations().size() > 1) {
         lines.add("GAP|");
         for (int i = 1; i < result.combinations().size(); i++) {
            BestPokeSnackOptimizer.GlobalCombinationResult combination = result.combinations().get(i);
            lines.add(altLine(
               i + 1,
               CalcFormat.shortRate(combination.spawnsPerHour()),
               BiomeCatalog.friendlyName(combination.biomeId()),
               CalcFormat.percent(combination.chance()) + " per try",
               combination.biomeId(),
               combination.seasonings(),
               "",
               List.of(comboText(combination.seasonings()))
            ));
         }
      }

      this.statusLine = "";
   }

   private void showStructureResult(
      List<String> lines, StructureEstimateOptimizer.Result estimate, String targetName, String pokemonKey, RecipeCandidates.Options options
   ) {
      String replacedIngredients = recipeIds(Arrays.asList(this.selected));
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
      double perHour = snackPerHour(recipe, typical);
      List<String> tooltip = new ArrayList<>(rateTooltip(perHour, Seasoning.shinyChance(recipe), options.shinyMode()));
      tooltip.add("Place this snack inside the structure.");
      tooltip.add(estimated ? structureEstimateText(estimate) + " • " + estimate.biomeCount() + " biomes checked" : "The chance depends on the biome and where you place the snack.");
      lines.add(this.targetCard(targetName + " · " + structureDestination(structureRoutes), estimated ? CalcFormat.shortRate(perHour) : "", tooltip, options.shinyMode()));
      lines.add(snackStats(recipe, estimated ? "~" + CalcFormat.percent(typical) + " inside" : "chance varies", options.shinyMode()));
      lines.add(this.routeOutputLine(route));
      this.statusLine = "";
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
         double perHour = snackPerHour(seasonings, chance);
         List<String> tooltip = new ArrayList<>(rateTooltip(perHour, Seasoning.shinyChance(seasonings), shinyMode));
         if (ifClear) {
            tooltip.add("Once the mobs are gone.");
         }

         lines.add("GAP|");
         lines.add(this.targetCard(targetName + " · here", CalcFormat.shortRate(perHour), tooltip, shinyMode));
         lines.add(snackStats(seasonings, CalcFormat.percent(chance) + " per try", shinyMode));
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
               lines.add(altLine(
                  i + 1,
                  CalcFormat.shortRate(ranked.perHour()),
                  "",
                  CalcFormat.percent(ranked.chance()) + " per try",
                  "",
                  ranked.seasonings(),
                  "",
                  List.of(comboText(ranked.seasonings()), String.format(Locale.ROOT, "Nothing spawns on %.0f%% of attempts.", ranked.outcome().emptyChance() * 100.0))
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

   /** Expected spawns of the target per hour: chance per attempt ÷ time between attempts. */
   private static double snackPerHour(List<Seasoning> seasonings, double chancePerAttempt) {
      double seconds = Seasoning.secondsBetweenAttempts(seasonings);
      return chancePerAttempt > 0.0 && seconds > 0.0 ? chancePerAttempt * 3600.0 / seconds : 0.0;
   }

   /**
    * The row under a snack card: recipe icons, then "0.31% per try · every 68 s · ✦ 1/1639", with the wording in the
    * tooltip.
    *
    * @param chance "0.31% per try", "~0.34% inside" and so on; null when there is no target
    */
   private static String snackStats(List<Seasoning> seasonings, String chance, boolean shinyMode) {
      List<String> text = new ArrayList<>();
      List<String> tooltip = new ArrayList<>();
      if (chance != null) {
         text.add(chance);
         tooltip.add(chance.contains("%") ? chance + ": chance that one spawn attempt is this Pokémon." : "The chance depends on where you place the snack.");
      }

      double seconds = Seasoning.secondsBetweenAttempts(seasonings);
      double speedup = Seasoning.biteSpeedup(seasonings);
      text.add("every " + CalcFormat.duration(seconds));
      tooltip.add("One spawn attempt every " + CalcFormat.duration(seconds)
         + (speedup > 0.0 ? String.format(Locale.ROOT, " (%.0f%% faster).", speedup * 100.0) : "."));
      if (Seasoning.hasIneffectiveBiteEffects(seasonings)) {
         tooltip.add("Bite effects under 50% (Oran Berry, Glow Berries) don't shorten the wait and weaken stronger ones in the same snack.");
      }

      addShiny(text, tooltip, Seasoning.shinyChance(seasonings), Seasoning.shinyMultiplier(seasonings), shinyMode, "spawn");
      return stats(recipeItemIds(seasonings), String.join(" · ", text), tooltip, "", List.of());
   }

   /** "✦ 1/1639" when shiny odds are raised or shiny mode is on. */
   private static void addShiny(List<String> text, List<String> tooltip, double shinyChance, double multiplier, boolean shinyMode, String per) {
      if (shinyMode || multiplier > 1.0001) {
         long odds = shinyChance <= 0.0 ? 0L : Math.round(1.0 / shinyChance);
         text.add("✦ 1/" + odds);
         tooltip.add(String.format(Locale.ROOT, "Shiny: 1 in %d per %s (×%.1f).", odds, per, multiplier));
      }
   }

   /**
    * {@code CARD|speciesKey|title|rate|tooltip|formKey|formLabel|shiny}: sprite, title and rate; the tooltip covers the
    * whole row. The last three fields, empty or missing in older saved results, pick the sprite's model.
    */
   private static String card(SpeciesInfo species, String title, String rate, List<String> tooltip) {
      return "CARD|" + (species == null ? "" : species.key()) + "|" + title + "|" + rate + "|" + String.join("\n", tooltip);
   }

   /** A card for the selected Pokémon, drawn in the form it was calculated for, and shiny when shiny priority was on. */
   private String targetCard(String title, String rate, List<String> tooltip, boolean shiny) {
      boolean hasForm = this.selectedPokemon != null && this.selectedSpawnForm != null;
      return card(this.selectedPokemon, title, rate, tooltip)
         + "|" + (hasForm ? this.selectedSpawnForm : "")
         + "|" + (hasForm ? this.selectedFormLabel() : "")
         + "|" + (shiny ? "shiny" : "");
   }

   /** {@code STATS|itemIds|text|tooltip|warning|warningTooltip}: item icons, a gray detail line and an optional red warning. */
   private static String stats(List<String> itemIds, String text, List<String> tooltip, String warning, List<String> warningTooltip) {
      return "STATS|" + String.join(",", itemIds) + "|" + text + "|" + String.join("\n", tooltip) + "|" + warning + "|" + String.join("\n", warningTooltip);
   }

   /** The rate tooltip line under a card: per hour, plus the shiny rate in shiny mode. */
   private static List<String> rateTooltip(double perHour, double shinyChance, boolean shinyMode) {
      List<String> lines = new ArrayList<>();
      if (perHour > 0.0) {
         lines.add(String.format(Locale.ROOT, "%.2f per hour on average. Real results vary a lot.", perHour));
         if (shinyMode) {
            lines.add("Shiny: " + CalcFormat.shortRate(perHour * shinyChance));
         }
      }

      return lines;
   }

   private static List<String> recipeItemIds(List<Seasoning> seasonings) {
      return seasonings.stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).map(Seasoning::itemId).toList();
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
         this.resultsScrollOffset = 0;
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

   private boolean hasOtherForms() {
      return this.selectedPokemon != null && this.allFormChoices(this.selectedPokemon).size() > 1;
   }

   /** Index of the selected form among {@code forms}, or -1. */
   private int selectedFormIndex(List<FormSelectionScreen$FormOption> forms) {
      for (int i = 0; i < forms.size(); i++) {
         if (this.selectedSpawnForm != null && formKeysMatch(forms.get(i).key(), this.selectedSpawnForm)) {
            return i;
         }
      }

      return -1;
   }

   /** Keeps {@link #selectedSpawnForm} one of the selected Pokémon's forms: the base form, else the first one. */
   private void ensureSelectedForm() {
      List<FormSelectionScreen$FormOption> forms = this.allFormChoices(this.selectedPokemon);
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
      List<FormSelectionScreen$FormOption> forms = this.allFormChoices(this.selectedPokemon);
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
      this.resultsScrollOffset = 0;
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

   private List<FormSelectionScreen$FormOption> allFormChoices(SpeciesInfo species) {
      if (species == null) {
         return List.of();
      }

      if ("spinda".equals(SpeciesInfo.normalize(species.key()))) {
         return List.of();
      }

      // The chip asks several times a frame, so keep the last answer until the species or the data changes.
      DataIndex index = DataIndex.get();
      if (species == this.formChoicesSpecies && index == this.formChoicesIndex) {
         return this.formChoices;
      }

      boolean isMinior = "minior".equals(SpeciesInfo.normalize(species.key()));
      this.formChoicesSpecies = species;
      this.formChoicesIndex = index;
      return this.formChoices = index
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

   private static String trim(String text, int maxLength) {
      if (text == null) {
         return "";
      } else {
         return text.length() <= maxLength ? text : text.substring(0, Math.max(0, maxLength - 3)) + "...";
      }
   }

   @Override
   protected boolean onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (verticalAmount != 0.0 && isInsideButton(this.giveSnackButton, mouseX, mouseY)) {
         this.scrollGiveAmount(verticalAmount > 0.0);
         return true;
      } else if (verticalAmount != 0.0 && isInsideButton(this.choosePokemonButton, mouseX, mouseY) && this.hasOtherForms()) {
         this.cycleForm(verticalAmount < 0.0 ? 1 : -1);
         return true;
      } else if (mouseX >= this.resultsX
         && mouseX <= this.resultsX + this.resultsWidth
         && mouseY >= this.resultsY
         && mouseY <= this.resultsY + this.resultsHeight
         && verticalAmount != 0.0
         && this.resultsMaxScrollOffset() > 0) {
         this.resultsScrollOffset = Math.max(0, Math.min(this.resultsMaxScrollOffset(), this.resultsScrollOffset + (verticalAmount < 0.0 ? 2 : -2)));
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

      if (button == 0 && this.resultsOnScrollbar(mouseX, mouseY) && this.resultsMaxScrollOffset() > 0) {
         this.draggingResultsScrollbar = true;
         this.setResultsScrollFromMouse(mouseY);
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
      if (button == 0 && this.draggingResultsScrollbar) {
         this.setResultsScrollFromMouse(mouseY);
         return true;
      } else {
         return super.onMouseDragged(mouseX, mouseY, button, deltaX, deltaY);
      }
   }

   @Override
   protected boolean onMouseReleased(double mouseX, double mouseY, int button) {
      if (button == 0 && this.draggingResultsScrollbar) {
         this.draggingResultsScrollbar = false;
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
      drawInset(context, this.resultsX, this.resultsY, this.resultsWidth, this.resultsHeight, DARK_INSET_COLOR);
   }

   @Override
   protected void renderLayout(DrawContext context, int mouseX, int mouseY, float delta) {
      this.renderWidgets(context, mouseX, mouseY, delta);
      this.renderMainControlHighlights(context);
      this.renderPokemonChip(context, mouseX, mouseY);
      this.renderSeasoningIcons(context);
      boolean snackPreviewHovered = this.renderSnackPreview(context, mouseX, mouseY);
      int textX = this.resultsX + 7;
      int lineY = this.resultsY + 7;
      int textWidth = Math.max(20, this.resultsWidth - 22);
      List lines = this.resultVisualLines(textWidth);
      this.resultsScrollOffset = Math.max(0, Math.min(this.resultsMaxScrollOffset(), this.resultsScrollOffset));
      int visibleLines = this.resultsVisibleLineCount();
      List iconTooltip = List.of();
      List textTooltip = List.of();
      this.hoveredResultAction = null;

      // Tile rows span several lines, so start a few lines early: a row scrolled half out of view still draws its lower part.
      this.enableLayoutScissor(context, this.resultsX, this.resultsY, this.resultsX + this.resultsWidth, this.resultsY + this.resultsHeight);
      ItemStack itemTooltip = ItemStack.EMPTY;
      int rowRight = this.resultsX + this.resultsWidth - 7;
      for (int i = Math.max(0, this.resultsScrollOffset - (SPAWN_TILE_LINES - 1)); i < this.resultsScrollOffset; i++) {
         SnackCalculatorScreen.ResultVisualLine line = (SnackCalculatorScreen.ResultVisualLine)lines.get(i);
         int partialY = lineY - (this.resultsScrollOffset - i) * RESULT_LINE_HEIGHT;
         if (!line.spawnTiles().isEmpty()) {
            List<String> tileTooltip = this.renderSpawnTiles(context, line.spawnTiles(), textX, partialY, mouseX, mouseY);
            if (!tileTooltip.isEmpty()) {
               textTooltip = tileTooltip;
            }
         }

         if (line.row() != null) {
            RowHover hover = this.renderResultRow(context, line.row(), textX, partialY, rowRight, mouseX, mouseY);
            if (hover != RowHover.NONE) {
               textTooltip = hover.text();
               iconTooltip = hover.blocks();
               itemTooltip = hover.item();
               this.hoveredResultAction = hover.action();
            }
         }
      }

      for (int i = this.resultsScrollOffset; i < Math.min(lines.size(), this.resultsScrollOffset + visibleLines); i++) {
         SnackCalculatorScreen.ResultVisualLine line = (SnackCalculatorScreen.ResultVisualLine)lines.get(i);
         if (!line.spawnTiles().isEmpty()) {
            List<String> tileTooltip = this.renderSpawnTiles(context, line.spawnTiles(), textX, lineY, mouseX, mouseY);
            if (!tileTooltip.isEmpty()) {
               textTooltip = tileTooltip;
            }
         }

         if (line.row() != null) {
            RowHover hover = this.renderResultRow(context, line.row(), textX, lineY, rowRight, mouseX, mouseY);
            if (hover != RowHover.NONE) {
               textTooltip = hover.text();
               iconTooltip = hover.blocks();
               itemTooltip = hover.item();
               this.hoveredResultAction = hover.action();
            }
         }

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

      context.disableScissor();
      int barX = this.resultsX + this.resultsWidth - 5;
      context.fill(barX, this.resultsY + 4, barX + 4, this.resultsY + this.resultsHeight - 4, 1345664309);
      if (this.resultsMaxScrollOffset() > 0) {
         int trackHeight = this.resultsHeight - 8;
         int thumbHeight = this.resultsThumbHeight();
         int thumbY = this.resultsY + 4 + (int)Math.round((trackHeight - thumbHeight) * ((double)this.resultsScrollOffset / this.resultsMaxScrollOffset()));
         context.fill(barX, thumbY, barX + 4, thumbY + thumbHeight, this.draggingResultsScrollbar ? -1644826 : -4671304);
      }

      ItemStack seasoningTooltip = this.hoveredSeasoningStack(mouseX, mouseY);
      if (snackPreviewHovered && !this.snackPreviewStack.isEmpty()) {
         context.drawItemTooltip(this.textRenderer, this.snackPreviewStack, mouseX, mouseY);
      } else if (!seasoningTooltip.isEmpty()) {
         context.drawItemTooltip(this.textRenderer, seasoningTooltip, mouseX, mouseY);
      } else if (!itemTooltip.isEmpty()) {
         context.drawItemTooltip(this.textRenderer, itemTooltip, mouseX, mouseY);
      } else if (!iconTooltip.isEmpty()) {
         this.renderBlockIconTooltip(context, iconTooltip, mouseX, mouseY);
      } else if (!textTooltip.isEmpty()) {
         this.renderTextTooltip(context, textTooltip, mouseX, mouseY);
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

   /** Draws one result row at {@code y}, left to right from {@code x}, and returns what the mouse is over. */
   private RowHover renderResultRow(DrawContext context, ResultRow row, int x, int y, int right, int mouseX, int mouseY) {
      int height = row.lines() * RESULT_LINE_HEIGHT - 2;
      boolean mouseIn = mouseY >= Math.max(y, this.resultsY) && mouseY < Math.min(y + height, this.resultsY + this.resultsHeight);
      boolean rowHovered = mouseIn && mouseX >= x - 2 && mouseX < right;
      if (rowHovered && row.action() != null) {
         context.fill(x - 2, y - 1, right, y + height, 0x20FFFFFF);
      }

      int textY = row.lines() == 1 ? y : y + (height - 8) / 2;
      RowHover hover = null;
      int cursor = x;
      for (RowPart part : row.parts()) {
         if (cursor >= right) {
            break;
         }

         int drawn = 0;
         if (part.species() != null) {
            int size = Math.min(20, height);
            PokemonPickerScreen.drawPokemonIcon(context, part.species(), part.look(), cursor, y + (height - size) / 2, size);
            drawn = size + 4;
         } else if (!part.item().isEmpty()) {
            int itemY = y + (height - 16) / 2;
            String fluidId = fluidIdForSourceIcon(part.item());
            if (fluidId != null) {
               renderFluidSourceIcon(context, cursor, itemY, fluidId);
            } else {
               context.drawItem(part.item(), cursor, itemY);
            }

            drawn = 17;
         } else if (!part.text().isEmpty()) {
            String text = part.text();
            if (this.textRenderer.getWidth(text) > right - cursor) {
               text = this.textRenderer.trimToWidth(text, Math.max(0, right - cursor - this.textRenderer.getWidth("…"))) + "…";
            }

            context.drawTextWithShadow(this.textRenderer, text, cursor, textY, part.color());
            drawn = this.textRenderer.getWidth(text);
         }

         if (hover == null && rowHovered && drawn > 0 && mouseX >= cursor && mouseX < cursor + drawn) {
            if (!part.blocks().isEmpty()) {
               hover = new RowHover(List.of(), part.blocks(), ItemStack.EMPTY, row.action());
            } else if (!part.tooltip().isEmpty()) {
               hover = new RowHover(part.tooltip(), List.of(), ItemStack.EMPTY, row.action());
            } else if (!part.item().isEmpty()) {
               hover = new RowHover(List.of(), List.of(), part.item(), row.action());
            }
         }

         cursor += part.width() >= 0 ? part.width() : drawn;
      }

      if (hover == null && rowHovered) {
         hover = new RowHover(row.tooltip(), List.of(), ItemStack.EMPTY, row.action());
      }

      return hover == null ? RowHover.NONE : hover;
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

   private void renderMainControlHighlights(DrawContext context) {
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

      if (this.structureButton != null && this.structureButton.visible && !StructureChoices.NONE.equals(this.localStructure)) {
         this.drawButtonHighlight(context, this.structureButton, -1);
      }

      if (this.pullFullRecipeButton != null && this.pullFullRecipeAmount()) {
         this.drawButtonHighlight(context, this.pullFullRecipeButton, -11141291);
      }

      if (this.structureButton != null && this.structureButton.visible) {
         this.renderButtonItemIcon(context, this.structureButton, "minecraft:stone_bricks");
      }

      this.renderCurrentBiomeIcon(context);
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

   /** A crosshair: "the biome I'm standing in". */
   private void renderCurrentBiomeIcon(DrawContext context) {
      if (this.currentBiomeButton != null) {
         int x = this.currentBiomeButton.getX() + 5;
         int y = this.currentBiomeButton.getY() + 5;
         int color = this.currentBiomeButton.active ? -1513240 : -7829368;
         context.fill(x + 2, y + 1, x + 8, y + 2, color);
         context.fill(x + 2, y + 8, x + 8, y + 9, color);
         context.fill(x + 1, y + 2, x + 2, y + 8, color);
         context.fill(x + 8, y + 2, x + 9, y + 8, color);
         context.fill(x + 4, y - 1, x + 6, y + 3, color);
         context.fill(x + 4, y + 7, x + 6, y + 11, color);
         context.fill(x - 1, y + 4, x + 3, y + 6, color);
         context.fill(x + 7, y + 4, x + 11, y + 6, color);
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
      String extra = null;
      String titleColor = "gray";
      int seasoningSlot = -1;
      for (int i = 0; i < this.seasoningButtons.size(); i++) {
         if (isInsideButton(this.seasoningButtons.get(i), mouseX, mouseY)) {
            seasoningSlot = i;
         }
      }

      if (this.formArrowAt(mouseX, mouseY) != 0) {
         List<FormSelectionScreen$FormOption> forms = this.allFormChoices(this.selectedPokemon);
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

   /** One Pokémon in a simulated spawn list; {@code species} is null for the "Nothing" row or an unknown name. */
   private record SpawnTile(String rank, String percent, String name, SpeciesInfo species) {
   }

   /** One piece of a result row: text, an item, a Pokémon sprite or a gap, with its own hover tooltip. */
   private record RowPart(String text, int color, ItemStack item, SpeciesInfo species, PokemonModelIcons.Look look, int width, List<String> tooltip, List<ItemStack> blocks) {
      static RowPart text(String text, int color) {
         return new RowPart(text, color, ItemStack.EMPTY, null, null, -1, List.of(), List.of());
      }

      static RowPart item(ItemStack item) {
         return new RowPart("", 0, item, null, null, -1, List.of(), List.of());
      }

      static RowPart sprite(SpeciesInfo species, PokemonModelIcons.Look look) {
         return new RowPart("", 0, ItemStack.EMPTY, species, look, -1, List.of(), List.of());
      }

      static RowPart gap(int width) {
         return new RowPart("", 0, ItemStack.EMPTY, null, null, width, List.of(), List.of());
      }

      RowPart withTooltip(List<String> tooltip) {
         return new RowPart(this.text, this.color, this.item, this.species, this.look, this.width, List.copyOf(tooltip), this.blocks);
      }

      RowPart withBlocks(List<ItemStack> blocks) {
         return new RowPart(this.text, this.color, this.item, this.species, this.look, this.width, this.tooltip, List.copyOf(blocks));
      }

      RowPart withWidth(int width) {
         return new RowPart(this.text, this.color, this.item, this.species, this.look, width, this.tooltip, this.blocks);
      }
   }

   /** A result line drawn as icons and text, {@code lines} result lines tall; hovering shows {@code tooltip}, clicking runs {@code action}. */
   private record ResultRow(List<RowPart> parts, int lines, List<String> tooltip, String action) {
   }

   /** What the mouse is over in a result row. */
   private record RowHover(List<String> text, List<ItemStack> blocks, ItemStack item, String action) {
      static final RowHover NONE = new RowHover(List.of(), List.of(), ItemStack.EMPTY, null);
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
      int actionEnd,
      List<SnackCalculatorScreen.SpawnTile> spawnTiles,
      ResultRow row
   ) {
      ResultVisualLine(
         String text, int color, float scale, List<ItemStack> tooltip, int tooltipStart, int tooltipEnd, List<String> textTooltip, String actionKey, int actionStart, int actionEnd
      ) {
         this(text, color, scale, tooltip, tooltipStart, tooltipEnd, textTooltip, actionKey, actionStart, actionEnd, List.of(), null);
      }

      static ResultVisualLine tiles(List<SnackCalculatorScreen.SpawnTile> tiles) {
         return new ResultVisualLine("", 16777215, 1.0F, List.of(), -1, -1, List.of(), null, -1, -1, tiles, null);
      }

      static ResultVisualLine row(ResultRow row) {
         return new ResultVisualLine("", 16777215, 1.0F, List.of(), -1, -1, List.of(), null, -1, -1, List.of(), row);
      }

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
