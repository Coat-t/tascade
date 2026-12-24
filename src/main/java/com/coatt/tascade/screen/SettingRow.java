package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.widget.AbstractButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;

// the whole row is the widget: the name on the left, the value on the right. an inactive one shows its value as plain text
@Environment(EnvType.CLIENT)
abstract class SettingRow extends AbstractButtonWidget {
    static final int HEIGHT = 17;
    static final int OFF_SCREEN = -1000;

    private final Text name;
    // null when it has none
    Text description = null;

    SettingRow(Text name) {
        super(0, OFF_SCREEN, 0, HEIGHT, LiteralText.EMPTY);
        this.name = name;
    }

    abstract String valueText();

    abstract int valueWidth();

    abstract void renderValue(MatrixStack matrices, int left, int mouseX);

    abstract void step();

    final int valueLeft() {
        return x + width - 4 - valueWidth();
    }

    static TextRenderer font() {
        return MinecraftClient.getInstance().textRenderer;
    }

    static String trim(String text, int width) {
        if (font().getWidth(text) <= width) return text;
        return font().trimToWidth(text, Math.max(0, width - font().getWidth("..."))) + "...";
    }

    // read by the narrator
    @Override
    public Text getMessage() {
        return name.shallowCopy().append(": ").append(valueText());
    }

    @Override
    public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (active && isHovered()) fill(matrices, x, y, x + width, y + height, Colors.HOVER);
        int left = active ? valueLeft() : x + width - 4 - font().getWidth(valueText());
        font().drawWithShadow(matrices, trim(name.getString(), left - 6 - x - 4), x + 4, y + 5, active ? Colors.TEXT : Colors.MUTED);
        if (active) renderValue(matrices, left, mouseX);
        else font().drawWithShadow(matrices, valueText(), left, y + 5, Colors.TEXT);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        step();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode != GLFW.GLFW_KEY_ENTER && keyCode != GLFW.GLFW_KEY_KP_ENTER && keyCode != GLFW.GLFW_KEY_SPACE) return false;
        if (!active) return false;
        playDownSound(MinecraftClient.getInstance().getSoundManager());
        step();
        return true;
    }

    static final class Toggle extends SettingRow {
        private static final int WIDTH = 20;
        private static final int SWITCH_HEIGHT = 10;
        private static final int KNOB = 6;

        private final BooleanSupplier value;
        private final Consumer<Boolean> onChange;

        Toggle(Text name, BooleanSupplier value, Consumer<Boolean> onChange) {
            super(name);
            this.value = value;
            this.onChange = onChange;
        }

        @Override
        String valueText() {
            return value.getAsBoolean() ? "On" : "Off";
        }

        @Override
        int valueWidth() {
            return WIDTH;
        }

        @Override
        void renderValue(MatrixStack matrices, int left, int mouseX) {
            boolean on = value.getAsBoolean();
            int top = y + (height - SWITCH_HEIGHT) / 2;
            int inset = (SWITCH_HEIGHT - KNOB) / 2;
            fill(matrices, left, top, left + WIDTH, top + SWITCH_HEIGHT, on ? Colors.opaque(Colors.ACCENT) : Colors.CONTROL);
            int knob = on ? left + WIDTH - inset - KNOB : left + inset;
            fill(matrices, knob, top + inset, knob + KNOB, top + inset + KNOB, Colors.opaque(on ? Colors.ON_COLOR : Colors.MUTED));
        }

        @Override
        void step() {
            onChange.accept(!value.getAsBoolean());
        }
    }

    // every value side by side with the picked one filled, or only that one when they wouldn't fit
    static final class Choice extends SettingRow {
        private static final int SPACING = 5;

        private final int nameWidth;
        private final String[] labels;
        private final IntSupplier picked;
        private final IntConsumer onPick;

        Choice(Text name, String[] labels, IntSupplier picked, IntConsumer onPick) {
            super(name);
            this.nameWidth = font().getWidth(name);
            this.labels = labels;
            this.picked = picked;
            this.onPick = onPick;
        }

        private int segmentWidth(int index) {
            return font().getWidth(labels[index]) + 2 * SPACING;
        }

        private boolean showsAll() {
            int all = 0;
            for (int i = 0; i < labels.length; i++) all += segmentWidth(i);
            return all <= width - 14 - Math.min(nameWidth, width / 2);
        }

        private int first() {
            return showsAll() ? 0 : picked.getAsInt();
        }

        private int last() {
            return showsAll() ? labels.length - 1 : picked.getAsInt();
        }

        @Override
        String valueText() {
            return labels[picked.getAsInt()];
        }

        @Override
        int valueWidth() {
            int width = 0;
            for (int i = first(); i <= last(); i++) width += segmentWidth(i);
            return width;
        }

        @Override
        void renderValue(MatrixStack matrices, int left, int mouseX) {
            for (int i = first(); i <= last(); i++) {
                int right = left + segmentWidth(i);
                boolean current = i == picked.getAsInt();
                boolean pointed = isHovered() && mouseX >= left && mouseX < right;
                fill(matrices, left, y + 2, right, y + height - 2, current ? Colors.opaque(Colors.ACCENT) : Colors.CONTROL);
                if (current) font().draw(matrices, labels[i], left + SPACING, y + 5, Colors.ON_COLOR);
                else font().drawWithShadow(matrices, labels[i], left + SPACING, y + 5, pointed ? Colors.TEXT : Colors.MUTED);
                left = right;
            }
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            int left = valueLeft();
            for (int i = first(); i <= last(); i++) {
                int right = left + segmentWidth(i);
                if (i != picked.getAsInt() && mouseX >= left && mouseX < right) {
                    onPick.accept(i);
                    return;
                }
                left = right;
            }
            step();
        }

        @Override
        void step() {
            onPick.accept((picked.getAsInt() + 1) % labels.length);
        }
    }

    static final class Slider extends SettingRow {
        private static final int TRACK = 60;
        private static final int KNOB = 4;

        private final long min;
        // not final: finishers can't go over the player limit
        long max;
        private final LongSupplier value;
        private final LongConsumer onChange;
        private final LongFunction<String> label;
        private boolean dragging = false;

        Slider(Text name, long min, long max, LongSupplier value, LongConsumer onChange, LongFunction<String> label) {
            super(name);
            this.min = min;
            this.max = max;
            this.value = value;
            this.onChange = onChange;
            this.label = label;
        }

        private int labelWidth() {
            return Math.max(font().getWidth(label.apply(min)), font().getWidth(label.apply(max)));
        }

        @Override
        String valueText() {
            return label.apply(value.getAsLong());
        }

        @Override
        int valueWidth() {
            return labelWidth() + 6 + TRACK;
        }

        private int trackLeft() {
            return x + width - 4 - TRACK;
        }

        @Override
        void renderValue(MatrixStack matrices, int left, int mouseX) {
            String text = valueText();
            font().drawWithShadow(matrices, text, left + labelWidth() - font().getWidth(text), y + 5, Colors.TEXT);
            int track = trackLeft();
            int middle = y + height / 2;
            double part = max > min ? (value.getAsLong() - min) / (double) (max - min) : 0;
            int knob = track + (int) Math.round(part * (TRACK - KNOB));
            fill(matrices, track, middle - 1, track + TRACK, middle + 1, Colors.CONTROL);
            fill(matrices, track, middle - 1, knob, middle + 1, Colors.opaque(Colors.ACCENT));
            fill(matrices, knob, middle - 5, knob + KNOB, middle + 5, Colors.opaque(Colors.ACCENT));
        }

        private void setFrom(double mouseX) {
            double part = MathHelper.clamp((mouseX - trackLeft() - KNOB / 2.0) / (TRACK - KNOB), 0, 1);
            onChange.accept(min + Math.round(part * (max - min)));
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            dragging = mouseX >= trackLeft() - 2;
            if (dragging) setFrom(mouseX);
        }

        @Override
        protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
            if (dragging) setFrom(mouseX);
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            dragging = false;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!active || (keyCode != GLFW.GLFW_KEY_LEFT && keyCode != GLFW.GLFW_KEY_RIGHT)) return false;
            onChange.accept(Math.max(min, Math.min(max, value.getAsLong() + (keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1))));
            return true;
        }

        @Override
        void step() {
        }
    }

    // opens another screen
    static final class Link extends SettingRow {
        private final String value;
        private final Runnable open;

        Link(Text name, String value, Runnable open) {
            super(name);
            this.value = value;
            this.open = open;
        }

        @Override
        String valueText() {
            return value;
        }

        @Override
        int valueWidth() {
            return font().getWidth(value + " >");
        }

        @Override
        void renderValue(MatrixStack matrices, int left, int mouseX) {
            font().drawWithShadow(matrices, value + " >", left, y + 5, isHovered() ? Colors.TEXT : Colors.MUTED);
        }

        @Override
        void step() {
            open.run();
        }
    }
}
