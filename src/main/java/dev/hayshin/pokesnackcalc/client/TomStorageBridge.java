package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.cache.DiskCacheStore;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import dev.hayshin.pokesnackcalc.calc.Seasoning;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Pulls PokéSnack ingredients from a Tom's Storage network into the player's inventory, when the calculator was
 * opened from a storage terminal.
 *
 * <p>Tom's Storage is optional and not on the compile classpath, so everything that touches its classes goes through
 * reflection, in the "Tom's Storage access" section at the bottom. The rest uses Minecraft directly.
 */
public final class TomStorageBridge {
   private static final int PACKETS_PER_TICK = 8;
   private static final int MAIN_INVENTORY_SIZE = 36;
   private static final String MILK_TAG = "c:drinks/milk";
   private static final List<String> MILK_FALLBACK_IDS = List.of("cobblemon:moomoo_milk", "minecraft:milk_bucket");
   private static final Pattern RESOURCE_ID = Pattern.compile("\"(#[a-z0-9_.-]+:[a-z0-9_./-]+|[a-z0-9_.-]+:[a-z0-9_./-]+)\"");
   private static final Set<String> TERMINAL_SCREEN_CLASSES = Set.of(
      "com.tom.storagemod.screen.AbstractStorageTerminalScreen",
      "com.tom.storagemod.screen.StorageTerminalScreen",
      "com.tom.storagemod.screen.CraftingTerminalScreen"
   );
   private static final String TERMINAL_MENU_CLASS = "com.tom.storagemod.menu.StorageTerminalMenu";
   private static final String SLOT_ACTION_CLASS = "com.tom.storagemod.util.TerminalSyncManager$SlotAction";
   private static final Queue<TransferOp> PENDING = new ConcurrentLinkedQueue<>();
   private static SnackCalculatorScreen transferOwner;
   private static int transferItems;
   private static int transferPackets;
   private static int sentPackets;
   private static String transferSummary = "";
   private static boolean transferHadMissing;
   private static final Map<String, Integer> transferExpectedInventory = new LinkedHashMap<>();
   private static int transferDeliveryWaitTicks;
   private static boolean pullFullRecipeAmount;

   private TomStorageBridge() {
   }

   /** Whether a pull fetches a whole recipe's worth of each ingredient rather than one of each. */
   static boolean pullFullRecipeAmount() {
      return pullFullRecipeAmount;
   }

   static void setPullFullRecipeAmount(boolean full) {
      pullFullRecipeAmount = full;
   }

   public static boolean isTomTerminalScreen(Object screen) {
      return screen != null && extendsAnyOf(screen.getClass(), TERMINAL_SCREEN_CLASSES);
   }

   /**
    * Whether the terminal's search box has focus. Tom's terminal focuses it directly (its auto-focus search mode)
    * without making it the screen's focused element, so {@code Screen.getFocused()} misses it.
    */
   public static boolean isSearchFieldFocused(Object screen) {
      try {
         return tomField(screen, "searchField") instanceof TextFieldWidget field && field.isFocused();
      } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
         return false;
      }
   }

   public static void tick(MinecraftClient client) {
      if (PENDING.isEmpty()) {
         return;
      }

      try {
         int sent = 0;

         while (sent < PACKETS_PER_TICK) {
            TransferOp transferOp = PENDING.peek();
            if (transferOp == null) {
               break;
            }

            if (transferOp instanceof PullPacket pullPacket) {
               sendPull(pullPacket);
            } else if (transferOp instanceof PlaceCursorOp placeCursorOp) {
               PlaceResult placed = placeCursorInMainInventory(client, placeCursorOp);
               if (placed == PlaceResult.WAITING) {
                  break;
               }

               if (placed != PlaceResult.DONE) {
                  throw new IllegalStateException("Could not place pulled ingredients into the main inventory");
               }
            } else {
               throw new IllegalStateException("Unknown Tom's transfer operation");
            }

            PENDING.poll();
            sent++;
            sentPackets++;
         }

         if (transferOwner != null && transferPackets > 0 && !PENDING.isEmpty()) {
            transferOwner.setStatusLine("Pulling ingredients… " + sentPackets + "/" + transferPackets);
         }

         if (PENDING.isEmpty() && transferOwner != null) {
            if (!expectedDeliveriesArrived(client)) {
               transferDeliveryWaitTicks++;
               if (transferDeliveryWaitTicks % 20 == 0) {
                  transferOwner.setStatusLine("Waiting for Tom's storage…");
               }

               return;
            }

            if (transferHadMissing) {
               transferOwner.setStatusLine("Pulled what was available. Missing items are in chat.");
               closeCalculatorToWorld(client);
            } else {
               transferOwner.setStatusLine(
                  transferSummary != null && !transferSummary.isBlank()
                     ? "Pulled from Tom's storage: " + transferSummary
                     : "Pulled " + transferItems + " ingredient item" + (transferItems == 1 ? "" : "s") + " from Tom's storage."
               );
            }

            resetTransferState();
         }
      } catch (Exception | LinkageError error) {
         PENDING.clear();
         SessionDiagnostics.error("tom-storage-transfer", error);
         if (transferOwner != null) {
            transferOwner.setStatusLine("Tom's storage transfer stopped: " + shortError(error));
         }

         resetTransferState();
      }
   }

   public static void beginPull(SnackCalculatorScreen screen) {
      if (!PENDING.isEmpty() || transferOwner != null) {
         screen.setStatusLine("Already pulling ingredients.");
         return;
      }

      try {
         ScreenHandler terminalMenu = terminalMenu(screen.parentScreen());
         if (terminalMenu == null) {
            screen.setStatusLine("Open PokeSnack Calculator from a Tom's Storage Terminal to pull ingredients.");
            return;
         }

         if (!itemsLoaded(terminalMenu)) {
            screen.setStatusLine("Tom's storage is still syncing. Try again in a moment.");
            return;
         }

         MinecraftClient client = MinecraftClient.getInstance();
         if (client.player == null || client.interactionManager == null) {
            screen.setStatusLine("Join a world first.");
            return;
         }

         if (!terminalMenu.getCursorStack().isEmpty()) {
            screen.setStatusLine("Put down the item on your cursor before pulling ingredients.");
            return;
         }

         Object sync = terminalSync(terminalMenu);
         List<StorageSource> storageSources = readStorageSources(sync);
         List<ItemStack> inventory = mainInventory(client);
         int snackCount = Math.max(1, screen.giveAmount());
         boolean fullRecipe = pullFullRecipeAmount;
         Map<String, Requirement> requirementByKey = new LinkedHashMap<>();
         addExact(requirementByKey, "minecraft:honey_bottle", "Honey Bottle", 2 * snackCount);
         addExact(requirementByKey, "cobblemon:vivichoke", "Vivichoke", snackCount);
         addExact(requirementByKey, "cobblemon:hearty_grains", "Hearty Grains", 3 * snackCount);

         for (Seasoning seasoning : screen.selectedSeasonings()) {
            if (seasoning != null && seasoning != Seasoning.NONE) {
               String itemId = seasoning.itemId();
               if (itemId != null && !itemId.isBlank()) {
                  addExact(requirementByKey, itemId, friendlyItemLabel(itemId), snackCount);
               }
            }
         }

         int milkNeeded = 3 * snackCount;
         List<String> milkIds = discoverItemTagValues(MILK_TAG, MILK_FALLBACK_IDS);
         List<Allocation> allocations = new ArrayList<>();
         List<MissingItem> missingItems = new ArrayList<>();
         int milkOwned = fullRecipe ? 0 : countInventoryAnyIds(inventory, milkIds);
         int milkToPull = fullRecipe ? milkNeeded : Math.max(0, milkNeeded - milkOwned);
         if (milkToPull > 0) {
            int milkMissing = allocateAlternativeIds("Milk", milkIds, milkToPull, storageSources, allocations);
            if (milkMissing > 0) {
               String milkLabel = milkIds.stream()
                  .map(TomStorageBridge::friendlyItemLabel)
                  .distinct()
                  .reduce((left, right) -> left + " or " + right)
                  .orElse("Milk");
               missingItems.add(new MissingItem(milkMissing, "Milk", milkLabel));
            }
         }

         for (Requirement requirement : requirementByKey.values()) {
            int owned = fullRecipe ? 0 : countInventoryId(inventory, requirement.itemId);
            int toPull = fullRecipe ? requirement.count : Math.max(0, requirement.count - owned);
            if (toPull > 0) {
               int missing = allocateExact(requirement, toPull, storageSources, allocations);
               if (missing > 0) {
                  missingItems.add(new MissingItem(missing, requirement.label, null));
               }
            }
         }

         if (!missingItems.isEmpty()) {
            sendMissingChat(client, snackCount, missingItems, fullRecipe);
         }

         int total = allocations.stream().mapToInt(allocation -> allocation.count).sum();
         if (total == 0) {
            if (missingItems.isEmpty()) {
               screen.setStatusLine(
                  fullRecipe
                     ? "Nothing to pull from Tom's storage."
                     : "You already have all ingredients for " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + " in your inventory."
               );
            } else {
               screen.setStatusLine("Nothing to pull. Missing items are in chat.");
               closeCalculatorToWorld(client);
            }

            return;
         }

         if (!inventoryCanFit(inventory, allocations)) {
            screen.setStatusLine("Not enough inventory space. Nothing was pulled.");
            sendInventoryFullChat(client);
            return;
         }

         List<TransferOp> packets = buildPackets(sync, terminalMenu, allocations);
         if (packets.isEmpty()) {
            screen.setStatusLine("Nothing to pull.");
            return;
         }

         transferExpectedInventory.clear();
         Map<String, Integer> pulledById = new LinkedHashMap<>();

         for (Allocation allocation : allocations) {
            pulledById.merge(allocation.source.itemId, allocation.count, Integer::sum);
         }

         for (Entry<String, Integer> entry : pulledById.entrySet()) {
            int owned = countInventoryId(inventory, entry.getKey());
            transferExpectedInventory.put(entry.getKey(), owned + entry.getValue());
         }

         PENDING.addAll(packets);
         transferOwner = screen;
         transferItems = total;
         transferPackets = packets.size();
         sentPackets = 0;
         transferDeliveryWaitTicks = 0;
         transferSummary = summarizeAllocations(allocations);
         transferHadMissing = !missingItems.isEmpty();
         screen.setStatusLine(
            transferHadMissing
               ? (fullRecipe ? "Pulling what's available for an extra batch. Missing items are in chat." : "Pulling what's available. Missing items are in chat.")
               : (
                  fullRecipe
                     ? "Pulling an extra batch for " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + ": " + transferSummary
                     : "Pulling " + total + " item" + (total == 1 ? "" : "s") + ": " + transferSummary
               )
         );
      } catch (Exception | LinkageError error) {
         PENDING.clear();
         resetTransferState();
         SessionDiagnostics.error("tom-storage-pull", error);
         screen.setStatusLine("Could not pull from Tom's storage: " + shortError(error));
      }
   }

   /**
    * Item ids stored in the Tom's Storage network behind {@code terminalScreen}. Empty when it isn't a terminal,
    * the terminal is still syncing, or Tom's Storage isn't installed.
    */
   public static Set<String> storedItemIds(Object terminalScreen) {
      try {
         ScreenHandler terminalMenu = terminalMenu(terminalScreen);
         if (terminalMenu == null || !itemsLoaded(terminalMenu)) {
            return Set.of();
         }

         Set<String> itemIds = new LinkedHashSet<>();
         for (StorageSource source : readStorageSources(terminalSync(terminalMenu))) {
            itemIds.add(source.itemId);
         }

         return itemIds;
      } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
         SessionDiagnostics.error("tom-storage-read", error);
         return Set.of();
      }
   }

   /** The player's 36 main inventory slots (hotbar included), copied so later changes don't show through. */
   private static List<ItemStack> mainInventory(MinecraftClient client) {
      if (client.player == null) {
         throw new IllegalStateException("Player inventory is unavailable");
      }

      return new ArrayList<>(client.player.getInventory().main);
   }

   private static int allocateAlternativeIds(String label, List<String> itemIds, int needed, List<StorageSource> storageSources, List<Allocation> allocations) {
      Set<String> accepted = new LinkedHashSet<>(itemIds);
      List<StorageSource> matches = storageSources.stream()
         .filter(storageSource -> accepted.contains(storageSource.itemId))
         .sorted(
            Comparator.<StorageSource>comparingInt(source -> "cobblemon:moomoo_milk".equals(source.itemId) ? 0 : 1)
               .thenComparing(Comparator.<StorageSource>comparingInt(source -> source.maxStack).reversed())
               .thenComparing(Comparator.<StorageSource>comparingLong(source -> source.quantity).reversed())
         )
         .toList();
      int remaining = needed;

      for (StorageSource storageSource : matches) {
         if (remaining <= 0) {
            break;
         }

         int taken = (int)Math.min(remaining, storageSource.remaining());
         if (taken > 0) {
            allocations.add(new Allocation(label, storageSource, taken));
            storageSource.allocated += taken;
            remaining -= taken;
         }
      }

      return remaining;
   }

   private static int allocateExact(Requirement requirement, int needed, List<StorageSource> storageSources, List<Allocation> allocations) {
      int remaining = needed;

      for (StorageSource storageSource : storageSources) {
         if (remaining <= 0) {
            break;
         }

         if (storageSource.itemId.equals(requirement.itemId)) {
            int taken = (int)Math.min(remaining, storageSource.remaining());
            if (taken > 0) {
               allocations.add(new Allocation(requirement.label, storageSource, taken));
               storageSource.allocated += taken;
               remaining -= taken;
            }
         }
      }

      return remaining;
   }

   private static boolean inventoryCanFit(List<ItemStack> inventory, List<Allocation> allocations) {
      List<VirtualSlot> virtualSlots = new ArrayList<>(MAIN_INVENTORY_SIZE);

      for (ItemStack stack : inventory) {
         if (!stack.isEmpty()) {
            virtualSlots.add(new VirtualSlot(stack, stack.getCount(), stack.getMaxCount()));
         } else {
            virtualSlots.add(new VirtualSlot(null, 0, 64));
         }
      }

      for (Allocation allocation : allocations) {
         int remaining = allocation.count;
         ItemStack pulledStack = allocation.source.stack;

         for (VirtualSlot virtualSlot : virtualSlots) {
            if (remaining <= 0) {
               break;
            }

            if (virtualSlot.stack != null && virtualSlot.count < virtualSlot.max && ItemStack.areItemsAndComponentsEqual(virtualSlot.stack, pulledStack)) {
               int added = Math.min(remaining, virtualSlot.max - virtualSlot.count);
               virtualSlot.count += added;
               remaining -= added;
            }
         }

         while (remaining > 0) {
            VirtualSlot virtualSlot = virtualSlots.stream().filter(candidate -> candidate.stack == null).findFirst().orElse(null);
            if (virtualSlot == null) {
               return false;
            }

            int maxStack = allocation.source.maxStack;
            int added = Math.min(remaining, maxStack);
            virtualSlot.stack = pulledStack;
            virtualSlot.max = maxStack;
            virtualSlot.count = added;
            remaining -= added;
         }
      }

      return true;
   }

   private static List<TransferOp> buildPackets(Object sync, ScreenHandler menu, List<Allocation> allocations) {
      List<TransferOp> ops = new ArrayList<>();

      for (Allocation allocation : allocations) {
         long available = allocation.source.quantity;
         int remaining = allocation.count;

         while (remaining > 0) {
            int fullStack = (int)Math.min(allocation.source.maxStack, available);
            if (fullStack > 0 && remaining >= fullStack) {
               ops.add(new PullPacket(sync, allocation.source.stored, "SHIFT_PULL", true));
               remaining -= fullStack;
               available -= fullStack;
            } else {
               int singles = Math.max(1, remaining);

               for (int i = 0; i < singles; i++) {
                  ops.add(new PullPacket(sync, allocation.source.stored, "PULL_ONE", false));
               }

               ops.add(new PlaceCursorOp(menu, allocation.source.itemId, singles));
               remaining = 0;
               available = Math.max(0L, available - singles);
            }
         }
      }

      return ops;
   }

   private static PlaceResult placeCursorInMainInventory(MinecraftClient client, PlaceCursorOp op) throws ReflectiveOperationException {
      ItemStack cursor = op.menu.getCursorStack();
      if (!op.started) {
         if (cursor.isEmpty()) {
            return op.bumpWait() ? PlaceResult.WAITING : PlaceResult.ERROR;
         }

         if (!op.itemId.equals(itemId(cursor))) {
            return PlaceResult.ERROR;
         }

         if (cursor.getCount() < op.expectedCount) {
            return op.bumpWait() ? PlaceResult.WAITING : PlaceResult.ERROR;
         }

         op.started = true;
         op.waitTicks = 0;
      }

      if (cursor.isEmpty()) {
         return PlaceResult.DONE;
      }

      if (!op.itemId.equals(itemId(cursor))) {
         return PlaceResult.ERROR;
      }

      int cursorCount = cursor.getCount();
      if (op.clickPending) {
         if (cursorCount >= op.lastCursorCount) {
            return op.bumpWait() ? PlaceResult.WAITING : PlaceResult.ERROR;
         }

         op.clickPending = false;
         op.waitTicks = 0;
      }

      int slot = findMainInventoryDestination(op.menu, cursor);
      if (slot < 0) {
         return PlaceResult.ERROR;
      }

      if (client.player == null || client.interactionManager == null) {
         throw new IllegalStateException("Client interaction manager unavailable");
      }

      op.lastCursorCount = cursorCount;
      client.interactionManager.clickSlot(op.menu.syncId, slot, 0, SlotActionType.PICKUP, client.player);
      op.clickPending = true;
      return PlaceResult.WAITING;
   }

   /** A main-inventory slot of the terminal menu that can take {@code stack}: a matching partial stack first, then an empty slot. */
   private static int findMainInventoryDestination(ScreenHandler menu, ItemStack stack) throws ReflectiveOperationException {
      int playerSlotsStart = playerSlotsStart(menu);
      int first = playerSlotsStart + 1;
      int end = Math.min(menu.slots.size(), first + MAIN_INVENTORY_SIZE);

      for (int i = first; i < end; i++) {
         ItemStack slotStack = menu.slots.get(i).getStack();
         if (!slotStack.isEmpty() && ItemStack.areItemsAndComponentsEqual(slotStack, stack) && slotStack.getCount() < slotStack.getMaxCount()) {
            return i;
         }
      }

      for (int i = first; i < end; i++) {
         if (menu.slots.get(i).getStack().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private static int countInventoryAnyIds(List<ItemStack> inventory, List<String> itemIds) {
      Set<String> accepted = new HashSet<>(itemIds);
      int count = 0;

      for (ItemStack stack : inventory) {
         if (!stack.isEmpty() && accepted.contains(itemId(stack))) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private static int countInventoryId(List<ItemStack> inventory, String itemId) {
      int count = 0;

      for (ItemStack stack : inventory) {
         if (!stack.isEmpty() && itemId.equals(itemId(stack))) {
            count += stack.getCount();
         }
      }

      return count;
   }

   private static void addExact(Map<String, Requirement> requirementById, String itemId, String label, int count) {
      if (count > 0 && itemId != null && !itemId.isBlank()) {
         Requirement existing = requirementById.get(itemId);
         requirementById.put(itemId, existing == null ? new Requirement(itemId, label, count) : new Requirement(itemId, existing.label, existing.count + count));
      }
   }

   private static List<String> discoverItemTagValues(String tag, List<String> fallbackIds) {
      LinkedHashSet<String> itemIds = new LinkedHashSet<>();
      expandItemTag(tag, itemIds, new HashSet<>());
      if (fallbackIds != null) {
         itemIds.addAll(fallbackIds);
      }

      return List.copyOf(itemIds);
   }

   private static void expandItemTag(String tag, LinkedHashSet<String> itemIds, Set<String> visitedTags) {
      if (tag != null && visitedTags.add(tag)) {
         String[] parts = tag.split(":", 2);
         if (parts.length == 2) {
            List<String> paths = List.of("data/" + parts[0] + "/tags/item/" + parts[1] + ".json", "data/" + parts[0] + "/tags/items/" + parts[1] + ".json");
            ClassLoader classLoader = TomStorageBridge.class.getClassLoader();

            for (String path : paths) {
               try {
                  Enumeration<URL> resources = classLoader.getResources(path);

                  while (resources.hasMoreElements()) {
                     URL url = resources.nextElement();

                     try (InputStream input = url.openStream()) {
                        String json = new String(input.readAllBytes(), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                        Matcher matcher = RESOURCE_ID.matcher(json);

                        while (matcher.find()) {
                           String id = matcher.group(1);
                           if (id.startsWith("#")) {
                              expandItemTag(id.substring(1), itemIds, visitedTags);
                           } else {
                              itemIds.add(id);
                           }
                        }
                     }
                  }
               } catch (Exception error) {
                  SessionDiagnostics.error("tom-storage-tag", error);
               }
            }
         }
      }
   }

   private static String itemId(ItemStack stack) {
      return Registries.ITEM.getId(stack.getItem()).toString();
   }

   private static String summarizeAllocations(List<Allocation> allocations) {
      Map<String, Integer> countByItem = new LinkedHashMap<>();

      for (Allocation allocation : allocations) {
         countByItem.merge(allocation.source.itemId, allocation.count, Integer::sum);
      }

      List<String> parts = new ArrayList<>();

      for (Entry<String, Integer> entry : countByItem.entrySet()) {
         parts.add(entry.getValue() + "× " + friendlyItemLabel(entry.getKey()));
      }

      return String.join(", ", parts);
   }

   private static void sendMissingChat(MinecraftClient client, int snackCount, List<MissingItem> missingItems, boolean fullRecipe) {
      if (client.player == null) {
         return;
      }

      String message = fullRecipe
         ? "Storage is short for the extra batch of " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + ":"
         : "Still needed for " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + ":";
      client.player.sendMessage(chatHeader().append(colored(message, Formatting.RED, Formatting.BOLD)), false);

      for (MissingItem missingItem : missingItems) {
         MutableText line = colored("  • ", Formatting.DARK_GRAY)
            .append(colored(missingItem.count + "× ", Formatting.YELLOW, Formatting.BOLD))
            .append(colored(missingItem.label, Formatting.GOLD));
         if (missingItem.alternatives != null && !missingItem.alternatives.isBlank() && !missingItem.alternatives.equals(missingItem.label)) {
            line.append(colored(" (" + missingItem.alternatives + ")", Formatting.GRAY));
         }

         client.player.sendMessage(line, false);
      }

      client.player.sendMessage(colored("  The rest will still be pulled.", Formatting.GRAY), false);
   }

   private static void sendInventoryFullChat(MinecraftClient client) {
      if (client.player != null) {
         client.player.sendMessage(
            chatHeader()
               .append(colored("Not enough inventory space. ", Formatting.RED, Formatting.BOLD))
               .append(colored("Nothing was pulled (the offhand isn't used).", Formatting.GRAY)),
            false
         );
      }
   }

   private static MutableText chatHeader() {
      return colored("[PokeSnack Calculator] ", Formatting.AQUA);
   }

   private static MutableText colored(String text, Formatting... formats) {
      return Text.literal(text).formatted(formats);
   }

   private static void closeCalculatorToWorld(MinecraftClient client) {
      client.setScreen(null);
      DiskCacheStore.releaseRuntimeCaches();
      SessionDiagnostics.event("tom-storage-close", "result=success reason=missing-ingredients");
   }

   private static boolean expectedDeliveriesArrived(MinecraftClient client) {
      if (transferExpectedInventory.isEmpty()) {
         return true;
      }

      if (client.player == null) {
         return false;
      }

      List<ItemStack> inventory = mainInventory(client);

      for (Entry<String, Integer> entry : transferExpectedInventory.entrySet()) {
         if (countInventoryId(inventory, entry.getKey()) < entry.getValue()) {
            return false;
         }
      }

      return true;
   }

   private static void resetTransferState() {
      transferOwner = null;
      transferExpectedInventory.clear();
      transferDeliveryWaitTicks = 0;
      sentPackets = 0;
      transferPackets = 0;
      transferItems = 0;
      transferSummary = "";
      transferHadMissing = false;
   }

   private static String friendlyItemLabel(String itemId) {
      String path = itemId.contains(":") ? itemId.substring(itemId.indexOf(':') + 1) : itemId;
      String[] words = path.split("_");
      StringBuilder builder = new StringBuilder();

      for (String word : words) {
         if (!word.isEmpty()) {
            if (!builder.isEmpty()) {
               builder.append(' ');
            }

            builder.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
         }
      }

      return builder.toString();
   }

   private static String shortError(Throwable error) {
      Throwable cause = error;

      while (cause instanceof InvocationTargetException wrapped && wrapped.getCause() != null) {
         cause = wrapped.getCause();
      }

      String message = cause.getMessage();
      return message != null && !message.isBlank() ? message : cause.getClass().getSimpleName();
   }

   // ---- Tom's Storage access (reflection: the mod is optional and not on the compile classpath) ----

   /** The terminal's menu when {@code screen} is a Tom's storage terminal, else null. */
   private static ScreenHandler terminalMenu(Object screen) {
      if (isTomTerminalScreen(screen) && screen instanceof HandledScreen<?> handled) {
         ScreenHandler handler = handled.getScreenHandler();
         return handler != null && extendsAnyOf(handler.getClass(), Set.of(TERMINAL_MENU_CLASS)) ? handler : null;
      }

      return null;
   }

   /** Whether the terminal has received the network's contents; true when this Tom's version has no such flag. */
   private static boolean itemsLoaded(ScreenHandler terminalMenu) throws ReflectiveOperationException {
      try {
         return !Boolean.FALSE.equals(tomField(terminalMenu, "itemsLoaded"));
      } catch (NoSuchFieldException error) {
         return true;
      }
   }

   /** The menu's {@code TerminalSyncManager}. */
   private static Object terminalSync(ScreenHandler terminalMenu) throws ReflectiveOperationException {
      Object sync = tomField(terminalMenu, "sync");
      if (sync == null) {
         throw new IllegalStateException("Tom's terminal sync is unavailable");
      }

      return sync;
   }

   /** Index of the slot before the player's inventory slots in the terminal menu. */
   private static int playerSlotsStart(ScreenHandler terminalMenu) throws ReflectiveOperationException {
      return ((Number)tomField(terminalMenu, "playerSlotsStart")).intValue();
   }

   /** The network's stored stacks, from {@code TerminalSyncManager.getAsList()}. */
   private static List<StorageSource> readStorageSources(Object sync) throws ReflectiveOperationException {
      List<StorageSource> sources = new ArrayList<>();
      if (!(tomCall(sync, "getAsList") instanceof List<?> stored)) {
         return sources;
      }

      for (Object entry : stored) {
         if (entry != null && tomCall(entry, "getStack") instanceof ItemStack stack) {
            long quantity = ((Number)tomCall(entry, "getQuantity")).longValue();
            if (quantity > 0L) {
               int maxStack = ((Number)tomCall(entry, "getMaxStackSize")).intValue();
               sources.add(new StorageSource(entry, stack, itemId(stack), quantity, Math.max(1, maxStack)));
            }
         }
      }

      return sources;
   }

   @SuppressWarnings({"unchecked", "rawtypes"})
   private static void sendPull(PullPacket pullPacket) throws ReflectiveOperationException {
      Class<? extends Enum> actionClass = Class.forName(SLOT_ACTION_CLASS).asSubclass(Enum.class);
      Enum<?> action = Enum.valueOf(actionClass, pullPacket.action);

      for (Method candidate : pullPacket.sync.getClass().getMethods()) {
         if (candidate.getName().equals("sendInteract") && candidate.getParameterCount() == 3) {
            candidate.invoke(pullPacket.sync, pullPacket.stored, action, pullPacket.shiftToInventory);
            return;
         }
      }

      throw new NoSuchMethodException("TerminalSyncManager.sendInteract");
   }

   private static Object tomField(Object target, String name) throws ReflectiveOperationException {
      for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
         try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
         } catch (NoSuchFieldException error) {
            // Declared on a superclass.
         }
      }

      throw new NoSuchFieldException(target.getClass().getName() + "." + name);
   }

   private static Object tomCall(Object target, String name) throws ReflectiveOperationException {
      return target.getClass().getMethod(name).invoke(target);
   }

   private static boolean extendsAnyOf(Class<?> type, Set<String> classNames) {
      for (Class<?> current = type; current != null; current = current.getSuperclass()) {
         if (classNames.contains(current.getName())) {
            return true;
         }
      }

      return false;
   }

   // ---- transfer state ----

   private record Allocation(String label, StorageSource source, int count) {
   }

   private record MissingItem(int count, String label, String alternatives) {
   }

   private record Requirement(String itemId, String label, int count) {
   }

   private sealed interface TransferOp permits PullPacket, PlaceCursorOp {
   }

   /** One click on a stored stack in the terminal: a whole stack shift-clicked to the inventory, or one item to the cursor. */
   private record PullPacket(Object sync, Object stored, String action, boolean shiftToInventory) implements TransferOp {
   }

   /** Moves the items gathered on the cursor by single pulls into the main inventory. */
   private static final class PlaceCursorOp implements TransferOp {
      final ScreenHandler menu;
      final String itemId;
      final int expectedCount;
      boolean started;
      boolean clickPending;
      int lastCursorCount;
      int waitTicks;

      PlaceCursorOp(ScreenHandler menu, String itemId, int expectedCount) {
         this.menu = menu;
         this.itemId = itemId;
         this.expectedCount = expectedCount;
      }

      boolean bumpWait() {
         return ++this.waitTicks <= 40;
      }
   }

   private enum PlaceResult {
      WAITING,
      DONE,
      ERROR;
   }

   private static final class StorageSource {
      final Object stored;
      final ItemStack stack;
      final String itemId;
      final long quantity;
      final int maxStack;
      long allocated;

      StorageSource(Object stored, ItemStack stack, String itemId, long quantity, int maxStack) {
         this.stored = stored;
         this.stack = stack;
         this.itemId = itemId;
         this.quantity = quantity;
         this.maxStack = maxStack;
      }

      long remaining() {
         return Math.max(0L, this.quantity - this.allocated);
      }
   }

   private static final class VirtualSlot {
      ItemStack stack;
      int count;
      int max;

      VirtualSlot(ItemStack stack, int count, int max) {
         this.stack = stack;
         this.count = count;
         this.max = Math.max(1, max);
      }
   }
}
