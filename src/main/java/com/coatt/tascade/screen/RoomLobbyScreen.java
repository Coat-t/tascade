package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.TascadeConfig;
import com.coatt.tascade.chat.MatchChatDock;
import com.coatt.tascade.chat.MatchChatOverlay;
import com.coatt.tascade.hud.HudScale;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.modifier.RunModifier;
import com.coatt.tascade.modifier.RunModifiers;
import com.coatt.tascade.network.RoomState;
import com.coatt.tascade.network.TascadeClient;
import com.coatt.tascade.replay.gui.Icon;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.Rect2i;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.LiteralText;
import net.minecraft.text.MutableText;
import net.minecraft.text.StringRenderable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Environment(EnvType.CLIENT)
public class RoomLobbyScreen extends TascadeScreen implements MatchChatDock {
    private static final int LEFT = 14;
    private static final int TITLE_Y = 28;
    private static final int STATUS_Y = 48;
    private static final int TOP = 64;
    private static final int GAP = 8;
    private static final int BUTTON_GAP = 4;
    private static final int BUTTON_PADDING = 12;
    private static final int ROW_HEIGHT = 12;
    private static final int LINE_HEIGHT = 11;
    private static final int HEADING_HEIGHT = 14;
    private static final int FACE_SIZE = 8;
    private static final int MOD_ICON_SIZE = 10;
    private static final int MOD_ICON_GAP = 2;
    private static final int MIN_NAME_WIDTH = 50;
    private static final String[] STATUSES = {"Ready", "Unready", "Racing", "Finished", "Gave up", "Offline", "Waiting"};
    private static final int PANEL_PADDING = 6;
    private static final int MIN_CHAT_HEIGHT = 41;
    private static final int MAX_CHAT_HEIGHT = 104;
    private static final int MIN_RACE_WIDTH = 126;
    private static final int MAX_RACE_WIDTH = 200;
    private static final int STRIP_STEP = RunModifiersScreen.ICON_ROW_FRAME + RunModifiersScreen.ICON_ROW_GAP;
    private static final int RESULTS_SHOWN = 3;
    private static final long ERROR_SHOWN_MS = 8_000;
    private static final long COPIED_SHOWN_MS = 2_000;

    private final Screen parent;

    private int contentBottom;
    private int membersWidth;
    private int membersBottom;
    private int raceX;
    private int raceWidth;
    private int raceButtonsTop;
    private int stripTop;
    private int stripColumns;
    private Rect2i chatArea = new Rect2i(0, 0, 0, 0);

    private ButtonWidget codeButton;
    private FlatButton readyButton;
    private FlatButton startButton;
    private boolean builtReadyCheck;
    private boolean builtPrivileged;
    private boolean builtInRoom;
    private int builtStripHeight;
    private long copiedAtMs = 0;
    private int memberScroll = 0;

    public RoomLobbyScreen(Screen parent) {
        super(new LiteralText("Room"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        RoomState.Room room = RoomState.room();
        builtInRoom = room != null;
        builtReadyCheck = room != null && room.settings.readyCheck;
        builtPrivileged = room != null && room.amPrivileged();
        if (room != null) syncModifiers(room);

        int buttonsTop = this.height - 20 - 10;
        contentBottom = buttonsTop - GAP;
        int available = this.width - 2 * LEFT;
        raceWidth = Math.max(MIN_RACE_WIDTH, Math.min(MAX_RACE_WIDTH, available * 35 / 100));
        raceX = this.width - LEFT - raceWidth;
        membersWidth = available - GAP - raceWidth;
        int chatHeight = Math.max(MIN_CHAT_HEIGHT, Math.min(MAX_CHAT_HEIGHT, (contentBottom - TOP) / 3));
        membersBottom = contentBottom - chatHeight - GAP;
        chatArea = new Rect2i(LEFT, contentBottom - chatHeight,
                Math.min(MatchChatOverlay.width(this.client), membersWidth), chatHeight);

        ButtonWidget back = place(button(new String[] {"Back"}, buttonWidget -> onClose()), LEFT, buttonsTop);
        place(button(new String[] {"Leave Room"}, buttonWidget -> leave()), back.x + back.getWidth() + BUTTON_GAP, buttonsTop);

        // racing on the right, leaving on the left
        int right = this.width - LEFT;
        readyButton = null;
        startButton = null;
        if (builtPrivileged) {
            startButton = button(new String[] {"Start Race", "Force Start"},
                    buttonWidget -> TascadeClient.getInstance().startRoomRace(), this::startTooltip);
            startButton.primary = true;
            right -= startButton.getWidth();
            place(startButton, right, buttonsTop);
            right -= BUTTON_GAP;
        }
        if (builtReadyCheck) {
            readyButton = button(new String[] {"Ready", "Not Ready"}, buttonWidget -> toggleReady());
            place(readyButton, right - readyButton.getWidth(), buttonsTop);
        }

        if (room != null) {
            addRaceButtons(room);
            addCodeButtons(room);
        }
        updateButtons();
    }

    private void addRaceButtons(RoomState.Room room) {
        int x = raceX + PANEL_PADDING;
        int width = raceWidth - 2 * PANEL_PADDING;
        int y = contentBottom - PANEL_PADDING - 20;
        // both screens report their changes by reopening this one (init)
        this.addButton(new FlatButton(x, y, width, 20, new LiteralText("Run Modifiers"),
                buttonWidget -> this.client.openScreen(new RunModifiersScreen(this))));
        stripColumns = Math.max(1, (width + RunModifiersScreen.ICON_ROW_GAP) / STRIP_STEP);
        builtStripHeight = stripHeight(room);
        stripTop = y - builtStripHeight;
        y = stripTop - 20 - BUTTON_GAP;
        this.addButton(new FlatButton(x, y, width, 20, new LiteralText(builtPrivileged ? "Room Settings" : "View Rules"),
                buttonWidget -> this.client.openScreen(new RoomSettingsScreen(this, builtPrivileged))));
        raceButtonsTop = y;
    }

    private static List<RunModifier> myModifiers(RoomState.Room room) {
        List<RunModifier> modifiers = new ArrayList<>();
        for (String id : RunModifiers.inRoom(RunModifiers.selectedIds(), room.settings.modifiers)) {
            RunModifier modifier = RunModifiers.byId(id);
            if (modifier != null) modifiers.add(modifier);
        }
        return modifiers;
    }

    private int stripHeight(RoomState.Room room) {
        int rows = (myModifiers(room).size() + stripColumns - 1) / stripColumns;
        return rows == 0 ? 0 : rows * STRIP_STEP + 2;
    }

    // what you'll play with, right above the button that changes it
    private List<StringRenderable> renderMyModifiers(MatrixStack matrices, RoomState.Room room, int mouseX, int mouseY) {
        List<RunModifier> modifiers = myModifiers(room);
        List<StringRenderable> tooltip = null;
        int y = stripTop;
        for (int i = 0; i < modifiers.size(); i += stripColumns) {
            List<RunModifier> row = modifiers.subList(i, Math.min(modifiers.size(), i + stripColumns));
            int x = raceX + (raceWidth - RunModifiersScreen.iconRowWidth(row.size())) / 2;
            RunModifier hovered = RunModifiersScreen.renderIconRow(matrices, this.client, row, x, y, mouseX, mouseY);
            if (hovered != null) {
                tooltip = modifierTooltip(hovered, hovered.id);
                if (RunModifiersScreen.forcedIn(room.settings.modifiers, hovered.id)) tooltip.add(RunModifiersScreen.forcedNote());
            }
            y += STRIP_STEP;
        }
        return tooltip;
    }

    private void addCodeButtons(RoomState.Room room) {
        boolean hidden = TascadeConfig.hideRoomCode();
        String hideLabel = hidden ? "Show the room code" : "Hide the room code, e.g. while streaming";
        FlatButton hide = new FlatButton(this.width - LEFT - 20, TITLE_Y, 20, 20, new LiteralText(hideLabel), buttonWidget -> {
            TascadeConfig.setHideRoomCode(!TascadeConfig.hideRoomCode());
            this.init(this.client, this.width, this.height);
        }, (button, matrices, mouseX, mouseY) -> this.renderTooltip(matrices, button.getMessage(), mouseX, mouseY));
        hide.icon = Icon.EYE;
        hide.iconDimmed = hidden;
        this.addButton(hide);
        String code = RoomState.shownCode(room.code);
        codeButton = button(new String[] {code, "Copied!"}, buttonWidget -> {
            RoomState.Room current = RoomState.room();
            if (current == null) return;
            this.client.keyboard.setClipboard(current.code);
            copiedAtMs = System.currentTimeMillis();
        }, (button, matrices, mouseX, mouseY) ->
                this.renderTooltip(matrices, new LiteralText("Copy the room code"), mouseX, mouseY));
        place(codeButton, hide.x - BUTTON_GAP - codeButton.getWidth(), TITLE_Y);
    }

    private ButtonWidget place(ButtonWidget button, int x, int y) {
        button.x = x;
        button.y = y;
        return this.addButton(button);
    }

    private FlatButton button(String[] labels, ButtonWidget.PressAction onPress) {
        return button(labels, onPress, ButtonWidget.EMPTY);
    }

    private FlatButton button(String[] labels, ButtonWidget.PressAction onPress, ButtonWidget.TooltipSupplier tooltip) {
        int width = 0;
        for (String label : labels) width = Math.max(width, this.textRenderer.getWidth(label));
        return new FlatButton(0, 0, Math.max(50, width + BUTTON_PADDING), 20, new LiteralText(labels[0]), onPress, tooltip);
    }

    private static void syncModifiers(RoomState.Room room) {
        RoomState.Member me = room.me();
        if (me == null) return;
        if (!new HashSet<>(RunModifiers.selectedIds()).equals(new HashSet<>(me.modifiers))) {
            TascadeClient.getInstance().sendRoomModifiers();
        }
    }

    @Override
    public void tick() {
        super.tick();
        RoomState.Room room = RoomState.room();
        if (room == null) {
            left();
            return;
        }
        if (!builtInRoom || room.settings.readyCheck != builtReadyCheck || room.amPrivileged() != builtPrivileged
                || stripHeight(room) != builtStripHeight) {
            this.init(this.client, this.width, this.height);
            return;
        }
        updateButtons();
    }

    private void updateButtons() {
        RoomState.Room room = RoomState.room();
        if (room == null) return;
        boolean lobby = RoomState.PHASE_LOBBY.equals(room.phase);
        boolean online = TascadeClient.getInstance().isOnline();
        RoomState.Member me = room.me();
        if (readyButton != null) {
            boolean ready = me != null && me.ready;
            readyButton.setMessage(new LiteralText(ready ? "Not Ready" : "Ready"));
            readyButton.primary = startButton == null && !ready;
            readyButton.active = online && me != null && !room.racing();
        }
        if (startButton != null) {
            startButton.setMessage(new LiteralText(room.settings.readyCheck && !everyoneReady(room) ? "Force Start" : "Start Race"));
            startButton.active = online && lobby;
        }
    }

    private static boolean everyoneReady(RoomState.Room room) {
        return !room.members.isEmpty() && readyCount(room) == room.members.size();
    }

    private static int readyCount(RoomState.Room room) {
        int ready = 0;
        for (RoomState.Member member : room.members) {
            if (member.ready) ready++;
        }
        return ready;
    }

    private void toggleReady() {
        RoomState.Room room = RoomState.room();
        RoomState.Member me = room != null ? room.me() : null;
        if (me != null) TascadeClient.getInstance().setRoomReady(!me.ready);
    }

    private void startTooltip(ButtonWidget button, MatrixStack matrices, int mouseX, int mouseY) {
        RoomState.Room room = RoomState.room();
        if (button.active || room == null) return;
        String why = !TascadeClient.getInstance().isOnline() ? "Reconnecting to Tascade..."
                : room.racing() ? "A race is already running." : "The race is about to start.";
        this.renderTooltip(matrices, new LiteralText(why), mouseX, mouseY);
    }

    private void leave() {
        TascadeClient.getInstance().leaveRoom();
        this.client.openScreen(parent);
    }

    private void left() {
        this.client.openScreen(removedNotice(parent));
    }

    static Screen removedNotice(Screen next) {
        String reason = RoomState.removedReason;
        if (reason == null) return next;
        RoomState.removedReason = null;
        RunNoticeScreen notice = RunNoticeScreen.removedFromRoom(next, reason);
        return notice != null ? notice : next;
    }

    @Override
    public void onClose() {
        if (this.client != null) this.client.openScreen(parent);
    }

    // drawing

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        renderTopBar(matrices);
        RoomState.Room room = RoomState.room();
        List<StringRenderable> tooltip = null;
        if (room != null) {
            renderHeader(matrices, room);
            renderRace(matrices, room);
            tooltip = renderMembers(matrices, room, mouseX, mouseY);
            List<StringRenderable> mine = renderMyModifiers(matrices, room, mouseX, mouseY);
            if (mine != null) tooltip = mine;
        }
        super.render(matrices, mouseX, mouseY, delta);
        if (tooltip != null) this.renderTooltip(matrices, tooltip, mouseX, mouseY);
    }

    private void renderHeader(MatrixStack matrices, RoomState.Room room) {
        boolean copied = System.currentTimeMillis() - copiedAtMs < COPIED_SHOWN_MS;
        codeButton.setMessage(new LiteralText(copied ? "Copied!" : RoomState.shownCode(room.code)));

        int labelX = codeButton.x - 6 - this.textRenderer.getWidth("Code");
        this.textRenderer.drawWithShadow(matrices, "Code", labelX, TITLE_Y + 6, Colors.MUTED);

        int width = labelX - GAP - LEFT;
        String name = room.settings.name;
        if (2 * this.textRenderer.getWidth(name) <= width) {
            matrices.push();
            matrices.translate(LEFT, TITLE_Y, 0);
            matrices.scale(2f, 2f, 1f);
            this.textRenderer.drawWithShadow(matrices, name, 0, 0, Colors.ACCENT);
            matrices.pop();
        } else {
            this.textRenderer.drawWithShadow(matrices, trim(name, width), LEFT, TITLE_Y + 6, Colors.ACCENT);
        }

        String error = RoomState.lastError;
        boolean failed = error != null && System.currentTimeMillis() - RoomState.lastErrorAtMs < ERROR_SHOWN_MS;
        this.textRenderer.drawWithShadow(matrices, trim(failed ? error : status(room), this.width - 2 * LEFT), LEFT, STATUS_Y,
                failed ? Colors.BAD : statusColor(room));
    }

    private void renderRace(MatrixStack matrices, RoomState.Room room) {
        fill(matrices, raceX, TOP, raceX + raceWidth, contentBottom, Colors.PANEL);
        int x = raceX + PANEL_PADDING;
        int width = raceWidth - 2 * PANEL_PADDING;
        int bottom = raceButtonsTop - PANEL_PADDING;
        int y = TOP + PANEL_PADDING;
        this.textRenderer.drawWithShadow(matrices, "Race", x, y, Colors.ACCENT);
        y += HEADING_HEIGHT;
        for (String rule : rulesSummary(room.settings)) {
            for (StringRenderable line : this.textRenderer.wrapLines(new LiteralText(rule), width)) {
                if (y + 8 > bottom) return;
                this.textRenderer.drawWithShadow(matrices, line, x, y, Colors.TEXT);
                y += LINE_HEIGHT;
            }
        }

        List<RoomState.Standing> results = room.lastResults;
        y += GAP;
        // not worth a heading without at least the winner under it
        if (results.isEmpty() || y + HEADING_HEIGHT + 8 > bottom) return;
        this.textRenderer.drawWithShadow(matrices, "Last race", x, y, Colors.ACCENT);
        y += HEADING_HEIGHT;
        for (int i = 0; i < Math.min(RESULTS_SHOWN, results.size()) && y + 8 <= bottom; i++) {
            RoomState.Standing standing = results.get(i);
            String time = standing.rtaMs != null ? RunLabels.time(standing.rtaMs) : "DNF";
            int timeWidth = this.textRenderer.getWidth(time);
            String name = (standing.place != null ? standing.place + ". " : "- ") + standing.username;
            boolean won = standing.place != null && standing.place == 1;
            this.textRenderer.drawWithShadow(matrices, trim(name, width - timeWidth - 6), x, y, won ? Colors.HIGHLIGHT : Colors.TEXT);
            this.textRenderer.drawWithShadow(matrices, time, x + width - timeWidth, y, Colors.MUTED);
            y += LINE_HEIGHT;
        }
    }

    private static String status(RoomState.Room room) {
        int countdown = RoomState.lobbyCountdown >= 0 ? RoomState.lobbyCountdown
                : RoomState.PHASE_COUNTDOWN.equals(room.phase) ? room.countdown : -1;
        if (countdown >= 0) return "Starting in " + countdown + "...";
        if (room.racing()) {
            int racing = 0;
            for (RoomState.Member member : room.members) {
                if (RoomState.STATUS_RACING.equals(member.status)) racing++;
            }
            return "Race in progress - " + racing + " racing";
        }
        if (room.settings.readyCheck) {
            return "Waiting for players (" + readyCount(room) + "/" + room.members.size() + " ready)";
        }
        return room.amPrivileged() ? "Start the race when everyone's here" : "Waiting for the host to start";
    }

    private static int statusColor(RoomState.Room room) {
        if (RoomState.lobbyCountdown >= 0 || RoomState.PHASE_COUNTDOWN.equals(room.phase)) return Colors.GOOD;
        return Colors.TEXT;
    }

    // only what sets this race apart, the rest is in the settings
    private static List<String> rulesSummary(RoomState.Settings settings) {
        List<String> lines = new ArrayList<>();
        lines.add(settings.seedLabel());
        lines.add(settings.goalLabel());
        if (settings.cheats) lines.add("Cheats allowed");
        String modifiers = modifierRulesLabel(settings);
        if (modifiers != null) lines.add(modifiers);
        return lines;
    }

    // null when nothing is forced or disallowed
    static String modifierRulesLabel(RoomState.Settings settings) {
        List<String> forced = new ArrayList<>();
        int disallowed = 0;
        for (Map.Entry<String, String> rule : settings.modifiers.entrySet()) {
            if (RoomState.MOD_FORCE.equals(rule.getValue())) {
                RunModifier modifier = RunModifiers.byId(rule.getKey());
                forced.add(modifier != null ? modifier.name : rule.getKey());
            } else if (RoomState.MOD_DISALLOW.equals(rule.getValue())) {
                disallowed++;
            }
        }
        if (forced.isEmpty() && disallowed == 0) return null;
        StringBuilder label = new StringBuilder();
        if (!forced.isEmpty()) {
            label.append(forced.size() <= 2 ? "Forced: " + String.join(", ", forced) : forced.size() + " forced");
        }
        if (disallowed > 0) {
            if (label.length() > 0) label.append(" · ");
            label.append(disallowed).append(" disallowed");
        }
        return label.toString();
    }

    private List<StringRenderable> renderMembers(MatrixStack matrices, RoomState.Room room, int mouseX, int mouseY) {
        int left = LEFT;
        int right = LEFT + membersWidth;
        fill(matrices, left, TOP, right, membersBottom, Colors.PANEL);
        String heading = "Players (" + room.members.size() + "/" + room.settings.maxPlayers + ")";
        this.textRenderer.drawWithShadow(matrices, heading, left + PANEL_PADDING, TOP + PANEL_PADDING, Colors.ACCENT);

        int listTop = listTop();
        int shownRows = shownRows();
        List<RoomState.Member> members = room.members;
        memberScroll = Math.max(0, Math.min(memberScroll, members.size() - shownRows));
        boolean scrolls = members.size() > shownRows;
        int rowRight = right - PANEL_PADDING - (scrolls ? 4 : 0);
        if (scrolls) {
            int barX = right - PANEL_PADDING - 2;
            int track = shownRows * ROW_HEIGHT;
            int thumb = Math.max(8, track * shownRows / members.size());
            int thumbTop = listTop + (track - thumb) * memberScroll / (members.size() - shownRows);
            fill(matrices, barX, listTop, barX + 2, listTop + track, Colors.SCROLL_TRACK);
            fill(matrices, barX, thumbTop, barX + 2, thumbTop + thumb, Colors.SCROLL_THUMB);
        }

        boolean privileged = room.amPrivileged();
        String me = TascadeClient.getInstance().getPlayerUuid();
        List<StringRenderable> tooltip = null;
        float scale = HudScale.oneStepSmaller(this.client);
        int statusColumn = statusColumnWidth(room);
        for (int i = memberScroll; i < members.size() && i < memberScroll + shownRows; i++) {
            RoomState.Member member = members.get(i);
            int y = listTop + (i - memberScroll) * ROW_HEIGHT;
            boolean mine = member.uuid.equals(me);
            boolean hovered = mouseX >= left && mouseX < rowRight && mouseY >= y - 2 && mouseY < y + ROW_HEIGHT - 2;
            if (hovered && privileged && !mine) {
                fill(matrices, left + 2, y - 2, rowRight + 2, y + ROW_HEIGHT - 2, Colors.HOVER);
                tooltip = lines("Click to manage " + member.username);
            }

            String status = memberStatus(room, member);
            if (status != null) {
                this.textRenderer.drawWithShadow(matrices, status, rowRight - this.textRenderer.getWidth(status), y,
                        memberStatusColor(member));
            }
            int x = statusColumn > 0 ? rowRight - statusColumn - 6 : rowRight;
            List<String> modifiers = RunModifiers.inRoom(member.modifiers, room.settings.modifiers);
            if (!modifiers.isEmpty()) {
                int iconRoom = Math.max(0, x - (left + PANEL_PADDING + FACE_SIZE + 4) - MIN_NAME_WIDTH);
                List<StringRenderable> iconTooltip = renderModifierIcons(matrices, modifiers, room.settings.modifiers,
                        x, y, iconRoom, mouseX, mouseY);
                if (iconTooltip != null) tooltip = iconTooltip;
                x -= modifierIconsWidth(modifiers, iconRoom) + 4;
            }

            int nameX = left + PANEL_PADDING + FACE_SIZE + 4;
            PlayerHeads.draw(matrices, member.uuid, left + PANEL_PADDING, y - 1, FACE_SIZE);
            String badge = member.owner ? "Host" : member.coHost ? "Co-host" : null;
            int badgeWidth = badge != null ? Math.round(this.textRenderer.getWidth(badge) * scale) + 4 : 0;
            String name = trim(member.username, Math.max(10, x - nameX - badgeWidth));
            int nameColor = !member.connected ? Colors.MUTED : mine ? Colors.ACCENT : Colors.TEXT;
            this.textRenderer.drawWithShadow(matrices, name, nameX, y, nameColor);
            if (badge != null) {
                drawSmall(matrices, badge, nameX + this.textRenderer.getWidth(name) + 4, y + 1,
                        member.owner ? Colors.HIGHLIGHT : Colors.ACCENT);
            }
        }
        return tooltip;
    }

    private static String memberStatus(RoomState.Room room, RoomState.Member member) {
        if (RoomState.STATUS_FINISHED.equals(member.status)) return "Finished";
        if (RoomState.STATUS_DNF.equals(member.status)) return "Gave up";
        if (!member.connected) return "Offline";
        if (RoomState.STATUS_RACING.equals(member.status)) return "Racing";
        if (room.racing()) return "Waiting";
        if (room.settings.readyCheck) return member.ready ? "Ready" : "Unready";
        return null;
    }

    private static int memberStatusColor(RoomState.Member member) {
        if (RoomState.STATUS_FINISHED.equals(member.status)) return Colors.GOOD;
        if (RoomState.STATUS_DNF.equals(member.status)) return Colors.BAD;
        if (!member.connected) return Colors.MUTED;
        if (RoomState.STATUS_RACING.equals(member.status)) return Colors.TEXT;
        if (member.ready) return Colors.GOOD;
        return Colors.MUTED;
    }

    private int statusColumnWidth(RoomState.Room room) {
        int width = 0;
        if (room.settings.readyCheck) {
            for (String status : STATUSES) width = Math.max(width, this.textRenderer.getWidth(status));
            return width;
        }
        for (RoomState.Member member : room.members) {
            String status = memberStatus(room, member);
            if (status != null) width = Math.max(width, this.textRenderer.getWidth(status));
        }
        return width;
    }

    private int iconsShown(List<String> ids, int room) {
        int count = ids.size();
        int all = count * (MOD_ICON_SIZE + MOD_ICON_GAP);
        if (all <= room) return count;
        int plus = this.textRenderer.getWidth("+" + count) + MOD_ICON_GAP;
        return Math.max(0, (room - plus) / (MOD_ICON_SIZE + MOD_ICON_GAP));
    }

    private int modifierIconsWidth(List<String> ids, int room) {
        int shown = iconsShown(ids, room);
        int width = shown * (MOD_ICON_SIZE + MOD_ICON_GAP);
        int hidden = ids.size() - shown;
        if (hidden > 0) width += this.textRenderer.getWidth("+" + hidden) + MOD_ICON_GAP;
        return Math.max(0, width - MOD_ICON_GAP);
    }

    private List<StringRenderable> renderModifierIcons(MatrixStack matrices, List<String> ids, Map<String, String> rules,
                                                       int right, int y, int room, int mouseX, int mouseY) {
        int shown = iconsShown(ids, room);
        int x = right - modifierIconsWidth(ids, room);
        int iconY = y + (8 - MOD_ICON_SIZE) / 2;
        List<StringRenderable> tooltip = null;
        float iconScale = MOD_ICON_SIZE / 16f;
        for (int i = 0; i < shown; i++) {
            RunModifier modifier = RunModifiers.byId(ids.get(i));
            if (modifier != null) {
                RenderSystem.pushMatrix();
                RenderSystem.translatef(x, iconY, 0);
                RenderSystem.scalef(iconScale, iconScale, 1f);
                this.itemRenderer.renderInGui(modifier.icon(), 0, 0);
                RenderSystem.popMatrix();
            } else {
                drawSmall(matrices, "?", x + 2, y + 1, Colors.MUTED);
            }
            if (mouseX >= x && mouseX < x + MOD_ICON_SIZE && mouseY >= iconY && mouseY < iconY + MOD_ICON_SIZE) {
                tooltip = modifierTooltip(modifier, ids.get(i));
                if (RunModifiersScreen.forcedIn(rules, ids.get(i))) tooltip.add(RunModifiersScreen.forcedNote());
            }
            x += MOD_ICON_SIZE + MOD_ICON_GAP;
        }
        int hidden = ids.size() - shown;
        if (hidden > 0) {
            String plus = "+" + hidden;
            this.textRenderer.drawWithShadow(matrices, plus, x, y, Colors.MUTED);
            if (mouseX >= x && mouseX < x + this.textRenderer.getWidth(plus) && mouseY >= y - 1 && mouseY < y + 9) {
                List<StringRenderable> lines = new ArrayList<>();
                for (String id : ids.subList(shown, ids.size())) {
                    RunModifier modifier = RunModifiers.byId(id);
                    MutableText line = new LiteralText(modifier != null ? modifier.name : id);
                    if (RunModifiersScreen.forcedIn(rules, id)) line.append(Colors.text(" (forced)", Colors.HIGHLIGHT));
                    lines.add(line);
                }
                tooltip = lines;
            }
        }
        return tooltip;
    }

    private static List<StringRenderable> modifierTooltip(RunModifier modifier, String id) {
        List<StringRenderable> lines = new ArrayList<>();
        if (modifier == null) {
            lines.add(new LiteralText(id));
            return lines;
        }
        lines.add(new LiteralText(modifier.name));
        lines.add(Colors.text(modifier.description, Colors.MUTED));
        return lines;
    }

    private static List<StringRenderable> lines(String text) {
        List<StringRenderable> lines = new ArrayList<>();
        lines.add(new LiteralText(text));
        return lines;
    }

    private int listTop() {
        return TOP + PANEL_PADDING + HEADING_HEIGHT;
    }

    private int shownRows() {
        return Math.max(1, (membersBottom - listTop() + 2) / ROW_HEIGHT);
    }

    @Override
    public Rect2i matchChatArea() {
        return chatArea;
    }

    // input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        RoomState.Room room = RoomState.room();
        if (button != 0 || room == null || !room.amPrivileged()) return false;
        RoomState.Member member = memberAt(room, mouseX, mouseY);
        if (member == null || member.uuid.equals(TascadeClient.getInstance().getPlayerUuid())) return false;
        this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        this.client.openScreen(new RoomPlayerScreen(this, member.uuid));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (mouseX >= LEFT && mouseX < LEFT + membersWidth && mouseY >= TOP && mouseY < membersBottom) {
            memberScroll -= (int) Math.round(amount * 3);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    private RoomState.Member memberAt(RoomState.Room room, double mouseX, double mouseY) {
        if (mouseX < LEFT || mouseX >= LEFT + membersWidth) return null;
        int offset = (int) Math.floor(mouseY) - listTop() + 2;
        if (offset < 0) return null;
        int row = offset / ROW_HEIGHT;
        if (row >= shownRows()) return null;
        int index = memberScroll + row;
        return index < room.members.size() ? room.members.get(index) : null;
    }

    // helpers

    private String trim(String text, int width) {
        if (this.textRenderer.getWidth(text) <= width) return text;
        return this.textRenderer.trimToWidth(text, Math.max(0, width - this.textRenderer.getWidth("..."))) + "...";
    }
}
