package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.BestBaitOptimizer;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import dev.hayshin.pokesnackcalc.data.DataIndex;
import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import static dev.hayshin.pokesnackcalc.client.GuiPanels.DARK_INSET_COLOR;
import static dev.hayshin.pokesnackcalc.client.GuiPanels.drawInset;

/**
 * The K screen's scrolling results box. It reads the status line and the tagged result lines ({@link ResultLines})
 * from its {@link Source}, lays them out as text, rows of icons and spawn tiles, and draws the visible part.
 */
final class ResultsView {
   /** Separates the fields of an alternative row's click action: rank, biome, recipe and bait mode. */
   static final String ACTION_SEPARATOR = "\u001f";
   private static final int RESULT_LINE_HEIGHT = 12;
   private static final int SPAWN_TILE_WIDTH = 46;
   private static final int SPAWN_TILE_GAP = 2;
   /** Space for the trimmed sprite above the percentage. */
   private static final int SPAWN_TILE_ICON_WIDTH = SPAWN_TILE_WIDTH - 4;
   /** Result lines one row of spawn tiles covers: icon plus percentage, 46px tall. */
   private static final int SPAWN_TILE_LINES = 4;
   private static final int TEXT_WHITE = 0xFFFFFF;
   private static final int TEXT_GRAY = 0xA0A0A0;
   private static final int TEXT_RATE = 0xFFFF55;
   private static final int TEXT_WARN = 0xFF5555;
   /** Sprite width plus its gap: where the rows under a card start. */
   private static final int CARD_INDENT = 24;
   /** Width of the "#2" column and of the three-ingredient column in alternative rows, so their text lines up. */
   private static final int ALT_RANK_WIDTH = 18;
   private static final int ALT_ITEMS_WIDTH = 3 * 17 + 4;

   /** What the box shows; read again each frame. */
   interface Source {
      String statusLine();

      List<String> outputLines();

      /** The selected Pokémon, whose spawn tile gets a highlight; null for none. */
      SpeciesInfo target();

      /** The selected biome, whose typical blocks are listed first; null for none. */
      String biomeId();
   }

   private final TextRenderer textRenderer;
   private final Source source;
   private int x;
   private int y;
   private int width;
   private int height;
   private int scrollOffset;
   private boolean dragging;

   ResultsView(TextRenderer textRenderer, Source source) {
      this.textRenderer = textRenderer;
      this.source = source;
   }

   void setBounds(int x, int y, int width, int height) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
   }

   int scrollOffset() {
      return this.scrollOffset;
   }

   void setScrollOffset(int scrollOffset) {
      this.scrollOffset = scrollOffset;
   }

   void scrollToTop() {
      this.scrollOffset = 0;
   }

   /** Scrolls two lines per wheel step when the mouse is over the box and there is more to see. */
   boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
      if (mouseX >= this.x
         && mouseX <= this.x + this.width
         && mouseY >= this.y
         && mouseY <= this.y + this.height
         && verticalAmount != 0.0
         && this.maxScrollOffset() > 0) {
         this.scrollOffset = Math.max(0, Math.min(this.maxScrollOffset(), this.scrollOffset + (verticalAmount < 0.0 ? 2 : -2)));
         return true;
      }

      return false;
   }

   /** Starts dragging when the click is on the scrollbar and there is something to scroll. */
   boolean startScrollbarDrag(double mouseX, double mouseY) {
      if (!this.onScrollbar(mouseX, mouseY) || this.maxScrollOffset() <= 0) {
         return false;
      }

      this.dragging = true;
      this.setScrollFromMouse(mouseY);
      return true;
   }

   boolean dragScrollbar(double mouseY) {
      if (!this.dragging) {
         return false;
      }

      this.setScrollFromMouse(mouseY);
      return true;
   }

   boolean stopScrollbarDrag() {
      boolean was = this.dragging;
      this.dragging = false;
      return was;
   }

   /** The dark inset behind the lines, drawn under the screen's widgets. */
   void renderBackground(DrawContext context) {
      drawInset(context, this.x, this.y, this.width, this.height, DARK_INSET_COLOR);
   }

   /**
    * Draws the visible result lines and the scrollbar, clipped to the box.
    *
    * @return what the mouse is over: tooltip text, block icons or an item to show, and the action a click runs
    */
   Hover render(FittedScreen screen, DrawContext context, int mouseX, int mouseY) {
      int textX = this.x + 7;
      int lineY = this.y + 7;
      int textWidth = Math.max(20, this.width - 22);
      List<ResultVisualLine> lines = this.visualLines(textWidth);
      this.scrollOffset = Math.max(0, Math.min(this.maxScrollOffset(), this.scrollOffset));
      int visibleLines = this.visibleLineCount();
      List<ItemStack> iconTooltip = List.of();
      List<String> textTooltip = List.of();
      String action = null;

      // Tile rows span several lines, so start a few lines early: a row scrolled half out of view still draws its lower part.
      screen.enableLayoutScissor(context, this.x, this.y, this.x + this.width, this.y + this.height);
      ItemStack itemTooltip = ItemStack.EMPTY;
      int rowRight = this.x + this.width - 7;
      for (int i = Math.max(0, this.scrollOffset - (SPAWN_TILE_LINES - 1)); i < this.scrollOffset; i++) {
         ResultVisualLine line = lines.get(i);
         int partialY = lineY - (this.scrollOffset - i) * RESULT_LINE_HEIGHT;
         if (!line.spawnTiles().isEmpty()) {
            List<String> tileTooltip = this.renderSpawnTiles(context, line.spawnTiles(), textX, partialY, mouseX, mouseY);
            if (!tileTooltip.isEmpty()) {
               textTooltip = tileTooltip;
            }
         }

         if (line.row() != null) {
            Hover hover = this.renderResultRow(context, line.row(), textX, partialY, rowRight, mouseX, mouseY);
            if (hover != Hover.NONE) {
               textTooltip = hover.text();
               iconTooltip = hover.blocks();
               itemTooltip = hover.item();
               action = hover.action();
            }
         }
      }

      for (int i = this.scrollOffset; i < Math.min(lines.size(), this.scrollOffset + visibleLines); i++) {
         ResultVisualLine line = lines.get(i);
         if (!line.spawnTiles().isEmpty()) {
            List<String> tileTooltip = this.renderSpawnTiles(context, line.spawnTiles(), textX, lineY, mouseX, mouseY);
            if (!tileTooltip.isEmpty()) {
               textTooltip = tileTooltip;
            }
         }

         if (line.row() != null) {
            Hover hover = this.renderResultRow(context, line.row(), textX, lineY, rowRight, mouseX, mouseY);
            if (hover != Hover.NONE) {
               textTooltip = hover.text();
               iconTooltip = hover.blocks();
               itemTooltip = hover.item();
               action = hover.action();
            }
         }

         boolean lineHovered = mouseY >= lineY && mouseY < lineY + 12 && mouseX >= textX && mouseX < this.x + this.width - 7;
         if (!line.text().isEmpty()) {
            if (lineHovered && line.actionKey() != null && line.actionStart() >= 0 && line.actionEnd() > line.actionStart()) {
               int actionStartX = textX + (int)Math.floor(this.textRenderer.getWidth(line.text().substring(0, line.actionStart())) * line.scale());
               int actionEndX = textX + (int)Math.ceil(this.textRenderer.getWidth(line.text().substring(0, line.actionEnd())) * line.scale());
               if (mouseX >= actionStartX && mouseX <= actionEndX) {
                  context.fill(actionStartX - 1, lineY - 1, actionEndX + 1, lineY + 11, 1346322208);
                  action = line.actionKey();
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
      int barX = this.x + this.width - 5;
      context.fill(barX, this.y + 4, barX + 4, this.y + this.height - 4, 1345664309);
      if (this.maxScrollOffset() > 0) {
         int trackHeight = this.height - 8;
         int thumbHeight = this.thumbHeight();
         int thumbY = this.y + 4 + (int)Math.round((trackHeight - thumbHeight) * ((double)this.scrollOffset / this.maxScrollOffset()));
         context.fill(barX, thumbY, barX + 4, thumbY + thumbHeight, this.dragging ? -1644826 : -4671304);
      }

      return new Hover(textTooltip, iconTooltip, itemTooltip, action);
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

   private List<ResultVisualLine> visualLines(int width) {
      List<ResultVisualLine> lines = new ArrayList<>();
      this.addResultWrapped(lines, this.source.statusLine(), 10551200, width);
      if (!this.source.statusLine().isBlank() && !this.source.outputLines().isEmpty()) {
         lines.add(blankLine());
      }

      // Rows under a result card start after its sprite, so they line up with the title.
      int indent = 0;
      List<SpawnTile> pendingTiles = new ArrayList<>();
      for (String line : this.source.outputLines()) {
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
                  List<ItemStack> baitStacks = RouteText.selectorsFromPart(part(parts, 2))
                     .stream()
                     .map(BlockIcons::registeredItemStack)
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

   private static ResultVisualLine blankLine() {
      return new ResultVisualLine("", 16777215, 1.0F, List.of());
   }

   /** One row plus blank lines for the rest of its height, like the spawn tiles. */
   private static void addRow(List<ResultVisualLine> lines, ResultRow row) {
      lines.add(ResultVisualLine.row(row));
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
         ItemStack stack = id.isBlank() ? ItemStack.EMPTY : BlockIcons.registeredItemStack(id.trim());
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
            icons.add(RowPart.item(BlockIcons.registeredItemStack(seasoning.itemId())));
         }
      }

      if (icons.isEmpty() && "RAW".equals(mode)) {
         icons.add(RowPart.item(BlockIcons.registeredItemStack(BestBaitOptimizer.DEFAULT_ROD_ID)).withTooltip(List.of("Empty hook")));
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
      String action = String.join(ACTION_SEPARATOR, rank, part(parts, 5), recipe.isBlank() ? "none" : recipe, mode);
      return new ResultRow(row, 2, tooltip, action);
   }

   /**
    * {@code ROUTE|summary|baseBlocks|nearbyBlocks|fluids|better|lower} as one row: fluid icon, conditions, then the blocks
    * to stand on and be near as icons. The full wording is in the tooltip. Nothing to show means no row.
    */
   private void addRouteRow(List<ResultVisualLine> lines, String[] parts, int indent) {
      String summary = RouteText.cleanLegacyRouteSummary(part(parts, 1)).replace(" • ", " · ");
      boolean noConditions = summary.isBlank() || "No extra conditions".equals(summary);
      List<String> baseBlocks = RouteText.selectorsFromPart(part(parts, 2));
      List<String> nearbyBlocks = RouteText.selectorsFromPart(part(parts, 3));
      List<String> fluids = RouteText.selectorsFromPart(part(parts, 4));
      List<String> tooltip = new ArrayList<>();
      if (!noConditions) {
         tooltip.add(summary);
      }

      if (!fluids.isEmpty()) {
         tooltip.add("Fluid: " + RouteText.friendlySelectorSummary(fluids));
      }

      if (!baseBlocks.isEmpty()) {
         tooltip.add("On: " + RouteText.friendlySelectorSummary(baseBlocks));
      }

      if (!nearbyBlocks.isEmpty()) {
         tooltip.add("Near: " + RouteText.friendlySelectorSummary(nearbyBlocks));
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
      List<ItemStack> fluidStacks = BlockIcons.fluidSourceStacks(fluids);
      if (!fluidStacks.isEmpty()) {
         row.add(RowPart.item(fluidStacks.get(0)).withTooltip(List.of("Fluid: " + RouteText.friendlySelectorSummary(fluids))));
         row.add(RowPart.gap(4));
         icons = true;
      }

      row.add(RowPart.text(noConditions ? "Conditions" : summary, TEXT_GRAY).withTooltip(tooltip));
      icons |= this.addBlockIcons(row, " · on ", BlockIcons.selectorStacks(baseBlocks, this.source.biomeId()));
      icons |= this.addBlockIcons(row, " · near ", BlockIcons.selectorStacks(nearbyBlocks, null));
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
   private SpawnTile spawnTile(String[] parts) {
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

      return new SpawnTile(part(parts, 1), part(parts, 2), name, species);
   }

   /** Lays the pending tiles out in rows; each row is one line holding the tiles plus blank lines for the rest of their height. */
   private void addSpawnTileRows(List<ResultVisualLine> lines, List<SpawnTile> tiles, int width) {
      if (tiles.isEmpty()) {
         return;
      }

      int columns = Math.max(1, (width + SPAWN_TILE_GAP) / (SPAWN_TILE_WIDTH + SPAWN_TILE_GAP));
      for (int start = 0; start < tiles.size(); start += columns) {
         lines.add(ResultVisualLine.tiles(List.copyOf(tiles.subList(start, Math.min(start + columns, tiles.size())))));
         for (int i = 1; i < SPAWN_TILE_LINES; i++) {
            lines.add(new ResultVisualLine("", 16777215, 1.0F, List.of()));
         }
      }

      tiles.clear();
   }

   /** Draws one row of spawn tiles at {@code y}; returns the hovered tile's tooltip, or an empty list. */
   private List<String> renderSpawnTiles(DrawContext context, List<SpawnTile> tiles, int x, int y, int mouseX, int mouseY) {
      List<String> tooltip = List.of();
      int tileHeight = SPAWN_TILE_LINES * RESULT_LINE_HEIGHT - 2;
      boolean mouseInResults = mouseY >= this.y && mouseY < this.y + this.height;
      for (int i = 0; i < tiles.size(); i++) {
         SpawnTile tile = tiles.get(i);
         int tileX = x + i * (SPAWN_TILE_WIDTH + SPAWN_TILE_GAP);
         boolean hovered = mouseInResults && mouseX >= tileX && mouseX < tileX + SPAWN_TILE_WIDTH && mouseY >= y && mouseY < y + tileHeight;
         boolean target = tile.species() != null && this.source.target() != null && tile.species().key().equals(this.source.target().key());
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

   private void addResultWrapped(List<ResultVisualLine> lines, String text, int color, int width) {
      this.addResultWrapped(lines, text, color, width, 1.0F, List.of());
   }

   private void addResultWrapped(List<ResultVisualLine> lines, String text, int color, int width, float scale, List<ItemStack> stacks) {
      int scaledWidth = Math.max(12, (int)Math.floor((double)width / Math.max(0.1F, scale)));

      for (String wrapped : this.wrapToPixelWidth(text == null ? "" : text, scaledWidth)) {
         lines.add(new ResultVisualLine(wrapped, color, scale, stacks == null ? List.of() : stacks));
      }
   }

   private void addResultWrappedTooltipSpan(
      List<ResultVisualLine> lines, String text, int color, int width, float scale, String span, List<ItemStack> stacks
   ) {
      int scaledWidth = Math.max(12, (int)Math.floor((double)width / Math.max(0.1F, scale)));

      for (String wrapped : this.wrapToPixelWidth(text == null ? "" : text, scaledWidth)) {
         int start = span == null ? -1 : wrapped.indexOf(span);
         int end = start < 0 ? -1 : start + span.length();
         lines.add(new ResultVisualLine(wrapped, color, scale, start < 0 ? List.of() : stacks, start, end));
      }
   }

   private int visibleLineCount() {
      return Math.max(1, (this.height - 14) / 12);
   }

   private int maxScrollOffset() {
      int width = Math.max(20, this.width - 22);
      return Math.max(0, this.visualLines(width).size() - this.visibleLineCount());
   }

   private boolean onScrollbar(double mouseX, double mouseY) {
      int barX = this.x + this.width - 5;
      return mouseX >= barX && mouseX <= barX + 4 && mouseY >= this.y + 4 && mouseY <= this.y + this.height - 4;
   }

   private int thumbHeight() {
      int trackHeight = Math.max(1, this.height - 8);
      int lineCount = Math.max(1, this.visualLines(Math.max(20, this.width - 22)).size());
      return Math.max(18, Math.min(trackHeight, (int)Math.round(trackHeight * ((double)this.visibleLineCount() / lineCount))));
   }

   private void setScrollFromMouse(double mouseY) {
      int maxOffset = this.maxScrollOffset();
      if (maxOffset > 0) {
         int trackHeight = Math.max(1, this.height - 8);
         int thumbHeight = this.thumbHeight();
         double fraction = (mouseY - (this.y + 4) - thumbHeight / 2.0) / Math.max(1.0, trackHeight - thumbHeight);
         this.scrollOffset = (int)Math.round(Math.max(0.0, Math.min(1.0, fraction)) * maxOffset);
      }
   }

   /** Draws one result row at {@code y}, left to right from {@code x}, and returns what the mouse is over. */
   private Hover renderResultRow(DrawContext context, ResultRow row, int x, int y, int right, int mouseX, int mouseY) {
      int height = row.lines() * RESULT_LINE_HEIGHT - 2;
      boolean mouseIn = mouseY >= Math.max(y, this.y) && mouseY < Math.min(y + height, this.y + this.height);
      boolean rowHovered = mouseIn && mouseX >= x - 2 && mouseX < right;
      if (rowHovered && row.action() != null) {
         context.fill(x - 2, y - 1, right, y + height, 0x20FFFFFF);
      }

      int textY = row.lines() == 1 ? y : y + (height - 8) / 2;
      Hover hover = null;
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
            BlockIcons.drawIcon(context, part.item(), cursor, itemY);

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
               hover = new Hover(List.of(), part.blocks(), ItemStack.EMPTY, row.action());
            } else if (!part.tooltip().isEmpty()) {
               hover = new Hover(part.tooltip(), List.of(), ItemStack.EMPTY, row.action());
            } else if (!part.item().isEmpty()) {
               hover = new Hover(List.of(), List.of(), part.item(), row.action());
            }
         }

         cursor += part.width() >= 0 ? part.width() : drawn;
      }

      if (hover == null && rowHovered) {
         hover = new Hover(row.tooltip(), List.of(), ItemStack.EMPTY, row.action());
      }

      return hover == null ? Hover.NONE : hover;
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
   record Hover(List<String> text, List<ItemStack> blocks, ItemStack item, String action) {
      static final Hover NONE = new Hover(List.of(), List.of(), ItemStack.EMPTY, null);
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
      List<SpawnTile> spawnTiles,
      ResultRow row
   ) {
      ResultVisualLine(
         String text, int color, float scale, List<ItemStack> tooltip, int tooltipStart, int tooltipEnd, List<String> textTooltip, String actionKey, int actionStart, int actionEnd
      ) {
         this(text, color, scale, tooltip, tooltipStart, tooltipEnd, textTooltip, actionKey, actionStart, actionEnd, List.of(), null);
      }

      static ResultVisualLine tiles(List<SpawnTile> tiles) {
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
