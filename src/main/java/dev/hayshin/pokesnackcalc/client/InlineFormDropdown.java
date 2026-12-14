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

   private static InlineFormDropdown.State state(Object screen) {
      return STATES.computeIfAbsent(screen, item -> new InlineFormDropdown.State());
   }

   public static void toggle(Object screen) {
      try {
         ensureSelectedForm(screen);
         List options = options(screen);
         InlineFormDropdown.State state = state(screen);
         if (options.size() <= 1) {
            state.open = false;
            return;
         }

         setField(screen, "pokemonSortMenuOpen", false);
         state.open = !state.open;
         if (state.open) {
            scrollSelectedIntoView(screen, state, options);
         }
      } catch (Throwable error) {
      }
   }

   public static void ensureSelectedForm(Object screen) {
      try {
         Object pokemon = getField(screen, "selectedPokemon");
         if (pokemon == null) {
            setField(screen, "selectedSpawnForm", null);
            return;
         }

         List options = options(screen);
         if (options.isEmpty()) {
            setField(screen, "selectedSpawnForm", null);
            return;
         }

         String selectedForm = (String)getField(screen, "selectedSpawnForm");
         boolean found = false;
         if (selectedForm != null && !selectedForm.isBlank()) {
            for (Object option : options) {
               if (formKeysMatch(screen, optionKey(option), selectedForm)) {
                  found = true;
                  break;
               }
            }
         }

         if (!found) {
            setField(screen, "selectedSpawnForm", defaultKey(options));
         }
      } catch (Throwable error) {
      }
   }

   public static void updateButtonState(Object screen) {
      try {
         Object button = getField(screen, "pokemonButton");
         if (button == null) {
            return;
         }

         Object pokemon = getField(screen, "selectedPokemon");
         boolean active = pokemon != null && options(screen).size() > 1;
         setField(button, "field_22763", active);
      } catch (Throwable error) {
      }
   }

   public static boolean mouseScrolled(Object screen, double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      InlineFormDropdown.State state = state(screen);
      if (!state.open) {
         return false;
      }

      try {
         InlineFormDropdown.Geometry geometry = geometry(screen);
         if (geometry != null && inside(geometry, mouseX, mouseY) && verticalAmount != 0.0) {
            int maxScroll = maxScroll(screen);
            state.scroll = clamp(state.scroll + (verticalAmount < 0.0 ? 1 : -1), 0, maxScroll);
         }
      } catch (Throwable error) {
      }

      return true;
   }

   public static boolean mouseClicked(Object screen, double mouseX, double mouseY, int button) {
      InlineFormDropdown.State state = state(screen);
      if (state.open && button == 0) {
         try {
            InlineFormDropdown.Geometry geometry = geometry(screen);
            Object pokemonButton = getField(screen, "pokemonButton");
            if (pokemonButton != null && insideButton(pokemonButton, mouseX, mouseY)) {
               state.open = false;
               return true;
            }

            if (geometry != null && inside(geometry, mouseX, mouseY)) {
               int row = (int)((mouseY - geometry.y) / 24.0);
               int index = state.scroll + row;
               List options = options(screen);
               if (index >= 0 && index < options.size()) {
                  select(screen, optionKey(options.get(index)));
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

   public static boolean keyPressed(Object screen, int keyCode) {
      InlineFormDropdown.State state = state(screen);
      if (state.open && keyCode == 256) {
         state.open = false;
         return true;
      } else {
         return false;
      }
   }

   public static void render(Object screen, Object context, int mouseX, int mouseY) {
      OverlayZ.push(context);
      InlineFormDropdown.State state = state(screen);

      try {
         if (!state.open) {
            return;
         }

         ensureSelectedForm(screen);
         List options = options(screen);
         InlineFormDropdown.Geometry geometry = geometry(screen);
         if (geometry != null && options.size() > 1) {
            int maxScroll = Math.max(0, options.size() - 8);
            state.scroll = clamp(state.scroll, 0, maxScroll);
            fill(context, geometry.x - 2, geometry.y - 2, geometry.x + geometry.w + 2, geometry.y + geometry.h() + 2, -15265255);
            String selectedForm = (String)getField(screen, "selectedSpawnForm");
            Object textRenderer = getField(screen, "field_22793");
            Object pokemon = getField(screen, "selectedPokemon");

            int index;
            for (int i = 0; i < geometry.rows && (index = state.scroll + i) < options.size(); i++) {
               Object option = options.get(index);
               String optionKey = optionKey(option);
               String optionLabel = optionLabel(option);
               int rowY = geometry.y + i * 24;
               boolean hovered = mouseX >= geometry.x && mouseX < geometry.x + geometry.w && mouseY >= rowY && mouseY < rowY + 24;
               boolean selected = formKeysMatch(screen, optionKey, selectedForm);
               int background = hovered ? -8947849 : (selected ? -9936825 : -11250604);
               fill(context, geometry.x, rowY, geometry.x + geometry.w, rowY + 24, background);
               fill(context, geometry.x, rowY + 24 - 1, geometry.x + geometry.w, rowY + 24, 1883258944);
               if (selected) {
                  drawText(context, textRenderer, "✓", geometry.x + 4, rowY + 8, 16777045);
               }

               if (pokemon instanceof SpeciesInfo species) {
                  MinimapSpriteResolver.SpriteRef sprite = MinimapSpriteResolver.spriteForSpawnForm(species, optionKey, optionLabel);
                  if (sprite != null) {
                     MinimapSpriteResolver.useNearest(sprite);
                     drawTexture(context, sprite.texture(), geometry.x + 14, rowY - 4, sprite.textureWidth(), sprite.textureHeight());
                  }
               }

               String label = trimToWidth(textRenderer, optionLabel, Math.max(20, geometry.w - 60));
               drawText(context, textRenderer, label, geometry.x + 48, rowY + 8, selected ? 16777045 : 16777215);
            }

            if (maxScroll > 0) {
               int barX = geometry.x + geometry.w - 4;
               int optionCount = Math.max(1, options.size());
               int thumbHeight = Math.max(24, (int)Math.round(geometry.h() * ((double)geometry.rows / optionCount)));
               int thumbY = geometry.y + (int)Math.round((geometry.h() - thumbHeight) * ((double)state.scroll / maxScroll));
               fill(context, barX, geometry.y, barX + 3, geometry.y + geometry.h(), -13619152);
               fill(context, barX, thumbY, barX + 3, thumbY + thumbHeight, -3618616);
            }

            return;
         }

         state.open = false;
      } catch (Throwable error) {
         state.open = false;
         return;
      } finally {
         OverlayZ.pop(context);
      }
   }

   private static void select(Object screen, String formKey) throws Exception {
      setField(screen, "selectedSpawnForm", formKey);
      invoke(screen, "refreshAvailableBiomes");
      String biomeId = (String)getField(screen, "selectedBiomeId");
      List biomes = (List)getField(screen, "availableBiomes");
      if (biomeId != null && (biomes == null || !biomes.contains(biomeId))) {
         setField(screen, "selectedBiomeId", null);
      }

      Object targetName;
      setField(screen, "statusLine", (targetName = invoke(screen, "selectedTargetDisplayName")) == null ? "" : String.valueOf(targetName));
      setField(screen, "outputLines", List.of("This form has its own spawn routes."));
      setField(screen, "resultsScrollOffset", 0);
      invoke(screen, "refreshButtonLabels");
      invoke(screen, "saveRememberedState");
   }

   private static List<?> options(Object screen) throws Exception {
      Object pokemon = getField(screen, "selectedPokemon");
      InlineFormDropdown.State state = state(screen);
      if (pokemon == null) {
         state.optionOwner = null;
         state.options = List.of();
         state.widestLabelWidth = -1;
         return List.of();
      }

      if (pokemon == state.optionOwner) {
         return state.options;
      }

      Object choices = invoke(screen, "allFormChoices", pokemon);
      List options = choices instanceof List ? (List)choices : List.of();
      state.optionOwner = pokemon;
      state.options = options;
      state.widestLabelWidth = -1;
      return options;
   }

   private static String defaultKey(List<?> options) throws Exception {
      for (Object option : options) {
         if ("__base__".equalsIgnoreCase(optionKey(option))) {
            return optionKey(option);
         }
      }

      return options.isEmpty() ? null : optionKey(options.get(0));
   }

   private static String optionKey(Object option) throws Exception {
      return String.valueOf(publicMethod(option.getClass(), "key").invoke(option));
   }

   private static String optionLabel(Object option) throws Exception {
      return String.valueOf(publicMethod(option.getClass(), "label").invoke(option));
   }

   private static boolean formKeysMatch(Object screen, String left, String right) {
      if (left != null && right != null) {
         try {
            Method method = findMethod(screen.getClass(), "formKeysMatch", 2);
            return Boolean.TRUE.equals(method.invoke(null, left, right));
         } catch (Throwable error) {
            return left.equalsIgnoreCase(right);
         }
      } else {
         return false;
      }
   }

   private static void scrollSelectedIntoView(Object screen, InlineFormDropdown.State state, List<?> options) throws Exception {
      String selectedForm = (String)getField(screen, "selectedSpawnForm");
      int selectedIndex = -1;

      for (int i = 0; i < options.size(); i++) {
         if (formKeysMatch(screen, optionKey(options.get(i)), selectedForm)) {
            selectedIndex = i;
            break;
         }
      }

      if (selectedIndex < 0) {
         state.scroll = 0;
      } else {
         if (selectedIndex < state.scroll) {
            state.scroll = selectedIndex;
         }

         if (selectedIndex >= state.scroll + 8) {
            state.scroll = selectedIndex - 8 + 1;
         }

         state.scroll = clamp(state.scroll, 0, Math.max(0, options.size() - 8));
      }
   }

   private static int maxScroll(Object screen) throws Exception {
      return Math.max(0, options(screen).size() - 8);
   }

   private static InlineFormDropdown.Geometry geometry(Object screen) throws Exception {
      Object button = getField(screen, "pokemonButton");
      if (button != null && options(screen).size() > 1) {
         int buttonX = intMethod(button, "method_46426");
         int buttonY = intMethod(button, "method_46427");
         int buttonWidth = intMethod(button, "method_25368");
         int buttonHeight = intMethod(button, "method_25364");
         int panelWidth = (Integer)getField(screen, "leftPanelWidth");
         int uiLeft = (Integer)getField(screen, "uiLeft");
         int screenHeight = (Integer)getField(screen, "field_22790");
         Object textRenderer = getField(screen, "field_22793");
         List options = options(screen);
         InlineFormDropdown.State state = state(screen);
         int rows = Math.min(8, options.size());
         if (state.widestLabelWidth < 0) {
            int widest = 0;

            for (Object option : options) {
               widest = Math.max(widest, textWidth(textRenderer, optionLabel(option)) + 64);
            }

            state.widestLabelWidth = Math.max(128, widest);
         }

         int width = Math.min(panelWidth, state.widestLabelWidth);
         int x = Math.max(uiLeft, Math.min(buttonX, uiLeft + panelWidth - width));
         int below = buttonY + buttonHeight + 1;
         int height = rows * 24;
         int y = below + height + 4 <= screenHeight ? below : buttonY - height - 1;
         y = Math.max(4, Math.min(y, screenHeight - height - 4));
         return new InlineFormDropdown.Geometry(x, y, width, rows);
      } else {
         return null;
      }
   }

   private static boolean inside(InlineFormDropdown.Geometry geometry, double x, double y) {
      return x >= geometry.x && x < geometry.x + geometry.w && y >= geometry.y && y < geometry.y + geometry.h();
   }

   private static boolean insideButton(Object button, double mouseX, double mouseY) throws Exception {
      int x = intMethod(button, "method_46426");
      int y = intMethod(button, "method_46427");
      int width = intMethod(button, "method_25368");
      int height = intMethod(button, "method_25364");
      return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
   }

   private static int intMethod(Object target, String name) throws Exception {
      Method method = publicMethod(target.getClass(), name);
      return ((Number)method.invoke(target)).intValue();
   }

   private static int textWidth(Object textRenderer, String text) {
      try {
         Method method = publicMethod(textRenderer.getClass(), "method_1727", String.class);
         return ((Number)method.invoke(textRenderer, text)).intValue();
      } catch (Throwable error) {
         return text == null ? 0 : text.length() * 6;
      }
   }

   private static String trimToWidth(Object textRenderer, String text, int maxWidth) {
      if (textWidth(textRenderer, text) <= maxWidth) {
         return text;
      }

      String ellipsis = "...";
      String trimmed = text;

      while (!trimmed.isEmpty() && textWidth(textRenderer, trimmed + ellipsis) > maxWidth) {
         trimmed = trimmed.substring(0, trimmed.length() - 1);
      }

      return trimmed + ellipsis;
   }

   private static void fill(Object context, int x1, int y1, int x2, int y2, int color) throws Exception {
      Method method = publicMethod(context.getClass(), "method_25294", int.class, int.class, int.class, int.class, int.class);
      method.invoke(context, x1, y1, x2, y2, color);
   }

   private static void drawText(Object context, Object textRenderer, String text, int x, int y, int color) throws Exception {
      Class textClass = Class.forName("net.minecraft.class_2561");
      Object literal = textClass.getMethod("method_43470", String.class).invoke(null, text);
      String cacheKey = "draw:" + context.getClass().getName() + ":" + textRenderer.getClass().getName() + ":" + literal.getClass().getName();
      Method method = METHOD_CACHE.get(cacheKey);
      if (method == null) {
         for (Method candidate : context.getClass().getMethods()) {
            Class[] types;
            if (candidate.getName().equals("method_27535")
               && candidate.getParameterCount() == 5
               && (types = candidate.getParameterTypes())[0].isAssignableFrom(textRenderer.getClass())
               && types[1].isAssignableFrom(literal.getClass())
               && types[2] == int.class
               && types[3] == int.class
               && types[4] == int.class) {
               method = candidate;
               METHOD_CACHE.put(cacheKey, method);
               break;
            }
         }
      }

      if (method == null) {
         throw new NoSuchMethodException("DrawContext.method_27535");
      }

      method.invoke(context, textRenderer, literal, x, y, color);
   }

   private static void drawTexture(Object context, Object texture, int x, int y, int textureWidth, int textureHeight) throws Exception {
      String cacheKey = "texture:" + context.getClass().getName() + ":" + texture.getClass().getName();
      Method method = METHOD_CACHE.get(cacheKey);
      if (method == null) {
         for (Method candidate : context.getClass().getMethods()) {
            Class[] parameterTypes = candidate.getParameterTypes();
            if (candidate.getName().equals("method_25293") && candidate.getParameterCount() == 11 && parameterTypes[0].isAssignableFrom(texture.getClass())) {
               method = candidate;
               METHOD_CACHE.put(cacheKey, method);
               break;
            }
         }
      }

      if (method == null) {
         throw new NoSuchMethodException("DrawContext.method_25293");
      }

      method.invoke(context, texture, x, y, 32, 32, 0.0F, 0.0F, textureWidth, textureHeight, textureWidth, textureHeight);
   }

   private static Object getField(Object target, String name) throws Exception {
      Field field = findField(target.getClass(), name);
      return field.get(target);
   }

   private static void setField(Object target, String name, Object newValue) throws Exception {
      Field field = findField(target.getClass(), name);
      field.set(target, newValue);
   }

   private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
      String cacheKey = type.getName() + "#" + name;
      Field cached = FIELD_CACHE.get(cacheKey);
      if (cached != null) {
         return cached;
      }

      for (Class current = type; current != null; current = current.getSuperclass()) {
         try {
            Field found = current.getDeclaredField(name);
            found.setAccessible(true);
            FIELD_CACHE.put(cacheKey, found);
            return found;
         } catch (NoSuchFieldException error) {
         }
      }

      throw new NoSuchFieldException(name);
   }

   private static Object invoke(Object target, String name, Object... args) throws Exception {
      Method method = findMethod(target.getClass(), name, args.length);
      return method.invoke(target, args);
   }

   private static Method findMethod(Class<?> type, String name, int parameterCount) throws NoSuchMethodException {
      String cacheKey = "declared:" + type.getName() + "#" + name + "/" + parameterCount;
      Method cached = METHOD_CACHE.get(cacheKey);
      if (cached != null) {
         return cached;
      }

      for (Class current = type; current != null; current = current.getSuperclass()) {
         for (Method candidate : current.getDeclaredMethods()) {
            if (candidate.getName().equals(name) && candidate.getParameterCount() == parameterCount) {
               candidate.setAccessible(true);
               METHOD_CACHE.put(cacheKey, candidate);
               return candidate;
            }
         }
      }

      throw new NoSuchMethodException(name + "/" + parameterCount);
   }

   private static Method publicMethod(Class<?> type, String name, Class<?>... parameterTypes) throws NoSuchMethodException {
      StringBuilder builder = new StringBuilder("public:").append(type.getName()).append('#').append(name);

      for (Class parameterType : parameterTypes) {
         builder.append('/').append(parameterType.getName());
      }

      String cacheKey = builder.toString();
      Method cached = METHOD_CACHE.get(cacheKey);
      if (cached != null) {
         return cached;
      }

      Method found = type.getMethod(name, parameterTypes);
      METHOD_CACHE.put(cacheKey, found);
      return found;
   }

   private static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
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
