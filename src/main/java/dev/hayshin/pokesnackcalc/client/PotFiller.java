package dev.hayshin.pokesnackcalc.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Identifier;

/**
 * Moves a Poké Snack or Poké Bait recipe and its seasonings from the player's inventory into the Campfire Pot with
 * ordinary slot clicks, so it works on any server without server-side support.
 *
 * <p>The seasoning slots only accept items once the server sees a valid recipe in the grid, and the client never
 * learns that on its own. The server handles clicks in order, though, so the grid clicks go first and the seasoning
 * clicks right after. The client may briefly predict the seasonings as refused; the server's answer corrects it.
 * Moves are planned on a copy of the inventory for the same reason: live client state can't be trusted mid-fill.
 */
final class PotFiller {
   private static final Identifier SNACK_RECIPE = Identifier.of("cobblemon", "campfire_pot/poke_snack");
   private static final Identifier BAIT_RECIPE = Identifier.of("cobblemon", "campfire_pot/poke_bait");
   /** Used when a data pack removed or renamed Cobblemon's recipe: MMM / HVH / GGG and the bait's three items. */
   private static final List<String> SNACK_FALLBACK = List.of(
      "minecraft:milk_bucket", "minecraft:milk_bucket", "minecraft:milk_bucket",
      "minecraft:honey_bottle", "cobblemon:vivichoke", "minecraft:honey_bottle",
      "cobblemon:hearty_grains", "cobblemon:hearty_grains", "cobblemon:hearty_grains"
   );
   private static final List<String> BAIT_FALLBACK = List.of("minecraft:honey_bottle", "minecraft:brown_mushroom", "minecraft:wheat");
   /** One shared type, so repeated clicks replace the toast instead of stacking new ones. */
   private static final SystemToast.Type BLOCKED_TOAST = new SystemToast.Type();

   private PotFiller() {
   }

   /** The base recipe's ingredients in grid order (row-major for the snack, first slots for the shapeless bait). */
   static List<Ingredient> baseIngredients(MinecraftClient client, boolean bait) {
      if (client.world != null) {
         RecipeEntry<?> entry = client.world.getRecipeManager().get(bait ? BAIT_RECIPE : SNACK_RECIPE).orElse(null);
         if (entry != null && !entry.value().getIngredients().isEmpty()) {
            return List.copyOf(entry.value().getIngredients());
         }
      }

      List<Ingredient> fallback = new ArrayList<>();
      for (String id : bait ? BAIT_FALLBACK : SNACK_FALLBACK) {
         fallback.add(Ingredient.ofItems(Registries.ITEM.get(Identifier.of(id))));
      }

      return fallback;
   }

   static List<Slot> gridSlots(ScreenHandler handler) {
      return handler.slots.stream()
         .filter(slot -> slot.getClass() == Slot.class && !(slot.inventory instanceof PlayerInventory))
         .sorted(Comparator.comparingInt((Slot slot) -> slot.y).thenComparingInt(slot -> slot.x))
         .toList();
   }

   static List<Slot> seasoningSlots(ScreenHandler handler) {
      return handler.slots.stream()
         .filter(slot -> slot.getClass().getSimpleName().contains("Seasoning"))
         .sorted(Comparator.comparingInt(slot -> slot.x))
         .toList();
   }

   /** How many of each item the player has, counting what already sits in the pot. */
   static Map<Item, Integer> ownedCounts(ScreenHandler handler) {
      Map<Item, Integer> counts = new HashMap<>();
      for (Slot slot : handler.slots) {
         if (slot.hasStack() && !slot.getClass().getSimpleName().contains("Result")) {
            counts.merge(slot.getStack().getItem(), slot.getStack().getCount(), Integer::sum);
         }
      }

      return counts;
   }

   /**
    * Fills one batch, or as many as fit with {@code all}. Slots holding something that doesn't belong are emptied
    * into the inventory first, like the recipe book does when you pick another recipe.
    *
    * @param seasoningIds item ids for the seasoning slots, left to right
    * @return batches placed; 0 when something is missing, the cursor holds an item, or a wrong item can't be moved out
    */
   static int fill(MinecraftClient client, HandledScreen<?> screen, boolean bait, List<String> seasoningIds, boolean all) {
      if (client.player == null || client.interactionManager == null) {
         return 0;
      }

      ScreenHandler handler = screen.getScreenHandler();
      if (!handler.getCursorStack().isEmpty()) {
         return 0;
      }

      List<Requirement> requirements = new ArrayList<>();
      List<Slot> grid = gridSlots(handler);
      List<Ingredient> ingredients = baseIngredients(client, bait);
      for (int i = 0; i < grid.size(); i++) {
         Ingredient ingredient = i < ingredients.size() ? ingredients.get(i) : Ingredient.EMPTY;
         requirements.add(new Requirement(grid.get(i), ingredient.isEmpty() ? null : ingredient));
      }

      List<Slot> seasonings = seasoningSlots(handler);
      for (int i = 0; i < seasonings.size(); i++) {
         Item item = i < seasoningIds.size() ? item(seasoningIds.get(i)) : null;
         requirements.add(new Requirement(seasonings.get(i), item == null ? null : stack -> stack.isOf(item)));
      }

      // Empty slots that hold the wrong thing. Quick-moving out is predicted on the client, so the plan below sees it.
      for (Requirement requirement : requirements) {
         ItemStack current = requirement.slot.getStack();
         if (!current.isEmpty() && (requirement.accepts == null || !requirement.accepts.test(current))) {
            click(client, handler, requirement.slot.id, 0, SlotActionType.QUICK_MOVE);
         }
      }

      // With a full inventory the quick-move does nothing. Filling on top of a wrong stack would swap stacks around
      // and could leave one on the cursor, so stop instead.
      for (Requirement requirement : requirements) {
         ItemStack current = requirement.slot.getStack();
         if (!current.isEmpty() && (requirement.accepts == null || !requirement.accepts.test(current))) {
            SystemToast.show(
               client.getToastManager(),
               BLOCKED_TOAST,
               Text.literal("Can't fill the pot"),
               Text.literal("No room in your inventory for the items already in it.")
            );
            return 0;
         }
      }

      List<Slot> inventory = handler.slots.stream().filter(slot -> slot.inventory instanceof PlayerInventory).toList();
      Map<Integer, Integer> available = new HashMap<>();
      for (Slot slot : inventory) {
         available.put(slot.id, slot.getStack().getCount());
      }

      Map<Integer, Integer> planned = new HashMap<>();
      Map<Move, Integer> moves = new LinkedHashMap<>();
      int batches = 0;
      int maxBatches = all ? 64 : 1;
      batchLoop:
      while (batches < maxBatches) {
         Map<Move, Integer> batch = new LinkedHashMap<>();
         Map<Integer, Integer> taken = new HashMap<>();
         for (Requirement requirement : requirements) {
            if (requirement.accepts == null) {
               continue;
            }

            Slot source = null;
            for (Slot slot : inventory) {
               int left = available.get(slot.id) - taken.getOrDefault(slot.id, 0);
               if (left > 0 && requirement.accepts.test(slot.getStack())) {
                  source = slot;
                  break;
               }
            }

            if (source == null) {
               break batchLoop;
            }

            ItemStack sample = source.getStack();
            int inTarget = requirement.slot.getStack().getCount() + planned.getOrDefault(requirement.slot.id, 0) + batch.entrySet()
               .stream()
               .filter(entry -> entry.getKey().target == requirement.slot.id)
               .mapToInt(Map.Entry::getValue)
               .sum();
            if (inTarget + 1 > Math.min(sample.getMaxCount(), requirement.slot.getMaxItemCount(sample))) {
               break batchLoop;
            }

            taken.merge(source.id, 1, Integer::sum);
            batch.merge(new Move(source.id, requirement.slot.id), 1, Integer::sum);
         }

         taken.forEach((slot, count) -> available.merge(slot, -count, Integer::sum));
         batch.forEach((move, count) -> {
            moves.merge(move, count, Integer::sum);
            planned.merge(move.target, count, Integer::sum);
         });
         batches++;
      }

      // Grid moves come first in requirement order, so the server knows the recipe before the seasonings arrive.
      for (Map.Entry<Move, Integer> entry : moves.entrySet()) {
         Move move = entry.getKey();
         click(client, handler, move.source, 0, SlotActionType.PICKUP);
         for (int i = 0; i < entry.getValue(); i++) {
            click(client, handler, move.target, 1, SlotActionType.PICKUP);
         }

         // Put the rest back where it came from.
         click(client, handler, move.source, 0, SlotActionType.PICKUP);
      }

      return batches;
   }

   private static void click(MinecraftClient client, ScreenHandler handler, int slot, int button, SlotActionType action) {
      client.interactionManager.clickSlot(handler.syncId, slot, button, action, client.player);
   }

   private static Item item(String id) {
      Identifier parsed = id == null ? null : Identifier.tryParse(id);
      return parsed == null ? null : Registries.ITEM.getOrEmpty(parsed).orElse(null);
   }

   private record Requirement(Slot slot, Predicate<ItemStack> accepts) {
   }

   private record Move(int source, int target) {
   }
}
