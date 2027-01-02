package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.integration.RunRecorder;
import com.coatt.tascade.modifier.RunModifier;
import com.coatt.tascade.modifier.RunModifiers;
import com.coatt.tascade.network.TascadeClient;
import com.coatt.tascade.replay.ReplayDownload;
import com.coatt.tascade.replay.ReplayStorage;
import com.coatt.tascade.replay.play.ReplayPlayer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.LiteralText;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static com.coatt.tascade.screen.TextTable.cell;

@Environment(EnvType.CLIENT)
public class MatchDetailsScreen extends BackendScreen {
    private static final int FACE_SIZE = 8;
    private static final int PLAYER_COLUMN = 0;
    private static final int SECTION_GAP = 8;
    private static final int REPLAY_WIDTH = 120;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("MMM d, yyyy 'at' HH:mm", Locale.ENGLISH);

    // or Mixed, which the backend keeps with them
    private final boolean ranked;
    private final String id;
    private final List<JSONObject> players = new ArrayList<>();
    private TextTable playerTable;
    private List<ReplayStorage.Entry> saved = new ArrayList<>();
    private final List<Path> watchable = new ArrayList<>();
    private final List<ReplayDownload.Uploaded> missing = new ArrayList<>();
    private ReplayDownload download;
    private String downloadError;
    private String replayNote;
    private ButtonWidget replayButton;

    public MatchDetailsScreen(Screen parent, String mode, String id) {
        super(new LiteralText(RunLabels.mode(mode) + ("solo".equals(mode) ? " Run" : " Match")), parent);
        this.ranked = !"solo".equals(mode);
        this.id = id;
    }

    @Override
    protected void send(Consumer<JSONObject> onReply) {
        TascadeClient.getInstance().requestRunDetails(ranked, id, onReply);
    }

    @Override
    protected String cacheKey() {
        return (ranked ? "match:" : "run:") + id;
    }

    @Override
    protected void init() {
        super.init();
        replayButton = this.addButton(new ButtonWidget(this.width - EDGE - REPLAY_WIDTH, buttonRowY(), REPLAY_WIDTH, 20,
                new LiteralText(""), button -> pressReplayButton()));
        replayButton.visible = false;
        saved = ReplayStorage.list();
    }

    private void pressReplayButton() {
        if (!missing.isEmpty()) {
            download = ReplayDownload.start(ranked, id, missing);
        } else if (!watchable.isEmpty()) {
            ReplayPlayer.open(this.client, watchable.get(0), watchable.size() > 1 ? watchable.get(1) : null, this);
        }
    }

    private void updateReplays(JSONObject data) {
        if (download != null && download.isFinished()) {
            downloadError = download.error();
            download = null;
            saved = ReplayStorage.list();
        }
        // yours first, as in the tables
        watchable.clear();
        for (JSONObject player : players) {
            Path path = ReplayStorage.find(saved, ranked, id, player.optString("uuid"));
            if (path != null) watchable.add(path);
        }
        missing.clear();
        long bytes = 0;
        for (ReplayDownload.Uploaded replay : ReplayDownload.uploaded(data)) {
            if (ReplayStorage.find(saved, ranked, id, replay.playerUuid) != null) continue;
            missing.add(replay);
            bytes += replay.size;
        }
        replayButton.visible = !missing.isEmpty() || !watchable.isEmpty();
        String blocked = ReplayPlayer.watchBlocked(this.client);
        String note = downloadError;
        String label;
        if (download != null) {
            label = download.progress();
            replayButton.active = false;
            note = null;
        } else if (!missing.isEmpty()) {
            label = (missing.size() > 1 ? "Get replays" : "Get replay") + String.format(" (%.0f MB)", Math.max(1, bytes / (1024.0 * 1024.0)));
            replayButton.active = true;
        } else {
            label = watchable.size() > 1 ? "Watch both replays" : "Watch replay";
            replayButton.active = blocked == null;
            if (replayButton.visible && note == null) note = blocked;
        }
        replayButton.setMessage(new LiteralText(label));
        replayNote = note;
    }

    @Override
    protected void renderData(MatrixStack matrices, JSONObject data, int mouseX, int mouseY) {
        players.clear();
        JSONArray list = data.optJSONArray("players");
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                JSONObject player = list.optJSONObject(i);
                // you go first, so the gap is yours to them
                if (player != null) players.add(isMe(player) ? 0 : players.size(), player);
            }
        } else if (data.optJSONObject("player") != null) {
            JSONObject player = new JSONObject(data.getJSONObject("player").toString());
            for (String key : new String[] {"rtaMs", "pp", "modifiers", "ppMultiplier", "splits"}) {
                if (data.has(key)) player.put(key, data.get(key));
            }
            player.put("isWinner", "COMPLETE".equals(data.optString("result")));
            players.add(player);
        }

        updateReplays(data);
        if (replayNote != null) {
            this.drawStringWithShadow(matrices, this.textRenderer, replayNote, this.width - EDGE - this.textRenderer.getWidth(replayNote), 12,
                    downloadError != null ? Colors.BAD : Colors.MUTED);
        }

        int y = TOP;
        List<SeedIcon> seeds = SeedIcon.of(data.optString("seedType"), data.optString("bastionType"));
        String about = when(data.optString("createdAt", null));
        if (!about.isEmpty() && !seeds.isEmpty()) about += "  ";
        this.drawStringWithShadow(matrices, this.textRenderer, about, LEFT, y, Colors.MUTED);
        SeedIcon hoveredSeed = SeedIcon.drawRow(matrices, seeds, LEFT + this.textRenderer.getWidth(about), y - 1, mouseX, mouseY);
        y += TextTable.ROW_HEIGHT + SECTION_GAP;
        if (players.isEmpty()) {
            playerTable = null;
            this.drawStringWithShadow(matrices, this.textRenderer, "No players.", LEFT, y, Colors.MUTED);
            return;
        }

        String result = data.optString("result", "");
        playerTable = playerTable(result);
        y = playerTable.render(matrices, this.textRenderer, LEFT, y, this.width - 2 * LEFT, contentBottom(),
                mouseX, mouseY, true);
        for (int i = playerTable.firstShownRow(); i < playerTable.firstShownRow() + playerTable.shownRows(); i++) {
            PlayerHeads.draw(matrices, players.get(i).optString("uuid"), playerTable.cellX(PLAYER_COLUMN),
                    playerTable.rowY(i) - 1, FACE_SIZE);
        }
        RunModifier hovered = playerTable.hoveredModifier();

        y += SECTION_GAP;
        TextTable splits = splitTable();
        if (splits.isEmpty()) {
            if (y + TextTable.ROW_HEIGHT <= contentBottom()) {
                this.drawStringWithShadow(matrices, this.textRenderer, "No splits.", LEFT, y, Colors.MUTED);
            }
        } else {
            splits.render(matrices, this.textRenderer, LEFT, y, this.width - 2 * LEFT, contentBottom(),
                    mouseX, mouseY, false, scroll);
        }

        if (hovered != null) this.renderTooltip(matrices, RunModifiersScreen.details(this.textRenderer, hovered), mouseX, mouseY);
        if (hoveredSeed != null) this.renderTooltip(matrices, new LiteralText(hoveredSeed.label), mouseX, mouseY);
    }

    static String when(String timestamp) {
        try {
            return OffsetDateTime.parse(timestamp).atZoneSameInstant(ZoneId.systemDefault()).format(WHEN);
        } catch (DateTimeParseException | NullPointerException e) {
            return "";
        }
    }

    private TextTable playerTable(String result) {
        boolean paced = false;
        for (JSONObject player : players) {
            double pace = player.optDouble("pace", 1);
            if (ranked && !Double.isNaN(pace) && Math.abs(pace - 1) > 1e-9) paced = true;
        }

        TextTable table = new TextTable();
        table.column("Player").indent(FACE_SIZE + 4);
        table.column("Result");
        table.column("Time").alignRight();
        if (paced) table.column("Pace").alignRight().optional();
        if (paced) table.column("Adjusted").alignRight().optional();
        if (ranked) table.column("Elo").alignRight();
        table.column("pp").alignRight();
        table.column("Modifiers");

        for (JSONObject player : players) {
            List<TextTable.Cell> cells = new ArrayList<>();
            cells.add(cell(player.optString("username", "Unknown"), isMe(player) ? Colors.ACCENT : Colors.TEXT));
            cells.add(MatchHistoryScreen.result(result, player.optBoolean("isWinner"), ranked));
            cells.add(time(player, "rtaMs"));
            if (paced) {
                double pace = player.optDouble("pace", 1);
                cells.add(cell(Double.isNaN(pace) ? "" : RunModifier.format(pace), Colors.MUTED));
                cells.add(time(player, "adjustedRtaMs"));
            }
            if (ranked) {
                int elo = player.optInt("eloDelta");
                cells.add(elo == 0 ? cell("0", Colors.MUTED)
                        : cell((elo > 0 ? "+" : "") + elo, elo > 0 ? Colors.GOOD : Colors.BAD));
            }
            double pp = player.optDouble("pp", 0);
            cells.add(cell(pp > 0 ? RunLabels.pp(pp) : "", Colors.TEXT));
            List<RunModifier> modifiers = RunModifiers.fromJson(player.optJSONArray("modifiers"));
            JSONArray played = player.optJSONArray("modifiers");
            if (!modifiers.isEmpty()) {
                cells.add(TextTable.modifiers(modifiers));
            } else if (played == null || played.length() == 0) {
                cells.add(cell("No run modifiers.", Colors.MUTED));
            } else {
                cells.add(cell(names(played), Colors.TEXT));
            }
            table.row(cells.toArray(new TextTable.Cell[0]));
        }
        return table;
    }

    private static boolean isMe(JSONObject player) {
        String me = TascadeClient.getInstance().getPlayerUuid();
        return me != null && me.equals(player.optString("uuid"));
    }

    private static TextTable.Cell time(JSONObject player, String key) {
        return player.isNull(key) || !player.has(key)
                ? cell("-", Colors.MUTED)
                : cell(RunLabels.time(player.optLong(key)), Colors.TEXT);
    }

    private static String names(JSONArray modifiers) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < modifiers.length(); i++) {
            JSONObject modifier = modifiers.optJSONObject(i);
            if (modifier != null) names.add(modifier.optString("name", modifier.optString("id", "?")));
        }
        return String.join(", ", names);
    }

    private TextTable splitTable() {
        List<Map<String, Long>> times = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (JSONObject player : players) {
            Map<String, Long> mine = new LinkedHashMap<>();
            JSONArray splits = player.optJSONArray("splits");
            for (int i = 0; splits != null && i < splits.length(); i++) {
                JSONObject split = splits.optJSONObject(i);
                if (split == null || split.isNull("rta") || !split.has("rta")) continue;
                String name = split.optString("name", "");
                if (name.isEmpty()) continue;
                mine.putIfAbsent(name, split.optLong("rta"));
                if (!names.contains(name)) names.add(name);
            }
            times.add(mine);
        }
        List<String> ordered = new ArrayList<>();
        for (String name : RunRecorder.trackedSplits()) {
            if (names.contains(name)) ordered.add(name);
        }
        for (String name : names) {
            if (!ordered.contains(name)) ordered.add(name);
        }

        TextTable table = new TextTable();
        if (ordered.isEmpty()) return table;
        table.column("Split");
        for (JSONObject player : players) {
            table.column(players.size() > 1 ? player.optString("username", "Unknown") : "Time").alignRight();
        }
        boolean versus = players.size() == 2;
        if (versus) table.column("Gap").alignRight().optional();
        for (String name : ordered) {
            long best = Long.MAX_VALUE;
            int reached = 0;
            for (Map<String, Long> mine : times) {
                Long rta = mine.get(name);
                if (rta != null) {
                    best = Math.min(best, rta);
                    reached++;
                }
            }
            TextTable.Cell[] row = new TextTable.Cell[players.size() + (versus ? 2 : 1)];
            row[0] = cell(RunLabels.split(name).getString(), Colors.MUTED);
            for (int i = 0; i < times.size(); i++) {
                Long rta = times.get(i).get(name);
                row[i + 1] = rta == null ? cell("-", Colors.MUTED)
                        : cell(RunLabels.time(rta), reached > 1 && rta == best ? Colors.GOOD : Colors.TEXT);
            }
            if (versus) row[3] = gap(times.get(0).get(name), times.get(1).get(name));
            table.row(row);
        }
        return table;
    }

    private static TextTable.Cell gap(Long first, Long second) {
        if (first == null || second == null) return cell("", Colors.MUTED);
        return cell(RunLabels.gap(first - second), first <= second ? Colors.GOOD : Colors.BAD);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != 0 || playerTable == null || data() == null) return false;
        int row = playerTable.rowAt(mouseX, mouseY);
        if (row < 0 || row >= players.size()) return false;
        JSONObject player = players.get(row);
        String uuid = player.optString("uuid", "");
        if (uuid.isEmpty()) return false;
        this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        this.client.openScreen(new ProfileScreen(this, uuid, player.optString("username", null)));
        return true;
    }
}
