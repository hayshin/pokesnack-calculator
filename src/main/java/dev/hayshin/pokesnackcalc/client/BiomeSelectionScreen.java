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

public final class BiomeSelectionScreen extends Screen {
   private static final int ROW_HEIGHT = 18;
   private static final int BUTTON_HEIGHT = 16;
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

   public BiomeSelectionScreen(Screen parent, List<String> texts, String selectedBiome, Consumer<String> onSelected) {
      this(parent, "biome", texts, selectedBiome, BiomeCatalog::friendlyName, onSelected);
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
   protected void init() {
      int number = this.sourceBiomes.stream().map(this.labeler).mapToInt(text -> this.textRenderer.getWidth(text)).max().orElse(120);
      int min = Math.min(this.width - 24, Math.max(180, number + 22));
      int value = (this.width - min) / 2;
      this.boxWidth = min;
      this.left = value;
      this.searchField = new TextFieldWidget(this.textRenderer, value, 34, min, 18, Text.literal("Search " + this.noun + "s"));
      this.searchField.setMaxLength(100);
      this.searchField.setPlaceholder(Text.literal("Search " + this.noun + " names..."));
      this.searchField.setChangedListener(item -> {
         this.scrollOffset = 0;
         this.rebuildFilter();
      });
      this.addDrawableChild(this.searchField);
      this.searchClearX = value + min - 14 - 2;
      this.searchClearY = 36;
      byte number2 = 58;
      int max = Math.max(number2 + 18, this.height - 58);
      this.listTop = number2;
      this.listBottom = max;
      this.visibleRows = Math.max(1, (max - number2) / 18);
      this.rowButtons.clear();

      for (int i = 0; i < this.visibleRows; i++) {
         int value2 = i;
         ButtonWidget button = ButtonWidget.builder(Text.empty(), item -> this.selectRow(value2))
            .dimensions(value, number2 + i * 18, Math.max(20, min - 7), 16)
            .build();
         this.rowButtons.add(button);
         this.addDrawableChild(button);
      }

      this.addDrawableChild(ButtonWidget.builder(Text.literal("Back"), item -> this.close()).dimensions(this.width / 2 - 40, this.height - 27, 80, 18).build());
      this.rebuildFilter();
      this.setInitialFocus(this.searchField);
   }

   private void rebuildFilter() {
      String text = this.searchField == null ? "" : this.searchField.getText().trim().toLowerCase(Locale.ROOT);
      this.filtered = this.sourceBiomes
         .stream()
         .filter(
            item -> text.isBlank()
               || item.toLowerCase(Locale.ROOT).contains(text)
               || this.labeler.apply(item).toLowerCase(Locale.ROOT).contains(text)
         )
         .toList();
      this.scrollOffset = Math.min(this.scrollOffset, Math.max(0, this.filtered.size() - this.visibleRows));
      this.updateRows();
   }

   private void updateRows() {
      if (!this.rowButtons.isEmpty()) {
         for (int i = 0; i < this.visibleRows; i++) {
            ButtonWidget button = this.rowButtons.get(i);
            int number = this.scrollOffset + i;
            if (number < this.filtered.size()) {
               String text = this.filtered.get(number);
               String value = text.equals(this.selectedBiome) ? "✓ " : "";
               button.setMessage(Text.literal(value + this.labeler.apply(text)));
               button.visible = true;
               button.active = true;
            } else {
               button.visible = false;
               button.active = false;
            }
         }
      }
   }

   private void selectRow(int number) {
      int value = this.scrollOffset + number;
      if (value >= 0 && value < this.filtered.size()) {
         String text = this.filtered.get(value);
         if (this.onSelected != null) {
            this.onSelected.accept(text);
         }

         MinecraftClient.getInstance().setScreen(this.parent);
      }
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (!this.filtered.isEmpty() && verticalAmount != 0.0) {
         int max = Math.max(0, this.filtered.size() - this.visibleRows);
         this.scrollOffset = Math.max(0, Math.min(max, this.scrollOffset + (verticalAmount < 0.0 ? 3 : -3)));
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

   @Override
   public void render(DrawContext context, int mouseX, int mouseY, float delta) {
      super.render(context, mouseX, mouseY, delta);
      context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 16777215);
      this.renderSearchClear(context, mouseX, mouseY);
      this.renderScrollbar(context);
      if (this.filtered.isEmpty()) {
         context.drawCenteredTextWithShadow(
            this.textRenderer,
            Text.literal("No matching " + this.noun + "s"),
            this.width / 2,
            this.listTop + Math.max(8, (this.listBottom - this.listTop) / 2 - 4),
            10526880
         );
      }

      context.drawCenteredTextWithShadow(
         this.textRenderer,
         Text.literal(this.filtered.size() + " " + this.noun + (this.filtered.size() == 1 ? "" : "s") + " available"),
         this.width / 2,
         this.height - 42,
         10526880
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

   private boolean isOnScrollbar(double amount, double value) {
      int number = this.left + this.boxWidth - 5;
      return amount >= number && amount <= number + 4 && value >= this.listTop && value <= this.listBottom;
   }

   private int scrollbarThumbHeight() {
      int max = Math.max(1, this.listBottom - this.listTop);
      int number = Math.max(1, this.filtered.size());
      return Math.max(18, Math.min(max, (int)Math.round(max * ((double)this.visibleRows / number))));
   }

   private void setScrollFromMouse(double amount) {
      int maxScrollOffset = this.maxScrollOffset();
      if (maxScrollOffset > 0) {
         int max = Math.max(1, this.listBottom - this.listTop);
         int scrollbarThumbHeight = this.scrollbarThumbHeight();
         double value = Math.max(1, max - scrollbarThumbHeight);
         double amount2 = (amount - this.listTop - scrollbarThumbHeight / 2.0) / value;
         this.scrollOffset = (int)Math.round(Math.max(0.0, Math.min(1.0, amount2)) * maxScrollOffset);
         this.updateRows();
      }
   }

   private void renderScrollbar(DrawContext context) {
      int number = this.left + this.boxWidth - 5;
      context.fill(number, this.listTop, number + 4, this.listBottom, 1345664309);
      int maxScrollOffset = this.maxScrollOffset();
      if (maxScrollOffset > 0) {
         int scrollbarThumbHeight = this.scrollbarThumbHeight();
         int value = this.listTop + (int)Math.round((this.listBottom - this.listTop - scrollbarThumbHeight) * ((double)this.scrollOffset / maxScrollOffset));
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
}
