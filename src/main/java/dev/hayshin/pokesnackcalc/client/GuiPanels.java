package dev.hayshin.pokesnackcalc.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/**
 * The vanilla window look shared by the calculator and its pickers: the light panel, sunken insets, and the size and
 * place of the centered window, so switching between those screens does not move the window's top edge.
 */
public final class GuiPanels {
   /** Vanilla panel art, 9-sliced to the window's size: the panel is 248×166 in a 256×256 texture with 4px corners. */
   private static final Identifier PANEL_TEXTURE = Identifier.ofVanilla("textures/gui/demo_background.png");
   private static final int PANEL_TEXTURE_WIDTH = 248;
   private static final int PANEL_TEXTURE_HEIGHT = 166;
   private static final int PANEL_CORNER = 4;
   /** Space between the panel's border and its controls. */
   public static final int WINDOW_PADDING = 7;
   public static final int WINDOW_MAX_WIDTH = 520;
   public static final int WINDOW_MAX_HEIGHT = 300;
   public static final int WINDOW_MIN_HEIGHT = 160;
   /** Margin kept between the window (tabs included) and the screen edge. */
   public static final int WINDOW_MARGIN = 4;
   /** How far the calculator's Snack/Bait tabs stick out above the window; the pickers leave the same room. */
   public static final int TAB_HEIGHT = 16;
   public static final int PANEL_COLOR = 0xFFC6C6C6;
   /** Text on the panel, as in vanilla container titles; drawn without shadow. */
   public static final int PANEL_TEXT_COLOR = 0x404040;
   /** Fill of the dark inset that holds a list, a grid or the results. */
   public static final int DARK_INSET_COLOR = 0xFF262626;
   /** Y of the title text, from the window's top. */
   public static final int TITLE_OFFSET = 6;
   /** Y of the first control under the title, from the window's top. */
   public static final int CONTENT_OFFSET = 18;

   private GuiPanels() {
   }

   /** The widest window that fits a screen this wide. */
   public static int maxWindowWidth(int screenWidth) {
      return Math.min(WINDOW_MAX_WIDTH, screenWidth - 2 * WINDOW_MARGIN);
   }

   /** The window's height on a screen this tall: capped, and leaving room for the tabs above it. */
   public static int windowHeight(int screenHeight) {
      return Math.max(WINDOW_MIN_HEIGHT, Math.min(WINDOW_MAX_HEIGHT, screenHeight - 2 * WINDOW_MARGIN - TAB_HEIGHT));
   }

   /** The window's top: centered together with the tabs above it. */
   public static int windowY(int screenHeight, int windowHeight) {
      return (screenHeight - windowHeight + TAB_HEIGHT) / 2;
   }

   /** The vanilla panel (as in the demo screen), 9-sliced: corners stay as they are, edges and middle stretch. */
   public static void drawPanel(DrawContext context, int x, int y, int width, int height) {
      int c = PANEL_CORNER;
      int midWidth = width - 2 * c;
      int midHeight = height - 2 * c;
      int texMidWidth = PANEL_TEXTURE_WIDTH - 2 * c;
      int texMidHeight = PANEL_TEXTURE_HEIGHT - 2 * c;
      int rightU = PANEL_TEXTURE_WIDTH - c;
      int bottomV = PANEL_TEXTURE_HEIGHT - c;
      panelPiece(context, x, y, c, c, 0, 0, c, c);
      panelPiece(context, x + c, y, midWidth, c, c, 0, texMidWidth, c);
      panelPiece(context, x + width - c, y, c, c, rightU, 0, c, c);
      panelPiece(context, x, y + c, c, midHeight, 0, c, c, texMidHeight);
      panelPiece(context, x + c, y + c, midWidth, midHeight, c, c, texMidWidth, texMidHeight);
      panelPiece(context, x + width - c, y + c, c, midHeight, rightU, c, c, texMidHeight);
      panelPiece(context, x, y + height - c, c, c, 0, bottomV, c, c);
      panelPiece(context, x + c, y + height - c, midWidth, c, c, bottomV, texMidWidth, c);
      panelPiece(context, x + width - c, y + height - c, c, c, rightU, bottomV, c, c);
   }

   private static void panelPiece(DrawContext context, int x, int y, int width, int height, int u, int v, int regionWidth, int regionHeight) {
      if (width > 0 && height > 0) {
         context.drawTexture(PANEL_TEXTURE, x, y, width, height, u, v, regionWidth, regionHeight, 256, 256);
      }
   }

   /** A sunken box like an inventory slot's: dark top and left edge, white bottom and right edge. */
   public static void drawInset(DrawContext context, int x, int y, int width, int height, int fillColor) {
      context.fill(x, y, x + width, y + height, fillColor);
      context.fill(x, y, x + width - 1, y + 1, 0xFF373737);
      context.fill(x, y, x + 1, y + height - 1, 0xFF373737);
      context.fill(x + 1, y + height - 1, x + width, y + height, 0xFFFFFFFF);
      context.fill(x + width - 1, y + 1, x + width, y + height, 0xFFFFFFFF);
   }
}
