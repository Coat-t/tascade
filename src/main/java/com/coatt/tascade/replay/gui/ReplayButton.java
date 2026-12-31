package com.coatt.tascade.replay.gui;

import com.coatt.tascade.Colors;
import com.coatt.tascade.screen.PlayerHeads;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;

final class ReplayButton extends ButtonWidget {
    private static final int LABEL_GAP = 4;
    private static final float DIMMED_BRIGHTNESS = 0.6f;
    // as in the skin, so the pixels stay even
    private static final int FACE_SIZE = 8;

    Icon icon;
    // a player's UUID, their face is drawn instead of an icon
    private String face;
    // shows a toggle is off when there is no label to say so
    boolean dimmed;
    // shown in the tooltip, null when it has none
    final String key;
    final boolean labeled;

    // icon only, the message is still what the narrator reads
    ReplayButton(int x, int y, Icon icon, String message, String key, PressAction onPress) {
        super(x, y, 20, 20, new LiteralText(message), onPress);
        this.icon = icon;
        this.key = key;
        this.labeled = false;
    }

    static ReplayButton face(int x, int y, String playerUuid, String message, String key, PressAction onPress) {
        ReplayButton button = new ReplayButton(x, y, null, message, key, onPress);
        button.face = playerUuid;
        return button;
    }

    // the icon can be null
    ReplayButton(int x, int y, int width, Icon icon, String message, PressAction onPress) {
        super(x, y, width, 20, new LiteralText(message), onPress);
        this.icon = icon;
        this.key = null;
        this.labeled = true;
    }

    @Override
    public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        fill(matrices, this.x, this.y, this.x + this.width, this.y + this.height, Colors.HUD_PANEL);
        if (this.active && isHovered()) {
            fill(matrices, this.x, this.y, this.x + this.width, this.y + this.height, Colors.HOVER);
        }
        drawOutline(matrices);

        if (face != null) {
            PlayerHeads.draw(matrices, face, this.x + (this.width - FACE_SIZE) / 2, this.y + (this.height - FACE_SIZE) / 2, FACE_SIZE);
            return;
        }

        TextRenderer text = MinecraftClient.getInstance().textRenderer;
        int labelOffset = icon != null ? icon.width + LABEL_GAP : 0;
        int content = labeled ? labelOffset + text.getWidth(getMessage()) : icon.width;
        int left = this.x + (this.width - content) / 2;
        if (icon != null) {
            icon.draw(matrices, left, this.y + (this.height - Icon.HEIGHT) / 2, this.active && !dimmed ? 1f : DIMMED_BRIGHTNESS);
        }
        if (labeled) {
            text.drawWithShadow(matrices, getMessage(), left + labelOffset, this.y + 6,
                    this.active ? Colors.TEXT : Colors.MUTED);
        }
    }

    // the control bar is as dark as the button, the outline is what sets them apart
    private void drawOutline(MatrixStack matrices) {
        int right = this.x + this.width;
        int bottom = this.y + this.height;
        fill(matrices, this.x, this.y, right, this.y + 1, Colors.LINE);
        fill(matrices, this.x, bottom - 1, right, bottom, Colors.LINE);
        fill(matrices, this.x, this.y + 1, this.x + 1, bottom - 1, Colors.LINE);
        fill(matrices, right - 1, this.y + 1, right, bottom - 1, Colors.LINE);
    }
}
