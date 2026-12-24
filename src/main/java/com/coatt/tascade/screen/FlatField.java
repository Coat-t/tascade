package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;

@Environment(EnvType.CLIENT)
class FlatField extends TextFieldWidget {
    private static final int PADDING = 4;

    FlatField(TextRenderer textRenderer, int x, int y, int width, int height, Text message) {
        super(textRenderer, x, y, width, height, message);
        setHasBorder(false);
        setEditableColor(Colors.TEXT);
    }

    @Override
    public int getInnerWidth() {
        return this.width - 2 * PADDING;
    }

    @Override
    public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (!isVisible()) return;
        fill(matrices, this.x, this.y, this.x + this.width, this.y + this.height, Colors.CONTROL);
        if (isFocused()) {
            fill(matrices, this.x, this.y + this.height - 1, this.x + this.width, this.y + this.height, Colors.opaque(Colors.ACCENT));
        }
        // without its border the field draws its text right at x and y
        int left = this.x;
        int top = this.y;
        this.x += PADDING;
        this.y += (this.height - 7) / 2;
        super.renderButton(matrices, mouseX, mouseY, delta);
        this.x = left;
        this.y = top;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean inside = mouseX >= this.x && mouseX < this.x + this.width;
        return super.mouseClicked(inside ? Math.max(this.x, mouseX - PADDING) : mouseX, mouseY, button);
    }
}
