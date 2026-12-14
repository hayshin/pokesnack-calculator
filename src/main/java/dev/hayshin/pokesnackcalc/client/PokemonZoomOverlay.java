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

   public static boolean mouseClicked(Object screen, double mouseX, double mouseY, int button) {
      if (screen == null) {
         return false;
      }

      int[][] controlBoxes = controlBoxes(screen);
      if (controlBoxes == null) {
         return false;
      }

      if (button == 1) {
         if (inside(controlBoxes[0], mouseX, mouseY)) {
            boxScale = 1.0;
            saveScale(BOX_SCALE_FILE, boxScale);
            invokeVoid(screen, "onPokemonBoxScaleChanged");
            return true;
         } else if (inside(controlBoxes[1], mouseX, mouseY)) {
            iconScale = 1.0;
            saveScale(ICON_SCALE_FILE, iconScale);
            return true;
         } else {
            return false;
         }
      } else {
         if (button != 0) {
            return false;
         }

         if (inside(controlBoxes[0], mouseX, mouseY)) {
            dragging = PokemonZoomOverlay.DragTarget.BOX;
         } else {
            if (!inside(controlBoxes[1], mouseX, mouseY)) {
               return false;
            }

            dragging = PokemonZoomOverlay.DragTarget.ICON;
         }

         updateFromMouse(screen, mouseX);
         return true;
      }
   }

   public static boolean mouseScrolled(Object screen, double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (screen != null && verticalAmount != 0.0) {
         int[][] controlBoxes = controlBoxes(screen);
         if (controlBoxes == null) {
            return false;
         }

         double direction = verticalAmount > 0.0 ? 1.0 : -1.0;
         if (inside(controlBoxes[0], mouseX, mouseY)) {
            double snapped = snap(boxScale + direction * 0.1, 0.1, 5.0, 0.1);
            if (Double.compare(snapped, boxScale) != 0) {
               boxScale = snapped;
               saveScale(BOX_SCALE_FILE, boxScale);
               invokeVoid(screen, "onPokemonBoxScaleChanged");
            }

            return true;
         } else if (inside(controlBoxes[1], mouseX, mouseY)) {
            iconScale = snap(iconScale + direction * 1.0, 1.0, 5.0, 1.0);
            saveScale(ICON_SCALE_FILE, iconScale);
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean mouseDragged(Object screen, double mouseX, double mouseY, int button, double deltaX, double deltaY) {
      if (button == 0 && dragging != PokemonZoomOverlay.DragTarget.NONE && screen != null) {
         updateFromMouse(screen, mouseX);
         return true;
      } else {
         return false;
      }
   }

   public static boolean mouseReleased(Object screen, double mouseX, double mouseY, int button) {
      if (button == 0 && dragging != PokemonZoomOverlay.DragTarget.NONE) {
         saveScale(ICON_SCALE_FILE, iconScale);
         saveScale(BOX_SCALE_FILE, boxScale);
         dragging = PokemonZoomOverlay.DragTarget.NONE;
         return true;
      } else {
         return false;
      }
   }

   public static void render(Object screen, Object context, int mouseX, int mouseY) {
      if (screen != null && context != null) {
         try {
            int[][] controlBoxes = controlBoxes(screen);
            if (controlBoxes == null) {
               return;
            }

            drawControl(
               screen, context, controlBoxes[0], "Box: " + formatScale(boxScale) + "x", boxScale, 0.1, 5.0, 6, dragging == PokemonZoomOverlay.DragTarget.BOX, mouseX, mouseY
            );
            drawControl(
               screen, context, controlBoxes[1], "Icon: " + formatScale(iconScale) + "x", iconScale, 1.0, 5.0, 5, dragging == PokemonZoomOverlay.DragTarget.ICON, mouseX, mouseY
            );
         } catch (Throwable error) {
         }
      }
   }

   private static void drawControl(
      Object screen, Object context, int[] box, String label, double scale, double min, double max, int ticks, boolean active, int mouseX, int mouseY
   ) throws ReflectiveOperationException {
      int x = box[0];
      int y = box[1];
      boolean hovered = inside(box, mouseX, mouseY);
      fill(context, x, y, x + 126, y + 18, !hovered && !active ? -401141223 : -265674192);
      fill(context, x, y, x + 126, y + 1, -4737097);
      fill(context, x, y + 18 - 1, x + 126, y + 18, -4737097);
      fill(context, x, y, x + 1, y + 18, -4737097);
      fill(context, x + 126 - 1, y, x + 126, y + 18, -4737097);
      drawString(screen, context, label, x + 5, y + 5, 16777215);
      int trackLeft = x + 54;
      int trackRight = x + 118;
      int trackY = y + 9;
      fill(context, trackLeft, trackY - 1, trackRight + 1, trackY + 1, -10066330);

      for (int i = 0; i < ticks; i++) {
         double tickFraction = ticks <= 1 ? 0.0 : (double)i / (ticks - 1);
         int tickX = trackLeft + (int)Math.round((trackRight - trackLeft) * tickFraction);
         fill(context, tickX, trackY - 3, tickX + 1, trackY + 4, -7368817);
      }

      double fraction = (scale - min) / (max - min);
      int knobX = trackLeft + (int)Math.round((trackRight - trackLeft) * fraction);
      int knobColor = active ? -137 : -10163;
      fill(context, trackLeft, trackY - 1, knobX + 1, trackY + 1, knobColor);
      fill(context, knobX - 2, trackY - 5, knobX + 3, trackY + 6, knobColor);
   }

   private static void updateFromMouse(Object screen, double mouseX) {
      int[][] controlBoxes = controlBoxes(screen);
      if (controlBoxes != null && dragging != PokemonZoomOverlay.DragTarget.NONE) {
         int[] box = dragging == PokemonZoomOverlay.DragTarget.BOX ? controlBoxes[0] : controlBoxes[1];
         int trackLeft = box[0] + 54;
         int trackRight = box[0] + 118;
         double fraction = Math.max(0.0, Math.min(1.0, (mouseX - trackLeft) / Math.max(1.0, trackRight - trackLeft)));
         if (dragging == PokemonZoomOverlay.DragTarget.BOX) {
            double snapped = snap(0.1 + fraction * 4.9, 0.1, 5.0, 0.1);
            if (Double.compare(snapped, boxScale) != 0) {
               boxScale = snapped;
               invokeVoid(screen, "onPokemonBoxScaleChanged");
            }
         } else {
            iconScale = snap(1.0 + fraction * 4.0, 1.0, 5.0, 1.0);
         }
      }
   }

   private static int[][] controlBoxes(Object screen) {
      try {
         int gridX = screenField(screen, "pokemonGridX").getInt(screen);
         int gridWidth = screenField(screen, "pokemonGridWidth").getInt(screen);
         int gridBottom = screenField(screen, "pokemonGridBottom").getInt(screen);
         int contentBottom = invokeInt(screen, "currentVisiblePokemonContentBottom");
         int y = Math.min(gridBottom, contentBottom) + 5;
         int boxX = gridX;
         int iconX = gridX + Math.max(0, gridWidth - 126);
         if (gridWidth < 258) {
            iconX = boxX + 126 + 6;
         }

         return new int[][]{{boxX, y, 126, 18}, {iconX, y, 126, 18}};
      } catch (Throwable error) {
         return null;
      }
   }

   private static void invokeVoid(Object target, String name) {
      try {
         findDeclaredMethod(target.getClass(), name).invoke(target);
      } catch (Throwable error) {
      }
   }

   private static int invokeInt(Object target, String name) throws ReflectiveOperationException {
      return ((Number)findDeclaredMethod(target.getClass(), name).invoke(target)).intValue();
   }

   private static Method findDeclaredMethod(Class<?> type, String name) throws NoSuchMethodException {
      for (Class current = type; current != null; current = current.getSuperclass()) {
         try {
            Method method = current.getDeclaredMethod(name);
            method.setAccessible(true);
            return method;
         } catch (NoSuchMethodException error) {
         }
      }

      throw new NoSuchMethodException(name);
   }

   private static boolean inside(int[] box, double x, double y) {
      return x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
   }

   private static Field screenField(Object screen, String name) throws ReflectiveOperationException {
      Field cached = SCREEN_FIELDS.get(name);
      if (cached != null) {
         return cached;
      }

      for (Class type = screen.getClass(); type != null; type = type.getSuperclass()) {
         try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            SCREEN_FIELDS.put(name, field);
            return field;
         } catch (NoSuchFieldException error) {
         }
      }

      throw new NoSuchFieldException(name);
   }

   private static void fill(Object context, int x1, int y1, int x2, int y2, int color) throws ReflectiveOperationException {
      if (fillMethod == null) {
         fillMethod = findMethod(context.getClass(), new String[]{"method_25294", "fill"}, 5);
      }

      fillMethod.invoke(context, x1, y1, x2, y2, color);
   }

   private static void drawString(Object screen, Object context, String text, int x, int y, int color) throws ReflectiveOperationException {
      if (textRendererField == null) {
         textRendererField = findField(screen.getClass(), new String[]{"field_22793", "textRenderer"});
      }

      Object textRenderer = textRendererField.get(screen);
      if (drawStringMethod == null) {
         drawStringMethod = findStringDrawMethod(context.getClass(), textRenderer.getClass());
      }

      drawStringMethod.invoke(context, textRenderer, text, x, y, color);
   }

   private static Method findMethod(Class<?> type, String[] names, int parameterCount) throws NoSuchMethodException {
      for (String name : names) {
         for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameterCount) {
               boolean allInts = true;

               for (Class parameterType : method.getParameterTypes()) {
                  if (parameterType != int.class) {
                     allInts = false;
                     break;
                  }
               }

               if (allInts) {
                  method.setAccessible(true);
                  return method;
               }
            }
         }
      }

      throw new NoSuchMethodException(String.join("/", names));
   }

   private static Method findStringDrawMethod(Class<?> contextClass, Class<?> rendererClass) throws NoSuchMethodException {
      for (Method method : contextClass.getMethods()) {
         String name = method.getName();
         Class[] parameterTypes = method.getParameterTypes();
         if ((name.equals("method_25303") || name.equals("drawTextWithShadow") || name.equals("drawText"))
            && parameterTypes.length == 5
            && parameterTypes[0].isAssignableFrom(rendererClass)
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

   private static Field findField(Class<?> type, String[] names) throws NoSuchFieldException {
      for (Class current = type; current != null; current = current.getSuperclass()) {
         for (String name : names) {
            try {
               Field field = current.getDeclaredField(name);
               field.setAccessible(true);
               return field;
            } catch (NoSuchFieldException error) {
            }
         }
      }

      throw new NoSuchFieldException(String.join("/", names));
   }

   private static double loadScale(Path path, double fallback, double min, double max, double step) {
      try {
         return !Files.exists(path) ? fallback : snap(Double.parseDouble(Files.readString(path, StandardCharsets.UTF_8).trim()), min, max, step);
      } catch (Throwable error) {
         return fallback;
      }
   }

   private static void saveScale(Path path, double scale) {
      try {
         Path parent = path.getParent();
         if (parent != null) {
            Files.createDirectories(parent);
         }

         Files.writeString(path, formatScale(scale), StandardCharsets.UTF_8);
      } catch (Throwable error) {
      }
   }

   private static double snap(double raw, double min, double max, double step) {
      double clamped = Math.max(min, Math.min(max, raw));
      double stepped = min + Math.round((clamped - min) / step) * step;
      return Math.max(min, Math.min(max, Math.round(stepped * 10.0) / 10.0));
   }

   private static String formatScale(double scale) {
      return String.format(Locale.ROOT, "%.1f", scale);
   }

   private enum DragTarget {
      NONE,
      BOX,
      ICON;
   }
}
