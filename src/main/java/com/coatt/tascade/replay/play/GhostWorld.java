package com.coatt.tascade.replay.play;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.packet.s2c.play.LightUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.network.packet.s2c.play.UnloadChunkS2CPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.World;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

// the world as it was before the players changed it, without mobs. both recordings are of the same seed, so each chunk comes from whoever loaded it first
final class GhostWorld {
    private static final long LOAD_BUDGET_NANOS = 6_000_000;

    private final MinecraftClient client;
    private final ReplayWorld packets;
    private final Map<RegistryKey<World>, Dimension> dimensions = new HashMap<>();
    private final LongOpenHashSet loaded = new LongOpenHashSet();
    private int radius = -1;
    private int centerX;
    private int centerZ;
    private boolean complete;

    private static final class Dimension {
        final PlayerRespawnS2CPacket respawn;
        final Long2ObjectOpenHashMap<FirstLoad> chunks = new Long2ObjectOpenHashMap<>();

        Dimension(PlayerRespawnS2CPacket respawn) {
            this.respawn = respawn;
        }
    }

    private static final class FirstLoad {
        final ReplayIndex index;
        final ReplayIndex.ChunkHistory history;
        final int position;
        final int raceTime;

        FirstLoad(ReplayIndex index, ReplayIndex.ChunkHistory history, int position, int raceTime) {
            this.index = index;
            this.history = history;
            this.position = position;
            this.raceTime = raceTime;
        }
    }

    GhostWorld(MinecraftClient client, ReplayWorld packets, ReplayIndex index, Companion companion) {
        this.client = client;
        this.packets = packets;
        gather(index, 0);
        gather(companion.index, -companion.offset);
    }

    private void gather(ReplayIndex index, int shift) {
        for (ReplayIndex.Segment segment : index.segments) {
            Dimension dimension = dimensions.computeIfAbsent(segment.dimension, key -> new Dimension(segment.respawn));
            for (Long2ObjectMap.Entry<ReplayIndex.ChunkHistory> entry : segment.chunks.long2ObjectEntrySet()) {
                ReplayIndex.ChunkHistory history = entry.getValue();
                int position = 0;
                while (position < history.bases.size() && history.bases.getInt(position) < 0) position++;
                if (position == history.bases.size()) continue;
                int raceTime = index.time[history.events.getInt(position)] + shift;
                FirstLoad known = dimension.chunks.get(entry.getLongKey());
                if (known == null || raceTime < known.raceTime) {
                    dimension.chunks.put(entry.getLongKey(), new FirstLoad(index, history, position, raceTime));
                }
            }
        }
    }

    // into a new, empty world
    void enter(RegistryKey<World> dimension) {
        reset();
        packets.applyFromOther(dimensions.get(dimension).respawn);
    }

    void reset() {
        loaded.clear();
        radius = -1;
    }

    void unload() {
        for (long key : loaded.toLongArray()) unload(key);
        reset();
    }

    private void unload(long key) {
        packets.applyFromOther(new UnloadChunkS2CPacket(PacketTypes.chunkX(key), PacketTypes.chunkZ(key)));
    }

    // a few chunks a frame, the nearest first
    void loadAroundCamera() {
        if (client.world == null || client.player == null) return;
        int x = MathHelper.floor(client.player.getX()) >> 4;
        int z = MathHelper.floor(client.player.getZ()) >> 4;
        int distance = client.options.viewDistance;
        if (distance != radius || x != centerX || z != centerZ) {
            if (distance != radius) client.world.getChunkManager().updateLoadDistance(distance);
            radius = distance;
            centerX = x;
            centerZ = z;
            complete = false;
            for (LongIterator keys = loaded.iterator(); keys.hasNext(); ) {
                long key = keys.nextLong();
                if (Math.abs(PacketTypes.chunkX(key) - x) <= radius && Math.abs(PacketTypes.chunkZ(key) - z) <= radius) continue;
                unload(key);
                keys.remove();
            }
            client.world.getChunkManager().setChunkMapCenter(x, z);
        }
        if (complete) return;
        Dimension dimension = dimensions.get(client.world.getRegistryKey());
        if (dimension == null) return;
        long until = System.nanoTime() + LOAD_BUDGET_NANOS;
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                int step = Math.abs(dx) == ring ? 1 : Math.max(1, 2 * ring);
                for (int dz = -ring; dz <= ring; dz += step) {
                    long key = PacketTypes.chunkKey(x + dx, z + dz);
                    FirstLoad chunk = dimension.chunks.get(key);
                    if (chunk == null || !loaded.add(key)) continue;
                    load(chunk);
                    if (System.nanoTime() > until) return;
                }
            }
        }
        complete = true;
    }

    private void load(FirstLoad chunk) {
        // its light comes right before it
        int from = chunk.position;
        while (from > 0 && chunk.index.type(chunk.history.events.getInt(from - 1)) == LightUpdateS2CPacket.class) from--;
        for (int p = from; p <= chunk.position; p++) {
            try {
                packets.applyFromOther(chunk.index.packet(chunk.history.events.getInt(p)));
            } catch (IOException | RuntimeException ignored) {
            }
        }
    }
}
