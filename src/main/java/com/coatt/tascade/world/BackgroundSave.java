package com.coatt.tascade.world;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.SaveLevelScreen;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.TranslatableText;

// leaves a finished run's world without waiting for its server, which saves the world as it stops
public final class BackgroundSave {
    private static volatile Thread saving = null;

    private BackgroundSave() {}

    public static void leaveWorld(MinecraftClient client) {
        IntegratedServer server = client.getServer();
        saving = server != null ? server.getThread() : null;
        client.world.disconnect();
        client.disconnect();
    }

    public static boolean running() {
        Thread thread = saving;
        return thread != null && thread.isAlive();
    }

    public static void finish() {
        Thread thread = saving;
        if (thread == null) return;
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // two servers at once would share the mod's world state
    public static void finishBeforeNewWorld(MinecraftClient client) {
        if (!running()) return;
        client.method_29970(new SaveLevelScreen(new TranslatableText("menu.savingLevel")));
        finish();
    }
}
