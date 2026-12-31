package com.coatt.tascade.replay;

import com.coatt.tascade.TascadeConfig;
import com.coatt.tascade.network.Events;
import com.coatt.tascade.network.RunState;
import com.coatt.tascade.network.TascadeClient;
import com.coatt.tascade.replay.io.ReplayFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// sends replays straight to storage, with a link the server signs
public final class ReplayUploader {
    private static final Logger LOGGER = LogManager.getLogger("Tascade/Replay");
    // same on backend
    private static final long UPLOAD_WINDOW_MS = 7L * 24 * 60 * 60 * 1000;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 60_000;
    private static final String UPLOADED = "uploaded";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Tascade-ReplayUpload");
        thread.setDaemon(true);
        return thread;
    });
    // only used on the worker. asked again after a restart, since uploads may just be turned off for now
    private static final Set<Path> refused = new HashSet<>();

    private ReplayUploader() {}

    public static void uploadPending() {
        if (!TascadeConfig.replays().replayUpload) return;
        WORKER.execute(() -> {
            try {
                for (ReplayStorage.Entry entry : pending()) {
                    // a race needs the connection more, the rest go after it
                    if (RunState.isRunning() || !TascadeConfig.replays().replayUpload) return;
                    if (!upload(entry)) return;
                }
            } catch (Exception e) {
                LOGGER.warn("Couldn't upload replays: {}", e.toString());
            }
        });
    }

    private static List<ReplayStorage.Entry> pending() {
        List<ReplayStorage.Entry> pending = new ArrayList<>();
        if (RunState.isRunning()) return pending;
        String me = TascadeClient.getInstance().getPlayerUuid();
        long oldest = System.currentTimeMillis() - UPLOAD_WINDOW_MS;
        ReplayStorage.Entry bestSolo = null;
        for (ReplayStorage.Entry entry : ReplayStorage.list()) {
            JSONObject meta = entry.meta;
            if (!entry.complete || meta.optBoolean("cheats") || meta.optLong("endedAt") < oldest) continue;
            // the folder can hold other players' replays too
            if (me == null || !me.equalsIgnoreCase(meta.optString("playerUuid"))) continue;
            if (isFinishedMatch(meta)) {
                if (!meta.optBoolean(UPLOADED) && !refused.contains(entry.path)) pending.add(entry);
            } else if (meta.has("runId") && (bestSolo == null || pp(entry) > pp(bestSolo))) {
                bestSolo = entry;
            }
        }
        // the server only takes a player's best solo run
        if (bestSolo != null && !bestSolo.meta.optBoolean(UPLOADED) && !refused.contains(bestSolo.path)) pending.add(bestSolo);
        return pending;
    }

    private static boolean isFinishedMatch(JSONObject meta) {
        if (!"RANKED".equals(meta.optString("mode")) || !meta.has("matchId") || meta.optBoolean("forfeit")) return false;
        String outcome = meta.optString("outcome");
        return "VICTORY".equals(outcome) || "DEFEAT".equals(outcome);
    }

    private static double pp(ReplayStorage.Entry entry) {
        return entry.meta.optDouble("ppAwarded", 0);
    }

    // false if the server can't be reached, so the others wait too
    private static boolean upload(ReplayStorage.Entry entry) {
        Path path = entry.path;
        try {
            long size = Files.size(path);
            JSONObject link = ask(Events.REPLAY_UPLOAD, game(entry.meta).put("size", size));
            if (link == null) return false;
            if (wasRefused(path, link)) return true;
            if (!link.optBoolean("uploaded")) {
                put(path, size, link);
                JSONObject answer = ask(Events.REPLAY_UPLOADED, game(entry.meta));
                if (answer == null) return false;
                if (wasRefused(path, answer)) return true;
            }
            entry.meta.put(UPLOADED, true);
            ReplayFile.rewriteMeta(path, entry.meta);
            LOGGER.info("Uploaded replay {}", path.getFileName());
        } catch (IOException | RuntimeException e) {
            // not e itself, its message can hold the signed link
            LOGGER.warn("Couldn't upload {} ({}), trying again later", path.getFileName(), e.getClass().getSimpleName());
        }
        return true;
    }

    private static JSONObject ask(String event, JSONObject payload) {
        return TascadeClient.getInstance().requestBlocking(event, payload);
    }

    private static JSONObject game(JSONObject meta) {
        String key = "RANKED".equals(meta.optString("mode")) ? "matchId" : "runId";
        return new JSONObject().put(key, meta.getString(key));
    }

    private static boolean wasRefused(Path path, JSONObject answer) {
        if (!answer.has("error")) return false;
        if (!answer.optBoolean("retry")) refused.add(path);
        LOGGER.info("{} wasn't uploaded: {}", path.getFileName(), answer.optString("error"));
        return true;
    }

    private static void put(Path path, long size, JSONObject link) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(link.getString("url")).openConnection();
        try {
            connection.setRequestMethod("PUT");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            // signed into the link, so they have to be sent as they are
            JSONObject headers = link.getJSONObject("headers");
            for (String name : headers.keySet()) connection.setRequestProperty(name, headers.getString(name));
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(size);
            try (OutputStream out = connection.getOutputStream()) {
                Files.copy(path, out);
            }
            int status = connection.getResponseCode();
            if (status != 200) LOGGER.warn("Replay storage answered {} for {}", status, path.getFileName());
        } finally {
            connection.disconnect();
        }
    }
}
