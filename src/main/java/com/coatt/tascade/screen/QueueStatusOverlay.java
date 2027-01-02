package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.network.RunState;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.util.math.MatrixStack;

@Environment(EnvType.CLIENT)
public final class QueueStatusOverlay {
    private static final int MARGIN = 4;
    private static final int PADDING = 4;
    private static final int LINE_HEIGHT = 10;
    private static final String SEPARATOR = "  ";

    private QueueStatusOverlay() {}

    public static void render(MinecraftClient client, int top) {
        if (!RunState.isQueued()) return;
        if (client.currentScreen instanceof QueueScreen || client.currentScreen instanceof DraftScreen) return;

        String[][] lines = {
                {QueueStatus.mode(), SEPARATOR, QueueStatus.connection()},
                {QueueStatus.status(), SEPARATOR, QueueStatus.elapsedTime()},
        };
        int[][] colors = {
                {Colors.ACCENT, Colors.MUTED, QueueStatus.connectionColor()},
                {Colors.TEXT, Colors.MUTED, Colors.MUTED},
        };

        TextRenderer textRenderer = client.textRenderer;
        int width = 0;
        for (String[] line : lines) {
            int lineWidth = 0;
            for (String segment : line) lineWidth += textRenderer.getWidth(segment);
            width = Math.max(width, lineWidth);
        }

        MatrixStack matrices = new MatrixStack();
        int left = MARGIN;
        int panelTop = top + MARGIN;
        int right = left + PADDING * 2 + width;
        int bottom = panelTop + PADDING * 2 + lines.length * LINE_HEIGHT - 2;

        // the panel at the very top
        RenderSystem.disableDepthTest();
        DrawableHelper.fill(matrices, left, panelTop, right, bottom, Colors.HUD_PANEL);
        for (int i = 0; i < lines.length; i++) {
            int x = left + PADDING;
            int y = panelTop + PADDING + i * LINE_HEIGHT;
            for (int j = 0; j < lines[i].length; j++) {
                textRenderer.drawWithShadow(matrices, lines[i][j], x, y, colors[i][j]);
                x += textRenderer.getWidth(lines[i][j]);
            }
        }
        RenderSystem.enableDepthTest();
    }
}
