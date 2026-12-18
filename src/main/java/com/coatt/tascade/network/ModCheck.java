package com.coatt.tascade.network;

import com.coatt.tascade.Main;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// reports the installed mods, each with its jar's SHA-512, as the client signs in. then backend checks them
// against the MCSR legal mods list and answers with a verdict that keeps player out of runs
public final class ModCheck {
  // loaded by Fabric itself, not from the mods folder
  private static final Set<String> PROVIDED = new HashSet<>(Arrays.asList("minecraft", "java", "fabricloader", "mixinextras"));

  public static final class Illegal {
    public final String id;
    public final String version;
    public final String reason;
    public final String legalVersion;

    Illegal(JSONObject json) {
      this.id = json.optString("id", "?");
      this.version = json.optString("version", "?");
      this.reason = json.optString("reason", "unknown");
      this.legalVersion = json.optString("legalVersion", null);
    }
  }

  private static JSONArray report = null;
  private static volatile boolean blocked = false;
  private static volatile List<Illegal> illegal = Collections.emptyList();

  private ModCheck() {}

  // hashes the jars off the main thread, so they're ready before the first sign-in
  public static void start() {
    Thread hashing = new Thread(ModCheck::report, "Tascade-ModCheck");
    hashing.setDaemon(true);
    hashing.start();
  }

  // adds the mod report to an AUTH_VERIFY or AUTH_RESTORE payload
  public static void addTo(JSONObject payload) {
    payload.put("mods", report());
    payload.put("os", os());
  }

  public static boolean blocked() {
    return blocked;
  }

  public static List<Illegal> illegal() {
    return illegal;
  }

  static void onVerdict(JSONObject data) {
    List<Illegal> list = new ArrayList<>();
    JSONArray array = data.optJSONArray("illegal");
    if (array != null) {
      for (int i = 0; i < array.length(); i++) {
        JSONObject entry = array.optJSONObject(i);
        if (entry != null) list.add(new Illegal(entry));
      }
    }
    illegal = Collections.unmodifiableList(list);
    blocked = data.optBoolean("blocked", false);
    if (!list.isEmpty()) Main.LOGGER.info("{} mod(s) aren't on the legal list{}", list.size(), blocked ? "; runs are blocked" : "");
  }

  // mods can't change while the game runs, so the jars are hashed once
  private static synchronized JSONArray report() {
    if (report == null) report = collect();
    return report;
  }

  private static JSONArray collect() {
    JSONArray mods = new JSONArray();
    for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
      ModMetadata meta = mod.getMetadata();
      // Tascade checks its own version (UpdateCheck), a mod nested in another jar is covered by that jar's hash
      if (PROVIDED.contains(meta.getId()) || "builtin".equals(meta.getType())
              || Main.MOD_ID.equals(meta.getId()) || mod.getContainingMod().isPresent()) continue;
      JSONObject entry = new JSONObject();
      entry.put("id", meta.getId());
      entry.put("version", meta.getVersion().getFriendlyString());
      String sha512 = sha512(mod);
      if (sha512 != null) entry.put("sha512", sha512);
      mods.put(entry);
    }
    return mods;
  }

  // null for a mod that isn't a single jar (a dev build's folders)
  private static String sha512(ModContainer mod) {
    try {
      ModOrigin origin = mod.getOrigin();
      if (origin.getKind() != ModOrigin.Kind.PATH || origin.getPaths().size() != 1) return null;
      Path jar = origin.getPaths().get(0);
      if (!Files.isRegularFile(jar)) return null;
      MessageDigest digest = MessageDigest.getInstance("SHA-512");
      byte[] buffer = new byte[65536];
      try (InputStream in = Files.newInputStream(jar)) {
        for (int read; (read = in.read(buffer)) > 0; ) digest.update(buffer, 0, read);
      }
      StringBuilder hex = new StringBuilder(128);
      for (byte b : digest.digest()) hex.append(String.format("%02x", b));
      return hex.toString();
    } catch (Exception e) {
      Main.LOGGER.warn("Couldn't hash mod {}: {}", mod.getMetadata().getId(), e.toString());
      return null;
    }
  }

  private static String os() {
    String name = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    if (name.contains("win")) return "windows";
    if (name.contains("mac")) return "mac";
    return "linux";
  }
}
