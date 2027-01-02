package com.coatt.tascade.network;

import com.coatt.tascade.modifier.RunModifier;
import com.coatt.tascade.modifier.RunModifiers;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.World;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// a Mixed draft as the server last sent it
public final class DraftState {
  public static final String BAN = "ban";
  public static final String DONE = "done";
  public static final String BANNED = "banned";
  public static final String PICKED = "picked";
  private static final String OVERWORLD = "overworld";
  private static final String BASTION = "bastion";

  public final String matchId;
  public final String phase;
  public final long endsAtMs;
  public final boolean chosen;
  public final boolean opponentChosen;
  // the board this player bans from or picks on in this phase, and the opponent's
  public final List<Pair> mine;
  public final List<Pair> theirs;
  public final Pair pickedOverworld;
  public final Pair pickedBastion;
  // null until the draft is done
  public final RunModifier decrease;

  DraftState(JSONObject data, String playerUuid) {
    matchId = data.optString("matchId", null);
    phase = data.optString("phase", BAN);
    endsAtMs = System.currentTimeMillis() + data.optLong("endsInMs", 0);
    decrease = RunModifiers.byId(data.optString("decrease", null));

    String board = OVERWORLD;
    boolean chosen = false;
    boolean opponentChosen = false;
    JSONObject turns = data.optJSONObject("turns");
    if (turns != null) {
      for (String uuid : turns.keySet()) {
        JSONObject turn = turns.getJSONObject(uuid);
        if (uuid.equals(playerUuid)) {
          board = turn.optString("board", OVERWORLD);
          chosen = turn.optBoolean("done");
        } else {
          opponentChosen = turn.optBoolean("done");
        }
      }
    }
    this.chosen = chosen;
    this.opponentChosen = opponentChosen;
    List<Pair> overworld = pairs(data.optJSONArray(OVERWORLD), World.OVERWORLD, playerUuid);
    List<Pair> bastion = pairs(data.optJSONArray(BASTION), World.NETHER, playerUuid);
    mine = BASTION.equals(board) ? bastion : overworld;
    theirs = BASTION.equals(board) ? overworld : bastion;
    pickedOverworld = picked(overworld);
    pickedBastion = picked(bastion);
  }

  public boolean isDone() {
    return DONE.equals(phase);
  }

  public Map<String, RegistryKey<World>> modifierDimensions() {
    Map<String, RegistryKey<World>> dimensions = new HashMap<>();
    for (Pair pair : new Pair[] {pickedOverworld, pickedBastion}) {
      if (pair != null && pair.modifier != null) dimensions.put(pair.modifier.id, pair.dimension);
    }
    return Collections.unmodifiableMap(dimensions);
  }

  private static List<Pair> pairs(JSONArray board, RegistryKey<World> dimension, String playerUuid) {
    List<Pair> pairs = new ArrayList<>();
    for (int i = 0; board != null && i < board.length(); i++) pairs.add(new Pair(board.getJSONObject(i), dimension, playerUuid));
    return Collections.unmodifiableList(pairs);
  }

  private static Pair picked(List<Pair> board) {
    for (Pair pair : board) {
      if (PICKED.equals(pair.status)) return pair;
    }
    return null;
  }

  public static final class Pair {
    public final String type;
    // null if this version of the mod doesn't know it
    public final RunModifier modifier;
    // the only one its modifier works in
    public final RegistryKey<World> dimension;
    public final String status;
    // whether this player banned or picked it
    public final boolean byMe;

    Pair(JSONObject data, RegistryKey<World> dimension, String playerUuid) {
      this.dimension = dimension;
      type = data.optString("type", "");
      modifier = RunModifiers.byId(data.optString("modifier", null));
      status = data.optString("status", "");
      byMe = playerUuid != null && playerUuid.equals(data.optString("by", null));
    }

    public boolean isBanned() {
      return BANNED.equals(status);
    }

    public boolean isPicked() {
      return PICKED.equals(status);
    }
  }
}
