package dev.hayshin.pokesnackcalc.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class SeasoningUiHelper {
   private static final int GOLD = -10934;
   private static final int GOLD_SOFT = -1326005437;

   private SeasoningUiHelper() {
   }

   public static void afterPickerRender(Object picker, Object context, int mouseX, int mouseY) {
      try {
         List rowButtons = listField(picker, "rowButtons");
         List filtered = listField(picker, "filtered");
         int scrollOffset = intField(picker, "scrollOffset");
         int rowButtonWidth = intField(picker, "rowButtonWidth");
         Object current = field(picker, "selected");
         Object parent = field(picker, "parent");
         Set selected = selectedSeasonings(parent);
         Object hoveredStack = null;

         for (int i = 0; i < rowButtons.size(); i++) {
            int index = scrollOffset + i;
            if (index >= 0 && index < filtered.size()) {
               Object seasoning = filtered.get(index);
               Object button = rowButtons.get(i);
               int widgetX = widgetX(button);
               int widgetY = widgetY(button);
               int iconX = widgetX - 20;
               if (selected.contains(seasoning) && !isNone(seasoning)) {
                  boolean same = Objects.equals(seasoning, current);
                  int borderColor = same ? pulsingGoldAlpha() : -10934;
                  drawBorder(context, iconX - 2, widgetY - 2, rowButtonWidth + 23, 20, borderColor);
                  fill(context, iconX - 2, widgetY, iconX, widgetY + 16, same ? borderColor : -1326005437);
                  if (same) {
                     fill(context, iconX - 10, widgetY + 7, iconX - 4, widgetY + 9, -10934);
                     fill(context, iconX - 5, widgetY + 5, iconX - 4, widgetY + 11, -10934);
                     fill(context, iconX - 4, widgetY + 6, iconX - 3, widgetY + 10, -10934);
                     fill(context, iconX - 3, widgetY + 7, iconX - 2, widgetY + 9, -10934);
                  }
               }

               if (mouseX >= iconX && mouseX < iconX + 16 && mouseY >= widgetY && mouseY < widgetY + 16) {
                  hoveredStack = seasoningStack(picker, seasoning);
               }
            }
         }

         if (hoveredStack != null && !isEmptyStack(hoveredStack)) {
            OverlayZ.push(context);

            try {
               drawItemTooltip(picker, context, hoveredStack, mouseX, mouseY);
            } finally {
               OverlayZ.pop(context);
            }
         }
      } catch (Throwable error) {
      }
   }

   public static void afterCalculatorRender(Object screen, Object context, int mouseX, int mouseY) {
      try {
         if (booleanFieldOrFalse(screen, "pokemonSortMenuOpen") || booleanFieldOrFalse(screen, "pokemonFormDropdownOpen")) {
            return;
         }

         if (!(field(screen, "selected") instanceof Object[] selected)) {
            return;
         }

         int rightPanelX = intField(screen, "rightPanelX");
         int uiTop = intField(screen, "uiTop");
         int slotX = rightPanelX + 6;
         int firstSlotY = uiTop + 36;

         for (int i = 0; i < Math.min(3, selected.length); i++) {
            int slotY = firstSlotY + i * 28;
            boolean hovered = mouseX >= slotX && mouseX < slotX + 20 && mouseY >= slotY && mouseY < slotY + 20;
            if (hovered) {
               Object seasoningStack = seasoningStack(screen, selected[i]);
               if (seasoningStack != null && !isEmptyStack(seasoningStack)) {
                  OverlayZ.push(context);

                  try {
                     drawItemTooltip(screen, context, seasoningStack, mouseX, mouseY);
                  } finally {
                     OverlayZ.pop(context);
                  }
               }

               return;
            }
         }
      } catch (Throwable error) {
      }
   }

   public static boolean afterMouseClicked(boolean handled, Object screen, int button) {
      if (handled && button == 0 && screen != null) {
         try {
            clearButtonFocus(screen);
         } catch (Throwable error) {
         }

         return handled;
      } else {
         return handled;
      }
   }

   private static void clearButtonFocus(Object screen) throws Exception {
      Set visited = Collections.newSetFromMap(new IdentityHashMap());

      for (Class type = screen.getClass(); type != null; type = type.getSuperclass()) {
         for (Field field : type.getDeclaredFields()) {
            field.setAccessible(true);

            Object fieldValue;
            try {
               fieldValue = field.get(screen);
            } catch (Throwable error) {
               continue;
            }

            clearButtonValue(fieldValue, visited);
         }
      }
   }

   private static void clearButtonValue(Object value, Set<Object> visited) {
      if (value != null && !visited.contains(value)) {
         visited.add(value);
         if (isButtonWidget(value)) {
            try {
               findMethod(value.getClass(), new String[]{"method_25365", "setFocused"}, 1).invoke(value, false);
            } catch (Throwable error) {
            }
         } else {
            if (value instanceof Iterable) {
               Object[] elements = (Object[])value;

               for (Object element : elements) {
                  clearButtonValue(element, visited);
               }
            }

            if (value instanceof Object[]) {
               Object[] elements;
               for (Object element : elements = (Object[])value) {
                  clearButtonValue(element, visited);
               }
            }
         }
      }
   }

   private static boolean isButtonWidget(Object value) {
      if (value == null) {
         return false;
      }

      for (Class type = value.getClass(); type != null; type = type.getSuperclass()) {
         String name = type.getName();
         if (name.equals("net.minecraft.class_4185") || name.equals("net.minecraft.client.gui.widget.ButtonWidget")) {
            return true;
         }
      }

      return false;
   }

   public static boolean handlePickerKey(Object picker, int keyCode, int scanCode, int modifiers) {
      try {
         if (keyCode == 256 || matchesInventoryKey(keyCode, scanCode) || matchesOpenCalculatorKeyBinding(keyCode, scanCode)) {
            goParent(picker);
            return true;
         }
      } catch (Throwable error) {
      }

      return false;
   }

   private static Set<Object> selectedSeasonings(Object screen) {
      Set selected = Collections.newSetFromMap(new IdentityHashMap());

      try {
         if (field(screen, "selected") instanceof Object[] values) {
            Collections.addAll(selected, values);
         }
      } catch (Throwable error) {
      }

      return selected;
   }

   private static boolean matchesOpenCalculatorKeyBinding(int keyCode, int scanCode) {
      try {
         Class clientClass = Class.forName("dev.hayshin.pokesnackcalc.client.PokeSnackCalcClient");
         Method method = clientClass.getMethod("matchesOpenCalculatorKey", int.class, int.class);
         return Boolean.TRUE.equals(method.invoke(null, keyCode, scanCode));
      } catch (Throwable error) {
         return false;
      }
   }

   private static boolean matchesInventoryKey(int keyCode, int scanCode) {
      try {
         Object client = minecraftClient();
         if (client == null) {
            return false;
         }

         Object options = null;

         for (Class type = client.getClass(); type != null && options == null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
               field.setAccessible(true);

               Object fieldValue;
               try {
                  fieldValue = field.get(client);
               } catch (Throwable error) {
                  continue;
               }

               String className;
               if (fieldValue != null
                  && ((className = fieldValue.getClass().getName()).equals("net.minecraft.class_315") || className.equals("net.minecraft.client.option.GameOptions"))) {
                  options = fieldValue;
                  break;
               }
            }
         }

         if (options == null) {
            return false;
         }

         for (Class type = options.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
               field.setAccessible(true);

               Object fieldValue;
               try {
                  fieldValue = field.get(options);
               } catch (Throwable error) {
                  continue;
               }

               String className;
               if (fieldValue != null
                  && (
                     (className = fieldValue.getClass().getName()).equals("net.minecraft.class_304")
                        || className.equals("net.minecraft.client.option.KeyBinding")
                        || isSubclassNamed(fieldValue.getClass(), "net.minecraft.class_304", "net.minecraft.client.option.KeyBinding")
                  )
                  && "key.inventory".equals(String.valueOf(findMethod(fieldValue.getClass(), new String[]{"method_1431", "getTranslationKey"}, 0).invoke(fieldValue)))) {
                  Method method = findMethod(fieldValue.getClass(), new String[]{"method_1417", "matchesKey"}, 2);
                  return Boolean.TRUE.equals(method.invoke(fieldValue, keyCode, scanCode));
               }
            }
         }
      } catch (Throwable error) {
      }

      return false;
   }

   private static boolean isSubclassNamed(Class<?> type, String... names) {
      for (Class current = type; current != null; current = current.getSuperclass()) {
         for (String name : names) {
            if (current.getName().equals(name)) {
               return true;
            }
         }
      }

      return false;
   }

   private static void goParent(Object picker) throws Exception {
      Object parent = field(picker, "parent");
      Object client = minecraftClient();
      if (client != null) {
         Method method = findMethod(client.getClass(), new String[]{"method_1507", "setScreen"}, 1);
         method.invoke(client, parent);
      }
   }

   private static Object minecraftClient() {
      try {
         Class type = Class.forName("net.minecraft.class_310");
         Method method = findMethod(type, new String[]{"method_1551", "getInstance"}, 0);
         return method.invoke(null);
      } catch (Throwable error) {
         try {
            Class type = Class.forName("net.minecraft.client.MinecraftClient");
            return type.getMethod("getInstance").invoke(null);
         } catch (Throwable fallbackError) {
            return null;
         }
      }
   }

   private static Object seasoningStack(Object screen, Object seasoning) throws Exception {
      for (Class type = screen.getClass(); type != null; type = type.getSuperclass()) {
         for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals("seasoningStack") && method.getParameterCount() == 1) {
               method.setAccessible(true);
               return method.invoke(screen, seasoning);
            }
         }
      }

      return null;
   }

   private static boolean isNone(Object value) {
      return value == null || "NONE".equals(String.valueOf(value));
   }

   private static boolean isEmptyStack(Object stack) {
      if (stack == null) {
         return true;
      }

      try {
         Method method = findMethod(stack.getClass(), new String[]{"method_7960", "isEmpty"}, 0);
         return Boolean.TRUE.equals(method.invoke(stack));
      } catch (Throwable error) {
         return true;
      }
   }

   private static void drawItemTooltip(Object screen, Object context, Object stack, int mouseX, int mouseY) throws Exception {
      Object textRenderer = fieldAny(screen, "field_22793", "textRenderer");
      Method method = null;

      for (Method candidate : context.getClass().getMethods()) {
         if ((candidate.getName().equals("method_51446") || candidate.getName().equals("drawItemTooltip")) && candidate.getParameterCount() == 4) {
            method = candidate;
            break;
         }
      }

      if (method == null) {
         throw new NoSuchMethodException("DrawContext.drawItemTooltip");
      }

      method.invoke(context, textRenderer, stack, mouseX, mouseY);
   }

   private static int pulsingGoldAlpha() {
      double phase = System.currentTimeMillis() % 1650L / 1650.0 * Math.PI * 2.0;
      double wave = (Math.sin(phase) + 1.0) * 0.5;
      int alpha = lerp(0, 255, wave);
      return withAlpha(-15315, alpha);
   }

   private static int lerp(int from, int to, double t) {
      return (int)Math.round(from + (to - from) * t);
   }

   private static int withAlpha(int color, int alpha) {
      return (alpha & 0xFF) << 24 | color & 16777215;
   }

   private static void drawBorder(Object context, int x, int y, int width, int height, int color) throws Exception {
      fill(context, x, y, x + width, y + 1, color);
      fill(context, x, y + height - 1, x + width, y + height, color);
      fill(context, x, y, x + 1, y + height, color);
      fill(context, x + width - 1, y, x + width, y + height, color);
   }

   private static void fill(Object context, int x1, int y1, int x2, int y2, int color) throws Exception {
      Method method = findMethod(context.getClass(), new String[]{"method_25294", "fill"}, 5);
      method.invoke(context, x1, y1, x2, y2, color);
   }

   private static int widgetX(Object widget) throws Exception {
      return ((Number)findMethod(widget.getClass(), new String[]{"method_46426", "getX"}, 0).invoke(widget)).intValue();
   }

   private static int widgetY(Object widget) throws Exception {
      return ((Number)findMethod(widget.getClass(), new String[]{"method_46427", "getY"}, 0).invoke(widget)).intValue();
   }

   private static int widgetWidth(Object widget) throws Exception {
      return ((Number)findMethod(widget.getClass(), new String[]{"method_25368", "getWidth"}, 0).invoke(widget)).intValue();
   }

   private static int widgetHeight(Object widget) throws Exception {
      return ((Number)findMethod(widget.getClass(), new String[]{"method_25364", "getHeight"}, 0).invoke(widget)).intValue();
   }

   private static List<?> listField(Object target, String name) throws Exception {
      return (List<?>)field(target, name);
   }

   private static int intField(Object target, String name) throws Exception {
      return ((Number)field(target, name)).intValue();
   }

   private static boolean booleanField(Object target, String name) throws Exception {
      return Boolean.TRUE.equals(field(target, name));
   }

   private static boolean booleanFieldOrFalse(Object target, String name) {
      try {
         return booleanField(target, name);
      } catch (Throwable error) {
         return false;
      }
   }

   private static Object field(Object target, String name) throws Exception {
      return fieldAny(target, name);
   }

   private static Object fieldAny(Object target, String... names) throws Exception {
      if (target == null) {
         throw new NullPointerException("object");
      }

      for (Class type = target.getClass(); type != null; type = type.getSuperclass()) {
         for (String name : names) {
            try {
               Field field = type.getDeclaredField(name);
               field.setAccessible(true);
               return field.get(target);
            } catch (NoSuchFieldException error) {
            }
         }
      }

      throw new NoSuchFieldException(Arrays.toString(names));
   }

   private static Method findMethod(Class<?> type, String[] names, int parameterCount) throws Exception {
      for (Class current = type; current != null; current = current.getSuperclass()) {
         for (Method method : current.getDeclaredMethods()) {
            if (method.getParameterCount() == parameterCount) {
               for (String name : names) {
                  if (method.getName().equals(name)) {
                     method.setAccessible(true);
                     return method;
                  }
               }
            }
         }
      }

      throw new NoSuchMethodException(Arrays.toString(names));
   }
}
