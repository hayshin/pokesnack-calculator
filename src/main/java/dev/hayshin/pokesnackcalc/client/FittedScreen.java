package dev.hayshin.pokesnackcalc.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.Window;
import net.minecraft.text.Text;

/**
 * A screen that uses Minecraft's GUI scale, and only steps down to a smaller whole scale when its layout would not fit,
 * the way vanilla's Auto scale does.
 *
 * <p>When the layout fits (the normal case) the fit scale is 1 and the screen behaves like any vanilla screen. Otherwise
 * {@link #width} and {@link #height} become the virtual size at the smaller scale, and rendering and mouse input are
 * converted. The chosen scale is always a whole number of physical pixels per GUI pixel, so text and sprites stay sharp.
 *
 * <p>Subclasses implement {@link #initLayout()} and {@link #renderLayout} instead of {@code init} and {@code render},
 * and override the {@code onMouse*} methods instead of the {@code mouse*} ones. {@link #renderWidgets} and
 * {@code super.onMouse*} reach the plain {@link Screen} behavior.
 */
public abstract class FittedScreen extends Screen {
   private double fitScale = 1.0;

   protected FittedScreen(Text title) {
      super(title);
   }

   /** The smallest width, in GUI pixels, the layout works at. */
   protected abstract int minLayoutWidth();

   /** The smallest height, in GUI pixels, the layout works at. */
   protected abstract int minLayoutHeight();

   /**
    * The larger of {@code own} and {@code parent}'s minimum width, for a screen opened over another fitted screen. Both
    * then step down to the same scale, so switching between them doesn't change the window's size or the text size.
    */
   protected static int minWidthWithParent(Screen parent, int own) {
      return parent instanceof FittedScreen fitted ? Math.max(own, fitted.minLayoutWidth()) : own;
   }

   /** The height counterpart of {@link #minWidthWithParent}. */
   protected static int minHeightWithParent(Screen parent, int own) {
      return parent instanceof FittedScreen fitted ? Math.max(own, fitted.minLayoutHeight()) : own;
   }

   protected abstract void initLayout();

   protected abstract void renderLayout(DrawContext context, int mouseX, int mouseY, float delta);

   @Override
   protected final void init() {
      this.fitScale = 1.0;

      try {
         Window window = this.client.getWindow();
         int guiScale = Math.max(1, (int)Math.round(window.getScaleFactor()));
         int framebufferWidth = window.getFramebufferWidth();
         int framebufferHeight = window.getFramebufferHeight();
         int minWidth = this.minLayoutWidth();
         int minHeight = this.minLayoutHeight();
         int scale = guiScale;

         while (scale > 1 && (framebufferWidth / scale < minWidth || framebufferHeight / scale < minHeight)) {
            scale--;
         }

         if (scale != guiScale) {
            this.fitScale = (double)scale / guiScale;
            this.width = Math.max(1, framebufferWidth / scale);
            this.height = Math.max(1, framebufferHeight / scale);
         } else {
            this.width = window.getScaledWidth();
            this.height = window.getScaledHeight();
         }
      } catch (Throwable error) {
         this.fitScale = 1.0;
      }

      this.initLayout();
   }

   /** The ratio between this screen's GUI pixels and Minecraft's; 1 unless the layout had to step down. */
   protected final double fitScale() {
      return this.fitScale;
   }

   /** Converts a GUI coordinate of this screen to Minecraft's GUI space, rounding down; for scissor rectangles. */
   protected final int toWindowFloor(int coordinate) {
      return (int)Math.floor(coordinate * this.fitScale);
   }

   /** Converts a GUI coordinate of this screen to Minecraft's GUI space, rounding up; for scissor rectangles. */
   protected final int toWindowCeil(int coordinate) {
      return (int)Math.ceil(coordinate * this.fitScale);
   }

   /**
    * {@link DrawContext#enableScissor} for a rectangle in this screen's coordinates. The plain call ignores the fit
    * scale, so it would clip the wrong area whenever the screen is scaled down.
    */
   protected final void enableLayoutScissor(DrawContext context, int x1, int y1, int x2, int y2) {
      context.enableScissor(this.toWindowFloor(x1), this.toWindowFloor(y1), this.toWindowCeil(x2), this.toWindowCeil(y2));
   }

   private double fromWindow(double coordinate) {
      return coordinate / this.fitScale;
   }

   @Override
   public final void render(DrawContext context, int mouseX, int mouseY, float delta) {
      int layoutMouseX = (int)Math.floor(this.fromWindow(mouseX));
      int layoutMouseY = (int)Math.floor(this.fromWindow(mouseY));
      if (this.fitScale == 1.0) {
         this.renderLayout(context, layoutMouseX, layoutMouseY, delta);
         return;
      }

      context.getMatrices().push();

      try {
         context.getMatrices().scale((float)this.fitScale, (float)this.fitScale, 1.0F);
         this.renderLayout(context, layoutMouseX, layoutMouseY, delta);
      } finally {
         context.getMatrices().pop();
      }
   }

   /** The plain {@link Screen} render: background and widgets. */
   protected final void renderWidgets(DrawContext context, int mouseX, int mouseY, float delta) {
      super.render(context, mouseX, mouseY, delta);
   }

   @Override
   public final boolean mouseClicked(double mouseX, double mouseY, int button) {
      return this.onMouseClicked(this.fromWindow(mouseX), this.fromWindow(mouseY), button);
   }

   @Override
   public final boolean mouseReleased(double mouseX, double mouseY, int button) {
      return this.onMouseReleased(this.fromWindow(mouseX), this.fromWindow(mouseY), button);
   }

   @Override
   public final boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      return this.onMouseDragged(this.fromWindow(mouseX), this.fromWindow(mouseY), button, this.fromWindow(deltaX), this.fromWindow(deltaY));
   }

   @Override
   public final boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      return this.onMouseScrolled(this.fromWindow(mouseX), this.fromWindow(mouseY), horizontalAmount, verticalAmount);
   }

   @Override
   public final void mouseMoved(double mouseX, double mouseY) {
      super.mouseMoved(this.fromWindow(mouseX), this.fromWindow(mouseY));
   }

   protected boolean onMouseClicked(double mouseX, double mouseY, int button) {
      return super.mouseClicked(mouseX, mouseY, button);
   }

   protected boolean onMouseReleased(double mouseX, double mouseY, int button) {
      return super.mouseReleased(mouseX, mouseY, button);
   }

   protected boolean onMouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
   }

   protected boolean onMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
   }
}
