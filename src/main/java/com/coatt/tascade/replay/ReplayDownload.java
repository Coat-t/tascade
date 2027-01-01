package com.coatt.tascade.replay;

import com.coatt.tascade.network.TascadeClient;
import com.coatt.tascade.replay.io.ReplayFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

// fetches uploaded replays of one game into the replays folder. made and read by a screen, works on its own thread
public final class ReplayDownload {
    private static final Logger LOGGER = LogManager.getLogger("Tascade/Replay");
    // same on backend
    private static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final int READ_TIMEOUT_MS = 30_000;

    public static final class Uploaded {
        final String id;
        public final long size;
        public final String playerUuid;

        private Uploaded(String id, long size, String playerUuid) {
            this.id = id;
            this.size = size;
            this.playerUuid = playerUuid;
        }
    }

    private final boolean ranked;
    private final String gameId;
    private volatile long total = 0;
    private volatile long received = 0;
    private volatile String error = null;
    private volatile boolean finished = false;
    private volatile boolean cancelled = false;

    private ReplayDownload(boolean ranked, String gameId) {
        this.ranked = ranked;
        this.gameId = gameId;
    }

    // what a match or run from the API has
    public static List<Uploaded> uploaded(JSONObject game) {
        List<Uploaded> uploaded = new ArrayList<>();
        JSONArray players = game.optJSONArray("players");
        if (players != null) {
            for (int i = 0; i < players.length(); i++) {
                JSONObject player = players.optJSONObject(i);
                if (player != null) add(uploaded, player.optJSONObject("replay"), player.optString("uuid"));
            }
        } else if (game.optJSONObject("player") != null) {
            add(uploaded, game.optJSONObject("replay"), game.getJSONObject("player").optString("uuid"));
        }
        return uploaded;
    }

    private static void add(List<Uploaded> uploaded, JSONObject replay, String playerUuid) {
        if (replay != null) uploaded.add(new Uploaded(replay.optString("id"), replay.optLong("size"), playerUuid));
    }

    public static ReplayDownload start(boolean ranked, String gameId, List<Uploaded> wanted) {
        ReplayDownload download = new ReplayDownload(ranked, gameId);
        download.run(() -> download.fetch(wanted));
        return download;
    }

    public static ReplayDownload opponentOf(JSONObject meta) {
        String opponent = meta.optString("opponentUuid");
        String name = meta.optString("opponentName", "Your opponent");
        ReplayDownload download = new ReplayDownload(true, meta.optString("matchId"));
        download.run(() -> {
            JSONObject match = TascadeClient.fetchApi("/api/match/" + download.gameId);
            if (match.has("error")) throw new IOException(match.optString("error"));
            for (Uploaded replay : uploaded(match)) {
                if (!replay.playerUuid.equalsIgnoreCase(opponent)) continue;
                List<Uploaded> wanted = new ArrayList<>();
                wanted.add(replay);
                download.fetch(wanted);
                return;
            }
            // the server leaves them out of its answers while downloads are off
            boolean off = !match.toString().contains("\"replay\":");
            throw new IOException(off ? "Replays can't be downloaded right now." : name + " hasn't uploaded their replay.");
        });
        return download;
    }

    private interface Work {
        void run() throws IOException;
    }

    private void run(Work work) {
        Thread thread = new Thread(() -> {
            try {
                work.run();
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Couldn't download the replays of {}: {}", gameId, e.toString());
                error = e.getClass() == IOException.class ? e.getMessage() : "Couldn't download the replay.";
            }
            finished = true;
        }, "Tascade-ReplayDownload");
        thread.setDaemon(true);
        thread.start();
    }

    private void fetch(List<Uploaded> wanted) throws IOException {
        long bytes = 0;
        for (Uploaded replay : wanted) bytes += replay.size;
        total = bytes;
        for (Uploaded replay : wanted) fetch(replay);
    }

    private void fetch(Uploaded replay) throws IOException {
        Path directory = ReplayStorage.directory();
        Files.createDirectories(directory);
        Path unfinished = Files.createTempFile(directory, "download", ".tmp");
        try {
            HttpURLConnection connection = TascadeClient.openApi("/api/replay/" + replay.id);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            try {
                int status = connection.getResponseCode();
                if (status == 404) throw new IOException("That replay isn't there anymore.");
                if (status != 200) throw new IOException("Couldn't download the replay (" + status + ").");
                try (InputStream in = connection.getInputStream(); OutputStream out = Files.newOutputStream(unfinished)) {
                    byte[] buffer = new byte[16384];
                    long size = 0;
                    for (int n; (n = in.read(buffer)) > 0; ) {
                        if (cancelled) throw new IOException("Cancelled.");
                        size += n;
                        if (size > MAX_BYTES) throw new IOException("That replay is too large.");
                        out.write(buffer, 0, n);
                        received += n;
                    }
                }
            } finally {
                connection.disconnect();
            }
            // the server doesn't look inside, so it could be anything
            JSONObject meta = ReplayFile.readMeta(unfinished);
            if (meta == null || !ReplayStorage.isOf(meta, ranked, gameId, replay.playerUuid)) {
                throw new IOException("That file isn't a replay of this game.");
            }
            Path target = ReplayStorage.downloadPath(meta);
            Files.move(unfinished, target, StandardCopyOption.REPLACE_EXISTING);
            LOGGER.info("Downloaded replay {}", target.getFileName());
        } finally {
            Files.deleteIfExists(unfinished);
        }
    }

    public void cancel() {
        cancelled = true;
    }

    public boolean isFinished() {
        return finished;
    }

    // null if it worked
    public String error() {
        return error;
    }

    public String progress() {
        int percent = percent();
        return percent >= 0 ? "Downloading " + percent + "%" : "Downloading...";
    }

    // negative until it's known what there is
    public int percent() {
        long size = total;
        return size > 0 ? (int) Math.min(100, received * 100 / size) : -1;
    }
}
