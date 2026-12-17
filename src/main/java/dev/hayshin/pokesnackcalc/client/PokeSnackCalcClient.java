package dev.hayshin.pokesnackcalc.client;

import dev.hayshin.pokesnackcalc.calc.Seasoning;
import java.util.Locale;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.util.Identifier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.EndTick;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterInit;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil.Type;

public final class PokeSnackCalcClient implements ClientModInitializer {
   private static KeyBinding openCalculatorKey;

   @Override
   public void onInitializeClient() {
      LegacyConfigMigration.run();
      // Ingredient names follow the game language, e.g. item.cobblemon.kelpsy_berry.
      Seasoning.setItemNameResolver(itemId -> {
         Identifier id = Identifier.tryParse(itemId);
         String key = id == null ? null : "item." + id.getNamespace() + "." + id.getPath().replace('/', '.');
         return key != null && I18n.hasTranslation(key) ? I18n.translate(key) : null;
      });
      registerPotButton();
      registerOpenKey();
      PerformanceWarmup.start();
   }

   private static void registerOpenKey() {
      openCalculatorKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.pokesnack_calculator.open", Type.KEYSYM, 75, "category.pokesnack_calculator"));
      ClientTickEvents.END_CLIENT_TICK.register((EndTick)client -> {
         PerformanceWarmup.tick();
         TomStorageBridge.tick(client);

         while (openCalculatorKey.wasPressed()) {
            if (client.world != null) {
               if (client.currentScreen instanceof SnackCalculatorScreen snackScreen) {
                  if (!snackScreen.isTypingInSearch()) {
                     snackScreen.close();
                  }
               } else if (client.currentScreen == null) {
                  client.setScreen(new SnackCalculatorScreen(null));
               }
            }
         }
      });
   }

   private static void registerPotButton() {
      ScreenEvents.AFTER_INIT.register((AfterInit)(client, screen, scaledWidth, scaledHeight) -> {
         if (TomStorageBridge.isTomTerminalScreen(screen)) {
            // Key bindings don't fire while a screen is open, so the open key is checked on the terminal itself.
            // Opening from the terminal lets the calculator read and pull from that storage network.
            ScreenKeyboardEvents.afterKeyPress(screen).register((terminal, key, scancode, modifiers) -> {
               if (openCalculatorKey.matchesKey(key, scancode) && !isTypingInTextField(terminal)) {
                  client.setScreen(new SnackCalculatorScreen(terminal));
               }
            });
         }

         if (isCobblemonPotScreen(screen)) {
            int y = Math.max(6, scaledHeight / 2 - 84);
            PokeSnackIconButton calculatorButton = new PokeSnackIconButton(
               4, y, button -> client.setScreen(new SnackCalculatorScreen(screen))
            );
            Screens.getButtons(screen).add(calculatorButton);
            calculatorButton.anchorRightOf(screen, scaledWidth);
         }
      });
   }

   private static boolean isTypingInTextField(Screen screen) {
      return screen.getFocused() instanceof TextFieldWidget field && field.isFocused();
   }

   private static boolean isCobblemonPotScreen(Screen screen) {
      String className = screen.getClass().getName().toLowerCase(Locale.ROOT);
      String title = screen.getTitle().getString().toLowerCase(Locale.ROOT);
      return !className.contains("cobblemon")
         ? false
         : className.contains("campfirepot")
            || className.contains("cookingpot")
            || className.contains("campfire") && className.contains("screen")
            || className.contains("cooking") && className.contains("screen")
            || title.contains("campfire pot")
            || title.contains("cooking pot");
   }

   public static boolean matchesOpenCalculatorKey(int keyCode, int scanCode) {
      return openCalculatorKey != null && openCalculatorKey.matchesKey(keyCode, scanCode);
   }
}
