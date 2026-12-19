package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.BiomeCatalog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import net.minecraft.block.Block;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList.Named;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;

/** Item icons for block and fluid selectors, and the drawn fluid source icons that stand in for buckets. */
final class BlockIcons {
   private BlockIcons() {
   }

   /**
    * The blocks (and fluid buckets) that block selectors name, one stack each.
    *
    * @param biomeId when not null, blocks typical of this biome come first
    */
   static List<ItemStack> selectorStacks(List<String> selectors, String biomeId) {
      if (selectors.isEmpty()) {
         return List.of();
      }

      LinkedHashMap<String, Block> blockById = new LinkedHashMap<>();
      LinkedHashSet<String> fluidIds = new LinkedHashSet<>();

      for (String selector : selectors) {
         try {
            String fluidId = fluidSelectorId(selector);
            if (fluidId != null) {
               fluidIds.add(fluidId);
               continue;
            }

            if (selector.startsWith("#")) {
               boolean added = addBlockTag(selector.substring(1), blockById);
               if (!added) {
                  switch (selector) {
                     case "#c:leaves":
                        addBlockTag("minecraft:leaves", blockById);
                        break;
                     case "#c:redstone_ores":
                        addBlockTag("minecraft:redstone_ores", blockById);
                        break;
                     case "#minecraft:mossy_cobblestone":
                        addDirectBlock("minecraft:mossy_cobblestone", blockById);
                        break;
                  }
               }
            } else {
               boolean added = addDirectBlock(selector, blockById);
               if (!added) {
                  switch (selector) {
                     case "minecraft:double_smooth_stone_slab":
                        addDirectBlock("minecraft:smooth_stone_slab", blockById);
                        break;
                     case "minecraft:light_grey_carpet":
                        addDirectBlock("minecraft:light_gray_carpet", blockById);
                        break;
                  }
               }
            }
         } catch (Throwable error) {
         }
      }

      List<Entry<String, Block>> entries = new ArrayList<>(blockById.entrySet());
      if (biomeId != null) {
         entries.sort(Comparator.comparingInt(item -> blockBiomePriority(biomeId, item.getKey())));
      }

      Map<String, ItemStack> stackById = new LinkedHashMap<>();

      for (Entry<String, Block> entry : entries) {
         ItemStack stack = new ItemStack(entry.getValue());
         if (!stack.isEmpty() && stack.getItem() instanceof BlockItem) {
            Identifier id = Registries.ITEM.getId(stack.getItem());
            if (id != null) {
               stackById.putIfAbsent(id.toString(), stack);
            }
         }
      }

      for (String fluid : fluidIds) {
         ItemStack bucket = registeredItemStack(fluid + "_bucket");
         if (!bucket.isEmpty()) {
            stackById.putIfAbsent(fluid + "_bucket", bucket);
         }
      }

      return List.copyOf(stackById.values());
   }

   private static String fluidSelectorId(String selector) {
      if (selector == null || selector.isBlank()) {
         return null;
      }

      String id = selector.trim().toLowerCase(Locale.ROOT);
      if (id.startsWith("#")) {
         id = id.substring(1);
      }

      int index = id.indexOf(58);
      String path = index >= 0 ? id.substring(index + 1) : id;
      if (path.startsWith("flowing_")) {
         path = path.substring("flowing_".length());
      }

      return path.equals("water") || path.equals("lava") ? "minecraft:" + path : null;
   }

   static List<ItemStack> fluidSourceStacks(List<String> fluids) {
      if (fluids != null && !fluids.isEmpty()) {
         LinkedHashMap stackById = new LinkedHashMap();

         for (String fluid : fluids) {
            if (fluid != null && !fluid.isBlank()) {
               String fluidId = fluid.trim().toLowerCase(Locale.ROOT);
               if (fluidId.startsWith("#")) {
                  fluidId = fluidId.substring(1);
               }

               if (!fluidId.contains(":")) {
                  fluidId = "minecraft:" + fluidId;
               }

               int index = fluidId.indexOf(58);
               String namespace = fluidId.substring(0, index);
               String path = fluidId.substring(index + 1);
               if (path.startsWith("flowing_")) {
                  path = path.substring("flowing_".length());
               }

               if (path.equals("water") || path.equals("lava")) {
                  namespace = "minecraft";
               }

               String bucketId = path.endsWith("_bucket") ? namespace + ":" + path : namespace + ":" + path + "_bucket";
               ItemStack bucket = registeredItemStack(bucketId);
               if (!bucket.isEmpty()) {
                  stackById.putIfAbsent(bucketId, bucket);
               } else {
                  Identifier id = Identifier.of(namespace + ":" + path);
                  Block block = Registries.BLOCK.get(id);
                  if (block != null) {
                     ItemStack stack = new ItemStack(block);
                     if (!stack.isEmpty()) {
                        stackById.putIfAbsent(namespace + ":" + path, stack);
                     }
                  }
               }
            }
         }

         return List.copyOf(stackById.values());
      } else {
         return List.of();
      }
   }

   static ItemStack registeredItemStack(String itemId) {
      Identifier id = Identifier.of(itemId);
      Item item = Registries.ITEM.get(id);
      if (item == null) {
         return ItemStack.EMPTY;
      }

      Identifier registeredId = Registries.ITEM.getId(item);
      return id.equals(registeredId) ? new ItemStack(item) : ItemStack.EMPTY;
   }

   private static boolean addBlockTag(String tag, LinkedHashMap<String, Block> blockById) {
      Identifier id = Identifier.of(tag);
      TagKey<Block> tagKey = TagKey.of(RegistryKeys.BLOCK, id);
      Optional<Named<Block>> entryList = Registries.BLOCK.getEntryList(tagKey);
      if (entryList.isEmpty()) {
         return false;
      }

      boolean added = false;

      for (RegistryEntry<Block> registryEntry : entryList.get()) {
         Block block = registryEntry.value();
         Identifier blockId = Registries.BLOCK.getId(block);
         if (blockId != null) {
            blockById.putIfAbsent(blockId.toString(), block);
            added = true;
         }
      }

      return added;
   }

   private static boolean addDirectBlock(String blockId, LinkedHashMap<String, Block> blockById) {
      Identifier id = Identifier.of(blockId);
      Block block = Registries.BLOCK.get(id);
      if (block == null) {
         return false;
      } else {
         Identifier registeredId = Registries.BLOCK.getId(block);
         if (registeredId != null && registeredId.equals(id)) {
            blockById.putIfAbsent(registeredId.toString(), block);
            return true;
         } else {
            return false;
         }
      }
   }

   private static int blockBiomePriority(String selectedBiomeId, String blockId) {
      String biome = ((selectedBiomeId == null ? "" : selectedBiomeId)
            + " "
            + (selectedBiomeId == null ? "" : BiomeCatalog.friendlyName(selectedBiomeId)))
         .toLowerCase(Locale.ROOT);
      String block = blockId == null ? "" : blockId.toLowerCase(Locale.ROOT);
      if (biome.contains("nether")) {
         if (block.contains("netherrack")) {
            return 0;
         }

         if (block.contains("basalt") || block.contains("blackstone")) {
            return 1;
         }
      }

      if (biome.contains("end") && block.contains("end_stone")) {
         return 0;
      }

      if (biome.contains("cave") || biome.contains("underground") || biome.contains("dripstone") || biome.contains("deep")) {
         if (block.endsWith(":stone") || block.contains("deepslate")) {
            return 0;
         }

         if (block.contains("tuff") || block.contains("dripstone")) {
            return 1;
         }
      }

      if (biome.contains("desert") || biome.contains("badlands")) {
         if (block.contains("sand")) {
            return 0;
         }

         if (block.contains("terracotta")) {
            return 1;
         }
      }

      if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice")) {
         if (block.contains("snow")) {
            return 0;
         }

         if (block.contains("ice")) {
            return 1;
         }
      }

      if (biome.contains("beach") || biome.contains("ocean") || biome.contains("river")) {
         if (block.contains("sand")) {
            return 0;
         }

         if (block.contains("gravel") || block.contains("clay")) {
            return 1;
         }
      }

      if (biome.contains("swamp")) {
         if (block.contains("mud") || block.contains("grass_block")) {
            return 0;
         }

         if (block.endsWith(":dirt")) {
            return 1;
         }
      }

      if (biome.contains("plain") || biome.contains("forest") || biome.contains("meadow") || biome.contains("field") || biome.contains("grove")) {
         if (block.contains("grass_block")) {
            return 0;
         }

         if (block.endsWith(":dirt")) {
            return 1;
         }
      }

      return 100;
   }

   /** Up to 48 block icons in a tooltip-like box by the mouse, kept inside a {@code width}×{@code height} screen. */
   static void renderBlockGrid(DrawContext context, List<ItemStack> stacks, int mouseX, int mouseY, int width, int height) {
      int count = Math.min(48, stacks.size());
      if (count > 0) {
         OverlayZ.push(context);

         try {
            int columns = Math.min(8, count);
            int rows = (count + columns - 1) / columns;
            int boxWidth = columns * 18 + 8;
            int boxHeight = rows * 18 + 8;
            int boxX = Math.max(4, Math.min(mouseX + 10, width - boxWidth - 4));
            int boxY = Math.max(4, Math.min(mouseY + 10, height - boxHeight - 4));
            context.fill(boxX - 1, boxY - 1, boxX + boxWidth + 1, boxY + boxHeight + 1, -11513856);
            context.fill(boxX, boxY, boxX + boxWidth, boxY + boxHeight, -15728624);

            for (int i = 0; i < count; i++) {
               int iconX = boxX + 4 + i % columns * 18;
               int iconY = boxY + 4 + i / columns * 18;
               drawIcon(context, stacks.get(i), iconX, iconY);
            }
         } finally {
            OverlayZ.pop(context);
         }
      }
   }

   /** Draws an item, or a fluid source block in place of its bucket. */
   static void drawIcon(DrawContext context, ItemStack stack, int x, int y) {
      String fluidId = fluidIdForSourceIcon(stack);
      if (fluidId != null) {
         renderFluidSourceIcon(context, x, y, fluidId);
      } else {
         context.drawItem(stack, x, y);
      }
   }

   private static String fluidIdForSourceIcon(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         Identifier id = Registries.ITEM.getId(stack.getItem());
         return id != null && id.getPath().endsWith("_bucket") && !id.getPath().equals("bucket")
            ? id.getNamespace() + ":" + id.getPath().substring(0, id.getPath().length() - "_bucket".length())
            : null;
      } else {
         return null;
      }
   }

   private static void renderFluidSourceIcon(DrawContext context, int x, int y, String fluidId) {
      String lowerId = fluidId == null ? "" : fluidId.toLowerCase(Locale.ROOT);
      if (lowerId.endsWith(":water")) {
         renderWaterSourceIcon(context, x, y);
      } else if (lowerId.endsWith(":lava")) {
         renderLavaSourceIcon(context, x, y);
      } else {
         int hash = lowerId.hashCode();
         int red = 72 + (hash >>> 16 & 127);
         int green = 72 + (hash >>> 8 & 127);
         int blue = 72 + (hash & 127);
         int baseColor = 0xFF000000 | red << 16 | green << 8 | blue;
         int highlight = 0xFF000000 | Math.min(255, red + 45) << 16 | Math.min(255, green + 45) << 8 | Math.min(255, blue + 45);
         context.fill(x + 1, y + 3, x + 15, y + 15, -14671840);
         context.fill(x + 2, y + 4, x + 14, y + 14, baseColor);
         context.fill(x + 3, y + 5, x + 10, y + 7, highlight);
         context.fill(x + 5, y + 10, x + 13, y + 12, highlight);
      }
   }

   private static void renderWaterSourceIcon(DrawContext context, int x, int y) {
      context.fill(x + 1, y + 3, x + 15, y + 15, -16175778);
      context.fill(x + 2, y + 4, x + 14, y + 14, -534480696);
      context.fill(x + 2, y + 4, x + 14, y + 7, -263542552);
      context.fill(x + 3, y + 5, x + 8, y + 6, -4133121);
      context.fill(x + 9, y + 7, x + 13, y + 8, -8925185);
      context.fill(x + 3, y + 10, x + 7, y + 11, -11160082);
      context.fill(x + 12, y + 7, x + 14, y + 14, -1072276322);
      context.fill(x + 2, y + 14, x + 14, y + 15, -16375995);
   }

   private static void renderLavaSourceIcon(DrawContext context, int x, int y) {
      context.fill(x + 1, y + 3, x + 15, y + 15, -10873088);
      context.fill(x + 2, y + 4, x + 14, y + 14, -960000);
      context.fill(x + 2, y + 4, x + 14, y + 7, -22528);
      context.fill(x + 3, y + 5, x + 8, y + 6, -154);
      context.fill(x + 9, y + 8, x + 13, y + 10, -12246);
      context.fill(x + 3, y + 11, x + 7, y + 13, -30208);
      context.fill(x + 11, y + 5, x + 13, y + 7, -103);
      context.fill(x + 2, y + 14, x + 14, y + 15, -8773376);
   }
}
