package com.coatt.tascade.replay.gui;

import com.coatt.tascade.replay.play.ReplayPlayer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.AbstractInventoryScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.text.TranslatableText;
import org.lwjgl.glfw.GLFW;

// the runner's inventory, opened by the viewer. only for looking, nothing in it can be moved
public final class ReplayInventoryScreen extends AbstractInventoryScreen<PlayerScreenHandler> {
    private final ReplayPlayer player;
    // null when it was opened straight from the replay
    private final Screen parent;

    public ReplayInventoryScreen(ReplayPlayer player, PlayerEntity camera, Screen parent) {
        super(camera.playerScreenHandler, camera.inventory, new TranslatableText("container.crafting"));
        this.player = player;
        this.parent = parent;
        this.titleX = 97;
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        player.fillInventoryScreen(this.handler);
        this.renderBackground(matrices);
        super.render(matrices, mouseX, mouseY, delta);
        this.drawMouseoverTooltip(matrices, mouseX, mouseY);
    }

    @Override
    protected void drawForeground(MatrixStack matrices, int mouseX, int mouseY) {
        this.textRenderer.draw(matrices, this.title, this.titleX, this.titleY, 0x404040);
    }

    @Override
    protected void drawBackground(MatrixStack matrices, float delta, int mouseX, int mouseY) {
        RenderSystem.color4f(1f, 1f, 1f, 1f);
        this.client.getTextureManager().bindTexture(BACKGROUND_TEXTURE);
        this.drawTexture(matrices, this.x, this.y, 0, 0, this.backgroundWidth, this.backgroundHeight);
        LivingEntity runner = player.runnerEntity();
        if (runner != null) InventoryScreen.drawEntity(this.x + 51, this.y + 75, 30, this.x + 51 - mouseX, this.y + 25 - mouseY, runner);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || this.client.options.keyInventory.matchesKey(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return player.handleKey(keyCode, modifiers, false);
    }

    // vanilla's closes when the player dies
    @Override
    public void tick() {
        // changing dimension replaces the camera, and its inventory with it
        if (this.client.player != null && this.client.player.inventory != this.playerInventory) player.openInventory(parent);
    }

    @Override
    public void onClose() {
        this.client.openScreen(parent);
    }

    // vanilla's drops what the cursor holds
    @Override
    public void removed() {
    }
}
