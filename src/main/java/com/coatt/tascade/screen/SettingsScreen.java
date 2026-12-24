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
import net.minecraft.client.gui.widget.AbstractPressableButtonWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Language;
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
    private static final int DESCRIPTION_LINES = 3;

    // kept between visits
    private static String category = null;

    private final SpeedrunConfigContainer<?> config;
    private final Screen parent;
    private final Map<String, List<SpeedrunOption<?>>> categories = new LinkedHashMap<>();
    private final List<SettingRow> rows = new ArrayList<>();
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
        fit = Math.max(1, (descriptionTop - PADDING - listTop) / SettingRow.HEIGHT);

        rows.clear();
        List<SpeedrunOption<?>> options = categories.get(category);
        int width = this.width - LEFT - panelLeft - 2 * (PADDING - 2)
                - (options.size() > fit ? TableScroll.BAR_GAP + TableScroll.BAR_WIDTH : 0);
        for (SpeedrunOption<?> option : options) {
            SettingRow row = row(option);
            if (row == null) continue;
            row.description = option.getDescription();
            row.x = panelLeft + PADDING - 2;
            row.setWidth(width);
            rows.add(this.addButton(row));
        }
        placeRows();
    }

    private static SettingRow row(SpeedrunOption<?> option) {
        if (option instanceof BooleanOption) {
            BooleanOption toggle = (BooleanOption) option;
            return new SettingRow.Toggle(option.getName(), toggle::get, toggle::set);
        }
        if (option instanceof EnumOption) return choice((EnumOption) option);
        if (option instanceof WholeNumberOption) {
            WholeNumberOption<?> number = (WholeNumberOption<?>) option;
            return new SettingRow.Slider(option.getName(), number.getMin(), number.getMax(),
                    () -> number.get().longValue(), number::setLong, value -> label(number, value));
        }
        Main.LOGGER.warn("SettingsScreen has no row for {}, a {}", option.getID(), option.getClass().getSimpleName());
        return null;
    }

    private static SettingRow choice(EnumOption option) {
        Enum<?>[] values = (Enum<?>[]) option.get().getDeclaringClass().getEnumConstants();
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            labels[i] = values[i] instanceof EnumTextProvider ? ((EnumTextProvider) values[i]).toText().getString() : values[i].name();
        }
        return new SettingRow.Choice(option.getName(), labels, () -> option.get().ordinal(), picked -> option.set(values[picked]));
    }

    private static String label(WholeNumberOption<?> option, long value) {
        String key = "speedrunapi.config." + option.getModID() + ".option." + option.getID() + ".value";
        return Language.getInstance().hasTranslation(key) ? new TranslatableText(key, value).getString() : String.valueOf(value);
    }

    // rows scrolled out of the list wait off screen, so Tab still reaches them
    private void placeRows() {
        int first = scroll.firstRow(rows.size(), fit);
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).y = i >= first && i < first + fit ? listTop + (i - first) * SettingRow.HEIGHT : SettingRow.OFF_SCREEN;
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
        scroll.renderBar(matrices, this.width - LEFT - PADDING - TableScroll.BAR_WIDTH + 2, listTop, listTop + fit * SettingRow.HEIGHT,
                rows.size(), fit, mouseX, mouseY);
        super.render(matrices, mouseX, mouseY, delta);
        renderDescription(matrices);
    }

    private void renderDescription(MatrixStack matrices) {
        SettingRow pointed = null;
        for (SettingRow row : rows) {
            if (row.y != SettingRow.OFF_SCREEN && row.isHovered() && (pointed == null || !row.isFocused())) pointed = row;
        }
        fill(matrices, panelLeft + PADDING, descriptionTop - PADDING, this.width - LEFT - PADDING, descriptionTop - PADDING + 1, Colors.LINE);
        Text description = pointed != null ? pointed.description : new TranslatableText("tascade.settings.hint");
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
        if (keyCode == GLFW.GLFW_KEY_TAB && getFocused() instanceof SettingRow) {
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
            SettingRow.font().drawWithShadow(matrices, SettingRow.trim(getMessage().getString(), width - PADDING - 2), x + PADDING, y + 5,
                    open || isHovered() ? Colors.TEXT : Colors.MUTED);
        }
    }
}
