package dev.hayshin.pokesnackcalc.client;

import java.lang.reflect.Field;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ButtonWidget.PressAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public final class PokeSnackIconButton extends ButtonWidget {
   private static final Identifier POKE_SNACK_ID = Identifier.of("cobblemon", "poke_snack");

   public PokeSnackIconButton(int x, int y, PressAction onPress) {
      super(x, y, 20, 20, Text.empty(), onPress, DEFAULT_NARRATION_SUPPLIER);
      this.setTooltip(Tooltip.of(Text.literal("Open PokeSnack Calculator")));
   }

   public void anchorRightOf(Screen screen, int scaledWidth) {
      this.updateRightAnchor(screen, scaledWidth);
      ScreenEvents.beforeRender(screen).register((currentScreen, context, mouseX, mouseY, tickDelta) -> {
         this.restoreIfRemoved(currentScreen);
         this.updateRightAnchor(currentScreen, scaledWidth);
      });
   }

   private void restoreIfRemoved(Screen screen) {
      if (!Screens.getButtons(screen).contains(this)) {
         Screens.getButtons(screen).add(this);
      }
   }

   private void updateRightAnchor(Screen screen, int scaledWidth) {
      Integer screenX = intField(screen, "x", "field_2776");
      Integer backgroundWidth = intField(screen, "backgroundWidth", "field_2792");
      int x = screenX != null && backgroundWidth != null
         ? screenX + backgroundWidth + 4
         : scaledWidth / 2 + 92;
      this.setX(Math.max(4, Math.min(scaledWidth - this.getWidth() - 4, x)));
   }

   private static Integer intField(Object target, String... names) {
      for (String name : names) {
         Class<?> type = target.getClass();

         while (type != null) {
            try {
               Field field = type.getDeclaredField(name);
               field.setAccessible(true);
               return field.getInt(target);
            } catch (NoSuchFieldException ignored) {
               type = type.getSuperclass();
            } catch (ReflectiveOperationException | RuntimeException ignored) {
               break;
            }
         }
      }

      return null;
   }

   @Override
   protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
      super.renderWidget(context, mouseX, mouseY, delta);
      Item item = Registries.ITEM.get(POKE_SNACK_ID);
      ItemStack stack = item == null ? ItemStack.EMPTY : new ItemStack(item);
      if (!stack.isEmpty()) {
         context.drawItem(stack, this.getX() + 2, this.getY() + 2);
      }
   }
}
