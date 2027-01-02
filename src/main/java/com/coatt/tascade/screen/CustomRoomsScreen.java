package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.network.RoomState;
import com.coatt.tascade.network.TascadeClient;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;

@Environment(EnvType.CLIENT)
public class CustomRoomsScreen extends TascadeScreen {
    private static final int BUTTON_WIDTH = 150;
    private static final int PANEL_PADDING = 10;
    private static final int PANEL_HEIGHT = 104;

    private final Screen parent;
    private ButtonWidget createButton;
    private ButtonWidget joinButton;
    private boolean requested = false;
    private long requestedAtMs = 0;
    private int panelTop;

    public CustomRoomsScreen(Screen parent) {
        super(new LiteralText("Custom Rooms"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        panelTop = (this.height - PANEL_HEIGHT) / 2;
        int left = (this.width - BUTTON_WIDTH) / 2;
        int bottom = panelTop + PANEL_HEIGHT - PANEL_PADDING - 20;
        createButton = this.addButton(new ButtonWidget(left, bottom - 24, BUTTON_WIDTH, 20,
                new LiteralText("Create room"), buttonWidget -> {
                    requested = true;
                    requestedAtMs = System.currentTimeMillis();
                    TascadeClient.getInstance().createRoom();
                }, this::offlineTooltip));
        joinButton = this.addButton(new ButtonWidget(left, bottom, BUTTON_WIDTH, 20,
                new LiteralText("Join with code"), buttonWidget -> this.client.openScreen(new JoinRoomScreen(this, parent)),
                this::offlineTooltip));
        this.addButton(new ButtonWidget(14, this.height - 20 - 10, 80, 20, new LiteralText("Back"),
                buttonWidget -> onClose()));
        updateButtons();
    }

    @Override
    public void tick() {
        super.tick();
        if (RoomState.inRoom()) {
            this.client.openScreen(new RoomLobbyScreen(parent));
            return;
        }
        if (requested && !TascadeClient.roomRequestPending()) requested = false;
        updateButtons();
    }

    private void updateButtons() {
        boolean pending = TascadeClient.roomRequestPending();
        boolean usable = TascadeClient.getInstance().isOnline() && !pending;
        createButton.active = usable;
        createButton.setMessage(new LiteralText(pending && requested ? "Creating..." : "Create room"));
        joinButton.active = usable;
    }

    @Override
    public void onClose() {
        this.client.openScreen(parent);
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        renderTopBar(matrices);
        int left = (this.width - BUTTON_WIDTH) / 2 - PANEL_PADDING;
        panel(matrices, left, panelTop, this.width - left, panelTop + PANEL_HEIGHT, 1f);
        drawCenteredText(matrices, this.textRenderer, this.title, this.width / 2, panelTop + PANEL_PADDING, Colors.ACCENT);

        int y = panelTop + PANEL_PADDING + 14;
        String error = RoomState.lastError;
        if (error != null && requestedAtMs > 0 && RoomState.lastErrorAtMs >= requestedAtMs) {
            for (StringRenderable line : this.textRenderer.wrapLines(new LiteralText(error), BUTTON_WIDTH)) {
                if (y + 9 > createButton.y) break;
                drawCenteredString(matrices, this.textRenderer, line.getString(), this.width / 2, y, Colors.BAD);
                y += 10;
            }
        } else {
            drawCenteredString(matrices, this.textRenderer, "Private races with friends", this.width / 2, y, Colors.MUTED);
        }
        super.render(matrices, mouseX, mouseY, delta);
    }
}
