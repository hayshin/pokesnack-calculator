package dev.hayshin.pokesnackcalc.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;

/** Small pixel-drawn icons on the K screen's buttons, and the frame that marks a toggle as on. */
final class ButtonGlyphs {
   private ButtonGlyphs() {
   }

   static void cycle(DrawContext context, ButtonWidget button) {
      if (button != null) {
         int x = button.getX() + 4;
         int y = button.getY() + 5;
         int color = -1513240;
         context.fill(x + 2, y, x + 9, y + 1, color);
         context.fill(x + 8, y + 1, x + 10, y + 3, color);
         context.fill(x + 7, y + 3, x + 9, y + 4, color);
         context.fill(x + 1, y + 7, x + 8, y + 8, color);
         context.fill(x, y + 5, x + 2, y + 7, color);
         context.fill(x + 1, y + 4, x + 3, y + 5, color);
      }
   }

   static void reload(DrawContext context, ButtonWidget button) {
      if (button != null) {
         int x = button.getX() + 5;
         int y = button.getY() + 5;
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
   static void crosshair(DrawContext context, ButtonWidget button) {
      if (button != null) {
         int x = button.getX() + 5;
         int y = button.getY() + 5;
         int color = button.active ? -1513240 : -7829368;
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

   static void copy(DrawContext context, ButtonWidget button) {
      if (button != null) {
         int x = button.getX() + 6;
         int y = button.getY() + 5;
         int color = button.active ? -1513240 : -7829368;
         context.fill(x + 2, y, x + 8, y + 1, color);
         context.fill(x + 7, y, x + 8, y + 7, color);
         context.fill(x + 2, y, x + 3, y + 3, color);
         context.fill(x, y + 3, x + 6, y + 4, color);
         context.fill(x, y + 3, x + 1, y + 10, color);
         context.fill(x, y + 9, x + 6, y + 10, color);
         context.fill(x + 5, y + 6, x + 6, y + 10, color);
      }
   }

   /** A one-pixel frame around a button, marking an option that is on. */
   static void highlight(DrawContext context, ButtonWidget button, int color) {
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
}
