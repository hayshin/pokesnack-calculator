package dev.hayshin.pokesnackcalc.client;

import net.minecraft.client.gui.DrawContext;

/** Lifts what is drawn between {@link #push} and {@link #pop} above items and widgets, for tooltips and overlays. */
public final class OverlayZ {
   private static final float Z = 900.0F;

   private OverlayZ() {
   }

   public static void push(DrawContext context) {
      context.getMatrices().push();
      context.getMatrices().translate(0.0F, 0.0F, Z);
   }

   public static void pop(DrawContext context) {
      context.getMatrices().pop();
   }
}
