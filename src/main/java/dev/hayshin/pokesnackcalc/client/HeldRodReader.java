package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.BaitRecipe;
import net.minecraft.client.MinecraftClient;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

/** The Poké Rod the player would fish with: the main hand first, then the hotbar from the left. */
public final class HeldRodReader {
   private HeldRodReader() {
   }

   /** The held rod's id and enchantments, or {@link BaitRecipe.RodSetup#NONE} when no Poké Rod is in reach. */
   public static BaitRecipe.RodSetup read(MinecraftClient client) {
      if (client == null || client.player == null || client.world == null) {
         return BaitRecipe.RodSetup.NONE;
      }

      PlayerInventory inventory = client.player.getInventory();
      ItemStack rod = isPokeRod(client.player.getMainHandStack()) ? client.player.getMainHandStack() : ItemStack.EMPTY;
      for (int slot = 0; rod.isEmpty() && slot < PlayerInventory.getHotbarSize(); slot++) {
         if (isPokeRod(inventory.getStack(slot))) {
            rod = inventory.getStack(slot);
         }
      }

      if (rod.isEmpty()) {
         return BaitRecipe.RodSetup.NONE;
      }

      Registry<Enchantment> enchantments = client.world.getRegistryManager().get(RegistryKeys.ENCHANTMENT);
      return new BaitRecipe.RodSetup(
         Registries.ITEM.getId(rod.getItem()).toString(), level(enchantments, Enchantments.LURE, rod), level(enchantments, Enchantments.LUCK_OF_THE_SEA, rod)
      );
   }

   /** Cobblemon's rods are PokerodItems with ids like {@code cobblemon:poke_rod} and {@code cobblemon:ultra_rod}. */
   static boolean isPokeRod(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      }

      Identifier id = Registries.ITEM.getId(stack.getItem());
      return stack.getItem().getClass().getSimpleName().equals("PokerodItem") || "cobblemon".equals(id.getNamespace()) && id.getPath().endsWith("_rod");
   }

   private static int level(Registry<Enchantment> enchantments, RegistryKey<Enchantment> key, ItemStack stack) {
      return enchantments.getEntry(key).map(entry -> EnchantmentHelper.getLevel(entry, stack)).orElse(0);
   }
}
