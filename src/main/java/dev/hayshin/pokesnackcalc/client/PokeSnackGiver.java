package dev.hayshin.pokesnackcalc.client;

import com.cobblemon.mod.common.CobblemonItemComponents;
import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.item.crafting.BaitSeasoningProcessor;
import com.cobblemon.mod.common.item.crafting.FoodColourSeasoningProcessor;
import com.cobblemon.mod.common.item.crafting.IngredientSeasoningProcessor;
import com.cobblemon.mod.common.item.crafting.SeasoningProcessor;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.ComponentType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public final class PokeSnackGiver {
   private PokeSnackGiver() {
   }

   /**
    * What to hand out. Cooked items run the campfire-pot recipe's seasoning processors in the recipe's order
    * (campfire_pot/poke_snack.json, campfire_pot/poke_bait.json); a raw item is the first ingredient as is.
    */
   public enum Product {
      SNACK(CobblemonItems.POKE_SNACK, "PokéSnack", "PokéSnacks", List.of(
         FoodColourSeasoningProcessor.INSTANCE,
         IngredientSeasoningProcessor.INSTANCE,
         BaitSeasoningProcessor.INSTANCE
      )),
      BAIT(CobblemonItems.POKE_BAIT, "Poké Bait", "Poké Bait", List.of(
         BaitSeasoningProcessor.INSTANCE,
         FoodColourSeasoningProcessor.INSTANCE
      )),
      RAW(null, "bait item", "bait items", List.of());

      final Item item;
      final String singular;
      final String plural;
      final List<SeasoningProcessor> processors;

      Product(Item item, String singular, String plural, List<SeasoningProcessor> processors) {
         this.item = item;
         this.singular = singular;
         this.plural = plural;
         this.processors = processors;
      }

      String countText(int amount) {
         return amount + " " + (amount == 1 ? this.singular : this.plural);
      }
   }

   public static boolean canGive(MinecraftClient client) {
      if (client == null || client.player == null || client.world == null || client.interactionManager == null) {
         return false;
      }

      return client.interactionManager.hasCreativeInventory() || canUseGiveCommand(client);
   }

   private static boolean canUseGiveCommand(MinecraftClient client) {
      if (client == null || client.player == null || client.player.networkHandler == null) {
         return false;
      }

      try {
         return client.player.networkHandler.getCommandDispatcher().getRoot().getChild("give") != null;
      } catch (RuntimeException error) {
         return false;
      }
   }

   public static PokeSnackGiver.GiveResult giveSelected(MinecraftClient client, Seasoning[] seasonings, int amount, Product product) {
      if (client == null || client.player == null || client.world == null || client.interactionManager == null) {
         return PokeSnackGiver.GiveResult.failure("Join a world first.");
      }

      if (amount < 1 || amount > 64) {
         return PokeSnackGiver.GiveResult.failure("PokéSnack amount must be between 1 and 64.");
      }

      boolean creative = client.interactionManager.hasCreativeInventory();
      PokeSnackGiver.BuiltSnack selected;
      String itemArgument;
      try {
         selected = buildSelected(seasonings, product);
         itemArgument = creative ? null : itemArgument(client, selected.stack(), type -> true);
      } catch (RuntimeException error) {
         return failure("Could not build " + product.singular, error);
      }

      if (creative) {
         return giveThroughCreativeInventory(client, selected, amount, product);
      }

      if (!canUseGiveCommand(client)) {
         return PokeSnackGiver.GiveResult.failure("Giving needs creative mode or /give access.");
      }

      for (int remaining = amount; remaining > 0; remaining -= 16) {
         client.player.networkHandler.sendChatCommand("give @s " + itemArgument + " " + Math.min(16, remaining));
      }

      return PokeSnackGiver.GiveResult.success("Requested " + product.countText(amount) + " via /give: " + selected.description());
   }

   public static PokeSnackGiver.GiveResult copySelectedItemArgument(MinecraftClient client, Seasoning[] seasonings, Product product) {
      if (client == null) {
         return PokeSnackGiver.GiveResult.failure("Minecraft client is not available.");
      }

      try {
         ItemStack stack = buildSelected(seasonings, product).stack();
         String command = "/give @s " + itemArgument(client, stack, type -> type == CobblemonItemComponents.BAIT_EFFECTS) + " 1";
         if (command.length() > 256) {
            return PokeSnackGiver.GiveResult.failure("This " + product.singular + "'s effects are too long for Minecraft chat. Use Give instead.");
         }

         GLFW.glfwSetClipboardString(client.getWindow().getHandle(), command);
         return PokeSnackGiver.GiveResult.success("Copied /give command (effects kept, colors dropped).");
      } catch (RuntimeException error) {
         return failure("Could not copy " + product.singular + " item", error);
      }
   }

   /** The item Give would hand out, for the preview slot; empty when it can't be built. */
   public static ItemStack previewStack(Seasoning[] seasonings, Product product) {
      try {
         return buildSelected(seasonings, product).stack();
      } catch (RuntimeException error) {
         return ItemStack.EMPTY;
      }
   }

   /** Cooks the item the way Cobblemon's campfire pot does; a raw item is the first ingredient as is. */
   private static PokeSnackGiver.BuiltSnack buildSelected(Seasoning[] seasonings, Product product) {
      List<ItemStack> ingredients = new ArrayList<>();
      List<String> names = new ArrayList<>();
      if (seasonings != null) {
         for (Seasoning seasoning : seasonings) {
            if (seasoning != null && seasoning != Seasoning.NONE) {
               ingredients.add(new ItemStack(ingredientItem(seasoning)));
               names.add(shortName(seasoning));
            }
         }
      }

      if (product == Product.RAW) {
         if (ingredients.isEmpty()) {
            throw new IllegalStateException("No bait item selected");
         }

         return new PokeSnackGiver.BuiltSnack(ingredients.get(0), names.get(0));
      }

      ItemStack stack = new ItemStack(product.item);
      try {
         for (SeasoningProcessor processor : product.processors) {
            processor.apply(stack, ingredients);
         }
      } catch (RuntimeException error) {
         SessionDiagnostics.error("snack-component-processor", error);
         throw error;
      }

      String description = names.isEmpty() ? "Plain " + product.singular + " (no modifiers)" : String.join(" + ", names);
      return new PokeSnackGiver.BuiltSnack(stack, description);
   }

   private static Item ingredientItem(Seasoning seasoning) {
      Identifier id = Identifier.tryParse(seasoning.itemId());
      if (id == null) {
         throw new IllegalStateException("Invalid ingredient id for " + seasoning.displayName);
      }

      Item item = Registries.ITEM.get(id);
      if (item == Items.AIR) {
         throw new IllegalStateException("Ingredient is not registered: " + id);
      }

      return item;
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

   /** The /give item argument for this stack: its id plus the component changes that pass the filter, in SNBT. */
   private static String itemArgument(MinecraftClient client, ItemStack stack, Predicate<ComponentType<?>> keep) {
      DynamicOps<NbtElement> ops = client.world == null ? NbtOps.INSTANCE : client.world.getRegistryManager().getOps(NbtOps.INSTANCE);
      List<String> components = new ArrayList<>();
      for (Map.Entry<ComponentType<?>, Optional<?>> change : stack.getComponentChanges().entrySet()) {
         ComponentType<?> type = change.getKey();
         if (!keep.test(type)) {
            continue;
         }

         Identifier id = Registries.DATA_COMPONENT_TYPE.getId(type);
         if (id == null) {
            throw new IllegalStateException("Unregistered item component: " + type);
         }

         if (change.getValue().isEmpty()) {
            components.add("!" + id);
         } else {
            components.add(id + "=" + encode(type, change.getValue().get(), ops).asString());
         }
      }

      String itemId = Registries.ITEM.getId(stack.getItem()).toString();
      return components.isEmpty() ? itemId : itemId + "[" + String.join(",", components) + "]";
   }

   @SuppressWarnings("unchecked")
   private static <T> NbtElement encode(ComponentType<T> type, Object value, DynamicOps<NbtElement> ops) {
      Codec<T> codec = type.getCodecOrThrow();
      return codec.encodeStart(ops, (T) value).getOrThrow(IllegalStateException::new);
   }

   private static PokeSnackGiver.GiveResult failure(String prefix, RuntimeException error) {
      String reason = error.getMessage();
      if (reason == null || reason.isBlank()) {
         reason = error.getClass().getSimpleName();
      }

      return PokeSnackGiver.GiveResult.failure(prefix + ": " + reason);
   }

   private static String shortName(Seasoning seasoning) {
      String displayName = seasoning.displayName;
      int index = displayName.indexOf(" (");
      return index > 0 ? displayName.substring(0, index) : displayName;
   }

   private record BuiltSnack(ItemStack stack, String description) {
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
