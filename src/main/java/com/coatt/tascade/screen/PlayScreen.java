package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.hud.HudScale;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.modifier.RunModifiers;
import com.coatt.tascade.network.RoomState;
import com.coatt.tascade.network.RunState;
import com.coatt.tascade.network.TascadeClient;
import com.coatt.tascade.replay.gui.Icon;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;
import org.json.JSONArray;
import org.lwjgl.glfw.GLFW;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

@Environment(EnvType.CLIENT)
public class PlayScreen extends TascadeScreen {
    private static final int LEFT = 14;
    private static final int TOP_BAR_BOTTOM = TOP_BAR_HEIGHT + 8;
    private static final int MAX_PANEL_WIDTH = 170;
    private static final int PANEL_HEIGHT = 120;
    private static final int PANEL_GAP = 12;
    private static final int PANELS = 3;
    private static final int PANEL_PADDING = 10;
    private static final int CONTENT_TOP = 32;
    private static final int ROOMS_BUTTON_WIDTH = 90;

    private static final int RECENT_MATCHES = 5;
    private static final int RESULT_SIZE = 14;
    private static final int RESULT_GAP = 3;

    // delay so a misclick can still be cancelled
    private static final long SOLO_COUNTDOWN_MS = 3_000;
    private static final long SOLO_START_TIMEOUT_MS = 15_000;
    private static final long QUEUE_POLL_MS = 5_000;
    private static final long QUEUE_POLL_TIMEOUT_MS = 15_000;

    private final Screen parent;
    private final BackendReply profile = new BackendReply();
    private final VersusMode ranked = new VersusMode(false);
    private final VersusMode mixed = new VersusMode(true);
    private long queuePolledAtMs = 0;
    private boolean queuePollPending = false;

    private ButtonWidget soloButton;
    private long soloCountdownStartMs = -1;
    private long soloStartedAtMs = -1;
    private int buttonY;
    private ButtonWidget roomsButton;
    private int panelTop;
    private int panelWidth;
    private int soloLeft;

    public PlayScreen(Screen parent) {
        super(new LiteralText("Play"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(MAX_PANEL_WIDTH, (this.width - 2 * LEFT - (PANELS - 1) * PANEL_GAP) / PANELS);
        soloLeft = (this.width - PANELS * panelWidth - (PANELS - 1) * PANEL_GAP) / 2;
        ranked.left = soloLeft + panelWidth + PANEL_GAP;
        mixed.left = ranked.left + panelWidth + PANEL_GAP;
        int bottom = this.height - 20 - 10 - 6;
        panelTop = TOP_BAR_BOTTOM + Math.max(0, (bottom - TOP_BAR_BOTTOM - PANEL_HEIGHT) / 2);
        buttonY = panelTop + PANEL_HEIGHT - PANEL_PADDING - 20;
        // vanilla buttons draw an odd width one pixel short
        int buttonWidth = (panelWidth - 2 * PANEL_PADDING) / 2 * 2;

        this.addButton(new ButtonWidget(LEFT, this.height - 20 - 10, 80, 20, new LiteralText("Back"),
                buttonWidget -> onClose()));
        boolean anyPicked = !RunModifiers.picked().isEmpty();
        FlatButton modifiersButton = this.addButton(new FlatButton(soloLeft + PANEL_PADDING, buttonY - 24,
                anyPicked ? 20 : buttonWidth, 20, new LiteralText("Run Modifiers"),
                buttonWidget -> this.client.openScreen(new RunModifiersScreen(this)),
                (button, matrices, mouseX, mouseY) -> {
                    if (anyPicked) this.renderTooltip(matrices, button.getMessage(), mouseX, mouseY);
                }));
        if (anyPicked) modifiersButton.icon = Icon.SETTINGS;
        soloButton = this.addButton(new ButtonWidget(soloLeft + PANEL_PADDING, buttonY, buttonWidth, 20,
                new LiteralText("New run"), buttonWidget -> soloCountdownStartMs =
                        soloCountdownStartMs < 0 ? System.currentTimeMillis() : -1,
                this::runTooltip));
        addQueueButton(ranked, buttonWidth);
        addQueueButton(mixed, buttonWidth);
        roomsButton = this.addButton(new ButtonWidget(this.width - LEFT - ROOMS_BUTTON_WIDTH, this.height - 20 - 10,
                ROOMS_BUTTON_WIDTH, 20, new LiteralText("Custom Rooms"), buttonWidget -> this.client.openScreen(
                        RoomState.inRoom() ? new RoomLobbyScreen(this) : new CustomRoomsScreen(this))));
        updateButtons();

        // init runs again on resize, only the first one fetches
        if (!profile.requested()) {
            TascadeClient tascade = TascadeClient.getInstance();
            tascade.requestProfile(null, 1, profile.request());
            // a few extra, in case some of the latest were cancelled
            tascade.requestHistory(null, "ranked", 1, RECENT_MATCHES * 2, ranked.history.request());
            tascade.requestHistory(null, "mixed", 1, RECENT_MATCHES * 2, mixed.history.request());
            pollQueue();
        }
    }

    private void addQueueButton(VersusMode mode, int width) {
        mode.button = this.addButton(new ButtonWidget(mode.left + PANEL_PADDING, buttonY, width, 20,
                new LiteralText(mode.buttonLabel()), buttonWidget -> {
                    TascadeClient.getInstance().joinQueue(mode.mixed);
                    this.client.openScreen(new QueueScreen(this));
                }, this::runTooltip));
    }

    @Override
    public void tick() {
        super.tick();
        if (!RoomState.inRoom() && RoomState.removedReason != null) {
            this.client.openScreen(RoomLobbyScreen.removedNotice(this));
            return;
        }
        updateButtons();
        if (soloCountdownStartMs >= 0 && System.currentTimeMillis() - soloCountdownStartMs >= SOLO_COUNTDOWN_MS) {
            soloCountdownStartMs = -1;
            soloStartedAtMs = System.currentTimeMillis();
            TascadeClient.getInstance().startSoloRun();
            updateButtons();
            return;
        }
        long sincePoll = System.currentTimeMillis() - queuePolledAtMs;
        if (sincePoll >= QUEUE_POLL_MS && (!queuePollPending || sincePoll >= QUEUE_POLL_TIMEOUT_MS)) pollQueue();
    }

    private void pollQueue() {
        queuePolledAtMs = System.currentTimeMillis();
        queuePollPending = true;
        TascadeClient.getInstance().requestQueueInfo(reply -> {
            queuePollPending = false;
            if (reply.has("error")) return;
            ranked.queueSize = reply.optInt("size", 0);
            mixed.queueSize = reply.optInt("mixed", 0);
        });
    }

    private void updateButtons() {
        boolean online = TascadeClient.getInstance().isOnline();
        boolean inRoom = RoomState.inRoom();
        if (soloStartedAtMs >= 0 && (RunState.lastError != null
                || System.currentTimeMillis() - soloStartedAtMs >= SOLO_START_TIMEOUT_MS)) {
            soloStartedAtMs = -1;
        }
        boolean starting = soloStartedAtMs >= 0;
        soloButton.active = online && !inRoom && !starting;
        if (!soloButton.active) soloCountdownStartMs = -1;
        soloButton.setMessage(new LiteralText(starting ? "Starting..."
                : soloCountdownStartMs >= 0 ? "Cancel (" + soloSecondsLeft() + ")" : "New run"));
        for (VersusMode mode : new VersusMode[] {ranked, mixed}) {
            mode.button.active = RunState.isQueued() ? mode.queued()
                    : online && !inRoom && RunModifiers.queueRefusal(mode.mixed) == null;
            mode.button.setMessage(new LiteralText(mode.buttonLabel()));
        }
        roomsButton.setMessage(new LiteralText(inRoom ? "Open Room" : "Custom Rooms"));
    }

    private void runTooltip(ButtonWidget button, MatrixStack matrices, int mouseX, int mouseY) {
        if (button.active) {
            if (button == soloButton && RunState.isQueued() && soloCountdownStartMs < 0) {
                this.renderTooltip(matrices, this.textRenderer.wrapLines(new LiteralText(
                        "You stay in the " + QueueStatus.mode() + " queue. When a match starts, this run is abandoned."), 200),
                        mouseX, mouseY);
            }
            return;
        }
        if (button == soloButton && soloStartedAtMs >= 0) return;
        if (RoomState.inRoom()) {
            this.renderTooltip(matrices, new LiteralText("Leave your room first."), mouseX, mouseY);
            return;
        }
        if (button != soloButton && RunState.isQueued()) {
            this.renderTooltip(matrices, new LiteralText("You're in the " + QueueStatus.mode() + " queue."), mouseX, mouseY);
            return;
        }
        String refusal = button == soloButton ? null : RunModifiers.queueRefusal(button == mixed.button);
        if (refusal != null && TascadeClient.getInstance().isOnline()) {
            this.renderTooltip(matrices, this.textRenderer.wrapLines(new LiteralText(refusal), 200), mouseX, mouseY);
            return;
        }
        offlineTooltip(button, matrices, mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && soloCountdownStartMs >= 0) {
            soloCountdownStartMs = -1;
            updateButtons();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void removed() {
        soloCountdownStartMs = -1;
        super.removed();
    }

    @Override
    public void onClose() {
        if (this.client != null) {
            this.client.openScreen(this.parent);
        }
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        renderTopBar(matrices);
        renderSoloPanel(matrices);
        renderVersusPanel(matrices, ranked);
        renderVersusPanel(matrices, mixed);
        List<StringRenderable> pickedTooltip = RunModifiersScreen.renderPicked(matrices, this.client,
                soloLeft + PANEL_PADDING + 24, panelWidth - 2 * PANEL_PADDING - 24, buttonY - 23, mouseX, mouseY);
        super.render(matrices, mouseX, mouseY, delta);
        if (pickedTooltip != null) this.renderTooltip(matrices, pickedTooltip, mouseX, mouseY);
    }

    private void renderSoloPanel(MatrixStack matrices) {
        int center = panel(matrices, soloLeft, "Solo mode");
        int y = panelTop + CONTENT_TOP;
        drawSmallCentered(matrices, "Personal Best", center, y, Colors.MUTED);
        y += 12;

        JSONObject data = profile.data();
        JSONObject stats = data != null ? data.optJSONObject("stats") : null;
        if (stats != null && !stats.isNull("bestRtaMs")) {
            drawCentered(matrices, RunLabels.time(stats.optLong("bestRtaMs")), center, y, Colors.TEXT);
        } else if (data == null && profile.failure() == null) {
            drawCentered(matrices, "Loading...", center, y, Colors.MUTED);
        } else {
            drawCentered(matrices, "-", center, y, Colors.MUTED);
        }
    }

    private long soloSecondsLeft() {
        long left = SOLO_COUNTDOWN_MS - (System.currentTimeMillis() - soloCountdownStartMs);
        return Math.max(1, (left + 999) / 1000);
    }

    private void renderVersusPanel(MatrixStack matrices, VersusMode mode) {
        int center = panel(matrices, mode.left, mode.mixed ? "Tascade Mixed" : "Ranked mode");
        int y = panelTop + CONTENT_TOP;
        int queueSize = mode.queueSize;
        String queue = queueSize < 0 ? "..." : queueSize + (queueSize == 1 ? " player" : " players") + " in queue";
        drawCentered(matrices, queue, center, y, Colors.TEXT);
        y += 18;
        drawSmallCentered(matrices, "Match history", center, y, Colors.MUTED);
        y += 11;

        JSONObject data = mode.history.data();
        if (data == null) {
            String note = mode.history.failure() == null ? "Loading..." : "-";
            drawCentered(matrices, note, center, y + 3, Colors.MUTED);
            return;
        }
        List<JSONObject> recent = recentResults(data.optJSONArray("entries"));
        if (recent.isEmpty()) {
            drawCentered(matrices, "No matches yet", center, y + 3, Colors.MUTED);
            return;
        }
        int rowWidth = recent.size() * RESULT_SIZE + (recent.size() - 1) * RESULT_GAP;
        int x = center - rowWidth / 2;
        for (JSONObject match : recent) {
            drawResult(matrices, match, x, y);
            x += RESULT_SIZE + RESULT_GAP;
        }
    }

    private static List<JSONObject> recentResults(JSONArray entries) {
        List<JSONObject> recent = new ArrayList<>();
        if (entries == null) return recent;
        for (int i = 0; i < entries.length() && recent.size() < RECENT_MATCHES; i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null && !"CANCELED".equals(entry.optString("result"))) recent.add(entry);
        }
        return recent;
    }

    private void drawResult(MatrixStack matrices, JSONObject match, int x, int y) {
        String letter;
        int color;
        if ("DRAW".equals(match.optString("result"))) {
            letter = "D";
            color = Colors.MUTED;
        } else if (match.optBoolean("isWinner")) {
            letter = "W";
            color = Colors.GOOD;
        } else {
            letter = "L";
            color = Colors.BAD;
        }
        fill(matrices, x, y, x + RESULT_SIZE, y + RESULT_SIZE, Colors.opaque(color));
        int letterX = x + (RESULT_SIZE - this.textRenderer.getWidth(letter) + 1) / 2;
        this.textRenderer.draw(matrices, letter, letterX, y + 3, Colors.ON_COLOR);
    }

    private int panel(MatrixStack matrices, int left, String title) {
        fill(matrices, left, panelTop, left + panelWidth, panelTop + PANEL_HEIGHT, Colors.PANEL);
        int center = left + panelWidth / 2;
        drawCentered(matrices, title, center, panelTop + PANEL_PADDING, Colors.ACCENT);
        return center;
    }

    private void drawCentered(MatrixStack matrices, String text, int center, int y, int color) {
        this.textRenderer.drawWithShadow(matrices, text, center - this.textRenderer.getWidth(text) / 2f, y, color);
    }

    private void drawSmallCentered(MatrixStack matrices, String text, int center, int y, int color) {
        float scale = HudScale.oneStepSmaller(this.client);
        float width = this.textRenderer.getWidth(text) * scale;
        matrices.push();
        matrices.translate(HudScale.snapToScreenPixel(this.client, center - width / 2),
                HudScale.snapToScreenPixel(this.client, y), 0);
        matrices.scale(scale, scale, 1f);
        this.textRenderer.drawWithShadow(matrices, text, 0, 0, color);
        matrices.pop();
    }

    private static final class VersusMode {
        final boolean mixed;
        final BackendReply history = new BackendReply();
        int queueSize = -1;
        int left;
        ButtonWidget button;

        VersusMode(boolean mixed) {
            this.mixed = mixed;
        }

        boolean queued() {
            return RunState.isQueued() && RunState.mixed == mixed;
        }

        String buttonLabel() {
            return queued() ? "View queue" : "Start queuing";
        }
    }
}
