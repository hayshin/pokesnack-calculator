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

   public static boolean isTomTerminalScreen(Object value) {
      if (value == null) {
         return false;
      }

      for (Class type = value.getClass(); type != null; type = type.getSuperclass()) {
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

   public static void installTerminalOpenButton(Object value, Object value2, int number, int number2) {
      if (isTomTerminalScreen(value2)) {
         try {
            int intFieldAny = intFieldAny(value2, number / 2 - 97, "field_2776", "x");
            int intFieldAny2 = intFieldAny(value2, number2 / 2 - 101, "field_2800", "y");
            int intFieldAny3 = intFieldAny(value2, 194, "field_2792", "backgroundWidth");
            int max2 = Math.max(4, Math.min(number - 24, intFieldAny + intFieldAny3 + 4));
            int max3 = Math.max(4, Math.min(number2 - 24, intFieldAny2 + 4));
            Class type = Class.forName("dev.hayshin.pokesnackcalc.client.PokeSnackIconButton");
            Constructor constructor = Arrays.stream(type.getConstructors()).filter(item2 -> item2.getParameterCount() == 3).findFirst().orElseThrow();
            Class type2 = constructor.getParameterTypes()[2];
            Object actionProxy = actionProxy(type2, () -> openCalculator(value, value2));
            Object value3 = constructor.newInstance(max2, max3, actionProxy);
            Method method = Arrays.stream(type.getMethods())
               .filter(item2 -> item2.getName().equals("anchorRightOf") && item2.getParameterCount() == 2)
               .findFirst()
               .orElseThrow();
            addDrawableChild(value2, value3);
            method.invoke(value3, value2, number);
         } catch (Throwable error) {
         }
      }
   }

   public static void installCalculatorButtons(Object value) {
      if (value != null) {
         try {
            int intFieldAny = intFieldAny(value, 0, "rightPanelX");
            int number = intFieldAny(value, 250, "rightPanelWidth");
            int intFieldAny2 = intFieldAny(value, 24, "uiTop");
            int number2 = intFieldAny2 + 36;
            int max2 = Math.max(125, Math.min(190, number - 138));
            int value2 = intFieldAny + 20 + max2 + 20;
            int max3 = Math.max(105, number - max2 - 20 - 26);
            Object makeButton = makeButton("Clear inputs", value2, number2 + 28, max3, 20, () -> clearInputs(value));
            setTooltip(makeButton, "Clear all seasonings and the selected biome");
            addDrawableChild(value, makeButton);
            Object objectFieldAny = objectFieldAny(value, "parent");
            if (!isTomTerminalScreen(objectFieldAny)) {
               return;
            }

            int intFieldAny3 = intFieldAny(value, 0, "resultsY");
            int number3 = intFieldAny(value, 100, "resultsHeight");
            int value3 = Math.max(72, number3 - 26);
            setFieldAny(value, value3, "resultsHeight");
            int number4 = intFieldAny3 + value3 + 8;
            int max4 = Math.max(200, number - 24);
            int value4 = Math.max(104, Math.min(130, max4 / 2));
            Object makeButton2 = makeButton("Pull ingredients", intFieldAny + 12, number4, value4, 20, () -> beginPull(value));
            setTooltip(makeButton2, "Pull PokéSnack ingredients from this Tom's storage network");
            addDrawableChild(value, makeButton2);
            int number5 = intFieldAny + 12 + value4 + 8;
            int max5 = Math.max(92, intFieldAny + number - 12 - number5);
            Object makeCheckbox = makeCheckbox(value, "Pull full recipe", number5, number4, max5, pullFullRecipeAmount, item2 -> pullFullRecipeAmount = item2);
            setTooltip(makeCheckbox, "When checked, pull a complete additional recipe batch instead of only topping up what your inventory is missing");
            addDrawableChild(value, makeCheckbox);
         } catch (Throwable error) {
            setStatus(value, "Could not initialize Tom's storage integration: " + shortError(error));
         }
      }
   }

   public static void tick(Object value) {
      if (!PENDING.isEmpty()) {
         try {
            int number = 0;

            while (number < 8) {
               TomStorageBridge.TransferOp transferOp = PENDING.peek();
               if (transferOp == null) {
                  break;
               }

               if (transferOp instanceof TomStorageBridge.PullPacket pullPacket) {
                  sendPull(pullPacket);
                  PENDING.poll();
                  number++;
                  sentPackets++;
               } else {
                  if (!(transferOp instanceof TomStorageBridge.PlaceCursorOp placeCursorOp)) {
                     throw new IllegalStateException("Unknown Tom's transfer operation");
                  }

                  TomStorageBridge.PlaceResult placeCursorInMainInventory = placeCursorInMainInventory(placeCursorOp);
                  if (placeCursorInMainInventory == TomStorageBridge.PlaceResult.WAITING) {
                     break;
                  }

                  if (placeCursorInMainInventory != TomStorageBridge.PlaceResult.DONE) {
                     throw new IllegalStateException("Could not place pulled ingredients into the main inventory");
                  }

                  PENDING.poll();
                  number++;
                  sentPackets++;
               }
            }

            if (transferOwner != null && transferPackets > 0 && !PENDING.isEmpty()) {
               setStatus(transferOwner, "Pulling PokéSnack ingredients from Tom's storage… " + sentPackets + "/" + transferPackets + " transfer step(s)");
            }

            if (PENDING.isEmpty() && transferOwner != null) {
               if (!expectedDeliveriesArrived()) {
                  transferDeliveryWaitTicks++;
                  if (transferDeliveryWaitTicks % 20 == 0) {
                     setStatus(transferOwner, "Waiting for Tom's storage to finish delivering ingredients…");
                  }

                  return;
               }

               if (transferHadMissing) {
                  setStatus(transferOwner, "Pulled everything available. Missing items are listed in chat.");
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

   public static void clearInputs(Object value) {
      try {
         Field field = findField(value.getClass(), "selected");
         field.setAccessible(true);
         if (field.get(value) instanceof Object[] values) {
            Class type = Class.forName("dev.hayshin.pokesnackcalc.calc.Seasoning");
            Object value2 = type.getField("NONE").get(null);
            Arrays.fill(values, value2);
         }

         setFieldAny(value, null, "selectedBiomeId");
         setStatus(value, "Cleared seasonings and biome.");
         invokeNoArg(value, "refreshButtonLabels");
         invokeNoArg(value, "saveRememberedState");
      } catch (Throwable error) {
         setStatus(value, "Could not clear inputs: " + shortError(error));
      }
   }

   public static void beginPull(Object value) {
      if (value != null) {
         if (PENDING.isEmpty() && transferOwner == null) {
            try {
               Object objectFieldAny = objectFieldAny(value, "parent");
               if (!isTomTerminalScreen(objectFieldAny)) {
                  setStatus(value, "Open PokeSnack Calculator from a Tom's Storage Terminal to pull ingredients.");
                  return;
               }

               Object terminalMenu = terminalMenu(objectFieldAny);
               if (terminalMenu == null) {
                  throw new IllegalStateException("Tom's terminal menu is unavailable");
               }

               Boolean booleanFieldAny = booleanFieldAny(terminalMenu, "itemsLoaded");
               if (booleanFieldAny != null && !booleanFieldAny) {
                  setStatus(value, "Tom's storage is still syncing. Try again in a moment.");
                  return;
               }

               Object minecraftClient = minecraftClient();
               Object clientPlayer = clientPlayer(minecraftClient);
               if (minecraftClient == null || clientPlayer == null || clientInteractionManager(minecraftClient) == null) {
                  setStatus(value, "Join a world/server first.");
                  return;
               }

               Object handlerCursorStack = handlerCursorStack(terminalMenu);
               if (handlerCursorStack == null || !isEmptyStack(handlerCursorStack)) {
                  setStatus(value, "Put down the item on your cursor before pulling ingredients.");
                  return;
               }

               Object value2 = publicOrDeclaredField(terminalMenu, "sync").get(terminalMenu);
               if (value2 == null) {
                  throw new IllegalStateException("Tom's terminal sync is unavailable");
               }

               List list = (List)value2.getClass().getMethod("getAsList").invoke(value2);
               List storageSources = readStorageSources(list);
               List playerMainInventory = playerMainInventory(terminalMenu);
               int number = Math.max(1, intFieldAny(value, 1, "giveAmount"));
               boolean flag = pullFullRecipeAmount;
               Map<String, TomStorageBridge.Requirement> requirementByKey = new LinkedHashMap<>();
               addExact(requirementByKey, "minecraft:honey_bottle", "Honey Bottle", 2 * number);
               addExact(requirementByKey, "cobblemon:vivichoke", "Vivichoke", number);
               addExact(requirementByKey, "cobblemon:hearty_grains", "Hearty Grains", 3 * number);
               if (objectFieldAny(value, "selected") instanceof Object[] values) {
                  for (Object value4 : values) {
                     if (value4 != null && !value4.toString().equals("NONE")) {
                        Method method = value4.getClass().getMethod("itemId");
                        String text = (String)method.invoke(value4);
                        if (text != null && !text.isBlank()) {
                           String friendlyItemLabel = friendlyItemLabel(text);
                           addExact(requirementByKey, text, friendlyItemLabel, number);
                        }
                     }
                  }
               }

               int number2 = 3 * number;
               List<String> discoverItemTagValues = discoverItemTagValues("c:drinks/milk", MILK_FALLBACK_IDS);
               List<TomStorageBridge.Allocation> allocations = new ArrayList<>();
               List<TomStorageBridge.MissingItem> missingItems = new ArrayList<>();
               int number3 = flag ? 0 : countInventoryAnyIds(playerMainInventory, discoverItemTagValues);
               int value3 = flag ? number2 : Math.max(0, number2 - number3);
               if (value3 > 0) {
                  int allocateAlternativeIds = allocateAlternativeIds("Milk", discoverItemTagValues, value3, storageSources, allocations);
                  if (allocateAlternativeIds > 0) {
                     String text = discoverItemTagValues.stream()
                        .map(TomStorageBridge::friendlyItemLabel)
                        .distinct()
                        .reduce((item2, item3) -> item2 + " or " + item3)
                        .orElse("Milk");
                     missingItems.add(new TomStorageBridge.MissingItem(allocateAlternativeIds, "Milk", text));
                  }
               }

               for (TomStorageBridge.Requirement requirement : requirementByKey.values()) {
                  int number4 = flag ? 0 : countInventoryId(playerMainInventory, requirement.itemId);
                  int value4 = flag ? requirement.count : Math.max(0, requirement.count - number4);
                  if (value4 > 0) {
                     int allocateExact = allocateExact(requirement, value4, storageSources, allocations);
                     if (allocateExact > 0) {
                        missingItems.add(new TomStorageBridge.MissingItem(allocateExact, requirement.label, null));
                     }
                  }
               }

               if (!missingItems.isEmpty()) {
                  sendMissingChat(number, missingItems, flag);
               }

               int total = allocations.stream().mapToInt(allocation -> allocation.count).sum();
               if (total == 0) {
                  if (missingItems.isEmpty()) {
                     setStatus(
                        value,
                        flag
                           ? "No additional recipe ingredients were available to pull from Tom's storage."
                           : "You already have all ingredients for " + number + " PokéSnack" + (number == 1 ? "" : "s") + " in your inventory."
                     );
                  } else {
                     setStatus(value, "Nothing available to pull. Missing items are listed in chat.");
                     closeCalculatorToWorld();
                  }

                  return;
               }

               if (!inventoryCanFit(playerMainInventory, allocations)) {
                  setStatus(value, "Not enough main-inventory space for the available PokéSnack ingredients. Nothing was pulled.");
                  sendInventoryFullChat();
                  return;
               }

               List<TomStorageBridge.TransferOp> packets = buildPackets(value2, terminalMenu, allocations);
               if (packets.isEmpty()) {
                  setStatus(value, "No Tom's storage transfers were required.");
                  return;
               }

               transferExpectedInventory.clear();
               Map<String, Integer> numberByKey = new LinkedHashMap<>();

               for (TomStorageBridge.Allocation allocation : allocations) {
                  numberByKey.merge(allocation.source.itemId, allocation.count, Integer::sum);
               }

               for (Entry<String, Integer> entry : numberByKey.entrySet()) {
                  int countInventoryId = countInventoryId(playerMainInventory, entry.getKey());
                  transferExpectedInventory.put(entry.getKey(), countInventoryId + entry.getValue());
               }

               PENDING.addAll(packets);
               transferOwner = value;
               transferMenu = terminalMenu;
               transferItems = total;
               transferPackets = packets.size();
               sentPackets = 0;
               transferDeliveryWaitTicks = 0;
               transferSummary = summarizeAllocations(allocations);
               transferHadMissing = !missingItems.isEmpty();
               setStatus(
                  value,
                  transferHadMissing
                     ? (
                        flag
                           ? "Pulling the available part of a full additional recipe batch… Missing items are listed in chat."
                           : "Pulling everything available from Tom's storage… Missing items are listed in chat."
                     )
                     : (
                        flag
                           ? "Pulling a full additional " + number + "-PokéSnack recipe batch: " + transferSummary
                           : "Pulling " + total + " ingredient item" + (total == 1 ? "" : "s") + " from Tom's storage: " + transferSummary
                     )
               );
            } catch (Throwable error) {
               PENDING.clear();
               resetTransferState();
               setStatus(value, "Could not pull from Tom's storage: " + shortError(error));
            }
         } else {
            setStatus(value, "A Tom's storage ingredient transfer is already in progress.");
         }
      }
   }

   private static void openCalculator(Object value, Object value2) {
      try {
         Class type = Class.forName("dev.hayshin.pokesnackcalc.client.SnackCalculatorScreen");
         Constructor constructor = Arrays.stream(type.getConstructors())
            .filter(item2 -> item2.getParameterCount() == 1 && item2.getParameterTypes()[0].isAssignableFrom(value2.getClass()))
            .findFirst()
            .orElseGet(() -> Arrays.stream(type.getConstructors()).filter(item2 -> item2.getParameterCount() == 1).findFirst().orElse(null));
         if (constructor == null) {
            throw new NoSuchMethodException("SnackCalculatorScreen(Screen)");
         }

         Object value3 = constructor.newInstance(value2);
         Method methodByNames = findMethodByNames(value.getClass(), new String[]{"method_1507", "setScreen"}, 1);
         methodByNames.invoke(value, value3);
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

   private static List<TomStorageBridge.StorageSource> readStorageSources(List<?> values) throws Exception {
      ArrayList arrayList = new ArrayList();
      if (values == null) {
         return arrayList;
      }

      for (Object value : values) {
         if (value != null) {
            Object value2 = value.getClass().getMethod("getStack").invoke(value);
            long longValue = ((Number)value.getClass().getMethod("getQuantity").invoke(value)).longValue();
            if (value2 != null && longValue > 0L) {
               Object itemOf = itemOf(value2);
               String registryItemId = registryItemId(itemOf);
               int intValue = ((Number)value.getClass().getMethod("getMaxStackSize").invoke(value)).intValue();
               arrayList.add(new TomStorageBridge.StorageSource(value, value2, itemOf, registryItemId, longValue, Math.max(1, intValue)));
            }
         }
      }

      return arrayList;
   }

   private static List<Object> playerMainInventory(Object value) throws Exception {
      Field field = findField(value.getClass(), "pinv");
      field.setAccessible(true);
      Object value2 = field.get(value);
      if (value2 == null) {
         throw new IllegalStateException("Player inventory is unavailable");
      }

      for (Class type = value2.getClass(); type != null; type = type.getSuperclass()) {
         for (Field field2 : type.getDeclaredFields()) {
            field2.setAccessible(true);

            Object value3;
            try {
               value3 = field2.get(value2);
            } catch (Throwable error) {
               continue;
            }

            if (value3 instanceof List list && list.size() == 36) {
               return new ArrayList<>(list);
            }
         }
      }

      throw new IllegalStateException("Could not inspect the 36-slot player inventory");
   }

   private static int allocateAlternativeIds(
      String text, List<String> texts, int number, List<TomStorageBridge.StorageSource> storageSources, List<TomStorageBridge.Allocation> allocations
   ) {
      Set<String> value = new LinkedHashSet<>(texts);
      List<TomStorageBridge.StorageSource> storageSources2 = storageSources.stream()
         .filter(storageSource -> storageSource.itemId != null && value.contains(storageSource.itemId))
         .sorted(
            Comparator.<TomStorageBridge.StorageSource>comparingInt(value2 -> "cobblemon:moomoo_milk".equals(value2.itemId) ? 0 : 1)
               .thenComparing(Comparator.<TomStorageBridge.StorageSource>comparingInt(value2 -> value2.maxStack).reversed())
               .thenComparing(Comparator.<TomStorageBridge.StorageSource>comparingLong(item2 -> item2.quantity).reversed())
         )
         .toList();
      int number2 = number;

      for (TomStorageBridge.StorageSource storageSource : storageSources2) {
         if (number2 <= 0) {
            break;
         }

         int min = (int)Math.min(number2, storageSource.remaining());
         if (min > 0) {
            allocations.add(new TomStorageBridge.Allocation(text, storageSource, min));
            storageSource.allocated += min;
            number2 -= min;
         }
      }

      return number2;
   }

   private static int allocateExact(
      TomStorageBridge.Requirement requirement, int number, List<TomStorageBridge.StorageSource> storageSources, List<TomStorageBridge.Allocation> allocations
   ) {
      int value = number;

      for (TomStorageBridge.StorageSource storageSource : storageSources) {
         if (value <= 0) {
            break;
         }

         if (storageSource.itemId != null && storageSource.itemId.equals(requirement.itemId)) {
            int min = (int)Math.min(value, storageSource.remaining());
            if (min > 0) {
               allocations.add(new TomStorageBridge.Allocation(requirement.label, storageSource, min));
               storageSource.allocated += min;
               value -= min;
            }
         }
      }

      return value;
   }

   private static boolean inventoryCanFit(List<Object> values, List<TomStorageBridge.Allocation> allocations) throws Exception {
      List<TomStorageBridge.VirtualSlot> virtualSlots = new ArrayList<>(36);

      for (Object value : values) {
         if (value != null && !isEmptyStack(value)) {
            virtualSlots.add(new TomStorageBridge.VirtualSlot(value, stackCount(value), stackMax(value)));
         } else {
            virtualSlots.add(new TomStorageBridge.VirtualSlot(null, 0, 64));
         }
      }

      for (TomStorageBridge.Allocation allocation : allocations) {
         int number = allocation.count;
         Object value = allocation.source.stack;

         for (TomStorageBridge.VirtualSlot virtualSlot : virtualSlots) {
            if (number <= 0) {
               break;
            }

            if (virtualSlot.stack != null && virtualSlot.count < virtualSlot.max && stacksCompatible(virtualSlot.stack, value)) {
               int min = Math.min(number, virtualSlot.max - virtualSlot.count);
               virtualSlot.count += min;
               number -= min;
            }
         }

         while (number > 0) {
            TomStorageBridge.VirtualSlot virtualSlot = virtualSlots.stream().filter(virtualSlot2 -> virtualSlot2.stack == null).findFirst().orElse(null);
            if (virtualSlot == null) {
               return false;
            }

            int maxStack2 = allocation.source.maxStack;
            int min = Math.min(number, maxStack2);
            virtualSlot.stack = value;
            virtualSlot.max = maxStack2;
            virtualSlot.count = min;
            number -= min;
         }
      }

      return true;
   }

   private static List<TomStorageBridge.TransferOp> buildPackets(Object value, Object value2, List<TomStorageBridge.Allocation> allocations) {
      ArrayList arrayList = new ArrayList();

      for (TomStorageBridge.Allocation allocation : allocations) {
         long number = allocation.source.quantity;
         int count2 = allocation.count;

         while (count2 > 0) {
            int min = (int)Math.min(allocation.source.maxStack, number);
            if (min > 0 && count2 >= min) {
               arrayList.add(new TomStorageBridge.PullPacket(value, allocation.source.stored, "SHIFT_PULL", true));
               count2 -= min;
               number -= min;
            } else {
               int max2 = Math.max(1, count2);

               for (int i = 0; i < max2; i++) {
                  arrayList.add(new TomStorageBridge.PullPacket(value, allocation.source.stored, "PULL_ONE", false));
               }

               arrayList.add(new TomStorageBridge.PlaceCursorOp(value2, allocation.source.itemId, max2, false));
               count2 = 0;
               number = Math.max(0L, number - max2);
            }
         }
      }

      return arrayList;
   }

   private static void sendPull(TomStorageBridge.PullPacket pullPacket) throws Exception {
      Class type = Class.forName("com.tom.storagemod.util.TerminalSyncManager$SlotAction");
      Enum value = Enum.valueOf(type.asSubclass(Enum.class), pullPacket.action);
      Method method = Arrays.stream(pullPacket.sync.getClass().getMethods())
         .filter(item2 -> item2.getName().equals("sendInteract") && item2.getParameterCount() == 3)
         .findFirst()
         .orElseThrow();
      method.invoke(pullPacket.sync, pullPacket.stored, value, pullPacket.shiftToInventory);
   }

   private static TomStorageBridge.PlaceResult placeCursorInMainInventory(TomStorageBridge.PlaceCursorOp placeCursorOp) throws Exception {
      Object handlerCursorStack = handlerCursorStack(placeCursorOp.menu);
      if (handlerCursorStack == null) {
         return TomStorageBridge.PlaceResult.ERROR;
      }

      if (!placeCursorOp.started) {
         if (isEmptyStack(handlerCursorStack)) {
            return placeCursorOp.bumpWait() ? TomStorageBridge.PlaceResult.WAITING : TomStorageBridge.PlaceResult.ERROR;
         }

         String text = registryItemId(itemOf(handlerCursorStack));
         if (!placeCursorOp.itemId.equals(text)) {
            return TomStorageBridge.PlaceResult.ERROR;
         }

         if (stackCount(handlerCursorStack) < placeCursorOp.expectedCount) {
            return placeCursorOp.bumpWait() ? TomStorageBridge.PlaceResult.WAITING : TomStorageBridge.PlaceResult.ERROR;
         }

         placeCursorOp.started = true;
         placeCursorOp.waitTicks = 0;
      }

      if (isEmptyStack(handlerCursorStack)) {
         return TomStorageBridge.PlaceResult.DONE;
      }

      String registryItemId = registryItemId(itemOf(handlerCursorStack));
      if (!placeCursorOp.itemId.equals(registryItemId)) {
         return TomStorageBridge.PlaceResult.ERROR;
      }

      int stackCount = stackCount(handlerCursorStack);
      if (placeCursorOp.clickPending) {
         if (stackCount >= placeCursorOp.lastCursorCount) {
            return placeCursorOp.bumpWait() ? TomStorageBridge.PlaceResult.WAITING : TomStorageBridge.PlaceResult.ERROR;
         }

         placeCursorOp.clickPending = false;
         placeCursorOp.waitTicks = 0;
         if (stackCount <= 0 || isEmptyStack(handlerCursorStack)) {
            return TomStorageBridge.PlaceResult.DONE;
         }
      }

      int mainInventoryDestination = findMainInventoryDestination(placeCursorOp.menu, handlerCursorStack);
      if (mainInventoryDestination < 0) {
         return TomStorageBridge.PlaceResult.ERROR;
      }

      placeCursorOp.lastCursorCount = stackCount;
      clickMenuSlot(placeCursorOp.menu, mainInventoryDestination);
      placeCursorOp.clickPending = true;
      return TomStorageBridge.PlaceResult.WAITING;
   }

   private static int findMainInventoryDestination(Object value, Object value2) throws Exception {
      int intFieldAny = intFieldAny(value, -1, "playerSlotsStart");
      if (intFieldAny < 0) {
         return -1;
      } else {
         Field field = findField(value.getClass(), "field_7761", "slots");
         field.setAccessible(true);
         if (!(field.get(value) instanceof List list)) {
            return -1;
         } else {
            int number = intFieldAny + 1;
            int min = Math.min(list.size(), number + 36);

            for (int i = number; i < min; i++) {
               Object slotStack = slotStack(list.get(i));
               if (slotStack != null && !isEmptyStack(slotStack) && stacksCompatible(slotStack, value2) && stackCount(slotStack) < stackMax(slotStack)) {
                  return i;
               }
            }

            for (int i = number; i < min; i++) {
               Object slotStack = slotStack(list.get(i));
               if (slotStack == null || isEmptyStack(slotStack)) {
                  return i;
               }
            }

            return -1;
         }
      }
   }

   private static Object slotStack(Object value) throws Exception {
      if (value == null) {
         return null;
      }

      Method methodByNames = findMethodByNames(value.getClass(), new String[]{"method_7677", "getStack"}, 0);
      return methodByNames.invoke(value);
   }

   private static void clickMenuSlot(Object value, int number) throws Exception {
      Object minecraftClient = minecraftClient();
      Object clientPlayer = clientPlayer(minecraftClient);
      Object clientInteractionManager = clientInteractionManager(minecraftClient);
      if (minecraftClient != null && clientPlayer != null && clientInteractionManager != null) {
         int intFieldAny = intFieldAny(value, -1, "field_7763", "syncId");
         if (intFieldAny < 0) {
            throw new IllegalStateException("Tom's terminal sync id unavailable");
         }

         Class type = loadClass("net.minecraft.class_1713", "net.minecraft.screen.slot.SlotActionType");
         Enum enum2 = Enum.valueOf(type.asSubclass(Enum.class), "PICKUP");
         Method method = null;

         for (Class type2 = clientInteractionManager.getClass(); type2 != null && method == null; type2 = type2.getSuperclass()) {
            for (Method method2 : type2.getDeclaredMethods()) {
               Class[] parameterTypes = method2.getParameterTypes();
               if (parameterTypes.length == 5
                  && parameterTypes[0] == int.class
                  && parameterTypes[1] == int.class
                  && parameterTypes[2] == int.class
                  && parameterTypes[3].isInstance(enum2)
                  && parameterTypes[4].isInstance(clientPlayer)) {
                  method2.setAccessible(true);
                  method = method2;
                  break;
               }
            }
         }

         if (method == null) {
            throw new NoSuchMethodException("ClientPlayerInteractionManager.clickSlot");
         }

         method.invoke(clientInteractionManager, intFieldAny, number, 0, enum2, clientPlayer);
      } else {
         throw new IllegalStateException("Client interaction manager unavailable");
      }
   }

   private static Object handlerCursorStack(Object value) throws Exception {
      Method methodByNames = findMethodByNames(value.getClass(), new String[]{"method_34255", "getCursorStack"}, 0);
      return methodByNames.invoke(value);
   }

   private static Object minecraftClient() {
      try {
         Class type = loadClass("net.minecraft.class_310", "net.minecraft.client.MinecraftClient");
         Method staticMethodByNames = findStaticMethodByNames(type, new String[]{"method_1551", "getInstance"}, 0);
         return staticMethodByNames.invoke(null);
      } catch (Throwable error) {
         return null;
      }
   }

   private static Object clientPlayer(Object value) {
      if (value == null) {
         return null;
      }

      try {
         Field field = findField(value.getClass(), "field_1724", "player");
         field.setAccessible(true);
         return field.get(value);
      } catch (Throwable error) {
         return null;
      }
   }

   private static Object clientInteractionManager(Object value) {
      if (value == null) {
         return null;
      }

      try {
         Field field = findField(value.getClass(), "field_1761", "interactionManager");
         field.setAccessible(true);
         return field.get(value);
      } catch (Throwable error) {
         return null;
      }
   }

   private static int countInventoryAnyIds(List<Object> values, List<String> texts) throws Exception {
      HashSet hashSet = new HashSet(texts);
      int number = 0;

      for (Object value : values) {
         if (value != null && !isEmptyStack(value)) {
            String registryItemId = registryItemId(itemOf(value));
            if (registryItemId != null && hashSet.contains(registryItemId)) {
               number += stackCount(value);
            }
         }
      }

      return number;
   }

   private static int countInventoryId(List<Object> values, String text) throws Exception {
      int number = 0;

      for (Object value : values) {
         if (value != null && !isEmptyStack(value) && text.equals(registryItemId(itemOf(value)))) {
            number += stackCount(value);
         }
      }

      return number;
   }

   private static void addExact(Map<String, TomStorageBridge.Requirement> requirementByKey, String text, String value, int number) throws Exception {
      if (number > 0 && text != null && !text.isBlank()) {
         Object item2 = resolveItem(text);
         TomStorageBridge.Requirement requirement = (TomStorageBridge.Requirement)requirementByKey.get(text);
         if (requirement == null) {
            requirementByKey.put(text, new TomStorageBridge.Requirement(text, item2, value, number));
         } else {
            requirementByKey.put(text, new TomStorageBridge.Requirement(text, item2, requirement.label, requirement.count + number));
         }
      }
   }

   private static List<String> discoverItemTagValues(String text, List<String> texts) {
      LinkedHashSet<String> value = new LinkedHashSet<>();
      expandItemTag(text, value, new HashSet<>());
      if (texts != null) {
         value.addAll(texts);
      }

      return List.copyOf(value);
   }

   private static void expandItemTag(String text, LinkedHashSet<String> texts, Set<String> value) {
      if (text != null && value.add(text)) {
         String[] parts = text.split(":", 2);
         if (parts.length == 2) {
            List<String> texts2 = List.of("data/" + parts[0] + "/tags/item/" + parts[1] + ".json", "data/" + parts[0] + "/tags/items/" + parts[1] + ".json");
            ClassLoader classLoader = TomStorageBridge.class.getClassLoader();

            for (String text2 : texts2) {
               try {
                  Enumeration<URL> resources = classLoader.getResources(text2);

                  while (resources.hasMoreElements()) {
                     URL nextElement = resources.nextElement();

                     try (InputStream openStream = nextElement.openStream()) {
                        String lower = new String(openStream.readAllBytes(), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                        Matcher matcher = RESOURCE_ID.matcher(lower);

                        while (matcher.find()) {
                           String group = matcher.group(1);
                           if (group.startsWith("#")) {
                              expandItemTag(group.substring(1), texts, value);
                           } else {
                              texts.add(group);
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

   private static String registryItemId(Object value) {
      if (value == null) {
         return null;
      }

      try {
         Class type = loadClass("net.minecraft.class_7923", "net.minecraft.registry.Registries");
         Field field = findField(type, "field_41178", "ITEM");
         field.setAccessible(true);
         Object value2 = field.get(null);
         Method methodByNames = findMethodByNames(value2.getClass(), new String[]{"method_10221", "getId"}, 1);
         Object value3 = methodByNames.invoke(value2, value);
         return value3 == null ? null : value3.toString();
      } catch (Throwable error) {
         return null;
      }
   }

   private static String summarizeAllocations(List<TomStorageBridge.Allocation> allocations) {
      Map<String, Integer> numberByKey = new LinkedHashMap<>();

      for (TomStorageBridge.Allocation allocation : allocations) {
         String text = allocation.source.itemId == null ? allocation.label : allocation.source.itemId;
         numberByKey.merge(text, allocation.count, Integer::sum);
      }

      List<String> texts = new ArrayList<>();

      for (Entry<String, Integer> entry : numberByKey.entrySet()) {
         texts.add(entry.getValue() + "× " + (entry.getKey().contains(":") ? friendlyItemLabel(entry.getKey()) : entry.getKey()));
      }

      return String.join(", ", texts);
   }

   private static Object resolveItem(String text) throws Exception {
      String[] parts = text.split(":", 2);
      if (parts.length != 2) {
         return null;
      }

      Class type = loadClass("net.minecraft.class_2960", "net.minecraft.util.Identifier");
      Method staticMethodByNames = findStaticMethodByNames(type, new String[]{"method_60655", "of"}, 2);
      Object value = staticMethodByNames.invoke(null, parts[0], parts[1]);
      Class class2 = loadClass("net.minecraft.class_7923", "net.minecraft.registry.Registries");
      Field field = findField(class2, "field_41178", "ITEM");
      field.setAccessible(true);
      Object value2 = field.get(null);
      Method methodByNames = findMethodByNames(value2.getClass(), new String[]{"method_10223", "get"}, 1);
      Object value3 = methodByNames.invoke(value2, value);
      if (value3 == null) {
         return null;
      }

      String text2 = value3.toString();
      return !text2.equals("air") && !text2.endsWith(":air") ? value3 : null;
   }

   private static Object itemOf(Object value) throws Exception {
      return findMethodByNames(value.getClass(), new String[]{"method_7909", "getItem"}, 0).invoke(value);
   }

   private static boolean isEmptyStack(Object value) throws Exception {
      return (Boolean)findMethodByNames(value.getClass(), new String[]{"method_7960", "isEmpty"}, 0).invoke(value);
   }

   private static int stackCount(Object value) throws Exception {
      return ((Number)findMethodByNames(value.getClass(), new String[]{"method_7947", "getCount"}, 0).invoke(value)).intValue();
   }

   private static int stackMax(Object value) throws Exception {
      return ((Number)findMethodByNames(value.getClass(), new String[]{"method_7914", "getMaxCount"}, 0).invoke(value)).intValue();
   }

   private static boolean stacksCompatible(Object value, Object value2) throws Exception {
      Class type = value.getClass();
      Method staticMethodByNames = findStaticMethodByNames(type, new String[]{"method_31577", "areItemsAndComponentsEqual"}, 2);
      return (Boolean)staticMethodByNames.invoke(null, value, value2);
   }

   private static Object terminalMenu(Object value) throws Exception {
      Field field;
      try {
         field = findField(value.getClass(), "field_2797", "handler");
      } catch (NoSuchFieldException error) {
         return null;
      }

      field.setAccessible(true);
      Object value2 = field.get(value);
      if (value2 == null) {
         return null;
      }

      for (Class type = value2.getClass(); type != null; type = type.getSuperclass()) {
         if (type.getName().equals("com.tom.storagemod.menu.StorageTerminalMenu")) {
            return value2;
         }
      }

      return null;
   }

   private static void sendMissingChat(int number, List<TomStorageBridge.MissingItem> missingItems, boolean flag) {
      if (missingItems != null && !missingItems.isEmpty()) {
         try {
            Object coloredText = coloredText("[PokeSnack Calculator] ", "AQUA");
            String text = flag
               ? "Storage is missing for the extra " + number + " PokéSnack" + (number == 1 ? "" : "s") + " batch:"
               : "Still needed for " + number + " PokéSnack" + (number == 1 ? "" : "s") + ":";
            appendText(coloredText, coloredText(text, "RED", "BOLD"));
            sendClientChat(coloredText);

            for (TomStorageBridge.MissingItem missingItem : missingItems) {
               Object value = coloredText("  • ", "DARK_GRAY");
               appendText(value, coloredText(missingItem.count + "× ", "YELLOW", "BOLD"));
               appendText(value, coloredText(missingItem.label, "GOLD"));
               if (missingItem.alternatives != null && !missingItem.alternatives.isBlank() && !missingItem.alternatives.equals(missingItem.label)) {
                  appendText(value, coloredText(" (" + missingItem.alternatives + ")", "GRAY"));
               }

               sendClientChat(value);
            }

            sendClientChat(coloredText("  Everything available will still be pulled from Tom's storage.", "GRAY"));
         } catch (Throwable error) {
         }
      }
   }

   private static void sendInventoryFullChat() {
      try {
         Object coloredText = coloredText("[PokeSnack Calculator] ", "AQUA");
         appendText(coloredText, coloredText("Not enough main-inventory space. ", "RED", "BOLD"));
         appendText(coloredText, coloredText("Nothing was pulled; the offhand is never used as storage space.", "GRAY"));
         sendClientChat(coloredText);
      } catch (Throwable error) {
      }
   }

   private static Object coloredText(String text, String... value) throws Exception {
      Class type = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
      Object value2 = findStaticMethodByNames(type, new String[]{"method_43470", "literal"}, 1).invoke(null, text);
      if (value != null && value.length != 0) {
         Class class2 = loadClass("net.minecraft.class_124", "net.minecraft.util.Formatting");
         Method method = null;
         Method method2 = null;

         for (Class type2 = value2.getClass(); type2 != null && method == null && method2 == null; type2 = type2.getSuperclass()) {
            for (Method method3 : type2.getDeclaredMethods()) {
               if ((method3.getName().equals("method_27692") || method3.getName().equals("formatted")) && method3.getParameterCount() == 1) {
                  Class type3 = method3.getParameterTypes()[0];
                  if (type3 == class2) {
                     method3.setAccessible(true);
                     method = method3;
                     break;
                  }

                  if (type3.isArray() && type3.getComponentType() == class2) {
                     method3.setAccessible(true);
                     method2 = method3;
                  }
               }
            }
         }

         if (method != null) {
            for (String text2 : value) {
               Enum enum2 = Enum.valueOf(class2.asSubclass(Enum.class), text2);
               method.invoke(value2, enum2);
            }
         } else if (method2 != null) {
            Object value3 = Array.newInstance(class2, value.length);

            for (int i = 0; i < value.length; i++) {
               Array.set(value3, i, Enum.valueOf(class2.asSubclass(Enum.class), value[i]));
            }

            method2.invoke(value2, value3);
         }

         return value2;
      } else {
         return value2;
      }
   }

   private static void appendText(Object value, Object value2) throws Exception {
      if (value != null && value2 != null) {
         Method methodByNames = findMethodByNames(value.getClass(), new String[]{"method_10852", "append"}, 1);
         methodByNames.invoke(value, value2);
      }
   }

   private static void sendClientChat(Object value) throws Exception {
      Object minecraftClient = minecraftClient();
      Object clientPlayer = clientPlayer(minecraftClient);
      if (clientPlayer != null && value != null) {
         Class type = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
         Method method = null;

         for (Class type2 = clientPlayer.getClass(); type2 != null && method == null; type2 = type2.getSuperclass()) {
            for (Method method2 : type2.getDeclaredMethods()) {
               Class[] parameterTypes = method2.getParameterTypes();
               if (parameterTypes.length == 2
                  && parameterTypes[1] == boolean.class
                  && parameterTypes[0].isAssignableFrom(type)
                  && (method2.getName().equals("method_7353") || method2.getName().equals("sendMessage"))) {
                  method2.setAccessible(true);
                  method = method2;
                  break;
               }
            }
         }

         if (method == null) {
            for (Method method2 : clientPlayer.getClass().getMethods()) {
               Class[] parameterTypes = method2.getParameterTypes();
               if (parameterTypes.length == 2 && parameterTypes[1] == boolean.class && parameterTypes[0].isInstance(value)) {
                  method = method2;
                  break;
               }
            }
         }

         if (method != null) {
            method.invoke(clientPlayer, value, false);
         }
      }
   }

   private static void clearCursorSafely() {
   }

   private static void closeCalculatorToWorld() {
      try {
         Object minecraftClient = minecraftClient();
         if (minecraftClient == null) {
            return;
         }

         Method methodByNames = findMethodByNames(minecraftClient.getClass(), new String[]{"method_1507", "setScreen"}, 1);
         methodByNames.invoke(minecraftClient, (Object)null);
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

         List playerMainInventory = playerMainInventory(transferMenu);

         for (Entry entry : transferExpectedInventory.entrySet()) {
            if (countInventoryId(playerMainInventory, (String)entry.getKey()) < (Integer)entry.getValue()) {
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

   private static void setStatus(Object value, String text) {
      try {
         setFieldAny(value, text, "statusLine");
      } catch (Throwable error) {
      }
   }

   private static Object makeButton(String text, int number, int value, int number2, int value2, Runnable task) throws Exception {
      Class type = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
      Object value3 = findStaticMethodByNames(type, new String[]{"method_43470", "literal"}, 1).invoke(null, text);
      Class class2 = loadClass("net.minecraft.class_4185", "net.minecraft.client.gui.widget.ButtonWidget");
      Method staticMethodByNames = findStaticMethodByNames(class2, new String[]{"method_46430", "builder"}, 2);
      Class type2 = staticMethodByNames.getParameterTypes()[1];
      Object actionProxy = actionProxy(type2, task);
      Object value4 = staticMethodByNames.invoke(null, value3, actionProxy);
      Method methodByNames = findMethodByNames(value4.getClass(), new String[]{"method_46434", "dimensions"}, 4);
      Object value5 = methodByNames.invoke(value4, number, value, number2, value2);
      return findMethodByNames(value5.getClass(), new String[]{"method_46431", "build"}, 0).invoke(value5);
   }

   private static Object makeCheckbox(Object value, String text, int number, int number2, int value2, boolean flag, Consumer<Boolean> consumer) throws Exception {
      Class type = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
      Object value3 = findStaticMethodByNames(type, new String[]{"method_43470", "literal"}, 1).invoke(null, text);
      Class class2 = loadClass("net.minecraft.class_4286", "net.minecraft.client.gui.widget.CheckboxWidget");
      Class type2 = loadClass("net.minecraft.class_4286$class_8930", "net.minecraft.client.gui.widget.CheckboxWidget$Callback");
      Object newProxyInstance = Proxy.newProxyInstance(
         type2.getClassLoader(),
         new Class[]{type2},
         (item2, item3, item4) -> {
            if (item3.getDeclaringClass() == Object.class) {
               return switch (item3.getName()) {
                  case "toString" -> "PokeSnackCalcCheckboxCallback";
                  case "hashCode" -> System.identityHashCode(item2);
                  case "equals" -> item2 == (item4 == null ? null : item4[0]);
                  default -> null;
               };
            }

            if (item4 != null && item4.length >= 2 && item4[1] instanceof Boolean flag2) {
               consumer.accept(flag2);
            }

            return null;
         }
      );
      Object objectFieldAny = objectFieldAny(value, "field_22793", "textRenderer");
      Constructor constructor = null;

      for (Constructor constructor2 : class2.getDeclaredConstructors()) {
         Class[] parameterTypes = constructor2.getParameterTypes();
         if (parameterTypes.length == 7
            && parameterTypes[0] == int.class
            && parameterTypes[1] == int.class
            && parameterTypes[2] == int.class
            && parameterTypes[5] == boolean.class
            && parameterTypes[6].isAssignableFrom(type2)) {
            constructor = constructor2;
            break;
         }
      }

      if (constructor == null) {
         throw new NoSuchMethodException("CheckboxWidget constructor");
      }

      constructor.setAccessible(true);
      return constructor.newInstance(number, number2, value2, value3, objectFieldAny, flag, newProxyInstance);
   }

   private static void setTooltip(Object value, String text) {
      try {
         Class type = loadClass("net.minecraft.class_2561", "net.minecraft.text.Text");
         Object value2 = findStaticMethodByNames(type, new String[]{"method_43470", "literal"}, 1).invoke(null, text);
         Class class2 = loadClass("net.minecraft.class_7919", "net.minecraft.client.gui.tooltip.Tooltip");
         Object value3 = findStaticMethodByNames(class2, new String[]{"method_47407", "of"}, 1).invoke(null, value2);
         findMethodByNames(value.getClass(), new String[]{"method_47400", "setTooltip"}, 1).invoke(value, value3);
      } catch (Throwable error) {
      }
   }

   private static Object actionProxy(Class<?> type, Runnable task) {
      return Proxy.newProxyInstance(
         type.getClassLoader(),
         new Class[]{type},
         (item2, item3, item4) -> {
            if (item3.getDeclaringClass() == Object.class) {
               return switch (item3.getName()) {
                  case "toString" -> "PokeSnackCalcButtonAction";
                  case "hashCode" -> System.identityHashCode(item2);
                  case "equals" -> item2 == (item4 == null ? null : item4[0]);
                  default -> null;
               };
            }

            task.run();
            return null;
         }
      );
   }

   private static void addDrawableChild(Object value, Object value2) throws Exception {
      Method methodByNames = findMethodByNames(value.getClass(), new String[]{"method_37063", "addDrawableChild"}, 1);
      methodByNames.setAccessible(true);
      methodByNames.invoke(value, value2);
   }

   private static void invokeNoArg(Object value, String text) throws Exception {
      Method methodByNames = findMethodByNames(value.getClass(), new String[]{text}, 0);
      methodByNames.setAccessible(true);
      methodByNames.invoke(value);
   }

   private static Object objectFieldAny(Object value, String... text) throws Exception {
      Field field = findField(value.getClass(), text);
      field.setAccessible(true);
      return field.get(value);
   }

   private static int intFieldAny(Object value, int number, String... text) {
      try {
         Field field = findField(value.getClass(), text);
         field.setAccessible(true);
         return ((Number)field.get(value)).intValue();
      } catch (Throwable error) {
         return number;
      }
   }

   private static Boolean booleanFieldAny(Object value, String... text) {
      try {
         Field field = findField(value.getClass(), text);
         field.setAccessible(true);
         return (Boolean)field.get(value);
      } catch (Throwable error) {
         return null;
      }
   }

   private static Field publicOrDeclaredField(Object value, String... text) throws Exception {
      Field field = findField(value.getClass(), text);
      field.setAccessible(true);
      return field;
   }

   private static void setFieldAny(Object value, Object value2, String... text) throws Exception {
      Field field = findField(value.getClass(), text);
      field.setAccessible(true);
      field.set(value, value2);
   }

   private static Field findField(Class<?> type, String... text) throws NoSuchFieldException {
      for (Class value = type; value != null; value = value.getSuperclass()) {
         for (String text2 : text) {
            try {
               return value.getDeclaredField(text2);
            } catch (NoSuchFieldException error) {
            }
         }
      }

      throw new NoSuchFieldException(Arrays.toString(text));
   }

   private static Method findMethodByNames(Class<?> type, String[] texts, int number) throws NoSuchMethodException {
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

      for (Method method : type.getMethods()) {
         if (method.getParameterCount() == number) {
            for (String text : texts) {
               if (method.getName().equals(text)) {
                  return method;
               }
            }
         }
      }

      throw new NoSuchMethodException(type.getName() + " " + Arrays.toString(texts) + "/" + number);
   }

   private static Method findStaticMethodByNames(Class<?> type, String[] texts, int number) throws NoSuchMethodException {
      for (Method method : type.getDeclaredMethods()) {
         if (Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == number) {
            for (String text : texts) {
               if (method.getName().equals(text)) {
                  method.setAccessible(true);
                  return method;
               }
            }
         }
      }

      throw new NoSuchMethodException(type.getName() + " static " + Arrays.toString(texts) + "/" + number);
   }

   private static Class<?> loadClass(String text, String value) throws ClassNotFoundException {
      try {
         return Class.forName(text);
      } catch (ClassNotFoundException error) {
         return Class.forName(value);
      }
   }

   private static boolean containsIdentity(List<Object> values, Object value) {
      for (Object value2 : values) {
         if (value2 == value) {
            return true;
         }
      }

      return false;
   }

   private static String friendlyItemLabel(String text) {
      String value = text.contains(":") ? text.substring(text.indexOf(58) + 1) : text;
      String[] parts = value.split("_");
      StringBuilder builder = new StringBuilder();

      for (String text2 : parts) {
         if (!text2.isEmpty()) {
            if (!builder.isEmpty()) {
               builder.append(' ');
            }

            builder.append(Character.toUpperCase(text2.charAt(0))).append(text2.substring(1));
         }
      }

      return builder.toString();
   }

   private static String shortError(Throwable error) {
      Throwable value = error;

      while (value instanceof InvocationTargetException) {
         InvocationTargetException error2 = (InvocationTargetException)value;
         if (error2.getCause() == null) {
            break;
         }

         value = error2.getCause();
      }

      String message = value.getMessage();
      return message != null && !message.isBlank() ? message : value.getClass().getSimpleName();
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

      VirtualSlot(Object stack, int count, int number) {
         this.stack = stack;
         this.count = count;
         this.max = Math.max(1, number);
      }
   }
}
