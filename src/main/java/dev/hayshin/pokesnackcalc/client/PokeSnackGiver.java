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

   /**
    * What to hand out. Cooked items run the campfire-pot recipe's seasoning processors in the recipe's order
    * (campfire_pot/poke_snack.json, campfire_pot/poke_bait.json); a raw item is the first ingredient as is.
    */
   public enum Product {
      SNACK("cobblemon:poke_snack", "PokéSnack", "PokéSnacks", true, List.of(
         "com.cobblemon.mod.common.item.crafting.FoodColourSeasoningProcessor",
         "com.cobblemon.mod.common.item.crafting.IngredientSeasoningProcessor",
         "com.cobblemon.mod.common.item.crafting.BaitSeasoningProcessor"
      )),
      BAIT("cobblemon:poke_bait", "Poké Bait", "Poké Bait", false, List.of(
         "com.cobblemon.mod.common.item.crafting.BaitSeasoningProcessor",
         "com.cobblemon.mod.common.item.crafting.FoodColourSeasoningProcessor"
      )),
      RAW(null, "bait item", "bait items", false, List.of());

      final String itemId;
      final String singular;
      final String plural;
      final boolean ingredientComponent;
      final List<String> processors;

      Product(String itemId, String singular, String plural, boolean ingredientComponent, List<String> processors) {
         this.itemId = itemId;
         this.singular = singular;
         this.plural = plural;
         this.ingredientComponent = ingredientComponent;
         this.processors = processors;
      }

      String countText(int amount) {
         return amount + " " + (amount == 1 ? this.singular : this.plural);
      }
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

   public static PokeSnackGiver.GiveResult giveSelected(MinecraftClient client, Seasoning[] seasonings, int amount) {
      return giveSelected(client, seasonings, amount, Product.SNACK);
   }

   public static PokeSnackGiver.GiveResult giveSelected(MinecraftClient client, Seasoning[] seasonings, int amount, Product product) {
      if (client == null || client.player == null || client.world == null || client.interactionManager == null) {
         return PokeSnackGiver.GiveResult.failure("Join a world first.");
      }

      if (amount >= 1 && amount <= 64) {
         try {
            PokeSnackGiver.BuiltSnack selected = buildSelected(seasonings, product);
            if (client.interactionManager.hasCreativeInventory()) {
               return giveThroughCreativeInventory(client, selected, amount, product);
            }

            if (!canUseGiveCommand(client)) {
               return PokeSnackGiver.GiveResult.failure("Giving needs creative mode or /give access.");
            }

            int remaining = amount;

            while (remaining > 0) {
               int batch = Math.min(16, remaining);
               client.player.networkHandler.sendChatCommand(buildGiveCommand(selected, batch));
               remaining -= batch;
            }

            return PokeSnackGiver.GiveResult.success("Requested " + product.countText(amount) + " via /give: " + selected.description());
         } catch (ClassNotFoundException error) {
            return PokeSnackGiver.GiveResult.failure("Cobblemon's PokéSnack component classes were not found. Is Cobblemon 1.7.x loaded?");
         } catch (Exception error) {
            String reason = error.getMessage();
            if (reason == null || reason.isBlank()) {
               reason = error.getClass().getSimpleName();
            }

            return PokeSnackGiver.GiveResult.failure("Could not build " + product.singular + ": " + reason);
         }
      } else {
         return PokeSnackGiver.GiveResult.failure("PokéSnack amount must be between 1 and 64.");
      }
   }

   public static PokeSnackGiver.GiveResult copySelectedItemArgument(MinecraftClient client, Seasoning[] seasonings) {
      return copySelectedItemArgument(client, seasonings, Product.SNACK);
   }

   public static PokeSnackGiver.GiveResult copySelectedItemArgument(MinecraftClient client, Seasoning[] seasonings, Product product) {
      if (client == null) {
         return PokeSnackGiver.GiveResult.failure("Minecraft client is not available.");
      }

      try {
         PokeSnackGiver.BuiltSnack selected = buildSelected(seasonings, product);
         String chatSafeItemArgument = buildChatSafeItemArgument(selected);
         String command = "/give @s " + chatSafeItemArgument + " 1";
         if (command.length() > 256) {
            return PokeSnackGiver.GiveResult.failure("This " + product.singular + "'s effects are too long for Minecraft chat. Use Give instead.");
         }

         GLFW.glfwSetClipboardString(client.getWindow().getHandle(), command);
         return PokeSnackGiver.GiveResult.success("Copied /give command (effects kept, colors dropped).");
      } catch (ClassNotFoundException error) {
         return PokeSnackGiver.GiveResult.failure("Cobblemon's PokéSnack component classes were not found. Is Cobblemon 1.7.x loaded?");
      } catch (Exception error) {
         String reason = error.getMessage();
         if (reason == null || reason.isBlank()) {
            reason = error.getClass().getSimpleName();
         }

         return PokeSnackGiver.GiveResult.failure("Could not copy " + product.singular + " item: " + reason);
      }
   }

   /** The item Give would hand out, for the preview slot; empty when it can't be built. */
   public static ItemStack previewStack(Seasoning[] seasonings, Product product) {
      try {
         return buildSelected(seasonings, product).stack();
      } catch (Exception error) {
         return ItemStack.EMPTY;
      }
   }

   private static PokeSnackGiver.BuiltSnack buildRaw(Seasoning[] seasonings) {
      Seasoning raw = seasonings == null ? null : Arrays.stream(seasonings).filter(item -> item != null && item != Seasoning.NONE).findFirst().orElse(null);
      Identifier id = raw == null ? null : Identifier.tryParse(raw.itemId());
      Item item = id == null ? null : Registries.ITEM.get(id);
      if (item == null || item == Items.AIR) {
         throw new IllegalStateException("No bait item selected");
      }

      return new PokeSnackGiver.BuiltSnack(id.toString(), new ItemStack(item, 1), List.of(), List.of(), List.of(), shortName(raw));
   }

   private static PokeSnackGiver.BuiltSnack buildSelected(Seasoning[] seasonings, Product product) throws Exception {
      if (product == Product.RAW) {
         return buildRaw(seasonings);
      }

      Item item = Registries.ITEM.get(Identifier.of(product.itemId));
      if (item != null && item != Items.AIR) {
         ItemStack stack = new ItemStack(item, 1);
         ArrayList ingredientIds = new ArrayList();
         ArrayList baitEffectIds = new ArrayList();
         ArrayList colours = new ArrayList();
         ArrayList colourNames = new ArrayList();
         ArrayList names = new ArrayList();
         if (seasonings != null) {
            for (Seasoning seasoning : seasonings) {
               if (seasoning != null && seasoning != Seasoning.NONE) {
                  Identifier id = Identifier.tryParse(seasoning.itemId());
                  if (id == null) {
                     throw new IllegalStateException("Invalid ingredient id for " + seasoning.displayName);
                  }

                  Item ingredient = Registries.ITEM.get(id);
                  if (ingredient == null || ingredient == Items.AIR) {
                     throw new IllegalStateException("Ingredient is not registered: " + id);
                  }

                  ItemStack ingredientStack = new ItemStack(ingredient);
                  ingredientIds.add(id);
                  names.add(shortName(seasoning));
                  baitEffectIds.addAll(getBaitIdentifiers(ingredientStack));
                  Object colour = getSeasoningColour(ingredientStack);
                  if (colour != null) {
                     colours.add(colour);
                     colourNames.add(colour.toString().toLowerCase(Locale.ROOT));
                  }
               }
            }
         }

         boolean processed = applyCobblemonRecipeProcessors(stack, ingredientIds, product.processors);
         if (!processed) {
            if (!baitEffectIds.isEmpty()) {
               Object component = newListComponent("com.cobblemon.mod.common.item.components.BaitEffectsComponent", baitEffectIds);
               setRawComponent(stack, BAIT_EFFECTS_COMPONENT_ID, component);
            }

            if (product.ingredientComponent && !ingredientIds.isEmpty()) {
               Object component = newListComponent("com.cobblemon.mod.common.item.components.IngredientComponent", ingredientIds);
               setRawComponent(stack, INGREDIENT_COMPONENT_ID, component);
            }

            if (!colours.isEmpty()) {
               Object component = newListComponent("com.cobblemon.mod.common.item.components.FoodColourComponent", colours);
               setRawComponent(stack, FOOD_COLOUR_COMPONENT_ID, component);
            }
         }

         SessionDiagnostics.event(
            "snack-component-order",
            "source=" + (processed ? "cobblemon-processors" : "compatibility-fallback") + " ingredients=" + ingredientIds + " colours=" + colourNames
         );
         String description = names.isEmpty() ? "Plain " + product.singular + " (no modifiers)" : String.join(" + ", names);
         return new PokeSnackGiver.BuiltSnack(
            product.itemId,
            stack,
            product.ingredientComponent ? List.copyOf(ingredientIds) : List.of(),
            List.copyOf(baitEffectIds),
            List.copyOf(colourNames),
            description
         );
      } else {
         throw new IllegalStateException(product.itemId + " is not registered");
      }
   }

   private static boolean applyCobblemonRecipeProcessors(ItemStack snack, List<Identifier> ids, List<String> processors) {
      ArrayList<ItemStack> stacks = new ArrayList<>(ids.size());

      for (Identifier id : ids) {
         Item item = Registries.ITEM.get(id);
         if (item == null || item == Items.AIR) {
            return false;
         }

         stacks.add(new ItemStack(item));
      }

      try {
         for (String className : processors) {
            Class<?> type = Class.forName(className);
            Object processor = type.getField("INSTANCE").get(null);
            Method method = Arrays.stream(type.getMethods())
               .filter(item -> item.getName().equals("apply"))
               .filter(item -> item.getParameterCount() == 2)
               .findFirst()
               .orElseThrow(() -> new NoSuchMethodException(className + ".apply"));
            method.invoke(processor, snack, stacks);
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

   private static Object getSeasoningColour(ItemStack stack) {
      try {
         Class seasoningsClass = Class.forName("com.cobblemon.mod.common.api.cooking.Seasonings");
         Object registry = seasoningsClass.getField("INSTANCE").get(null);
         Method lookup = Arrays.stream(seasoningsClass.getMethods())
            .filter(item -> item.getName().equals("getFromItemStack"))
            .filter(item -> item.getParameterCount() == 1)
            .findFirst()
            .orElse(null);
         if (lookup == null) {
            return null;
         }

         Object seasoning = lookup.invoke(registry, stack);
         if (seasoning == null) {
            return null;
         }

         Method getColour = Arrays.stream(seasoning.getClass().getMethods())
            .filter(item -> item.getName().equals("getColour"))
            .filter(item -> item.getParameterCount() == 0)
            .findFirst()
            .orElse(null);
         return getColour == null ? null : getColour.invoke(seasoning);
      } catch (ReflectiveOperationException | RuntimeException error) {
         return null;
      }
   }

   private static List<Identifier> getBaitIdentifiers(ItemStack stack) throws Exception {
      Class baitEffectsClass = Class.forName("com.cobblemon.mod.common.api.fishing.SpawnBaitEffects");
      Method method = Arrays.stream(baitEffectsClass.getMethods())
         .filter(item -> item.getName().equals("getBaitIdentifiersFromItem"))
         .filter(item -> Modifier.isStatic(item.getModifiers()))
         .filter(item -> item.getParameterCount() == 1)
         .findFirst()
         .orElseThrow(() -> new NoSuchMethodException("SpawnBaitEffects.getBaitIdentifiersFromItem"));
      if (!(method.invoke(null, stack.getRegistryEntry()) instanceof List raw)) {
         return List.of();
      } else {
         ArrayList ids = new ArrayList();

         for (Object element : raw) {
            if (element instanceof Identifier parsed) {
               ids.add(parsed);
            } else {
               Identifier fromText;
               if (element != null && (fromText = Identifier.tryParse(element.toString())) != null) {
                  ids.add(fromText);
               }
            }
         }

         Identifier fallback;
         if (ids.isEmpty() && (fallback = getSeasoningFallbackIdentifier(stack)) != null) {
            ids.add(fallback);
         }

         return ids;
      }
   }

   private static Identifier getSeasoningFallbackIdentifier(ItemStack stack) {
      try {
         Class seasoningsClass = Class.forName("com.cobblemon.mod.common.api.cooking.Seasonings");
         Object registry = seasoningsClass.getField("INSTANCE").get(null);
         Method lookup = Arrays.stream(seasoningsClass.getMethods())
            .filter(item -> item.getName().equals("getFromItemStack"))
            .filter(item -> item.getParameterCount() == 1)
            .findFirst()
            .orElse(null);
         if (lookup == null) {
            return null;
         }

         Object seasoning = lookup.invoke(registry, stack);
         if (seasoning == null) {
            return null;
         }

         Method getBaitEffects = Arrays.stream(seasoning.getClass().getMethods())
            .filter(item -> item.getName().equals("getBaitEffects"))
            .filter(item -> item.getParameterCount() == 0)
            .findFirst()
            .orElse(null);
         if (getBaitEffects == null) {
            return null;
         }

         Object baitEffects = getBaitEffects.invoke(seasoning);
         List effects;
         if (baitEffects instanceof List && !(effects = (List)baitEffects).isEmpty()) {
            Method getIngredient = Arrays.stream(seasoning.getClass().getMethods())
               .filter(item -> item.getName().equals("getIngredient"))
               .filter(item -> item.getParameterCount() == 0)
               .findFirst()
               .orElse(null);
            if (getIngredient == null) {
               return null;
            }

            Object ingredient = getIngredient.invoke(seasoning);
            if (ingredient == null) {
               return null;
            }

            Method getIdentifier = Arrays.stream(ingredient.getClass().getMethods())
               .filter(item -> item.getName().equals("getIdentifier"))
               .filter(item -> item.getParameterCount() == 0)
               .findFirst()
               .orElse(null);
            if (getIdentifier == null) {
               return null;
            }

            Object ingredientId = getIdentifier.invoke(ingredient);
            if (ingredientId == null) {
               return null;
            }

            Identifier id = Identifier.tryParse(ingredientId.toString());
            return id == null ? null : Identifier.of("seasonings", id.getPath());
         } else {
            return null;
         }
      } catch (ReflectiveOperationException | RuntimeException error) {
         return null;
      }
   }

   private static Object newListComponent(String className, List<?> values) throws Exception {
      Class componentClass = Class.forName(className);
      Constructor constructor = componentClass.getConstructor(List.class);
      return constructor.newInstance(new ArrayList(values));
   }

   private static void setRawComponent(ItemStack stack, Identifier id, Object component) {
      ComponentType componentType = Registries.DATA_COMPONENT_TYPE.get(id);
      if (componentType == null) {
         throw new IllegalStateException("Missing data component: " + id);
      }

      stack.set(componentType, component);
   }

   private static PokeSnackGiver.GiveResult giveThroughCreativeInventory(MinecraftClient client, PokeSnackGiver.BuiltSnack builtSnack, int amount, Product product) {
      int maxStack = Math.max(1, builtSnack.stack().getMaxCount());
      List<Integer> partialSlots = new ArrayList<>();
      List<Integer> emptySlots = new ArrayList<>();
      int capacity = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack slotStack = client.player.getInventory().getStack(i);
         if (slotStack.isEmpty()) {
            emptySlots.add(i);
            capacity += maxStack;
         } else if (ItemStack.areItemsAndComponentsEqual(slotStack, builtSnack.stack()) && slotStack.getCount() < maxStack) {
            partialSlots.add(i);
            capacity += maxStack - slotStack.getCount();
         }
      }

      if (capacity < amount) {
         return PokeSnackGiver.GiveResult.failure("Not enough inventory space for " + product.countText(amount) + " (stacks hold at most " + maxStack + ").");
      }

      int remaining = amount;

      for (Integer slotIndex : partialSlots) {
         int slot = slotIndex;
         ItemStack slotStack = client.player.getInventory().getStack(slot).copy();
         int added = Math.min(maxStack - slotStack.getCount(), remaining);
         if (added > 0) {
            slotStack.setCount(slotStack.getCount() + added);
            int handlerSlot = slot < 9 ? 36 + slot : slot;
            client.player.getInventory().setStack(slot, slotStack.copy());
            client.interactionManager.clickCreativeStack(slotStack, handlerSlot);
            if ((remaining -= added) <= 0) {
               break;
            }
         }
      }

      for (Integer slotIndex : emptySlots) {
         int slot = slotIndex;
         if (remaining <= 0) {
            break;
         }

         int added = Math.min(maxStack, remaining);
         int handlerSlot = slot < 9 ? 36 + slot : slot;
         ItemStack slotStack = builtSnack.stack().copy();
         slotStack.setCount(added);
         client.player.getInventory().setStack(slot, slotStack.copy());
         client.interactionManager.clickCreativeStack(slotStack, handlerSlot);
         remaining -= added;
      }

      return PokeSnackGiver.GiveResult.success("Gave " + product.countText(amount) + ": " + builtSnack.description());
   }

   private static String buildItemArgument(PokeSnackGiver.BuiltSnack builtSnack) {
      StringBuilder builder = new StringBuilder(builtSnack.itemId());
      ArrayList components = new ArrayList();
      if (!builtSnack.baitEffectIds().isEmpty()) {
         components.add("cobblemon:bait_effects=" + identifierListForCommand(builtSnack.baitEffectIds()));
      }

      if (!builtSnack.ingredientIds().isEmpty()) {
         components.add("cobblemon:ingredient=" + identifierListForCommand(builtSnack.ingredientIds()));
      }

      if (!builtSnack.foodColourNames().isEmpty()) {
         components.add("cobblemon:food_colour=" + stringListForCommand(builtSnack.foodColourNames()));
      }

      if (!components.isEmpty()) {
         builder.append('[').append(String.join(",", components)).append(']');
      }

      return builder.toString();
   }

   private static String buildChatSafeItemArgument(PokeSnackGiver.BuiltSnack builtSnack) {
      StringBuilder builder = new StringBuilder(builtSnack.itemId());
      if (!builtSnack.baitEffectIds().isEmpty()) {
         builder.append("[cobblemon:bait_effects=").append(identifierListForCommand(builtSnack.baitEffectIds())).append(']');
      }

      return builder.toString();
   }

   private static String buildGiveCommand(PokeSnackGiver.BuiltSnack builtSnack, int count) {
      return "give @s " + buildItemArgument(builtSnack) + " " + count;
   }

   private static String identifierListForCommand(List<Identifier> ids) {
      ArrayList quoted = new ArrayList();

      for (Identifier id : ids) {
         quoted.add("\"" + id.toString().replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
      }

      return "[" + String.join(",", quoted) + "]";
   }

   private static String stringListForCommand(List<String> values) {
      ArrayList quoted = new ArrayList();

      for (String value : values) {
         quoted.add("\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
      }

      return "[" + String.join(",", quoted) + "]";
   }

   private static String shortName(Seasoning seasoning) {
      String displayName = seasoning.displayName;
      int index = displayName.indexOf(" (");
      return index > 0 ? displayName.substring(0, index) : displayName;
   }

   private record BuiltSnack(String itemId, ItemStack stack, List<Identifier> ingredientIds, List<Identifier> baitEffectIds, List<String> foodColourNames, String description) {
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
