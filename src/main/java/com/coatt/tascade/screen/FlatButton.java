package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.replay.gui.Icon;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;

@Environment(EnvType.CLIENT)
class FlatButton extends ButtonWidget {
    private static final float INACTIVE_ALPHA = 0.5f;
    private static final float DIMMED_BRIGHTNESS = 0.5f;

    // filled with the accent color, for the main thing to do on a screen
    boolean primary = false;
    // drawn instead of the message, which the narrator still reads
    Icon icon = null;
    boolean iconDimmed = false;

    FlatButton(int x, int y, int width, int height, Text message, PressAction onPress) {
        super(x, y, width, height, message, onPress);
    }

    FlatButton(int x, int y, int width, int height, Text message, PressAction onPress, TooltipSupplier tooltip) {
        super(x, y, width, height, message, onPress, tooltip);
    }

    @Override
    public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        boolean filled = primary && this.active;
        int color = filled ? Colors.opaque(Colors.ACCENT) : this.active ? Colors.CONTROL : Colors.fade(Colors.CONTROL, INACTIVE_ALPHA);
        fill(matrices, this.x, this.y, this.x + this.width, this.y + this.height, color);
        if (this.active && isHovered()) {
            fill(matrices, this.x, this.y, this.x + this.width, this.y + this.height, Colors.HOVER);
        }

        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        int textX = this.x + (this.width - font.getWidth(getMessage())) / 2;
        int textY = this.y + (this.height - 8) / 2;
        if (icon != null) {
            icon.draw(matrices, this.x + (this.width - icon.width) / 2, this.y + (this.height - Icon.HEIGHT) / 2,
                    iconDimmed ? DIMMED_BRIGHTNESS : 1f);
        } else if (filled) {
            font.draw(matrices, getMessage(), textX, textY, Colors.ON_COLOR);
        } else {
            font.drawWithShadow(matrices, getMessage(), textX, textY, this.active ? Colors.TEXT : Colors.MUTED);
        }
        if (isHovered()) renderToolTip(matrices, mouseX, mouseY);
    }
}
