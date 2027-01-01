package com.coatt.tascade.replay;

import com.coatt.tascade.replay.io.ReplayFile;
import net.fabricmc.loader.api.FabricLoader;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class ReplayStorage {
    // same on backend
    private static final String BOT_UUID = "7a5cade0-0000-4000-b075-000000000001";

    private ReplayStorage() {}

    public static Path directory() {
        return FabricLoader.getInstance().getGameDir().resolve("tascade").resolve("replays");
    }

    public static Path newReplayPath(String mode) {
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date());
        String base = stamp + "_" + mode.toLowerCase(Locale.ROOT);
        Path path = directory().resolve(base + ReplayFormat.EXTENSION);
        for (int n = 2; Files.exists(path); n++) {
            path = directory().resolve(base + "_" + n + ReplayFormat.EXTENSION);
        }
        return path;
    }

    // stamped like recordings, by when it was played
    static Path downloadPath(JSONObject meta) {
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date(meta.optLong("startedAt")));
        String player = meta.optString("playerName").replaceAll("[^A-Za-z0-9_]", "");
        if (player.length() > 16) player = player.substring(0, 16);
        return directory().resolve(stamp + "_" + (isRanked(meta) ? "ranked" : "solo") + "_" + player + ReplayFormat.EXTENSION);
    }

    private static boolean isRanked(JSONObject meta) {
        return "RANKED".equals(meta.optString("mode"));
    }

    // a match can leave several, one for each seed. only the last was played to the end
    static boolean isFinishedMatch(JSONObject meta) {
        if (!isRanked(meta) || !meta.has("matchId") || meta.optBoolean("forfeit")) return false;
        String outcome = meta.optString("outcome");
        return "VICTORY".equals(outcome) || "DEFEAT".equals(outcome);
    }

    static boolean isOf(JSONObject meta, boolean ranked, String gameId, String playerUuid) {
        if (!playerUuid.equalsIgnoreCase(meta.optString("playerUuid"))) return false;
        return ranked ? isFinishedMatch(meta) && gameId.equalsIgnoreCase(meta.optString("matchId"))
                : !isRanked(meta) && gameId.equalsIgnoreCase(meta.optString("runId"));
    }

    // null if it isn't here
    public static Path find(List<Entry> entries, boolean ranked, String gameId, String playerUuid) {
        Entry found = findEntry(entries, ranked, gameId, playerUuid);
        return found != null ? found.path : null;
    }

    private static Entry findEntry(List<Entry> entries, boolean ranked, String gameId, String playerUuid) {
        for (Entry entry : entries) if (entry.complete && isOf(entry.meta, ranked, gameId, playerUuid)) return entry;
        return null;
    }

    public static final class Entry {
        public final Path path;
        public final long sizeBytes;
        public final long modifiedMs;
        public final JSONObject meta;
        public final boolean complete;

        Entry(Path path, long sizeBytes, long modifiedMs, JSONObject meta, JSONObject started) {
            this.path = path;
            this.sizeBytes = sizeBytes;
            this.modifiedMs = modifiedMs;
            this.meta = meta != null ? meta : started != null ? started : new JSONObject();
            this.complete = meta != null;
        }

        // the bot has no replays
        public boolean hasOpponent() {
            String opponent = meta.optString("opponentUuid");
            return complete && isFinishedMatch(meta) && !opponent.isEmpty() && !BOT_UUID.equalsIgnoreCase(opponent);
        }

        // the other player's replay of the same match, null if it isn't here
        public Entry opponentReplay(List<Entry> entries) {
            return hasOpponent() ? findEntry(entries, true, meta.optString("matchId"), meta.optString("opponentUuid")) : null;
        }
    }

    public static List<Entry> list() {
        List<Entry> entries = new ArrayList<>();
        Path dir = directory();
        if (!Files.isDirectory(dir)) return entries;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                String name = path.getFileName().toString();
                boolean partial = name.endsWith(ReplayFormat.PARTIAL_EXTENSION);
                if (!partial && !name.endsWith(ReplayFormat.EXTENSION)) continue;
                try {
                    long modified = Files.getLastModifiedTime(path).toMillis();
                    if (partial && (isBeingRecorded(path) || System.currentTimeMillis() - modified < 60_000)) continue;
                    JSONObject meta = partial ? null : ReplayFile.readMeta(path);
                    JSONObject started = meta == null ? ReplayFile.readStreamMeta(path) : null;
                    entries.add(new Entry(path, Files.size(path), modified, meta, started));
                } catch (IOException | RuntimeException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
        entries.sort(Comparator.comparingLong((Entry e) -> e.meta.optLong("startedAt", e.modifiedMs)).reversed());
        return entries;
    }

    private static boolean isBeingRecorded(Path partialPath) {
        Path recording = com.coatt.tascade.replay.record.ReplayRecorder.currentPath();
        if (recording == null) return false;
        String base = recording.getFileName().toString();
        base = base.substring(0, base.length() - ReplayFormat.EXTENSION.length());
        return partialPath.getFileName().toString().equals(base + ReplayFormat.PARTIAL_EXTENSION);
    }

    public static boolean delete(Path path) {
        try {
            return Files.deleteIfExists(path);
        } catch (IOException e) {
            return false;
        }
    }
}
