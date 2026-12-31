package com.coatt.tascade.replay.play;

import com.coatt.tascade.replay.io.ReplayFile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.World;
import org.json.JSONObject;

import java.io.IOException;

// the other player of the same match, shown inside the replay being watched. only their body: the blocks they changed are in their own world
final class Companion {
    // next to the camera's, far from any real entity's
    private static final int ENTITY_ID = ReplayPlayer.CAMERA_ENTITY_ID - 1;

    // both start on the same spot, where this one's body would fill the view
    private static final double HIDE_DISTANCE = 1.5;

    final ReplayFile file;
    final ReplayIndex index;
    final JSONObject meta;
    private final MinecraftClient client;
    private final RunnerBody body;
    // added to the watched replay's time to get the same moment of the race in this one
    final int offset;
    private int swingCursor;

    Companion(MinecraftClient client, ReplayFile file, ReplayIndex index, int offset) {
        this.client = client;
        this.file = file;
        this.index = index;
        this.meta = ReplayPlayer.metaOf(file, index);
        this.offset = offset;
        this.body = new RunnerBody(client, index, ReplayPlayer.profileOf(meta), ENTITY_ID, meta);
    }

    OtherClientPlayerEntity entity() {
        return body.entity;
    }

    String name() {
        return meta.optString("playerName", "Opponent");
    }

    RegistryKey<World> dimensionAt(double time) {
        return index.dimensionAt(time + offset);
    }

    private boolean isHere(double time) {
        return client.world != null && client.world.getRegistryKey().equals(dimensionAt(time));
    }

    void beforeWorldTick(int tickTime) {
        if (isHere(tickTime)) body.beforeWorldTick(tickTime + offset);
        else body.remove();
    }

    void afterEntitiesTick(int tickTime) {
        body.afterEntitiesTick(tickTime + offset);
    }

    void swings(double time, boolean live) {
        while (swingCursor < index.tracks.swings.size() && index.tracks.swings.time(swingCursor) <= time + offset) {
            if (live && body.entity != null) {
                body.entity.swingHand(index.tracks.swings.get(swingCursor) == 1 ? Hand.OFF_HAND : Hand.MAIN_HAND);
            }
            swingCursor++;
        }
    }

    void snap(double time) {
        swingCursor = index.tracks.swings.indexAt((int) time + offset) + 1;
        if (isHere(time)) body.snap(time + offset);
        else body.remove();
    }

    boolean isInTheWay(Entity entity) {
        return entity == body.entity && client.player != null && client.player.squaredDistanceTo(entity) < HIDE_DISTANCE * HIDE_DISTANCE;
    }

    void outline(boolean outlined) {
        body.remove();
        body.outlined = outlined;
    }

    void onNewWorld() {
        body.forget();
    }

    // their skin comes with the player list, which only has the watched player
    void addToPlayerList(ReplayWorld world) {
        for (int i = 0; i < index.globalCumulative.size(); i++) {
            int packet = index.globalCumulative.getInt(i);
            if (index.type(packet) != PlayerListS2CPacket.class) continue;
            try {
                world.applyFromOther(index.packet(packet));
            } catch (IOException | RuntimeException ignored) {
            }
            return;
        }
    }
}
