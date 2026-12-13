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

   public static void afterPickerRender(Object value, Object value2, int number, int number2) {
      try {
         List listField = listField(value, "rowButtons");
         List list = listField(value, "filtered");
         int intField = intField(value, "scrollOffset");
         int intField2 = intField(value, "rowButtonWidth");
         Object field = field(value, "selected");
         Object field2 = field(value, "parent");
         Set selectedSeasonings = selectedSeasonings(field2);
         Object value3 = null;

         for (int i = 0; i < listField.size(); i++) {
            int number3 = intField + i;
            if (number3 >= 0 && number3 < list.size()) {
               Object value4 = list.get(number3);
               Object value5 = listField.get(i);
               int widgetX = widgetX(value5);
               int widgetY = widgetY(value5);
               int number4 = widgetX - 20;
               if (selectedSeasonings.contains(value4) && !isNone(value4)) {
                  boolean same = Objects.equals(value4, field);
                  int number5 = same ? pulsingGoldAlpha() : -10934;
                  drawBorder(value2, number4 - 2, widgetY - 2, intField2 + 23, 20, number5);
                  fill(value2, number4 - 2, widgetY, number4, widgetY + 16, same ? number5 : -1326005437);
                  if (same) {
                     fill(value2, number4 - 10, widgetY + 7, number4 - 4, widgetY + 9, -10934);
                     fill(value2, number4 - 5, widgetY + 5, number4 - 4, widgetY + 11, -10934);
                     fill(value2, number4 - 4, widgetY + 6, number4 - 3, widgetY + 10, -10934);
                     fill(value2, number4 - 3, widgetY + 7, number4 - 2, widgetY + 9, -10934);
                  }
               }

               if (number >= number4 && number < number4 + 16 && number2 >= widgetY && number2 < widgetY + 16) {
                  value3 = seasoningStack(value, value4);
               }
            }
         }

         if (value3 != null && !isEmptyStack(value3)) {
            OverlayZ.push(value2);

            try {
               drawItemTooltip(value, value2, value3, number, number2);
            } finally {
               OverlayZ.pop(value2);
            }
         }
      } catch (Throwable error) {
      }
   }

   public static void afterCalculatorRender(Object value, Object value2, int number, int number2) {
      try {
         if (booleanFieldOrFalse(value, "pokemonSortMenuOpen") || booleanFieldOrFalse(value, "pokemonFormDropdownOpen")) {
            return;
         }

         if (!(field(value, "selected") instanceof Object[] values)) {
            return;
         }

         int intField = intField(value, "rightPanelX");
         int intField2 = intField(value, "uiTop");
         int number3 = intField + 6;
         int value3 = intField2 + 36;

         for (int i = 0; i < Math.min(3, values.length); i++) {
            int number4 = value3 + i * 28;
            boolean flag = number >= number3 && number < number3 + 20 && number2 >= number4 && number2 < number4 + 20;
            if (flag) {
               Object seasoningStack = seasoningStack(value, values[i]);
               if (seasoningStack != null && !isEmptyStack(seasoningStack)) {
                  OverlayZ.push(value2);

                  try {
                     drawItemTooltip(value, value2, seasoningStack, number, number2);
                  } finally {
                     OverlayZ.pop(value2);
                  }
               }

               return;
            }
         }
      } catch (Throwable error) {
      }
   }

   public static boolean afterMouseClicked(boolean flag, Object value, int number) {
      if (flag && number == 0 && value != null) {
         try {
            clearButtonFocus(value);
         } catch (Throwable error) {
         }

         return flag;
      } else {
         return flag;
      }
   }

   private static void clearButtonFocus(Object value) throws Exception {
      Set newSetFromMap = Collections.newSetFromMap(new IdentityHashMap());

      for (Class type = value.getClass(); type != null; type = type.getSuperclass()) {
         for (Field field : type.getDeclaredFields()) {
            field.setAccessible(true);

            Object value2;
            try {
               value2 = field.get(value);
            } catch (Throwable error) {
               continue;
            }

            clearButtonValue(value2, newSetFromMap);
         }
      }
   }

   private static void clearButtonValue(Object value, Set<Object> values) {
      if (value != null && !values.contains(value)) {
         values.add(value);
         if (isButtonWidget(value)) {
            try {
               findMethod(value.getClass(), new String[]{"method_25365", "setFocused"}, 1).invoke(value, false);
            } catch (Throwable error) {
            }
         } else {
            if (value instanceof Iterable) {
               Object[] values2 = (Object[])value;

               for (Object value2 : values2) {
                  clearButtonValue(value2, values);
               }
            }

            if (value instanceof Object[]) {
               Object[] values2;
               for (Object value2 : values2 = (Object[])value) {
                  clearButtonValue(value2, values);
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

   public static boolean handlePickerKey(Object value, int number, int number2, int value2) {
      try {
         if (number == 256 || matchesInventoryKey(number, number2) || matchesOpenCalculatorKeyBinding(number, number2)) {
            goParent(value);
            return true;
         }
      } catch (Throwable error) {
      }

      return false;
   }

   private static Set<Object> selectedSeasonings(Object value) {
      Set newSetFromMap = Collections.newSetFromMap(new IdentityHashMap());

      try {
         if (field(value, "selected") instanceof Object[] values) {
            Collections.addAll(newSetFromMap, values);
         }
      } catch (Throwable error) {
      }

      return newSetFromMap;
   }

   private static boolean matchesOpenCalculatorKeyBinding(int number, int value) {
      try {
         Class type = Class.forName("dev.hayshin.pokesnackcalc.client.PokeSnackCalcClient");
         Method method = type.getMethod("matchesOpenCalculatorKey", int.class, int.class);
         return Boolean.TRUE.equals(method.invoke(null, number, value));
      } catch (Throwable error) {
         return false;
      }
   }

   private static boolean matchesInventoryKey(int number, int value) {
      try {
         Object minecraftClient = minecraftClient();
         if (minecraftClient == null) {
            return false;
         }

         Object value2 = null;

         for (Class type = minecraftClient.getClass(); type != null && value2 == null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
               field.setAccessible(true);

               Object value3;
               try {
                  value3 = field.get(minecraftClient);
               } catch (Throwable error) {
                  continue;
               }

               String text;
               if (value3 != null
                  && ((text = value3.getClass().getName()).equals("net.minecraft.class_315") || text.equals("net.minecraft.client.option.GameOptions"))) {
                  value2 = value3;
                  break;
               }
            }
         }

         if (value2 == null) {
            return false;
         }

         for (Class type = value2.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
               field.setAccessible(true);

               Object value3;
               try {
                  value3 = field.get(value2);
               } catch (Throwable error) {
                  continue;
               }

               String text;
               if (value3 != null
                  && (
                     (text = value3.getClass().getName()).equals("net.minecraft.class_304")
                        || text.equals("net.minecraft.client.option.KeyBinding")
                        || isSubclassNamed(value3.getClass(), "net.minecraft.class_304", "net.minecraft.client.option.KeyBinding")
                  )
                  && "key.inventory".equals(String.valueOf(findMethod(value3.getClass(), new String[]{"method_1431", "getTranslationKey"}, 0).invoke(value3)))) {
                  Method method = findMethod(value3.getClass(), new String[]{"method_1417", "matchesKey"}, 2);
                  return Boolean.TRUE.equals(method.invoke(value3, number, value));
               }
            }
         }
      } catch (Throwable error) {
      }

      return false;
   }

   private static boolean isSubclassNamed(Class<?> type, String... text) {
      for (Class value = type; value != null; value = value.getSuperclass()) {
         for (String text2 : text) {
            if (value.getName().equals(text2)) {
               return true;
            }
         }
      }

      return false;
   }

   private static void goParent(Object value) throws Exception {
      Object field = field(value, "parent");
      Object minecraftClient = minecraftClient();
      if (minecraftClient != null) {
         Method method = findMethod(minecraftClient.getClass(), new String[]{"method_1507", "setScreen"}, 1);
         method.invoke(minecraftClient, field);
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
         } catch (Throwable value) {
            return null;
         }
      }
   }

   private static Object seasoningStack(Object value, Object value2) throws Exception {
      for (Class type = value.getClass(); type != null; type = type.getSuperclass()) {
         for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals("seasoningStack") && method.getParameterCount() == 1) {
               method.setAccessible(true);
               return method.invoke(value, value2);
            }
         }
      }

      return null;
   }

   private static boolean isNone(Object value) {
      return value == null || "NONE".equals(String.valueOf(value));
   }

   private static boolean isEmptyStack(Object value) {
      if (value == null) {
         return true;
      }

      try {
         Method method = findMethod(value.getClass(), new String[]{"method_7960", "isEmpty"}, 0);
         return Boolean.TRUE.equals(method.invoke(value));
      } catch (Throwable error) {
         return true;
      }
   }

   private static void drawItemTooltip(Object value, Object value2, Object value3, int number, int number2) throws Exception {
      Object fieldAny = fieldAny(value, "field_22793", "textRenderer");
      Method method = null;

      for (Method method2 : value2.getClass().getMethods()) {
         if ((method2.getName().equals("method_51446") || method2.getName().equals("drawItemTooltip")) && method2.getParameterCount() == 4) {
            method = method2;
            break;
         }
      }

      if (method == null) {
         throw new NoSuchMethodException("DrawContext.drawItemTooltip");
      }

      method.invoke(value2, fieldAny, value3, number, number2);
   }

   private static int pulsingGoldAlpha() {
      double amount = System.currentTimeMillis() % 1650L / 1650.0 * Math.PI * 2.0;
      double value = (Math.sin(amount) + 1.0) * 0.5;
      int lerp = lerp(0, 255, value);
      return withAlpha(-15315, lerp);
   }

   private static int lerp(int number, int value, double amount) {
      return (int)Math.round(number + (value - number) * amount);
   }

   private static int withAlpha(int number, int value) {
      return (value & 0xFF) << 24 | number & 16777215;
   }

   private static void drawBorder(Object value, int number, int number2, int value2, int number3, int value3) throws Exception {
      fill(value, number, number2, number + value2, number2 + 1, value3);
      fill(value, number, number2 + number3 - 1, number + value2, number2 + number3, value3);
      fill(value, number, number2, number + 1, number2 + number3, value3);
      fill(value, number + value2 - 1, number2, number + value2, number2 + number3, value3);
   }

   private static void fill(Object value, int number, int number2, int value2, int number3, int value3) throws Exception {
      Method method = findMethod(value.getClass(), new String[]{"method_25294", "fill"}, 5);
      method.invoke(value, number, number2, value2, number3, value3);
   }

   private static int widgetX(Object value) throws Exception {
      return ((Number)findMethod(value.getClass(), new String[]{"method_46426", "getX"}, 0).invoke(value)).intValue();
   }

   private static int widgetY(Object value) throws Exception {
      return ((Number)findMethod(value.getClass(), new String[]{"method_46427", "getY"}, 0).invoke(value)).intValue();
   }

   private static int widgetWidth(Object value) throws Exception {
      return ((Number)findMethod(value.getClass(), new String[]{"method_25368", "getWidth"}, 0).invoke(value)).intValue();
   }

   private static int widgetHeight(Object value) throws Exception {
      return ((Number)findMethod(value.getClass(), new String[]{"method_25364", "getHeight"}, 0).invoke(value)).intValue();
   }

   private static List<?> listField(Object value, String text) throws Exception {
      return (List<?>)field(value, text);
   }

   private static int intField(Object value, String text) throws Exception {
      return ((Number)field(value, text)).intValue();
   }

   private static boolean booleanField(Object value, String text) throws Exception {
      return Boolean.TRUE.equals(field(value, text));
   }

   private static boolean booleanFieldOrFalse(Object value, String text) {
      try {
         return booleanField(value, text);
      } catch (Throwable error) {
         return false;
      }
   }

   private static Object field(Object value, String text) throws Exception {
      return fieldAny(value, text);
   }

   private static Object fieldAny(Object value, String... text) throws Exception {
      if (value == null) {
         throw new NullPointerException("object");
      }

      for (Class type = value.getClass(); type != null; type = type.getSuperclass()) {
         for (String text2 : text) {
            try {
               Field field = type.getDeclaredField(text2);
               field.setAccessible(true);
               return field.get(value);
            } catch (NoSuchFieldException error) {
            }
         }
      }

      throw new NoSuchFieldException(Arrays.toString(text));
   }

   private static Method findMethod(Class<?> type, String[] texts, int number) throws Exception {
      for (Class value = type; value != null; value = value.getSuperclass()) {
         for (Method method : value.getDeclaredMethods()) {
            if (method.getParameterCount() == number) {
               for (String text : texts) {
                  if (method.getName().equals(text)) {
                     method.setAccessible(true);
                     return method;
                  }
               }
            }
         }
      }

      throw new NoSuchMethodException(Arrays.toString(texts));
   }
}
