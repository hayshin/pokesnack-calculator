package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.ComponentType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public final class PokeSnackGiver {
   private static final Identifier POKE_SNACK_ID = Identifier.of("cobblemon", "poke_snack");
   private static final Identifier BAIT_EFFECTS_COMPONENT_ID = Identifier.of("cobblemon", "bait_effects");
   private static final Identifier INGREDIENT_COMPONENT_ID = Identifier.of("cobblemon", "ingredient");
   private static final Identifier FOOD_COLOUR_COMPONENT_ID = Identifier.of("cobblemon", "food_colour");
   private static final String BAIT_EFFECTS_CLASS = "com.cobblemon.mod.common.item.components.BaitEffectsComponent";
   private static final String INGREDIENT_CLASS = "com.cobblemon.mod.common.item.components.IngredientComponent";
   private static final String SPAWN_BAIT_EFFECTS_CLASS = "com.cobblemon.mod.common.api.fishing.SpawnBaitEffects";
   private static final String SEASONINGS_CLASS = "com.cobblemon.mod.common.api.cooking.Seasonings";
   private static final String FOOD_COLOUR_CLASS = "com.cobblemon.mod.common.item.components.FoodColourComponent";

   private PokeSnackGiver() {
   }

   public static boolean canGive(MinecraftClient client) {
      if (client == null || client.player == null || client.world == null || client.interactionManager == null) {
         return false;
      } else {
         return client.interactionManager.hasCreativeInventory() ? true : canUseGiveCommand(client);
      }
   }

   public static boolean canUseGiveCommand(MinecraftClient client) {
      if (client != null && client.player != null && client.player.networkHandler != null) {
         try {
            return client.player.networkHandler.getCommandDispatcher().getRoot().getChild("give") != null;
         } catch (RuntimeException error) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static PokeSnackGiver.GiveResult giveSelected(MinecraftClient client, Seasoning[] seasonings, int number) {
      if (client == null || client.player == null || client.world == null || client.interactionManager == null) {
         return PokeSnackGiver.GiveResult.failure("Join a world/server before giving a PokéSnack.");
      }

      if (number >= 1 && number <= 64) {
         try {
            PokeSnackGiver.BuiltSnack selected = buildSelected(seasonings);
            if (client.interactionManager.hasCreativeInventory()) {
               return giveThroughCreativeInventory(client, selected, number);
            }

            if (!canUseGiveCommand(client)) {
               return PokeSnackGiver.GiveResult.failure("Creative mode or access to /give is required to give a PokéSnack.");
            }

            int value = number;

            while (value > 0) {
               int min = Math.min(16, value);
               client.player.networkHandler.sendChatCommand(buildGiveCommand(selected, min));
               value -= min;
            }

            return PokeSnackGiver.GiveResult.success("Requested " + number + " PokéSnack" + (number == 1 ? "" : "s") + " via /give: " + selected.description());
         } catch (ClassNotFoundException error) {
            return PokeSnackGiver.GiveResult.failure("Cobblemon's PokéSnack component classes were not found. Is Cobblemon 1.7.x loaded?");
         } catch (Exception error) {
            String text = error.getMessage();
            if (text == null || text.isBlank()) {
               text = error.getClass().getSimpleName();
            }

            return PokeSnackGiver.GiveResult.failure("Could not build PokéSnack: " + text);
         }
      } else {
         return PokeSnackGiver.GiveResult.failure("PokéSnack amount must be between 1 and 64.");
      }
   }

   public static PokeSnackGiver.GiveResult copySelectedItemArgument(MinecraftClient client, Seasoning[] seasonings) {
      if (client == null) {
         return PokeSnackGiver.GiveResult.failure("Minecraft client is not available.");
      }

      try {
         PokeSnackGiver.BuiltSnack selected = buildSelected(seasonings);
         String chatSafeItemArgument = buildChatSafeItemArgument(selected);
         String text = "/give @s " + chatSafeItemArgument + " 1";
         if (text.length() > 256) {
            return PokeSnackGiver.GiveResult.failure("This PokéSnack's effects are too long for Minecraft chat. Use Give instead.");
         }

         GLFW.glfwSetClipboardString(client.getWindow().getHandle(), text);
         return PokeSnackGiver.GiveResult.success("Copied a ready-to-paste /give command. Effects are preserved; colour and ingredient display are omitted.");
      } catch (ClassNotFoundException error) {
         return PokeSnackGiver.GiveResult.failure("Cobblemon's PokéSnack component classes were not found. Is Cobblemon 1.7.x loaded?");
      } catch (Exception error) {
         String text = error.getMessage();
         if (text == null || text.isBlank()) {
            text = error.getClass().getSimpleName();
         }

         return PokeSnackGiver.GiveResult.failure("Could not copy PokéSnack item: " + text);
      }
   }

   private static PokeSnackGiver.BuiltSnack buildSelected(Seasoning[] seasonings) throws Exception {
      Item item = Registries.ITEM.get(POKE_SNACK_ID);
      if (item != null && item != Items.AIR) {
         ItemStack value = new ItemStack(item, 1);
         ArrayList arrayList = new ArrayList();
         ArrayList arrayList2 = new ArrayList();
         ArrayList value2 = new ArrayList();
         ArrayList arrayList3 = new ArrayList();
         ArrayList value3 = new ArrayList();
         if (seasonings != null) {
            for (Seasoning seasoning : seasonings) {
               if (seasoning != null && seasoning != Seasoning.NONE) {
                  Identifier id = Identifier.tryParse(seasoning.itemId());
                  if (id == null) {
                     throw new IllegalStateException("Invalid ingredient id for " + seasoning.displayName);
                  }

                  Item item2 = Registries.ITEM.get(id);
                  if (item2 == null || item2 == Items.AIR) {
                     throw new IllegalStateException("Ingredient is not registered: " + id);
                  }

                  ItemStack stack2 = new ItemStack(item2);
                  arrayList.add(id);
                  value3.add(shortName(seasoning));
                  arrayList2.addAll(getBaitIdentifiers(stack2));
                  Object seasoningColour = getSeasoningColour(stack2);
                  if (seasoningColour != null) {
                     value2.add(seasoningColour);
                     arrayList3.add(seasoningColour.toString().toLowerCase(Locale.ROOT));
                  }
               }
            }
         }

         boolean applyCobblemonRecipeProcessors = applyCobblemonRecipeProcessors(value, arrayList);
         if (!applyCobblemonRecipeProcessors) {
            if (!arrayList2.isEmpty()) {
               Object newListComponent = newListComponent("com.cobblemon.mod.common.item.components.BaitEffectsComponent", arrayList2);
               setRawComponent(value, BAIT_EFFECTS_COMPONENT_ID, newListComponent);
            }

            if (!arrayList.isEmpty()) {
               Object newListComponent = newListComponent("com.cobblemon.mod.common.item.components.IngredientComponent", arrayList);
               setRawComponent(value, INGREDIENT_COMPONENT_ID, newListComponent);
            }

            if (!value2.isEmpty()) {
               Object newListComponent = newListComponent("com.cobblemon.mod.common.item.components.FoodColourComponent", value2);
               setRawComponent(value, FOOD_COLOUR_COMPONENT_ID, newListComponent);
            }
         }

         SessionDiagnostics.event(
            "snack-component-order",
            "source=" + (applyCobblemonRecipeProcessors ? "cobblemon-processors" : "compatibility-fallback") + " ingredients=" + arrayList + " colours=" + arrayList3
         );
         String text = value3.isEmpty() ? "Base PokéSnack (no modifiers)" : String.join(" + ", value3);
         return new PokeSnackGiver.BuiltSnack(value, List.copyOf(arrayList), List.copyOf(arrayList2), List.copyOf(arrayList3), text);
      } else {
         throw new IllegalStateException("cobblemon:poke_snack is not registered");
      }
   }

   private static boolean applyCobblemonRecipeProcessors(ItemStack value, List<Identifier> ids) {
      ArrayList<ItemStack> stacks = new ArrayList<>(ids.size());

      for (Identifier id : ids) {
         Item item = Registries.ITEM.get(id);
         if (item == null || item == Items.AIR) {
            return false;
         }

         stacks.add(new ItemStack(item));
      }

      try {
         for (String text : List.of(
            "com.cobblemon.mod.common.item.crafting.FoodColourSeasoningProcessor",
            "com.cobblemon.mod.common.item.crafting.IngredientSeasoningProcessor",
            "com.cobblemon.mod.common.item.crafting.BaitSeasoningProcessor"
         )) {
            Class<?> type = Class.forName(text);
            Object value2 = type.getField("INSTANCE").get(null);
            Method method = Arrays.stream(type.getMethods())
               .filter(item -> item.getName().equals("apply"))
               .filter(item -> item.getParameterCount() == 2)
               .findFirst()
               .orElseThrow(() -> new NoSuchMethodException(text + ".apply"));
            method.invoke(value2, value, stacks);
         }

         return true;
      } catch (ReflectiveOperationException | RuntimeException error) {
         SessionDiagnostics.event(
            "snack-component-processor",
            "result=fallback type=" + error.getClass().getSimpleName() + " message=" + String.valueOf(error.getMessage())
         );
         return false;
      }
   }

   private static Object getSeasoningColour(ItemStack value) {
      try {
         Class type = Class.forName("com.cobblemon.mod.common.api.cooking.Seasonings");
         Object value2 = type.getField("INSTANCE").get(null);
         Method method = Arrays.stream(type.getMethods())
            .filter(item -> item.getName().equals("getFromItemStack"))
            .filter(item -> item.getParameterCount() == 1)
            .findFirst()
            .orElse(null);
         if (method == null) {
            return null;
         }

         Object value3 = method.invoke(value2, value);
         if (value3 == null) {
            return null;
         }

         Method method2 = Arrays.stream(value3.getClass().getMethods())
            .filter(item -> item.getName().equals("getColour"))
            .filter(item -> item.getParameterCount() == 0)
            .findFirst()
            .orElse(null);
         return method2 == null ? null : method2.invoke(value3);
      } catch (ReflectiveOperationException | RuntimeException error) {
         return null;
      }
   }

   private static List<Identifier> getBaitIdentifiers(ItemStack value) throws Exception {
      Class type = Class.forName("com.cobblemon.mod.common.api.fishing.SpawnBaitEffects");
      Method method = Arrays.stream(type.getMethods())
         .filter(item -> item.getName().equals("getBaitIdentifiersFromItem"))
         .filter(item -> Modifier.isStatic(item.getModifiers()))
         .filter(item -> item.getParameterCount() == 1)
         .findFirst()
         .orElseThrow(() -> new NoSuchMethodException("SpawnBaitEffects.getBaitIdentifiersFromItem"));
      if (!(method.invoke(null, value.getRegistryEntry()) instanceof List list)) {
         return List.of();
      } else {
         ArrayList arrayList = new ArrayList();

         for (Object value2 : list) {
            if (value2 instanceof Identifier id2) {
               arrayList.add(id2);
            } else {
               Identifier id3;
               if (value2 != null && (id3 = Identifier.tryParse(value2.toString())) != null) {
                  arrayList.add(id3);
               }
            }
         }

         Identifier id;
         if (arrayList.isEmpty() && (id = getSeasoningFallbackIdentifier(value)) != null) {
            arrayList.add(id);
         }

         return arrayList;
      }
   }

   private static Identifier getSeasoningFallbackIdentifier(ItemStack value) {
      try {
         Class type = Class.forName("com.cobblemon.mod.common.api.cooking.Seasonings");
         Object value2 = type.getField("INSTANCE").get(null);
         Method method = Arrays.stream(type.getMethods())
            .filter(item -> item.getName().equals("getFromItemStack"))
            .filter(item -> item.getParameterCount() == 1)
            .findFirst()
            .orElse(null);
         if (method == null) {
            return null;
         }

         Object value3 = method.invoke(value2, value);
         if (value3 == null) {
            return null;
         }

         Method method2 = Arrays.stream(value3.getClass().getMethods())
            .filter(item -> item.getName().equals("getBaitEffects"))
            .filter(item -> item.getParameterCount() == 0)
            .findFirst()
            .orElse(null);
         if (method2 == null) {
            return null;
         }

         Object value4 = method2.invoke(value3);
         List list;
         if (value4 instanceof List && !(list = (List)value4).isEmpty()) {
            Method method3 = Arrays.stream(value3.getClass().getMethods())
               .filter(item -> item.getName().equals("getIngredient"))
               .filter(item -> item.getParameterCount() == 0)
               .findFirst()
               .orElse(null);
            if (method3 == null) {
               return null;
            }

            Object value5 = method3.invoke(value3);
            if (value5 == null) {
               return null;
            }

            Method method4 = Arrays.stream(value5.getClass().getMethods())
               .filter(item -> item.getName().equals("getIdentifier"))
               .filter(item -> item.getParameterCount() == 0)
               .findFirst()
               .orElse(null);
            if (method4 == null) {
               return null;
            }

            Object value6 = method4.invoke(value5);
            if (value6 == null) {
               return null;
            }

            Identifier id = Identifier.tryParse(value6.toString());
            return id == null ? null : Identifier.of("seasonings", id.getPath());
         } else {
            return null;
         }
      } catch (ReflectiveOperationException | RuntimeException error) {
         return null;
      }
   }

   private static Object newListComponent(String text, List<?> values) throws Exception {
      Class type = Class.forName(text);
      Constructor constructor = type.getConstructor(List.class);
      return constructor.newInstance(new ArrayList(values));
   }

   private static void setRawComponent(ItemStack value, Identifier id, Object value2) {
      ComponentType componentType = Registries.DATA_COMPONENT_TYPE.get(id);
      if (componentType == null) {
         throw new IllegalStateException("Missing data component: " + id);
      }

      value.set(componentType, value2);
   }

   private static PokeSnackGiver.GiveResult giveThroughCreativeInventory(MinecraftClient client, PokeSnackGiver.BuiltSnack builtSnack, int number) {
      List<Integer> numbers = new ArrayList<>();
      List<Integer> value = new ArrayList<>();
      int number2 = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack stack2 = client.player.getInventory().getStack(i);
         if (stack2.isEmpty()) {
            value.add(i);
            number2 += 16;
         } else if (ItemStack.areItemsAndComponentsEqual(stack2, builtSnack.stack()) && stack2.getCount() < 16) {
            numbers.add(i);
            number2 += 16 - stack2.getCount();
         }
      }

      if (number2 < number) {
         return PokeSnackGiver.GiveResult.failure("Not enough inventory space for " + number + " PokéSnacks (matching stacks hold at most 16).");
      }

      int value2 = number;

      for (Integer number3 : numbers) {
         int value3 = number3;
         ItemStack stack2 = client.player.getInventory().getStack(value3).copy();
         int min = Math.min(16 - stack2.getCount(), value2);
         if (min > 0) {
            stack2.setCount(stack2.getCount() + min);
            int number4 = value3 < 9 ? 36 + value3 : value3;
            client.player.getInventory().setStack(value3, stack2.copy());
            client.interactionManager.clickCreativeStack(stack2, number4);
            if ((value2 -= min) <= 0) {
               break;
            }
         }
      }

      for (Integer number3 : value) {
         int value3 = number3;
         if (value2 <= 0) {
            break;
         }

         int min = Math.min(16, value2);
         int number4 = value3 < 9 ? 36 + value3 : value3;
         ItemStack stack2 = builtSnack.stack().copy();
         stack2.setCount(min);
         client.player.getInventory().setStack(value3, stack2.copy());
         client.interactionManager.clickCreativeStack(stack2, number4);
         value2 -= min;
      }

      return PokeSnackGiver.GiveResult.success("Gave " + number + " PokéSnack" + (number == 1 ? "" : "s") + ": " + builtSnack.description());
   }

   private static String buildItemArgument(PokeSnackGiver.BuiltSnack builtSnack) {
      StringBuilder builder = new StringBuilder("cobblemon:poke_snack");
      ArrayList arrayList = new ArrayList();
      if (!builtSnack.baitEffectIds().isEmpty()) {
         arrayList.add("cobblemon:bait_effects=" + identifierListForCommand(builtSnack.baitEffectIds()));
      }

      if (!builtSnack.ingredientIds().isEmpty()) {
         arrayList.add("cobblemon:ingredient=" + identifierListForCommand(builtSnack.ingredientIds()));
      }

      if (!builtSnack.foodColourNames().isEmpty()) {
         arrayList.add("cobblemon:food_colour=" + stringListForCommand(builtSnack.foodColourNames()));
      }

      if (!arrayList.isEmpty()) {
         builder.append('[').append(String.join(",", arrayList)).append(']');
      }

      return builder.toString();
   }

   private static String buildChatSafeItemArgument(PokeSnackGiver.BuiltSnack builtSnack) {
      StringBuilder builder = new StringBuilder("cobblemon:poke_snack");
      if (!builtSnack.baitEffectIds().isEmpty()) {
         builder.append("[cobblemon:bait_effects=").append(identifierListForCommand(builtSnack.baitEffectIds())).append(']');
      }

      return builder.toString();
   }

   private static String buildGiveCommand(PokeSnackGiver.BuiltSnack builtSnack, int number) {
      return "give @s " + buildItemArgument(builtSnack) + " " + number;
   }

   private static String identifierListForCommand(List<Identifier> ids) {
      ArrayList arrayList = new ArrayList();

      for (Identifier id : ids) {
         arrayList.add("\"" + id.toString().replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
      }

      return "[" + String.join(",", arrayList) + "]";
   }

   private static String stringListForCommand(List<String> texts) {
      ArrayList arrayList = new ArrayList();

      for (String text : texts) {
         arrayList.add("\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
      }

      return "[" + String.join(",", arrayList) + "]";
   }

   private static String shortName(Seasoning seasoning) {
      String displayName = seasoning.displayName;
      int index = displayName.indexOf(" (");
      return index > 0 ? displayName.substring(0, index) : displayName;
   }

   private record BuiltSnack(ItemStack stack, List<Identifier> ingredientIds, List<Identifier> baitEffectIds, List<String> foodColourNames, String description) {
   }

   public record GiveResult(boolean success, String message) {
      static PokeSnackGiver.GiveResult success(String text) {
         return new PokeSnackGiver.GiveResult(true, text);
      }

      static PokeSnackGiver.GiveResult failure(String text) {
         return new PokeSnackGiver.GiveResult(false, text);
      }
   }
}
