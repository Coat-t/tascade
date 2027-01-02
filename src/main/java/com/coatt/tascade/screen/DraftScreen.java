package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.Main;
import com.coatt.tascade.chat.MatchChatDock;
import com.coatt.tascade.chat.MatchChatOverlay;
import com.coatt.tascade.hud.HudScale;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.modifier.RunModifier;
import com.coatt.tascade.network.DraftState;
import com.coatt.tascade.network.RunState;
import com.coatt.tascade.network.TascadeClient;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.Rect2i;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.World;

import java.util.List;

@Environment(EnvType.CLIENT)
public class DraftScreen extends TascadeScreen implements MatchChatDock {
    private static final Identifier DRAFT_BACKGROUND = Main.id("textures/gui/background_draft.png");
    private static final int TOP_MARGIN = 10;
    private static final int CARDS = 3;
    private static final int CARD_WIDTH = 116;
    private static final int CARD_HEIGHT = 84;
    private static final int CARD_GAP = 10;
    private static final int SEED_ICON = 20;
    private static final int MODIFIER_FRAME = 18;
    private static final int MINI_WIDTH = 46;
    private static final int MINI_HEIGHT = 22;
    private static final int MINI_GAP = 4;
    private static final float MINI_ICON_SCALE = 1.5f;
    private static final int FACE = 8;
    // from the top of the opponent's name to the bottom of the card buttons
    private static final int CONTENT_HEIGHT = 166;
    private static final long SLIDE_MS = 350;
    private static final long BONUS_DELAY_MS = 800;
    // the server counts from 5, the cards slide in before this
    private static final int COUNTDOWN_FROM = 3;
    private static final int DIMMED = 0xB0101414;

    private final Screen parent;
    private final ButtonWidget[] cardButtons = new ButtonWidget[CARDS];
    private DraftState draft = RunState.draft;
    private long doneAtMs = 0;
    private ButtonWidget forfeitButton;
    private boolean confirmingForfeit = false;
    private boolean forfeited = false;
    private int top;
    private int cardsLeft;
    private int cardsTop;
    private RunModifier hovered;
    private RegistryKey<World> hoveredDimension;

    public DraftScreen(Screen parent) {
        super(new LiteralText("Draft"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        top = TOP_MARGIN + Math.max(0, (this.height - TOP_MARGIN - 36 - CONTENT_HEIGHT) / 3);
        cardsLeft = (this.width - CARDS * CARD_WIDTH - (CARDS - 1) * CARD_GAP) / 2;
        cardsTop = top + CONTENT_HEIGHT - 24 - CARD_HEIGHT;
        for (int i = 0; i < CARDS; i++) {
            int index = i;
            cardButtons[i] = this.addButton(new ButtonWidget(cardX(i), cardsTop + CARD_HEIGHT + 4, CARD_WIDTH, 20,
                    LiteralText.EMPTY, buttonWidget -> TascadeClient.getInstance().chooseInDraft(draft.mine.get(index).type)));
        }
        forfeitButton = this.addButton(new ButtonWidget(14, TOP_MARGIN, 80, 20,
                new LiteralText(confirmingForfeit ? "Are you sure?" : "Forfeit"), buttonWidget -> {
                    if (confirmingForfeit) {
                        TascadeClient.getInstance().forfeitDraft();
                        forfeited = true;
                        updateButtons();
                        return;
                    }
                    confirmingForfeit = true;
                    buttonWidget.setMessage(new LiteralText("Are you sure?"));
                }, this::forfeitTooltip));
        updateButtons();
    }

    private int cardX(int index) {
        return cardsLeft + index * (CARD_WIDTH + CARD_GAP);
    }

    @Override
    public void tick() {
        DraftState latest = RunState.draft;
        if (latest == null) {
            // a started match takes the screen itself
            if (!RunState.isRanked()) this.client.openScreen(parent);
            return;
        }
        draft = latest;
        updateButtons();
    }

    private void forfeitTooltip(ButtonWidget button, MatrixStack matrices, int mouseX, int mouseY) {
        int seconds = RunState.secondsUntilDraftForfeit();
        if (button.active || seconds == 0) return;
        this.renderTooltip(matrices, new LiteralText("You can forfeit in " + seconds
                + (seconds == 1 ? " second" : " seconds")), mouseX, mouseY);
    }

    private void updateButtons() {
        forfeitButton.active = !forfeited && RunState.secondsUntilDraftForfeit() == 0;
        boolean ban = DraftState.BAN.equals(draft.phase);
        boolean online = TascadeClient.getInstance().isOnline();
        for (int i = 0; i < CARDS; i++) {
            ButtonWidget button = cardButtons[i];
            button.visible = !draft.isDone() && i < draft.mine.size();
            if (!button.visible) continue;
            DraftState.Pair pair = draft.mine.get(i);
            button.active = online && !draft.chosen && !pair.isBanned() && !pair.isPicked();
            button.setMessage(new LiteralText(pair.isBanned() ? "Banned" : pair.isPicked() ? "Picked" : ban ? "Ban" : "Pick"));
        }
    }

    @Override
    protected Identifier backgroundImage() {
        return DRAFT_BACKGROUND;
    }

    @Override
    public Rect2i matchChatArea() {
        int chatTop = cardsTop + CARD_HEIGHT + 4 + 20 + 6;
        return new Rect2i(14, chatTop, Math.min(MatchChatOverlay.width(this.client), this.width - 28),
                this.height - 10 - chatTop);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        hovered = null;
        renderOpponent(matrices, mouseX, mouseY);

        int lineY = cardsTop - 12;
        this.textRenderer.drawWithShadow(matrices, phaseLabel(), cardsLeft, lineY,
                DraftState.BAN.equals(draft.phase) ? Colors.BAD : Colors.ACCENT);
        if (draft.isDone()) {
            if (doneAtMs == 0) doneAtMs = System.currentTimeMillis();
            renderPick(matrices, 0, draft.pickedOverworld, mouseX, mouseY);
            renderPick(matrices, 1, draft.pickedBastion, mouseX, mouseY);
            renderDecrease(matrices, slide(this.width, cardX(2), BONUS_DELAY_MS), mouseX, mouseY);
        } else {
            String status = !RunState.connected ? QueueStatus.connection()
                    : draft.opponentChosen ? "Opponent is ready" : "Opponent is choosing...";
            this.textRenderer.drawWithShadow(matrices, status,
                    this.width - cardsLeft - this.textRenderer.getWidth(status), lineY, QueueStatus.connectionColor());
            for (int i = 0; i < Math.min(CARDS, draft.mine.size()); i++) {
                renderCard(matrices, cardX(i), cardsTop, draft.mine.get(i), mouseX, mouseY);
            }
        }
        super.render(matrices, mouseX, mouseY, delta);
        if (hovered != null) {
            this.renderTooltip(matrices, RunModifiersScreen.details(this.textRenderer, hovered, hoveredDimension), mouseX, mouseY);
        }
    }

    private String phaseLabel() {
        if (draft.isDone()) {
            int seconds = RunState.countdownSeconds;
            return seconds > 0 && seconds <= COUNTDOWN_FROM ? "Starting in " + seconds + "s" : "Draft complete";
        }
        long seconds = Math.max(0, (draft.endsAtMs - System.currentTimeMillis() + 999) / 1000);
        return (DraftState.BAN.equals(draft.phase) ? "Ban" : "Pick") + " phase (" + seconds + "s)";
    }

    private void renderOpponent(MatrixStack matrices, int mouseX, int mouseY) {
        String name = RunState.opponentName + " (" + RunState.opponentElo + " elo)";
        int x = (this.width - FACE - 4 - this.textRenderer.getWidth(name)) / 2;
        PlayerHeads.draw(matrices, RunState.opponentUuid, x, top, FACE);
        this.textRenderer.drawWithShadow(matrices, name, x + FACE + 4, top, Colors.TEXT);
        if (draft.isDone()) return;

        List<DraftState.Pair> pairs = draft.theirs;
        int miniX = (this.width - pairs.size() * (MINI_WIDTH + MINI_GAP) + MINI_GAP) / 2;
        int miniY = top + 13;
        for (DraftState.Pair pair : pairs) {
            fill(matrices, miniX, miniY, miniX + MINI_WIDTH, miniY + MINI_HEIGHT, Colors.PANEL);
            SeedIcon icon = SeedIcon.byType(pair.type);
            if (icon != null) renderMiniIcon(matrices, icon, miniX + 13, miniY + MINI_HEIGHT / 2);
            if (pair.modifier != null) renderModifierIcon(matrices, pair.modifier, miniX + 25, miniY + 2);
            renderStatus(matrices, pair, miniX, miniY, MINI_WIDTH, MINI_HEIGHT);
            hover(pair.modifier, pair.dimension, miniX, miniY, MINI_WIDTH, MINI_HEIGHT, mouseX, mouseY);
            miniX += MINI_WIDTH + MINI_GAP;
        }
    }

    private void renderMiniIcon(MatrixStack matrices, SeedIcon icon, int centerX, int centerY) {
        // whole screen pixels per icon pixel, or some would come out wider than others
        float scale = HudScale.snapToScreenPixel(this.client, MINI_ICON_SCALE);
        float half = SeedIcon.SIZE * scale / 2;
        matrices.push();
        matrices.translate(HudScale.snapToScreenPixel(this.client, centerX - half),
                HudScale.snapToScreenPixel(this.client, centerY - half), 0);
        matrices.scale(scale, scale, 1f);
        icon.draw(matrices, 0, 0, SeedIcon.SIZE);
        matrices.pop();
    }

    // from the bottom if this player picked it, from the top if the opponent did
    private void renderPick(MatrixStack matrices, int index, DraftState.Pair pair, int mouseX, int mouseY) {
        int from = pair != null && pair.byMe ? this.height : -CARD_HEIGHT;
        renderCard(matrices, cardX(index), slide(from, cardsTop, 0), pair, mouseX, mouseY);
    }

    private int slide(int from, int to, long delayMs) {
        float progress = MathHelper.clamp((System.currentTimeMillis() - doneAtMs - delayMs) / (float) SLIDE_MS, 0f, 1f);
        float left = (float) Math.pow(1 - progress, 3);
        return Math.round(to + (from - to) * left);
    }

    private void renderCard(MatrixStack matrices, int x, int y, DraftState.Pair pair, int mouseX, int mouseY) {
        int center = x + CARD_WIDTH / 2;
        fill(matrices, x, y, x + CARD_WIDTH, y + CARD_HEIGHT, Colors.PANEL);
        if (pair == null) return;
        SeedIcon icon = SeedIcon.byType(pair.type);
        if (icon != null) icon.draw(matrices, center - SEED_ICON / 2, y + 7, SEED_ICON);
        drawCenteredString(matrices, this.textRenderer, icon != null ? icon.label : RunLabels.seedType(pair.type),
                center, y + 31, Colors.TEXT);
        if (pair.modifier != null) renderModifier(matrices, pair.modifier, center, y + 46);
        renderStatus(matrices, pair, x, y, CARD_WIDTH, CARD_HEIGHT);
        hover(pair.modifier, pair.dimension, x, y, CARD_WIDTH, CARD_HEIGHT, mouseX, mouseY);
    }

    private void renderDecrease(MatrixStack matrices, int x, int mouseX, int mouseY) {
        fill(matrices, x, cardsTop, x + CARD_WIDTH, cardsTop + CARD_HEIGHT, Colors.PANEL);
        if (draft.decrease == null) return;
        drawCenteredString(matrices, this.textRenderer, "Bonus", x + CARD_WIDTH / 2, cardsTop + 31, Colors.TEXT);
        renderModifier(matrices, draft.decrease, x + CARD_WIDTH / 2, cardsTop + 46);
        hover(draft.decrease, null, x, cardsTop, CARD_WIDTH, CARD_HEIGHT, mouseX, mouseY);
    }

    private void renderModifier(MatrixStack matrices, RunModifier modifier, int center, int y) {
        renderModifierIcon(matrices, modifier, center - MODIFIER_FRAME / 2, y);
        drawCenteredString(matrices, this.textRenderer, modifier.name, center, y + MODIFIER_FRAME + 4, modifier.type.color);
    }

    private void renderModifierIcon(MatrixStack matrices, RunModifier modifier, int x, int y) {
        RunModifiersScreen.outline(matrices, x, y, MODIFIER_FRAME, MODIFIER_FRAME, Colors.opaque(modifier.type.color));
        this.itemRenderer.renderInGui(modifier.icon(), x + 1, y + 1);
    }

    private void renderStatus(MatrixStack matrices, DraftState.Pair pair, int x, int y, int width, int height) {
        if (pair.isPicked() && !draft.isDone()) {
            RunModifiersScreen.outline(matrices, x, y, width, height, Colors.opaque(Colors.ACCENT));
        }
        if (!pair.isBanned()) return;
        matrices.push();
        // in front of the item, which is drawn well off the GUI plane
        matrices.translate(0, 0, 300);
        fill(matrices, x, y, x + width, y + height, DIMMED);
        RunModifiersScreen.outline(matrices, x, y, width, height, Colors.opaque(Colors.BAD));
        matrices.pop();
    }

    private void hover(RunModifier modifier, RegistryKey<World> dimension, int x, int y, int width, int height,
                       int mouseX, int mouseY) {
        if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height) return;
        hovered = modifier;
        hoveredDimension = dimension;
    }
}
