package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.data.SpeciesInfo;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class InlineFormDropdown {
   private static final int ROW_H = 24;
   private static final int ICON_SIZE = 32;
   private static final int MAX_ROWS = 8;
   private static final Map<Object, InlineFormDropdown.State> STATES = Collections.synchronizedMap(new WeakHashMap<>());
   private static final Map<String, Field> FIELD_CACHE = new ConcurrentHashMap<>();
   private static final Map<String, Method> METHOD_CACHE = new ConcurrentHashMap<>();

   private InlineFormDropdown() {
   }

   private static InlineFormDropdown.State state(Object value) {
      return STATES.computeIfAbsent(value, item -> new InlineFormDropdown.State());
   }

   public static void toggle(Object value) {
      try {
         ensureSelectedForm(value);
         List list = options(value);
         InlineFormDropdown.State state = state(value);
         if (list.size() <= 1) {
            state.open = false;
            return;
         }

         setField(value, "pokemonSortMenuOpen", false);
         boolean flag = state.open = !state.open;
         if (state.open) {
            scrollSelectedIntoView(value, state, list);
         }
      } catch (Throwable error) {
      }
   }

   public static void ensureSelectedForm(Object value) {
      try {
         Object field = getField(value, "selectedPokemon");
         if (field == null) {
            setField(value, "selectedSpawnForm", null);
            return;
         }

         List list = options(value);
         if (list.isEmpty()) {
            setField(value, "selectedSpawnForm", null);
            return;
         }

         String text = (String)getField(value, "selectedSpawnForm");
         boolean flag = false;
         if (text != null && !text.isBlank()) {
            for (Object value2 : list) {
               if (formKeysMatch(value, optionKey(value2), text)) {
                  flag = true;
                  break;
               }
            }
         }

         if (!flag) {
            setField(value, "selectedSpawnForm", defaultKey(list));
         }
      } catch (Throwable error) {
      }
   }

   public static void updateButtonState(Object value) {
      try {
         Object field = getField(value, "pokemonButton");
         if (field == null) {
            return;
         }

         Object field2 = getField(value, "selectedPokemon");
         boolean flag = field2 != null && options(value).size() > 1;
         setField(field, "field_22763", flag);
      } catch (Throwable error) {
      }
   }

   public static boolean mouseScrolled(Object value, double amount, double amount2, double value2, double amount3) {
      InlineFormDropdown.State state = state(value);
      if (!state.open) {
         return false;
      }

      try {
         InlineFormDropdown.Geometry geometry = geometry(value);
         if (geometry != null && inside(geometry, amount, amount2) && amount3 != 0.0) {
            int maxScroll = maxScroll(value);
            state.scroll = clamp(state.scroll + (amount3 < 0.0 ? 1 : -1), 0, maxScroll);
         }
      } catch (Throwable error) {
      }

      return true;
   }

   public static boolean mouseClicked(Object value, double amount, double amount2, int number) {
      InlineFormDropdown.State state = state(value);
      if (state.open && number == 0) {
         try {
            InlineFormDropdown.Geometry geometry = geometry(value);
            Object field = getField(value, "pokemonButton");
            if (field != null && insideButton(field, amount, amount2)) {
               state.open = false;
               return true;
            }

            if (geometry != null && inside(geometry, amount, amount2)) {
               int number2 = (int)((amount2 - geometry.y) / 24.0);
               int value2 = state.scroll + number2;
               List list = options(value);
               if (value2 >= 0 && value2 < list.size()) {
                  select(value, optionKey(list.get(value2)));
                  state.open = false;
                  return true;
               }
            }

            state.open = false;
            return true;
         } catch (Throwable error) {
            state.open = false;
            return true;
         }
      } else {
         return false;
      }
   }

   public static boolean keyPressed(Object value, int number) {
      InlineFormDropdown.State state = state(value);
      if (state.open && number == 256) {
         state.open = false;
         return true;
      } else {
         return false;
      }
   }

   public static void render(Object value, Object value2, int number, int number2) {
      OverlayZ.push(value2);
      InlineFormDropdown.State state = state(value);

      try {
         if (!state.open) {
            return;
         }

         ensureSelectedForm(value);
         List list = options(value);
         InlineFormDropdown.Geometry geometry = geometry(value);
         if (geometry != null && list.size() > 1) {
            int max = Math.max(0, list.size() - 8);
            state.scroll = clamp(state.scroll, 0, max);
            fill(value2, geometry.x - 2, geometry.y - 2, geometry.x + geometry.w + 2, geometry.y + geometry.h() + 2, -15265255);
            String field = (String)getField(value, "selectedSpawnForm");
            Object field2 = getField(value, "field_22793");
            Object field3 = getField(value, "selectedPokemon");

            int number3;
            for (int i = 0; i < geometry.rows && (number3 = state.scroll + i) < list.size(); i++) {
               Object value3 = list.get(number3);
               String optionKey = optionKey(value3);
               String optionLabel = optionLabel(value3);
               int number4 = geometry.y + i * 24;
               boolean flag = number >= geometry.x && number < geometry.x + geometry.w && number2 >= number4 && number2 < number4 + 24;
               boolean formKeysMatch = formKeysMatch(value, optionKey, field);
               int value4 = flag ? -8947849 : (formKeysMatch ? -9936825 : -11250604);
               fill(value2, geometry.x, number4, geometry.x + geometry.w, number4 + 24, value4);
               fill(value2, geometry.x, number4 + 24 - 1, geometry.x + geometry.w, number4 + 24, 1883258944);
               if (formKeysMatch) {
                  drawText(value2, field2, "✓", geometry.x + 4, number4 + 8, 16777045);
               }

               if (field3 instanceof SpeciesInfo species) {
                  MinimapSpriteResolver.SpriteRef spriteForSpawnForm = MinimapSpriteResolver.spriteForSpawnForm(species, optionKey, optionLabel);
                  if (spriteForSpawnForm != null) {
                     MinimapSpriteResolver.useNearest(spriteForSpawnForm);
                     drawTexture(value2, spriteForSpawnForm.texture(), geometry.x + 14, number4 - 4, spriteForSpawnForm.textureWidth(), spriteForSpawnForm.textureHeight());
                  }
               }

               String trimToWidth = trimToWidth(field2, optionLabel, Math.max(20, geometry.w - 60));
               drawText(value2, field2, trimToWidth, geometry.x + 48, number4 + 8, formKeysMatch ? 16777045 : 16777215);
            }

            if (max > 0) {
               number3 = geometry.x + geometry.w - 4;
               int max2 = Math.max(1, list.size());
               int max3 = Math.max(24, (int)Math.round(geometry.h() * ((double)geometry.rows / max2)));
               int value3 = geometry.y + (int)Math.round((geometry.h() - max3) * ((double)state.scroll / max));
               fill(value2, number3, geometry.y, number3 + 3, geometry.y + geometry.h(), -13619152);
               fill(value2, number3, value3, number3 + 3, value3 + max3, -3618616);
            }

            return;
         }

         state.open = false;
      } catch (Throwable error) {
         state.open = false;
         return;
      } finally {
         OverlayZ.pop(value2);
      }
   }

   private static void select(Object value, String text) throws Exception {
      setField(value, "selectedSpawnForm", text);
      invoke(value, "refreshAvailableBiomes");
      String field = (String)getField(value, "selectedBiomeId");
      List list = (List)getField(value, "availableBiomes");
      if (field != null && (list == null || !list.contains(field))) {
         setField(value, "selectedBiomeId", null);
      }

      Object value2;
      setField(value, "statusLine", (value2 = invoke(value, "selectedTargetDisplayName")) == null ? "" : String.valueOf(value2));
      setField(value, "outputLines", List.of("This form has a distinct installed spawn route and will be targeted separately."));
      setField(value, "resultsScrollOffset", 0);
      invoke(value, "refreshButtonLabels");
      invoke(value, "saveRememberedState");
   }

   private static List<?> options(Object value) throws Exception {
      Object field = getField(value, "selectedPokemon");
      InlineFormDropdown.State state = state(value);
      if (field == null) {
         state.optionOwner = null;
         state.options = List.of();
         state.widestLabelWidth = -1;
         return List.of();
      }

      if (field == state.optionOwner) {
         return state.options;
      }

      Object value2 = invoke(value, "allFormChoices", field);
      List list = value2 instanceof List ? (List)value2 : List.of();
      state.optionOwner = field;
      state.options = list;
      state.widestLabelWidth = -1;
      return list;
   }

   private static String defaultKey(List<?> values) throws Exception {
      for (Object value : values) {
         if ("__base__".equalsIgnoreCase(optionKey(value))) {
            return optionKey(value);
         }
      }

      return values.isEmpty() ? null : optionKey(values.get(0));
   }

   private static String optionKey(Object value) throws Exception {
      return String.valueOf(publicMethod(value.getClass(), "key").invoke(value));
   }

   private static String optionLabel(Object value) throws Exception {
      return String.valueOf(publicMethod(value.getClass(), "label").invoke(value));
   }

   private static boolean formKeysMatch(Object value, String text, String text2) {
      if (text != null && text2 != null) {
         try {
            Method method = findMethod(value.getClass(), "formKeysMatch", 2);
            return Boolean.TRUE.equals(method.invoke(null, text, text2));
         } catch (Throwable error) {
            return text.equalsIgnoreCase(text2);
         }
      } else {
         return false;
      }
   }

   private static void scrollSelectedIntoView(Object value, InlineFormDropdown.State state, List<?> values) throws Exception {
      String field = (String)getField(value, "selectedSpawnForm");
      int number = -1;

      for (int i = 0; i < values.size(); i++) {
         if (formKeysMatch(value, optionKey(values.get(i)), field)) {
            number = i;
            break;
         }
      }

      if (number < 0) {
         state.scroll = 0;
      } else {
         if (number < state.scroll) {
            state.scroll = number;
         }

         if (number >= state.scroll + 8) {
            state.scroll = number - 8 + 1;
         }

         state.scroll = clamp(state.scroll, 0, Math.max(0, values.size() - 8));
      }
   }

   private static int maxScroll(Object value) throws Exception {
      return Math.max(0, options(value).size() - 8);
   }

   private static InlineFormDropdown.Geometry geometry(Object value) throws Exception {
      Object field = getField(value, "pokemonButton");
      if (field != null && options(value).size() > 1) {
         int intMethod = intMethod(field, "method_46426");
         int number = intMethod(field, "method_46427");
         int intMethod2 = intMethod(field, "method_25368");
         int number2 = intMethod(field, "method_25364");
         int field2 = (Integer)getField(value, "leftPanelWidth");
         int value2 = (Integer)getField(value, "uiLeft");
         int field3 = (Integer)getField(value, "field_22790");
         Object value3 = getField(value, "field_22793");
         List list = options(value);
         InlineFormDropdown.State state = state(value);
         int min = Math.min(8, list.size());
         if (state.widestLabelWidth < 0) {
            int number5 = 0;

            for (Object value5 : list) {
               number5 = Math.max(number5, textWidth(value3, optionLabel(value5)) + 64);
            }

            state.widestLabelWidth = Math.max(128, number5);
         }

         int min2 = Math.min(field2, state.widestLabelWidth);
         int max = Math.max(value2, Math.min(intMethod, value2 + field2 - min2));
         int number3 = number + number2 + 1;
         int number4 = min * 24;
         int value4 = number3 + number4 + 4 <= field3 ? number3 : number - number4 - 1;
         value4 = Math.max(4, Math.min(value4, field3 - number4 - 4));
         return new InlineFormDropdown.Geometry(max, value4, min2, min);
      } else {
         return null;
      }
   }

   private static boolean inside(InlineFormDropdown.Geometry geometry, double amount, double value) {
      return amount >= geometry.x && amount < geometry.x + geometry.w && value >= geometry.y && value < geometry.y + geometry.h();
   }

   private static boolean insideButton(Object value, double amount, double amount2) throws Exception {
      int intMethod = intMethod(value, "method_46426");
      int number = intMethod(value, "method_46427");
      int intMethod2 = intMethod(value, "method_25368");
      int number2 = intMethod(value, "method_25364");
      return amount >= intMethod && amount < intMethod + intMethod2 && amount2 >= number && amount2 < number + number2;
   }

   private static int intMethod(Object value, String text) throws Exception {
      Method publicMethod = publicMethod(value.getClass(), text);
      return ((Number)publicMethod.invoke(value)).intValue();
   }

   private static int textWidth(Object value, String text) {
      try {
         Method publicMethod = publicMethod(value.getClass(), "method_1727", String.class);
         return ((Number)publicMethod.invoke(value, text)).intValue();
      } catch (Throwable error) {
         return text == null ? 0 : text.length() * 6;
      }
   }

   private static String trimToWidth(Object value, String text, int number) {
      if (textWidth(value, text) <= number) {
         return text;
      }

      String text2 = "...";
      String value2 = text;

      while (!value2.isEmpty() && textWidth(value, value2 + text2) > number) {
         value2 = value2.substring(0, value2.length() - 1);
      }

      return value2 + text2;
   }

   private static void fill(Object value, int number, int number2, int value2, int number3, int value3) throws Exception {
      Method publicMethod = publicMethod(value.getClass(), "method_25294", int.class, int.class, int.class, int.class, int.class);
      publicMethod.invoke(value, number, number2, value2, number3, value3);
   }

   private static void drawText(Object value, Object value2, String text, int number, int number2, int number3) throws Exception {
      Class type = Class.forName("net.minecraft.class_2561");
      Object value3 = type.getMethod("method_43470", String.class).invoke(null, text);
      String text2 = "draw:" + value.getClass().getName() + ":" + value2.getClass().getName() + ":" + value3.getClass().getName();
      Method method = METHOD_CACHE.get(text2);
      if (method == null) {
         for (Method method2 : value.getClass().getMethods()) {
            Class[] types;
            if (method2.getName().equals("method_27535")
               && method2.getParameterCount() == 5
               && (types = method2.getParameterTypes())[0].isAssignableFrom(value2.getClass())
               && types[1].isAssignableFrom(value3.getClass())
               && types[2] == int.class
               && types[3] == int.class
               && types[4] == int.class) {
               method = method2;
               METHOD_CACHE.put(text2, method);
               break;
            }
         }
      }

      if (method == null) {
         throw new NoSuchMethodException("DrawContext.method_27535");
      }

      method.invoke(value, value2, value3, number, number2, number3);
   }

   private static void drawTexture(Object value, Object value2, int number, int number2, int number3, int value3) throws Exception {
      String text = "texture:" + value.getClass().getName() + ":" + value2.getClass().getName();
      Method method = METHOD_CACHE.get(text);
      if (method == null) {
         for (Method method2 : value.getClass().getMethods()) {
            Class[] parameterTypes = method2.getParameterTypes();
            if (method2.getName().equals("method_25293") && method2.getParameterCount() == 11 && parameterTypes[0].isAssignableFrom(value2.getClass())) {
               method = method2;
               METHOD_CACHE.put(text, method);
               break;
            }
         }
      }

      if (method == null) {
         throw new NoSuchMethodException("DrawContext.method_25293");
      }

      method.invoke(value, value2, number, number2, 32, 32, 0.0F, 0.0F, number3, value3, number3, value3);
   }

   private static Object getField(Object value, String text) throws Exception {
      Field field = findField(value.getClass(), text);
      return field.get(value);
   }

   private static void setField(Object value, String text, Object value2) throws Exception {
      Field field = findField(value.getClass(), text);
      field.set(value, value2);
   }

   private static Field findField(Class<?> type, String text) throws NoSuchFieldException {
      String value = type.getName() + "#" + text;
      Field field = FIELD_CACHE.get(value);
      if (field != null) {
         return field;
      }

      for (Class type2 = type; type2 != null; type2 = type2.getSuperclass()) {
         try {
            Field field2 = type2.getDeclaredField(text);
            field2.setAccessible(true);
            FIELD_CACHE.put(value, field2);
            return field2;
         } catch (NoSuchFieldException error) {
         }
      }

      throw new NoSuchFieldException(text);
   }

   private static Object invoke(Object value, String text, Object... value2) throws Exception {
      Method method = findMethod(value.getClass(), text, value2.length);
      return method.invoke(value, value2);
   }

   private static Method findMethod(Class<?> type, String text, int number) throws NoSuchMethodException {
      String value = "declared:" + type.getName() + "#" + text + "/" + number;
      Method method = METHOD_CACHE.get(value);
      if (method != null) {
         return method;
      }

      for (Class type2 = type; type2 != null; type2 = type2.getSuperclass()) {
         for (Method method2 : type2.getDeclaredMethods()) {
            if (method2.getName().equals(text) && method2.getParameterCount() == number) {
               method2.setAccessible(true);
               METHOD_CACHE.put(value, method2);
               return method2;
            }
         }
      }

      throw new NoSuchMethodException(text + "/" + number);
   }

   private static Method publicMethod(Class<?> type, String text, Class<?>... value) throws NoSuchMethodException {
      StringBuilder builder = new StringBuilder("public:").append(type.getName()).append('#').append(text);

      for (Class type2 : value) {
         builder.append('/').append(type2.getName());
      }

      String text2 = builder.toString();
      Method method = METHOD_CACHE.get(text2);
      if (method != null) {
         return method;
      }

      Method method2 = type.getMethod(text, value);
      METHOD_CACHE.put(text2, method2);
      return method2;
   }

   private static int clamp(int number, int value, int number2) {
      return Math.max(value, Math.min(number2, number));
   }

   private record Geometry(int x, int y, int w, int rows) {
      int h() {
         return this.rows * 24;
      }
   }

   private static final class State {
      boolean open;
      int scroll;
      Object optionOwner;
      List<?> options = List.of();
      int widestLabelWidth = -1;
   }
}
