package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Pokémon browser in a window the calculator's size: search, sort, filters, favorites and the icon grid. */
public final class PokemonPickerScreen extends FittedScreen {
   private static final int CELL_SIZE = 48;
   private static final int CELL_GAP = 2;
   private static final int ICON_PADDING = 2;
   private static final int LABEL_HEIGHT = 10;
   private static final int REGION_HEADER_HEIGHT = 20;
   private static final int WINDOW_PADDING = GuiPanels.WINDOW_PADDING;
   /** Space between the grid inset's edge and the cells inside it. */
   private static final int INSET_MARGIN = 3;
   private static final int BACK_WIDTH = 56;
   private static final int BACK_HEIGHT = 18;
   private final Screen parent;
   private final SpeciesInfo selected;
   private final MinimapSpriteResolver.SpriteRef selectedSprite;
   private final Consumer<SpeciesInfo> onPicked;
   private final Predicate<SpeciesInfo> speciesFilter;
   private TextFieldWidget searchField;
   private ButtonWidget sortButton;
   private ButtonWidget namesButton;
   private ButtonWidget formsButton;
   private ButtonWidget regionButton;
   private ButtonWidget favoritesButton;
   private PokemonSortMode sortMode = PokemonSortMode.POKEDEX;
   private PokemonFavoriteMode favoriteMode = PokemonFavoriteMode.OFF;
   private boolean namesShown;
   private boolean formsOnly;
   private boolean regionGrouped;
   private boolean sortMenuOpen;
   private final boolean spritesCycle;
   private Set<String> selectableFormKeys;
   private List<SpeciesInfo> filtered = List.of();
   private List<LayoutRow> layoutRows = List.of();
   private final List<RenderedCell> renderedCells = new ArrayList<>();
   private int windowX;
   private int windowY;
   private int windowWidth;
   private int windowHeight;
   private int insetX;
   private int insetY;
   private int insetWidth;
   private int insetHeight;
   private int gridX;
   private int gridTop;
   private int gridBottom;
   private int gridWidth;
   private int columns = 1;
   private int searchClearX;
   private int searchClearY;
   private int searchClearSize;
   private double scrollPixels;
   private double scrollTarget;
   private long lastScrollNanos;
   private boolean draggingScrollbar;
   private String searchText = "";

   /**
    * @param selected the Pokémon picked now, highlighted in the grid; may be null
    * @param selectedSprite the sprite to show for {@code selected}, e.g. its chosen form; null uses the default sprite
    * @param onPicked called with the clicked Pokémon before this screen returns to {@code parent}
    */
   public PokemonPickerScreen(Screen parent, SpeciesInfo selected, MinimapSpriteResolver.SpriteRef selectedSprite, Consumer<SpeciesInfo> onPicked) {
      this(parent, selected, selectedSprite, onPicked, species -> true);
   }

   /** @param speciesFilter which Pokémon the grid may list at all, e.g. only those that can be fished */
   public PokemonPickerScreen(
      Screen parent, SpeciesInfo selected, MinimapSpriteResolver.SpriteRef selectedSprite, Consumer<SpeciesInfo> onPicked, Predicate<SpeciesInfo> speciesFilter
   ) {
      super(Text.literal("Select Pokémon"));
      this.speciesFilter = speciesFilter;
      this.parent = parent;
      this.selected = selected;
      this.selectedSprite = selectedSprite;
      this.onPicked = onPicked;
      this.spritesCycle = MenuStateStore.cyclePokemonSprites();
      MenuStateStore.BrowserPreferences preferences = MenuStateStore.browserPreferences();

      try {
         this.sortMode = PokemonSortMode.valueOf(preferences.pokemonSortMode());
      } catch (IllegalArgumentException | NullPointerException error) {
         this.sortMode = PokemonSortMode.POKEDEX;
      }

      this.namesShown = preferences.pokemonNamesShown();
      this.formsOnly = preferences.pokemonFormsOnly();
      this.regionGrouped = preferences.pokemonRegionGrouped();
   }

   @Override
   protected int minLayoutWidth() {
      // The toolbar at its narrowest (80-wide search, sort, four toggles), inside the window's padding and margin.
      return minWidthWithParent(this.parent, 80 + 68 + 4 * 20 + 5 * 4 + 2 * WINDOW_PADDING + 2 * GuiPanels.WINDOW_MARGIN);
   }

   @Override
   protected int minLayoutHeight() {
      return minHeightWithParent(this.parent, 200);
   }

   @Override
   protected void initLayout() {
      if (this.searchField != null) {
         this.searchText = this.searchField.getText();
      }

      // The calculator's window: same width, height and top edge, so switching screens does not move it. Title, then
      // the toolbar, then the grid in a dark inset, then Back at the bottom right.
      this.windowWidth = GuiPanels.maxWindowWidth(this.width);
      this.windowHeight = GuiPanels.windowHeight(this.height);
      this.windowX = (this.width - this.windowWidth) / 2;
      this.windowY = GuiPanels.windowY(this.height, this.windowHeight);
      int contentX = this.windowX + WINDOW_PADDING;
      int innerWidth = this.windowWidth - 2 * WINDOW_PADDING;
      int toolbarY = this.windowY + GuiPanels.CONTENT_OFFSET;
      int bottomRowY = this.windowY + this.windowHeight - WINDOW_PADDING - BACK_HEIGHT;
      this.insetX = contentX;
      this.insetY = toolbarY + 20 + 4;
      this.insetWidth = innerWidth;
      this.insetHeight = bottomRowY - 4 - this.insetY;
      int boxWidth = innerWidth - 2 * INSET_MARGIN;
      int scrollbarSpace = 7;
      int usableGridWidth = Math.max(CELL_SIZE, boxWidth - scrollbarSpace);
      this.columns = Math.max(1, (usableGridWidth + CELL_GAP) / (CELL_SIZE + CELL_GAP));
      this.gridWidth = this.columns * (CELL_SIZE + CELL_GAP) - CELL_GAP;
      this.gridX = contentX + INSET_MARGIN + (boxWidth - this.gridWidth - scrollbarSpace) / 2;
      byte sortWidth = 68;
      byte toggleWidth = 20;
      byte gap = 4;
      int searchWidth = Math.max(80, innerWidth - sortWidth - toggleWidth * 4 - gap * 5);
      this.searchField = new TextFieldWidget(this.textRenderer, contentX, toolbarY, searchWidth, 20, Text.literal("Search Pokémon"));
      this.searchField.setMaxLength(100);
      this.searchField.setPlaceholder(Text.literal("Search Pokémon..."));
      this.searchField.setText(this.searchText);
      this.searchField.setChangedListener(text -> {
         this.searchText = text;
         this.resetScroll();
         this.rebuildFilter();
      });
      this.addDrawableChild(this.searchField);
      this.searchClearSize = 16;
      this.searchClearX = contentX + searchWidth - this.searchClearSize - 2;
      this.searchClearY = toolbarY + 2;
      int sortX = contentX + searchWidth + gap;
      this.sortButton = this.addDrawableChild(
         ButtonWidget.builder(Text.empty(), button -> this.sortMenuOpen = !this.sortMenuOpen).dimensions(sortX, toolbarY, sortWidth, 20).build()
      );
      int namesX = sortX + sortWidth + gap;
      this.namesButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("N"), button -> {
         this.namesShown = !this.namesShown;
         this.savePreferences();
      }).dimensions(namesX, toolbarY, toggleWidth, 20).build());
      int formsX = namesX + toggleWidth + gap;
      this.formsButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("F"), button -> {
         this.formsOnly = !this.formsOnly;
         this.savePreferences();
         this.resetScroll();
         this.rebuildFilter();
      }).dimensions(formsX, toolbarY, toggleWidth, 20).build());
      int regionX = formsX + toggleWidth + gap;
      this.regionButton = this.addDrawableChild(ButtonWidget.builder(Text.literal("R"), button -> {
         this.regionGrouped = !this.regionGrouped;
         this.savePreferences();
         this.resetScroll();
         this.rebuildFilter();
      }).dimensions(regionX, toolbarY, toggleWidth, 20).build());
      int favoritesX = regionX + toggleWidth + gap;
      this.favoritesButton = this.addDrawableChild(ButtonWidget.builder(Text.empty(), button -> {
         this.favoriteMode = this.favoriteMode.next();
         this.resetScroll();
         this.rebuildFilter();
      }).dimensions(favoritesX, toolbarY, toggleWidth, 20).build());
      this.gridTop = this.insetY + INSET_MARGIN;
      this.gridBottom = Math.max(this.gridTop + CELL_SIZE, this.insetY + this.insetHeight - INSET_MARGIN);
      this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Back"), button -> this.close())
            .dimensions(this.windowX + this.windowWidth - WINDOW_PADDING - BACK_WIDTH, bottomRowY, BACK_WIDTH, BACK_HEIGHT)
            .build()
      );
      this.rebuildFilter();
      this.setInitialFocus(this.searchField);
   }

   /** The blurred background, then the window panel and the grid's inset, under the widgets. */
   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
      super.renderBackground(context, mouseX, mouseY, delta);
      GuiPanels.drawPanel(context, this.windowX, this.windowY, this.windowWidth, this.windowHeight);
      GuiPanels.drawInset(context, this.insetX, this.insetY, this.insetWidth, this.insetHeight, GuiPanels.DARK_INSET_COLOR);
   }

   private void savePreferences() {
      MenuStateStore.setBrowserPreferences(this.sortMode.name(), this.namesShown, this.formsOnly, this.regionGrouped);
   }

   private void pick(SpeciesInfo species) {
      if (species != null) {
         MinecraftClient.getInstance().setScreen(this.parent);
         if (this.onPicked != null) {
            this.onPicked.accept(species);
         }
      }
   }

   @Override
   public void close() {
      this.savePreferences();
      MinecraftClient.getInstance().setScreen(this.parent);
   }

   @Override
   public boolean shouldPause() {
      return false;
   }

   private void rebuildFilter() {
      String query = SpeciesInfo.normalize(this.searchText);
      Set<String> favorites = MenuStateStore.favoritePokemonKeys();
      Set<String> formSpecies = this.formsOnly ? this.selectableFormKeys() : Set.of();
      List<ScoredPokemon> scored = new ArrayList<>();

      for (SpeciesInfo species : PerformanceWarmup.species()) {
         int score;
         if (this.speciesFilter.test(species)
            && (!this.formsOnly || formSpecies.contains(species.key()))
            && (this.favoriteMode != PokemonFavoriteMode.ONLY || favorites.contains(species.key()))
            && (score = query.isBlank() ? 0 : matchScore(species, query)) < 1000) {
            scored.add(new ScoredPokemon(species, score));
         }
      }

      Comparator<ScoredPokemon> comparator = Comparator.<ScoredPokemon>comparingInt(ScoredPokemon::score).thenComparing(ScoredPokemon::info, speciesComparator(this.sortMode));
      if (query.isBlank()) {
         comparator = Comparator.comparing(ScoredPokemon::info, speciesComparator(this.sortMode));
      }

      if (this.favoriteMode == PokemonFavoriteMode.FIRST) {
         comparator = Comparator.<ScoredPokemon>comparingInt(entry -> favorites.contains(entry.info().key()) ? 0 : 1).thenComparing(comparator);
      }

      if (this.regionGrouped) {
         comparator = Comparator.<ScoredPokemon>comparingInt(entry -> regionOrder(entry.info())).thenComparing(comparator);
      }

      this.filtered = scored.stream().sorted(comparator).map(ScoredPokemon::info).toList();
      this.rebuildLayoutRows();
      double maxScroll = this.maxScrollPixels();
      this.scrollTarget = Math.max(0.0, Math.min(maxScroll, this.scrollTarget));
      this.scrollPixels = Math.max(0.0, Math.min(maxScroll, this.scrollPixels));
   }

   private static Comparator<SpeciesInfo> speciesComparator(PokemonSortMode mode) {
      return switch (mode) {
         case POKEDEX -> Comparator.comparingInt(SpeciesInfo::nationalPokedexNumber).thenComparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER);
         case NAME_AZ -> Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER);
         case NAME_ZA -> Comparator.comparing(SpeciesInfo::displayName, String.CASE_INSENSITIVE_ORDER).reversed();
      };
   }

   private Set<String> selectableFormKeys() {
      if (this.selectableFormKeys == null) {
         Set<String> keys = new HashSet<>(DataIndex.get().selectableSpawnFormSpeciesKeys());
         keys.remove("spinda");
         this.selectableFormKeys = Set.copyOf(keys);
      }

      return this.selectableFormKeys;
   }

   private void rebuildLayoutRows() {
      List<LayoutRow> rows = new ArrayList<>();
      if (!this.regionGrouped) {
         this.appendPokemonRows(rows, this.filtered);
      } else {
         String region = null;
         List<SpeciesInfo> regionSpecies = new ArrayList<>();

         for (SpeciesInfo species : this.filtered) {
            String speciesRegion = regionFor(species);
            if (!Objects.equals(region, speciesRegion)) {
               if (region != null) {
                  rows.add(LayoutRow.header(region));
                  this.appendPokemonRows(rows, regionSpecies);
               }

               region = speciesRegion;
               regionSpecies = new ArrayList<>();
            }

            regionSpecies.add(species);
         }

         if (region != null) {
            rows.add(LayoutRow.header(region));
            this.appendPokemonRows(rows, regionSpecies);
         }
      }

      this.layoutRows = List.copyOf(rows);
   }

   private void appendPokemonRows(List<LayoutRow> rows, List<SpeciesInfo> species) {
      for (int start = 0; start < species.size(); start += this.columns) {
         rows.add(LayoutRow.pokemon(species.subList(start, Math.min(start + this.columns, species.size())), CELL_SIZE + CELL_GAP));
      }
   }

   private int totalContentHeight() {
      return this.layoutRows.stream().mapToInt(LayoutRow::height).sum();
   }

   private int maxScrollPixels() {
      int viewport = Math.max(1, this.gridBottom - this.gridTop);
      return Math.max(0, this.totalContentHeight() - viewport);
   }

   private void resetScroll() {
      this.scrollPixels = 0.0;
      this.scrollTarget = 0.0;
      this.lastScrollNanos = 0L;
   }

   private void animateScroll() {
      int maxScroll = this.maxScrollPixels();
      this.scrollTarget = Math.max(0.0, Math.min(maxScroll, this.scrollTarget));
      long now = System.nanoTime();
      if (this.lastScrollNanos == 0L) {
         this.lastScrollNanos = now;
      }

      double elapsedSeconds = Math.min(0.05, Math.max(0.0, (now - this.lastScrollNanos) / 1.0E9));
      this.lastScrollNanos = now;
      double ease = 1.0 - Math.exp(-14.0 * elapsedSeconds);
      this.scrollPixels = this.scrollPixels + (this.scrollTarget - this.scrollPixels) * ease;
      if (Math.abs(this.scrollTarget - this.scrollPixels) < 0.1) {
         this.scrollPixels = this.scrollTarget;
      }

      this.scrollPixels = Math.max(0.0, Math.min(maxScroll, this.scrollPixels));
   }

   private boolean onScrollbar(double mouseX, double mouseY) {
      int barX = this.gridX + this.gridWidth + 2;
      return mouseX >= barX && mouseX <= barX + 4 && mouseY >= this.gridTop && mouseY <= this.gridBottom;
   }

   private int thumbHeight() {
      int trackHeight = Math.max(1, this.gridBottom - this.gridTop);
      int total = this.totalContentHeight();
      return total <= 0 ? trackHeight : Math.max(16, Math.min(trackHeight, (int)Math.round(trackHeight * ((double)trackHeight / total))));
   }

   private void setScrollFromMouse(double mouseY) {
      int maxScroll = this.maxScrollPixels();
      if (maxScroll > 0) {
         int trackHeight = Math.max(1, this.gridBottom - this.gridTop);
         int thumbHeight = this.thumbHeight();
         double travel = Math.max(1, trackHeight - thumbHeight);
         double fraction = (mouseY - this.gridTop - thumbHeight / 2.0) / travel;
         this.scrollPixels = Math.max(0.0, Math.min(1.0, fraction)) * maxScroll;
         this.scrollTarget = this.scrollPixels;
      }
   }

   private static int matchScore(SpeciesInfo species, String query) {
      String name = SpeciesInfo.normalize(species.displayName());
      String key = SpeciesInfo.normalize(species.key());
      if (name.equals(query) || key.equals(query)) {
         return 0;
      }

      if (name.startsWith(query) || key.startsWith(query)) {
         return 10 + Math.min(name.length(), key.length()) - query.length();
      }

      int nameIndex = name.indexOf(query);
      int keyIndex = key.indexOf(query);
      int matchIndex = nameIndex >= 0 ? nameIndex : keyIndex;
      if (matchIndex >= 0) {
         return 100 + matchIndex;
      }

      if (query.length() >= 3) {
         int distance = Math.min(levenshtein(query, name), levenshtein(query, key));
         int maxDistance = query.length() <= 5 ? 2 : 3;
         if (distance <= maxDistance) {
            return 300 + distance * 20 + Math.abs(name.length() - query.length());
         }
      }

      return 1000;
   }

   private static int levenshtein(String left, String right) {
      int[] previous = new int[right.length() + 1];
      int[] current = new int[right.length() + 1];

      for (int column = 0; column <= right.length(); column++) {
         previous[column] = column;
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

   /** The name under the tile's icon, or {@code null} when names are hidden and the icon fills the tile. */
   private String tileLabel(SpeciesInfo species) {
      return this.namesShown ? species.displayName() : null;
   }

   static String regionFor(SpeciesInfo species) {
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

   @Override
   protected boolean onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (mouseX >= this.gridX
         && mouseX <= this.gridX + this.gridWidth + 6
         && mouseY >= this.gridTop
         && mouseY <= this.gridBottom
         && verticalAmount != 0.0
         && this.maxScrollPixels() > 0) {
         this.scrollTarget = Math.max(0.0, Math.min(this.maxScrollPixels(), this.scrollTarget - verticalAmount * 42.0));
         return true;
      }

      return super.onMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
   }

   @Override
   protected boolean onMouseClicked(double mouseX, double mouseY, int button) {
      if (button == 0) {
         if (this.searchClearVisible() && this.insideSearchClear(mouseX, mouseY)) {
            this.searchField.setText("");
            this.sortMenuOpen = false;
            return true;
         }

         if (this.sortMenuOpen) {
            if (this.handleSortMenuClick(mouseX, mouseY)) {
               return true;
            }

            if (!isInsideButton(this.sortButton, mouseX, mouseY)) {
               this.sortMenuOpen = false;
               return true;
            }
         }

         if (mouseY >= this.gridTop && mouseY < this.gridBottom) {
            for (RenderedCell cell : this.renderedCells) {
               if (cell.contains(mouseX, mouseY)) {
                  if (cell.isOnStar(mouseX, mouseY)) {
                     MenuStateStore.toggleFavoritePokemon(cell.info().key());
                     this.rebuildFilter();
                  } else {
                     this.pick(cell.info());
                  }

                  return true;
               }
            }
         }

         if (this.onScrollbar(mouseX, mouseY) && this.maxScrollPixels() > 0) {
            this.draggingScrollbar = true;
            this.setScrollFromMouse(mouseY);
            return true;
         }
      }

      boolean handled = super.onMouseClicked(mouseX, mouseY, button);
      if (button == 0 && this.getFocused() instanceof ButtonWidget) {
         this.setFocused((Element)this.searchField);
      }

      return handled;
   }

   @Override
   protected boolean onMouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      if (button == 0 && this.draggingScrollbar) {
         this.setScrollFromMouse(mouseY);
         return true;
      }

      return super.onMouseDragged(mouseX, mouseY, button, deltaX, deltaY);
   }

   @Override
   protected boolean onMouseReleased(double mouseX, double mouseY, int button) {
      if (button == 0 && this.draggingScrollbar) {
         this.draggingScrollbar = false;
         return true;
      }

      return super.onMouseReleased(mouseX, mouseY, button);
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if ((keyCode == 257 || keyCode == 335) && this.searchField != null && this.searchField.isFocused() && !this.filtered.isEmpty()) {
         this.pick(this.filtered.get(0));
         return true;
      }

      if (keyCode == 256 && this.sortMenuOpen) {
         this.sortMenuOpen = false;
         return true;
      }

      return super.keyPressed(keyCode, scanCode, modifiers);
   }

   @Override
   protected void renderLayout(DrawContext context, int mouseX, int mouseY, float delta) {
      this.animateScroll();
      this.renderWidgets(context, mouseX, mouseY, delta);
      context.drawText(this.textRenderer, this.title, this.windowX + WINDOW_PADDING, this.windowY + GuiPanels.TITLE_OFFSET, GuiPanels.PANEL_TEXT_COLOR, false);
      if (this.sortButton != null) {
         this.sortButton.setMessage(Text.literal(this.sortMode.label + " ▾"));
      }

      this.renderToggleHighlights(context);
      this.renderSearchClear(context, mouseX, mouseY);
      RenderedCell hovered = this.renderGrid(context, mouseX, mouseY);
      if (this.filtered.isEmpty()) {
         context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("No Pokémon match."), this.gridX + this.gridWidth / 2, this.gridTop + 12, 10526880);
      }

      this.renderSortDropdown(context, mouseX, mouseY);
      if (hovered != null && !this.sortMenuOpen) {
         List<Text> tooltip = new ArrayList<>();
         tooltip.add(Text.literal(hovered.info().displayName()));
         if (hovered.info().nationalPokedexNumber() != Integer.MAX_VALUE) {
            tooltip.add(Text.literal(String.format(Locale.ROOT, "#%03d", hovered.info().nationalPokedexNumber())));
         }

         tooltip.add(Text.literal(MenuStateStore.isFavoritePokemon(hovered.info().key()) ? "★ Favorite" : "☆ Click star to favorite"));
         context.drawTooltip(this.textRenderer, tooltip, mouseX, mouseY);
      } else if (!this.sortMenuOpen) {
         this.renderToolbarTooltip(context, mouseX, mouseY);
      }
   }

   private RenderedCell renderGrid(DrawContext context, int mouseX, int mouseY) {
      this.renderedCells.clear();
      RenderedCell hovered = null;
      int rowY = this.gridTop - (int)Math.round(this.scrollPixels);
      this.enableLayoutScissor(context, this.gridX, this.gridTop, this.gridX + this.gridWidth, this.gridBottom);

      try {
         for (LayoutRow row : this.layoutRows) {
            if (rowY + row.height() > this.gridTop && rowY < this.gridBottom) {
               if (row.header() != null) {
                  context.drawTextWithShadow(this.textRenderer, Text.literal(row.header()), this.gridX + 4, rowY + 5, -921103);
                  int ruleY = rowY + REGION_HEADER_HEIGHT - 3;
                  context.fill(this.gridX + 4, ruleY, this.gridX + this.gridWidth - 4, ruleY + 1, 1888121487);
               } else {
                  for (int i = 0; i < row.pokemon().size(); i++) {
                     RenderedCell cell = new RenderedCell(row.pokemon().get(i), this.gridX + i * (CELL_SIZE + CELL_GAP), rowY, CELL_SIZE, CELL_SIZE);
                     this.renderedCells.add(cell);
                     boolean cellHovered = mouseY >= this.gridTop && mouseY < this.gridBottom && cell.contains(mouseX, mouseY);
                     if (cellHovered) {
                        hovered = cell;
                     }

                     this.renderTile(context, cell, cellHovered);
                  }
               }
            }

            rowY += row.height();
         }
      } finally {
         context.disableScissor();
      }

      int barX = this.gridX + this.gridWidth + 2;
      context.fill(barX, this.gridTop, barX + 4, this.gridBottom, 1345664309);
      int maxScroll = this.maxScrollPixels();
      if (maxScroll > 0) {
         int trackHeight = this.gridBottom - this.gridTop;
         int thumbHeight = this.thumbHeight();
         int thumbY = this.gridTop + (int)Math.round((trackHeight - thumbHeight) * (this.scrollPixels / maxScroll));
         context.fill(barX, thumbY, barX + 4, thumbY + thumbHeight, this.draggingScrollbar ? -1644826 : -4671304);
      }

      return hovered;
   }

   private void renderTile(DrawContext context, RenderedCell cell, boolean hovered) {
      int x = cell.x();
      int y = cell.y();
      boolean isSelected = this.selected != null && this.selected.key().equals(cell.info().key());
      context.fill(x, y, x + cell.width(), y + cell.height(), hovered ? -797477001 : -1067491489);
      drawBorder(context, x, y, cell.width(), cell.height(), isSelected ? -171 : -4737097);
      String label = this.tileLabel(cell.info());
      int labelSpace = label == null ? 0 : LABEL_HEIGHT;
      int iconSize = Math.max(16, Math.min(cell.width(), cell.height() - labelSpace) - 2 * ICON_PADDING);
      int iconX = x + (cell.width() - iconSize) / 2;
      int iconY = y + (cell.height() - labelSpace - iconSize) / 2;
      MinimapSpriteResolver.SpriteRef spriteRef = isSelected && this.selectedSprite != null
         ? this.selectedSprite
         : MinimapSpriteResolver.spriteFor(cell.info(), this.spritesCycle);
      drawPokemonIcon(context, cell.info(), spriteRef, iconX, iconY, iconSize);
      if (label != null) {
         int labelColor = isSelected ? 16777045 : 16777215;
         drawFittedCenteredText(context, this.textRenderer, label, x + cell.width() / 2, y + cell.height() - LABEL_HEIGHT, Math.max(8, cell.width() - 4), labelColor);
      }

      boolean favorite = MenuStateStore.isFavoritePokemon(cell.info().key());
      context.drawTextWithShadow(this.textRenderer, favorite ? "★" : "☆", x + cell.width() - 8, y + 1, favorite ? 16777045 : 14211288);
   }

   /** Draws a Pokémon sprite, or its item icon when there is no sprite, in a {@code size}×{@code size} square. */
   static void drawPokemonIcon(DrawContext context, SpeciesInfo species, MinimapSpriteResolver.SpriteRef spriteRef, int x, int y, int size) {
      drawPokemonIcon(context, species, spriteRef, x, y, size, size);
   }

   /**
    * Draws a Pokémon sprite trimmed to its visible pixels and scaled to fit a {@code width}×{@code height} box, centered;
    * or its item icon when there is no sprite.
    */
   static void drawPokemonIcon(DrawContext context, SpeciesInfo species, MinimapSpriteResolver.SpriteRef spriteRef, int x, int y, int width, int height) {
      if (spriteRef != null) {
         MinimapSpriteResolver.useNearest(spriteRef);
         MinimapSpriteResolver.Bounds bounds = MinimapSpriteResolver.opaqueBounds(spriteRef);
         double scale = Math.min((double)width / bounds.width(), (double)height / bounds.height());
         int drawWidth = Math.max(1, (int)Math.round(bounds.width() * scale));
         int drawHeight = Math.max(1, (int)Math.round(bounds.height() * scale));
         context.drawTexture(
            spriteRef.texture(),
            x + (width - drawWidth) / 2,
            y + (height - drawHeight) / 2,
            drawWidth,
            drawHeight,
            bounds.u(),
            bounds.v(),
            bounds.width(),
            bounds.height(),
            spriteRef.textureWidth(),
            spriteRef.textureHeight()
         );
         return;
      }

      int size = Math.min(width, height);
      x += (width - size) / 2;
      y += (height - size) / 2;

      ItemStack icon = PokemonIconFactory.iconFor(species);
      if (!icon.isEmpty()) {
         float scale = Math.max(1.0F, size / 16.0F);
         context.getMatrices().push();

         try {
            context.getMatrices().translate(x, y, 0.0F);
            context.getMatrices().scale(scale, scale, 1.0F);
            context.drawItem(icon, 0, 0);
         } finally {
            context.getMatrices().pop();
         }
      }
   }

   static void drawFittedCenteredText(DrawContext context, net.minecraft.client.font.TextRenderer textRenderer, String text, int centerX, int y, int maxWidth, int color) {
      if (text == null || text.isBlank()) {
         return;
      }

      int textWidth = textRenderer.getWidth(text);
      if (textWidth <= maxWidth) {
         context.drawCenteredTextWithShadow(textRenderer, Text.literal(text), centerX, y, color);
         return;
      }

      float scale = Math.max(0.38F, (float)maxWidth / textWidth);
      context.getMatrices().push();
      context.getMatrices().translate(centerX, y, 0.0F);
      context.getMatrices().scale(scale, scale, 1.0F);
      context.drawCenteredTextWithShadow(textRenderer, Text.literal(text), 0, 0, color);
      context.getMatrices().pop();
   }

   private static void drawBorder(DrawContext context, int x, int y, int width, int height, int color) {
      context.fill(x, y, x + width, y + 1, color);
      context.fill(x, y + height - 1, x + width, y + height, color);
      context.fill(x, y, x + 1, y + height, color);
      context.fill(x + width - 1, y, x + width, y + height, color);
   }

   private void renderToggleHighlights(DrawContext context) {
      if (this.namesShown) {
         drawButtonBorder(context, this.namesButton, 0xFFE0B000);
      }

      if (this.formsOnly) {
         drawButtonBorder(context, this.formsButton, -43521);
      }

      if (this.regionGrouped) {
         drawButtonBorder(context, this.regionButton, -22016);
      }

      if (this.favoritesButton != null) {
         String star = this.favoriteMode == PokemonFavoriteMode.OFF ? "☆" : "★";
         int color = switch (this.favoriteMode) {
            case OFF -> 12105912;
            case FIRST -> 16777045;
            case ONLY -> 16755200;
         };
         context.drawCenteredTextWithShadow(
            this.textRenderer, Text.literal(star), this.favoritesButton.getX() + this.favoritesButton.getWidth() / 2, this.favoritesButton.getY() + 6, color
         );
      }
   }

   private static void drawButtonBorder(DrawContext context, ButtonWidget button, int color) {
      if (button != null) {
         drawBorder(context, button.getX(), button.getY(), button.getWidth(), button.getHeight(), color);
      }
   }

   private void renderToolbarTooltip(DrawContext context, int mouseX, int mouseY) {
      String title;
      String detail;
      Formatting titleColor;
      if (isInsideButton(this.namesButton, mouseX, mouseY)) {
         title = "Names: " + (this.namesShown ? "on" : "off");
         detail = "Show each Pokémon's name under its icon.";
         titleColor = this.namesShown ? Formatting.YELLOW : Formatting.GRAY;
      } else if (isInsideButton(this.formsButton, mouseX, mouseY)) {
         title = "Forms filter: " + (this.formsOnly ? "on" : "off");
         detail = this.formsOnly ? "Show only Pokémon with a form menu." : "Show every Pokémon.";
         titleColor = this.formsOnly ? Formatting.LIGHT_PURPLE : Formatting.GRAY;
      } else if (isInsideButton(this.regionButton, mouseX, mouseY)) {
         title = "Region groups: " + (this.regionGrouped ? "on" : "off");
         detail = "Split the list into Kanto, Johto, and other regions.";
         titleColor = this.regionGrouped ? Formatting.GOLD : Formatting.GRAY;
      } else if (isInsideButton(this.favoritesButton, mouseX, mouseY)) {
         title = switch (this.favoriteMode) {
            case OFF -> "Favorites: off";
            case FIRST -> "Favorites: first";
            case ONLY -> "Favorites: only";
         };
         detail = switch (this.favoriteMode) {
            case OFF -> "Click to put favorites first.";
            case FIRST -> "Click to show only favorites.";
            case ONLY -> "Click to turn this filter off.";
         };
         titleColor = switch (this.favoriteMode) {
            case OFF -> Formatting.GRAY;
            case FIRST -> Formatting.YELLOW;
            case ONLY -> Formatting.GOLD;
         };
      } else {
         return;
      }

      MutableText titleText = Text.literal(title).formatted(titleColor);
      context.drawTooltip(this.textRenderer, List.of(titleText, Text.literal(detail)), mouseX, mouseY);
   }

   private boolean searchClearVisible() {
      return this.searchField != null && !this.searchField.getText().isBlank();
   }

   private boolean insideSearchClear(double mouseX, double mouseY) {
      return mouseX >= this.searchClearX
         && mouseX < this.searchClearX + this.searchClearSize
         && mouseY >= this.searchClearY
         && mouseY < this.searchClearY + this.searchClearSize;
   }

   private void renderSearchClear(DrawContext context, int mouseX, int mouseY) {
      if (this.searchClearVisible()) {
         boolean hovered = this.insideSearchClear(mouseX, mouseY);
         context.fill(
            this.searchClearX, this.searchClearY, this.searchClearX + this.searchClearSize, this.searchClearY + this.searchClearSize, hovered ? -8947849 : -11250604
         );
         context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("×"), this.searchClearX + this.searchClearSize / 2, this.searchClearY + 4, 16777215);
      }
   }

   private int sortMenuWidth() {
      return Math.max(86, this.sortButton.getWidth());
   }

   private boolean handleSortMenuClick(double mouseX, double mouseY) {
      if (this.sortButton == null) {
         return false;
      }

      int menuX = this.sortButton.getX();
      int menuY = this.sortButton.getY() + this.sortButton.getHeight() + 1;
      int rowHeight = 18;
      PokemonSortMode[] modes = PokemonSortMode.values();
      if (mouseX < menuX || mouseX >= menuX + this.sortMenuWidth() || mouseY < menuY || mouseY >= menuY + rowHeight * modes.length) {
         return false;
      }

      int row = (int)((mouseY - menuY) / rowHeight);
      if (row < 0 || row >= modes.length) {
         return false;
      }

      this.sortMode = modes[row];
      this.savePreferences();
      this.sortMenuOpen = false;
      this.resetScroll();
      this.rebuildFilter();
      return true;
   }

   private void renderSortDropdown(DrawContext context, int mouseX, int mouseY) {
      if (!this.sortMenuOpen || this.sortButton == null) {
         return;
      }

      OverlayZ.push(context);

      try {
         int menuX = this.sortButton.getX();
         int menuY = this.sortButton.getY() + this.sortButton.getHeight() + 1;
         int menuWidth = this.sortMenuWidth();
         int rowHeight = 18;
         PokemonSortMode[] modes = PokemonSortMode.values();
         context.fill(menuX - 2, menuY - 2, menuX + menuWidth + 2, menuY + rowHeight * modes.length + 2, -15265255);

         for (int i = 0; i < modes.length; i++) {
            int rowY = menuY + i * rowHeight;
            boolean hovered = mouseX >= menuX && mouseX < menuX + menuWidth && mouseY >= rowY && mouseY < rowY + rowHeight;
            context.fill(menuX, rowY, menuX + menuWidth, rowY + rowHeight, hovered ? -8947849 : -11250604);
            context.fill(menuX, rowY + rowHeight - 1, menuX + menuWidth, rowY + rowHeight, 1883258944);
            int color = modes[i] == this.sortMode ? 16777045 : 16777215;
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(modes[i].label), menuX + menuWidth / 2, rowY + 5, color);
         }
      } finally {
         OverlayZ.pop(context);
      }
   }

   private static boolean isInsideButton(ButtonWidget button, double x, double y) {
      return button != null && x >= button.getX() && x < button.getX() + button.getWidth() && y >= button.getY() && y < button.getY() + button.getHeight();
   }

   private record ScoredPokemon(SpeciesInfo info, int score) {
   }

   private record LayoutRow(String header, List<SpeciesInfo> pokemon, int height) {
      static LayoutRow header(String title) {
         return new LayoutRow(title, List.of(), REGION_HEADER_HEIGHT);
      }

      static LayoutRow pokemon(List<SpeciesInfo> species, int height) {
         return new LayoutRow(null, List.copyOf(species), height);
      }
   }

   private record RenderedCell(SpeciesInfo info, int x, int y, int width, int height) {
      boolean contains(double pointX, double pointY) {
         return pointX >= this.x && pointX < this.x + this.width && pointY >= this.y && pointY < this.y + this.height;
      }

      boolean isOnStar(double pointX, double pointY) {
         return pointX >= this.x + this.width - 11 && pointX < this.x + this.width && pointY >= this.y && pointY < this.y + 11;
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

   private enum PokemonFavoriteMode {
      OFF,
      FIRST,
      ONLY;

      PokemonFavoriteMode next() {
         return switch (this) {
            case OFF -> FIRST;
            case FIRST -> ONLY;
            case ONLY -> OFF;
         };
      }
   }
}
