package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.Seasoning;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public final class SeasoningSelectionScreen extends FittedScreen {
   private static final int ROW_HEIGHT = 18;
   private static final int BUTTON_HEIGHT = 16;
   private static final int ICON_BOX = 16;
   private static final int GOLD = 0xFFFFD54A;
   private static final int GOLD_SOFT = 0xB0F6C343;
   private static Seasoning.PickerGroup lastGroup = Seasoning.PickerGroup.ALL;
   private final Screen parent;
   private final Seasoning selected;
   /** The seasonings in the calculator's slots, framed in gold in the list. */
   private final List<Seasoning> inUse;
   private final Consumer<Seasoning> onSelected;
   /** Non-null in exclusion mode: the item ids the optimizer must not use, toggled by clicking rows. */
   private final Set<String> excluded;
   private final Consumer<Set<String>> onExclusionsChanged;
   private TextFieldWidget searchField;
   private final List<ButtonWidget> rowButtons = new ArrayList<>();
   private final List<ButtonWidget> tabButtons = new ArrayList<>();
   private List<Seasoning> filtered = List.of();
   private int scrollOffset;
   private int visibleRows;
   private int left;
   private int boxWidth;
   private int rowButtonWidth;
   private int listTop;
   private int listBottom;
   private boolean draggingScrollbar;
   private int searchClearX;
   private int searchClearY;
   private static final int SEARCH_CLEAR_SIZE = 14;
   private static final int WINDOW_PADDING = GuiPanels.WINDOW_PADDING;
   /** Space between the inset's edge and the rows inside it. */
   private static final int INSET_MARGIN = 3;
   /** Extra space left of the icons, so the gold "current seasoning" arrow stays inside the inset. */
   private static final int MARKER_SPACE = 8;
   private static final int BACK_WIDTH = 56;
   private static final int BACK_HEIGHT = 18;
   private int windowX;
   private int windowY;
   private int windowWidth;
   private int windowHeight;
   private int insetX;
   private int insetY;
   private int insetWidth;
   private int insetHeight;
   private int bottomRowY;

   public SeasoningSelectionScreen(Screen parent, Seasoning seasoning, List<Seasoning> inUse, Consumer<Seasoning> onSelected) {
      super(Text.literal("Select seasoning"));
      this.parent = parent;
      this.selected = seasoning == null ? Seasoning.NONE : seasoning;
      this.inUse = List.copyOf(inUse);
      this.onSelected = onSelected;
      this.excluded = null;
      this.onExclusionsChanged = null;
   }

   private SeasoningSelectionScreen(Screen parent, List<Seasoning> inUse, Set<String> excluded, Consumer<Set<String>> onExclusionsChanged) {
      super(Text.literal("Excluded ingredients (click to toggle)"));
      this.parent = parent;
      this.selected = Seasoning.NONE;
      this.inUse = List.copyOf(inUse);
      this.onSelected = null;
      this.excluded = new LinkedHashSet<>(excluded);
      this.onExclusionsChanged = onExclusionsChanged;
   }

   /** A picker where clicking an ingredient toggles whether the optimizer may use it; each toggle is saved. */
   public static SeasoningSelectionScreen forExclusions(
      Screen parent, List<Seasoning> inUse, Set<String> excluded, Consumer<Set<String>> onExclusionsChanged
   ) {
      return new SeasoningSelectionScreen(parent, inUse, excluded, onExclusionsChanged);
   }

   private boolean exclusionMode() {
      return this.excluded != null;
   }

   @Override
   protected int minLayoutWidth() {
      return minWidthWithParent(this.parent, 250);
   }

   @Override
   protected int minLayoutHeight() {
      return minHeightWithParent(this.parent, 220);
   }

   @Override
   protected void initLayout() {
      // A narrow window, as tall as the calculator's and with the same top edge: title, search, group tabs, the list
      // in a dark inset, then the count and Back along the bottom.
      Seasoning.PickerGroup[] groups = Seasoning.PickerGroup.values();
      int tabGap = 3;
      int[] tabWidths = new int[groups.length];
      int tabsWidth = tabGap * (groups.length - 1);

      for (int i = 0; i < groups.length; i++) {
         tabWidths[i] = this.textRenderer.getWidth("• " + tabLabel(groups[i])) + 8;
         tabsWidth += tabWidths[i];
      }

      int widestName = Arrays.stream(Seasoning.values()).map(item -> item.displayName).mapToInt(text -> this.textRenderer.getWidth(text)).max().orElse(160);
      int listWidth = MARKER_SPACE + Math.max(190, widestName + 22) + ICON_BOX + 4 + 14;
      int total = Seasoning.values().length;
      int footerWidth = this.textRenderer.getWidth(this.footerText(total, "Nature", total));
      int needed = Math.max(
         Math.max(listWidth + 2 * INSET_MARGIN, tabsWidth), Math.max(footerWidth + 6 + BACK_WIDTH, this.textRenderer.getWidth(this.title))
      );
      int innerWidth = Math.min(GuiPanels.maxWindowWidth(this.width) - 2 * WINDOW_PADDING, needed);
      this.windowWidth = innerWidth + 2 * WINDOW_PADDING;
      this.windowHeight = GuiPanels.windowHeight(this.height);
      this.windowX = (this.width - this.windowWidth) / 2;
      this.windowY = GuiPanels.windowY(this.height, this.windowHeight);
      int x = this.windowX + WINDOW_PADDING;
      int searchY = this.windowY + GuiPanels.CONTENT_OFFSET;
      this.searchField = new TextFieldWidget(this.textRenderer, x, searchY, innerWidth, 18, Text.literal("Search seasonings"));
      this.searchField.setMaxLength(100);
      this.searchField.setPlaceholder(Text.literal("Search berry or effect..."));
      this.searchField.setChangedListener(item -> {
         this.scrollOffset = 0;
         this.rebuildFilter();
      });
      this.addDrawableChild(this.searchField);
      this.searchClearX = x + innerWidth - SEARCH_CLEAR_SIZE - 2;
      this.searchClearY = searchY + 2;
      // Each tab fits its label; spare width is shared out evenly, or on a cramped screen all tabs get equal widths.
      int tabsY = searchY + 22;
      int spare = innerWidth - tabsWidth;
      int tabX = x;
      this.tabButtons.clear();

      for (int i = 0; i < groups.length; i++) {
         Seasoning.PickerGroup pickerGroup = groups[i];
         int tabWidth;
         if (spare >= 0) {
            tabWidth = tabWidths[i] + spare / groups.length + (i < spare % groups.length ? 1 : 0);
         } else {
            tabWidth = (innerWidth - tabGap * (groups.length - 1)) / groups.length;
         }

         ButtonWidget tab = this.addDrawableChild(ButtonWidget.builder(Text.literal(tabLabel(pickerGroup)), item -> {
            lastGroup = pickerGroup;
            this.scrollOffset = 0;
            this.rebuildFilter();
         }).dimensions(tabX, tabsY, tabWidth, 17).build());
         this.tabButtons.add(tab);
         tabX += tabWidth + tabGap;
      }

      this.bottomRowY = this.windowY + this.windowHeight - WINDOW_PADDING - BACK_HEIGHT;
      this.insetX = x;
      this.insetY = tabsY + 17 + 4;
      this.insetWidth = innerWidth;
      this.insetHeight = this.bottomRowY - 4 - this.insetY;
      this.left = x + INSET_MARGIN + MARKER_SPACE;
      this.boxWidth = innerWidth - 2 * INSET_MARGIN - MARKER_SPACE;
      this.rowButtonWidth = Math.max(40, this.boxWidth - ICON_BOX - 4 - 14);
      this.listTop = this.insetY + INSET_MARGIN;
      this.listBottom = this.insetY + this.insetHeight - INSET_MARGIN;
      this.visibleRows = Math.max(1, (this.listBottom - this.listTop + ROW_HEIGHT - BUTTON_HEIGHT) / ROW_HEIGHT);
      this.rowButtons.clear();

      for (int i = 0; i < this.visibleRows; i++) {
         int row = i;
         ButtonWidget button = ButtonWidget.builder(Text.empty(), item -> this.selectRow(row))
            .dimensions(this.left + ICON_BOX + 4, this.listTop + i * ROW_HEIGHT, this.rowButtonWidth, BUTTON_HEIGHT)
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

   private String footerText(int count, String groupLabel, int excludedCount) {
      return count + " seasoning" + (count == 1 ? "" : "s") + " • " + groupLabel + (this.exclusionMode() ? " • " + excludedCount + " excluded" : "");
   }

   /** The blurred background, then the window panel and the list's inset, under the widgets. */
   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
      super.renderBackground(context, mouseX, mouseY, delta);
      GuiPanels.drawPanel(context, this.windowX, this.windowY, this.windowWidth, this.windowHeight);
      GuiPanels.drawInset(context, this.insetX, this.insetY, this.insetWidth, this.insetHeight, GuiPanels.DARK_INSET_COLOR);
   }

   private static String tabLabel(Seasoning.PickerGroup pickerGroup) {
      return switch (pickerGroup) {
         case ALL -> "All";
         case EV -> "EV";
         case TYPE -> "Type";
         case EGG_GROUP -> "Egg";
         case NATURE -> "Nature";
         case SPAWN -> "Spawn";
         case OTHER -> "Other";
      };
   }

   private void rebuildFilter() {
      String query = this.searchField == null ? "" : this.searchField.getText().trim().toLowerCase(Locale.ROOT).replace('_', ' ');
      this.filtered = Arrays.stream(Seasoning.values())
         .filter(item -> item != Seasoning.NONE || !this.exclusionMode())
         .filter(item -> item == Seasoning.NONE || lastGroup == Seasoning.PickerGroup.ALL || item.pickerGroup() == lastGroup)
         .filter(item -> query.isBlank() || item.searchText().contains(query))
         .toList();
      this.scrollOffset = Math.max(0, Math.min(this.maxScrollOffset(), this.scrollOffset));
      this.updateTabs();
      this.updateRows();
   }

   private void updateTabs() {
      Seasoning.PickerGroup[] groups = Seasoning.PickerGroup.values();

      for (int i = 0; i < this.tabButtons.size() && i < groups.length; i++) {
         ButtonWidget button = this.tabButtons.get(i);
         Seasoning.PickerGroup pickerGroup = groups[i];
         button.setMessage(Text.literal((pickerGroup == lastGroup ? "• " : "") + tabLabel(pickerGroup)));
      }
   }

   private void updateRows() {
      for (int i = 0; i < this.rowButtons.size(); i++) {
         ButtonWidget button = this.rowButtons.get(i);
         int index = this.scrollOffset + i;
         if (index < this.filtered.size()) {
            Seasoning seasoning = this.filtered.get(index);
            String mark;
            if (this.exclusionMode()) {
               mark = this.excluded.contains(seasoning.itemId()) ? "✗ " : "✓ ";
            } else {
               mark = seasoning == this.selected ? "✓ " : "";
            }

            button.setMessage(Text.literal(mark + seasoning.displayName));
            button.visible = true;
            button.active = true;
         } else {
            button.visible = false;
            button.active = false;
         }
      }
   }

   private int maxScrollOffset() {
      return Math.max(0, this.filtered.size() - this.visibleRows);
   }

   private void selectRow(int row) {
      int index = this.scrollOffset + row;
      if (index >= 0 && index < this.filtered.size() && this.exclusionMode()) {
         String itemId = this.filtered.get(index).itemId();
         if (!this.excluded.remove(itemId)) {
            this.excluded.add(itemId);
         }

         if (this.onExclusionsChanged != null) {
            this.onExclusionsChanged.accept(Set.copyOf(this.excluded));
         }

         this.updateRows();
      } else if (index >= 0 && index < this.filtered.size()) {
         if (this.onSelected != null) {
            this.onSelected.accept(this.filtered.get(index));
         }

         MinecraftClient.getInstance().setScreen(this.parent);
      }
   }

   @Override
   protected boolean onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (verticalAmount != 0.0 && this.maxScrollOffset() > 0) {
         this.scrollOffset = Math.max(0, Math.min(this.maxScrollOffset(), this.scrollOffset + (verticalAmount < 0.0 ? 2 : -2)));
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
         return ButtonFocus.clearAfterClick(super.onMouseClicked(mouseX, mouseY, button), this, button);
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

   private boolean isOnScrollbar(double mouseX, double mouseY) {
      int barX = this.left + this.boxWidth - 5;
      return mouseX >= barX && mouseX <= barX + 4 && mouseY >= this.listTop && mouseY <= this.listBottom;
   }

   private void setScrollFromMouse(double mouseY) {
      int maxScrollOffset = this.maxScrollOffset();
      if (maxScrollOffset > 0) {
         int trackHeight = Math.max(1, this.listBottom - this.listTop);
         int scrollbarThumbHeight = this.scrollbarThumbHeight(trackHeight);
         double travel = Math.max(1, trackHeight - scrollbarThumbHeight);
         double fraction = (mouseY - this.listTop - scrollbarThumbHeight / 2.0) / travel;
         this.scrollOffset = (int)Math.round(Math.max(0.0, Math.min(1.0, fraction)) * maxScrollOffset);
         this.updateRows();
      }
   }

   private int scrollbarThumbHeight(int trackHeight) {
      int rows = Math.max(1, this.filtered.size());
      return Math.max(18, Math.min(trackHeight, (int)Math.round(trackHeight * ((double)this.visibleRows / rows))));
   }

   @Override
   protected void renderLayout(DrawContext context, int mouseX, int mouseY, float delta) {
      this.renderWidgets(context, mouseX, mouseY, delta);
      context.drawText(this.textRenderer, this.title, this.windowX + WINDOW_PADDING, this.windowY + GuiPanels.TITLE_OFFSET, GuiPanels.PANEL_TEXT_COLOR, false);
      this.renderSearchClear(context, mouseX, mouseY);
      this.renderRowIcons(context);
      this.renderScrollbar(context);
      if (this.filtered.isEmpty()) {
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal("No matching seasonings"),
            this.insetX + this.insetWidth / 2,
            this.listTop + Math.max(8, (this.listBottom - this.listTop) / 2 - 4),
            10526880
         );
      }

      String footer = this.footerText(this.filtered.size(), tabLabel(lastGroup), this.exclusionMode() ? this.excluded.size() : 0);
      context.drawText(this.textRenderer, footer, this.windowX + WINDOW_PADDING, this.bottomRowY + (BACK_HEIGHT - 8) / 2, GuiPanels.PANEL_TEXT_COLOR, false);
      this.renderInUseMarkers(context, mouseX, mouseY);
   }

   /**
    * Frames the seasonings already in the calculator's slots in gold; the one this slot holds pulses and gets an
    * arrow. Then draws the tooltip of the icon under the mouse.
    */
   private void renderInUseMarkers(DrawContext context, int mouseX, int mouseY) {
      ItemStack hoveredStack = ItemStack.EMPTY;

      for (int i = 0; i < this.rowButtons.size(); i++) {
         int index = this.scrollOffset + i;
         if (index < 0 || index >= this.filtered.size()) {
            continue;
         }

         Seasoning seasoning = this.filtered.get(index);
         ButtonWidget button = this.rowButtons.get(i);
         int iconX = button.getX() - 20;
         int y = button.getY();
         if (seasoning != Seasoning.NONE && this.inUse.contains(seasoning)) {
            boolean current = seasoning == this.selected;
            int borderColor = current ? pulsingGold() : GOLD;
            context.drawBorder(iconX - 2, y - 2, this.rowButtonWidth + 23, 20, borderColor);
            context.fill(iconX - 2, y, iconX, y + 16, current ? borderColor : GOLD_SOFT);
            if (current) {
               context.fill(iconX - 10, y + 7, iconX - 4, y + 9, GOLD);
               context.fill(iconX - 5, y + 5, iconX - 4, y + 11, GOLD);
               context.fill(iconX - 4, y + 6, iconX - 3, y + 10, GOLD);
               context.fill(iconX - 3, y + 7, iconX - 2, y + 9, GOLD);
            }
         }

         if (mouseX >= iconX && mouseX < iconX + 16 && mouseY >= y && mouseY < y + 16) {
            hoveredStack = this.seasoningStack(seasoning);
         }
      }

      if (!hoveredStack.isEmpty()) {
         OverlayZ.push(context);

         try {
            context.drawItemTooltip(this.textRenderer, hoveredStack, mouseX, mouseY);
         } finally {
            OverlayZ.pop(context);
         }
      }
   }

   private static int pulsingGold() {
      double phase = System.currentTimeMillis() % 1650L / 1650.0 * Math.PI * 2.0;
      int alpha = (int)Math.round((Math.sin(phase) + 1.0) * 0.5 * 255.0);
      return alpha << 24 | 0xFFC42D;
   }

   private void renderRowIcons(DrawContext context) {
      for (int i = 0; i < this.rowButtons.size(); i++) {
         ButtonWidget button = this.rowButtons.get(i);
         int index;
         if (button.visible && (index = this.scrollOffset + i) >= 0 && index < this.filtered.size()) {
            Seasoning seasoning = this.filtered.get(index);
            int iconX = button.getX() - 16 - 4;
            int y = button.getY();
            context.fill(iconX, y, iconX + 16, y + 16, -1067491489);
            context.fill(iconX, y, iconX + 16, y + 1, -4737097);
            context.fill(iconX, y + 16 - 1, iconX + 16, y + 16, -4737097);
            context.fill(iconX, y, iconX + 1, y + 16, -4737097);
            context.fill(iconX + 16 - 1, y, iconX + 16, y + 16, -4737097);
            ItemStack seasoningStack = this.seasoningStack(seasoning);
            if (!seasoningStack.isEmpty()) {
               context.drawItem(seasoningStack, iconX, y);
            }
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

   private void renderScrollbar(DrawContext context) {
      int barX = this.left + this.boxWidth - 5;
      int trackHeight = Math.max(1, this.listBottom - this.listTop);
      context.fill(barX, this.listTop, barX + 4, this.listBottom, 1345664309);
      if (this.maxScrollOffset() > 0) {
         int scrollbarThumbHeight = this.scrollbarThumbHeight(trackHeight);
         int thumbY = this.listTop + (int)Math.round((trackHeight - scrollbarThumbHeight) * ((double)this.scrollOffset / this.maxScrollOffset()));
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

   @Override
   public void close() {
      MinecraftClient.getInstance().setScreen(this.parent);
   }

   @Override
   public boolean shouldPause() {
      return false;
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      // While typing in search, only Escape leaves; letters bound to inventory/calculator keys must reach the field.
      if (keyCode != 256 && this.searchField != null && this.searchField.isFocused()) {
         super.keyPressed(keyCode, scanCode, modifiers);
         return true;
      }

      if (keyCode == GLFW.GLFW_KEY_ESCAPE
         || this.client.options.inventoryKey.matchesKey(keyCode, scanCode)
         || PokeSnackCalcClient.matchesOpenCalculatorKey(keyCode, scanCode)) {
         this.close();
         return true;
      }

      return super.keyPressed(keyCode, scanCode, modifiers);
   }
}
