package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.chat.MatchChatOverlay;
import com.coatt.tascade.finish.RunSummary;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.network.RoomState;
import com.coatt.tascade.network.TascadeClient;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.util.math.MatrixStack;

import java.util.List;
import java.util.Map;

import static com.coatt.tascade.screen.TextTable.cell;

@Environment(EnvType.CLIENT)
public class RoomResultScreen extends ResultScreen {
    private static final int FACE_SIZE = 8;
    private static final int FACE_INDENT = FACE_SIZE + 3;

    private final TableScroll scroll = new TableScroll();

    public RoomResultScreen(RunSummary summary) {
        super(summary);
    }

    @Override
    protected void init() {
        leaveButtons("Back to Lobby");
    }

    @Override
    protected String context() {
        RoomState.Room room = RoomState.room();
        StringBuilder context = new StringBuilder(room != null ? room.settings.name : "Custom room");
        if (summary.seedType != null && !summary.seedType.isEmpty()) {
            context.append(" · ").append(RunLabels.seedType(summary.seedType));
        }
        if (room != null) context.append(" · ").append(room.settings.goalLabel());
        return context.toString();
    }

    @Override
    protected void renderResult(MatrixStack matrices, int top, int mouseX, int mouseY) {
        List<RoomState.Standing> standings = RoomState.standings();
        String status = raceStatus();
        int x = LEFT + PADDING;
        int maxWidth = Math.max(120, this.width - 2 * LEFT - 2 * PADDING - GAP - MatchChatOverlay.dockedWidth(this.client));
        TextTable table = standings(standings);
        int tableTop = top + PADDING + LINE + 3;
        int fit = (contentBottom() - PADDING + 3 - tableTop) / TextTable.ROW_HEIGHT - 1;
        int shown = Math.min(standings.size(), fit);
        int barWidth = standings.size() > fit ? TableScroll.BAR_GAP + TableScroll.BAR_WIDTH : 0;
        int width = Math.max(this.textRenderer.getWidth(status), table.width(this.textRenderer, maxWidth - barWidth) + barWidth);
        int bottom = standings.isEmpty() ? tableTop + LINE - 3 + PADDING : tableTop + (shown + 1) * TextTable.ROW_HEIGHT - 3 + PADDING;

        panel(matrices, LEFT, top, x + width + PADDING, bottom);
        text(matrices, status, x, top + PADDING, Colors.TEXT);
        sideLeft = x + width + PADDING + GAP;
        sideTop = top;
        if (standings.isEmpty()) {
            text(matrices, "No standings yet", x, tableTop, Colors.MUTED);
            return;
        }
        table.stretch().alpha(alpha).render(matrices, this.textRenderer, x, tableTop, width, contentBottom() - PADDING + 3,
                mouseX, mouseY, false, scroll);

        if (alpha < 1f) return;
        // faces can't fade with the text
        for (int i = table.firstShownRow(); i < table.firstShownRow() + table.shownRows(); i++) {
            PlayerHeads.draw(matrices, standings.get(i).uuid, table.cellX(1), table.rowY(i) - 1, FACE_SIZE);
        }
    }

    private static TextTable standings(List<RoomState.Standing> standings) {
        String me = TascadeClient.getInstance().getPlayerUuid();
        TextTable table = new TextTable();
        table.column("#").alignRight().tight();
        table.column("Player").indent(FACE_INDENT);
        table.column("Time");
        Long first = null;
        for (RoomState.Standing standing : standings) {
            if (standing.rtaMs != null) first = first == null ? standing.rtaMs : Math.min(first, standing.rtaMs);
        }
        boolean gaps = false;
        for (RoomState.Standing standing : standings) gaps |= standing.rtaMs != null && standing.rtaMs > first;
        if (gaps) table.column("Behind").alignRight().optional();

        for (int i = 0; i < standings.size(); i++) {
            RoomState.Standing standing = standings.get(i);
            boolean mine = standing.uuid.equals(me);
            if (mine) table.mark(i);
            boolean finished = standing.rtaMs != null;
            table.row(
                    cell(place(standing, standings), standing.place != null && standing.place == 1 ? Colors.HIGHLIGHT : Colors.MUTED),
                    cell(standing.username, mine ? Colors.ACCENT : Colors.TEXT),
                    cell(finished ? RunLabels.time(standing.rtaMs) : status(standing), finished ? Colors.TEXT : Colors.MUTED),
                    cell(finished && standing.rtaMs > first ? RunLabels.gap(standing.rtaMs - first) : "", Colors.MUTED));
        }
        return table;
    }

    private String raceStatus() {
        if (RoomState.finalStandings != null) return endedLabel(RoomState.endReason);
        int racing = 0;
        for (RoomState.Standing standing : RoomState.standings()) {
            if (RoomState.STATUS_RACING.equals(standing.status)) racing++;
        }
        StringBuilder status = new StringBuilder("Race in progress · ").append(racing).append(" still racing");
        long endsAt = RoomState.raceEndsAtMs;
        if (endsAt > 0) {
            long left = Math.max(0, endsAt - System.currentTimeMillis());
            status.append(" · ").append(clock(left)).append(" left");
        }
        return status.toString();
    }

    private static String endedLabel(String reason) {
        if (reason == null) return "Race over";
        switch (reason) {
            case "goal": return "Race over: the goal was reached";
            case "time": return "Race over: time ran out";
            case "vote": return "Race over: ended by vote";
            case "host": return "Race over: ended by the host";
            case "all_done": return "Race over: everyone is done";
            default: return "Race over";
        }
    }

    private static String clock(long ms) {
        long seconds = (ms + 999) / 1000;
        long hours = seconds / 3600;
        return hours > 0
                ? String.format("%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60)
                : String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private static String place(RoomState.Standing standing, List<RoomState.Standing> all) {
        if (standing.finished()) return String.valueOf(standing.place);
        if (RoomState.STATUS_DNF.equals(standing.status)) return "-";
        return String.valueOf(RoomState.rankOf(standing, all));
    }

    private static String status(RoomState.Standing standing) {
        if (RoomState.STATUS_RACING.equals(standing.status)) {
            String state = RoomState.finalStandings != null ? "Not finished" : "Racing";
            String latest = latestSplit(standing.splits);
            return latest != null ? state + " - " + RunLabels.split(latest).getString() : state;
        }
        if (RoomState.STATUS_FINISHED.equals(standing.status)) return "Finished";
        RoomState.Racer racer = RoomState.racer(standing.uuid);
        String reason = racer != null ? racer.dnfReason : null;
        if ("forfeit".equals(reason)) return "Gave up";
        if ("left".equals(reason)) return "Left";
        return "DNF";
    }

    static String latestSplit(Map<String, Long> splits) {
        String latest = null;
        long latestRta = Long.MIN_VALUE;
        for (Map.Entry<String, Long> split : splits.entrySet()) {
            if (split.getValue() != null && split.getValue() > latestRta) {
                latest = split.getKey();
                latestRta = split.getValue();
            }
        }
        return latest;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return scroll.mouseScrolled(amount) || super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(mouseX, mouseY, button) || scroll.mouseClicked(mouseX, mouseY, button);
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
