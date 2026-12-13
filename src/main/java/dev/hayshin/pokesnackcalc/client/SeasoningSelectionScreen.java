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

public final class SeasoningSelectionScreen extends Screen {
   private static final int ROW_HEIGHT = 18;
   private static final int BUTTON_HEIGHT = 16;
   private static final int ICON_BOX = 16;
   private static Seasoning.PickerGroup lastGroup = Seasoning.PickerGroup.ALL;
   private final Screen parent;
   private final Seasoning selected;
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

   public SeasoningSelectionScreen(Screen parent, Seasoning seasoning, Consumer<Seasoning> onSelected) {
      super(Text.literal("Select seasoning"));
      this.parent = parent;
      this.selected = seasoning == null ? Seasoning.NONE : seasoning;
      this.onSelected = onSelected;
      this.excluded = null;
      this.onExclusionsChanged = null;
   }

   private SeasoningSelectionScreen(Screen parent, Set<String> excluded, Consumer<Set<String>> onExclusionsChanged) {
      super(Text.literal("Exclude ingredients from best-snack search (click to toggle)"));
      this.parent = parent;
      this.selected = Seasoning.NONE;
      this.onSelected = null;
      this.excluded = new LinkedHashSet<>(excluded);
      this.onExclusionsChanged = onExclusionsChanged;
   }

   /** A picker where clicking an ingredient toggles whether the optimizer may use it; each toggle is saved. */
   public static SeasoningSelectionScreen forExclusions(Screen parent, Set<String> excluded, Consumer<Set<String>> onExclusionsChanged) {
      return new SeasoningSelectionScreen(parent, excluded, onExclusionsChanged);
   }

   private boolean exclusionMode() {
      return this.excluded != null;
   }

   @Override
   protected void init() {
      int number = Arrays.stream(Seasoning.values()).map(item -> item.displayName).mapToInt(text -> this.textRenderer.getWidth(text)).max().orElse(160);
      this.rowButtonWidth = Math.min(this.width - 76, Math.max(190, number + 22));
      this.boxWidth = Math.min(this.width - 20, this.rowButtonWidth + 16 + 18);
      this.left = (this.width - this.boxWidth) / 2;
      this.searchField = new TextFieldWidget(this.textRenderer, this.left, 32, this.boxWidth, 18, Text.literal("Search seasonings"));
      this.searchField.setMaxLength(100);
      this.searchField.setPlaceholder(Text.literal("Search berry or effect..."));
      this.searchField.setChangedListener(item -> {
         this.scrollOffset = 0;
         this.rebuildFilter();
      });
      this.addDrawableChild(this.searchField);
      this.searchClearX = this.left + this.boxWidth - 14 - 2;
      this.searchClearY = 34;
      Seasoning.PickerGroup[] values = Seasoning.PickerGroup.values();
      byte value = 3;
      int max = Math.max(44, (this.boxWidth - value * (values.length - 1)) / values.length);
      this.tabButtons.clear();

      for (int i = 0; i < values.length; i++) {
         Seasoning.PickerGroup pickerGroup = values[i];
         int number2 = this.left + i * (max + value);
         ButtonWidget addDrawableChild = this.addDrawableChild(ButtonWidget.builder(Text.literal(tabLabel(pickerGroup)), item -> {
            lastGroup = pickerGroup;
            this.scrollOffset = 0;
            this.rebuildFilter();
         }).dimensions(number2, 56, max, 17).build());
         this.tabButtons.add(addDrawableChild);
      }

      this.listTop = 79;
      this.listBottom = Math.max(this.listTop + 18, this.height - 56);
      this.visibleRows = Math.max(1, (this.listBottom - this.listTop) / 18);
      this.rowButtons.clear();

      for (int i = 0; i < this.visibleRows; i++) {
         int number2 = i;
         ButtonWidget button = ButtonWidget.builder(Text.empty(), item -> this.selectRow(number2))
            .dimensions(this.left + 16 + 4, this.listTop + i * 18, this.rowButtonWidth, 16)
            .build();
         this.rowButtons.add(button);
         this.addDrawableChild(button);
      }

      this.addDrawableChild(ButtonWidget.builder(Text.literal("Back"), item -> this.close()).dimensions(this.width / 2 - 40, this.height - 25, 80, 17).build());
      this.rebuildFilter();
      this.setInitialFocus(this.searchField);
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
      String text = this.searchField == null ? "" : this.searchField.getText().trim().toLowerCase(Locale.ROOT).replace('_', ' ');
      this.filtered = Arrays.stream(Seasoning.values())
         .filter(item -> item != Seasoning.NONE || !this.exclusionMode())
         .filter(item -> item == Seasoning.NONE || lastGroup == Seasoning.PickerGroup.ALL || item.pickerGroup() == lastGroup)
         .filter(item -> text.isBlank() || item.searchText().contains(text))
         .toList();
      this.scrollOffset = Math.max(0, Math.min(this.maxScrollOffset(), this.scrollOffset));
      this.updateTabs();
      this.updateRows();
   }

   private void updateTabs() {
      Seasoning.PickerGroup[] values = Seasoning.PickerGroup.values();

      for (int i = 0; i < this.tabButtons.size() && i < values.length; i++) {
         ButtonWidget button = this.tabButtons.get(i);
         Seasoning.PickerGroup pickerGroup = values[i];
         button.setMessage(Text.literal((pickerGroup == lastGroup ? "• " : "") + tabLabel(pickerGroup)));
      }
   }

   private void updateRows() {
      for (int i = 0; i < this.rowButtons.size(); i++) {
         ButtonWidget button = this.rowButtons.get(i);
         int number = this.scrollOffset + i;
         if (number < this.filtered.size()) {
            Seasoning seasoning = this.filtered.get(number);
            String text;
            if (this.exclusionMode()) {
               text = this.excluded.contains(seasoning.itemId()) ? "✗ " : "✓ ";
            } else {
               text = seasoning == this.selected ? "✓ " : "";
            }

            button.setMessage(Text.literal(text + seasoning.displayName));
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

   private void selectRow(int number) {
      int value = this.scrollOffset + number;
      if (value >= 0 && value < this.filtered.size() && this.exclusionMode()) {
         String itemId = this.filtered.get(value).itemId();
         if (!this.excluded.remove(itemId)) {
            this.excluded.add(itemId);
         }

         if (this.onExclusionsChanged != null) {
            this.onExclusionsChanged.accept(Set.copyOf(this.excluded));
         }

         this.updateRows();
      } else if (value >= 0 && value < this.filtered.size()) {
         if (this.onSelected != null) {
            this.onSelected.accept(this.filtered.get(value));
         }

         MinecraftClient.getInstance().setScreen(this.parent);
      }
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (verticalAmount != 0.0 && this.maxScrollOffset() > 0) {
         this.scrollOffset = Math.max(0, Math.min(this.maxScrollOffset(), this.scrollOffset + (verticalAmount < 0.0 ? 2 : -2)));
         this.updateRows();
         return true;
      } else {
         return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
      }
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      if (button == 0 && this.searchClearVisible() && this.insideSearchClear(mouseX, mouseY)) {
         this.searchField.setText("");
         return true;
      } else if (button == 0 && this.isOnScrollbar(mouseX, mouseY) && this.maxScrollOffset() > 0) {
         this.draggingScrollbar = true;
         this.setScrollFromMouse(mouseY);
         return true;
      } else {
         return SeasoningUiHelper.afterMouseClicked(super.mouseClicked(mouseX, mouseY, button), this, button);
      }
   }

   @Override
   public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      if (button == 0 && this.draggingScrollbar) {
         this.setScrollFromMouse(mouseY);
         return true;
      } else {
         return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
      }
   }

   @Override
   public boolean mouseReleased(double mouseX, double mouseY, int button) {
      if (button == 0 && this.draggingScrollbar) {
         this.draggingScrollbar = false;
         return true;
      } else {
         return super.mouseReleased(mouseX, mouseY, button);
      }
   }

   private boolean isOnScrollbar(double amount, double value) {
      int number = this.left + this.boxWidth - 5;
      return amount >= number && amount <= number + 4 && value >= this.listTop && value <= this.listBottom;
   }

   private void setScrollFromMouse(double amount) {
      int maxScrollOffset = this.maxScrollOffset();
      if (maxScrollOffset > 0) {
         int max = Math.max(1, this.listBottom - this.listTop);
         int scrollbarThumbHeight = this.scrollbarThumbHeight(max);
         double value = Math.max(1, max - scrollbarThumbHeight);
         double amount2 = (amount - this.listTop - scrollbarThumbHeight / 2.0) / value;
         this.scrollOffset = (int)Math.round(Math.max(0.0, Math.min(1.0, amount2)) * maxScrollOffset);
         this.updateRows();
      }
   }

   private int scrollbarThumbHeight(int number) {
      int max = Math.max(1, this.filtered.size());
      return Math.max(18, Math.min(number, (int)Math.round(number * ((double)this.visibleRows / max))));
   }

   @Override
   public void render(DrawContext context, int mouseX, int mouseY, float delta) {
      super.render(context, mouseX, mouseY, delta);
      context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 16777215);
      this.renderSearchClear(context, mouseX, mouseY);
      this.renderRowIcons(context);
      this.renderScrollbar(context);
      if (this.filtered.isEmpty()) {
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal("No matching seasonings"),
            this.width / 2,
            this.listTop + Math.max(8, (this.listBottom - this.listTop) / 2 - 4),
            10526880
         );
      }

      String text = this.filtered.size() + " seasoning" + (this.filtered.size() == 1 ? "" : "s") + " • " + tabLabel(lastGroup)
         + (this.exclusionMode() ? " • " + this.excluded.size() + " excluded" : "");
      context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(text), this.width / 2, this.height - 42, 10526880);
      SeasoningUiHelper.afterPickerRender(this, context, mouseX, mouseY);
   }

   private void renderRowIcons(DrawContext context) {
      for (int i = 0; i < this.rowButtons.size(); i++) {
         ButtonWidget button = this.rowButtons.get(i);
         int number;
         if (button.visible && (number = this.scrollOffset + i) >= 0 && number < this.filtered.size()) {
            Seasoning seasoning = this.filtered.get(number);
            int value = button.getX() - 16 - 4;
            int y = button.getY();
            context.fill(value, y, value + 16, y + 16, -1067491489);
            context.fill(value, y, value + 16, y + 1, -4737097);
            context.fill(value, y + 16 - 1, value + 16, y + 16, -4737097);
            context.fill(value, y, value + 1, y + 16, -4737097);
            context.fill(value + 16 - 1, y, value + 16, y + 16, -4737097);
            ItemStack seasoningStack = this.seasoningStack(seasoning);
            if (!seasoningStack.isEmpty()) {
               context.drawItem(seasoningStack, value, y);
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
      int number = this.left + this.boxWidth - 5;
      int max = Math.max(1, this.listBottom - this.listTop);
      context.fill(number, this.listTop, number + 4, this.listBottom, 1345664309);
      if (this.maxScrollOffset() > 0) {
         int scrollbarThumbHeight = this.scrollbarThumbHeight(max);
         int value = this.listTop + (int)Math.round((max - scrollbarThumbHeight) * ((double)this.scrollOffset / this.maxScrollOffset()));
         context.fill(number, value, number + 4, value + scrollbarThumbHeight, this.draggingScrollbar ? -2039584 : -5592406);
      }
   }

   private boolean searchClearVisible() {
      return this.searchField != null && !this.searchField.getText().isBlank();
   }

   private boolean insideSearchClear(double amount, double value) {
      return amount >= this.searchClearX && amount < this.searchClearX + 14 && value >= this.searchClearY && value < this.searchClearY + 14;
   }

   private void renderSearchClear(DrawContext context, int number, int value) {
      if (this.searchClearVisible()) {
         boolean insideSearchClear = this.insideSearchClear(number, value);
         context.fill(this.searchClearX, this.searchClearY, this.searchClearX + 14, this.searchClearY + 14, insideSearchClear ? -8947849 : -11250604);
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
      return SeasoningUiHelper.handlePickerKey(this, keyCode, scanCode, modifiers) ? true : super.keyPressed(keyCode, scanCode, modifiers);
   }
}
