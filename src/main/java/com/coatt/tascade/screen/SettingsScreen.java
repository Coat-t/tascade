package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.Main;
import com.coatt.tascade.hud.HudScale;
import me.contaria.speedrunapi.config.SpeedrunConfigContainer;
import me.contaria.speedrunapi.config.api.SpeedrunOption;
import me.contaria.speedrunapi.config.api.option.EnumTextProvider;
import me.contaria.speedrunapi.config.option.BooleanOption;
import me.contaria.speedrunapi.config.option.EnumOption;
import me.contaria.speedrunapi.config.option.WholeNumberOption;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.widget.AbstractButtonWidget;
import net.minecraft.client.gui.widget.AbstractPressableButtonWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Language;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// TascadeConfig's options: a tab per category, what the pointed one does below. saved on the way out
@Environment(EnvType.CLIENT)
public class SettingsScreen extends TascadeScreen {
    private static final int LEFT = 14;
    private static final int TOP = TOP_BAR_HEIGHT + 8;
    private static final int GAP = 8;
    private static final int PADDING = 6;
    private static final int TAB_WIDTH = 88;
    private static final int TAB_HEIGHT = 18;
    private static final int ROW_HEIGHT = 17;
    private static final int DESCRIPTION_LINES = 3;
    private static final int OFF_SCREEN = -1000;

    // kept between visits
    private static String category = null;

    private final SpeedrunConfigContainer<?> config;
    private final Screen parent;
    private final Map<String, List<SpeedrunOption<?>>> categories = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private final TableScroll scroll = new TableScroll();
    private int panelLeft;
    private int descriptionTop;
    private int listTop;
    private int fit;

    public SettingsScreen(SpeedrunConfigContainer<?> config, Screen parent) {
        super(new TranslatableText("tascade.settings.title"));
        this.config = config;
        this.parent = parent;
        for (SpeedrunOption<?> option : config.getOptions()) {
            if (!option.hasWidget()) continue;
            String in = option.getCategory() != null ? option.getCategory() : "";
            categories.computeIfAbsent(in, key -> new ArrayList<>()).add(option);
        }
        if (!categories.containsKey(category)) category = categories.keySet().iterator().next();
    }

    @Override
    protected void init() {
        this.addButton(new ButtonWidget(LEFT, this.height - 20 - 10, 80, 20, new LiteralText("Back"), buttonWidget -> onClose()));

        int y = TOP + PADDING + 14;
        for (String name : categories.keySet()) {
            this.addButton(new Tab(LEFT, y, name));
            y += TAB_HEIGHT + 2;
        }

        panelLeft = LEFT + TAB_WIDTH + GAP;
        descriptionTop = panelBottom() - PADDING - DESCRIPTION_LINES * smallLine();
        listTop = TOP + PADDING - 2;
        fit = Math.max(1, (descriptionTop - PADDING - listTop) / ROW_HEIGHT);

        rows.clear();
        List<SpeedrunOption<?>> options = categories.get(category);
        int width = this.width - LEFT - panelLeft - 2 * (PADDING - 2)
                - (options.size() > fit ? TableScroll.BAR_GAP + TableScroll.BAR_WIDTH : 0);
        for (SpeedrunOption<?> option : options) {
            Row row = row(option, panelLeft + PADDING - 2, width);
            if (row != null) rows.add(this.addButton(row));
        }
        placeRows();
    }

    private static Row row(SpeedrunOption<?> option, int x, int width) {
        if (option instanceof BooleanOption) return new Toggle((BooleanOption) option, x, width);
        if (option instanceof EnumOption) return new Choice((EnumOption) option, x, width);
        if (option instanceof WholeNumberOption) return new Slider((WholeNumberOption<?>) option, x, width);
        Main.LOGGER.warn("SettingsScreen has no row for {}, a {}", option.getID(), option.getClass().getSimpleName());
        return null;
    }

    // rows scrolled out of the list wait off screen, so Tab still reaches them
    private void placeRows() {
        int first = scroll.firstRow(rows.size(), fit);
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).y = i >= first && i < first + fit ? listTop + (i - first) * ROW_HEIGHT : OFF_SCREEN;
        }
    }

    private int panelBottom() {
        return this.height - 20 - 10 - GAP;
    }

    private int smallLine() {
        return (int) Math.ceil(10 * HudScale.oneStepSmaller(this.client));
    }

    private void open(String name) {
        category = name;
        scroll.toTop();
        this.init(this.client, this.width, this.height);
    }

    @Override
    public void removed() {
        try {
            config.save();
        } catch (IOException e) {
            Main.LOGGER.warn("Couldn't save the settings", e);
        }
    }

    @Override
    public void onClose() {
        this.client.openScreen(parent);
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        renderTopBar(matrices);
        panel(matrices, LEFT, TOP, LEFT + TAB_WIDTH, panelBottom(), 1f);
        panel(matrices, panelLeft, TOP, this.width - LEFT, panelBottom(), 1f);
        this.drawTextWithShadow(matrices, this.textRenderer, this.title, LEFT + PADDING, TOP + PADDING, Colors.ACCENT);

        placeRows();
        scroll.renderBar(matrices, this.width - LEFT - PADDING - TableScroll.BAR_WIDTH + 2, listTop, listTop + fit * ROW_HEIGHT,
                rows.size(), fit, mouseX, mouseY);
        super.render(matrices, mouseX, mouseY, delta);
        renderDescription(matrices);
    }

    private void renderDescription(MatrixStack matrices) {
        Row pointed = null;
        for (Row row : rows) {
            if (row.y != OFF_SCREEN && row.isHovered() && (pointed == null || !row.isFocused())) pointed = row;
        }
        fill(matrices, panelLeft + PADDING, descriptionTop - PADDING, this.width - LEFT - PADDING, descriptionTop - PADDING + 1, Colors.LINE);
        Text description = pointed != null ? pointed.option.getDescription() : new TranslatableText("tascade.settings.hint");
        if (description == null) return;
        float scale = HudScale.oneStepSmaller(this.client);
        int y = descriptionTop;
        int left = DESCRIPTION_LINES;
        for (StringRenderable line : this.textRenderer.wrapLines(description, (int) ((this.width - LEFT - panelLeft - 2 * PADDING) / scale))) {
            if (left-- == 0) break;
            drawSmall(matrices, line.getString(), panelLeft + PADDING, y, pointed != null ? Colors.TEXT : Colors.MUTED);
            y += smallLine();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean handled = super.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_TAB && getFocused() instanceof Row) {
            scroll.show(rows.indexOf(getFocused()), fit);
            placeRows();
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return scroll.mouseScrolled(amount) || super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return scroll.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return scroll.mouseDragged(mouseY) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return scroll.mouseReleased() | super.mouseReleased(mouseX, mouseY, button);
    }

    private static TextRenderer font() {
        return MinecraftClient.getInstance().textRenderer;
    }

    private static String trim(String text, int width) {
        if (font().getWidth(text) <= width) return text;
        return font().trimToWidth(text, Math.max(0, width - font().getWidth("..."))) + "...";
    }

    private final class Tab extends AbstractPressableButtonWidget {
        private final String name;

        Tab(int x, int y, String name) {
            super(x, y, TAB_WIDTH, TAB_HEIGHT, name.isEmpty() ? new TranslatableText("tascade.settings.title")
                    : new TranslatableText("speedrunapi.config." + Main.MOD_ID + ".category." + name));
            this.name = name;
        }

        @Override
        public void onPress() {
            if (!name.equals(category)) open(name);
        }

        @Override
        public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
            boolean open = name.equals(category);
            if (open || isHovered()) fill(matrices, x, y, x + width, y + height, open ? Colors.LINE : Colors.HOVER);
            if (open) fill(matrices, x, y, x + 2, y + height, Colors.opaque(Colors.ACCENT));
            font().drawWithShadow(matrices, trim(getMessage().getString(), width - PADDING - 2), x + PADDING, y + 5,
                    open || isHovered() ? Colors.TEXT : Colors.MUTED);
        }
    }

    // the whole row is the widget: the name on the left, the value on the right
    private abstract static class Row extends AbstractButtonWidget {
        final SpeedrunOption<?> option;

        Row(SpeedrunOption<?> option, int x, int width) {
            super(x, OFF_SCREEN, width, ROW_HEIGHT, LiteralText.EMPTY);
            this.option = option;
        }

        abstract int valueWidth();

        abstract void renderValue(MatrixStack matrices, int left, int mouseX);

        abstract void step();

        final int valueLeft() {
            return x + width - 4 - valueWidth();
        }

        // read by the narrator
        @Override
        public Text getMessage() {
            return option.getName().shallowCopy().append(": ").append(option.getText());
        }

        @Override
        public void renderButton(MatrixStack matrices, int mouseX, int mouseY, float delta) {
            if (isHovered()) fill(matrices, x, y, x + width, y + height, Colors.HOVER);
            int left = valueLeft();
            font().drawWithShadow(matrices, trim(option.getName().getString(), left - 6 - x - 4), x + 4, y + 5, Colors.TEXT);
            renderValue(matrices, left, mouseX);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            step();
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode != GLFW.GLFW_KEY_ENTER && keyCode != GLFW.GLFW_KEY_KP_ENTER && keyCode != GLFW.GLFW_KEY_SPACE) return false;
            playDownSound(MinecraftClient.getInstance().getSoundManager());
            step();
            return true;
        }
    }

    private static final class Toggle extends Row {
        private static final int WIDTH = 20;
        private static final int HEIGHT = 10;
        private static final int KNOB = 6;
        private static final int OFF = 0xFF3A4141;

        private final BooleanOption option;

        Toggle(BooleanOption option, int x, int width) {
            super(option, x, width);
            this.option = option;
        }

        @Override
        int valueWidth() {
            return WIDTH;
        }

        @Override
        void renderValue(MatrixStack matrices, int left, int mouseX) {
            boolean on = option.get();
            int top = y + (height - HEIGHT) / 2;
            int inset = (HEIGHT - KNOB) / 2;
            fill(matrices, left, top, left + WIDTH, top + HEIGHT, on ? Colors.opaque(Colors.ACCENT) : OFF);
            int knob = on ? left + WIDTH - inset - KNOB : left + inset;
            fill(matrices, knob, top + inset, knob + KNOB, top + inset + KNOB, Colors.opaque(on ? Colors.ON_COLOR : Colors.MUTED));
        }

        @Override
        void step() {
            option.set(!option.get());
        }
    }

    // every value side by side with the picked one filled, or only that one when they wouldn't fit
    private static final class Choice extends Row {
        private static final int SPACING = 5;

        private final EnumOption option;
        private final Enum<?>[] values;

        Choice(EnumOption option, int x, int width) {
            super(option, x, width);
            this.option = option;
            this.values = (Enum<?>[]) option.get().getDeclaringClass().getEnumConstants();
        }

        private static String label(Enum<?> value) {
            return value instanceof EnumTextProvider ? ((EnumTextProvider) value).toText().getString() : value.name();
        }

        private static int segmentWidth(Enum<?> value) {
            return font().getWidth(label(value)) + 2 * SPACING;
        }

        private Enum<?>[] shown() {
            int all = 0;
            for (Enum<?> value : values) all += segmentWidth(value);
            int room = width - 14 - Math.min(font().getWidth(option.getName()), width / 2);
            return all <= room ? values : new Enum<?>[] {option.get()};
        }

        @Override
        int valueWidth() {
            int width = 0;
            for (Enum<?> value : shown()) width += segmentWidth(value);
            return width;
        }

        @Override
        void renderValue(MatrixStack matrices, int left, int mouseX) {
            for (Enum<?> value : shown()) {
                int right = left + segmentWidth(value);
                boolean picked = value == option.get();
                boolean pointed = isHovered() && mouseX >= left && mouseX < right;
                fill(matrices, left, y + 2, right, y + height - 2, picked ? Colors.opaque(Colors.ACCENT) : Toggle.OFF);
                if (picked) font().draw(matrices, label(value), left + SPACING, y + 5, Colors.ON_COLOR);
                else font().drawWithShadow(matrices, label(value), left + SPACING, y + 5, pointed ? Colors.TEXT : Colors.MUTED);
                left = right;
            }
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            int left = valueLeft();
            for (Enum<?> value : shown()) {
                int right = left + segmentWidth(value);
                if (value != option.get() && mouseX >= left && mouseX < right) {
                    option.set(value);
                    return;
                }
                left = right;
            }
            step();
        }

        @Override
        void step() {
            option.set(values[(option.get().ordinal() + 1) % values.length]);
        }
    }

    private static final class Slider extends Row {
        private static final int TRACK = 60;
        private static final int KNOB = 4;

        private final WholeNumberOption<?> option;
        private boolean dragging = false;

        Slider(WholeNumberOption<?> option, int x, int width) {
            super(option, x, width);
            this.option = option;
        }

        private Text label(long value) {
            String key = "speedrunapi.config." + option.getModID() + ".option." + option.getID() + ".value";
            return Language.getInstance().hasTranslation(key) ? new TranslatableText(key, value) : new LiteralText(String.valueOf(value));
        }

        private int labelWidth() {
            return font().getWidth(label(option.getMax()));
        }

        @Override
        public Text getMessage() {
            return option.getName().shallowCopy().append(": ").append(label(option.get().longValue()));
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
            long value = option.get().longValue();
            Text label = label(value);
            font().drawWithShadow(matrices, label, left + labelWidth() - font().getWidth(label), y + 5, Colors.TEXT);
            int track = trackLeft();
            int middle = y + height / 2;
            double part = (value - option.getMin()) / (double) (option.getMax() - option.getMin());
            int knob = track + (int) Math.round(part * (TRACK - KNOB));
            fill(matrices, track, middle - 1, track + TRACK, middle + 1, Toggle.OFF);
            fill(matrices, track, middle - 1, knob, middle + 1, Colors.opaque(Colors.ACCENT));
            fill(matrices, knob, middle - 5, knob + KNOB, middle + 5, Colors.opaque(Colors.ACCENT));
        }

        private void setFrom(double mouseX) {
            double part = MathHelper.clamp((mouseX - trackLeft() - KNOB / 2.0) / (TRACK - KNOB), 0, 1);
            option.setLong(option.getMin() + Math.round(part * (option.getMax() - option.getMin())));
        }

        private void add(int change) {
            option.setLong(Math.max(option.getMin(), Math.min(option.getMax(), option.get().longValue() + change)));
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
            if (keyCode != GLFW.GLFW_KEY_LEFT && keyCode != GLFW.GLFW_KEY_RIGHT) return false;
            add(keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1);
            return true;
        }

        @Override
        void step() {
        }
    }
}
