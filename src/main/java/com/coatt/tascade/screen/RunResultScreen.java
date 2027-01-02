package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.finish.RunSummary;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.integration.RunRecorder;
import com.coatt.tascade.network.RunState;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.coatt.tascade.screen.TextTable.cell;

@Environment(EnvType.CLIENT)
public class RunResultScreen extends ResultScreen {
    private static final String NO_TIME = "-";
    // room for the chat, which needs 100 of its own smaller pixels
    private static final int MIN_SIDE_WIDTH = 100;
    private static final int CARD_HEIGHT = 40;
    private static final int MAX_CARD_WIDTH = 160;
    private static final int MAX_NAME_WIDTH = 72;

    private final Screen parent;

    public RunResultScreen(RunSummary summary) {
        this(summary, null);
    }

    public RunResultScreen(RunSummary summary, Screen parent) {
        super(summary);
        this.parent = parent;
    }

    @Override
    protected void init() {
        if (this.parent == null) {
            leaveButtons("Back to Menu");
            return;
        }
        this.addButton(new ButtonWidget(LEFT, buttonY(), 100, 20, new LiteralText("Back"), buttonWidget -> this.onClose()));
    }

    @Override
    public void onClose() {
        if (this.parent != null) {
            this.client.openScreen(this.parent);
            return;
        }
        super.onClose();
    }

    @Override
    protected float backgroundAlpha() {
        return this.parent != null ? 1f : super.backgroundAlpha();
    }

    @Override
    protected String context() {
        StringBuilder context = new StringBuilder(summary.ranked ? RunLabels.versus(summary.mixed) : "Solo");
        if (summary.seedType != null && !summary.seedType.isEmpty()) {
            context.append(", ").append(RunLabels.seedType(summary.seedType));
        }
        if (summary.bastionType != null && !summary.bastionType.isEmpty()) {
            context.append(", ").append(RunLabels.bastion(summary.bastionType));
        }
        return context.toString();
    }

    @Override
    protected void renderResult(MatrixStack matrices, int top, int mouseX, int mouseY) {
        int room = this.width - 2 * LEFT - 2 * PADDING;
        int besideCards = room - GAP - MIN_SIDE_WIDTH;
        Splits splits = splits(besideCards);
        boolean cardsBeside = splits.table.width(this.textRenderer, besideCards) <= besideCards;
        if (!cardsBeside) {
            splits = splits(room);
            top = ratingLine(matrices, top);
        }

        int maxWidth = cardsBeside ? besideCards : room;
        int rows = Math.max(1, splits.rows);
        int bottom = Math.min(contentBottom(), top + 2 * PADDING + (splits.rows > 0 ? rows + 1 : 1) * TextTable.ROW_HEIGHT - 3);
        int right = LEFT + 2 * PADDING + (splits.rows > 0 ? splits.table.width(this.textRenderer, maxWidth)
                : this.textRenderer.getWidth("No splits recorded"));
        panel(matrices, LEFT, top, right, bottom);
        if (splits.rows > 0) {
            splits.table.alpha(alpha).render(matrices, this.textRenderer, LEFT + PADDING, top + PADDING, maxWidth,
                    contentBottom(), mouseX, mouseY, false);
        } else {
            text(matrices, "No splits recorded", LEFT + PADDING, top + PADDING, Colors.MUTED);
        }

        sideLeft = right + GAP;
        sideTop = cardsBeside ? cards(matrices, sideLeft, top) + GAP : top;
    }

    // splits

    private static final class Splits {
        final TextTable table = new TextTable();
        int rows = 0;
    }

    private Splits splits(int maxWidth) {
        Splits splits = splits(maxWidth, false);
        return splits != null ? splits : splits(maxWidth, true);
    }

    // null when there's no room for the gaps: then the times themselves show who was faster
    private Splits splits(int maxWidth, boolean colorTimes) {
        boolean versus = summary.ranked && summary.opponentName != null;
        Splits splits = new Splits();
        TextTable table = splits.table;
        table.column("Split");
        table.column(versus ? "You" : "Time").alignRight();
        if (versus) table.column(opponentName()).alignRight();
        TextTable.Column difference = table.column(versus ? "Gap" : "Took").alignRight().optional();

        for (String split : RunRecorder.trackedSplits()) {
            Long mine = summary.playerSplits.get(split);
            Long theirs = summary.opponentSplits.get(split);
            if (mine == null && theirs == null) continue;
            splits.rows++;
            TextTable.Cell name = cell(RunLabels.split(split).getString(), Colors.TEXT);
            if (!versus) {
                table.row(name, time(mine, Colors.TEXT), cell(mine != null ? RunLabels.tenths(took(mine)) : "", Colors.MUTED));
                continue;
            }
            table.row(name,
                    time(mine, !colorTimes ? Colors.TEXT : faster(mine, theirs) ? Colors.GOOD : Colors.MUTED),
                    time(theirs, colorTimes && faster(theirs, mine) ? Colors.GOOD : Colors.MUTED),
                    mine == null || theirs == null ? cell("", Colors.MUTED)
                            : cell(RunLabels.gap(mine - theirs), mine <= theirs ? Colors.GOOD : Colors.BAD));
        }
        table.width(this.textRenderer, maxWidth);
        return colorTimes || !versus || table.shows(difference) ? splits : null;
    }

    private static TextTable.Cell time(Long time, int color) {
        return time != null ? cell(RunLabels.time(time), color) : cell(NO_TIME, Colors.MUTED);
    }

    private static boolean faster(Long time, Long other) {
        return time != null && (other == null || time <= other);
    }

    // since the split before it, which isn't always the one above: a fortress can come before the bastion
    private long took(long time) {
        long before = 0;
        for (Map.Entry<String, Long> split : summary.playerSplits.entrySet()) {
            if (split.getValue() < time) before = Math.max(before, split.getValue());
        }
        return time - before;
    }

    private String opponentName() {
        String name = summary.opponentName;
        if (this.textRenderer.getWidth(name) <= MAX_NAME_WIDTH) return name;
        return this.textRenderer.trimToWidth(name, MAX_NAME_WIDTH - this.textRenderer.getWidth("...")) + "...";
    }

    // rating

    private boolean hasElo() {
        return summary.ranked && summary.newElo != null;
    }

    private boolean hasPp() {
        return !Double.isNaN(summary.ppAwarded) && summary.ppAwarded > 0;
    }

    private String eloDelta() {
        return (summary.eloDelta > 0 ? "+" : "") + summary.eloDelta;
    }

    private int eloDeltaColor() {
        return summary.eloDelta > 0 ? Colors.GOOD : summary.eloDelta < 0 ? Colors.BAD : Colors.MUTED;
    }

    private String ppTotal() {
        return Double.isNaN(summary.newTotalPP) ? "" : RunLabels.pp(summary.newTotalPP) + " total";
    }

    // returns where they end
    private int cards(MatrixStack matrices, int left, int top) {
        int width = this.width - LEFT - left;
        if (summary.unrated || !summary.ratingKnown) {
            String error = summary.unrated ? null : RunState.lastError;
            String note = summary.unrated ? "Unrated" : error != null ? error : "Loading results...";
            width = Math.min(MAX_CARD_WIDTH, width);
            List<StringRenderable> lines = this.textRenderer.wrapLines(new LiteralText(note), width - 2 * PADDING);
            int bottom = top + 2 * PADDING + lines.size() * TextTable.ROW_HEIGHT - 3;
            panel(matrices, left, top, left + width, bottom);
            int y = top + PADDING;
            for (StringRenderable line : lines) {
                this.textRenderer.drawWithShadow(matrices, line, left + PADDING, y,
                        withAlpha(error != null ? Colors.BAD : Colors.MUTED, alpha));
                y += TextTable.ROW_HEIGHT;
            }
            return bottom;
        }

        boolean both = hasElo() && hasPp();
        boolean sideBySide = both && width >= 2 * MIN_SIDE_WIDTH + GAP;
        int cardWidth = Math.min(MAX_CARD_WIDTH, sideBySide ? (width - GAP) / 2 : width);
        int y = top;
        if (hasElo()) {
            card(matrices, left, y, cardWidth, summary.mixed ? "Mixed elo" : "Elo", "", String.valueOf(summary.newElo), eloDelta(), eloDeltaColor());
            if (sideBySide) left += cardWidth + GAP;
            else y += CARD_HEIGHT + (both ? GAP : 0);
        }
        if (hasPp()) {
            card(matrices, left, y, cardWidth, "This run", ppTotal(), RunLabels.pp(summary.ppAwarded), "", Colors.TEXT);
            y += CARD_HEIGHT;
        }
        return y;
    }

    private void card(MatrixStack matrices, int left, int top, int width, String label, String note,
                      String value, String change, int changeColor) {
        panel(matrices, left, top, left + width, top + CARD_HEIGHT);
        int x = left + PADDING;
        drawSmall(matrices, label, x, top + PADDING, withAlpha(Colors.MUTED, alpha));
        drawSmall(matrices, note, left + width - PADDING - smallWidth(note), top + PADDING, withAlpha(Colors.MUTED, alpha));
        big(matrices, new LiteralText(value), x, top + PADDING + 11, Colors.TEXT);
        text(matrices, change, x + 2 * this.textRenderer.getWidth(value) + 5, top + PADDING + 18, changeColor);
    }

    // the same on one line, for windows with no room for cards. returns where the next thing goes
    private int ratingLine(MatrixStack matrices, int y) {
        y -= 3;
        if (summary.unrated || !summary.ratingKnown) {
            String error = summary.unrated ? null : RunState.lastError;
            text(matrices, summary.unrated ? "Unrated" : error != null ? error : "Loading results...", LEFT, y,
                    error != null ? Colors.BAD : Colors.MUTED);
            return y + LINE + 3;
        }
        List<String> parts = new ArrayList<>();
        if (hasElo()) parts.add(summary.newElo + (summary.mixed ? " Mixed elo (" : " elo (") + eloDelta() + ")");
        if (hasPp()) parts.add(RunLabels.pp(summary.ppAwarded) + (ppTotal().isEmpty() ? "" : " (" + ppTotal() + ")"));
        if (parts.isEmpty()) return y + 3;
        text(matrices, String.join(", ", parts), LEFT, y, Colors.TEXT);
        return y + LINE + 3;
    }
}
