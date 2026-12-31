package com.coatt.tascade.replay.gui;

import com.coatt.tascade.Colors;
import com.coatt.tascade.replay.play.ReplayPlayer;
import com.coatt.tascade.screen.TableScroll;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.AbstractButtonWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;
import net.minecraft.util.math.MathHelper;
import org.json.JSONObject;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ReplayControlScreen extends Screen {
    private static final int SPLIT_ROW = 10;
    private static final int SPLIT_ICON = 12;
    // below this the toggles lose their labels so the controls still fit on one row
    private static final int COMPACT_WIDTH = 630;
    // the buttons there are with two replays
    private static final int PAIR_WIDTH = 44;

    private static final String[] KEYS = {"P / K  play or pause", "Left / Right  5 s back / on (Shift: 30 s, Ctrl: 1 tick)",
            "J / L  10 s back / on", ", / .  one tick", "Up / Down  speed", "V  runner's view / free camera",
            "O  runner's settings", "Tab  switch player, with both replays of a match", "B  ghost view, both players without mobs or block changes", "H  hide or show everything", "G  go to a time"};

    // static so the menus stay open when the controls are closed and reopened
    private static boolean splitsOpen;
    private static boolean allListed;
    private static boolean keysOpen;

    private final ReplayPlayer player;
    private boolean goToOpen;
    // the G that focused the box also types a char, skip it
    private boolean skipChar;
    private TextFieldWidget goTo;
    private ReplayButton goButton;
    private ReplayButton playButton;
    private ReplayButton viewButton;
    // null when watching one replay
    private ReplayButton ghostButton;
    private ReplayButton settingsButton;
    private ReplayButton splitsButton;
    private ReplayButton keysButton;
    private ReplayButton allButton;
    private final TableScroll splitsScroll = new TableScroll();
    private String goToError;
    private boolean dragging;

    private int timelineX;
    private int timelineY;
    private int timelineWidth;
    private final List<ReplayPlayer.Marker> splits = new ArrayList<>();
    private int splitsX;
    private int splitsY;
    private int speedLabelX;
    private int goToX;

    public ReplayControlScreen(ReplayPlayer player, boolean focusGoTo) {
        super(new LiteralText("Replay"));
        this.player = player;
        this.goToOpen = focusGoTo;
        // an invisible menu would look like Esc did nothing
        player.overlayShown = true;
        this.skipChar = focusGoTo;
    }

    @Override
    protected void init() {
        timelineX = 52;
        timelineWidth = this.width - 104;
        timelineY = this.height - 16;

        int y = this.height - 52;
        int x = 8;
        x = add(x, y, Icon.PREVIOUS, player.startLabel(), "Home", b -> player.seek(player.raceStart >= 0 ? player.raceStart : 0));
        x = add(x, y, Icon.REWIND, "Back 30 s", "Shift + Left", b -> player.skip(-30_000));
        x = add(x, y, Icon.BACK, "Back 5 s", "Left", b -> player.skip(-5_000));
        playButton = this.addButton(new ReplayButton(x, y, Icon.PLAY, "Play", "P", b -> player.togglePlaying()));
        x += 22;
        x = add(x, y, Icon.FORWARD, "On 5 s", "Right", b -> player.skip(5_000));
        x = add(x, y, Icon.FAST_FORWARD, "On 30 s", "Shift + Right", b -> player.skip(30_000));
        x = add(x, y, Icon.NEXT, "End", "End", b -> player.seek(player.duration));
        x += 6;
        x = add(x, y, Icon.MINUS, "Slower", "Down", b -> player.slower());
        speedLabelX = x;
        x += 30;
        x = add(x, y, Icon.PLUS, "Faster", "Up", b -> player.faster());

        boolean compact = this.width < COMPACT_WIDTH + (player.hasOther() ? PAIR_WIDTH : 0);
        int right = this.width - 8;
        settingsButton = this.addButton(toggle(right, y, compact ? 20 : 112, Icon.SETTINGS, "O", b -> player.toggleRunnerSettings()));
        viewButton = this.addButton(toggle(settingsButton.x - 2, y, compact ? 20 : 92, Icon.CAMERA, "V", b -> player.togglePov()));
        int left = viewButton.x - 2;
        ghostButton = null;
        if (player.hasOther()) {
            left -= 20;
            this.addButton(ReplayButton.face(left, y, player.watchedUuid(), "Switch to " + player.otherName(), "Tab", b -> player.switchPlayer()));
            left -= 2;
            ghostButton = this.addButton(new ReplayButton(left - 20, y, Icon.GHOST, "Ghost view", "B", b -> player.toggleGhosts()));
            left -= 22;
        }
        ReplayButton goToButton = this.addButton(toggle(left, y, compact ? 20 : 52, Icon.CLOCK, "G", b -> openGoTo(!goToOpen)));
        goToButton.setMessage(new LiteralText("Go to"));
        int goX = goToButton.x - 26;
        goButton = this.addButton(new ReplayButton(goX, y, 24, null, "Go", b -> submitGoTo()));
        int goToWidth = MathHelper.clamp(goX - 4 - (x + 4), 40, 80);
        goToX = goX - 4 - goToWidth;

        this.addButton(new ReplayButton(this.width - 66, 4, 62, null, "Exit", b -> player.exit()));
        this.addButton(new ReplayButton(this.width - 130, 4, 62, null, "Settings", b -> player.openSettings(this)));
        splitsButton = this.addButton(new ReplayButton(this.width - 66, 26, 62, Icon.CHEVRON_DOWN, "Splits", b -> splitsOpen = !splitsOpen));
        allButton = this.addButton(new ReplayButton(this.width - 88, 26, Icon.EYE, "", null, b -> {
            allListed = !allListed;
            splitsScroll.toTop();
            listSplits();
        }));
        keysButton = this.addButton(new ReplayButton(4, ReplayHud.infoBottom(player) + 2, 74, Icon.CHEVRON_DOWN, "Keybinds", b -> keysOpen = !keysOpen));

        goTo = new TextFieldWidget(this.textRenderer, goToX, y + 3, goToWidth, 14, new LiteralText("Go to"));
        goTo.setMaxLength(16);
        goTo.setSuggestion("m:ss or +/-s");
        goTo.setChangedListener(text -> {
            goTo.setSuggestion(text.isEmpty() ? "m:ss or +/-s" : null);
            goToError = null;
        });
        this.children.add(goTo);
        openGoTo(goToOpen);

        listSplits();
        splitsX = this.width - 184;
        splitsY = 52;
        updateLabels();
    }

    private int add(int x, int y, Icon icon, String label, String key, ButtonWidget.PressAction action) {
        this.addButton(new ReplayButton(x, y, icon, label, key, action));
        return x + 22;
    }

    private void listSplits() {
        splits.clear();
        for (ReplayPlayer.Marker marker : player.markers()) if (marker.split || allListed) splits.add(marker);
    }

    private static ReplayButton toggle(int right, int y, int width, Icon icon, String key, ButtonWidget.PressAction action) {
        return width == 20
                ? new ReplayButton(right - width, y, icon, "", key, action)
                : new ReplayButton(right - width, y, width, icon, "", action);
    }

    private void updateLabels() {
        playButton.icon = player.isPlaying() ? Icon.PAUSE : Icon.PLAY;
        playButton.setMessage(new LiteralText(player.isPlaying() ? "Pause" : "Play"));
        viewButton.dimmed = player.isPov() && !viewButton.labeled;
        viewButton.setMessage(new LiteralText(player.isPov() ? "Runner's view" : "Free camera"));
        if (ghostButton != null) ghostButton.dimmed = !player.showsGhosts();
        settingsButton.setMessage(new LiteralText("Their settings: " + (player.usesRunnerSettings() ? "On" : "Off")));
        settingsButton.dimmed = !player.usesRunnerSettings();
        settingsButton.active = player.isPov();
        splitsButton.icon = splitsOpen ? Icon.CHEVRON_UP : Icon.CHEVRON_DOWN;
        allButton.visible = splitsOpen;
        allButton.dimmed = !allListed;
        allButton.setMessage(new LiteralText(allListed ? "Show only splits" : "Show all events"));
        keysButton.icon = keysOpen ? Icon.CHEVRON_UP : Icon.CHEVRON_DOWN;
    }

    @Override
    public void tick() {
        skipChar = false;
        goTo.tick();
        updateLabels();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (!player.overlayShown) return;
        updateLabels();
        fill(matrices, 0, this.height - 58, this.width, this.height, 0xF00C0F0F);
        ReplayHud.renderInfo(matrices, player);
        renderSplits(matrices, mouseX, mouseY);

        Timeline.draw(matrices, player, timelineX, timelineY, timelineWidth, 8);
        Timeline.drawIcons(matrices, player, timelineX, timelineY, timelineWidth);
        String now = player.formatRunTime(player.time());
        this.textRenderer.drawWithShadow(matrices, now, timelineX - 4 - this.textRenderer.getWidth(now), timelineY, Colors.TEXT);
        this.textRenderer.drawWithShadow(matrices, player.formatRunTime(player.duration), timelineX + timelineWidth + 4, timelineY, Colors.MUTED);

        String speed = player.speedLabel();
        this.textRenderer.drawWithShadow(matrices, speed, speedLabelX + 14 - this.textRenderer.getWidth(speed) / 2f, this.height - 46, Colors.TEXT);

        goTo.render(matrices, mouseX, mouseY, delta);
        if (goToError != null) this.textRenderer.drawWithShadow(matrices, goToError, goToX, this.height - 68, Colors.BAD);
        renderKeys(matrices);

        super.render(matrices, mouseX, mouseY, delta);
        renderButtonTooltip(matrices, mouseX, mouseY);

        if (onTimeline(mouseX, mouseY) || dragging) {
            double at = Timeline.timeAt(player, timelineX, timelineWidth, mouseX);
            List<StringRenderable> lines = new ArrayList<>();
            ReplayPlayer.Marker marker = Timeline.markerNear(player, timelineX, timelineWidth, mouseX);
            if (marker != null && !dragging) {
                lines.add(new LiteralText(marker.label));
                at = marker.time;
            }
            ReplayPlayer.Band band = Timeline.bandAt(player, at);
            lines.add(new LiteralText(player.formatRunTime(at) + (band != null ? "  " + band.name : "")));
            this.renderTooltip(matrices, lines, mouseX, mouseY - 12);
        }
    }

    private void renderButtonTooltip(MatrixStack matrices, int mouseX, int mouseY) {
        for (AbstractButtonWidget button : this.buttons) {
            if (!(button instanceof ReplayButton) || !button.isMouseOver(mouseX, mouseY)) continue;
            ReplayButton hovered = (ReplayButton) button;
            if (hovered.labeled) return;
            String tooltip = hovered.getMessage().getString() + (hovered.key != null ? " (" + hovered.key + ")" : "");
            this.renderTooltip(matrices, new LiteralText(tooltip), mouseX, mouseY);
            return;
        }
    }

    private void renderKeys(MatrixStack matrices) {
        if (!keysOpen) return;
        int top = keysButton.y + 22;
        List<String> keys = new ArrayList<>(Arrays.asList(KEYS));
        keys.add(this.client.options.keyInventory.getBoundKeyLocalizedText().getString() + "  runner's inventory");
        int shown = Math.min(keys.size(), Math.max(0, (this.height - 62 - top - 6) / 10));
        List<String> lines = new ArrayList<>();
        int widest = 0;
        int room = (splitsOpen ? splitsX : this.width) - 20;
        for (int i = 0; i < shown; i++) {
            String line = this.textRenderer.trimToWidth(keys.get(i), room);
            lines.add(line);
            widest = Math.max(widest, this.textRenderer.getWidth(line));
        }
        fill(matrices, 4, top, 12 + widest, top + 6 + shown * 10, Colors.HUD_PANEL);
        for (int i = 0; i < shown; i++) {
            this.textRenderer.drawWithShadow(matrices, lines.get(i), 8, top + 4 + i * 10, Colors.MUTED);
        }
    }

    private void renderSplits(MatrixStack matrices, int mouseX, int mouseY) {
        if (!splitsOpen || splits.isEmpty()) return;
        int shown = shownSplits();
        int first = splitsScroll.firstRow(splits.size(), shown);
        int right = this.width - 8;
        fill(matrices, splitsX - 4, splitsY - 4, this.width - 4, splitsY + shown * SPLIT_ROW + 2, Colors.HUD_PANEL);
        if (splits.size() > shown) right -= TableScroll.BAR_WIDTH + 2;
        splitsScroll.renderBar(matrices, right + 4, splitsY - 2, splitsY + shown * SPLIT_ROW, splits.size(), shown, mouseX, mouseY);
        for (int i = 0; i < shown; i++) {
            ReplayPlayer.Marker marker = splits.get(first + i);
            int y = splitsY + i * SPLIT_ROW;
            boolean hovered = mouseX >= splitsX - 4 && mouseX < right + 2 && mouseY >= y - 1 && mouseY < y + SPLIT_ROW - 1;
            if (hovered) fill(matrices, splitsX - 4, y - 1, right + 2, y + SPLIT_ROW - 1, Colors.HOVER);
            String time = player.formatRunTime(marker.time);
            int labelX = splitsX + SPLIT_ICON;
            String label = this.textRenderer.trimToWidth(marker.label, right - 4 - labelX - this.textRenderer.getWidth(time) - 6);
            if (marker.icon != null) marker.icon.draw(matrices, splitsX, y - 1);
            this.textRenderer.drawWithShadow(matrices, label, labelX, y, marker.color);
            this.textRenderer.drawWithShadow(matrices, time, right - this.textRenderer.getWidth(time), y, Colors.MUTED);
        }
    }

    private int shownSplits() {
        return Math.min(splits.size(), Math.max(0, (this.height - 62 - splitsY - 4) / SPLIT_ROW));
    }

    private boolean onSplits(double mouseX, double mouseY) {
        return splitsOpen && mouseX >= splitsX - 4 && mouseX < this.width - 4
                && mouseY >= splitsY - 1 && mouseY < splitsY - 1 + shownSplits() * SPLIT_ROW;
    }

    private int splitAt(double mouseX, double mouseY) {
        if (!onSplits(mouseX, mouseY)) return -1;
        return splitsScroll.firstRow(splits.size(), shownSplits()) + (int) ((mouseY - splitsY + 1) / SPLIT_ROW);
    }

    private boolean onTimeline(double mouseX, double mouseY) {
        return mouseX >= timelineX - 2 && mouseX <= timelineX + timelineWidth + 2 && mouseY >= timelineY - Timeline.ICONS_HEIGHT && mouseY <= timelineY + 13;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!player.overlayShown) return false;
        if (button == 0 && onTimeline(mouseX, mouseY)) {
            dragging = true;
            player.beginScrub();
            player.seek(Timeline.timeAt(player, timelineX, timelineWidth, mouseX));
            return true;
        }
        if (splitsOpen && splitsScroll.mouseClicked(mouseX, mouseY, button)) return true;
        int split = button == 0 ? splitAt(mouseX, mouseY) : -1;
        if (split >= 0) {
            player.seek(Math.max(0, splits.get(split).time - 1000));
            return true;
        }
        if (goTo.mouseClicked(mouseX, mouseY, button)) {
            this.setFocused(goTo);
            return true;
        }
        goTo.setSelected(false);
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (dragging) {
            player.seek(Timeline.timeAt(player, timelineX, timelineWidth, mouseX));
            return true;
        }
        return splitsScroll.mouseDragged(mouseY) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging) {
            dragging = false;
            player.endScrub();
            return true;
        }
        return splitsScroll.mouseReleased() | super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!player.overlayShown) return false;
        if (onTimeline(mouseX, mouseY)) {
            player.skip(amount > 0 ? 1000 : -1000);
            return true;
        }
        if (onSplits(mouseX, mouseY) && splitsScroll.mouseScrolled(amount)) return true;
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        skipChar = false;
        if (goTo.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                submitGoTo();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                goTo.setSelected(false);
                this.setFocused(null);
                return true;
            }
            return goTo.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode != GLFW.GLFW_KEY_ESCAPE && keyCode != GLFW.GLFW_KEY_G
                && player.handleKey(keyCode, modifiers, false)) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_G) {
            player.overlayShown = true;
            openGoTo(true);
            skipChar = true;
            return true;
        }
        if (this.client.options.keyInventory.matchesKey(keyCode, scanCode)) {
            player.openInventory(this);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (skipChar) {
            skipChar = false;
            return true;
        }
        if (goTo.isFocused()) return goTo.charTyped(chr, modifiers);
        return super.charTyped(chr, modifiers);
    }

    private void openGoTo(boolean open) {
        goToOpen = open;
        goToError = null;
        goTo.setVisible(open);
        goButton.visible = open;
        goTo.setSelected(open);
        this.setFocused(open ? goTo : null);
    }

    private void submitGoTo() {
        Double target = parseTime(goTo.getText(), player);
        if (target == null) {
            goToError = "Try 5:30, 1:02:03.5, +10 or -2.5";
            return;
        }
        player.seek(target);
        goTo.setText("");
        goTo.setSelected(false);
        this.setFocused(null);
    }

    static Double parseTime(String text, ReplayPlayer player) {
        String s = text.trim().replace(',', '.');
        if (s.isEmpty()) return null;
        try {
            boolean signed = s.startsWith("+") || s.startsWith("-");
            if (signed && !s.contains(":")) {
                return player.time() + Double.parseDouble(s) * 1000;
            }
            boolean negative = s.startsWith("-");
            if (signed) s = s.substring(1);
            String[] parts = s.split(":");
            if (parts.length > 3) return null;
            double seconds = 0;
            for (String part : parts) {
                if (part.isEmpty()) return null;
                seconds = seconds * 60 + Double.parseDouble(part);
            }
            double ms = (negative ? -seconds : seconds) * 1000;
            return player.replayTime(ms);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String outcome(JSONObject meta) {
        String outcome = meta.optString("outcome", "");
        boolean forfeit = meta.optBoolean("forfeit", false);
        switch (outcome) {
            case "COMPLETED": return "Completed";
            case "FINISHED": return "Finished";
            case "VICTORY": return forfeit ? "Won (forfeit)" : "Won";
            case "DEFEAT": return forfeit ? "Forfeited" : "Lost";
            case "DRAW": return "Draw";
            case "ENDED": return "Ended";
            case "LEFT": return "Left the match";
            case "SEED_CHANGED": return "Seed changed";
            case "ABANDONED": return "Abandoned";
            default: return "Unfinished";
        }
    }
}
