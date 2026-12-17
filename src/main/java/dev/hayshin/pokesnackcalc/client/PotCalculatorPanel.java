package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.BaitRecipe;
import dev.hayshin.pokesnackcalc.calc.BestBaitOptimizer;
import dev.hayshin.pokesnackcalc.calc.BestPokeSnackOptimizer;
import dev.hayshin.pokesnackcalc.calc.BiomeCatalog;
import dev.hayshin.pokesnackcalc.calc.BiomeLookup;
import dev.hayshin.pokesnackcalc.calc.RecipeCandidates;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.calc.SnackRecipe;
import dev.hayshin.pokesnackcalc.calc.SpawnEnvironmentProfile;
import dev.hayshin.pokesnackcalc.calc.StructureEstimateOptimizer;
import dev.hayshin.pokesnackcalc.calc.StructureResultPolicy;
import dev.hayshin.pokesnackcalc.calc.StructureSelectorPolicy;
import dev.hayshin.pokesnackcalc.calc.StructureSnackAdvisor;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpawnEntry;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.recipebook.RecipeBookProvider;
import net.minecraft.client.gui.screen.recipebook.RecipeBookWidget;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.slot.Slot;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * The calculator as a side panel on Cobblemon's Campfire Pot, in the recipe book's place and style: Snack and Bait
 * tabs, a Pokémon search, then the best seasonings per biome. Picking a result shows its ingredients as ghost items
 * in the pot's slots.
 */
final class PotCalculatorPanel {
   private static final int WIDTH = 147;
   private static final int HEIGHT = 166;
   private static final int POT_WIDTH = 176;
   private static final int POT_HEIGHT = 166;
   /** Below this scaled width the recipe book covers the pot instead of sitting beside it; we open the full screen. */
   private static final int NARROW_WIDTH = 379;
   private static final int TAB_WIDTH = 35;
   private static final int TAB_HEIGHT = 27;
   private static final int GRID_COLUMNS = 5;
   private static final int GRID_ROWS = 4;
   private static final int CELL = 25;
   private static final int HEADER_HEIGHT = 24;
   private static final int ROW_HEIGHT = 19;
   private static final int ROWS_PER_PAGE = 4;
   /** The recipe book's result area is dark, so text follows vanilla's colors for dark backgrounds. */
   private static final int TEXT = 0xFFFFFF;
   private static final int TEXT_DIM = 0xA0A0A0;

   private static final Identifier BACKGROUND = Identifier.ofVanilla("textures/gui/recipe_book.png");
   private static final Identifier TAB = Identifier.ofVanilla("recipe_book/tab");
   private static final Identifier TAB_SELECTED = Identifier.ofVanilla("recipe_book/tab_selected");
   private static final Identifier SLOT = Identifier.ofVanilla("recipe_book/slot_craftable");
   private static final Identifier SLOT_SELECTED = Identifier.ofVanilla("recipe_book/slot_many_craftable");
   // Cobblemon ships campfire-pot versions of the recipe book's "craftable only" filter.
   private static final Identifier FILTER_ON = Identifier.ofVanilla("recipe_book/campfire_pot_filter_enabled");
   private static final Identifier FILTER_ON_HOVER = Identifier.ofVanilla("recipe_book/campfire_pot_filter_enabled_highlighted");
   private static final Identifier FILTER_OFF = Identifier.ofVanilla("recipe_book/campfire_pot_filter_disabled");
   private static final Identifier FILTER_OFF_HOVER = Identifier.ofVanilla("recipe_book/campfire_pot_filter_disabled_highlighted");
   private static final Identifier PAGE_FORWARD = Identifier.ofVanilla("recipe_book/page_forward");
   private static final Identifier PAGE_FORWARD_HOVER = Identifier.ofVanilla("recipe_book/page_forward_highlighted");
   private static final Identifier PAGE_BACKWARD = Identifier.ofVanilla("recipe_book/page_backward");
   private static final Identifier PAGE_BACKWARD_HOVER = Identifier.ofVanilla("recipe_book/page_backward_highlighted");
   /** The recipe book button's frame with the book taken out. */
   private static final Identifier BUTTON = Identifier.of("pokesnack_calculator", "pot_button");
   private static final Identifier BUTTON_HOVER = Identifier.of("pokesnack_calculator", "pot_button_highlighted");

   private static final String POKE_SNACK_ID = "cobblemon:poke_snack";
   /** Enough to cover every biome; rows are grouped by recipe afterwards. */
   private static final int RESULT_LIMIT = 500;

   /** Survives closing and reopening the pot, like the recipe book's open state. */
   private static final State STATE = new State();
   private static final Map<String, ItemStack> ITEM_CACHE = new HashMap<>();

   private final MinecraftClient client;
   private final HandledScreen<?> screen;
   private final RecipeBookWidget recipeBook;
   private final int width;
   private final int height;
   private final ToggleButton toggle;
   private final SearchField searchField;
   private final PanelWidget panel;
   private List<Text> pendingTooltip;
   private ItemStack pendingItemTooltip = ItemStack.EMPTY;
   private int tooltipX;
   private int tooltipY;

   private PotCalculatorPanel(MinecraftClient client, HandledScreen<?> screen, int width, int height) {
      this.client = client;
      this.screen = screen;
      this.recipeBook = screen instanceof RecipeBookProvider provider ? provider.getRecipeBookWidget() : null;
      this.width = width;
      this.height = height;
      this.toggle = new ToggleButton(this::toggle);
      this.searchField = new SearchField(client.textRenderer);
      this.searchField.setMaxLength(50);
      this.searchField.setEditableColor(0xFFFFFF);
      this.searchField.setPlaceholder(Text.literal("Search Pokémon").formatted(Formatting.ITALIC, Formatting.GRAY));
      this.searchField.setText(STATE.query);
      this.searchField.setChangedListener(this::onQueryChanged);
      this.panel = new PanelWidget();
   }

   /** Adds the toggle button and, when it was left open, the panel to a freshly initialized pot screen. */
   static void attach(MinecraftClient client, HandledScreen<?> screen, int width, int height) {
      PotCalculatorPanel ui = new PotCalculatorPanel(client, screen, width, height);
      List<ClickableWidget> buttons = Screens.getButtons(screen);
      // The panel goes first so the search field draws on top of it; the panel lets clicks on the field through.
      buttons.add(ui.toggle);
      buttons.add(ui.panel);
      buttons.add(ui.searchField);
      if (ui.recipeBookOpen() || ui.narrow() || !PotScreenFields.available()) {
         STATE.open = false;
      } else if (STATE.open) {
         ui.movePot(ui.openPotX());
      }

      ui.layout();
      // Options may have changed in the full calculator while the pot was closed.
      ui.recalculateIfStale();
      ScreenEvents.beforeRender(screen).register((current, context, mouseX, mouseY, delta) -> ui.layout());
      ScreenEvents.afterRender(screen).register((current, context, mouseX, mouseY, delta) -> ui.afterRender(context));
      ScreenMouseEvents.beforeMouseClick(screen).register((current, mouseX, mouseY, button) -> {
         if (ui.searchField.isFocused() && !ui.searchField.isMouseOver(mouseX, mouseY)) {
            ui.searchField.setFocused(false);
         }
      });
      ScreenKeyboardEvents.afterKeyPress(screen).register((current, key, scancode, modifiers) -> {
         if (PokeSnackCalcClient.matchesOpenCalculatorKey(key, scancode) && !ui.searchField.isFocused()) {
            ui.openFullCalculator();
         }
      });
   }

   private boolean narrow() {
      return this.width < NARROW_WIDTH;
   }

   private boolean recipeBookOpen() {
      return this.recipeBook != null && this.recipeBook.isOpen();
   }

   /** Where the pot sits with a side panel open: the recipe book's formula, so both panels line up the same. */
   private int openPotX() {
      return 177 + (this.width - POT_WIDTH - 200) / 2;
   }

   private int closedPotX() {
      return (this.width - POT_WIDTH) / 2;
   }

   private int panelX() {
      return (this.width - WIDTH) / 2 - 86;
   }

   private int panelY() {
      return (this.height - HEIGHT) / 2;
   }

   private void toggle() {
      if (STATE.open) {
         STATE.open = false;
         this.movePot(this.closedPotX());
      } else if (this.narrow() || !PotScreenFields.available()) {
         this.openFullCalculator();
         return;
      } else {
         if (this.recipeBookOpen()) {
            // Closing the book leaves the pot where the book put it, which is where our panel needs it too.
            this.recipeBook.toggleOpen();
         }

         STATE.open = true;
         this.movePot(this.openPotX());
      }

      this.layout();
   }

   /** Moves the pot and every widget drawn on it (recipe book button, cook button, other mods' buttons). */
   private void movePot(int newX) {
      int oldX = PotScreenFields.x(this.screen);
      int delta = newX - oldX;
      if (delta == 0) {
         return;
      }

      int potY = PotScreenFields.y(this.screen);
      for (ClickableWidget widget : Screens.getButtons(this.screen)) {
         if (widget != this.toggle && widget != this.searchField && widget != this.panel
            && widget.getX() >= oldX && widget.getX() < oldX + POT_WIDTH
            && widget.getY() >= potY && widget.getY() < potY + POT_HEIGHT) {
            widget.setX(widget.getX() + delta);
         }
      }

      PotScreenFields.setX(this.screen, newX);
   }

   /** Runs every frame: follows the pot and gives way when the player opens the recipe book. */
   private void layout() {
      if (STATE.open && this.recipeBookOpen()) {
         STATE.open = false;
      }

      int potX = PotScreenFields.x(this.screen);
      int potY = PotScreenFields.y(this.screen);
      // Under the recipe book button, left of the crafting grid.
      this.toggle.setPosition(potX + 5, potY + 55);
      this.panel.visible = STATE.open;
      this.panel.setPosition(this.panelX() - 32, this.panelY());
      this.searchField.visible = STATE.open;
      this.searchField.setPosition(this.panelX() + 25, this.panelY() + 13);
      if (!STATE.open && this.searchField.isFocused()) {
         this.searchField.setFocused(false);
      }

      if (STATE.open) {
         // Swapping rods in the hotbar while the pot is open changes the bait odds.
         this.recalculateIfStale();
      }
   }

   private void recalculateIfStale() {
      if (STATE.speciesKey != null && !STATE.calculating && STATE.resultSettings != null && !this.resultKey().equals(STATE.resultSettings)) {
         this.calculate();
      }
   }

   private void openFullCalculator() {
      this.client.setScreen(new SnackCalculatorScreen(this.screen));
   }

   private void onQueryChanged(String query) {
      if (!query.equals(STATE.query)) {
         STATE.query = query;
         STATE.listPage = 0;
         if (!query.isBlank()) {
            STATE.browsing = true;
         }
      }
   }

   private void selectSpecies(SpeciesInfo species) {
      STATE.browsing = false;
      this.searchField.setText("");
      this.searchField.setFocused(false);
      STATE.query = "";
      if (!species.key().equals(STATE.speciesKey) || STATE.rows.isEmpty() && STATE.message == null) {
         if (!species.key().equals(STATE.speciesKey)) {
            STATE.formKey = null;
         }

         STATE.speciesKey = species.key();
         calculate();
      }
   }

   /** Steps through the species' spawn forms; "Any form" comes first. */
   private void cycleForm(List<FormChoice> forms, int step) {
      int current = 0;
      for (int i = 0; i < forms.size(); i++) {
         if (Objects.equals(forms.get(i).key(), STATE.formKey)) {
            current = i;
         }
      }

      STATE.formKey = forms.get(Math.floorMod(current + step, forms.size())).key();
      this.calculate();
   }

   private void switchTab(boolean bait) {
      if (STATE.baitTab == bait) {
         return;
      }

      STATE.baitTab = bait;
      STATE.listPage = 0;
      if (STATE.speciesKey != null) {
         calculate();
      }
   }

   private static void playClick() {
      MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
   }

   // --- Calculation ---------------------------------------------------------------------------------------------

   private void calculate() {
      if (this.client.world == null || STATE.speciesKey == null) {
         return;
      }

      int request = ++STATE.request;
      STATE.rows = List.of();
      STATE.message = null;
      STATE.selectedRow = -1;
      STATE.resultPage = 0;
      // Set before any early return so an unchanged input doesn't trigger another run next frame.
      STATE.resultSettings = this.resultKey();
      DataIndex index = DataIndex.get();
      String key = STATE.speciesKey;
      String form = STATE.formKey;
      List<SpawnEntry> routes = index.spawnsForSpecies(key, form);
      List<SpawnEntry> fishingRoutes = routes.stream().filter(SpawnEntry::isFishingRoute).toList();
      if (routes.isEmpty()) {
         STATE.message = "No spawn routes for this Pokémon in your installed data.";
         return;
      }

      if (!STATE.baitTab && fishingRoutes.size() == routes.size()) {
         // Fishing is the only way to meet it, so a snack can't help.
         STATE.baitTab = true;
      }

      if (STATE.baitTab && fishingRoutes.isEmpty()) {
         STATE.message = "This Pokémon can't be fished. Use the Poké Snack tab.";
         return;
      }

      boolean bait = STATE.baitTab;
      BiomeLookup biomeLookup = BiomeLookup.of(this.client.world.getRegistryManager().get(RegistryKeys.BIOME));
      RecipeCandidates.Options options = this.options();
      BaitRecipe.RodSetup rod = HeldRodReader.read(this.client);
      // Structure availability depends on the world's registries, so it is read here rather than on the worker.
      StructureFallback structures = bait ? null : StructureFallback.of(index.findSpecies(key), routes);
      // Again, in case the tab switched to Bait above.
      STATE.resultSettings = this.resultKey();
      STATE.calculating = true;
      CompletableFuture.supplyAsync(
            () -> bait ? baitRows(index, biomeLookup, key, form, rod, options) : snackRows(index, biomeLookup, key, form, options, structures),
            SnackCalculatorScreen.OPTIMIZER_EXECUTOR
         )
         .whenComplete((rows, error) -> MinecraftClient.getInstance().execute(() -> {
            if (request != STATE.request) {
               return;
            }

            STATE.calculating = false;
            if (error != null) {
               STATE.message = "Calculation failed. Press K to try the full calculator.";
            } else if (rows.isEmpty()) {
               STATE.message = bait
                  ? "No bait reaches its fishing spots with the rod you're holding."
                  : "No snack can spawn this Pokémon in this world.";
            } else {
               STATE.rows = rows;
            }
         }));
   }

   private static List<Row> snackRows(
      DataIndex index, BiomeLookup biomeLookup, String key, String form, RecipeCandidates.Options options, StructureFallback structures
   ) {
      RowGrouper rows = new RowGrouper();
      for (BestPokeSnackOptimizer.GlobalCombinationResult combination : new BestPokeSnackOptimizer(index)
         .optimizeAllBiomes(biomeLookup, key, form, RESULT_LIMIT, options)
         .combinations()) {
         if (combination.chance() > 0.0) {
            rows.add(ingredients(combination.seasonings()), true, new Place(combination.biomeId(), combination.spawnsPerHour(), null));
         }
      }

      List<Row> result = rows.rows();
      if (result.isEmpty() && structures != null) {
         // No biome route: like the full calculator, fall back to a snack placed inside the required structure.
         Row structureRow = structures.row(index, biomeLookup, key, form, options);
         if (structureRow != null) {
            return List.of(structureRow);
         }
      }

      return result;
   }

   private static List<Row> baitRows(
      DataIndex index, BiomeLookup biomeLookup, String key, String form, BaitRecipe.RodSetup rod, RecipeCandidates.Options options
   ) {
      RowGrouper rows = new RowGrouper();
      for (BestBaitOptimizer.BiomeResult result : new BestBaitOptimizer(index).optimize(biomeLookup, key, form, rod, RESULT_LIMIT, options).biomes()) {
         rows.add(result.recipe().ingredients(), result.recipe().cooked(), new Place(result.biomeId(), result.catchesPerHour(), result.rod()));
      }

      return rows.rows();
   }

   /** The structure-only routes for a snack, as the full calculator presents them. */
   private record StructureFallback(SpeciesInfo species, List<SpawnEntry> routes, boolean allNeedStructures, List<String> names) {
      /** Null when the species has no usable structure route. */
      static StructureFallback of(SpeciesInfo species, List<SpawnEntry> routes) {
         List<SpawnEntry> land = routes.stream().filter(entry -> !entry.isFishingRoute()).toList();
         List<SpawnEntry> usable = land.stream().filter(SpawnEntry::hasStructureConstraint).filter(StructureSelectorPolicy::routeIsUsable).toList();
         if (species == null || usable.isEmpty()) {
            return null;
         }

         String summary = StructureSelectorPolicy.displaySummary(StructureSelectorPolicy.displaySelectors(usable));
         return new StructureFallback(
            species, usable, land.stream().allMatch(SpawnEntry::hasStructureConstraint), summary.isBlank() ? List.of("Required structure") : List.of(summary.split(", "))
         );
      }

      Row row(DataIndex index, BiomeLookup biomeLookup, String key, String form, RecipeCandidates.Options options) {
         StructureEstimateOptimizer.Result estimate = new StructureEstimateOptimizer(index).optimize(biomeLookup, key, form, options);
         boolean estimated = estimate.available();
         if (!StructureResultPolicy.shouldPresent(estimated, this.allNeedStructures, true)) {
            return null;
         }

         List<Seasoning> recipe = ingredients(estimated ? estimate.recipe() : StructureSnackAdvisor.recommend(this.species, this.routes, options));
         return recipe.isEmpty() ? null : new Row(recipe, true, List.of(), new Structure(this.names, estimated ? estimate : null));
      }
   }

   private static List<Seasoning> ingredients(List<Seasoning> seasonings) {
      return seasonings.stream().filter(seasoning -> seasoning != null && seasoning != Seasoning.NONE).toList();
   }

   /**
    * The inputs that change results: options, form, and on the Bait tab the held rod. The owned-item set itself is
    * left out since it changes with every pickup.
    */
   private String resultKey() {
      return MenuStateStore.practicalHabitats() + "|" + MenuStateStore.maximizeShinyChance() + "|" + MenuStateStore.onlyOwnedIngredients()
         + "|" + new java.util.TreeSet<>(MenuStateStore.excludedIngredients()) + "|" + STATE.speciesKey + "|" + STATE.formKey
         + (STATE.baitTab ? "|" + HeldRodReader.read(this.client) : "");
   }

   private RecipeCandidates.Options options() {
      return new RecipeCandidates.Options(
         MenuStateStore.practicalHabitats(),
         MenuStateStore.maximizeShinyChance(),
         MenuStateStore.excludedIngredients(),
         MenuStateStore.onlyOwnedIngredients() ? this.ownedItemIds() : null
      );
   }

   /** Items in the player's inventory plus whatever already sits in the pot. */
   private Set<String> ownedItemIds() {
      Set<String> ids = new LinkedHashSet<>();
      for (Slot slot : this.screen.getScreenHandler().slots) {
         if (slot.hasStack()) {
            ids.add(Registries.ITEM.getId(slot.getStack().getItem()).toString());
         }
      }

      return ids;
   }

   // --- Pokémon list --------------------------------------------------------------------------------------------

   private static List<SpeciesInfo> visibleSpecies() {
      DataIndex index = DataIndex.get();
      String query = STATE.query.trim().toLowerCase(Locale.ROOT);
      if (index == STATE.listIndex && query.equals(STATE.listQuery) && STATE.baitTab == STATE.listBait) {
         return STATE.list;
      }

      Set<String> fishable = STATE.baitTab
         ? index.spawns().stream().filter(SpawnEntry::isFishingRoute).map(index::speciesOf).filter(Objects::nonNull).map(SpeciesInfo::key).collect(Collectors.toSet())
         : null;
      STATE.list = index.browserSpecies()
         .stream()
         .filter(species -> fishable == null || fishable.contains(species.key()))
         .filter(species -> query.isEmpty() || species.displayName().toLowerCase(Locale.ROOT).contains(query))
         .sorted(Comparator.comparing((SpeciesInfo species) -> !MenuStateStore.isFavoritePokemon(species.key())))
         .toList();
      STATE.listIndex = index;
      STATE.listQuery = query;
      STATE.listBait = STATE.baitTab;
      return STATE.list;
   }

   private static boolean listMode() {
      return STATE.speciesKey == null || STATE.browsing;
   }

   // --- Ghost ingredients in the pot ----------------------------------------------------------------------------

   private void afterRender(DrawContext context) {
      if (STATE.open) {
         this.drawGhosts(context);
      }

      if (this.pendingTooltip != null) {
         context.drawTooltip(this.client.textRenderer, this.pendingTooltip, this.tooltipX, this.tooltipY);
      } else if (!this.pendingItemTooltip.isEmpty()) {
         context.drawItemTooltip(this.client.textRenderer, this.pendingItemTooltip, this.tooltipX, this.tooltipY);
      }

      this.pendingTooltip = null;
      this.pendingItemTooltip = ItemStack.EMPTY;
   }

   private void drawGhosts(DrawContext context) {
      Row row = STATE.selectedRow();
      if (row == null || !row.cooked()) {
         return;
      }

      int potX = PotScreenFields.x(this.screen);
      int potY = PotScreenFields.y(this.screen);
      List<Slot> seasoningSlots = PotFiller.seasoningSlots(this.screen.getScreenHandler());
      for (int i = 0; i < seasoningSlots.size(); i++) {
         ItemStack wanted = i < row.ingredients().size() ? stack(row.ingredients().get(i).itemId()) : ItemStack.EMPTY;
         drawGhost(context, seasoningSlots.get(i), wanted.isEmpty() ? null : Ingredient.ofStacks(wanted), potX, potY);
      }

      List<Slot> gridSlots = PotFiller.gridSlots(this.screen.getScreenHandler());
      if (gridSlots.stream().noneMatch(Slot::hasStack)) {
         List<Ingredient> grid = PotFiller.baseIngredients(this.client, STATE.baitTab);
         for (int i = 0; i < Math.min(grid.size(), gridSlots.size()); i++) {
            drawGhost(context, gridSlots.get(i), grid.get(i), potX, potY);
         }
      }
   }

   /**
    * Vanilla's ghost-recipe look: the item, washed out, cycling through a tag's items every second like the recipe
    * book. A slot holding something else gets a red tint.
    */
   private static void drawGhost(DrawContext context, Slot slot, Ingredient wanted, int potX, int potY) {
      if (wanted == null || wanted.isEmpty()) {
         return;
      }

      int x = potX + slot.x;
      int y = potY + slot.y;
      if (slot.hasStack()) {
         if (!wanted.test(slot.getStack())) {
            context.fill(RenderLayer.getGuiGhostRecipeOverlay(), x, y, x + 16, y + 16, 0x60FF0000);
         }

         return;
      }

      ItemStack[] stacks = wanted.getMatchingStacks();
      if (stacks.length > 0) {
         ItemStack shown = stacks[(int)(System.currentTimeMillis() / 1000L % stacks.length)];
         context.drawItemWithoutEntity(shown, x, y);
         context.fill(RenderLayer.getGuiGhostRecipeOverlay(), x, y, x + 16, y + 16, 0x30FFFFFF);
      }
   }

   private static ItemStack stack(String itemId) {
      if (itemId == null) {
         return ItemStack.EMPTY;
      }

      return ITEM_CACHE.computeIfAbsent(itemId, id -> {
         Identifier parsed = Identifier.tryParse(id);
         return parsed == null ? ItemStack.EMPTY : Registries.ITEM.getOrEmpty(parsed).map(ItemStack::new).orElse(ItemStack.EMPTY);
      });
   }

   // --- Formatting ----------------------------------------------------------------------------------------------

   /** "12/h", "3.4/h" or "1 per 2.5 h". */
   private static String shortRate(double perHour) {
      if (perHour <= 0.0) {
         return "never";
      } else if (perHour >= 10.0) {
         return String.format(Locale.ROOT, "%.0f/h", perHour);
      } else if (perHour >= 0.95) {
         return String.format(Locale.ROOT, "%.1f/h", perHour);
      } else {
         return "1 per " + duration(3600.0 / perHour);
      }
   }

   private static String duration(double seconds) {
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

   private String trim(String text, int maxWidth) {
      TextRenderer renderer = this.client.textRenderer;
      if (renderer.getWidth(text) <= maxWidth) {
         return text;
      }

      return renderer.trimToWidth(text, maxWidth - renderer.getWidth("…")) + "…";
   }

   // --- Widgets -------------------------------------------------------------------------------------------------

   /**
    * One recipe and every biome where it is the best choice, best rate first; or, with no biome route, the snack to
    * place inside a structure ({@code structure} set, {@code places} empty).
    */
   private record Row(List<Seasoning> ingredients, boolean cooked, List<Place> places, Structure structure) {
   }

   /** {@code rod} is the rod the bait route needs; null for snacks. */
   private record Place(String biomeId, double perHour, BaitRecipe.RodSetup rod) {
   }

   /** {@code estimate} is null when the chance can't be estimated and varies by location. */
   private record Structure(List<String> names, StructureEstimateOptimizer.Result estimate) {
   }

   /** A spawn form to calculate for; a null key means any form. */
   private record FormChoice(String key, String label) {
   }

   /** Merges per-biome results that share a recipe, keeping the input's ranking order. */
   private static final class RowGrouper {
      private final Map<String, List<Place>> places = new java.util.LinkedHashMap<>();
      private final Map<String, Row> firstRow = new HashMap<>();

      void add(List<Seasoning> ingredients, boolean cooked, Place place) {
         String key = cooked + ":" + SnackRecipe.key(ingredients);
         this.places.computeIfAbsent(key, ignored -> new ArrayList<>()).add(place);
         this.firstRow.putIfAbsent(key, new Row(ingredients, cooked, List.of(), null));
      }

      List<Row> rows() {
         List<Row> rows = new ArrayList<>();
         this.places.forEach((key, list) -> {
            Row first = this.firstRow.get(key);
            rows.add(new Row(first.ingredients(), first.cooked(), List.copyOf(list), null));
         });
         return rows;
      }
   }

   /** The species' spawn forms with "Any form" first, or nothing when there is only one to choose from. */
   private static List<FormChoice> forms(SpeciesInfo species) {
      DataIndex index = DataIndex.get();
      if (species == null) {
         return List.of();
      }

      if (index == STATE.formsIndex && species.key().equals(STATE.formsFor)) {
         return STATE.forms;
      }

      // Spinda's spot patterns are cosmetic, like the full calculator treats them.
      List<DataIndex.FormSpawnOption> options = "spinda".equals(SpeciesInfo.normalize(species.key())) ? List.of() : index.spawnFormOptions(species.key());
      List<FormChoice> forms = new ArrayList<>();
      if (options.size() > 1) {
         forms.add(new FormChoice(null, "Any form"));
         for (DataIndex.FormSpawnOption option : options) {
            forms.add(new FormChoice(
               option.key(),
               "__base__".equals(option.key())
                  ? FormDisplayNames.baseFormLabel(species)
                  : FormDisplayNames.dropdownLabel(FormDisplayNames.formLabel(species, option.key(), option.label()))
            ));
         }
      }

      STATE.formsIndex = index;
      STATE.formsFor = species.key();
      STATE.forms = List.copyOf(forms);
      return STATE.forms;
   }

   private static FormChoice currentForm(List<FormChoice> forms) {
      return forms.stream().filter(form -> Objects.equals(form.key(), STATE.formKey)).findFirst().orElse(forms.isEmpty() ? null : forms.get(0));
   }

   // --- Rod -----------------------------------------------------------------------------------------------------

   private static String rodName(String rodId) {
      return rodId == null || BestBaitOptimizer.DEFAULT_ROD_ID.equals(rodId) ? "Poké Rod" : FishingRoutePresentation.friendlyRodName(rodId);
   }

   private static String enchantmentText(BaitRecipe.RodSetup rod) {
      List<String> enchantments = new ArrayList<>();
      if (rod.luckOfTheSea() > 0) {
         enchantments.add("Luck of the Sea " + SnackCalculatorScreen.roman(rod.luckOfTheSea()));
      }

      if (rod.lure() > 0) {
         enchantments.add("Lure " + SnackCalculatorScreen.roman(rod.lure()));
      }

      return enchantments.isEmpty() ? "No enchantments" : String.join(", ", enchantments);
   }

   /** What a route's rod needs beyond the held one ("needs Ultra Rod", "needs Lure II"), or null when it fits. */
   private static String rodNeed(BaitRecipe.RodSetup needed, BaitRecipe.RodSetup held) {
      if (needed == null) {
         return null;
      }

      String heldId = held.rodId() == null ? BestBaitOptimizer.DEFAULT_ROD_ID : held.rodId();
      if (!SpawnEnvironmentProfile.sameRod(heldId, needed.rodId())) {
         return "needs " + rodName(needed.rodId());
      }

      return held.lure() != needed.lure() ? "needs Lure " + SnackCalculatorScreen.roman(needed.lure()) : null;
   }

   private static String percent(double chance) {
      return String.format(Locale.ROOT, "%.2f%%", chance * 100.0);
   }

   private static final class State {
      boolean open;
      boolean baitTab = MenuStateStore.baitTab();
      boolean browsing;
      String query = "";
      String speciesKey;
      /** Spawn filter for the species' form; null means any form. */
      String formKey;
      DataIndex formsIndex;
      String formsFor;
      List<FormChoice> forms = List.of();
      int listPage;
      int resultPage;
      int selectedRow = -1;
      int request;
      boolean calculating;
      String message;
      List<Row> rows = List.of();
      /** {@code resultKey()} when the rows were calculated. */
      String resultSettings;
      DataIndex listIndex;
      String listQuery;
      boolean listBait;
      List<SpeciesInfo> list = List.of();

      Row selectedRow() {
         return this.selectedRow >= 0 && this.selectedRow < this.rows.size() ? this.rows.get(this.selectedRow) : null;
      }
   }

   /** The vanilla recipe book search box, except that it keeps typed keys (E, number keys) from reaching the pot. */
   private static final class SearchField extends TextFieldWidget {
      SearchField(TextRenderer textRenderer) {
         super(textRenderer, 0, 0, 81, 14, Text.translatable("itemGroup.search"));
      }

      @Override
      public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
         if (super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
         }

         return this.isVisible() && this.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE;
      }
   }

   /** Sits on the pot under the recipe book button, drawn as a vanilla button with a Poké Snack on it. */
   private static final class ToggleButton extends ButtonWidget {
      ToggleButton(Runnable onPress) {
         super(0, 0, 20, 18, Text.literal("PokeSnack Calculator"), button -> onPress.run(), DEFAULT_NARRATION_SUPPLIER);
         this.setTooltip(Tooltip.of(Text.literal("PokeSnack Calculator\n").append(Text.literal("Press K for the full calculator").formatted(Formatting.GRAY))));
      }

      @Override
      protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
         context.drawGuiTexture(this.isSelected() ? BUTTON_HOVER : BUTTON, this.getX(), this.getY(), this.width, this.height);
         // The frame leaves 16×14 inside, so the item is drawn at 14 px like the recipe book's book.
         context.getMatrices().push();
         context.getMatrices().translate(this.getX() + 3, this.getY() + 2, 0.0F);
         context.getMatrices().scale(14.0F / 16.0F, 14.0F / 16.0F, 1.0F);
         context.drawItem(stack(POKE_SNACK_ID), 0, 0);
         context.getMatrices().pop();
      }
   }

   /** The panel body plus the tab column on its left. Swallows every click in its area so none drops items. */
   private final class PanelWidget extends ClickableWidget {
      private int markerX = -1000;
      private int markerY = -1000;
      private int markerWidth;
      private int rodX = -1000;
      private int formX = -1000;
      private int formWidth;

      PanelWidget() {
         super(0, 0, WIDTH + 32, HEIGHT, Text.literal("PokeSnack Calculator"));
      }

      private int left() {
         return this.getX() + 32;
      }

      private int top() {
         return this.getY();
      }

      @Override
      protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
         int left = this.left();
         int top = this.top();
         context.drawTexture(BACKGROUND, left, top, 1, 1, WIDTH, HEIGHT);
         this.renderTabs(context, mouseX, mouseY);
         this.renderFilter(context, mouseX, mouseY);
         if (listMode()) {
            this.renderList(context, mouseX, mouseY);
         } else {
            this.renderResults(context, mouseX, mouseY);
         }
      }

      private void renderTabs(DrawContext context, int mouseX, int mouseY) {
         for (int i = 0; i < 2; i++) {
            boolean bait = i == 1;
            boolean selected = STATE.baitTab == bait;
            int x = this.left() - 30 - (selected ? 2 : 0);
            int y = this.top() + 3 + i * TAB_HEIGHT;
            context.drawGuiTexture(selected ? TAB_SELECTED : TAB, x, y, TAB_WIDTH, TAB_HEIGHT);
            context.drawItemWithoutEntity(stack(bait ? BestBaitOptimizer.POKE_BAIT_ID : POKE_SNACK_ID), x + 9, y + 5);
            if (hit(mouseX, mouseY, this.left() - 30, y, TAB_WIDTH - 5, TAB_HEIGHT)) {
               PotCalculatorPanel.this.tooltip(List.of(Text.literal(bait ? "Poké Bait (fishing)" : "Poké Snack")), mouseX, mouseY);
            }
         }
      }

      private void renderFilter(DrawContext context, int mouseX, int mouseY) {
         int x = this.left() + 110;
         int y = this.top() + 12;
         boolean on = MenuStateStore.onlyOwnedIngredients();
         boolean hovered = hit(mouseX, mouseY, x, y, 26, 16);
         context.drawGuiTexture(on ? (hovered ? FILTER_ON_HOVER : FILTER_ON) : (hovered ? FILTER_OFF_HOVER : FILTER_OFF), x, y, 26, 16);
         if (hovered) {
            PotCalculatorPanel.this.tooltip(List.of(Text.literal(on ? "Using only ingredients you have" : "Using all ingredients")), mouseX, mouseY);
         }
      }

      private void renderList(DrawContext context, int mouseX, int mouseY) {
         List<SpeciesInfo> species = visibleSpecies();
         int perPage = GRID_COLUMNS * GRID_ROWS;
         int pages = Math.max(1, (species.size() + perPage - 1) / perPage);
         STATE.listPage = Math.min(STATE.listPage, pages - 1);
         int gridX = this.left() + 11;
         int gridY = this.top() + 31;
         if (species.isEmpty()) {
            this.drawWrapped(context, STATE.baitTab ? "No fishable Pokémon match." : "No Pokémon match.", gridX + 2, gridY + 4);
         }

         for (int i = 0; i < perPage; i++) {
            int index = STATE.listPage * perPage + i;
            if (index >= species.size()) {
               break;
            }

            SpeciesInfo info = species.get(index);
            int x = gridX + i % GRID_COLUMNS * CELL;
            int y = gridY + i / GRID_COLUMNS * CELL;
            boolean selected = info.key().equals(STATE.speciesKey);
            context.drawGuiTexture(selected ? SLOT_SELECTED : SLOT, x, y, CELL, CELL);
            PokemonPickerScreen.drawPokemonIcon(context, info, MinimapSpriteResolver.spriteFor(info), x + 3, y + 3, 19);
            if (hit(mouseX, mouseY, x, y, CELL, CELL)) {
               PotCalculatorPanel.this.tooltip(List.of(Text.literal(info.displayName())), mouseX, mouseY);
            }
         }

         this.renderPager(context, mouseX, mouseY, STATE.listPage, pages);
      }

      private void renderResults(DrawContext context, int mouseX, int mouseY) {
         TextRenderer text = PotCalculatorPanel.this.client.textRenderer;
         SpeciesInfo species = DataIndex.get().findSpecies(STATE.speciesKey);
         int x = this.left() + 11;
         int y = this.top() + 31;
         int innerWidth = GRID_COLUMNS * CELL;
         boolean shiny = MenuStateStore.maximizeShinyChance();
         String marker = "✦";
         this.markerWidth = text.getWidth(marker) + 4;
         this.markerX = x + innerWidth - this.markerWidth;
         this.markerY = y + 4;
         boolean onMarker = hit(mouseX, mouseY, this.markerX, this.markerY, this.markerWidth, 12);
         this.rodX = STATE.baitTab ? this.markerX - 17 : -1000;
         boolean onRod = STATE.baitTab && this.renderRod(context, mouseX, mouseY, y);
         List<FormChoice> forms = forms(species);
         FormChoice form = currentForm(forms);
         this.formX = -1000;
         boolean onForm = false;
         if (species != null) {
            MinimapSpriteResolver.SpriteRef sprite = form == null || form.key() == null
               ? MinimapSpriteResolver.spriteFor(species)
               : MinimapSpriteResolver.spriteForSpawnForm(species, form.key(), form.label());
            PokemonPickerScreen.drawPokemonIcon(context, species, sprite, x, y, 20);
            int textWidth = (STATE.baitTab ? this.rodX : this.markerX) - x - 25;
            String name = PotCalculatorPanel.this.trim(species.displayName(), textWidth);
            context.drawText(text, name, x + 24, form == null ? y + 6 : y + 1, TEXT, false);
            if (form != null) {
               // Two lines: the name, then the form to cycle through.
               String formText = PotCalculatorPanel.this.trim("‹ " + form.label() + " ›", textWidth);
               this.formX = x + 23;
               this.formWidth = text.getWidth(formText) + 2;
               onForm = hit(mouseX, mouseY, this.formX, y + 10, this.formWidth, 11);
               if (onForm) {
                  context.fill(this.formX, y + 10, this.formX + this.formWidth, y + 21, 0x30FFFFFF);
                  PotCalculatorPanel.this.tooltip(this.formTooltip(forms, form), mouseX, mouseY);
               }

               context.drawText(text, formText, x + 24, y + 12, onForm ? TEXT : TEXT_DIM, false);
            }
         }

         boolean onHeader = hit(mouseX, mouseY, x, y, innerWidth, HEADER_HEIGHT - 2);
         if (onHeader && !onMarker && !onRod && !onForm) {
            context.fill(x - 1, y - 1, x + innerWidth + 1, y + HEADER_HEIGHT - 3, 0x20FFFFFF);
            PotCalculatorPanel.this.tooltip(List.of(Text.literal("Choose another Pokémon")), mouseX, mouseY);
         }

         if (onMarker) {
            context.fill(this.markerX, this.markerY, this.markerX + this.markerWidth, this.markerY + 12, 0x30FFFFFF);
            PotCalculatorPanel.this.tooltip(
               shiny
                  ? List.of(
                     Text.literal("Shiny priority: on").formatted(Formatting.GOLD),
                     Text.literal("Rates count shiny spawns only.").formatted(Formatting.GRAY),
                     Text.literal("Click to turn off").formatted(Formatting.DARK_GRAY)
                  )
                  : List.of(
                     Text.literal("Shiny priority: off"),
                     Text.literal("Click to rank by shiny spawns").formatted(Formatting.DARK_GRAY)
                  ),
               mouseX,
               mouseY
            );
         }

         context.drawText(text, marker, this.markerX + 2, y + 6, shiny ? 0xFFAA00 : 0x6B6B6B, false);

         int rowsTop = y + HEADER_HEIGHT;
         if (STATE.calculating) {
            context.drawText(text, "Calculating…", x + 2, rowsTop + 4, TEXT, false);
            return;
         }

         if (STATE.message != null) {
            this.drawWrapped(context, STATE.message, x + 2, rowsTop + 4);
            return;
         }

         int pages = Math.max(1, (STATE.rows.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
         STATE.resultPage = Math.min(STATE.resultPage, pages - 1);
         Map<Item, Integer> owned = PotFiller.ownedCounts(PotCalculatorPanel.this.screen.getScreenHandler());
         for (int i = 0; i < ROWS_PER_PAGE; i++) {
            int index = STATE.resultPage * ROWS_PER_PAGE + i;
            if (index >= STATE.rows.size()) {
               break;
            }

            this.renderRow(context, STATE.rows.get(index), index, x, rowsTop + i * ROW_HEIGHT, innerWidth, mouseX, mouseY, owned);
         }

         this.renderPager(context, mouseX, mouseY, STATE.resultPage, pages);
      }

      /** The held rod left of the ✦, glinting when enchanted, washed out when there is none. Returns whether hovered. */
      private boolean renderRod(DrawContext context, int mouseX, int mouseY, int y) {
         BaitRecipe.RodSetup rod = HeldRodReader.read(PotCalculatorPanel.this.client);
         ItemStack icon = stack(rod.rodId() == null ? BestBaitOptimizer.DEFAULT_ROD_ID : rod.rodId());
         if (rod.lure() > 0 || rod.luckOfTheSea() > 0) {
            icon = icon.copy();
            icon.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
         }

         int iconY = y + 3;
         context.drawItem(icon, this.rodX, iconY);
         if (rod.rodId() == null) {
            context.fill(RenderLayer.getGuiGhostRecipeOverlay(), this.rodX, iconY, this.rodX + 16, iconY + 16, 0x80373737);
         }

         boolean hovered = hit(mouseX, mouseY, this.rodX, iconY, 16, 16);
         if (hovered) {
            PotCalculatorPanel.this.tooltip(
               rod.rodId() == null
                  ? List.of(
                     Text.literal("No Poké Rod in your hotbar"),
                     Text.literal("Odds assume a Poké Rod with no enchantments.").formatted(Formatting.GRAY)
                  )
                  : List.of(
                     Text.literal(rodName(rod.rodId())),
                     Text.literal(enchantmentText(rod)).formatted(Formatting.GRAY),
                     Text.literal("Odds use this rod from your hotbar.").formatted(Formatting.DARK_GRAY)
                  ),
               mouseX,
               mouseY
            );
         }

         return hovered;
      }

      private List<Text> formTooltip(List<FormChoice> forms, FormChoice current) {
         List<Text> lines = new ArrayList<>();
         lines.add(Text.literal("Form"));
         for (FormChoice form : forms) {
            lines.add(form == current
               ? Text.literal("▶ " + form.label()).formatted(Formatting.WHITE)
               : Text.literal("   " + form.label()).formatted(Formatting.GRAY));
         }

         lines.add(Text.literal("Click for next · Right-click for previous").formatted(Formatting.DARK_GRAY));
         return lines;
      }

      private void renderRow(DrawContext context, Row row, int index, int x, int y, int width, int mouseX, int mouseY, Map<Item, Integer> owned) {
         TextRenderer text = PotCalculatorPanel.this.client.textRenderer;
         boolean hovered = hit(mouseX, mouseY, x, y, width, ROW_HEIGHT - 1);
         if (index == STATE.selectedRow) {
            context.fill(x - 1, y - 1, x + width + 1, y + ROW_HEIGHT - 1, 0x40FFFFFF);
            context.drawBorder(x - 1, y - 1, width + 2, ROW_HEIGHT, 0xFFFFFFFF);
         } else if (hovered) {
            context.fill(x - 1, y - 1, x + width + 1, y + ROW_HEIGHT - 1, 0x20FFFFFF);
         }

         ItemStack hoveredItem = ItemStack.EMPTY;
         List<Seasoning> items = row.ingredients();
         List<String> missing = new ArrayList<>();
         Map<Item, Integer> left = new HashMap<>(owned);
         for (int i = 0; i < Math.min(3, items.size()); i++) {
            ItemStack stack = stack(items.get(i).itemId());
            int itemX = x + i * 17;
            // Two of the same seasoning need two items, so each one takes from what's left.
            if (!stack.isEmpty() && left.merge(stack.getItem(), -1, Integer::sum) < 0) {
               // The recipe book's red "can't craft" slot, behind the item.
               context.fill(itemX, y + 1, itemX + 16, y + 17, 0x80FF0000);
               missing.add(stack.getName().getString());
            }

            context.drawItem(stack, itemX, y + 1);
            if (hit(mouseX, mouseY, itemX, y + 1, 16, 16)) {
               hoveredItem = stack;
            }
         }

         if (items.isEmpty()) {
            context.drawItem(stack("cobblemon:poke_rod"), x, y + 1);
         }

         int textX = x + 53;
         int textWidth = width - 53;
         if (row.structure() != null) {
            Structure structure = row.structure();
            int others = structure.names().size() - 1;
            String more = others > 0 ? " +" + others : "";
            String name = PotCalculatorPanel.this.trim(structure.names().get(0), textWidth - text.getWidth(more));
            context.drawText(text, name, textX, y + 1, TEXT, false);
            if (others > 0) {
               context.drawText(text, more, textX + text.getWidth(name), y + 1, TEXT_DIM, false);
            }

            String chance = structure.estimate() == null ? "chance varies" : "~" + percent(structure.estimate().typicalChance()) + " inside";
            context.drawText(text, PotCalculatorPanel.this.trim(chance, textWidth), textX, y + 10, TEXT_DIM, false);
         } else {
            Place best = row.places().get(0);
            int others = row.places().size() - 1;
            String more = others > 0 ? " +" + others : "";
            String biome = PotCalculatorPanel.this.trim(BiomeCatalog.friendlyName(best.biomeId()), textWidth - text.getWidth(more));
            context.drawText(text, biome, textX, y + 1, TEXT, false);
            if (others > 0) {
               context.drawText(text, more, textX + text.getWidth(biome), y + 1, TEXT_DIM, false);
            }

            String detail = (row.cooked() ? "" : items.isEmpty() ? "empty hook · " : "on rod · ") + shortRate(best.perHour());
            context.drawText(text, PotCalculatorPanel.this.trim(detail, textWidth), textX, y + 10, TEXT_DIM, false);
         }

         if (!hoveredItem.isEmpty()) {
            PotCalculatorPanel.this.itemTooltip(hoveredItem, mouseX, mouseY);
         } else if (hovered) {
            PotCalculatorPanel.this.tooltip(this.rowTooltip(row, missing), mouseX, mouseY);
         }
      }

      private List<Text> rowTooltip(Row row, List<String> missing) {
         List<Text> lines = new ArrayList<>();
         if (row.structure() != null) {
            lines.add(Text.literal("Place the snack inside:"));
            for (String name : row.structure().names()) {
               lines.add(Text.literal("  " + name).formatted(Formatting.GRAY));
            }

            StructureEstimateOptimizer.Result estimate = row.structure().estimate();
            lines.add(Text.literal(
               estimate == null
                  ? "Chance varies by location."
                  : Math.abs(estimate.highChance() - estimate.lowChance()) < 0.00005
                     ? "About " + percent(estimate.typicalChance()) + " per attempt (estimate)"
                     : percent(estimate.lowChance()) + "–" + percent(estimate.highChance()) + " per attempt (estimate)"
            ).formatted(Formatting.GRAY));
         }

         BaitRecipe.RodSetup held = HeldRodReader.read(PotCalculatorPanel.this.client);
         int shown = Math.min(row.places().size(), 8);
         for (int i = 0; i < shown; i++) {
            Place place = row.places().get(i);
            net.minecraft.text.MutableText line = Text.literal(BiomeCatalog.friendlyName(place.biomeId()))
               .append(Text.literal("  " + shortRate(place.perHour())).formatted(Formatting.GRAY));
            String need = rodNeed(place.rod(), held);
            if (need != null) {
               line.append(Text.literal("  " + need).formatted(Formatting.RED));
            }

            lines.add(line);
         }

         if (row.places().size() > shown) {
            lines.add(Text.literal("and " + (row.places().size() - shown) + " more biomes").formatted(Formatting.GRAY));
         }

         if (!missing.isEmpty()) {
            lines.add(Text.literal("Missing: " + String.join(", ", missing)).formatted(Formatting.RED));
         }

         if (!row.cooked()) {
            lines.add(Text.literal(row.ingredients().isEmpty() ? "Fish with nothing on the hook." : "Put it straight on the Poké Rod; no cooking.").formatted(Formatting.GRAY));
         } else {
            lines.add(Text.literal("Click to fill the pot · Shift-click to fill as many as fit").formatted(Formatting.DARK_GRAY));
         }

         return lines;
      }

      private void renderPager(DrawContext context, int mouseX, int mouseY, int page, int pages) {
         if (pages <= 1) {
            return;
         }

         int left = this.left();
         int top = this.top();
         if (page > 0) {
            boolean hovered = hit(mouseX, mouseY, left + 38, top + 137, 12, 17);
            context.drawGuiTexture(hovered ? PAGE_BACKWARD_HOVER : PAGE_BACKWARD, left + 38, top + 137, 12, 17);
         }

         if (page < pages - 1) {
            boolean hovered = hit(mouseX, mouseY, left + 93, top + 137, 12, 17);
            context.drawGuiTexture(hovered ? PAGE_FORWARD_HOVER : PAGE_FORWARD, left + 93, top + 137, 12, 17);
         }

         TextRenderer text = PotCalculatorPanel.this.client.textRenderer;
         String label = (page + 1) + "/" + pages;
         context.drawText(text, label, left + 73 - text.getWidth(label) / 2, top + 141, 0xFFFFFFFF, false);
      }

      private void drawWrapped(DrawContext context, String message, int x, int y) {
         TextRenderer text = PotCalculatorPanel.this.client.textRenderer;
         for (OrderedText line : text.wrapLines(Text.literal(message), GRID_COLUMNS * CELL - 4)) {
            context.drawText(text, line, x, y, TEXT, false);
            y += 10;
         }
      }

      @Override
      public boolean mouseClicked(double mouseX, double mouseY, int button) {
         if (!this.visible || !this.isMouseOver(mouseX, mouseY) || PotCalculatorPanel.this.searchField.isMouseOver(mouseX, mouseY)) {
            return false;
         }

         if (button == 0) {
            this.click((int)mouseX, (int)mouseY);
         } else if (button == 1 && !listMode() && this.onForm((int)mouseX, (int)mouseY)) {
            playClick();
            PotCalculatorPanel.this.cycleForm(STATE.forms, -1);
         }

         return true;
      }

      @Override
      public boolean mouseReleased(double mouseX, double mouseY, int button) {
         return this.visible && this.isMouseOver(mouseX, mouseY);
      }

      @Override
      public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
         if (!this.visible || !this.isMouseOver(mouseX, mouseY) || verticalAmount == 0.0) {
            return false;
         }

         this.turnPage(verticalAmount < 0.0 ? 1 : -1);
         return true;
      }

      private void click(int mouseX, int mouseY) {
         int left = this.left();
         int top = this.top();
         for (int i = 0; i < 2; i++) {
            if (hit(mouseX, mouseY, left - 30, top + 3 + i * TAB_HEIGHT, TAB_WIDTH - 5, TAB_HEIGHT)) {
               playClick();
               PotCalculatorPanel.this.switchTab(i == 1);
               return;
            }
         }

         if (hit(mouseX, mouseY, left + 110, top + 12, 26, 16)) {
            playClick();
            MenuStateStore.setOnlyOwnedIngredients(!MenuStateStore.onlyOwnedIngredients());
            if (STATE.speciesKey != null) {
               PotCalculatorPanel.this.calculate();
            }

            return;
         }

         if (hit(mouseX, mouseY, left + 38, top + 137, 12, 17)) {
            playClick();
            this.turnPage(-1);
            return;
         }

         if (hit(mouseX, mouseY, left + 93, top + 137, 12, 17)) {
            playClick();
            this.turnPage(1);
            return;
         }

         int x = left + 11;
         int y = top + 31;
         if (listMode()) {
            if (hit(mouseX, mouseY, x, y, GRID_COLUMNS * CELL, GRID_ROWS * CELL)) {
               int index = STATE.listPage * GRID_COLUMNS * GRID_ROWS + (mouseY - y) / CELL * GRID_COLUMNS + (mouseX - x) / CELL;
               List<SpeciesInfo> species = visibleSpecies();
               if (index < species.size()) {
                  playClick();
                  PotCalculatorPanel.this.selectSpecies(species.get(index));
               }
            }

            return;
         }

         if (hit(mouseX, mouseY, this.markerX, this.markerY, this.markerWidth, 12)) {
            playClick();
            MenuStateStore.setMaximizeShinyChance(!MenuStateStore.maximizeShinyChance());
            PotCalculatorPanel.this.calculate();
            return;
         }

         if (hit(mouseX, mouseY, this.rodX, y + 3, 16, 16)) {
            // Tooltip only.
            return;
         }

         if (this.onForm(mouseX, mouseY)) {
            playClick();
            PotCalculatorPanel.this.cycleForm(STATE.forms, 1);
            return;
         }

         if (hit(mouseX, mouseY, x, y, GRID_COLUMNS * CELL, HEADER_HEIGHT - 2)) {
            playClick();
            STATE.browsing = true;
            PotCalculatorPanel.this.screen.setFocused(PotCalculatorPanel.this.searchField);
            PotCalculatorPanel.this.searchField.setFocused(true);
            return;
         }

         int rowsTop = y + HEADER_HEIGHT;
         if (!STATE.calculating && hit(mouseX, mouseY, x, rowsTop, GRID_COLUMNS * CELL, ROWS_PER_PAGE * ROW_HEIGHT)) {
            int index = STATE.resultPage * ROWS_PER_PAGE + (mouseY - rowsTop) / ROW_HEIGHT;
            if (index < STATE.rows.size()) {
               playClick();
               STATE.selectedRow = index;
               Row row = STATE.rows.get(index);
               if (row.cooked()) {
                  // Like the recipe book: a click places one batch, shift-click as many as fit. Whatever can't be
                  // placed stays as ghost items.
                  PotFiller.fill(
                     PotCalculatorPanel.this.client,
                     PotCalculatorPanel.this.screen,
                     STATE.baitTab,
                     row.ingredients().stream().map(Seasoning::itemId).toList(),
                     net.minecraft.client.gui.screen.Screen.hasShiftDown()
                  );
               }
            }
         }
      }

      /** The form line under the name; {@link #formX} is reset every frame when there is none. */
      private boolean onForm(int mouseX, int mouseY) {
         return !STATE.forms.isEmpty() && hit(mouseX, mouseY, this.formX, this.top() + 31 + 10, this.formWidth, 11);
      }

      private void turnPage(int step) {
         if (listMode()) {
            int pages = Math.max(1, (visibleSpecies().size() + GRID_COLUMNS * GRID_ROWS - 1) / (GRID_COLUMNS * GRID_ROWS));
            STATE.listPage = Math.max(0, Math.min(pages - 1, STATE.listPage + step));
         } else {
            int pages = Math.max(1, (STATE.rows.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
            STATE.resultPage = Math.max(0, Math.min(pages - 1, STATE.resultPage + step));
         }
      }

      @Override
      public void playDownSound(net.minecraft.client.sound.SoundManager soundManager) {
      }

      @Override
      protected void appendClickableNarrations(NarrationMessageBuilder builder) {
         this.appendDefaultNarrations(builder);
      }
   }

   private void tooltip(List<Text> lines, int mouseX, int mouseY) {
      this.pendingTooltip = lines;
      this.tooltipX = mouseX;
      this.tooltipY = mouseY;
   }

   private void itemTooltip(ItemStack stack, int mouseX, int mouseY) {
      this.pendingItemTooltip = stack;
      this.tooltipX = mouseX;
      this.tooltipY = mouseY;
   }

   private static boolean hit(double mouseX, double mouseY, int x, int y, int width, int height) {
      return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
   }
}
