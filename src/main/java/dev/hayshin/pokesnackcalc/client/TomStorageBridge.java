package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.cache.DiskCacheStore;
import dev.hayshin.pokesnackcalc.cache.SessionDiagnostics;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TomStorageBridge {
   private static final int PACKETS_PER_TICK = 8;
   private static final String MILK_TAG = "c:drinks/milk";
   private static final List<String> MILK_FALLBACK_IDS = List.of("cobblemon:moomoo_milk", "minecraft:milk_bucket");
   private static final Pattern RESOURCE_ID = Pattern.compile("\"(#[a-z0-9_.-]+:[a-z0-9_./-]+|[a-z0-9_.-]+:[a-z0-9_./-]+)\"");
   private static final Queue<TomStorageBridge.TransferOp> PENDING = new ConcurrentLinkedQueue<>();
   private static Object transferOwner;
   private static int transferItems;
   private static int transferPackets;
   private static int sentPackets;
   private static String transferSummary = "";
   private static boolean transferHadMissing;
   private static Object transferMenu;
   private static final Map<String, Integer> transferExpectedInventory = new LinkedHashMap<>();
   private static int transferDeliveryWaitTicks;
   private static boolean pullFullRecipeAmount;

   private TomStorageBridge() {
   }

   public static boolean isTomTerminalScreen(Object screen) {
      if (screen == null) {
         return false;
      }

      for (Class type = screen.getClass(); type != null; type = type.getSuperclass()) {
         String name = type.getName();
         if (name.equals("com.tom.storagemod.screen.AbstractStorageTerminalScreen")) {
            return true;
         }

         if (name.equals("com.tom.storagemod.screen.StorageTerminalScreen")) {
            return true;
         }

         if (name.equals("com.tom.storagemod.screen.CraftingTerminalScreen")) {
            return true;
         }
      }

      return false;
   }

   public static void installTerminalOpenButton(Object client, Object screen, int scaledWidth, int scaledHeight) {
      if (isTomTerminalScreen(screen)) {
         try {
            int screenX = intFieldAny(screen, scaledWidth / 2 - 97, "field_2776", "x");
            int screenY = intFieldAny(screen, scaledHeight / 2 - 101, "field_2800", "y");
            int backgroundWidth = intFieldAny(screen, 194, "field_2792", "backgroundWidth");
            int buttonX = Math.max(4, Math.min(scaledWidth - 24, screenX + backgroundWidth + 4));
            int buttonY = Math.max(4, Math.min(scaledHeight - 24, screenY + 4));
            Class buttonClass = Class.forName("dev.hayshin.pokesnackcalc.client.PokeSnackIconButton");
            Constructor constructor = Arrays.stream(buttonClass.getConstructors()).filter(candidate -> candidate.getParameterCount() == 3).findFirst().orElseThrow();
            Class pressActionType = constructor.getParameterTypes()[2];
            Object onPress = actionProxy(pressActionType, () -> openCalculator(client, screen));
            Object button = constructor.newInstance(buttonX, buttonY, onPress);
            Method anchorRightOf = Arrays.stream(buttonClass.getMethods())
               .filter(candidate -> candidate.getName().equals("anchorRightOf") && candidate.getParameterCount() == 2)
               .findFirst()
               .orElseThrow();
            addDrawableChild(screen, button);
            anchorRightOf.invoke(button, screen, scaledWidth);
         } catch (Throwable error) {
         }
      }
   }

   public static void installCalculatorButtons(Object screen) {
      if (screen != null) {
         try {
            int panelX = intFieldAny(screen, 0, "rightPanelX");
            int panelWidth = intFieldAny(screen, 250, "rightPanelWidth");
            int uiTop = intFieldAny(screen, 24, "uiTop");
            int rowY = uiTop + 36;
            int slotColumnWidth = Math.max(125, Math.min(190, panelWidth - 138));
            int clearX = panelX + 20 + slotColumnWidth + 20;
            int clearWidth = Math.max(105, panelWidth - slotColumnWidth - 20 - 26);
            Object clearButton = makeButton("Clear inputs", clearX, rowY + 28, clearWidth, 20, () -> clearInputs(screen));
            setTooltip(clearButton, "Clear all seasonings and the selected biome");
            addDrawableChild(screen, clearButton);
            Object parent = objectFieldAny(screen, "parent");
            if (!isTomTerminalScreen(parent)) {
               return;
            }

            int resultsY = intFieldAny(screen, 0, "resultsY");
            int resultsHeight = intFieldAny(screen, 100, "resultsHeight");
            int shrunkHeight = Math.max(72, resultsHeight - 26);
            setFieldAny(screen, shrunkHeight, "resultsHeight");
            int pullY = resultsY + shrunkHeight + 8;
            int rowWidth = Math.max(200, panelWidth - 24);
            int pullWidth = Math.max(104, Math.min(130, rowWidth / 2));
            Object pullButton = makeButton("Pull ingredients", panelX + 12, pullY, pullWidth, 20, () -> beginPull(screen));
            setTooltip(pullButton, "Pull PokéSnack ingredients from this Tom's storage network");
            addDrawableChild(screen, pullButton);
            int checkboxX = panelX + 12 + pullWidth + 8;
            int checkboxWidth = Math.max(92, panelX + panelWidth - 12 - checkboxX);
            Object fullRecipeCheckbox = makeCheckbox(screen, "Pull full recipe", checkboxX, pullY, checkboxWidth, pullFullRecipeAmount, checked -> pullFullRecipeAmount = checked);
            setTooltip(fullRecipeCheckbox, "Pull a whole extra batch instead of only what your inventory is missing");
            addDrawableChild(screen, fullRecipeCheckbox);
         } catch (Throwable error) {
            setStatus(screen, "Could not initialize Tom's storage integration: " + shortError(error));
         }
      }
   }

   public static void tick(Object client) {
      if (!PENDING.isEmpty()) {
         try {
            int sent = 0;

            while (sent < 8) {
               TomStorageBridge.TransferOp transferOp = PENDING.peek();
               if (transferOp == null) {
                  break;
               }

               if (transferOp instanceof TomStorageBridge.PullPacket pullPacket) {
                  sendPull(pullPacket);
                  PENDING.poll();
                  sent++;
                  sentPackets++;
               } else {
                  if (!(transferOp instanceof TomStorageBridge.PlaceCursorOp placeCursorOp)) {
                     throw new IllegalStateException("Unknown Tom's transfer operation");
                  }

                  TomStorageBridge.PlaceResult placed = placeCursorInMainInventory(placeCursorOp);
                  if (placed == TomStorageBridge.PlaceResult.WAITING) {
                     break;
                  }

                  if (placed != TomStorageBridge.PlaceResult.DONE) {
                     throw new IllegalStateException("Could not place pulled ingredients into the main inventory");
                  }

                  PENDING.poll();
                  sent++;
                  sentPackets++;
               }
            }

            if (transferOwner != null && transferPackets > 0 && !PENDING.isEmpty()) {
               setStatus(transferOwner, "Pulling ingredients… " + sentPackets + "/" + transferPackets);
            }

            if (PENDING.isEmpty() && transferOwner != null) {
               if (!expectedDeliveriesArrived()) {
                  transferDeliveryWaitTicks++;
                  if (transferDeliveryWaitTicks % 20 == 0) {
                     setStatus(transferOwner, "Waiting for Tom's storage…");
                  }

                  return;
               }

               if (transferHadMissing) {
                  setStatus(transferOwner, "Pulled what was available. Missing items are in chat.");
                  closeCalculatorToWorld();
               } else {
                  setStatus(
                     transferOwner,
                     transferSummary != null && !transferSummary.isBlank()
                        ? "Pulled from Tom's storage: " + transferSummary
                        : "Pulled " + transferItems + " ingredient item" + (transferItems == 1 ? "" : "s") + " from Tom's storage."
                  );
               }

               resetTransferState();
            }
         } catch (Throwable error) {
            PENDING.clear();
            if (transferOwner != null) {
               setStatus(transferOwner, "Tom's storage transfer stopped: " + shortError(error));
            }

            clearCursorSafely();
            resetTransferState();
         }
      }
   }

   public static void clearInputs(Object screen) {
      try {
         Field field = findField(screen.getClass(), "selected");
         field.setAccessible(true);
         if (field.get(screen) instanceof Object[] selected) {
            Class seasoningClass = Class.forName("dev.hayshin.pokesnackcalc.calc.Seasoning");
            Object none = seasoningClass.getField("NONE").get(null);
            Arrays.fill(selected, none);
         }

         setFieldAny(screen, null, "selectedBiomeId");
         setStatus(screen, "Cleared seasonings and biome.");
         invokeNoArg(screen, "refreshButtonLabels");
         invokeNoArg(screen, "saveRememberedState");
      } catch (Throwable error) {
         setStatus(screen, "Could not clear inputs: " + shortError(error));
      }
   }

   public static void beginPull(Object screen) {
      if (screen != null) {
         if (PENDING.isEmpty() && transferOwner == null) {
            try {
               Object terminalScreen = objectFieldAny(screen, "parent");
               if (!isTomTerminalScreen(terminalScreen)) {
                  setStatus(screen, "Open PokeSnack Calculator from a Tom's Storage Terminal to pull ingredients.");
                  return;
               }

               Object terminalMenu = terminalMenu(terminalScreen);
               if (terminalMenu == null) {
                  throw new IllegalStateException("Tom's terminal menu is unavailable");
               }

               Boolean itemsLoaded = booleanFieldAny(terminalMenu, "itemsLoaded");
               if (itemsLoaded != null && !itemsLoaded) {
                  setStatus(screen, "Tom's storage is still syncing. Try again in a moment.");
                  return;
               }

               Object client = minecraftClient();
               Object player = clientPlayer(client);
               if (client == null || player == null || clientInteractionManager(client) == null) {
                  setStatus(screen, "Join a world first.");
                  return;
               }

               Object cursorStack = handlerCursorStack(terminalMenu);
               if (cursorStack == null || !isEmptyStack(cursorStack)) {
                  setStatus(screen, "Put down the item on your cursor before pulling ingredients.");
                  return;
               }

               Object sync = publicOrDeclaredField(terminalMenu, "sync").get(terminalMenu);
               if (sync == null) {
                  throw new IllegalStateException("Tom's terminal sync is unavailable");
               }

               List syncedItems = (List)sync.getClass().getMethod("getAsList").invoke(sync);
               List storageSources = readStorageSources(syncedItems);
               List inventory = playerMainInventory(terminalMenu);
               int snackCount = Math.max(1, intFieldAny(screen, 1, "giveAmount"));
               boolean fullRecipe = pullFullRecipeAmount;
               Map<String, TomStorageBridge.Requirement> requirementByKey = new LinkedHashMap<>();
               addExact(requirementByKey, "minecraft:honey_bottle", "Honey Bottle", 2 * snackCount);
               addExact(requirementByKey, "cobblemon:vivichoke", "Vivichoke", snackCount);
               addExact(requirementByKey, "cobblemon:hearty_grains", "Hearty Grains", 3 * snackCount);
               if (objectFieldAny(screen, "selected") instanceof Object[] selected) {
                  for (Object seasoning : selected) {
                     if (seasoning != null && !seasoning.toString().equals("NONE")) {
                        Method itemIdMethod = seasoning.getClass().getMethod("itemId");
                        String itemId = (String)itemIdMethod.invoke(seasoning);
                        if (itemId != null && !itemId.isBlank()) {
                           String label = friendlyItemLabel(itemId);
                           addExact(requirementByKey, itemId, label, snackCount);
                        }
                     }
                  }
               }

               int milkNeeded = 3 * snackCount;
               List<String> milkIds = discoverItemTagValues("c:drinks/milk", MILK_FALLBACK_IDS);
               List<TomStorageBridge.Allocation> allocations = new ArrayList<>();
               List<TomStorageBridge.MissingItem> missingItems = new ArrayList<>();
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
                     missingItems.add(new TomStorageBridge.MissingItem(milkMissing, "Milk", milkLabel));
                  }
               }

               for (TomStorageBridge.Requirement requirement : requirementByKey.values()) {
                  int owned = fullRecipe ? 0 : countInventoryId(inventory, requirement.itemId);
                  int toPull = fullRecipe ? requirement.count : Math.max(0, requirement.count - owned);
                  if (toPull > 0) {
                     int missing = allocateExact(requirement, toPull, storageSources, allocations);
                     if (missing > 0) {
                        missingItems.add(new TomStorageBridge.MissingItem(missing, requirement.label, null));
                     }
                  }
               }

               if (!missingItems.isEmpty()) {
                  sendMissingChat(snackCount, missingItems, fullRecipe);
               }

               int total = allocations.stream().mapToInt(allocation -> allocation.count).sum();
               if (total == 0) {
                  if (missingItems.isEmpty()) {
                     setStatus(
                        screen,
                        fullRecipe
                           ? "Nothing to pull from Tom's storage."
                           : "You already have all ingredients for " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + " in your inventory."
                     );
                  } else {
                     setStatus(screen, "Nothing to pull. Missing items are in chat.");
                     closeCalculatorToWorld();
                  }

                  return;
               }

               if (!inventoryCanFit(inventory, allocations)) {
                  setStatus(screen, "Not enough inventory space. Nothing was pulled.");
                  sendInventoryFullChat();
                  return;
               }

               List<TomStorageBridge.TransferOp> packets = buildPackets(sync, terminalMenu, allocations);
               if (packets.isEmpty()) {
                  setStatus(screen, "Nothing to pull.");
                  return;
               }

               transferExpectedInventory.clear();
               Map<String, Integer> pulledById = new LinkedHashMap<>();

               for (TomStorageBridge.Allocation allocation : allocations) {
                  pulledById.merge(allocation.source.itemId, allocation.count, Integer::sum);
               }

               for (Entry<String, Integer> entry : pulledById.entrySet()) {
                  int owned = countInventoryId(inventory, entry.getKey());
                  transferExpectedInventory.put(entry.getKey(), owned + entry.getValue());
               }

               PENDING.addAll(packets);
               transferOwner = screen;
               transferMenu = terminalMenu;
               transferItems = total;
               transferPackets = packets.size();
               sentPackets = 0;
               transferDeliveryWaitTicks = 0;
               transferSummary = summarizeAllocations(allocations);
               transferHadMissing = !missingItems.isEmpty();
               setStatus(
                  screen,
                  transferHadMissing
                     ? (
                        fullRecipe
                           ? "Pulling what's available for an extra batch. Missing items are in chat."
                           : "Pulling what's available. Missing items are in chat."
                     )
                     : (
                        fullRecipe
                           ? "Pulling an extra batch for " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + ": " + transferSummary
                           : "Pulling " + total + " item" + (total == 1 ? "" : "s") + ": " + transferSummary
                     )
               );
            } catch (Throwable error) {
               PENDING.clear();
               resetTransferState();
               setStatus(screen, "Could not pull from Tom's storage: " + shortError(error));
            }
         } else {
            setStatus(screen, "Already pulling ingredients.");
         }
      }
   }

   private static void openCalculator(Object client, Object parent) {
      try {
         Class screenClass = Class.forName("dev.hayshin.pokesnackcalc.client.SnackCalculatorScreen");
         Constructor constructor = Arrays.stream(screenClass.getConstructors())
            .filter(candidate -> candidate.getParameterCount() == 1 && candidate.getParameterTypes()[0].isAssignableFrom(parent.getClass()))
            .findFirst()
            .orElseGet(() -> Arrays.stream(screenClass.getConstructors()).filter(candidate -> candidate.getParameterCount() == 1).findFirst().orElse(null));
         if (constructor == null) {
            throw new NoSuchMethodException("SnackCalculatorScreen(Screen)");
         }

         Object screen = constructor.newInstance(parent);
         Method setScreen = findMethodByNames(client.getClass(), new String[]{"method_1507", "setScreen"}, 1);
         setScreen.invoke(client, screen);
      } catch (Throwable error) {
      }
   }

   /**
    * Item ids stored in the Tom's Storage network behind the terminal this calculator was opened from. Empty when
    * the calculator wasn't opened from a terminal, the terminal is still syncing, or Tom's Storage isn't installed.
    */
   public static Set<String> storedItemIds(Object calculatorScreen) {
      try {
         Object terminalScreen = objectFieldAny(calculatorScreen, "parent");
         if (!isTomTerminalScreen(terminalScreen)) {
            return Set.of();
         }

         Object terminalMenu = terminalMenu(terminalScreen);
         if (terminalMenu == null || Boolean.FALSE.equals(booleanFieldAny(terminalMenu, "itemsLoaded"))) {
            return Set.of();
         }

         Object sync = publicOrDeclaredField(terminalMenu, "sync").get(terminalMenu);
         if (sync == null) {
            return Set.of();
         }

         Set<String> itemIds = new LinkedHashSet<>();
         for (TomStorageBridge.StorageSource source : readStorageSources((List<?>)sync.getClass().getMethod("getAsList").invoke(sync))) {
            if (source.itemId != null) {
               itemIds.add(source.itemId);
            }
         }

         return itemIds;
      } catch (Throwable error) {
         return Set.of();
      }
   }

   private static List<TomStorageBridge.StorageSource> readStorageSources(List<?> stored) throws Exception {
      ArrayList sources = new ArrayList();
      if (stored == null) {
         return sources;
      }

      for (Object entry : stored) {
         if (entry != null) {
            Object stack = entry.getClass().getMethod("getStack").invoke(entry);
            long quantity = ((Number)entry.getClass().getMethod("getQuantity").invoke(entry)).longValue();
            if (stack != null && quantity > 0L) {
               Object item = itemOf(stack);
               String itemId = registryItemId(item);
               int maxStack = ((Number)entry.getClass().getMethod("getMaxStackSize").invoke(entry)).intValue();
               sources.add(new TomStorageBridge.StorageSource(entry, stack, item, itemId, quantity, Math.max(1, maxStack)));
            }
         }
      }

      return sources;
   }

   private static List<Object> playerMainInventory(Object menu) throws Exception {
      Field field = findField(menu.getClass(), "pinv");
      field.setAccessible(true);
      Object inventory = field.get(menu);
      if (inventory == null) {
         throw new IllegalStateException("Player inventory is unavailable");
      }

      for (Class type = inventory.getClass(); type != null; type = type.getSuperclass()) {
         for (Field candidate : type.getDeclaredFields()) {
            candidate.setAccessible(true);

            Object fieldValue;
            try {
               fieldValue = candidate.get(inventory);
            } catch (Throwable error) {
               continue;
            }

            if (fieldValue instanceof List list && list.size() == 36) {
               return new ArrayList<>(list);
            }
         }
      }

      throw new IllegalStateException("Could not inspect the 36-slot player inventory");
   }

   private static int allocateAlternativeIds(
      String label, List<String> itemIds, int needed, List<TomStorageBridge.StorageSource> storageSources, List<TomStorageBridge.Allocation> allocations
   ) {
      Set<String> accepted = new LinkedHashSet<>(itemIds);
      List<TomStorageBridge.StorageSource> matches = storageSources.stream()
         .filter(storageSource -> storageSource.itemId != null && accepted.contains(storageSource.itemId))
         .sorted(
            Comparator.<TomStorageBridge.StorageSource>comparingInt(source -> "cobblemon:moomoo_milk".equals(source.itemId) ? 0 : 1)
               .thenComparing(Comparator.<TomStorageBridge.StorageSource>comparingInt(source -> source.maxStack).reversed())
               .thenComparing(Comparator.<TomStorageBridge.StorageSource>comparingLong(source -> source.quantity).reversed())
         )
         .toList();
      int remaining = needed;

      for (TomStorageBridge.StorageSource storageSource : matches) {
         if (remaining <= 0) {
            break;
         }

         int taken = (int)Math.min(remaining, storageSource.remaining());
         if (taken > 0) {
            allocations.add(new TomStorageBridge.Allocation(label, storageSource, taken));
            storageSource.allocated += taken;
            remaining -= taken;
         }
      }

      return remaining;
   }

   private static int allocateExact(
      TomStorageBridge.Requirement requirement, int needed, List<TomStorageBridge.StorageSource> storageSources, List<TomStorageBridge.Allocation> allocations
   ) {
      int remaining = needed;

      for (TomStorageBridge.StorageSource storageSource : storageSources) {
         if (remaining <= 0) {
            break;
         }

         if (storageSource.itemId != null && storageSource.itemId.equals(requirement.itemId)) {
            int taken = (int)Math.min(remaining, storageSource.remaining());
            if (taken > 0) {
               allocations.add(new TomStorageBridge.Allocation(requirement.label, storageSource, taken));
               storageSource.allocated += taken;
               remaining -= taken;
            }
         }
      }

      return remaining;
   }

   private static boolean inventoryCanFit(List<Object> inventory, List<TomStorageBridge.Allocation> allocations) throws Exception {
      List<TomStorageBridge.VirtualSlot> virtualSlots = new ArrayList<>(36);

      for (Object stack : inventory) {
         if (stack != null && !isEmptyStack(stack)) {
            virtualSlots.add(new TomStorageBridge.VirtualSlot(stack, stackCount(stack), stackMax(stack)));
         } else {
            virtualSlots.add(new TomStorageBridge.VirtualSlot(null, 0, 64));
         }
      }

      for (TomStorageBridge.Allocation allocation : allocations) {
         int remaining = allocation.count;
         Object pulledStack = allocation.source.stack;

         for (TomStorageBridge.VirtualSlot virtualSlot : virtualSlots) {
            if (remaining <= 0) {
               break;
            }

            if (virtualSlot.stack != null && virtualSlot.count < virtualSlot.max && stacksCompatible(virtualSlot.stack, pulledStack)) {
               int added = Math.min(remaining, virtualSlot.max - virtualSlot.count);
               virtualSlot.count += added;
               remaining -= added;
            }
         }

         while (remaining > 0) {
            TomStorageBridge.VirtualSlot virtualSlot = virtualSlots.stream().filter(candidate -> candidate.stack == null).findFirst().orElse(null);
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

   private static List<TomStorageBridge.TransferOp> buildPackets(Object sync, Object menu, List<TomStorageBridge.Allocation> allocations) {
      ArrayList ops = new ArrayList();

      for (TomStorageBridge.Allocation allocation : allocations) {
         long available = allocation.source.quantity;
         int remaining = allocation.count;

         while (remaining > 0) {
            int fullStack = (int)Math.min(allocation.source.maxStack, available);
            if (fullStack > 0 && remaining >= fullStack) {
               ops.add(new TomStorageBridge.PullPacket(sync, allocation.source.stored, "SHIFT_PULL", true));
               remaining -= fullStack;
               available -= fullStack;
            } else {
               int singles = Math.max(1, remaining);

               for (int i = 0; i < singles; i++) {
                  ops.add(new TomStorageBridge.PullPacket(sync, allocation.source.stored, "PULL_ONE", false));
               }

               ops.add(new TomStorageBridge.PlaceCursorOp(menu, allocation.source.itemId, singles, false));
               remaining = 0;
               available = Math.max(0L, available - singles);
            }
         }
      }

      return ops;
   }

   private static void sendPull(TomStorageBridge.PullPacket pullPacket) throws Exception {
      Class actionClass = Class.forName("com.tom.storagemod.util.TerminalSyncManager$SlotAction");
      Enum action = Enum.valueOf(actionClass.asSubclass(Enum.class), pullPacket.action);
      Method sendInteract = Arrays.stream(pullPacket.sync.getClass().getMethods())
         .filter(candidate -> candidate.getName().equals("sendInteract") && candidate.getParameterCount() == 3)
         .findFirst()
         .orElseThrow();
      sendInteract.invoke(pullPacket.sync, pullPacket.stored, action, pullPacket.shiftToInventory);
   }

   private static TomStorageBridge.PlaceResult placeCursorInMainInventory(TomStorageBridge.PlaceCursorOp op) throws Exception {
      Object cursor = handlerCursorStack(op.menu);
      if (cursor == null) {
         return TomStorageBridge.PlaceResult.ERROR;
      }

      if (!op.started) {
         if (isEmptyStack(cursor)) {
            return op.bumpWait() ? TomStorageBridge.PlaceResult.WAITING : TomStorageBridge.PlaceResult.ERROR;
         }

         String cursorItemId = registryItemId(itemOf(cursor));
         if (!op.itemId.equals(cursorItemId)) {
            return TomStorageBridge.PlaceResult.ERROR;
         }

         if (stackCount(cursor) < op.expectedCount) {
            return op.bumpWait() ? TomStorageBridge.PlaceResult.WAITING : TomStorageBridge.PlaceResult.ERROR;
         }

         op.started = true;
         op.waitTicks = 0;
      }

      if (isEmptyStack(cursor)) {
         return TomStorageBridge.PlaceResult.DONE;
      }

      String itemId = registryItemId(itemOf(cursor));
      if (!op.itemId.equals(itemId)) {
         return TomStorageBridge.PlaceResult.ERROR;
      }

      int cursorCount = stackCount(cursor);
      if (op.clickPending) {
         if (cursorCount >= op.lastCursorCount) {
            return op.bumpWait() ? TomStorageBridge.PlaceResult.WAITING : TomStorageBridge.PlaceResult.ERROR;
         }

         op.clickPending = false;
         op.waitTicks = 0;
         if (cursorCount <= 0 || isEmptyStack(cursor)) {
            return TomStorageBridge.PlaceResult.DONE;
         }
      }

      int slot = findMainInventoryDestination(op.menu, cursor);
      if (slot < 0) {
         return TomStorageBridge.PlaceResult.ERROR;
      }

      op.lastCursorCount = cursorCount;
      clickMenuSlot(op.menu, slot);
      op.clickPending = true;
      return TomStorageBridge.PlaceResult.WAITING;
   }

   private static int findMainInventoryDestination(Object menu, Object stack) throws Exception {
      int playerSlotsStart = intFieldAny(menu, -1, "playerSlotsStart");
      if (playerSlotsStart < 0) {
         return -1;
      } else {
         Field field = findField(menu.getClass(), "field_7761", "slots");
         field.setAccessible(true);
         if (!(field.get(menu) instanceof List slots)) {
            return -1;
         } else {
            int first = playerSlotsStart + 1;
            int end = Math.min(slots.size(), first + 36);

            for (int i = first; i < end; i++) {
               Object slotStack = slotStack(slots.get(i));
               if (slotStack != null && !isEmptyStack(slotStack) && stacksCompatible(slotStack, stack) && stackCount(slotStack) < stackMax(slotStack)) {
                  return i;
               }
            }

            for (int i = first; i < end; i++) {
               Object slotStack = slotStack(slots.get(i));
               if (slotStack == null || isEmptyStack(slotStack)) {
                  return i;
               }
            }

            return -1;
         }
      }
   }

   private static Object slotStack(Object slot) throws Exception {
      if (slot == null) {
         return null;
      }

      Method getStack = findMethodByNames(slot.getClass(), new String[]{"method_7677", "getStack"}, 0);
      return getStack.invoke(slot);
   }

   private static void clickMenuSlot(Object menu, int slot) throws Exception {
      Object client = minecraftClient();
      Object player = clientPlayer(client);
      Object interactionManager = clientInteractionManager(client);
      if (client != null && player != null && interactionManager != null) {
         int syncId = intFieldAny(menu, -1, "field_7763", "syncId");
         if (syncId < 0) {
            throw new IllegalStateException("Tom's terminal sync id unavailable");
         }

         Class actionTypeClass = loadClass("net.minecraft.class_1713", "net.minecraft.screen.slot.SlotActionType");
         Enum pickup = Enum.valueOf(actionTypeClass.asSubclass(Enum.class), "PICKUP");
         Method method = null;

         for (Class current = interactionManager.getClass(); current != null && method == null; current = current.getSuperclass()) {
            for (Method candidate : current.getDeclaredMethods()) {
               Class[] parameterTypes = candidate.getParameterTypes();
               if (parameterTypes.length == 5
                  && parameterTypes[0] == int.class
                  && parameterTypes[1] == int.class
                  && parameterTypes[2] == int.class
                  && parameterTypes[3].isInstance(pickup)
                  && parameterTypes[4].isInstance(player)) {
                  candidate.setAccessible(true);
                  method = candidate;
                  break;
               }
            }
         }

         if (method == null) {
            throw new NoSuchMethodException("ClientPlayerInteractionManager.clickSlot");
         }

         method.invoke(interactionManager, syncId, slot, 0, pickup, player);
      } else {
         throw new IllegalStateException("Client interaction manager unavailable");
      }
   }

   private static Object handlerCursorStack(Object menu) throws Exception {
      Method getCursorStack = findMethodByNames(menu.getClass(), new String[]{"method_34255", "getCursorStack"}, 0);
      return getCursorStack.invoke(menu);
   }

   private static Object minecraftClient() {
      try {
         Class clientClass = loadClass("net.minecraft.class_310", "net.minecraft.client.MinecraftClient");
         Method getInstance = findStaticMethodByNames(clientClass, new String[]{"method_1551", "getInstance"}, 0);
         return getInstance.invoke(null);
      } catch (Throwable error) {
         return null;
      }
   }

   private static Object clientPlayer(Object client) {
      if (client == null) {
         return null;
      }

      try {
         Field field = findField(client.getClass(), "field_1724", "player");
         field.setAccessible(true);
         return field.get(client);
      } catch (Throwable error) {
         return null;
      }
   }

   private static Object clientInteractionManager(Object client) {
      if (client == null) {
         return null;
      }

      try {
         Field field = findField(client.getClass(), "field_1761", "interactionManager");
         field.setAccessible(true);
         return field.get(client);
      } catch (Throwable error) {
         return null;
      }
   }

   private static int countInventoryAnyIds(List<Object> inventory, List<String> itemIds) throws Exception {
      HashSet accepted = new HashSet(itemIds);
      int count = 0;

      for (Object stack : inventory) {
         if (stack != null && !isEmptyStack(stack)) {
            String itemId = registryItemId(itemOf(stack));
            if (itemId != null && accepted.contains(itemId)) {
               count += stackCount(stack);
            }
         }
      }

      return count;
   }

   private static int countInventoryId(List<Object> inventory, String itemId) throws Exception {
      int count = 0;

      for (Object stack : inventory) {
         if (stack != null && !isEmptyStack(stack) && itemId.equals(registryItemId(itemOf(stack)))) {
            count += stackCount(stack);
         }
      }

      return count;
   }

   private static void addExact(Map<String, TomStorageBridge.Requirement> requirementById, String itemId, String label, int count) throws Exception {
      if (count > 0 && itemId != null && !itemId.isBlank()) {
         Object item = resolveItem(itemId);
         TomStorageBridge.Requirement existing = (TomStorageBridge.Requirement)requirementById.get(itemId);
         if (existing == null) {
            requirementById.put(itemId, new TomStorageBridge.Requirement(itemId, item, label, count));
         } else {
            requirementById.put(itemId, new TomStorageBridge.Requirement(itemId, item, existing.label, existing.count + count));
         }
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
               } catch (Throwable error) {
               }
            }
         }
      }
   }

   private static String registryItemId(Object item) {
      if (item == null) {
         return null;
      }

      try {
         Class registriesClass = loadClass("net.minecraft.class_7923", "net.minecraft.registry.Registries");
         Field field = findField(registriesClass, "field_41178", "ITEM");
         field.setAccessible(true);
         Object itemRegistry = field.get(null);
         Method getId = findMethodByNames(itemRegistry.getClass(), new String[]{"method_10221", "getId"}, 1);
         Object id = getId.invoke(itemRegistry, item);
         return id == null ? null : id.toString();
      } catch (Throwable error) {
         return null;
      }
   }

   private static String summarizeAllocations(List<TomStorageBridge.Allocation> allocations) {
      Map<String, Integer> countByItem = new LinkedHashMap<>();

      for (TomStorageBridge.Allocation allocation : allocations) {
         String key = allocation.source.itemId == null ? allocation.label : allocation.source.itemId;
         countByItem.merge(key, allocation.count, Integer::sum);
      }

      List<String> parts = new ArrayList<>();

      for (Entry<String, Integer> entry : countByItem.entrySet()) {
         parts.add(entry.getValue() + "× " + (entry.getKey().contains(":") ? friendlyItemLabel(entry.getKey()) : entry.getKey()));
      }

      return String.join(", ", parts);
   }

   private static Object resolveItem(String itemId) throws Exception {
      String[] parts = itemId.split(":", 2);
      if (parts.length != 2) {
         return null;
      }

      Class identifierClass = loadClass("net.minecraft.class_2960", "net.minecraft.util.Identifier");
      Method identifierOf = findStaticMethodByNames(identifierClass, new String[]{"method_60655", "of"}, 2);
      Object id = identifierOf.invoke(null, parts[0], parts[1]);
      Class registriesClass = loadClass("net.minecraft.class_7923", "net.minecraft.registry.Registries");
      Field field = findField(registriesClass, "field_41178", "ITEM");
      field.setAccessible(true);
      Object itemRegistry = field.get(null);
      Method get = findMethodByNames(itemRegistry.getClass(), new String[]{"method_10223", "get"}, 1);
      Object item = get.invoke(itemRegistry, id);
      if (item == null) {
         return null;
      }

      String name = item.toString();
      return !name.equals("air") && !name.endsWith(":air") ? item : null;
   }

   private static Object itemOf(Object stack) throws Exception {
      return findMethodByNames(stack.getClass(), new String[]{"method_7909", "getItem"}, 0).invoke(stack);
   }

   private static boolean isEmptyStack(Object stack) throws Exception {
      return (Boolean)findMethodByNames(stack.getClass(), new String[]{"method_7960", "isEmpty"}, 0).invoke(stack);
   }

   private static int stackCount(Object stack) throws Exception {
      return ((Number)findMethodByNames(stack.getClass(), new String[]{"method_7947", "getCount"}, 0).invoke(stack)).intValue();
   }

   private static int stackMax(Object stack) throws Exception {
      return ((Number)findMethodByNames(stack.getClass(), new String[]{"method_7914", "getMaxCount"}, 0).invoke(stack)).intValue();
   }

   private static boolean stacksCompatible(Object left, Object right) throws Exception {
      Class stackClass = left.getClass();
      Method areEqual = findStaticMethodByNames(stackClass, new String[]{"method_31577", "areItemsAndComponentsEqual"}, 2);
      return (Boolean)areEqual.invoke(null, left, right);
   }

   private static Object terminalMenu(Object screen) throws Exception {
      Field field;
      try {
         field = findField(screen.getClass(), "field_2797", "handler");
      } catch (NoSuchFieldException error) {
         return null;
      }

      field.setAccessible(true);
      Object handler = field.get(screen);
      if (handler == null) {
         return null;
      }

      for (Class type = handler.getClass(); type != null; type = type.getSuperclass()) {
         if (type.getName().equals("com.tom.storagemod.menu.StorageTerminalMenu")) {
            return handler;
         }
      }

      return null;
   }

   private static void sendMissingChat(int snackCount, List<TomStorageBridge.MissingItem> missingItems, boolean fullRecipe) {
      if (missingItems != null && !missingItems.isEmpty()) {
         try {
            Object header = coloredText("[PokeSnack Calculator] ", "AQUA");
            String message = fullRecipe
               ? "Storage is short for the extra batch of " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + ":"
               : "Still needed for " + snackCount + " PokéSnack" + (snackCount == 1 ? "" : "s") + ":";
            appendText(header, coloredText(message, "RED", "BOLD"));
            sendClientChat(header);

            for (TomStorageBridge.MissingItem missingItem : missingItems) {
               Object line = coloredText("  • ", "DARK_GRAY");
               appendText(line, coloredText(missingItem.count + "× ", "YELLOW", "BOLD"));
               appendText(line, coloredText(missingItem.label, "GOLD"));
               if (missingItem.alternatives != null && !missingItem.alternatives.isBlank() && !missingItem.alternatives.equals(missingItem.label)) {
                  appendText(line, coloredText(" (" + missingItem.alternatives + ")", "GRAY"));
               }

               sendClientChat(line);
            }

            sendClientChat(coloredText("  The rest will still be pulled.", "GRAY"));
         } catch (Throwable error) {
         }
      }
   }

   private static void sendInventoryFullChat() {
      try {
         Object message = coloredText("[PokeSnack Calculator] ", "AQUA");
         appendText(message, coloredText("Not enough inventory space. ", "RED", "BOLD"));
         appendText(message, coloredText("Nothing was pulled (the offhand isn't used).", "GRAY"));
         sendClientChat(message);
      } catch (Throwable error) {
      }
   }

   private static Object coloredText(String text, String... formats) throws Exception {
      Class textClass = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
      Object literal = findStaticMethodByNames(textClass, new String[]{"method_43470", "literal"}, 1).invoke(null, text);
      if (formats != null && formats.length != 0) {
         Class formattingClass = loadClass("net.minecraft.class_124", "net.minecraft.util.Formatting");
         Method formatOne = null;
         Method formatMany = null;

         for (Class current = literal.getClass(); current != null && formatOne == null && formatMany == null; current = current.getSuperclass()) {
            for (Method candidate : current.getDeclaredMethods()) {
               if ((candidate.getName().equals("method_27692") || candidate.getName().equals("formatted")) && candidate.getParameterCount() == 1) {
                  Class parameterType = candidate.getParameterTypes()[0];
                  if (parameterType == formattingClass) {
                     candidate.setAccessible(true);
                     formatOne = candidate;
                     break;
                  }

                  if (parameterType.isArray() && parameterType.getComponentType() == formattingClass) {
                     candidate.setAccessible(true);
                     formatMany = candidate;
                  }
               }
            }
         }

         if (formatOne != null) {
            for (String format : formats) {
               Enum formatting = Enum.valueOf(formattingClass.asSubclass(Enum.class), format);
               formatOne.invoke(literal, formatting);
            }
         } else if (formatMany != null) {
            Object formattingArray = Array.newInstance(formattingClass, formats.length);

            for (int i = 0; i < formats.length; i++) {
               Array.set(formattingArray, i, Enum.valueOf(formattingClass.asSubclass(Enum.class), formats[i]));
            }

            formatMany.invoke(literal, formattingArray);
         }

         return literal;
      } else {
         return literal;
      }
   }

   private static void appendText(Object target, Object appended) throws Exception {
      if (target != null && appended != null) {
         Method append = findMethodByNames(target.getClass(), new String[]{"method_10852", "append"}, 1);
         append.invoke(target, appended);
      }
   }

   private static void sendClientChat(Object message) throws Exception {
      Object client = minecraftClient();
      Object player = clientPlayer(client);
      if (player != null && message != null) {
         Class textClass = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
         Method method = null;

         for (Class current = player.getClass(); current != null && method == null; current = current.getSuperclass()) {
            for (Method candidate : current.getDeclaredMethods()) {
               Class[] parameterTypes = candidate.getParameterTypes();
               if (parameterTypes.length == 2
                  && parameterTypes[1] == boolean.class
                  && parameterTypes[0].isAssignableFrom(textClass)
                  && (candidate.getName().equals("method_7353") || candidate.getName().equals("sendMessage"))) {
                  candidate.setAccessible(true);
                  method = candidate;
                  break;
               }
            }
         }

         if (method == null) {
            for (Method candidate : player.getClass().getMethods()) {
               Class[] parameterTypes = candidate.getParameterTypes();
               if (parameterTypes.length == 2 && parameterTypes[1] == boolean.class && parameterTypes[0].isInstance(message)) {
                  method = candidate;
                  break;
               }
            }
         }

         if (method != null) {
            method.invoke(player, message, false);
         }
      }
   }

   private static void clearCursorSafely() {
   }

   private static void closeCalculatorToWorld() {
      try {
         Object client = minecraftClient();
         if (client == null) {
            return;
         }

         Method setScreen = findMethodByNames(client.getClass(), new String[]{"method_1507", "setScreen"}, 1);
         setScreen.invoke(client, (Object)null);
         DiskCacheStore.releaseRuntimeCaches();
         SessionDiagnostics.event("tom-storage-close", "result=success reason=missing-ingredients");
      } catch (Throwable error) {
         SessionDiagnostics.event(
            "tom-storage-close",
            "result=failed type=" + error.getClass().getSimpleName() + " message=" + String.valueOf(error.getMessage())
         );
      }
   }

   private static boolean expectedDeliveriesArrived() {
      try {
         if (transferExpectedInventory.isEmpty()) {
            return true;
         }

         if (transferMenu == null) {
            return false;
         }

         List inventory = playerMainInventory(transferMenu);

         for (Entry entry : transferExpectedInventory.entrySet()) {
            if (countInventoryId(inventory, (String)entry.getKey()) < (Integer)entry.getValue()) {
               return false;
            }
         }

         return true;
      } catch (Throwable error) {
         return false;
      }
   }

   private static void resetTransferState() {
      transferOwner = null;
      transferMenu = null;
      transferExpectedInventory.clear();
      transferDeliveryWaitTicks = 0;
      sentPackets = 0;
      transferPackets = 0;
      transferItems = 0;
      transferSummary = "";
      transferHadMissing = false;
   }

   private static void setStatus(Object screen, String status) {
      try {
         setFieldAny(screen, status, "statusLine");
      } catch (Throwable error) {
      }
   }

   private static Object makeButton(String label, int x, int y, int width, int height, Runnable task) throws Exception {
      Class textClass = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
      Object message = findStaticMethodByNames(textClass, new String[]{"method_43470", "literal"}, 1).invoke(null, label);
      Class buttonClass = loadClass("net.minecraft.class_4185", "net.minecraft.client.gui.widget.ButtonWidget");
      Method builderMethod = findStaticMethodByNames(buttonClass, new String[]{"method_46430", "builder"}, 2);
      Class pressActionType = builderMethod.getParameterTypes()[1];
      Object onPress = actionProxy(pressActionType, task);
      Object builder = builderMethod.invoke(null, message, onPress);
      Method dimensions = findMethodByNames(builder.getClass(), new String[]{"method_46434", "dimensions"}, 4);
      Object sized = dimensions.invoke(builder, x, y, width, height);
      return findMethodByNames(sized.getClass(), new String[]{"method_46431", "build"}, 0).invoke(sized);
   }

   private static Object makeCheckbox(Object screen, String label, int x, int y, int width, boolean checked, Consumer<Boolean> onChange) throws Exception {
      Class textClass = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
      Object message = findStaticMethodByNames(textClass, new String[]{"method_43470", "literal"}, 1).invoke(null, label);
      Class checkboxClass = loadClass("net.minecraft.class_4286", "net.minecraft.client.gui.widget.CheckboxWidget");
      Class callbackType = loadClass("net.minecraft.class_4286$class_8930", "net.minecraft.client.gui.widget.CheckboxWidget$Callback");
      Object callback = Proxy.newProxyInstance(
         callbackType.getClassLoader(),
         new Class[]{callbackType},
         (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
               return switch (method.getName()) {
                  case "toString" -> "PokeSnackCalcCheckboxCallback";
                  case "hashCode" -> System.identityHashCode(proxy);
                  case "equals" -> proxy == (args == null ? null : args[0]);
                  default -> null;
               };
            }

            if (args != null && args.length >= 2 && args[1] instanceof Boolean value) {
               onChange.accept(value);
            }

            return null;
         }
      );
      Object textRenderer = objectFieldAny(screen, "field_22793", "textRenderer");
      Constructor constructor = null;

      for (Constructor candidate : checkboxClass.getDeclaredConstructors()) {
         Class[] parameterTypes = candidate.getParameterTypes();
         if (parameterTypes.length == 7
            && parameterTypes[0] == int.class
            && parameterTypes[1] == int.class
            && parameterTypes[2] == int.class
            && parameterTypes[5] == boolean.class
            && parameterTypes[6].isAssignableFrom(callbackType)) {
            constructor = candidate;
            break;
         }
      }

      if (constructor == null) {
         throw new NoSuchMethodException("CheckboxWidget constructor");
      }

      constructor.setAccessible(true);
      return constructor.newInstance(x, y, width, message, textRenderer, checked, callback);
   }

   private static void setTooltip(Object widget, String tooltip) {
      try {
         Class textClass = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
         Object message = findStaticMethodByNames(textClass, new String[]{"method_43470", "literal"}, 1).invoke(null, tooltip);
         Class tooltipClass = loadClass("net.minecraft.class_7919", "net.minecraft.client.gui.tooltip.Tooltip");
         Object tooltipObject = findStaticMethodByNames(tooltipClass, new String[]{"method_47407", "of"}, 1).invoke(null, message);
         findMethodByNames(widget.getClass(), new String[]{"method_47400", "setTooltip"}, 1).invoke(widget, tooltipObject);
      } catch (Throwable error) {
      }
   }

   private static Object actionProxy(Class<?> actionType, Runnable task) {
      return Proxy.newProxyInstance(
         actionType.getClassLoader(),
         new Class[]{actionType},
         (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
               return switch (method.getName()) {
                  case "toString" -> "PokeSnackCalcButtonAction";
                  case "hashCode" -> System.identityHashCode(proxy);
                  case "equals" -> proxy == (args == null ? null : args[0]);
                  default -> null;
               };
            }

            task.run();
            return null;
         }
      );
   }

   private static void addDrawableChild(Object screen, Object child) throws Exception {
      Method method = findMethodByNames(screen.getClass(), new String[]{"method_37063", "addDrawableChild"}, 1);
      method.setAccessible(true);
      method.invoke(screen, child);
   }

   private static void invokeNoArg(Object target, String name) throws Exception {
      Method method = findMethodByNames(target.getClass(), new String[]{name}, 0);
      method.setAccessible(true);
      method.invoke(target);
   }

   private static Object objectFieldAny(Object target, String... names) throws Exception {
      Field field = findField(target.getClass(), names);
      field.setAccessible(true);
      return field.get(target);
   }

   private static int intFieldAny(Object target, int fallback, String... names) {
      try {
         Field field = findField(target.getClass(), names);
         field.setAccessible(true);
         return ((Number)field.get(target)).intValue();
      } catch (Throwable error) {
         return fallback;
      }
   }

   private static Boolean booleanFieldAny(Object target, String... names) {
      try {
         Field field = findField(target.getClass(), names);
         field.setAccessible(true);
         return (Boolean)field.get(target);
      } catch (Throwable error) {
         return null;
      }
   }

   private static Field publicOrDeclaredField(Object target, String... names) throws Exception {
      Field field = findField(target.getClass(), names);
      field.setAccessible(true);
      return field;
   }

   private static void setFieldAny(Object target, Object newValue, String... names) throws Exception {
      Field field = findField(target.getClass(), names);
      field.setAccessible(true);
      field.set(target, newValue);
   }

   private static Field findField(Class<?> type, String... names) throws NoSuchFieldException {
      for (Class current = type; current != null; current = current.getSuperclass()) {
         for (String name : names) {
            try {
               return current.getDeclaredField(name);
            } catch (NoSuchFieldException error) {
            }
         }
      }

      throw new NoSuchFieldException(Arrays.toString(names));
   }

   private static Method findMethodByNames(Class<?> type, String[] names, int parameterCount) throws NoSuchMethodException {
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

      for (Method method : type.getMethods()) {
         if (method.getParameterCount() == parameterCount) {
            for (String name : names) {
               if (method.getName().equals(name)) {
                  return method;
               }
            }
         }
      }

      throw new NoSuchMethodException(type.getName() + " " + Arrays.toString(names) + "/" + parameterCount);
   }

   private static Method findStaticMethodByNames(Class<?> type, String[] names, int parameterCount) throws NoSuchMethodException {
      for (Method method : type.getDeclaredMethods()) {
         if (Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == parameterCount) {
            for (String name : names) {
               if (method.getName().equals(name)) {
                  method.setAccessible(true);
                  return method;
               }
            }
         }
      }

      throw new NoSuchMethodException(type.getName() + " static " + Arrays.toString(names) + "/" + parameterCount);
   }

   private static Class<?> loadClass(String intermediaryName, String yarnName) throws ClassNotFoundException {
      try {
         return Class.forName(intermediaryName);
      } catch (ClassNotFoundException error) {
         return Class.forName(yarnName);
      }
   }

   private static boolean containsIdentity(List<Object> values, Object target) {
      for (Object element : values) {
         if (element == target) {
            return true;
         }
      }

      return false;
   }

   private static String friendlyItemLabel(String itemId) {
      String path = itemId.contains(":") ? itemId.substring(itemId.indexOf(58) + 1) : itemId;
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

      while (cause instanceof InvocationTargetException) {
         InvocationTargetException wrapped = (InvocationTargetException)cause;
         if (wrapped.getCause() == null) {
            break;
         }

         cause = wrapped.getCause();
      }

      String message = cause.getMessage();
      return message != null && !message.isBlank() ? message : cause.getClass().getSimpleName();
   }

   private record Allocation(String label, TomStorageBridge.StorageSource source, int count) {
   }

   private record MissingItem(int count, String label, String alternatives) {
   }

   private static final class PlaceCursorOp implements TomStorageBridge.TransferOp {
      final Object menu;
      final String itemId;
      final int expectedCount;
      boolean started;
      boolean clickPending;
      int lastCursorCount;
      int waitTicks;

      PlaceCursorOp(Object menu, String itemId, int expectedCount, boolean started) {
         this.menu = menu;
         this.itemId = itemId;
         this.expectedCount = expectedCount;
         this.started = started;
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

   private record PullPacket(Object sync, Object stored, String action, boolean shiftToInventory) implements TomStorageBridge.TransferOp {
   }

   private record Requirement(String itemId, Object item, String label, int count) {
   }

   private static final class StorageSource {
      final Object stored;
      final Object stack;
      final Object item;
      final String itemId;
      final long quantity;
      final int maxStack;
      long allocated;

      StorageSource(Object stored, Object stack, Object item, String itemId, long quantity, int maxStack) {
         this.stored = stored;
         this.stack = stack;
         this.item = item;
         this.itemId = itemId;
         this.quantity = quantity;
         this.maxStack = maxStack;
      }

      long remaining() {
         return Math.max(0L, this.quantity - this.allocated);
      }
   }

   private interface TransferOp {
   }

   private static final class VirtualSlot {
      Object stack;
      int count;
      int max;

      VirtualSlot(Object stack, int count, int max) {
         this.stack = stack;
         this.count = count;
         this.max = Math.max(1, max);
      }
   }
}
