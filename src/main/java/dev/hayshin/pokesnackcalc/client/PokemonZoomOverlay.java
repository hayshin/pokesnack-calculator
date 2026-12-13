package dev.hayshin.pokesnackcalc.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class PokemonZoomOverlay {
   private static final double MIN_ICON_SCALE = 1.0;
   private static final double MAX_ICON_SCALE = 5.0;
   private static final double ICON_STEP = 1.0;
   private static final double DEFAULT_ICON_SCALE = 1.0;
   private static final double MIN_BOX_SCALE = 0.1;
   private static final double MAX_BOX_SCALE = 5.0;
   private static final double BOX_STEP = 0.1;
   private static final double DEFAULT_BOX_SCALE = 1.0;
   private static final int BASE_ICON = 32;
   private static final int BASE_BOX = 48;
   private static final int CONTROL_WIDTH = 126;
   private static final int CONTROL_HEIGHT = 18;
   private static final int CONTROL_GAP = 6;
   private static final int TRACK_LEFT = 54;
   private static final int TRACK_RIGHT = 118;
   private static final Path ICON_SCALE_FILE = Path.of("config", "pokesnack_calculator-pokemon-sprite-scale.txt");
   private static final Path BOX_SCALE_FILE = Path.of("config", "pokesnack_calculator-pokemon-box-scale.txt");
   private static final Map<String, Field> SCREEN_FIELDS = new HashMap<>();
   private static Method fillMethod;
   private static Method drawStringMethod;
   private static Field textRendererField;
   private static double iconScale = loadScale(ICON_SCALE_FILE, 1.0, 1.0, 5.0, 1.0);
   private static double boxScale = loadScale(BOX_SCALE_FILE, 1.0, 0.1, 5.0, 0.1);
   private static PokemonZoomOverlay.DragTarget dragging = PokemonZoomOverlay.DragTarget.NONE;

   private PokemonZoomOverlay() {
   }

   public static int iconSize() {
      return Math.max(1, (int)Math.round(32.0 * iconScale));
   }

   public static int boxSize() {
      return Math.max(5, (int)Math.round(48.0 * boxScale));
   }

   public static boolean mouseClicked(Object value, double amount, double amount2, int number) {
      if (value == null) {
         return false;
      }

      int[][] controlBoxes = controlBoxes(value);
      if (controlBoxes == null) {
         return false;
      }

      if (number == 1) {
         if (inside(controlBoxes[0], amount, amount2)) {
            boxScale = 1.0;
            saveScale(BOX_SCALE_FILE, boxScale);
            invokeVoid(value, "onPokemonBoxScaleChanged");
            return true;
         } else if (inside(controlBoxes[1], amount, amount2)) {
            iconScale = 1.0;
            saveScale(ICON_SCALE_FILE, iconScale);
            return true;
         } else {
            return false;
         }
      } else {
         if (number != 0) {
            return false;
         }

         if (inside(controlBoxes[0], amount, amount2)) {
            dragging = PokemonZoomOverlay.DragTarget.BOX;
         } else {
            if (!inside(controlBoxes[1], amount, amount2)) {
               return false;
            }

            dragging = PokemonZoomOverlay.DragTarget.ICON;
         }

         updateFromMouse(value, amount);
         return true;
      }
   }

   public static boolean mouseScrolled(Object value, double amount, double amount2, double value2, double amount3) {
      if (value != null && amount3 != 0.0) {
         int[][] controlBoxes = controlBoxes(value);
         if (controlBoxes == null) {
            return false;
         }

         double value3 = amount3 > 0.0 ? 1.0 : -1.0;
         if (inside(controlBoxes[0], amount, amount2)) {
            double snap = snap(boxScale + value3 * 0.1, 0.1, 5.0, 0.1);
            if (Double.compare(snap, boxScale) != 0) {
               boxScale = snap;
               saveScale(BOX_SCALE_FILE, boxScale);
               invokeVoid(value, "onPokemonBoxScaleChanged");
            }

            return true;
         } else if (inside(controlBoxes[1], amount, amount2)) {
            iconScale = snap(iconScale + value3 * 1.0, 1.0, 5.0, 1.0);
            saveScale(ICON_SCALE_FILE, iconScale);
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean mouseDragged(Object value, double amount, double amount2, int number, double value2, double amount3) {
      if (number == 0 && dragging != PokemonZoomOverlay.DragTarget.NONE && value != null) {
         updateFromMouse(value, amount);
         return true;
      } else {
         return false;
      }
   }

   public static boolean mouseReleased(Object value, double amount, double amount2, int number) {
      if (number == 0 && dragging != PokemonZoomOverlay.DragTarget.NONE) {
         saveScale(ICON_SCALE_FILE, iconScale);
         saveScale(BOX_SCALE_FILE, boxScale);
         dragging = PokemonZoomOverlay.DragTarget.NONE;
         return true;
      } else {
         return false;
      }
   }

   public static void render(Object value, Object value2, int number, int number2) {
      if (value != null && value2 != null) {
         try {
            int[][] controlBoxes = controlBoxes(value);
            if (controlBoxes == null) {
               return;
            }

            drawControl(
               value, value2, controlBoxes[0], "Box: " + formatScale(boxScale) + "x", boxScale, 0.1, 5.0, 6, dragging == PokemonZoomOverlay.DragTarget.BOX, number, number2
            );
            drawControl(
               value, value2, controlBoxes[1], "Icon: " + formatScale(iconScale) + "x", iconScale, 1.0, 5.0, 5, dragging == PokemonZoomOverlay.DragTarget.ICON, number, number2
            );
         } catch (Throwable error) {
         }
      }
   }

   private static void drawControl(
      Object value, Object value2, int[] numbers, String text, double amount, double amount2, double amount3, int number, boolean flag, int number2, int number3
   ) throws ReflectiveOperationException {
      int value3 = numbers[0];
      int number4 = numbers[1];
      boolean inside = inside(numbers, number2, number3);
      fill(value2, value3, number4, value3 + 126, number4 + 18, !inside && !flag ? -401141223 : -265674192);
      fill(value2, value3, number4, value3 + 126, number4 + 1, -4737097);
      fill(value2, value3, number4 + 18 - 1, value3 + 126, number4 + 18, -4737097);
      fill(value2, value3, number4, value3 + 1, number4 + 18, -4737097);
      fill(value2, value3 + 126 - 1, number4, value3 + 126, number4 + 18, -4737097);
      drawString(value, value2, text, value3 + 5, number4 + 5, 16777215);
      int value4 = value3 + 54;
      int number5 = value3 + 118;
      int value5 = number4 + 9;
      fill(value2, value4, value5 - 1, number5 + 1, value5 + 1, -10066330);

      for (int i = 0; i < number; i++) {
         double amount5 = number <= 1 ? 0.0 : (double)i / (number - 1);
         int number7 = value4 + (int)Math.round((number5 - value4) * amount5);
         fill(value2, number7, value5 - 3, number7 + 1, value5 + 4, -7368817);
      }

      double amount4 = (amount - amount2) / (amount3 - amount2);
      int number6 = value4 + (int)Math.round((number5 - value4) * amount4);
      int value6 = flag ? -137 : -10163;
      fill(value2, value4, value5 - 1, number6 + 1, value5 + 1, value6);
      fill(value2, number6 - 2, value5 - 5, number6 + 3, value5 + 6, value6);
   }

   private static void updateFromMouse(Object value, double amount) {
      int[][] controlBoxes = controlBoxes(value);
      if (controlBoxes != null && dragging != PokemonZoomOverlay.DragTarget.NONE) {
         int[] numbers = dragging == PokemonZoomOverlay.DragTarget.BOX ? controlBoxes[0] : controlBoxes[1];
         int number = numbers[0] + 54;
         int number2 = numbers[0] + 118;
         double max = Math.max(0.0, Math.min(1.0, (amount - number) / Math.max(1.0, number2 - number)));
         if (dragging == PokemonZoomOverlay.DragTarget.BOX) {
            double snap = snap(0.1 + max * 4.9, 0.1, 5.0, 0.1);
            if (Double.compare(snap, boxScale) != 0) {
               boxScale = snap;
               invokeVoid(value, "onPokemonBoxScaleChanged");
            }
         } else {
            iconScale = snap(1.0 + max * 4.0, 1.0, 5.0, 1.0);
         }
      }
   }

   private static int[][] controlBoxes(Object value) {
      try {
         int number = screenField(value, "pokemonGridX").getInt(value);
         int number2 = screenField(value, "pokemonGridWidth").getInt(value);
         int value2 = screenField(value, "pokemonGridBottom").getInt(value);
         int invokeInt = invokeInt(value, "currentVisiblePokemonContentBottom");
         int number3 = Math.min(value2, invokeInt) + 5;
         int value3 = number;
         int number4 = number + Math.max(0, number2 - 126);
         if (number2 < 258) {
            number4 = value3 + 126 + 6;
         }

         return new int[][]{{value3, number3, 126, 18}, {number4, number3, 126, 18}};
      } catch (Throwable error) {
         return null;
      }
   }

   private static void invokeVoid(Object value, String text) {
      try {
         findDeclaredMethod(value.getClass(), text).invoke(value);
      } catch (Throwable error) {
      }
   }

   private static int invokeInt(Object value, String text) throws ReflectiveOperationException {
      return ((Number)findDeclaredMethod(value.getClass(), text).invoke(value)).intValue();
   }

   private static Method findDeclaredMethod(Class<?> type, String text) throws NoSuchMethodException {
      for (Class value = type; value != null; value = value.getSuperclass()) {
         try {
            Method method = value.getDeclaredMethod(text);
            method.setAccessible(true);
            return method;
         } catch (NoSuchMethodException error) {
         }
      }

      throw new NoSuchMethodException(text);
   }

   private static boolean inside(int[] numbers, double amount, double value) {
      return amount >= numbers[0] && amount < numbers[0] + numbers[2] && value >= numbers[1] && value < numbers[1] + numbers[3];
   }

   private static Field screenField(Object value, String text) throws ReflectiveOperationException {
      Field field = SCREEN_FIELDS.get(text);
      if (field != null) {
         return field;
      }

      for (Class type = value.getClass(); type != null; type = type.getSuperclass()) {
         try {
            Field field2 = type.getDeclaredField(text);
            field2.setAccessible(true);
            SCREEN_FIELDS.put(text, field2);
            return field2;
         } catch (NoSuchFieldException error) {
         }
      }

      throw new NoSuchFieldException(text);
   }

   private static void fill(Object value, int number, int number2, int value2, int number3, int value3) throws ReflectiveOperationException {
      if (fillMethod == null) {
         fillMethod = findMethod(value.getClass(), new String[]{"method_25294", "fill"}, 5);
      }

      fillMethod.invoke(value, number, number2, value2, number3, value3);
   }

   private static void drawString(Object value, Object value2, String text, int number, int number2, int number3) throws ReflectiveOperationException {
      if (textRendererField == null) {
         textRendererField = findField(value.getClass(), new String[]{"field_22793", "textRenderer"});
      }

      Object value3 = textRendererField.get(value);
      if (drawStringMethod == null) {
         drawStringMethod = findStringDrawMethod(value2.getClass(), value3.getClass());
      }

      drawStringMethod.invoke(value2, value3, text, number, number2, number3);
   }

   private static Method findMethod(Class<?> type, String[] texts, int number) throws NoSuchMethodException {
      for (String text : texts) {
         for (Method method : type.getMethods()) {
            if (method.getName().equals(text) && method.getParameterCount() == number) {
               boolean flag = true;

               for (Class value : method.getParameterTypes()) {
                  if (value != int.class) {
                     flag = false;
                     break;
                  }
               }

               if (flag) {
                  method.setAccessible(true);
                  return method;
               }
            }
         }
      }

      throw new NoSuchMethodException(String.join("/", texts));
   }

   private static Method findStringDrawMethod(Class<?> type, Class<?> value) throws NoSuchMethodException {
      for (Method method : type.getMethods()) {
         String name = method.getName();
         Class[] parameterTypes = method.getParameterTypes();
         if ((name.equals("method_25303") || name.equals("drawTextWithShadow") || name.equals("drawText"))
            && parameterTypes.length == 5
            && parameterTypes[0].isAssignableFrom(value)
            && parameterTypes[1] == String.class
            && parameterTypes[2] == int.class
            && parameterTypes[3] == int.class
            && parameterTypes[4] == int.class) {
            method.setAccessible(true);
            return method;
         }
      }

      throw new NoSuchMethodException("string draw");
   }

   private static Field findField(Class<?> type, String[] texts) throws NoSuchFieldException {
      for (Class value = type; value != null; value = value.getSuperclass()) {
         for (String text : texts) {
            try {
               Field field = value.getDeclaredField(text);
               field.setAccessible(true);
               return field;
            } catch (NoSuchFieldException error) {
            }
         }
      }

      throw new NoSuchFieldException(String.join("/", texts));
   }

   private static double loadScale(Path path, double amount, double value, double amount2, double value2) {
      try {
         return !Files.exists(path) ? amount : snap(Double.parseDouble(Files.readString(path, StandardCharsets.UTF_8).trim()), value, amount2, value2);
      } catch (Throwable error) {
         return amount;
      }
   }

   private static void saveScale(Path path, double amount) {
      try {
         Path parent = path.getParent();
         if (parent != null) {
            Files.createDirectories(parent);
         }

         Files.writeString(path, formatScale(amount), StandardCharsets.UTF_8);
      } catch (Throwable error) {
      }
   }

   private static double snap(double amount, double value, double amount2, double value2) {
      double max = Math.max(value, Math.min(amount2, amount));
      double amount3 = value + Math.round((max - value) / value2) * value2;
      return Math.max(value, Math.min(amount2, Math.round(amount3 * 10.0) / 10.0));
   }

   private static String formatScale(double amount) {
      return String.format(Locale.ROOT, "%.1f", amount);
   }

   private enum DragTarget {
      NONE,
      BOX,
      ICON;
   }
}
