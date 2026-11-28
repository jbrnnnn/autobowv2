package com.autobow;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AutoBowClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("autobow");
    public static KeyBinding toggleKey, guiKey;
    private static KeyBinding.Category category;

    @Override
    public void onInitializeClient() {
        AutoBowConfig.get();

        category = KeyBinding.Category.create(Identifier.of("autobow", "main"));
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autobow.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, category));
        guiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autobow.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (toggleKey.wasPressed()) {
                AutoBowConfig cfg = AutoBowConfig.get();
                cfg.enabled = !cfg.enabled;
                cfg.save();
                if (mc.player != null) {
                    mc.player.sendMessage(Text.literal("Auto Bow: ").formatted(Formatting.GRAY)
                            .append(Text.literal(cfg.enabled ? "AKTIF" : "NONAKTIF")
                                    .formatted(cfg.enabled ? Formatting.GREEN : Formatting.RED, Formatting.BOLD)), true);
                }
            }
            while (guiKey.wasPressed()) {
                mc.setScreen(new AutoBowScreen(mc.currentScreen));
            }
            AutoBowController.tick(mc);
        });

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.of("autobow", "hud"), AutoBowHud::render);
    }
}
