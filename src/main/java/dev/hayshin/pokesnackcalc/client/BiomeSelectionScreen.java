package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.BiomeCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class BiomeSelectionScreen extends FittedScreen {
   private static final int ROW_HEIGHT = 18;
   private static final int BUTTON_HEIGHT = 16;
   private static final int WINDOW_PADDING = GuiPanels.WINDOW_PADDING;
   /** Space between the inset's edge and the rows inside it. */
   private static final int INSET_MARGIN = 3;
   private static final int BACK_WIDTH = 56;
   private static final int BACK_HEIGHT = 18;
   private final Screen parent;
   private final List<String> sourceBiomes;
   private final String selectedBiome;
   private final Consumer<String> onSelected;
   private final String noun;
   private final Function<String, String> labeler;
   private TextFieldWidget searchField;
   private final List<ButtonWidget> rowButtons = new ArrayList<>();
   private List<String> filtered = List.of();
   private int scrollOffset;
   private int visibleRows;
   private int left;
   private int boxWidth;
   private int listTop;
   private int listBottom;
   private int searchClearX;
   private int searchClearY;
   private static final int SEARCH_CLEAR_SIZE = 14;
   private boolean draggingScrollbar;
   private int windowX;
   private int windowY;
   private int windowWidth;
   private int windowHeight;
   private int insetX;
   private int insetY;
   private int insetWidth;
   private int insetHeight;
   private int bottomRowY;

   public BiomeSelectionScreen(Screen parent, List<String> biomes, String selectedBiome, Consumer<String> onSelected) {
      this(parent, "biome", biomes, selectedBiome, BiomeCatalog::friendlyName, onSelected);
   }

   /**
    * A searchable picker over ids.
    *
    * @param noun what an item is, for the title and counts ("biome", "structure")
    * @param labeler the display name of an id
    */
   public BiomeSelectionScreen(Screen parent, String noun, List<String> ids, String selected, Function<String, String> labeler, Consumer<String> onSelected) {
      super(Text.literal("Select " + noun));
      this.parent = parent;
      this.sourceBiomes = ids == null ? List.of() : List.copyOf(ids);
      this.selectedBiome = selected;
      this.onSelected = onSelected;
      this.noun = noun;
      this.labeler = labeler;
   }

   @Override
   protected int minLayoutWidth() {
      return minWidthWithParent(this.parent, 220);
   }

   @Override
   protected int minLayoutHeight() {
      return minHeightWithParent(this.parent, 200);
   }

   @Override
   protected void initLayout() {
      // A narrow window, as tall as the calculator's and with the same top edge: title, search, the list in a dark
      // inset, then the count and Back along the bottom.
      int widestLabel = this.sourceBiomes.stream().map(this.labeler).mapToInt(text -> this.textRenderer.getWidth(text)).max().orElse(120);
      int listWidth = Math.max(180, widestLabel + 22);
      int footerWidth = this.textRenderer.getWidth(this.footerText(this.sourceBiomes.size()));
      int needed = Math.max(Math.max(listWidth + 2 * INSET_MARGIN, footerWidth + 6 + BACK_WIDTH), this.textRenderer.getWidth(this.title));
      int innerWidth = Math.min(GuiPanels.maxWindowWidth(this.width) - 2 * WINDOW_PADDING, needed);
      this.windowWidth = innerWidth + 2 * WINDOW_PADDING;
      this.windowHeight = GuiPanels.windowHeight(this.height);
      this.windowX = (this.width - this.windowWidth) / 2;
      this.windowY = GuiPanels.windowY(this.height, this.windowHeight);
      int x = this.windowX + WINDOW_PADDING;
      int searchY = this.windowY + GuiPanels.CONTENT_OFFSET;
      this.searchField = new TextFieldWidget(this.textRenderer, x, searchY, innerWidth, 18, Text.literal("Search " + this.noun + "s"));
      this.searchField.setMaxLength(100);
      this.searchField.setPlaceholder(Text.literal("Search " + this.noun + " names..."));
      this.searchField.setChangedListener(item -> {
         this.scrollOffset = 0;
         this.rebuildFilter();
      });
      this.addDrawableChild(this.searchField);
      this.searchClearX = x + innerWidth - 14 - 2;
      this.searchClearY = searchY + 2;
      this.bottomRowY = this.windowY + this.windowHeight - WINDOW_PADDING - BACK_HEIGHT;
      this.insetX = x;
      this.insetY = searchY + 18 + 4;
      this.insetWidth = innerWidth;
      this.insetHeight = this.bottomRowY - 4 - this.insetY;
      this.left = x + INSET_MARGIN;
      this.boxWidth = innerWidth - 2 * INSET_MARGIN;
      this.listTop = this.insetY + INSET_MARGIN;
      this.listBottom = this.insetY + this.insetHeight - INSET_MARGIN;
      this.visibleRows = Math.max(1, (this.listBottom - this.listTop + ROW_HEIGHT - BUTTON_HEIGHT) / ROW_HEIGHT);
      this.rowButtons.clear();

      for (int i = 0; i < this.visibleRows; i++) {
         int row = i;
         ButtonWidget button = ButtonWidget.builder(Text.empty(), item -> this.selectRow(row))
            .dimensions(this.left, this.listTop + i * ROW_HEIGHT, Math.max(20, this.boxWidth - 7), BUTTON_HEIGHT)
            .build();
         this.rowButtons.add(button);
         this.addDrawableChild(button);
      }

      this.addDrawableChild(
         ButtonWidget.builder(Text.literal("Back"), item -> this.close())
            .dimensions(this.windowX + this.windowWidth - WINDOW_PADDING - BACK_WIDTH, this.bottomRowY, BACK_WIDTH, BACK_HEIGHT)
            .build()
      );
      this.rebuildFilter();
      this.setInitialFocus(this.searchField);
   }

   private String footerText(int count) {
      return count + " " + this.noun + (count == 1 ? "" : "s") + " available";
   }

   /** The blurred background, then the window panel and the list's inset, under the widgets. */
   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
      super.renderBackground(context, mouseX, mouseY, delta);
      GuiPanels.drawPanel(context, this.windowX, this.windowY, this.windowWidth, this.windowHeight);
      GuiPanels.drawInset(context, this.insetX, this.insetY, this.insetWidth, this.insetHeight, GuiPanels.DARK_INSET_COLOR);
   }

   private void rebuildFilter() {
      String query = this.searchField == null ? "" : this.searchField.getText().trim().toLowerCase(Locale.ROOT);
      this.filtered = this.sourceBiomes
         .stream()
         .filter(
            item -> query.isBlank()
               || item.toLowerCase(Locale.ROOT).contains(query)
               || this.labeler.apply(item).toLowerCase(Locale.ROOT).contains(query)
         )
         .toList();
      this.scrollOffset = Math.min(this.scrollOffset, Math.max(0, this.filtered.size() - this.visibleRows));
      this.updateRows();
   }

   private void updateRows() {
      if (!this.rowButtons.isEmpty()) {
         for (int i = 0; i < this.visibleRows; i++) {
            ButtonWidget button = this.rowButtons.get(i);
            int index = this.scrollOffset + i;
            if (index < this.filtered.size()) {
               String id = this.filtered.get(index);
               String mark = id.equals(this.selectedBiome) ? "✓ " : "";
               button.setMessage(Text.literal(mark + this.labeler.apply(id)));
               button.visible = true;
               button.active = true;
            } else {
               button.visible = false;
               button.active = false;
            }
         }
      }
   }

   private void selectRow(int row) {
      int index = this.scrollOffset + row;
      if (index >= 0 && index < this.filtered.size()) {
         String id = this.filtered.get(index);
         if (this.onSelected != null) {
            this.onSelected.accept(id);
         }

         MinecraftClient.getInstance().setScreen(this.parent);
      }
   }

   @Override
   protected boolean onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (!this.filtered.isEmpty() && verticalAmount != 0.0) {
         int maxOffset = Math.max(0, this.filtered.size() - this.visibleRows);
         this.scrollOffset = Math.max(0, Math.min(maxOffset, this.scrollOffset + (verticalAmount < 0.0 ? 3 : -3)));
         this.updateRows();
         return true;
      } else {
         return super.onMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
      }
   }

   @Override
   protected boolean onMouseClicked(double mouseX, double mouseY, int button) {
      if (button == 0 && this.searchClearVisible() && this.insideSearchClear(mouseX, mouseY)) {
         this.searchField.setText("");
         return true;
      } else if (button == 0 && this.isOnScrollbar(mouseX, mouseY) && this.maxScrollOffset() > 0) {
         this.draggingScrollbar = true;
         this.setScrollFromMouse(mouseY);
         return true;
      } else {
         return SeasoningUiHelper.afterMouseClicked(super.onMouseClicked(mouseX, mouseY, button), this, button);
      }
   }

   @Override
   protected boolean onMouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      if (button == 0 && this.draggingScrollbar) {
         this.setScrollFromMouse(mouseY);
         return true;
      } else {
         return super.onMouseDragged(mouseX, mouseY, button, deltaX, deltaY);
      }
   }

   @Override
   protected boolean onMouseReleased(double mouseX, double mouseY, int button) {
      if (button == 0 && this.draggingScrollbar) {
         this.draggingScrollbar = false;
         return true;
      } else {
         return super.onMouseReleased(mouseX, mouseY, button);
      }
   }

   @Override
   protected void renderLayout(DrawContext context, int mouseX, int mouseY, float delta) {
      this.renderWidgets(context, mouseX, mouseY, delta);
      context.drawText(this.textRenderer, this.title, this.windowX + WINDOW_PADDING, this.windowY + GuiPanels.TITLE_OFFSET, GuiPanels.PANEL_TEXT_COLOR, false);
      this.renderSearchClear(context, mouseX, mouseY);
      this.renderScrollbar(context);
      if (this.filtered.isEmpty()) {
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal("No matching " + this.noun + "s"),
            this.insetX + this.insetWidth / 2,
            this.listTop + Math.max(8, (this.listBottom - this.listTop) / 2 - 4),
            10526880
         );
      }

      context.drawText(
         this.textRenderer,
         this.footerText(this.filtered.size()),
         this.windowX + WINDOW_PADDING,
         this.bottomRowY + (BACK_HEIGHT - 8) / 2,
         GuiPanels.PANEL_TEXT_COLOR,
         false
      );
   }

   @Override
   public void close() {
      MinecraftClient.getInstance().setScreen(this.parent);
   }

   @Override
   public boolean shouldPause() {
      return false;
   }

   private int maxScrollOffset() {
      return Math.max(0, this.filtered.size() - this.visibleRows);
   }

   private boolean isOnScrollbar(double mouseX, double mouseY) {
      int barX = this.left + this.boxWidth - 5;
      return mouseX >= barX && mouseX <= barX + 4 && mouseY >= this.listTop && mouseY <= this.listBottom;
   }

   private int scrollbarThumbHeight() {
      int trackHeight = Math.max(1, this.listBottom - this.listTop);
      int rows = Math.max(1, this.filtered.size());
      return Math.max(18, Math.min(trackHeight, (int)Math.round(trackHeight * ((double)this.visibleRows / rows))));
   }

   private void setScrollFromMouse(double mouseY) {
      int maxScrollOffset = this.maxScrollOffset();
      if (maxScrollOffset > 0) {
         int trackHeight = Math.max(1, this.listBottom - this.listTop);
         int scrollbarThumbHeight = this.scrollbarThumbHeight();
         double travel = Math.max(1, trackHeight - scrollbarThumbHeight);
         double fraction = (mouseY - this.listTop - scrollbarThumbHeight / 2.0) / travel;
         this.scrollOffset = (int)Math.round(Math.max(0.0, Math.min(1.0, fraction)) * maxScrollOffset);
         this.updateRows();
      }
   }

   private void renderScrollbar(DrawContext context) {
      int maxScrollOffset = this.maxScrollOffset();
      if (maxScrollOffset > 0) {
         int barX = this.left + this.boxWidth - 5;
         context.fill(barX, this.listTop, barX + 4, this.listBottom, 1345664309);
         int scrollbarThumbHeight = this.scrollbarThumbHeight();
         int thumbY = this.listTop + (int)Math.round((this.listBottom - this.listTop - scrollbarThumbHeight) * ((double)this.scrollOffset / maxScrollOffset));
         context.fill(barX, thumbY, barX + 4, thumbY + scrollbarThumbHeight, this.draggingScrollbar ? -2039584 : -5592406);
      }
   }

   private boolean searchClearVisible() {
      return this.searchField != null && !this.searchField.getText().isBlank();
   }

   private boolean insideSearchClear(double mouseX, double mouseY) {
      return mouseX >= this.searchClearX && mouseX < this.searchClearX + 14 && mouseY >= this.searchClearY && mouseY < this.searchClearY + 14;
   }

   private void renderSearchClear(DrawContext context, int mouseX, int mouseY) {
      if (this.searchClearVisible()) {
         boolean hovered = this.insideSearchClear(mouseX, mouseY);
         context.fill(this.searchClearX, this.searchClearY, this.searchClearX + 14, this.searchClearY + 14, hovered ? -8947849 : -11250604);
         context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("×"), this.searchClearX + 7, this.searchClearY + 3, 16777215);
      }
   }
}
