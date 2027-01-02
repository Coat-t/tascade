package com.coatt.tascade.screen;

import com.coatt.tascade.Main;
import com.coatt.tascade.hud.RunLabels;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// textures/gui/icon/<name>.png, drawn 1:1 so the pixels stay even
@Environment(EnvType.CLIENT)
public enum SeedIcon {
    BURIED_TREASURE("Buried Treasure"),
    SHIPWRECK("Shipwreck"),
    DESERT_TEMPLE("Desert Temple"),
    VILLAGE("Village"),
    RUINED_PORTAL("Ruined Portal"),
    HOUSING("Housing bastion"),
    STABLES("Stables bastion"),
    TREASURE("Treasure bastion"),
    BRIDGE("Bridge bastion");

    public static final int SIZE = 10;
    private static final int GAP = 2;

    public final String label;
    private final Identifier texture;

    SeedIcon(String label) {
        this.label = label;
        this.texture = Main.id("textures/gui/icon/" + name().toLowerCase(Locale.ROOT) + ".png");
    }

    // the overworld's, then the bastion's, without those that are unknown
    public static List<SeedIcon> of(String seedType, String bastionType) {
        List<SeedIcon> icons = new ArrayList<>();
        for (String name : new String[] {seedType, RunLabels.bastionName(bastionType)}) {
            for (SeedIcon icon : values()) {
                if (icon.name().equalsIgnoreCase(name)) icons.add(icon);
            }
        }
        return icons;
    }

    static SeedIcon byType(String type) {
        for (SeedIcon icon : values()) {
            if (icon.name().equalsIgnoreCase(type)) return icon;
        }
        return null;
    }

    void draw(MatrixStack matrices, int x, int y, int size) {
        MinecraftClient.getInstance().getTextureManager().bindTexture(texture);
        RenderSystem.color4f(1f, 1f, 1f, 1f);
        DrawableHelper.drawTexture(matrices, x, y, size, size, 0f, 0f, SIZE, SIZE, SIZE, SIZE);
    }

    static int rowWidth(int count) {
        return count <= 0 ? 0 : count * (SIZE + GAP) - GAP;
    }

    // returns the hovered one, or null
    static SeedIcon drawRow(MatrixStack matrices, List<SeedIcon> icons, int x, int y, int mouseX, int mouseY) {
        SeedIcon hovered = null;
        for (SeedIcon icon : icons) {
            icon.draw(matrices, x, y, SIZE);
            if (mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE) hovered = icon;
            x += SIZE + GAP;
        }
        return hovered;
    }
}
