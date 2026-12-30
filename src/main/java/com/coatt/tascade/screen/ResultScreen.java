package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.chat.MatchChatDock;
import com.coatt.tascade.chat.MatchChatOverlay;
import com.coatt.tascade.finish.RunFinish;
import com.coatt.tascade.finish.RunSummary;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.world.BackgroundSave;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.AbstractButtonWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.Rect2i;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;
import net.minecraft.util.math.MathHelper;

// the outcome and the time on top, a table on the left, the match chat on the right
@Environment(EnvType.CLIENT)
abstract class ResultScreen extends TascadeScreen implements MatchChatDock {
    private static final long FADE_MS = 600;
    protected static final int LEFT = 14;
    protected static final int LINE = 12;
    protected static final int PADDING = 6;
    protected static final int GAP = 8;
    private static final int TITLE_Y = 12;
    private static final int BUTTON_WIDTH = 100;

    protected final RunSummary summary;
    private final long openedAt = System.currentTimeMillis();
    protected float alpha = 0f;
    // the chat goes right of and below these
    protected int sideLeft = 0;
    protected int sideTop = 0;

    protected ResultScreen(RunSummary summary) {
        super(summary.title());
        this.summary = summary;
    }

    // the mode and the seed
    protected abstract String context();

    // draws from top down to contentBottom(), and sets sideLeft and sideTop
    protected abstract void renderResult(MatrixStack matrices, int top, int mouseX, int mouseY);

    protected void leaveButtons(String back) {
        this.addButton(new ButtonWidget(LEFT, buttonY(), BUTTON_WIDTH, 20, new LiteralText(back),
                buttonWidget -> this.onClose()));
        this.addButton(new ButtonWidget(LEFT + BUTTON_WIDTH + 6, buttonY(), BUTTON_WIDTH, 20, new LiteralText("Spectate"),
                buttonWidget -> spectate()));
    }

    protected final int buttonY() {
        return this.height - 20 - 10;
    }

    protected final int contentBottom() {
        return buttonY() - GAP;
    }

    private void spectate() {
        RunFinish.clearTitle(this.client);
        this.client.openScreen(null);
    }

    @Override
    public void onClose() {
        if (this.client.world != null) BackgroundSave.leaveWorld(this.client);
        this.client.openScreen(new TitleScreen());
    }

    @Override
    protected float backgroundAlpha() {
        return fade();
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        alpha = fade();
        this.renderBackground(matrices);
        for (AbstractButtonWidget button : this.buttons) button.setAlpha(alpha);

        // the title itself can change: a room's place is known a moment later
        big(matrices, summary.title(), LEFT, TITLE_Y, Colors.TEXT);
        int y = TITLE_Y + 21;
        if (summary.timeMs > 0) {
            StringRenderable time = new LiteralText(RunLabels.time(summary.timeMs));
            big(matrices, time, this.width - LEFT - 2 * this.textRenderer.getWidth(time), TITLE_Y, Colors.TEXT);
            String whose = timeLabel();
            text(matrices, whose, this.width - LEFT - this.textRenderer.getWidth(whose), y, Colors.MUTED);
        }
        text(matrices, summary.reason(), LEFT, y, Colors.TEXT);
        y += LINE;
        text(matrices, context(), LEFT, y, Colors.MUTED);

        renderResult(matrices, y + LINE + 3, mouseX, mouseY);
        super.render(matrices, mouseX, mouseY, delta);
    }

    // on a loss the time is the opponent's
    private String timeLabel() {
        if (summary.timeHolder == null) return "Ended after";
        return summary.timeHolder.equals(summary.playerName) ? "Your time" : summary.timeHolder + "'s time";
    }

    protected void big(MatrixStack matrices, StringRenderable text, float x, float y, int rgb) {
        // whole-number scale keeps the pixel font crisp
        matrices.push();
        matrices.translate(x, y, 0);
        matrices.scale(2f, 2f, 1f);
        this.textRenderer.drawWithShadow(matrices, text, 0, 0, withAlpha(rgb, alpha));
        matrices.pop();
    }

    protected void text(MatrixStack matrices, String text, float x, float y, int rgb) {
        this.textRenderer.drawWithShadow(matrices, text, x, y, withAlpha(rgb, alpha));
    }

    protected void panel(MatrixStack matrices, int left, int top, int right, int bottom) {
        panel(matrices, left, top, right, bottom, alpha);
    }

    @Override
    public Rect2i matchChatArea() {
        int right = this.width - LEFT;
        int left = Math.max(sideLeft, right - MatchChatOverlay.sideWidth(this.client));
        return new Rect2i(left, sideTop, right - left, this.height - 10 - sideTop);
    }

    private float fade() {
        return MathHelper.clamp((System.currentTimeMillis() - openedAt) / (float) FADE_MS, 0f, 1f);
    }
}
