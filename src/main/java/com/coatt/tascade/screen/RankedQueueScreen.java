package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.TascadeConfig;
import com.coatt.tascade.chat.MatchChatDock;
import com.coatt.tascade.chat.MatchChatOverlay;
import com.coatt.tascade.modifier.RunModifier;
import com.coatt.tascade.modifier.RunModifiers;
import com.coatt.tascade.network.RunState;
import com.coatt.tascade.network.TascadeClient;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.Rect2i;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.MutableText;

import java.util.ArrayList;
import java.util.List;

@Environment(EnvType.CLIENT)
public class RankedQueueScreen extends TascadeScreen implements MatchChatDock {
    private final Screen parent;
    private final int bottomPadding = 10;
    private static final int PANEL_TOP = 28;
    private static final int PADDING = 8;
    private static final int LINE = 12;

    private int statusBottom = 0;

    public RankedQueueScreen(Screen parent) {
        super(new LiteralText("Ranked queue"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.addButton(new ButtonWidget(
                14,
                this.height - 20 - bottomPadding,
                80,
                20,
                new LiteralText("Cancel"),
                buttonWidget -> cancel()
        ));
        this.addButton(new ButtonWidget(
                100,
                this.height - 20 - bottomPadding,
                130,
                20,
                new LiteralText("Queue in Background"),
                buttonWidget -> onClose()
        ));
    }

    @Override
    public void onClose() {
        this.client.openScreen(this.parent);
    }

    public void cancel() {
        TascadeClient.getInstance().leaveQueue();
        if (this.client != null) {
            this.client.openScreen(this.parent);
        }
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        this.drawTextWithShadow(matrices, this.textRenderer, this.title, 14, 12, Colors.ACCENT);

        // what changes while you wait goes big on top
        String big = !RunState.isQueued() ? null
                : QueueStatus.matchFound() ? "Starting in " + RunState.countdownSeconds + "s" : QueueStatus.elapsedTime();
        List<MutableText> lines = status();
        int width = big != null ? 2 * this.textRenderer.getWidth(big) : 0;
        for (MutableText line : lines) width = Math.max(width, this.textRenderer.getWidth(line));
        statusBottom = PANEL_TOP + 2 * PADDING + (big != null ? 22 : 0) + lines.size() * LINE - 3;
        panel(matrices, 14, PANEL_TOP, 14 + width + 2 * PADDING, statusBottom, 1f);

        int x = 14 + PADDING;
        int y = PANEL_TOP + PADDING;
        if (big != null) {
            matrices.push();
            matrices.translate(x, y, 0);
            matrices.scale(2f, 2f, 1f);
            this.textRenderer.drawWithShadow(matrices, big, 0, 0, QueueStatus.matchFound() ? Colors.ACCENT : Colors.TEXT);
            matrices.pop();
            y += 22;
        }
        for (MutableText line : lines) {
            this.textRenderer.drawWithShadow(matrices, line, x, y, Colors.TEXT);
            y += LINE;
        }
        super.render(matrices, mouseX, mouseY, delta);
    }

    private static List<MutableText> status() {
        List<MutableText> lines = new ArrayList<>();
        if (!RunState.isQueued()) {
            lines.add(Colors.text(RunState.isRanked() ? "Starting match..." : "Not in queue", Colors.TEXT));
        } else {
            lines.add(Colors.text(QueueStatus.status(), Colors.TEXT));
            String players = QueueStatus.matchFound() ? null : QueueStatus.players();
            if (players != null) lines.add(Colors.text(players, Colors.MUTED));
            lines.add(Colors.text(QueueStatus.connection(), QueueStatus.connectionColor()));
            if (TascadeConfig.cheats()) lines.add(Colors.text("Cheats on: this match won't be rated", Colors.MUTED));
            int modifiers = RunModifiers.selectedIds().size();
            if (modifiers > 0) {
                lines.add(Colors.text(modifiers + (modifiers == 1 ? " run modifier: " : " run modifiers: ")
                        + RunModifier.format(RunModifiers.multiplier()) + " pp, pace "
                        + RunModifier.format(RunModifiers.pace()), Colors.MUTED));
            }
        }
        if (RunState.lastError != null) lines.add(Colors.text(RunState.lastError, Colors.BAD));
        return lines;
    }

    @Override
    public Rect2i matchChatArea() {
        int bottom = this.height - 20 - bottomPadding - 6;
        int width = Math.min(MatchChatOverlay.width(this.client), this.width - 28);
        int top = statusBottom + 6;
        return new Rect2i(14, top, width, bottom - top);
    }
}
