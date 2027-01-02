package com.coatt.tascade.replay.gui;

import com.coatt.tascade.Colors;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.replay.ReplayDownload;
import com.coatt.tascade.replay.ReplayStorage;
import com.coatt.tascade.replay.play.ReplayPlayer;
import com.coatt.tascade.screen.SeedIcon;
import com.coatt.tascade.screen.TableScroll;
import com.coatt.tascade.screen.TascadeScreen;
import com.coatt.tascade.screen.TextTable;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Util;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static com.coatt.tascade.screen.TextTable.cell;

public final class ReplayListScreen extends TascadeScreen {
    private static final int LEFT = 14;
    private static final int PANEL_TOP = 28;
    private static final int PADDING = 6;
    private static final int TOP = PANEL_TOP + PADDING + 1;
    private static final int MAX_BUTTON_WIDTH = 80;
    private static final int MIN_MATCH_WIDTH = 50;
    private static final int GAP = 6;
    // same on backend, which deletes them after this long
    private static final long KEPT_MS = 30L * 24 * 60 * 60 * 1000;

    // by match, they go on with the screen closed
    private static final Map<String, ReplayDownload> DOWNLOADS = new HashMap<>();

    private final Screen parent;
    private final TableScroll scroll = new TableScroll();
    private List<ReplayStorage.Entry> saved;
    // a match with both players' replays is one of these
    private final List<ReplayStorage.Entry> entries = new ArrayList<>();
    private TextTable table;
    private int selected = -1;
    private int lastClickedRow = -1;
    private long lastClickMs;
    private boolean confirmingDelete;
    private ButtonWidget watchButton;
    private ButtonWidget deleteButton;
    // why the selected match has no opponent's replay
    private String downloadError;

    public ReplayListScreen(Screen parent) {
        super(new LiteralText("Replays"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        saved = ReplayStorage.list();
        entries.clear();
        for (ReplayStorage.Entry entry : saved) {
            ReplayStorage.Entry opponent = entry.opponentReplay(saved);
            if (opponent == null || isMine(entry) || !isMine(opponent) && !entries.contains(opponent)) entries.add(entry);
        }
        if (selected >= entries.size()) selected = -1;
        int y = this.height - 30;
        int buttonWidth = Math.min(MAX_BUTTON_WIDTH, (this.width - 2 * LEFT - 3 * GAP) / 4);
        this.addButton(new ButtonWidget(LEFT, y, buttonWidth, 20, new LiteralText("Back"), b -> onClose()));
        this.addButton(new ButtonWidget(LEFT + buttonWidth + GAP, y, buttonWidth, 20, new LiteralText("Open folder"), b -> {
            try {
                Files.createDirectories(ReplayStorage.directory());
            } catch (Exception ignored) {
            }
            Util.getOperatingSystem().open(ReplayStorage.directory().toFile());
        }));
        int right = this.width - LEFT - buttonWidth;
        watchButton = this.addButton(new ButtonWidget(right, y, buttonWidth, 20, new LiteralText("Watch"), b -> watch()));
        deleteButton = this.addButton(new ButtonWidget(right - buttonWidth - GAP, y, buttonWidth, 20,
                new LiteralText("Delete"), b -> delete()));
        updateButtons();
    }

    private void updateButtons() {
        boolean any = selected >= 0 && selected < entries.size();
        ReplayStorage.Entry opponent = any ? entries.get(selected).opponentReplay(saved) : null;
        watchButton.active = any && ReplayPlayer.watchBlocked(this.client) == null;
        watchButton.setMessage(new LiteralText(opponent != null ? "Watch both" : "Watch"));
        deleteButton.active = any;
        deleteButton.setMessage(new LiteralText(!confirmingDelete ? "Delete" : opponent != null ? "Delete both?" : "Really delete?"));
    }

    private boolean isMine(ReplayStorage.Entry entry) {
        return this.client.getSession().getUsername().equals(entry.meta.optString("playerName"));
    }

    private void watch() {
        if (selected < 0 || selected >= entries.size() || ReplayPlayer.watchBlocked(this.client) != null) return;
        ReplayStorage.Entry entry = entries.get(selected);
        ReplayStorage.Entry opponent = entry.opponentReplay(saved);
        ReplayPlayer.open(this.client, entry.path, opponent != null ? opponent.path : null, this);
    }

    private ReplayDownload selectedDownload() {
        return selected >= 0 && selected < entries.size() ? DOWNLOADS.get(entries.get(selected).meta.optString("matchId")) : null;
    }

    private void getOpponentReplay() {
        downloadError = null;
        ReplayStorage.Entry entry = entries.get(selected);
        if (!entry.hasOpponent() || entry.opponentReplay(saved) != null) return;
        if (System.currentTimeMillis() - entry.meta.optLong("endedAt") > KEPT_MS) return;
        DOWNLOADS.computeIfAbsent(entry.meta.optString("matchId"), id -> ReplayDownload.opponentOf(entry.meta));
    }

    private void updateDownloads() {
        ReplayDownload ofSelected = selectedDownload();
        if (ofSelected != null && ofSelected.isFinished()) downloadError = ofSelected.error();
        boolean arrived = false;
        for (Iterator<ReplayDownload> downloads = DOWNLOADS.values().iterator(); downloads.hasNext(); ) {
            ReplayDownload download = downloads.next();
            if (!download.isFinished()) continue;
            arrived |= download.error() == null;
            downloads.remove();
        }
        if (!arrived) return;
        Path watched = selected >= 0 && selected < entries.size() ? entries.get(selected).path : null;
        init(this.client, this.width, this.height);
        // the new one can move the rows
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).path.equals(watched)) selected = i;
        updateButtons();
    }

    private void delete() {
        if (selected < 0 || selected >= entries.size()) return;
        if (!confirmingDelete) {
            confirmingDelete = true;
            updateButtons();
            return;
        }
        confirmingDelete = false;
        ReplayDownload download = selectedDownload();
        if (download != null) download.cancel();
        ReplayStorage.Entry entry = entries.get(selected);
        ReplayStorage.Entry opponent = entry.opponentReplay(saved);
        ReplayStorage.delete(entry.path);
        if (opponent != null) ReplayStorage.delete(opponent.path);
        selected = -1;
        init(this.client, this.width, this.height);
    }

    @Override
    public void onClose() {
        this.client.openScreen(parent);
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        updateDownloads();
        this.renderBackground(matrices);
        this.drawStringWithShadow(matrices, this.textRenderer, "Replays", LEFT, 12, Colors.ACCENT);
        int bottom = this.height - 30 - GAP;
        int left = LEFT + PADDING;
        panel(matrices, LEFT, PANEL_TOP, this.width - LEFT, bottom, 1f);

        if (entries.isEmpty()) {
            this.drawStringWithShadow(matrices, this.textRenderer,
                    "No replays yet. Tascade records the runs you finish.", left, TOP, Colors.MUTED);
        } else {
            table = new TextTable();
            table.column("When");
            table.column("Match").shrinks(MIN_MATCH_WIDTH);
            table.column("Result");
            table.column("Seed").optional();
            table.column("Time").alignRight();
            table.column("Length").alignRight().optional();
            table.column("Size").alignRight().optional();
            for (ReplayStorage.Entry entry : entries) table.row(row(entry));
            table.mark(selected);
            table.stretch().render(matrices, this.textRenderer, left, TOP, this.width - 2 * left, bottom - PADDING + 2, mouseX, mouseY, true, scroll);
            SeedIcon hovered = table.hoveredSeed();
            if (hovered != null) this.renderTooltip(matrices, new LiteralText(hovered.label), mouseX, mouseY);
        }
        String blocked = ReplayPlayer.watchBlocked(this.client);
        watchButton.active = selected >= 0 && selected < entries.size() && blocked == null;
        ReplayDownload download = selectedDownload();
        String note = download != null ? downloadNote(download) : downloadError != null ? downloadError : blocked;
        if (note != null) {
            this.drawStringWithShadow(matrices, this.textRenderer, note,
                    this.width - LEFT - this.textRenderer.getWidth(note), 12, Colors.MUTED);
        }
        super.render(matrices, mouseX, mouseY, delta);
    }

    private static String downloadNote(ReplayDownload download) {
        int percent = download.percent();
        return percent < 0 ? "Looking for the opponent's replay..." : "Getting the opponent's replay... " + percent + "%";
    }

    private TextTable.Cell[] row(ReplayStorage.Entry entry) {
        JSONObject meta = entry.meta;
        long started = meta.optLong("startedAt", entry.modifiedMs);
        String when = RunLabels.ago(Instant.ofEpochMilli(started).toString());
        String mode = !meta.has("mode") ? "?" : "RANKED".equals(meta.optString("mode"))
                ? RunLabels.versus(meta.optBoolean("mixed")) : "Solo";
        if (meta.has("opponentName")) {
            // your own name only takes up room, someone else's replay needs theirs
            String player = meta.optString("playerName", "Player");
            mode = (isMine(entry) ? "" : player + " ") + "vs " + meta.optString("opponentName");
        }
        String result = entry.complete ? ReplayControlScreen.outcome(meta) : "Cut off";
        int resultColor = resultColor(meta.optString("outcome", ""), entry.complete);
        String time = meta.has("finalRtaMs") ? RunLabels.time(meta.optLong("finalRtaMs")) : "";
        String length = meta.has("durationMs") ? RunLabels.clock(meta.optLong("durationMs")) : "";
        ReplayStorage.Entry opponent = entry.opponentReplay(saved);
        long bytes = entry.sizeBytes + (opponent != null ? opponent.sizeBytes : 0);
        String size = String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        return new TextTable.Cell[] {
                cell(when, Colors.MUTED),
                cell(mode, Colors.TEXT),
                cell(result, resultColor),
                TextTable.seed(meta.optString("seedType"), meta.optString("bastionType")),
                cell(time, Colors.TEXT),
                cell(length, Colors.MUTED),
                cell(size, Colors.MUTED)};
    }

    private static int resultColor(String outcome, boolean complete) {
        if (!complete) return Colors.BAD;
        switch (outcome) {
            case "COMPLETED":
            case "VICTORY":
            case "FINISHED":
                return Colors.GOOD;
            case "DEFEAT":
                return Colors.BAD;
            default:
                return Colors.MUTED;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (scroll.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != 0 || table == null) return false;
        int row = table.rowAt(mouseX, mouseY);
        if (row < 0 || row >= entries.size()) return false;
        long now = Util.getMeasuringTimeMs();
        boolean doubleClick = row == lastClickedRow && now - lastClickMs < 350;
        lastClickedRow = row;
        lastClickMs = now;
        if (row != selected) {
            confirmingDelete = false;
            selected = row;
            getOpponentReplay();
        }
        updateButtons();
        this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        if (doubleClick) watch();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return scroll.mouseScrolled(amount) || super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return scroll.mouseDragged(mouseY) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return scroll.mouseReleased() | super.mouseReleased(mouseX, mouseY, button);
    }
}
