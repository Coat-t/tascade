package com.coatt.tascade.replay.gui;

import com.coatt.tascade.Main;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

import java.util.Locale;

// textures/gui/icon/<name>.png, drawn 1:1 so the pixels stay even
public enum Icon {
    PREVIOUS(8), REWIND(12), BACK(7), PLAY(6), PAUSE(7), FORWARD(7), FAST_FORWARD(12), NEXT(8),
    MINUS(9), PLUS(9), EYE(9), CAMERA(9), SETTINGS(9), GHOST(9), CLOCK(9), CHEVRON_DOWN(9), CHEVRON_UP(9),
    RACE_START(9), ENTER_NETHER(9), ENTER_BASTION(9), ENTER_FORTRESS(9), BLAZE_ROD(9),
    FINDING_STRONGHOLD(9), ENTER_STRONGHOLD(9), ENTER_END(9), DEATH(9), RESET(9);

    public static final int HEIGHT = 9;

    public final int width;
    private final Identifier texture;

    Icon(int width) {
        this.width = width;
        this.texture = Main.id("textures/gui/icon/" + name().toLowerCase(Locale.ROOT) + ".png");
    }

    // for a split or goal, null when it has no icon
    public static Icon of(String name) {
        switch (name) {
            case "enter_nether": return ENTER_NETHER;
            case "enter_bastion": return ENTER_BASTION;
            case "enter_fortress": return ENTER_FORTRESS;
            case "blaze_rod": return BLAZE_ROD;
            case "finding_stronghold": return FINDING_STRONGHOLD;
            case "enter_stronghold": return ENTER_STRONGHOLD;
            case "enter_end": return ENTER_END;
            default: return null;
        }
    }

    public void draw(MatrixStack matrices, int x, int y) {
        draw(matrices, x, y, 1f);
    }

    public void draw(MatrixStack matrices, int x, int y, float brightness) {
        MinecraftClient.getInstance().getTextureManager().bindTexture(texture);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.color4f(brightness, brightness, brightness, 1f);
        DrawableHelper.drawTexture(matrices, x, y, 0f, 0f, width, HEIGHT, width, HEIGHT);
        RenderSystem.color4f(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }
}
