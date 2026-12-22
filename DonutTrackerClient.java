package com.donuttracker;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class DonutTrackerClient implements ClientModInitializer {
    public static KeyBinding openKey;

    @Override
    public void onInitializeClient() {
        Config.load();

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.donuttracker.open",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                KeyBinding.Category.create(Identifier.of("donuttracker", "main"))));

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.of("donuttracker", "overlay"),
                HudRenderer::render);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new MainScreen(null));
                }
            }
            Tracker.tick(client);
        });

        // Server/plugin messages (e.g. the reply to /bal) arrive as "game" messages.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) Tracker.onChat(message);
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Tracker.onJoin());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Tracker.onDisconnect());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> Tracker.onShutdown());
    }
}
