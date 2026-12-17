package dev.hayshin.pokesnackcalc.client;

import java.lang.reflect.Field;
import net.minecraft.client.gui.screen.ingame.HandledScreen;

/**
 * Reads and moves a container screen's top-left corner. The fields are protected, so this goes through reflection
 * with both the Yarn name (dev) and the intermediary name (production).
 */
final class PotScreenFields {
   private static final Field X = find("x", "field_2776");
   private static final Field Y = find("y", "field_2800");

   private PotScreenFields() {
   }

   static boolean available() {
      return X != null && Y != null;
   }

   static int x(HandledScreen<?> screen) {
      return read(X, screen);
   }

   static int y(HandledScreen<?> screen) {
      return read(Y, screen);
   }

   static void setX(HandledScreen<?> screen, int x) {
      try {
         X.setInt(screen, x);
      } catch (ReflectiveOperationException | RuntimeException ignored) {
      }
   }

   private static int read(Field field, HandledScreen<?> screen) {
      try {
         return field.getInt(screen);
      } catch (ReflectiveOperationException | RuntimeException ignored) {
         return 0;
      }
   }

   private static Field find(String... names) {
      for (String name : names) {
         try {
            Field field = HandledScreen.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
         } catch (NoSuchFieldException ignored) {
         } catch (RuntimeException ignored) {
            return null;
         }
      }

      return null;
   }
}
