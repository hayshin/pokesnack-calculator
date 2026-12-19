package dev.hayshin.pokesnackcalc.client;

import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.widget.ButtonWidget;

/** Keeps a clicked button from staying highlighted as focused once the mouse has left it. */
final class ButtonFocus {
   private ButtonFocus() {
   }

   /** Unfocuses every button under {@code parent} after a handled left click, and passes {@code handled} through. */
   static boolean clearAfterClick(boolean handled, ParentElement parent, int button) {
      if (handled && button == 0) {
         clear(parent);
      }

      return handled;
   }

   private static void clear(ParentElement parent) {
      for (Element child : parent.children()) {
         if (child instanceof ButtonWidget widget) {
            widget.setFocused(false);
         } else if (child instanceof ParentElement nested) {
            clear(nested);
         }
      }
   }
}
